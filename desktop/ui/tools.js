// What the AI can do on the PC. Anything that changes the computer (commands, writing files, opening programs)
// goes through ask() first, which shows the user exactly what will happen.

const MAX = 12000; // ~3k tokens per tool result

function fn(name, description, params, optional = []) {
  return {
    type: "function",
    function: {
      name, description,
      parameters: {
        type: "object",
        properties: Object.fromEntries(Object.entries(params).map(([k, d]) => [k, { type: "string", description: d }])),
        required: Object.keys(params).filter((k) => !optional.includes(k)),
      },
    },
  };
}

const cut = (s) => (s.length > MAX ? s.slice(0, MAX) + `\n…(${s.length - MAX} more characters)` : s);

/** A file name the AI picked, kept inside its folder: no drive letters, no "..", no odd characters. */
export function safeName(name) {
  const parts = String(name ?? "").replace(/\\/g, "/").split("/").map((p) => p.trim().replace(/[<>:"|?*\x00-\x1f]/g, ""))
    .filter((p) => p && p !== "." && p !== "..");
  const n = parts.join("/");
  return n && n.length <= 200 ? n : null;
}

export function htmlToText(html) {
  const ent = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " ", "#39": "'" };
  return html
    .replace(/<(script|style|noscript|svg|head)[^>]*>[\s\S]*?<\/\1>/gi, " ")
    .replace(/<(br|\/p|\/div|\/li|\/h[1-6]|\/tr|\/section|\/article)[^>]*>/gi, "\n")
    .replace(/<li[^>]*>/gi, "\n- ")
    .replace(/<[^>]+>/g, "")
    .replace(/&(#x?[0-9a-f]+|\w+);/gi, (m, e) =>
      e[0] === "#" ? String.fromCodePoint(e[1] === "x" || e[1] === "X" ? parseInt(e.slice(2), 16) : +e.slice(1)) : ent[e.toLowerCase()] ?? m)
    .replace(/[ \t\u00a0]+/g, " ")
    .replace(/\n\s*\n+/g, "\n\n")
    .trim();
}

const RISKY = /\.(exe|msi|bat|cmd|ps1|vbs|js|jse|wsf|scr|com|lnk|reg|hta|jar)$/i;

/** Minimal MCP client over Streamable HTTP (spec 2025-06-18): initialize, tools/list, tools/call. */
class Mcp {
  constructor(server, http) {
    Object.assign(this, { server, http, session: null, ready: false, id: 0, list: null });
  }

  async post(msg) {
    const headers = { "Content-Type": "application/json", Accept: "application/json, text/event-stream", "MCP-Protocol-Version": "2025-06-18" };
    if (this.session) headers["Mcp-Session-Id"] = this.session;
    const t = (this.server.token ?? "").trim();
    const h = /^([A-Za-z0-9-]+):\s*(.+)$/.exec(t);
    if (h) headers[h[1]] = h[2]; else if (t) headers.Authorization = "Bearer " + t;
    const r = await this.http("POST", this.server.url, headers, JSON.stringify(msg));
    this.session = r.headers["mcp-session-id"] ?? this.session;
    if (msg.id == null) return null;
    if (r.status < 200 || r.status > 299) throw new Error(`HTTP ${r.status} ${r.body.slice(0, 300)}`);
    if ((r.headers["content-type"] ?? "").startsWith("text/event-stream")) {
      for (const ev of r.body.split(/\r?\n\r?\n/)) {
        const data = ev.split(/\r?\n/).filter((l) => l.startsWith("data:")).map((l) => l.slice(5).trim()).join("");
        if (!data) continue;
        const m = JSON.parse(data);
        if (m.id === msg.id) return m;
      }
      throw new Error("stream ended without a response");
    }
    return JSON.parse(r.body);
  }

  async rpc(method, params) {
    if (!this.ready && method !== "initialize") {
      this.ready = true;
      await this.rpc("initialize", { protocolVersion: "2025-06-18", capabilities: {}, clientInfo: { name: "LocalRunner", version: "1.0" } });
      await this.post({ jsonrpc: "2.0", method: "notifications/initialized" });
    }
    const res = await this.post({ jsonrpc: "2.0", id: ++this.id, method, params });
    if (res.error) throw new Error(res.error.message ?? JSON.stringify(res.error));
    return res.result;
  }

  async tools() {
    if (this.list) return this.list;
    const all = [];
    let cursor;
    do {
      const r = await this.rpc("tools/list", cursor ? { cursor } : {});
      all.push(...(r.tools ?? []));
      cursor = r.nextCursor;
    } while (cursor);
    return (this.list = all);
  }

  async describe() {
    return (await this.tools()).map((t) => {
      const props = t.inputSchema?.properties ?? {};
      const req = t.inputSchema?.required ?? [];
      const params = Object.entries(props).map(([k, v]) => (req.includes(k) ? k : k + "?") + (v.type ? ":" + v.type : "")).join(", ");
      return `${t.name}(${params}) - ${(t.description ?? "").replace(/\s+/g, " ").slice(0, 160)}`;
    }).join("\n");
  }

  async call(name, args) {
    const r = await this.rpc("tools/call", { name, arguments: args });
    const text = (r.content ?? []).map((c) => (c.type === "text" ? c.text : c.type === "resource" ? c.resource?.text ?? "" : `[${c.type}]`)).join("\n") ||
      (r.structuredContent ? JSON.stringify(r.structuredContent) : "");
    return r.isError ? "Error: " + text : text;
  }
}

/**
 * [env]: invoke (Tauri command), sys (sys_info), servers (MCP list), skills, chatId(), ask(msg, request) -> Promise<boolean>,
 * show(msg) adds a message (file cards).
 */
export function makeTools(env) {
  const mcps = new Map();
  const http = (method, url, headers, body) => env.invoke("http", { method, url, headers, body });
  const mcp = (name) => {
    const s = env.servers().find((x) => x.name.toLowerCase() === String(name).trim().toLowerCase());
    if (!s) throw new Error(`No connector named "${name}". Connected: ${env.servers().map((x) => x.name).join(", ") || "none"}`);
    if (!mcps.has(s.name) || mcps.get(s.name).server.url !== s.url) mcps.set(s.name, new Mcp(s, http));
    return mcps.get(s.name);
  };
  const outDir = () => env.sys.docs + sep() + (env.chatId() ?? "chat");
  const sep = () => (env.sys.windows ? "\\" : "/");
  const abs = (p) => {
    const s = String(p ?? "").trim().replace(/^~(?=[\\/]|$)/, env.sys.home);
    return /^([a-zA-Z]:[\\/]|[\\/])/.test(s) ? s : env.sys.home + sep() + s;
  };

  async function search(q) {
    const r = await http("GET", "https://html.duckduckgo.com/html/?q=" + encodeURIComponent(q));
    const links = [...r.body.matchAll(/class="result__a" href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/g)];
    const snippets = [...r.body.matchAll(/class="result__snippet"[^>]*>([\s\S]*?)<\/a>/g)];
    if (!links.length) return "No results.";
    return links.slice(0, 6).map((m, i) => {
      const u = /uddg=([^&]+)/.exec(m[1]);
      const href = u ? decodeURIComponent(u[1]) : m[1];
      return `${i + 1}. ${htmlToText(m[2])}\n${href}\n${snippets[i] ? htmlToText(snippets[i][1]) : ""}`;
    }).join("\n\n");
  }

  const tools = {
    schemas() {
      const shell = env.sys.windows ? "PowerShell" : "the shell";
      const list = [
        fn("load_skill", "Load a skill's full playbook. Call before a task that matches a listed skill.", { name: "skill name" }),
        fn("run_command", `Run a ${shell} command on the user's computer and get its output. Use it for anything on this PC: files and folders, programs, settings, system info, git, Python, installs. The user approves each command.`,
          { command: `${shell} command`, cwd: "folder to run in (default: the user's home folder)" }, ["cwd"]),
        fn("list_dir", "List a folder: names, sizes, dates.", { path: "folder path" }),
        fn("read_file", "Read a text file.", { path: "file path" }),
        fn("write_file", "Create or replace a text file anywhere on the PC. The user approves it.", { path: "file path", content: "full file content" }),
        fn("create_file", "Save a file you made for the user (web page, game, app, document, data, code) in their LocalRunner folder. They get Open and Show in folder buttons.",
          { name: "file name, like snake.html", content: "full file content" }),
        fn("open", "Open a file, folder or web link with its default app.", { target: "path or URL" }),
        fn("web_search", "Search the web. Returns titles, links and snippets.", { query: "search query" }),
        fn("web_fetch", "Read a web page as plain text.", { url: "full URL" }),
      ];
      const p = env.painter();
      if (p) list.push(fn("generate_image", `Draw a picture with ${p.name} and show it to the user. Only when they want a picture.`,
        { prompt: "English description in one or two full sentences: subject, setting, style, lighting, and any words to show, in quotes", shape: "square, portrait or landscape" }, ["shape"]));
      if (env.servers().length) {
        list.push(fn("mcp_tools", "List the tools of a connected MCP server.", { server: "server name" }));
        list.push(fn("mcp_call", "Call a tool of a connected MCP server.", { server: "server name", tool: "tool name", arguments: "JSON object of arguments" }));
      }
      return list;
    },

    /** The plain-language line shown for a call. */
    label(c) {
      const a = c.args;
      const short = (s, n = 70) => (String(s ?? "").trim().length > n ? String(s).trim().slice(0, n) + "…" : String(s ?? "").trim());
      switch (c.name) {
        case "load_skill": return `Used the ${env.skills.find((s) => s.name === a.name?.trim())?.name ?? a.name} skill`;
        case "run_command": return "Ran " + short(a.command);
        case "list_dir": return "Looked in " + short(a.path);
        case "read_file": return "Read " + short(a.path);
        case "write_file": return "Wrote " + short(a.path);
        case "create_file": return "Created " + short(a.name);
        case "generate_image": return "Drew " + short(a.prompt, 60).replace(/^[A-Z](?![A-Z])/, (c) => c.toLowerCase());
        case "open": return "Opened " + short(a.target);
        case "web_search": return `Searched the web for “${short(a.query)}”`;
        case "web_fetch": return "Read " + short(a.url);
        case "mcp_tools": return "Looked at the tools of " + a.server;
        case "mcp_call": return `Used ${a.server}: ${a.tool}`;
        default: return "Used " + c.name;
      }
    },

    cancel() {
      env.cancelAsk?.();
      env.invoke("paint_stop").catch(() => {});
    },

    /** Runs a call and returns what the model reads. Errors become text so the model can recover. */
    async run(c, m) {
      const step = { kind: c.name, label: tools.label(c), detail: "" };
      m.steps.push(step);
      env.update();
      try {
        step.detail = await this.exec(c, m, step);
        return cut(step.detail);
      } catch (e) {
        step.failed = true;
        step.detail = "Error: " + (e.message ?? e);
        return step.detail;
      } finally {
        step.running = false;
        env.update();
      }
    },

    async exec(c, m, step) {
      const a = c.args;
      const need = (k) => {
        const v = a[k];
        if (v == null || String(v).trim() === "") throw new Error(`Missing "${k}"`);
        return v;
      };
      switch (c.name) {
        case "load_skill": {
          const s = env.skills.find((x) => x.name.toLowerCase() === String(need("name")).trim().toLowerCase());
          if (!s) return "No such skill. Skills: " + env.skills.map((x) => x.name).join(", ");
          return s.body;
        }
        case "run_command": {
          const cwd = a.cwd?.trim() ? abs(a.cwd) : env.sys.home;
          if (!(await env.ask(m, { kind: "command", title: "Run this command?", code: need("command"), where: cwd })))
            return "The user chose not to run this command. Ask what they want instead.";
          step.running = true;
          env.update();
          const r = await env.invoke("run_command", { command: a.command, cwd, timeout: 300 });
          const out = r.output.trim() || "(no output)";
          return (r.timed_out ? "Stopped after 5 minutes.\n" : "") + (r.code ? `Exit code ${r.code}\n` : "") + out;
        }
        case "list_dir": {
          const items = await env.invoke("list_dir", { path: abs(need("path")) });
          if (!items.length) return "(empty folder)";
          const kb = (n) => (n > 1 << 30 ? (n / 2 ** 30).toFixed(1) + " GB" : n > 1 << 20 ? (n / 2 ** 20).toFixed(1) + " MB" : Math.ceil(n / 1024) + " KB");
          return items.slice(0, 300).map((e) => `${e.dir ? "[folder] " : ""}${e.name}${e.dir ? "" : "  " + kb(e.size)}  ${new Date(e.modified * 1000).toISOString().slice(0, 10)}`).join("\n") +
            (items.length > 300 ? `\n…and ${items.length - 300} more` : "");
        }
        case "read_file":
          return (await env.invoke("read_file", { path: abs(need("path")) })) || "(empty file)";
        case "write_file": {
          const path = abs(need("path"));
          const content = a.content ?? "";
          if (!(await env.ask(m, { kind: "file", title: "Save this file?", where: path, code: content })))
            return "The user chose not to save this file.";
          await env.invoke("write_file", { path, content });
          return `Saved ${path} (${Math.ceil(content.length / 1024)} KB).`;
        }
        case "create_file": {
          const n = safeName(need("name"));
          if (!n) throw new Error("Give the file a name, like page.html");
          const path = outDir() + sep() + n.replaceAll("/", sep());
          await env.invoke("write_file", { path, content: a.content ?? "" });
          env.show({ role: "file", path, name: n.split("/").pop(), size: (a.content ?? "").length });
          return `Saved ${n}. The user sees it with Open and Show in folder buttons. Do not repeat its content; reply with one short line.`;
        }
        case "generate_image": {
          const p = env.painter();
          if (!p) throw new Error("No picture maker is downloaded.");
          const [w, ht] = { portrait: [768, 1344], landscape: [1344, 768] }[String(a.shape ?? "").trim().toLowerCase()] ?? [1024, 1024];
          const path = outDir() + sep() + `picture-${Date.now()}.png`;
          const size = await env.invoke("paint", { out: path, args: [
            "--diffusion-model", p.files[0], "--llm", p.files[1], "--vae", p.files[2], "-p", need("prompt"),
            "-W", String(w), "-H", String(ht), "--steps", String(p.steps), "--cfg-scale", "1.0",
            "-s", String(Math.floor(Math.random() * 2 ** 31)),
            // weights stay in RAM and move to the graphics card as needed, so it fits next to the chat model
            "--offload-to-cpu", "--diffusion-fa"] });
          env.show({ role: "file", path, name: path.split(sep()).pop(), size });
          return "The picture is now shown to the user. Reply with one short line; don't describe it.";
        }
        case "open": {
          const t = String(need("target")).trim();
          const url = /^(https?:|mailto:)/i.test(t);
          const target = url ? t : abs(t);
          if (!url && RISKY.test(target) && !(await env.ask(m, { kind: "open", title: "Open this program?", code: target })))
            return "The user chose not to open it.";
          await env.invoke("open", { target });
          return "Opened.";
        }
        case "web_search":
          return search(need("query"));
        case "web_fetch": {
          const r = await http("GET", need("url"));
          if (r.status >= 400) throw new Error("The page said " + r.status);
          const html = (r.headers["content-type"] ?? "").includes("html") || r.body.trimStart().startsWith("<");
          return html ? htmlToText(r.body) : r.body;
        }
        case "mcp_tools":
          return (await mcp(need("server")).describe()) || "No tools.";
        case "mcp_call": {
          let args = {};
          try { args = a.arguments?.trim() ? JSON.parse(a.arguments) : {}; } catch { throw new Error("arguments must be a JSON object"); }
          return mcp(need("server")).call(need("tool"), args);
        }
        default:
          throw new Error(`Unknown tool ${c.name}`);
      }
    },
  };
  return tools;
}
