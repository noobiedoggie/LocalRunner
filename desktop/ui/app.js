// LocalRunner for PCs: screens and state. The agent lives in agent.js, the PC tools in tools.js,
// and the native side (engine, downloads, commands, files) in src-tauri/src/main.rs.
import { Agent, Qwen4, Qwen35, parseSkill } from "./agent.js";
import { makeTools } from "./tools.js";
import { marked } from "./vendor/marked.js";
import DOMPurify from "./vendor/purify.js";

const invoke = (cmd, args = {}) => window.__TAURI__.core.invoke(cmd, args);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const HF = "https://huggingface.co/unsloth/";
const qwen4 = (q) => [1, 2].map((i) => `${HF}Qwen4-35B-A3B-GGUF/resolve/main/${q}/Qwen4-35B-A3B-${q}-0000${i}-of-00002.gguf`);
// [ram] is the RAM (GiB) a PC needs for it to be the recommendation; the second Qwen4 part is an n-gram
// table read row by row from disk, so it costs disk space, not RAM
const BRAINS = [
  { id: "qwen4-q4", name: "Qwen4 35B", about: "The smartest AI that fits a PC. For 32 GB of RAM or more.", ram: 30, size: 36.24e9, format: Qwen4, urls: qwen4("UD-Q4_K_XL") },
  { id: "qwen4-q2", name: "Qwen4 35B compact", about: "The same AI, compressed to fit 16 GB of RAM.", ram: 15, size: 23.4e9, format: Qwen4, urls: qwen4("UD-IQ2_XXS") },
  { id: "qwen35-9b", name: "Qwen3.5 9B", about: "Fast and light. For PCs with 8 GB of RAM.", ram: 0, size: 5.68e9, format: Qwen35, urls: [`${HF}Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_K_M.gguf`] },
];
// Picture makers: urls are [diffusion model, text encoder, VAE]. Files with the same name are shared and download once.
const QWEN3_4B = `${HF}Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf`;
const FLUX2_VAE = "https://huggingface.co/Comfy-Org/Flux-2-Klein-4B/resolve/main/split_files/vae/flux2-vae.safetensors";
const LJ = "https://huggingface.co/leejet/";
const PAINTERS = [
  { id: "zimage", name: "Z-Image Turbo", about: "The best pictures: photo realism, fine detail and text.", steps: 8, size: 9.42e9,
    urls: [`${LJ}Z-Image-Turbo-GGUF/resolve/main/z_image_turbo-Q8_0.gguf`, QWEN3_4B, "https://huggingface.co/Comfy-Org/Z-Image-Turbo/resolve/main/split_files/vae/ae.safetensors"] },
  { id: "klein4b", name: "FLUX.2 klein 4B", about: "The fastest. Sharp pictures with readable text.", steps: 4, size: 7.14e9,
    urls: [`${LJ}FLUX.2-klein-4B-GGUF/resolve/main/flux-2-klein-4b-Q8_0.gguf`, QWEN3_4B, FLUX2_VAE] },
  { id: "klein9b", name: "FLUX.2 klein 9B", about: "The strongest FLUX, for graphics cards with 12 GB or more. Personal use only.", steps: 4, size: 10.99e9,
    urls: [`${LJ}FLUX.2-klein-9B-GGUF/resolve/main/flux-2-klein-9b-Q4_0.gguf`, `${HF}Qwen3-8B-GGUF/resolve/main/Qwen3-8B-Q4_K_M.gguf`, FLUX2_VAE] },
];
const MODELS = [...BRAINS, ...PAINTERS];
const PRESETS = [
  { name: "DeepWiki", url: "https://mcp.deepwiki.com/mcp", about: "Ask about any public GitHub repo" },
  { name: "Context7", url: "https://mcp.context7.com/mcp", about: "Up-to-date docs for code libraries" },
  { name: "Exa", url: "https://mcp.exa.ai/mcp", about: "Web search made for AI" },
  { name: "Cloudflare Docs", url: "https://docs.mcp.cloudflare.com/mcp", about: "Cloudflare developer docs" },
];
const IDEAS = ["What's taking up space on my PC?", "Clean up my Downloads folder", "Code me a snake game", "What's new in AI this week?"];

const S = {
  sys: null,
  skills: [],
  set: { brain: null, think: false, expand: true, askFirst: true, ctx: 32768, servers: [], ...JSON.parse(localStorage.getItem("lr") ?? "{}") },
  chats: [],
  chatId: null,
  agent: null,
  llm: null,
  engine: "off", // off | starting | ready | error
  engineError: "",
  files: {}, // brain id -> { ready, partial }
  downloading: new Set(),
  dl: {}, // brain id -> { got, total, error, speed }
  settings: false,
  allowAll: false,
};
const saveSet = () => localStorage.setItem("lr", JSON.stringify(S.set));
const brain = () => BRAINS.find((b) => b.id === S.set.brain);
/** The chosen picture maker if downloaded, else any downloaded one. */
const painter = () => PAINTERS.find((p) => p.id === S.set.painter && ready(p)) ?? PAINTERS.find(ready);
const sep = () => (S.sys.windows ? "\\" : "/");
const fileName = (url) => url.split("/").pop();
const modelPath = (url) => S.sys.models + sep() + fileName(url);
const gb = (n) => (n >= 1e9 ? (n / 1e9).toFixed(n >= 1e10 ? 0 : 1) + " GB" : Math.max(1, Math.round(n / 1e6)) + " MB");

// ---------- icons (Lucide, ISC license) ----------
const ICONS = {
  plus: '<path d="M5 12h14M12 5v14"/>',
  settings: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/>',
  up: '<path d="M12 19V5M5 12l7-7 7 7"/>',
  stop: '<rect x="7" y="7" width="10" height="10" rx="1.5" fill="currentColor"/>',
  book: '<path d="M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2zM22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z"/>',
  search: '<circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/>',
  globe: '<circle cx="12" cy="12" r="10"/><path d="M2 12h20M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>',
  terminal: '<path d="m4 17 6-6-6-6M12 19h8"/>',
  folder: '<path d="M4 20h16a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.93a2 2 0 0 1-1.66-.9l-.82-1.2A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13c0 1.1.9 2 2 2z"/>',
  file: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6M16 13H8M16 17H8M10 9H8"/>',
  code: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6M10 12l-2 2 2 2M14 12l2 2-2 2"/>',
  pen: '<path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z"/>',
  open: '<path d="M15 3h6v6M10 14 21 3M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/>',
  plug: '<path d="M12 22v-5M9 8V2M15 8V2M18 8v5a4 4 0 0 1-4 4h-4a4 4 0 0 1-4-4V8z"/>',
  bulb: '<path d="M9 18h6M10 22h4M15.09 14c.18-.98.65-1.74 1.41-2.5A4.65 4.65 0 0 0 18 8 6 6 0 0 0 6 8c0 1 .23 2.23 1.5 3.5A4.61 4.61 0 0 1 8.91 14"/>',
  list: '<path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01"/>',
  right: '<path d="m9 18 6-6-6-6"/>',
  down: '<path d="m6 9 6 6 6-6"/>',
  copy: '<rect x="9" y="9" width="13" height="13" rx="2"/><path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"/>',
  check: '<path d="M20 6 9 17l-5-5"/>',
  x: '<path d="M18 6 6 18M6 6l12 12"/>',
  download: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3"/>',
  cpu: '<rect x="4" y="4" width="16" height="16" rx="2"/><rect x="9" y="9" width="6" height="6"/><path d="M15 2v2M15 20v2M2 15h2M2 9h2M20 15h2M20 9h2M9 2v2M9 20v2"/>',
  trash: '<path d="M3 6h18M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6m3 0V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2"/>',
  loader: '<path d="M21 12a9 9 0 1 1-6.219-8.56"/>',
  shield: '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>',
  lock: '<rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/>',
  zip: '<path d="M21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16z"/><path d="M3.27 6.96 12 12.01l8.73-5.05M12 22.08V12"/>',
  image: '<rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="9" cy="9" r="2"/><path d="m21 15-3.1-3.1a2 2 0 0 0-2.8 0L6 21"/>',
};
function icon(name, cls = "") {
  const t = document.createElement("template");
  t.innerHTML = `<svg class="i ${cls}" viewBox="0 0 24 24">${ICONS[name]}</svg>`;
  return t.content.firstChild;
}

/** h("div.a.b", {onclick}, ...children): tiny element builder; strings become text, never HTML. */
function h(tag, props, ...kids) {
  const [name, ...cls] = tag.split(".");
  const el = document.createElement(name || "div");
  if (cls.length) el.className = cls.join(" ");
  if (props && (typeof props !== "object" || props instanceof Node || Array.isArray(props))) kids.unshift(props);
  else if (props) for (const [k, v] of Object.entries(props)) {
    if (k.startsWith("on")) el.addEventListener(k.slice(2), v);
    else if (k === "class") el.className += " " + v;
    else if (v != null && v !== false) el.setAttribute(k, v === true ? "" : v);
  }
  for (const k of kids.flat(9)) if (k != null && k !== false) el.append(k instanceof Node ? k : String(k));
  return el;
}

// ---------- markdown ----------
marked.setOptions({ gfm: true, breaks: false });
function md(text) {
  const el = h("div.md");
  el.innerHTML = DOMPurify.sanitize(marked.parse(text));
  for (const pre of el.querySelectorAll("pre")) {
    const code = pre.querySelector("code");
    const lang = (code?.className.match(/language-(\S+)/) ?? [])[1] ?? "";
    const box = h("div.code", h("div.head", h("span", lang), copyBtn(() => code?.textContent ?? pre.textContent)));
    pre.replaceWith(box);
    box.append(pre);
  }
  return el;
}
function copyBtn(get, label = "Copy") {
  const b = h("button.mini", icon("copy"), label);
  b.onclick = async () => {
    await navigator.clipboard.writeText(get());
    b.replaceChildren(icon("check"), "Copied");
    setTimeout(() => b.replaceChildren(icon("copy"), label), 1500);
  };
  return b;
}
document.addEventListener("click", (e) => {
  const a = e.target.closest?.(".md a[href]");
  if (!a) return;
  e.preventDefault();
  if (/^(https?:|mailto:)/i.test(a.getAttribute("href"))) invoke("open", { target: a.getAttribute("href") });
});

// ---------- the AI engine ----------
async function refreshFiles() {
  const paths = MODELS.flatMap((b) => b.urls.flatMap((u) => [modelPath(u), modelPath(u) + ".part"]));
  const sizes = await invoke("file_sizes", { paths });
  let i = 0;
  for (const b of MODELS) {
    const f = b.urls.map(() => ({ done: sizes[i++] != null, part: sizes[i++] != null }));
    S.files[b.id] = { ready: f.every((x) => x.done), partial: f.some((x) => x.part) };
  }
}
const ready = (b) => !!b && S.files[b.id]?.ready;

async function startEngine() {
  const b = brain();
  if (!ready(b)) return;
  S.engine = "starting";
  S.engineError = "";
  S.llm = null;
  render();
  try {
    const r = await invoke("engine_start", { model: modelPath(b.urls[0]), ctx: S.set.ctx });
    const url = `http://127.0.0.1:${r.port}`;
    for (;;) {
      await sleep(500);
      const st = await invoke("engine_status");
      if (!st.running) throw new Error(st.log || "The AI engine stopped.");
      const ok = await fetch(url + "/health").then((x) => x.ok, () => false);
      if (ok) break;
    }
    S.llm = { url, key: r.key };
    S.engine = "ready";
  } catch (e) {
    S.engine = "error";
    S.engineError = String(e.message ?? e);
  }
  render();
}

// ---------- downloads ----------
async function getBrain(b) {
  const left = b.size * (1 - (S.dl[b.id]?.got ?? 0) / b.size);
  if (S.sys.free && S.sys.free < left) {
    S.dl[b.id] = { ...S.dl[b.id], error: `Not enough disk space: needs ${gb(left)}, ${gb(S.sys.free)} free.` };
    return render();
  }
  if (BRAINS.includes(b) ? !ready(brain()) : !painter()) S.set[BRAINS.includes(b) ? "brain" : "painter"] = b.id;
  saveSet();
  S.downloading.add(b.id);
  S.dl[b.id] = { got: 0, total: b.size, speed: 0, error: null };
  for (const u of b.urls) await invoke("download", { url: u, name: fileName(u) });
  render();
}
async function pauseBrain(b) {
  for (const u of b.urls) await invoke("download_stop", { name: fileName(u) });
  S.downloading.delete(b.id);
  await refreshFiles();
  render();
}
async function removeBrain(b) {
  if (!confirm(`Delete ${b.name} from this PC? You can download it again later.`)) return;
  await pauseBrain(b);
  const shared = new Set(MODELS.filter((x) => x !== b && ready(x)).flatMap((x) => x.urls.map(fileName)));
  for (const u of b.urls) if (!shared.has(fileName(u))) for (const x of ["", ".part", ".map"]) await invoke("delete_file", { path: modelPath(u) + x });
  await refreshFiles();
  render();
}
async function pollDownloads() {
  if (!S.downloading.size) return;
  const st = await invoke("downloads");
  for (const id of [...S.downloading]) {
    const b = MODELS.find((x) => x.id === id);
    const parts = b.urls.map((u) => st[modelPath(u)]);
    const got = parts.reduce((s, p) => s + (p?.got ?? 0), 0);
    const total = parts.reduce((s, p, i) => s + (p?.total || (i === 0 ? b.size : 0)), 0) || b.size;
    const prev = S.dl[id] ?? {};
    const speed = prev.got != null && got >= prev.got ? (prev.speed ? prev.speed * 0.7 + (got - prev.got) * 0.3 : got - prev.got) : 0;
    const error = parts.find((p) => p?.error)?.error ?? null;
    S.dl[id] = { got, total: Math.max(total, b.size * 0.98), speed, error };
    if (error || parts.every((p) => p?.done)) {
      S.downloading.delete(id);
      await refreshFiles();
      if (id === S.set.brain && ready(b)) startEngine();
      else if (PAINTERS.includes(b) && ready(b) && !S.agent.busy) S.agent = newAgent(S.agent.msgs);  // adds generate_image
    }
  }
  render();
}
setInterval(pollDownloads, 1000);

function eta(left, speed) {
  if (speed <= 0) return "";
  const s = left / speed;
  return s < 60 ? "less than a minute left" : s < 3600 ? `${Math.ceil(s / 60)} min left` : `${Math.floor(s / 3600)} h ${Math.round((s % 3600) / 60)} min left`;
}

// ---------- chats ----------
const chatsDir = () => S.sys.data + sep() + "chats";
const chatFile = (id) => chatsDir() + sep() + id + ".json";

function instructions() {
  const s = S.sys;
  const shell = s.windows ? "PowerShell" : "shell";
  let t = `You are LocalRunner, a private assistant running on the user's own computer (${s.os}). You can use this computer through tools.

Rules:
- Answer directly and concisely. Go deep only when asked. Use Markdown lists, tables and code blocks when they help.
- Skills are expert playbooks. When a request matches a skill below, call load_skill with its name FIRST, then follow it. Usually one skill is enough. Never load skills for small talk or simple facts.
- To do things on this computer (files, folders, programs, settings, system info, git, Python, installs), use run_command with ${shell} commands. Look before you change things: list_dir and read_file. Edit files with write_file. The user approves each command and file change, so just call the tool; don't ask for permission in text.
- Never delete, overwrite, uninstall or change system settings unless the user clearly asked for it.
- Use web_search for current or unknown facts and web_fetch to read a page.${painter() ? "\n- When the user asks for a picture, photo, poster or illustration, call generate_image. Make it only once per request." : ""}
- When the user wants something to run, open or keep (a game, web page, app, document, data), deliver it with create_file: one self-contained .html with inline CSS and JS for anything visual or interactive. Then reply in one or two lines.
- Never invent tool results, file contents, links or numbers. If unsure, say so.
- Reply in the user's language.

Home folder: ${s.home}
Today is ${new Date().toISOString().slice(0, 10)}.

Skills: ${S.skills.map((x) => x.name).join(", ")}`;
  if (S.set.servers.length) t += "\n\nConnected MCP servers (use mcp_tools to see their tools, then mcp_call):\n" + S.set.servers.map((x) => "- " + x.name).join("\n");
  return t;
}

let pendingAsk = null;
function newAgent(msgs = []) {
  const settings = { get think() { return S.set.think; }, get expand() { return S.set.expand; }, get ctx() { return S.set.ctx; } };
  const tools = makeTools({
    invoke, sys: S.sys, skills: S.skills, servers: () => S.set.servers, chatId: () => S.chatId,
    painter: () => { const p = painter(); return p && { name: p.name, steps: p.steps, files: p.urls.map(modelPath) }; },
    update: () => render(),
    show: (m) => { a.msgs.push(m); render(); },
    ask: (m, req) => {
      if (!S.set.askFirst || S.allowAll) return Promise.resolve(true);
      return new Promise((resolve) => {
        m.ask = { ...req, resolve: (ok) => { m.ask = null; pendingAsk = null; resolve(ok); render(); } };
        pendingAsk = m.ask.resolve;
        render();
      });
    },
    cancelAsk: () => pendingAsk?.(false),
  });
  const a = new Agent({
    format: (brain() ?? BRAINS[2]).format, instructions, tools, skills: S.skills, settings,
    update: (final) => { render(); if (final) saveChat(); },
  });
  if (msgs.length) a.load(msgs);
  return a;
}

async function saveChat() {
  const a = S.agent;
  if (!a.msgs.length || !S.chatId) return;
  const title = (a.msgs.find((m) => m.role === "user")?.text ?? "Chat").split("\n")[0].slice(0, 80);
  const msgs = a.msgs.map(({ ask, writing, _open, ...m }) => ({ ...m, steps: m.steps?.map(({ running, ...s }) => s) }));
  await invoke("write_file", { path: chatFile(S.chatId), content: JSON.stringify({ id: S.chatId, title, msgs }) });
  S.chats = [{ id: S.chatId, title, time: Date.now() }, ...S.chats.filter((c) => c.id !== S.chatId)];
  await invoke("write_file", { path: chatsDir() + sep() + "index.json", content: JSON.stringify(S.chats) });
  render();
}

function newChat() {
  if (S.agent?.busy) return;
  S.chatId = null;
  S.allowAll = false;
  S.agent = newAgent();
  render();
  setTimeout(() => input.focus());
}

async function openChat(id) {
  if (S.agent?.busy || id === S.chatId) return;
  try {
    const c = JSON.parse(await invoke("read_file", { path: chatFile(id), max: 50_000_000 }));
    S.chatId = id;
    S.allowAll = false;
    S.agent = newAgent(c.msgs);
  } catch {
    S.chats = S.chats.filter((c) => c.id !== id);
  }
  render();
}

async function deleteChat(id) {
  if (id === S.chatId) newChat();
  S.chats = S.chats.filter((c) => c.id !== id);
  await invoke("delete_file", { path: chatFile(id) });
  await invoke("write_file", { path: chatsDir() + sep() + "index.json", content: JSON.stringify(S.chats) });
  render();
}

function send(text) {
  const a = S.agent;
  if (!text.trim() || a.busy || S.engine !== "ready") return;
  S.chatId ??= String(Date.now());
  input.value = "";
  grow();
  a.send(text, S.llm);
}

// ---------- views ----------
const input = h("textarea", { rows: 1, placeholder: "Ask anything, or tell it what to do on your PC" });
function grow() {
  input.style.height = "auto";
  input.style.height = Math.min(input.scrollHeight, 240) + "px";
}
input.addEventListener("input", () => { grow(); render(); });
input.addEventListener("keydown", (e) => {
  if (e.key === "Enter" && !e.shiftKey && !e.isComposing) {
    e.preventDefault();
    send(input.value);
  }
});

function composer() {
  const a = S.agent;
  const can = S.engine === "ready" && input.value.trim() && !a.busy;
  return h("div.composer-wrap",
    h("div.composer", input,
      h("div.row",
        h("button.chip" + (S.set.think ? ".on" : ""), { onclick: () => { S.set.think = !S.set.think; saveSet(); render(); } }, icon("bulb"), "Think deeper"),
        a.busy
          ? h("button.send", { title: "Stop", onclick: () => a.stop() }, icon("stop"))
          : h("button.send", { title: "Send", disabled: !can, onclick: () => send(input.value) }, icon("up")))),
    h("div.foot", "Runs on this PC. The AI can make mistakes; check important answers."));
}

function sidebar() {
  return h("aside.side",
    h("div.brand", h("img", { src: "logo.png", alt: "" }), "LocalRunner"),
    h("button.newchat", { onclick: newChat }, icon("plus"), "New chat"),
    S.chats.length ? h("div.recents", "Recents") : null,
    h("div.chats", S.chats.map((c) =>
      h("div.chat" + (c.id === S.chatId ? ".on" : ""), { onclick: () => openChat(c.id), title: c.title },
        h("span", c.title),
        h("button.del", { title: "Delete", onclick: (e) => { e.stopPropagation(); deleteChat(c.id); } }, icon("x"))))),
    h("button.navbtn", { onclick: () => { S.settings = true; render(); } }, icon("settings"), "Settings"));
}

function subtitle() {
  const b = brain();
  if (S.engine === "starting") return "Starting the AI…";
  if (S.engine === "error") return "The AI couldn't start";
  return b ? `${b.name} · on this PC` : "";
}

const STEP_ICONS = { load_skill: "book", run_command: "terminal", list_dir: "folder", read_file: "file", write_file: "pen", create_file: "code", generate_image: "image", open: "open", web_search: "search", web_fetch: "globe" };

function fold(m, key, ico, label, body, live) {
  m._open ??= {};
  const open = m._open[key];
  return h("div.fold" + (live ? ".live" : ""),
    h("button", { onclick: () => { m._open[key] = !open; S.dirty.add(m); render(); } }, icon(ico), h("span", label), icon(open ? "down" : "right")),
    open || live ? h("div.body", open ? body : body.slice(-400)) : null);
}

function stepRow(m, s, i) {
  m._open ??= {};
  const open = m._open["s" + i];
  return h("div.step" + (s.failed ? ".failed" : ""),
    h("button", { onclick: () => { if (s.detail) { m._open["s" + i] = !open; S.dirty.add(m); render(); } } },
      h("span.tile", s.running ? icon("loader", "spin") : icon(STEP_ICONS[s.kind] ?? "plug")), h("span", s.label),
      s.detail ? icon(open ? "down" : "right") : null),
    open ? h("pre", s.detail.slice(0, 20000)) : null);
}

function askCard(q) {
  const kind = { command: "terminal", file: "pen", open: "open" }[q.kind] ?? "shield";
  return h("div.ask",
    h("h4", icon(kind), q.title),
    h("pre", q.code.length > 4000 ? q.code.slice(0, 4000) + "\n…" : q.code),
    q.where ? h("div.where", (q.kind === "command" ? "In " : "") + q.where) : null,
    h("div.row",
      h("button.btn.primary", { onclick: () => q.resolve(true) }, q.kind === "command" ? "Run" : q.kind === "file" ? "Save" : "Open"),
      h("button.btn.ghost", { onclick: () => q.resolve(false) }, "Don't"),
      h("button.btn.text", { onclick: () => { S.allowAll = true; q.resolve(true); } }, "Allow everything in this chat")));
}

function fileCard(m) {
  const ext = (m.name.split(".").pop() ?? "").toLowerCase();
  const ico = ["html", "htm", "js", "py", "css", "json", "ts", "java", "c", "cpp", "rs", "go", "sh", "ps1"].includes(ext) ? "code"
    : ext === "zip" ? "zip" : ["png", "jpg", "jpeg", "gif", "svg", "webp"].includes(ext) ? "image" : "file";
  const kind = { html: "Web page", htm: "Web page", svg: "Drawing", md: "Document", txt: "Text", csv: "Spreadsheet", json: "Data", zip: "Zip archive", py: "Python script" }[ext] ?? (ext.toUpperCase() + " file");
  return h("div.file",
    h("div.tile", icon(ico)),
    h("div.meta", h("b", m.name), h("small", `${kind} · ${m.size > 1024 ? Math.ceil(m.size / 1024) + " KB" : m.size + " bytes"}`)),
    h("button.btn.ghost", { onclick: () => invoke("open", { target: m.path }) }, icon("open"), "Open"),
    h("button.btn.text", { onclick: () => invoke("open", { target: m.path, reveal: true }) }, "Show in folder"));
}

function msgView(m, live, last) {
  if (m.role === "user") return h("div.user", h("div", m.text));
  if (m.role === "file") return /\.(png|jpe?g|webp)$/i.test(m.name)
    ? h("div.pic", h("img", { src: window.__TAURI__.core.convertFileSrc(m.path), alt: m.name, onclick: () => invoke("open", { target: m.path }) }), fileCard(m))
    : fileCard(m);
  return h("div.bot",
    m.thought ? fold(m, "t", "bulb", live && !m.text && !m.plan ? "Thinking…" : "Thought process", m.thought, live && !m.text && !m.plan) : null,
    m.plan ? fold(m, "p", "list", live && m.planning ? "Writing a detailed prompt…" : "Detailed prompt", m.plan, live && m.planning) : null,
    (m.steps ?? []).map((s, i) => stepRow(m, s, i)),
    m.ask ? askCard(m.ask) : null,
    live && m.writing ? h("div.step", h("button", h("span.tile", icon("loader", "spin")), h("span", m.writing))) : null,
    m.text ? md(m.text) : null,
    m.text && last && !live ? h("div", copyBtn(() => m.text)) : null);
}

// message elements are rebuilt only when their content changed, so text selection and scrolling survive streaming
const cache = new WeakMap();
S.dirty = new Set();
function messages() {
  const a = S.agent;
  const els = a.msgs.map((m, i) => {
    const live = a.busy && i === a.msgs.length - 1;
    const last = i === a.msgs.length - 1 || a.msgs[i + 1].role === "user";
    const sig = JSON.stringify([m.text, m.thought, m.plan, m.planning, m.writing, m.steps?.map((s) => [s.label, s.running, s.failed, s.detail?.length]), m.ask?.title, live, last]);
    const c = cache.get(m);
    if (c && c.sig === sig && !S.dirty.has(m)) return c.el;
    const el = msgView(m, live, last);
    cache.set(m, { sig, el });
    return el;
  });
  S.dirty.clear();
  const lastMsg = a.msgs[a.msgs.length - 1];
  if (a.busy && (lastMsg?.role === "user" || (lastMsg?.role === "assistant" && !lastMsg.text && !lastMsg.thought && !lastMsg.plan && !lastMsg.steps.length && !lastMsg.writing)))
    els.push(h("div.typing", h("span.dots", h("i"), h("i"), h("i")), a.status || ""));
  if (!a.busy && a.status) els.push(h("div.error", a.status));
  return els;
}

function modelCard(b, where) {
  const f = S.files[b.id] ?? {};
  const d = S.dl[b.id];
  const busy = S.downloading.has(b.id);
  const pic = PAINTERS.includes(b);
  const inUse = pic ? painter() === b : S.set.brain === b.id && f.ready;
  const best = recommended() === b;
  let line = b.about + " " + gb(b.size);
  if (busy && d) line = `Downloading… ${Math.floor((100 * d.got) / d.total)}%` + (d.speed > 0 ? ` · ${gb(d.speed)}/s · ${eta(d.total - d.got, d.speed)}` : "");
  else if (f.ready) line = inUse ? b.about : "Downloaded";
  else if (f.partial) line = "Paused. Resume to continue where it stopped.";
  let actions;
  if (busy) actions = h("button.btn.text", { onclick: () => pauseBrain(b) }, "Pause");
  else if (f.ready) actions = where === "settings"
    ? [!inUse ? h("button.btn.text", { onclick: () => removeBrain(b) }, "Remove") : null,
       inUse ? h("span.note", "In use") : h("button.btn.ghost", { disabled: S.agent?.busy, onclick: () => {
         if (pic) { S.set.painter = b.id; saveSet(); return render(); }
         S.set.brain = b.id; saveSet(); S.agent = newAgent(S.agent.msgs); startEngine();
       } }, "Use")]
    : h("button.btn.primary", { onclick: () => { S.set.brain = b.id; saveSet(); S.agent = newAgent(); startEngine(); } }, "Start");
  else actions = h("button.btn" + (best && where !== "settings" ? ".primary" : ".ghost"), { onclick: () => getBrain(b) }, icon("download"), f.partial ? "Resume" : "Download");
  return h("div.model" + (best ? ".best" : ""),
    h("div.row",
      h("div.tile", icon(pic ? "image" : "cpu")),
      h("div.meta", h("b", b.name, best ? h("span.badge", "Best for your PC") : null), h("small", line)),
      actions),
    busy && d ? h("div.bar", h("i", { style: `width:${(100 * d.got) / d.total}%` })) : null,
    d?.error && !busy ? h("div.warn", d.error) : null);
}

function recommended() {
  const ram = (S.sys?.ram ?? 0) / 2 ** 30;
  return BRAINS.find((b) => ram >= b.ram) ?? BRAINS[2];
}

function welcome() {
  const ram = Math.round((S.sys.ram ?? 0) / 2 ** 30);
  return h("div.welcome", { "data-scroll": "welcome" }, h("div.inner",
    h("img.logo", { src: "logo.png", alt: "" }),
    h("h1", "Welcome to LocalRunner"),
    h("p.lead", "Your own AI that runs on this PC. It can chat, write, code, search the web and do things on your computer, and your conversations never leave it. Pick an AI to download; it's free and only happens once."),
    BRAINS.map((b) => modelCard(b, "welcome")),
    h("p.pc", `This PC: ${ram} GB of RAM · ${gb(S.sys.free)} free disk space`)));
}

function hello() {
  return h("div.hello",
    h("img", { src: "logo.png", alt: "" }),
    h("h1", "What can I do for you?"),
    composer(),
    h("div.ideas", IDEAS.map((t) => h("button", { onclick: () => send(t) }, t))));
}

function engineProblem() {
  if (S.engine === "starting") return h("div.typing", icon("loader", "spin"), `Starting ${brain()?.name ?? "the AI"}… the first start can take a minute.`);
  if (S.engine === "error") return h("div",
    h("div.error", "The AI couldn't start. If your PC is short on memory, pick a smaller AI in Settings.\n\n" + S.engineError.slice(-1200)),
    h("button.btn.ghost", { onclick: startEngine }, "Try again"));
  return null;
}

const form = {
  name: h("input", { placeholder: "Name, like Notion" }),
  url: h("input", { placeholder: "Server URL (https://…/mcp)" }),
  token: h("input", { placeholder: "Token (optional)", type: "password" }),
};

function settingsView() {
  const close = () => { S.settings = false; render(); };
  const toggle = (key, title, about) => h("div.panel.toggle",
    h("div.meta", h("b", title), h("small", about)),
    h("button.switch" + (S.set[key] ? ".on" : ""), { onclick: () => { S.set[key] = !S.set[key]; saveSet(); render(); } }));
  const addServer = (name, url, token = "") => {
    if (!name.trim() || !/^https?:\/\//.test(url.trim())) return;
    S.set.servers = [...S.set.servers.filter((s) => s.name !== name.trim()), { name: name.trim(), url: url.trim(), token: token.trim() }];
    saveSet();
    S.agent = S.agent.busy ? S.agent : newAgent(S.agent.msgs);
    render();
  };
  const add = h("div.panel.form", form.name, form.url, form.token,
    h("div", h("button.btn.ghost", { onclick: () => {
      addServer(form.name.value, form.url.value, form.token.value);
      for (const e of [form.name, form.url, form.token]) e.value = "";
    } }, icon("plus"), "Add connector")));
  return h("div.overlay", { onclick: (e) => e.target === e.currentTarget && close() },
    h("div.sheet", { "data-scroll": "settings" },
      h("div.head", h("h2", "Settings"), h("button.mini", { onclick: close }, icon("x"))),
      h("h3", "AI"),
      BRAINS.map((b) => modelCard(b, "settings")),
      h("h3", "Pictures"),
      h("div.note", { style: "margin: -2px 2px 10px" }, "Optional. Lets the AI draw pictures when you ask. Fast with a graphics card; without one a picture can take several minutes."),
      PAINTERS.map((p) => modelCard(p, "settings")),
      h("h3", "Safety"),
      toggle("askFirst", "Ask before changing this PC", "Show each command, file change and program before it runs. Turning this off lets the AI act on its own."),
      !S.set.askFirst ? h("div.warn", "The AI can now run commands and change files without asking.") : null,
      h("h3", "Answers"),
      toggle("expand", "Expand short requests", "For a short task, the AI first writes itself a detailed prompt, then follows it."),
      h("div.panel",
        h("div.note", "Memory: how much of a conversation or file the AI can keep in mind at once. More memory uses more RAM."),
        h("div.seg", [[16384, "Normal"], [32768, "Long"], [65536, "Max"]].map(([n, l]) =>
          h("button" + (S.set.ctx === n ? ".on" : ""), { onclick: () => { if (S.set.ctx !== n) { S.set.ctx = n; saveSet(); S.agent = newAgent(S.agent.msgs); startEngine(); } } }, l)))),
      h("h3", "Connectors"),
      h("div.note", { style: "margin: -2px 2px 10px" }, "Let the AI use other apps and services through MCP servers."),
      S.set.servers.map((s) => h("div.panel.server",
        h("div.tile", icon("plug")), h("div.meta", h("b", s.name), h("small", s.url)),
        h("button.btn.text", { onclick: () => { S.set.servers = S.set.servers.filter((x) => x !== s); saveSet(); render(); } }, "Remove"))),
      h("div.ideas", { style: "justify-content:flex-start; margin: 0 0 10px" },
        PRESETS.filter((p) => !S.set.servers.some((s) => s.name === p.name)).map((p) =>
          h("button", { title: p.about, onclick: () => addServer(p.name, p.url) }, icon("plus"), p.name))),
      add,
      h("h3", "Privacy"),
      h("div.panel.toggle", h("div.tile", icon("lock")),
        h("div.meta", h("small", "Your chats and files stay on this PC. The internet is only used to download the AI, and when it searches the web or uses a connector you added.")))));
}

let queued = false;
function render() {
  if (queued) return;
  queued = true;
  requestAnimationFrame(() => { queued = false; draw(); });
}

// The window is redrawn on every change (streamed words, download ticks), so what the user is touching stays put:
// the chat's scroll box (text selection, scroll position), the text boxes, and any scrolled panel.
const main = h("main.main");
let body = null;
let top = null;
let comp = null;
let lastMode = "";
const persistent = () => [input, form.name, form.url, form.token];
function draw() {
  const app = document.getElementById("app");
  if (!S.sys) return;
  const mode = !ready(brain()) ? "welcome" : S.agent.msgs.length ? "chat" : "hello";
  const focused = persistent().find((e) => e === document.activeElement);
  const sel = focused ? [focused.selectionStart, focused.selectionEnd] : null;
  const scrolls = Object.fromEntries([...app.querySelectorAll("[data-scroll]")].map((e) => [e.dataset.scroll, e.scrollTop]));
  const stick = !body || body.scrollHeight - body.scrollTop - body.clientHeight < 120;

  if (mode === "chat") {
    if (lastMode !== "chat") {
      body = h("div.scroll", h("div.col"));
      main.replaceChildren(top = h("header.top"), body, comp = h("div"));
    }
    const title = S.chats.find((c) => c.id === S.chatId)?.title ?? S.agent.msgs[0]?.text?.split("\n")[0] ?? "";
    const t = h("header.top", h("b", title), h("small", subtitle()));
    top.replaceWith(t);
    top = t;
    const c = composer();
    comp.replaceWith(c);
    comp = c;
    const col = body.firstChild;
    const els = [...messages(), engineProblem()].filter(Boolean);
    if (els.length !== col.childNodes.length || els.some((e, i) => e !== col.childNodes[i])) col.replaceChildren(...els);
    if (stick) body.scrollTop = body.scrollHeight;
  } else {
    main.replaceChildren(...(mode === "welcome" ? [welcome()] : [h("header.top", h("small", subtitle())), engineProblem(), hello()].filter(Boolean)));
  }
  lastMode = mode;
  if (app.firstChild !== null && app.firstChild !== main) app.firstChild.replaceWith(sidebar());
  else if (!app.firstChild) app.append(sidebar());
  if (app.childNodes[1] !== main) app.insertBefore(main, app.childNodes[1] ?? null);
  app.querySelector(".overlay")?.remove();
  if (S.settings) app.append(settingsView());
  for (const e of app.querySelectorAll("[data-scroll]")) if (scrolls[e.dataset.scroll] != null) e.scrollTop = scrolls[e.dataset.scroll];
  if (focused) {
    focused.focus();
    focused.setSelectionRange(...sel);
  }
}

async function start() {
  S.sys = await invoke("sys_info");
  S.skills = (await invoke("skills")).map(parseSkill).filter((s) => s.name);
  await invoke("list_dir", { path: chatsDir() }).catch(() => invoke("write_file", { path: chatsDir() + sep() + "index.json", content: "[]" }));
  S.chats = JSON.parse(await invoke("read_file", { path: chatsDir() + sep() + "index.json" }).catch(() => "[]") || "[]");
  await refreshFiles();
  if (!S.set.brain || !ready(brain())) S.set.brain = BRAINS.find((b) => ready(b))?.id ?? S.set.brain;
  S.agent = newAgent();
  render();
  startEngine();
  window.addEventListener("keydown", (e) => { if (e.key === "Escape" && S.settings) { S.settings = false; render(); } });
}
start().catch((e) => {
  document.getElementById("app").replaceChildren(h("div.error", { style: "padding:40px" }, "LocalRunner couldn't start: " + (e.message ?? e)));
});
