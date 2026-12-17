package com.localrunner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class Msg(val role: String, text: String = "", val image: String? = null) {
    val id = ids.incrementAndGet()
    var text by mutableStateOf(text)
    var thought by mutableStateOf("")
    val tools = mutableStateListOf<String>()
}

private val ids = AtomicLong()

const val END = "<|im_end|>\n"
const val NO_THINK = "<think>\n\n</think>\n\n"

/** Qwen3.5 chat template, rendered by hand so the conversation can be fed to the model append-only. */
fun systemPrompt(tools: List<String>, instructions: String) = buildString {
    append("<|im_start|>system\n# Tools\n\nYou have access to the following functions:\n\n<tools>")
    tools.forEach { append('\n').append(it) }
    append("\n</tools>\n\nIf you choose to call a function ONLY reply in the following format with NO suffix:\n\n")
    append("<tool_call>\n<function=example_function_name>\n<parameter=example_parameter_1>\nvalue_1\n</parameter>\n")
    append("<parameter=example_parameter_2>\nThis is the value for the second parameter\nthat can span\nmultiple lines\n</parameter>\n</function>\n</tool_call>\n\n")
    append("<IMPORTANT>\nReminder:\n- Function calls MUST follow the specified format: an inner <function=...></function> block must be nested within <tool_call></tool_call> XML tags\n")
    append("- Required parameters MUST be specified\n- You may provide optional reasoning for your function call in natural language BEFORE the function call, but NOT after\n")
    append("- If there is no function call available, answer the question like normal with your current knowledge and do not tell the user about function calls\n</IMPORTANT>")
    append("\n\n").append(instructions.trim()).append(END)
}

fun userTurn(text: String, think: Boolean) =
    "<|im_start|>user\n$text$END<|im_start|>assistant\n" + if (think) "<think>\n" else NO_THINK

fun toolTurn(results: List<String>, think: Boolean) =
    "<|im_start|>user" + results.joinToString("") { "\n<tool_response>\n$it\n</tool_response>" } + END +
        "<|im_start|>assistant\n" + if (think) "<think>\n" else NO_THINK

object Agent {
    val msgs = mutableStateListOf<Msg>()
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)

    private val llm = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loadedKey: String? = null
    private var baseKey: String? = null
    private var baseFile: File? = null
    private val history = mutableListOf<Pair<String, Int>>()  // text fed after the system prompt + its token count
    private var open = false  // the last assistant turn still needs its <|im_end|>
    @Volatile private var stopped = false

    private fun instructions() = buildString {
        append("You are LocalRunner, a private assistant running fully offline on the user's phone.\n")
        append("Today is ${LocalDate.now()}.\n\n")
        append("Rules:\n")
        append("- Answer directly and concisely. Go deep only when asked. Use Markdown lists, tables and code blocks when they help.\n")
        append("- Skills are expert playbooks. When a request matches a skill below, call load_skill with its name FIRST, then follow it. Usually one skill is enough. Never load skills for small talk or simple facts.\n")
        append("- Use tools only when they add something: web_search for current or unknown facts, web_fetch to read a page, run_js for exact math, dates and data.")
        if (App.IMG.ready) append(" Call generate_image only when the user asks for a picture.")
        append("\n- Never invent tool results, links, quotes or numbers. If unsure, say so.\n")
        append("- Reply in the user's language.\n\n<skills>\n")
        Skills.all.forEach { append(it.name).append(": ").append(it.description).append('\n') }
        append("</skills>\n")
        if (App.servers.isNotEmpty()) {
            append("\nConnected MCP servers (use mcp_tools to see their tools, then mcp_call):\n")
            App.servers.forEach { append("- ").append(it.name).append('\n') }
        }
    }

    private val ready = Mutex()

    /** Load the model and system prompt as soon as the chat opens, so the first reply starts fast. */
    fun warmup() {
        scope.launch { prepare() }
    }

    fun send(text: String) {
        if (busy || text.isBlank()) return
        busy = true
        stopped = false
        msgs += Msg("user", text.trim())
        scope.launch {
            try {
                if (!prepare()) return@launch
                val hint = Skills.match(text).joinToString { it.name }
                var chunk = userTurn(text.trim() + if (hint.isEmpty()) "" else "\n\n(Matching skills: $hint)", App.think)
                for (step in 0 until 12) {
                    val m = Msg("assistant").also { msgs += it }
                    status = ""
                    val raw = withContext(llm) { feed(chunk); generate(m) }
                    if (stopped) break
                    val calls = parseToolCalls(raw)
                    if (calls.isEmpty()) break
                    val results = calls.map { c ->
                        m.tools += Tools.label(c)
                        status = Tools.label(c).substringBefore(" ·")
                        Tools.run(c) { path -> scope.launch { msgs += Msg("image", image = path) } }
                    }
                    if (stopped) break
                    chunk = toolTurn(results, App.think)
                }
                status = ""
            } catch (e: Exception) {
                status = e.message ?: "Error"
            } finally {
                msgs.removeAll { it.role == "assistant" && it.text.isEmpty() && it.thought.isEmpty() && it.tools.isEmpty() }
                busy = false
            }
        }
    }

    fun stop() {
        stopped = true
        Llm.stop()
    }

    fun newChat() {
        if (busy) return
        msgs.clear()
        scope.launch {
            withContext(llm) {
                history.clear()
                open = false
                baseFile?.let { Llm.loadState(it.path) }
            }
        }
    }

    /** Loads the model and the cached system-prompt state; replays the chat if either changed. */
    private suspend fun prepare(): Boolean = ready.withLock { withContext(llm) { load() } }

    private fun load(): Boolean {
        val path = App.modelPath()
        if (path == null) {
            status = "No model"
            return false
        }
        val key = "$path|${App.nCtx}"
        if (key != loadedKey) {
            status = "Loading"
            Llm.free()
            loadedKey = null
            if (!Llm.load(path, App.nCtx, App.threads)) {
                status = "Model failed to load"
                return false
            }
            loadedKey = key
            baseKey = null
        }
        val sys = systemPrompt(Tools.schemas().map { it.toString() }, instructions())
        val bKey = Integer.toHexString((key + sys).hashCode()) + sys.length
        if (bKey != baseKey) {
            status = "Preparing"
            val f = File(App.ctx.cacheDir, "base-$bKey.bin")
            if (!(f.exists() && Llm.loadState(f.path))) {
                Llm.reset()
                if (!Llm.append(sys.toByteArray())) {
                    status = if (stopped) "" else "Context too small"
                    return false
                }
                Llm.saveState(f.path)
                App.ctx.cacheDir.listFiles()?.filter { it.name.startsWith("base-") && it != f }?.forEach { it.delete() }
            }
            baseFile = f
            baseKey = bKey
            if (history.isNotEmpty()) rebuild(reserve())
        }
        status = ""
        return true
    }

    private fun reserve() = if (App.think) 2048 else 768

    private fun feed(chunk: String) {
        val need = Llm.countTokens((END + chunk).toByteArray()) + reserve()
        if (Llm.nPast() + need > Llm.nCtx()) rebuild(need)
        val text = (if (open && history.isNotEmpty()) END else "") + chunk
        open = false
        val before = Llm.nPast()
        if (!Llm.append(text.toByteArray())) throw IllegalStateException("Message too long for the context size")
        history += text to (Llm.nPast() - before)
    }

    /** Context full: restart from the system prompt and keep the newest whole turns that fit in half the room. */
    private fun rebuild(need: Int) {
        val f = baseFile ?: return
        Llm.loadState(f.path)
        val budget = (Llm.nCtx() - Llm.nPast() - need) / 2
        var start = history.size
        var sum = 0
        for (i in history.indices.reversed()) {
            sum += history[i].second
            if (sum > budget) break
            if (history[i].first.removePrefix(END).let { it.startsWith("<|im_start|>user\n") && !it.startsWith("<|im_start|>user\n<tool_response>") }) start = i
        }
        val kept = history.drop(start)
        history.clear()
        if (kept.isEmpty()) open = false
        kept.forEachIndexed { i, (t, _) ->
            val text = if (i == 0) t.removePrefix(END) else t
            val before = Llm.nPast()
            Llm.append(text.toByteArray())
            history += text to (Llm.nPast() - before)
        }
    }

    private fun generate(m: Msg): String {
        val think = App.think
        val raw = StringBuilder()
        val before = Llm.nPast()
        status = if (think) "Thinking" else ""
        // Qwen3.5 recommended sampling: thinking 1.0/0.95, instruct 0.7/0.8, top_k 20, presence 1.5
        Llm.generate(
            (Llm.nCtx() - Llm.nPast() - 8).coerceAtLeast(1),
            if (think) 1.0f else 0.7f, if (think) 0.95f else 0.8f, 20, 1.5f,
        ) { bytes ->
            raw.append(String(bytes))
            val s = raw.toString()
            scope.launch { show(m, s, think) }
        }
        open = true
        history += raw.toString() to (Llm.nPast() - before)
        scope.launch { show(m, raw.toString(), think) }
        return raw.toString()
    }

    private fun show(m: Msg, raw: String, think: Boolean) {
        val done = raw.contains("</think>")
        m.thought = if (think) raw.substringBefore("</think>").trim() else ""
        val answer = if (!think) raw else if (done) raw.substringAfter("</think>") else ""
        m.text = answer.replace(Regex("<tool_call>[\\s\\S]*?(</tool_call>|$)"), "").trim()
        if (think && !done) status = "Thinking"
        else if (status == "Thinking") status = ""
    }
}
