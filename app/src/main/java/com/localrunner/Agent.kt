package com.localrunner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.localrunner.sd.Sd
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** One tool use shown under an answer: [kind] is the tool name, [label] the plain-language line. */
class Step(val kind: String, val label: String)

/** [path] is the picture of an "image" message or the file of a "file" message. */
class Msg(val role: String, text: String = "", val path: String? = null) {
    val id = ids.incrementAndGet()
    var text by mutableStateOf(text)
    var thought by mutableStateOf("")
    var plan by mutableStateOf("")  // the detailed prompt the model wrote itself for a short request
    var planning by mutableStateOf(false)
    val steps = mutableStateListOf<Step>()
}

private val ids = AtomicLong()

const val END = "<|im_end|>\n"

/** How a model family writes a chat. Rendered by hand (and unit-tested against the official templates)
 *  so the conversation can be fed to the model append-only. */
interface Format {
    fun system(tools: List<String>, instructions: String): String
    /** Start of an answer: thinking left open, or skipped. */
    fun open(think: Boolean): String
    fun tools(results: List<String>, think: Boolean): String
    fun user(text: String, think: Boolean) = "<|im_start|>user\n$text$END<|im_start|>assistant\n" + open(think)
    /** A finished turn of a saved chat, replayed when it is reopened. */
    fun past(user: String, answer: String) = "<|im_start|>user\n$user$END<|im_start|>assistant\n${open(false)}$answer$END"
}

object Qwen35 : Format {
    override fun system(tools: List<String>, instructions: String) = buildString {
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

    override fun open(think: Boolean) = if (think) "<think>\n" else "<think>\n\n</think>\n\n"

    override fun tools(results: List<String>, think: Boolean) =
        "<|im_start|>user" + results.joinToString("") { "\n<tool_response>\n$it\n</tool_response>" } + END +
            "<|im_start|>assistant\n" + open(think)
}

/** Qwen4: tool results are their own "tool" messages and the think tags have no line breaks. */
object Qwen4 : Format {
    // effort stays fixed so the cached system prompt is reused whether "Think deeper" is on or off
    override fun system(tools: List<String>, instructions: String) = buildString {
        append("<|im_start|>system\nReasoning effort is set to $EFFORT.\n\n# Tools\n\nYou may call one or more functions to assist with the user query.\n\n")
        append("You are provided with function signatures within <tools></tools> XML tags:\n<tools>\n")
        tools.forEach { append(it).append('\n') }
        append("</tools>\n\nIf you choose to call a function, use exactly this format:\n")
        append("<tool_call>\n<function={function-name}>\n<parameter={parameter-name}>\n{parameter-value}\n</parameter>\n</function>\n</tool_call>")
        append(END).append("<|im_start|>system\n").append(instructions.trim()).append(END)
    }

    override fun open(think: Boolean) = if (think) "<think>" else "<think></think>"

    override fun tools(results: List<String>, think: Boolean) =
        results.joinToString("") { "<|im_start|>tool\n$it\n$END" } + "<|im_start|>assistant\n" + open(think)

    const val EFFORT = "high"
}

object Agent {
    val msgs = mutableStateListOf<Msg>()
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)
    var chatId by mutableStateOf<String?>(null)
    var percent by mutableStateOf<Int?>(null)  // how far the model has read a long prompt
    var writing by mutableStateOf("")  // the file the model is writing right now, with its size so far
    private var replay: List<String>? = null  // turns of a reopened chat, fed before the next message

    private val llm = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    // a failed side job (a screen update, a picture) shows its error instead of closing the app
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> status = e.message ?: "Something went wrong" })
    private var loadedKey: String? = null
    private var baseKey: String? = null
    private var baseFile: File? = null
    private val history = mutableListOf<Pair<String, Int>>()  // text fed after the system prompt + its token count
    private var open = false  // the last assistant turn still needs its <|im_end|>
    @Volatile private var stopped = false
    private var past: MutableList<JSONObject>? = null  // online AI: the chat so far; null = read it from msgs
    private val textTools = mutableSetOf<String>()  // online models that refused native tool calls
    private val noEffort = mutableSetOf<String>()  // online models that refused an effort level
    private var reviewStep = -1  // persistent mode: the step that answers the latest review request


    private fun instructions() = buildString {
        append(if (App.cloud == null) "You are LocalRunner, a private assistant running fully offline on the user's phone.\n\n" else "You are LocalRunner, an assistant on the user's phone.\n\n")
        append("Rules:\n")
        append("- Answer directly and concisely. Go deep only when asked. Use Markdown lists, tables and code blocks when they help.\n")
        append("- Skills are expert playbooks. When a request matches a skill below, call load_skill with its name FIRST, then follow it. Usually one skill is enough. Never load skills for small talk or simple facts.\n")
        append("- Use tools only when they add something: web_search for current or unknown facts, web_fetch to read a page, run_js for exact math, dates and data.")
        append("\n- When the user wants something to run, open or keep (a game, web page, app, document, data, code), deliver it with create_file instead of pasting long code: one self-contained .html with inline CSS and JS for anything visual or interactive. For several files, create each, then make_zip. Then reply in one or two lines.\n")
        append(if (App.painter != null) "- Call generate_image only when the user asks for a picture or photo.\n" else "- For a picture, draw it as an .svg file with create_file.\n")
        append("- Never invent tool results, links, quotes or numbers. If unsure, say so.\n")
        append("- Reply in the user's language.\n\n")
        // names only: half the prompt to read on a phone, and each message already gets matching skills as a hint
        append("Skills: ").append(Skills.all.joinToString(", ") { it.name }).append('\n')
        if (App.servers.isNotEmpty()) {
            append("\nConnected MCP servers (use mcp_tools to see their tools, then mcp_call):\n")
            App.servers.forEach { append("- ").append(it.name).append('\n') }
        }
    }

    private val ready = Mutex()
    private val fmt get() = App.brain.format

    /** Load the model and system prompt as soon as the chat opens, so the first reply starts fast. */
    fun warmup() {
        if (App.cloud == null) scope.launch { prepare() }
    }

    fun send(text: String) {
        if (busy || text.isBlank()) return
        busy = true
        stopped = false
        msgs += Msg("user", text.trim())
        val id = chatId ?: System.currentTimeMillis().toString().also { chatId = it }
        val cloud = App.cloud
        scope.launch {
            try {
                if (cloud != null) withContext(llm) { unload() }
                else if (!prepare()) return@launch
                else replay?.let { turns ->
                    replay = null
                    status = "Reading this chat again…"
                    withContext(llm) { reading { turns.forEach { feed(it) } } }
                }
                val hint = Skills.match(text).joinToString { it.name }
                val ask = text.trim() + (if (hint.isEmpty()) "" else "\n\n(Matching skills: $hint)") + EFFORT_HINT[App.effort] +
                    if (App.expand && wantsExpansion(text, hint.isNotEmpty())) EXPAND else ""
                var next = listOf(chatMsg("user", ask))  // online AI: the next messages
                var chunk = fmt.user(ask, App.think)
                val persistent = App.effort == 3
                var reviews = 0  // persistent mode: rounds of checking and improving the answer
                for (step in 0 until if (persistent) 30 else 12) {
                    val m = Msg("assistant").also { msgs += it }
                    if (reviews > 0 && step == reviewStep) m.steps += Step("review", "Checked the answer and improved it")
                    status = ""
                    val (raw, native) = if (cloud != null) cloudTurn(cloud, next, m) else withContext(llm) { feed(chunk); generate(m) } to null
                    writing = ""
                    if (stopped) break
                    val calls = native ?: parseToolCalls(raw)
                    if (calls.isEmpty()) {
                        if (reviews > 0 && step == reviewStep && isDone(m.text)) {
                            m.text = ""
                            m.thought = ""
                            m.steps.clear()
                            m.steps += Step("review", "Checked the answer: nothing left to improve")
                            break
                        }
                        showPasted(m)
                        if (!persistent || reviews == MAX_REVIEWS) break
                        reviews++
                        reviewStep = step + 1
                        next = listOf(chatMsg("user", REVIEW))
                        chunk = fmt.user(REVIEW, App.think)
                        continue
                    }
                    val results = calls.map { c ->
                        m.steps += Tools.step(c)
                        status = Tools.doing(c)
                        Tools.run(c) { out -> scope.launch { msgs += out } }
                    }
                    if (stopped) break
                    next = if (native != null) calls.zip(results) { c, r -> JSONObject().put("role", "tool").put("tool_call_id", c.id).put("content", r) }
                        else listOf(chatMsg("user", results.joinToString("\n") { "<tool_response>\n$it\n</tool_response>" }))
                    chunk = fmt.tools(results, App.think)
                }
                status = ""
            } catch (e: Exception) {
                status = if (stopped) "" else e.message ?: "Something went wrong"
            } finally {
                msgs.removeAll { it.role == "assistant" && it.text.isEmpty() && it.thought.isEmpty() && it.steps.isEmpty() }
                busy = false
                writing = ""
                if (chatId == id) History.save(id, msgs)
            }
        }
    }

    /** The model often pastes a whole web page as code: save it and show a file card in its place. */
    private suspend fun showPasted(m: Msg) {
        val found = pastedFiles(m.text)
        if (found.isEmpty()) return
        val dir = Tools.outDir(chatId)
        val files = withContext(Dispatchers.IO) {
            found.map { p ->
                dir.mkdirs()
                var f = File(dir, p.name)
                var n = 2
                while (f.exists()) f = File(dir, p.name.substringBeforeLast('.') + "-${n++}." + p.name.substringAfterLast('.'))
                f.apply { writeText(p.code) }
            }
        }
        m.text = found.fold(m.text) { t, p -> t.replace(p.block, "") }.replace(Regex("\n{3,}"), "\n\n").trim()
        msgs.addAll(msgs.indexOf(m) + 1, files.map { Msg("file", path = it.path) })
    }

    fun stop() {
        stopped = true
        Llm.stop()
        Cloud.stop()
        if (Tools.drawing) Sd.cancel()
    }

    fun newChat() {
        if (busy) return
        msgs.clear()
        chatId = null
        replay = null
        past = null
        reset()
    }

    /** Shows a saved chat; its newest turns are fed to the model only when the user writes again. */
    fun open(id: String) {
        if (busy || id == chatId) return
        msgs.clear()
        msgs.addAll(History.read(id))
        chatId = id
        replay = turns(msgs)
        past = null
        reset()
    }

    /** Another AI was chosen: it reads this chat again before the next message. */
    fun switched() {
        if (busy) return
        replay = turns(msgs)
        past = null
        reset()
    }

    /** One answer from the online AI [p] after the messages [add]: the request or the tool results. Tools go through
     *  the API's tool calling, which each model writes in its own format; its calls come back second. A model that
     *  refuses that gets the phone model's tool format as text (second value null), parsed like the phone's. */
    private suspend fun cloudTurn(p: Provider, add: List<JSONObject>, m: Msg): Pair<String, List<Call>?> {
        val chat = past ?: msgs.dropLast(2)  // minus this request and its empty answer
            .filter { it.role == "user" || (it.role == "assistant" && it.text.isNotEmpty()) }
            .mapTo(mutableListOf()) { chatMsg(it.role, it.text) }
            .also { past = it }
        chat += add
        val key = p.id + "/" + p.model
        val native = key !in textTools
        val effort = listOf("low", null, "high", "high")[App.effort]  // medium: the model's own default, nothing sent
        val sys = if (native) instructions()
            else Qwen35.system(Tools.schemas().map { it.toString() }, instructions()).removePrefix("<|im_start|>system\n").removeSuffix(END)
        val body = JSONArray().put(chatMsg("system", "$sys\n\nToday is ${LocalDate.now()}."))
        fitChat(chat, CLOUD_CHARS).forEach { body.put(it) }
        val reply = try {
            withContext(Dispatchers.IO) {
                Cloud.chat(p, body, if (native) JSONArray(Tools.schemas()) else null, effort.takeIf { key !in noEffort }) { think, answer, tool, args ->
                    val raw = if (answer.isEmpty()) think else "$think</think>$answer"
                    val file = if (tool != "create_file") "" else
                        writingLine(Regex("\"name\"\\s*:\\s*\"([^\"]+)\"").find(args)?.groupValues?.get(1), args.split("\\n").size - 1)
                    scope.launch { show(m, raw, think.isNotEmpty()); if (tool.isNotEmpty()) writing = file }
                }
            }
        } catch (e: IOException) {
            if (stopped) return "" to null
            error("Couldn't reach ${p.name}. Check your internet connection.")
        } catch (e: IllegalStateException) {
            // a model without effort levels: ask again without one
            if (effort != null && key !in noEffort && e.message?.contains(Regex("reason|effort|unsupported|not supported|extra", RegexOption.IGNORE_CASE)) == true) {
                noEffort += key
                chat.subList(chat.size - add.size, chat.size).clear()
                return cloudTurn(p, add, m)
            }
            // Gemma and some small open models can't take tools: ask again with the tools described as text
            val first = add.first().getString("role") == "user"  // not mid-way, with tool calls already in the chat
            if (!native || !first || e.message?.contains(Regex("tool|function", RegexOption.IGNORE_CASE)) != true) throw e
            textTools += key
            chat.subList(chat.size - add.size, chat.size).clear()
            return cloudTurn(p, add, m)
        }
        val calls = reply.calls.takeIf { native }
        val said = JSONObject().put("role", "assistant")
        if (reply.text.isNotEmpty()) said.put("content", reply.text)
        if (!calls.isNullOrEmpty()) {
            said.put("tool_calls", JSONArray(calls.map { c ->
                JSONObject().put("id", c.id).put("type", "function").put("extra_content", c.extra)
                    .put("function", JSONObject().put("name", c.name).put("arguments", JSONObject(c.args).toString()))
            }))
            // DeepSeek's thinking mode wants its reasoning back while it works through tool calls
            if (p.id == "deepseek" && reply.think.isNotEmpty()) said.put("reasoning_content", reply.think)
        }
        if (said.length() > 1) chat += said
        return reply.text to calls
    }

    /** Frees the phone model's RAM while an online AI answers. */
    private fun unload() {
        if (loadedKey == null) return
        Llm.free()
        loadedKey = null
        baseKey = null
        history.clear()
        open = false
    }

    fun delete(id: String) {
        if (id == chatId) newChat()
        History.delete(id)
    }

    /** User + final answer text per turn, newest that fit in about a third of the context (~3 chars/token). */
    private fun turns(list: List<Msg>): List<String> {
        val out = mutableListOf<String>()
        var user: String? = null
        val answer = StringBuilder()
        fun flush() {
            user?.let { out += fmt.past(it, answer.toString().trim()) }
            answer.clear()
        }
        for (m in list) when (m.role) {
            "user" -> { flush(); user = m.text }
            "assistant" -> if (m.text.isNotEmpty()) answer.append(m.text).append("\n\n")
        }
        flush()
        var sum = 0
        return out.asReversed().takeWhile { sum += it.length; sum < App.nCtx }.asReversed()
    }

    private fun reset() {
        scope.launch {
            withContext(llm) {
                history.clear()
                open = false
                restoreBase()
            }
        }
    }

    /** The cached system prompt, then today's date (kept out of the cache so it stays valid for days). */
    private fun restoreBase(): Boolean {
        val f = baseFile ?: return false
        return Llm.loadState(f.path) && Llm.append(dateTail().toByteArray())
    }

    private fun dateTail() = "\n\nToday is ${LocalDate.now()}.$END"

    /** Runs [block] (on the model thread) while the UI shows how much of the prompt has been read. */
    private fun <T> reading(block: () -> T): T {
        val poll = scope.launch { while (true) { percent = Llm.progress(); delay(300) } }
        try {
            return block()
        } finally {
            scope.launch { poll.cancelAndJoin(); percent = null }
        }
    }

    /** Loads the model and the cached system-prompt state; replays the chat if either changed. */
    private suspend fun prepare(): Boolean = ready.withLock { withContext(llm) { load() } }

    private fun load(): Boolean {
        val path = App.modelPath()
        if (path == null) {
            status = "Download the AI in Settings to start"
            return false
        }
        val key = "$path|${App.nCtx}"
        if (key != loadedKey) {
            status = "Starting the AI…"
            Llm.free()
            loadedKey = null
            if (!Llm.load(path, App.nCtx, App.threads)) {
                status = "Couldn't start the AI. Try a lower memory setting."
                return false
            }
            loadedKey = key
            baseKey = null
        }
        val sys = fmt.system(Tools.schemas().map { it.toString() }, instructions()).removeSuffix(END)
        val bKey = Integer.toHexString((key + sys).hashCode()) + sys.length
        if (bKey != baseKey) {
            status = "Getting ready…"
            val f = File(App.ctx.cacheDir, "base-$bKey.bin")
            if (!(f.exists() && Llm.loadState(f.path))) {
                Llm.reset()
                if (!reading { Llm.append(sys.toByteArray()) }) {
                    status = if (stopped) "" else "Memory setting too small. Raise it in Settings."
                    return false
                }
                Llm.saveState(f.path)
                App.ctx.cacheDir.listFiles()?.filter { it.name.startsWith("base-") && it != f }?.forEach { it.delete() }
            }
            baseFile = f
            if (!Llm.append(dateTail().toByteArray())) {
                status = "Memory setting too small. Raise it in Settings."
                return false
            }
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
        if (!Llm.append(text.toByteArray())) throw IllegalStateException("That message is too long for the memory setting")
        history += text to (Llm.nPast() - before)
    }

    /** Context full: restart from the system prompt and keep the newest whole turns that fit in half the room. */
    private fun rebuild(need: Int) {
        if (!restoreBase()) return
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
        status = if (think) "Thinking…" else ""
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
        val plan = Regex("<prompt>([\\s\\S]*?)(</prompt>|$)").find(answer)
        if (plan != null) {
            m.plan = plan.groupValues[1].trim()
            m.planning = plan.groupValues[2].isEmpty()
        }
        m.text = strip(strip(answer, "<prompt>", "</prompt>"), "<tool_call>", "</tool_call>").trim()
        writing = raw.substringAfterLast("<tool_call>", "")
            .takeIf { "</tool_call>" !in it && "<function=create_file>" in it }
            ?.let { call ->
                writingLine(Regex("<parameter=name>\\s*([^<\\n]+)").find(call)?.groupValues?.get(1)?.trim(),
                    call.substringAfter("<parameter=content>", "").count { it == '\n' })
            }.orEmpty()
        if (think && !done) status = "Thinking…"
        else if (status == "Thinking…") status = ""
    }

    private fun writingLine(name: String?, lines: Int) = "Writing ${name ?: "a file"}" + if (lines > 1) " · $lines lines" else ""
}

// shortcut: about 12k tokens of chat, so free tiers with small per-minute limits (Groq) keep working;
// raise it per provider if long chats lose their start on big-context models.
const val CLOUD_CHARS = 48_000

fun chatMsg(role: String, content: String): JSONObject = JSONObject().put("role", role).put("content", content)

/** The newest messages within [budget] characters, starting at a user message (at least the last one), with
 *  neighbours of the same role merged: some providers reject two user or assistant messages in a row.
 *  Tool calls and their results stay as they are: each result answers one call. */
fun fitChat(chat: List<JSONObject>, budget: Int): List<JSONObject> {
    var start = chat.size
    var sum = 0
    for (i in chat.indices.reversed()) {
        sum += chat[i].optString("content").length + (chat[i].optJSONArray("tool_calls")?.toString()?.length ?: 0)
        if (sum > budget && start < chat.size) break
        if (chat[i].getString("role") == "user") start = i
    }
    val out = mutableListOf<JSONObject>()
    for (m in chat.drop(start)) {
        val last = out.lastOrNull()
        if (last != null && last.getString("role") == m.getString("role") && last.has("content") && m.has("content") &&
            m.getString("role") != "tool" && !last.has("tool_calls") && !m.has("tool_calls")
        ) {
            out[out.lastIndex] = chatMsg(m.getString("role"), last.getString("content") + "\n\n" + m.getString("content"))
        } else out += m
    }
    return out
}

/** Added to each request for low and high effort; online models with effort levels also get them natively. */
val EFFORT_HINT = listOf(
    "\n\n(Effort: low. Be quick: think briefly and answer in a few lines.)",
    "",
    "\n\n(Effort: high. Take your time: think it through step by step, check your work, and be thorough.)",
    "\n\n(Effort: high. Take your time: think it through step by step, check your work, and be thorough.)",
)

/** Persistent mode: after each answer the AI checks it against the request and improves it, up to [MAX_REVIEWS] times. */
const val MAX_REVIEWS = 3
const val REVIEW = "(Persistent mode: review your last answer against my request like a strict expert. Check facts, logic, " +
    "completeness, and for files or code that they really work. If anything is wrong, missing or clearly improvable, fix it now: " +
    "use tools if needed and give the complete improved result, not a list of changes. If nothing can be improved, reply with only: DONE)"

/** The AI's reply to a review says there's nothing left to improve. */
fun isDone(answer: String) = answer.trim().let { it.isEmpty() || it.length < 120 && it.startsWith("DONE", ignoreCase = true) }

const val EXPAND = "\n\n(Before anything else, even before a tool call, rewrite my request as a detailed, precise prompt for yourself inside <prompt></prompt>: " +
    "the goal, who it is for, the assumptions you make, every requirement and constraint, the steps, " +
    "the exact output format, and the checks that prove the result is right. Then follow that prompt.)"

private val TASK = Regex(
    "^(please |can you |could you |i want |i need |help me |let's )?(make|build|create|write|code|design|draft|plan|generate|" +
        "explain|teach|compare|analy[sz]e|summari[sz]e|translate|fix|debug|improve|optimi[sz]e|research|find|list|give|" +
        "draw|compose|prepare|organi[sz]e|review|rewrite|edit)\\b",
    RegexOption.IGNORE_CASE,
)

/** A short message that asks for real work (a skill matched, or it starts with a task verb) gets a detailed prompt first. */
fun wantsExpansion(text: String, skill: Boolean): Boolean {
    val words = text.trim().split(Regex("\\s+")).size
    return words in 2..30 && (skill || TASK.containsMatchIn(text.trim()))
}
