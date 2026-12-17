// The agent: chat formats, skills, tool-call parsing and the loop. No DOM here, so it runs in Node tests too.
// Same design as the phone app (app/src/main/java/com/localrunner/Agent.kt): the conversation is one
// append-only text, and llama-server reuses what it already read (cache_prompt).

export const END = "<|im_end|>\n";

/** Qwen3.5: tool results go back as a user turn; think tags on their own lines. */
export const Qwen35 = {
  system(tools, instructions) {
    return "<|im_start|>system\n# Tools\n\nYou have access to the following functions:\n\n<tools>" +
      tools.map((t) => "\n" + t).join("") +
      "\n</tools>\n\nIf you choose to call a function ONLY reply in the following format with NO suffix:\n\n" +
      "<tool_call>\n<function=example_function_name>\n<parameter=example_parameter_1>\nvalue_1\n</parameter>\n" +
      "<parameter=example_parameter_2>\nThis is the value for the second parameter\nthat can span\nmultiple lines\n</parameter>\n</function>\n</tool_call>\n\n" +
      "<IMPORTANT>\nReminder:\n- Function calls MUST follow the specified format: an inner <function=...></function> block must be nested within <tool_call></tool_call> XML tags\n" +
      "- Required parameters MUST be specified\n- You may provide optional reasoning for your function call in natural language BEFORE the function call, but NOT after\n" +
      "- If there is no function call available, answer the question like normal with your current knowledge and do not tell the user about function calls\n</IMPORTANT>" +
      "\n\n" + instructions.trim() + END;
  },
  open: (think) => (think ? "<think>\n" : "<think>\n\n</think>\n\n"),
  tools(results, think) {
    return "<|im_start|>user" + results.map((r) => "\n<tool_response>\n" + r + "\n</tool_response>").join("") + END +
      "<|im_start|>assistant\n" + this.open(think);
  },
};

/** Qwen4: tool results are their own "tool" messages; the effort line stays fixed so the prompt cache holds. */
export const Qwen4 = {
  system(tools, instructions) {
    return "<|im_start|>system\nReasoning effort is set to high.\n\n# Tools\n\nYou may call one or more functions to assist with the user query.\n\n" +
      "You are provided with function signatures within <tools></tools> XML tags:\n<tools>\n" +
      tools.map((t) => t + "\n").join("") +
      "</tools>\n\nIf you choose to call a function, use exactly this format:\n" +
      "<tool_call>\n<function={function-name}>\n<parameter={parameter-name}>\n{parameter-value}\n</parameter>\n</function>\n</tool_call>" +
      END + "<|im_start|>system\n" + instructions.trim() + END;
  },
  open: (think) => (think ? "<think>" : "<think></think>"),
  tools(results, think) {
    return results.map((r) => "<|im_start|>tool\n" + r + "\n" + END).join("") + "<|im_start|>assistant\n" + this.open(think);
  },
};

for (const f of [Qwen35, Qwen4]) {
  f.user = (text, think) => "<|im_start|>user\n" + text + END + "<|im_start|>assistant\n" + f.open(think);
  f.past = (user, answer) => "<|im_start|>user\n" + user + END + "<|im_start|>assistant\n" + f.open(false) + answer + END;
}

export function parseSkill(md) {
  const head = md.split("---\n")[1]?.split("\n---")[0] ?? "";
  const field = (k) => (head.split("\n").find((l) => l.startsWith(k + ":")) ?? "").slice(k.length + 1).trim();
  const i = md.indexOf("\n---", md.indexOf("---\n") + 4);
  return {
    name: field("name"),
    description: field("description"),
    triggers: field("triggers").split(",").map((t) => t.trim().toLowerCase()).filter(Boolean),
    body: i < 0 ? "" : md.slice(i + 4).trim(),
  };
}

const esc = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");

/** Skills whose trigger words start a word in the message ("debug" matches "debugging"), best two first. */
export function matchSkills(skills, text) {
  const lower = text.toLowerCase();
  return skills
    .map((s) => [s, s.triggers.filter((t) => new RegExp("(?<![\\p{L}\\d])" + esc(t), "u").test(lower)).length])
    .filter(([, n]) => n > 0)
    .sort((a, b) => b[1] - a[1])
    .slice(0, 2)
    .map(([s]) => s);
}

export function parseToolCalls(raw) {
  const after = raw.includes("</think>") ? raw.slice(raw.lastIndexOf("</think>")) : raw;
  return [...after.matchAll(/<tool_call>([\s\S]*?)(?:<\/tool_call>|$)/g)].flatMap((tc) => {
    const fn = /<function=([^>\s]+)>/.exec(tc[1]);
    if (!fn) return [];
    const args = {};
    for (const p of tc[1].matchAll(/<parameter=([^>\s]+)>\n?([\s\S]*?)\n?<\/parameter>/g)) args[p[1]] = p[2];
    return [{ name: fn[1], args }];
  });
}

export const EXPAND =
  "\n\n(Before anything else, even before a tool call, rewrite my request as a detailed, precise prompt for yourself inside <prompt></prompt>: " +
  "the goal, who it is for, the assumptions you make, every requirement and constraint, the steps, " +
  "the exact output format, and the checks that prove the result is right. Then follow that prompt.)";

const TASK = new RegExp(
  "^(please |can you |could you |i want |i need |help me |let's )?(make|build|create|write|code|design|draft|plan|generate|" +
    "explain|teach|compare|analy[sz]e|summari[sz]e|translate|fix|debug|improve|optimi[sz]e|research|find|list|give|" +
    "draw|compose|prepare|organi[sz]e|review|rewrite|edit|clean|set up|install)\\b",
  "i",
);

/** A short message that asks for real work (a skill matched, or it starts with a task verb) gets a detailed prompt first. */
export function wantsExpansion(text, skill) {
  const words = text.trim().split(/\s+/).length;
  return words >= 2 && words <= 30 && (skill || TASK.test(text.trim()));
}

/** Splits streamed output into thought, detailed prompt, visible text and the file being written. */
export function view(raw, think) {
  const done = raw.includes("</think>");
  const thought = think ? raw.split("</think>")[0].replace(/^<think>/, "").trim() : "";
  const answer = !think ? raw : done ? raw.slice(raw.indexOf("</think>") + 8) : "";
  const p = /<prompt>([\s\S]*?)(<\/prompt>|$)/.exec(answer);
  const text = answer.replace(/<prompt>[\s\S]*?(<\/prompt>|$)|<tool_call>[\s\S]*?(<\/tool_call>|$)/g, "").trim();
  const open = answer.slice(answer.lastIndexOf("<tool_call>"));
  let writing = "";
  if (answer.includes("<tool_call>") && !open.includes("</tool_call>") && /<function=(create_file|write_file)>/.test(open)) {
    const name = /<parameter=(?:name|path)>\s*([^<\n]+)/.exec(open)?.[1]?.trim() ?? "a file";
    const lines = (open.split("<parameter=content>")[1] ?? "").split("\n").length - 1;
    writing = "Writing " + name.split(/[\\/]/).pop() + (lines > 1 ? ` · ${lines} lines` : "");
  }
  return { thought, plan: p ? p[1].trim() : "", planning: !!p && !p[2], text, writing, thinking: think && !done };
}

/**
 * Runs one chat. [llm] is { url, key } of llama-server; [tools] has schemas() and run(call, msg);
 * [update] is called whenever a message changes.
 */
export class Agent {
  constructor({ format, instructions, tools, skills, update, settings }) {
    Object.assign(this, { format, instructions, tools, skills, update, settings });
    this.msgs = [];
    this.text = null; // everything the model has read so far
    this.open = false; // the last assistant turn still needs its END
    this.replay = []; // turns of a reopened chat, read before the next message
    this.busy = false;
    this.status = "";
    this.abort = null;
  }

  base() {
    return this.format.system(this.tools.schemas().map((s) => JSON.stringify(s)), this.instructions());
  }

  /** Reopened chats: the latest turns that fit in about a third of the memory. */
  load(msgs) {
    this.msgs = msgs;
    const turns = [];
    let user = null;
    let answer = "";
    const flush = () => user != null && turns.push(this.format.past(user, answer.trim()));
    for (const m of msgs) {
      if (m.role === "user") { flush(); user = m.text; answer = ""; }
      else if (m.role === "assistant" && m.text) answer += m.text + "\n\n";
    }
    flush();
    let sum = 0;
    this.replay = turns.reverse().filter((t) => (sum += t.length) < this.settings.ctx).reverse();
  }

  async send(text, llm) {
    if (this.busy || !text.trim()) return;
    this.busy = true;
    this.stopped = false;
    this.msgs.push({ role: "user", text: text.trim() });
    this.update();
    const think = this.settings.think;
    try {
      if (this.text == null) this.text = this.base();
      if (this.replay.length) { this.text += this.replay.join(""); this.replay = []; }
      const hint = matchSkills(this.skills, text).map((s) => s.name).join(", ");
      const ask = text.trim() + (hint ? `\n\n(Matching skills: ${hint})` : "") +
        (this.settings.expand && wantsExpansion(text, !!hint) ? EXPAND : "");
      let chunk = this.format.user(ask, think);
      for (let step = 0; step < 20; step++) {
        const m = { role: "assistant", text: "", thought: "", plan: "", steps: [] };
        this.msgs.push(m);
        this.text += (this.open ? END : "") + chunk;
        this.open = false;
        this.fit();
        const raw = await this.generate(llm, m, think);
        this.text += raw;
        this.open = true;
        m.writing = "";
        if (this.stopped) break;
        const calls = parseToolCalls(raw);
        if (!calls.length) break;
        const results = [];
        for (const c of calls) {
          if (this.stopped) break;
          results.push(await this.tools.run(c, m, this));
          this.update();
        }
        if (this.stopped) break;
        chunk = this.format.tools(results, think);
      }
      this.status = "";
    } catch (e) {
      this.status = this.stopped ? "" : String(e.message ?? e);
    } finally {
      this.msgs = this.msgs.filter((m) => m.role !== "assistant" || m.text || m.thought || m.plan || m.steps.length);
      this.busy = false;
      this.abort = null;
      this.update(true);
    }
  }

  stop() {
    this.stopped = true;
    this.abort?.abort();
    this.tools.cancel?.();
  }

  /** Memory nearly full: keep the system prompt and the newest whole turns that fit in half of it (~3 chars a token). */
  fit() {
    const room = this.settings.ctx * 3;
    if (this.text.length < room * 0.85) return;
    const base = this.base();
    const rest = this.text.slice(base.length);
    const starts = [...rest.matchAll(/<\|im_start\|>user\n(?!<tool_response>)/g)].map((m) => m.index);
    const keep = starts.find((i) => rest.length - i < room / 2);
    this.text = base + (keep == null ? rest.slice(rest.lastIndexOf("<|im_start|>user\n")) : rest.slice(keep));
  }

  async generate(llm, m, think) {
    this.abort = new AbortController();
    this.status = "Reading…";
    this.update();
    // Qwen recommended sampling: thinking 1.0/0.95, instruct 0.7/0.8, top_k 20, presence 1.5
    const res = await fetch(llm.url + "/completion", {
      method: "POST",
      signal: this.abort.signal,
      // X-Api-Key, not Authorization: llama-server allows headers with "*", and browsers never let "*" cover Authorization.
      headers: { "Content-Type": "application/json", "X-Api-Key": llm.key },
      body: JSON.stringify({
        prompt: this.text, stream: true, cache_prompt: true, return_progress: true, n_predict: -1,
        // special tokens are hidden from the output unless listed here
        preserved_tokens: ["<tool_call>", "</tool_call>", "<think>", "</think>"],
        temperature: think ? 1.0 : 0.7, top_p: think ? 0.95 : 0.8, top_k: 20, presence_penalty: 1.5,
      }),
    }).catch((e) => { if (this.stopped) return null; throw new Error("The AI engine isn't answering: " + e.message); });
    if (!res) return "";
    if (!res.ok) throw new Error((await res.text()).slice(0, 300) || "The AI engine said " + res.status);
    let raw = "";
    let buf = "";
    const reader = res.body.getReader();
    const dec = new TextDecoder();
    try {
      for (;;) {
        const { value, done } = await reader.read();
        if (done) break;
        buf += dec.decode(value, { stream: true });
        let nl;
        while ((nl = buf.indexOf("\n")) >= 0) {
          const line = buf.slice(0, nl).trim();
          buf = buf.slice(nl + 1);
          if (!line.startsWith("data:")) continue;
          const d = JSON.parse(line.slice(5));
          if (d.prompt_progress) {
            const p = d.prompt_progress;
            this.status = p.total > p.cache + 64 ? `Reading… ${Math.floor((100 * p.processed) / p.total)}%` : "Reading…";
          }
          if (d.content) {
            raw += d.content;
            const v = view(raw, think);
            Object.assign(m, { thought: v.thought, plan: v.plan, planning: v.planning, text: v.text, writing: v.writing });
            this.status = v.thinking ? "Thinking…" : "";
          }
          this.update();
        }
      }
    } catch (e) {
      if (!this.stopped) throw e;
    }
    this.status = "";
    return raw;
  }
}
