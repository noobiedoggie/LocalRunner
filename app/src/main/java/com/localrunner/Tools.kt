package com.localrunner

import android.graphics.Bitmap
import android.text.Html
import android.webkit.WebView
import android.webkit.WebViewClient
import com.localrunner.sd.Sd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.random.Random

/** [id] links an online AI's native tool call to its result; empty for calls written as text. [extra] is what the
 *  provider wants back with the call (Gemini 3's thought signature). */
data class Call(val name: String, val args: Map<String, String>, val id: String = "", val extra: Any? = null)

/** A native tool call's JSON arguments as the strings the tools take; bad JSON gives none. */
fun toolArgs(json: String): Map<String, String> = try {
    val o = JSONObject(json.ifBlank { "{}" })
    o.keys().asSequence().associateWith { k -> o.get(k).let { it as? String ?: it.toString() } }
} catch (e: JSONException) {
    emptyMap()
}

/** [s] without its [open]…[close] blocks; an unclosed one runs to the end. indexOf, not a regex: this runs on every
 *  streamed piece, and Android's regex engine can overflow its stack on a lazy match across a long file. */
fun strip(s: String, open: String, close: String): String = buildString {
    var i = 0
    while (true) {
        val a = s.indexOf(open, i)
        if (a < 0) { append(s, i, s.length); break }
        append(s, i, a)
        val b = s.indexOf(close, a + open.length)
        if (b < 0) break
        i = b + close.length
    }
}

/** Qwen3.5 tool calls: <tool_call><function=NAME><parameter=KEY>value</parameter></function></tool_call>.
 *  An unclosed call at the very end (stopped by EOG) still counts. */
fun parseToolCalls(raw: String): List<Call> =
    Regex("<tool_call>([\\s\\S]*?)(?:</tool_call>|$)").findAll(raw.substringAfterLast("</think>")).mapNotNull { tc ->
        val body = tc.groupValues[1]
        val fn = Regex("<function=([^>\\s]+)>").find(body) ?: return@mapNotNull null
        val args = Regex("<parameter=([^>\\s]+)>\\n?([\\s\\S]*?)\\n?</parameter>").findAll(body)
            .associate { it.groupValues[1] to it.groupValues[2] }
        Call(fn.groupValues[1], args)
    }.toList()

object Tools {
    /** True while a picture is being drawn, so Stop knows to cancel it (and never loads the picture engine for nothing). */
    @Volatile var drawing = false

    private const val MAX = 6000  // ~1.5k tokens per tool result keeps the 9B model's context usable
    private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131 Mobile Safari/537.36"

    private fun fn(name: String, desc: String, vararg params: Pair<String, String>) = JSONObject()
        .put("type", "function")
        .put("function", JSONObject().put("name", name).put("description", desc).put("parameters", JSONObject()
            .put("type", "object")
            .put("properties", JSONObject().apply { params.forEach { put(it.first, JSONObject().put("type", "string").put("description", it.second)) } })
            .put("required", JSONArray(params.map { it.first }))))

    /** Only tools that can run right now are offered, so the model never reaches for a missing one. */
    fun schemas(): List<JSONObject> = buildList {
        add(fn("load_skill", "Load a skill's full playbook. Call before a task that matches a listed skill.", "name" to "skill name"))
        add(fn("web_search", "Search the web. Returns titles, links and snippets.", "query" to "search query"))
        add(fn("web_fetch", "Read a web page as plain text.", "url" to "full URL"))
        add(fn("run_js", "Run JavaScript for exact math, dates, data and text work. Returns the last expression; console.log is captured.", "code" to "JavaScript code"))
        add(fn("create_file", "Save a file the user can open, save or share: a web page or game (.html), code, notes (.md), data (.csv, .json), a drawing (.svg). Write the complete file.",
            "name" to "file name with extension, e.g. snake.html", "content" to "the complete file content"))
        add(fn("make_zip", "Pack files made with create_file in this chat into one .zip the user can download.",
            "name" to "zip name, e.g. project.zip", "files" to "comma-separated file names, or empty for all"))
        App.painter?.let { add(fn("generate_image", "Draw a 512x512 image on the phone. Use only when the user wants a picture.", "prompt" to it.hint)) }
        if (App.servers.isNotEmpty()) {
            add(fn("mcp_tools", "List the tools of a connected MCP server.", "server" to "server name"))
            add(fn("mcp_call", "Call a tool on a connected MCP server.", "server" to "server name", "tool" to "tool name", "arguments" to "JSON object of arguments"))
        }
    }

    /** What happened, in words anyone understands. */
    fun step(c: Call): Step {
        val a = c.args
        return Step(c.name, when (c.name) {
            "load_skill" -> "Used the ${Skills.get(a["name"].orEmpty())?.title ?: a["name"].orEmpty()} skill"
            "web_search" -> "Searched the web for “${a["query"].orEmpty().trim()}”"
            "web_fetch" -> "Read ${runCatching { URL(a["url"]).host.removePrefix("www.") }.getOrDefault("a web page")}"
            "run_js" -> "Ran a calculation"
            "generate_image" -> "Drew an image"
            "create_file" -> "Created ${a["name"].orEmpty().trim().substringAfterLast('/')}"
            "make_zip" -> "Packed files into ${a["name"].orEmpty().trim()}"
            "mcp_tools" -> "Checked what ${a["server"].orEmpty()} can do"
            "mcp_call" -> "Used ${a["server"].orEmpty()} · ${a["tool"].orEmpty().replace('_', ' ')}"
            else -> c.name
        })
    }

    /** What is happening right now. */
    fun doing(c: Call): String = when (c.name) {
        "load_skill" -> "Opening a skill…"
        "web_search" -> "Searching the web…"
        "web_fetch" -> "Reading a page…"
        "run_js" -> "Calculating…"
        "generate_image" -> if ((App.painter?.steps ?: 1) > 1) "Drawing your image… this takes a few minutes" else "Drawing your image…"
        "create_file" -> "Saving ${c.args["name"].orEmpty().trim()}…"
        "make_zip" -> "Zipping…"
        else -> "Using ${c.args["server"].orEmpty()}…"
    }

    private val mcp = mutableMapOf<String, Mcp>()
    fun resetMcp() = mcp.clear()
    private fun server(name: String?): Mcp {
        val s = App.servers.find { it.name.equals(name?.trim(), true) }
            ?: error("Unknown server. Connected: ${App.servers.joinToString { it.name }}")
        return mcp.getOrPut(s.name) { Mcp(s) }
    }

    /** [show] puts a picture or file the tool made into the chat. */
    suspend fun run(c: Call, show: (Msg) -> Unit): String = try {
        val a = c.args
        when (c.name) {
            "load_skill" -> Skills.get(a["name"].orEmpty())?.body
                ?: "Unknown skill. Available: ${Skills.all.joinToString { it.name }}"
            "web_search" -> io { search(a.getValue("query")) }
            "web_fetch" -> io { fetch(a.getValue("url")) }
            "run_js" -> js(a.getValue("code"))
            "generate_image" -> withContext(Dispatchers.Default) { image(a.getValue("prompt"), show) }
            "create_file" -> io { save(a.getValue("name"), a.getValue("content"), show) }
            "make_zip" -> io { zip(a.getValue("name"), a["files"].orEmpty(), show) }
            "mcp_tools" -> io { server(a["server"]).describe() }
            "mcp_call" -> io {
                server(a["server"]).call(a.getValue("tool"), JSONObject(a["arguments"]?.ifBlank { "{}" } ?: "{}"))
            }
            else -> "Unknown tool ${c.name}."
        }.let { if (it.length > MAX) it.take(MAX) + "\n[truncated]" else it }
    } catch (e: NoSuchElementException) {
        "Error: missing parameter. ${e.message}"
    } catch (e: Exception) {
        "Error: ${e.message ?: e.javaClass.simpleName}"
    }

    private suspend fun <T> io(block: () -> T) = withContext(Dispatchers.IO) { block() }

    private fun get(url: String): Pair<String, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept-Language", "en")
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16_384)
            c.inputStream.use { s ->
                while (out.size() < 2_000_000) {
                    val n = s.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                }
            }
            return c.contentType.orEmpty() to out.toString("UTF-8")
        } finally {
            c.disconnect()
        }
    }

    private fun text(html: String) = Html.fromHtml(
        html.replace(Regex("(?is)<(script|style|noscript|svg|head)[^>]*>.*?</\\1>"), " "),
        Html.FROM_HTML_MODE_COMPACT,
    ).toString().replace(Regex("[ \\t\\u00A0]+"), " ").replace(Regex("\\n\\s*\\n+"), "\n\n").trim()

    private fun search(q: String): String {
        val (_, html) = get("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(q, "UTF-8"))
        val links = Regex("class=\"result__a\" href=\"([^\"]+)\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL).findAll(html).toList()
        val snippets = Regex("class=\"result__snippet\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL).findAll(html).toList()
        if (links.isEmpty()) return "No results."
        return links.take(6).mapIndexed { i, m ->
            val href = m.groupValues[1].let { h ->
                Regex("uddg=([^&]+)").find(h)?.let { URLDecoder.decode(it.groupValues[1], "UTF-8") } ?: h
            }
            "${i + 1}. ${text(m.groupValues[2])}\n$href\n${snippets.getOrNull(i)?.let { text(it.groupValues[1]) }.orEmpty()}"
        }.joinToString("\n\n")
    }

    private fun fetch(url: String): String {
        val (type, body) = get(url)
        return if (type.contains("html") || body.trimStart().startsWith("<")) text(body) else body
    }

    /** Files the AI made in a chat live in filesDir/out/<chat id>. */
    fun outDir(chat: String?) = File(App.ctx.filesDir, "out/${chat ?: "tmp"}")

    private fun save(name: String, content: String, show: (Msg) -> Unit): String {
        val n = safeName(name) ?: error("Give the file a name, like page.html")
        val f = File(outDir(Agent.chatId), n).apply { parentFile?.mkdirs(); writeText(content) }
        show(Msg("file", path = f.path))
        return "Saved $n (${f.length() / 1024 + 1} KB). The user sees it with Open, Save and Share buttons. Do not repeat its content; reply with one short line."
    }

    private fun zip(name: String, files: String, show: (Msg) -> Unit): String {
        val dir = outDir(Agent.chatId)
        val n = safeName(if (name.trim().endsWith(".zip", true)) name else name.trim() + ".zip") ?: error("Give the zip a name")
        val out = File(dir, n)
        val count = zipFiles(dir, files.split(',', '\n').mapNotNull { safeName(it) }.toSet(), out)
        if (count == 0) error("No files to zip. Create them with create_file first.")
        show(Msg("file", path = out.path))
        return "Packed $count files into $n. The user sees it with Save and Share buttons. Reply with one short line."
    }

    private fun image(prompt: String, show: (Msg) -> Unit): String {
        val w = 512
        val p = App.painter ?: error("No picture maker is downloaded")
        val m = p.file
        drawing = true
        val rgb = try {
            Sd.generate(m.file.path, if (p.split) m.path(1) else "", if (p.split) m.path(2) else "", prompt, "", w, w, p.steps, 1.0f,
                Random.nextLong(1, Int.MAX_VALUE.toLong()), App.threads)
        } finally {
            drawing = false
        } ?: error(if (Sd.lastError() == "cancelled") "Stopped by the user." else Sd.lastError())
        val px = IntArray(w * w) { i ->
            (0xFF shl 24) or ((rgb[3 * i].toInt() and 0xFF) shl 16) or ((rgb[3 * i + 1].toInt() and 0xFF) shl 8) or (rgb[3 * i + 2].toInt() and 0xFF)
        }
        val f = File(App.ctx.filesDir, "images/${System.currentTimeMillis()}.png").apply { parentFile?.mkdirs() }
        f.outputStream().use { Bitmap.createBitmap(px, w, w, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        show(Msg("image", path = f.path))
        return "The image is now shown to the user. Reply with one short line, do not describe it."
    }

    /** JavaScript in a throwaway WebView with network loads blocked. */
    private suspend fun js(code: String): String = withContext(Dispatchers.Main) {
        val wv = WebView(App.ctx)
        try {
            withTimeout(15_000) {
                suspendCancellableCoroutine { cont ->
                    wv.settings.javaScriptEnabled = true
                    wv.settings.blockNetworkLoads = true
                    val script = "(function(){var o=[];console.log=function(){o.push([].slice.call(arguments).map(function(x){return typeof x==='object'?JSON.stringify(x):String(x)}).join(' '))};" +
                        "try{var s=${JSONObject.quote(code)},r;try{r=(0,eval)(s)}catch(e){if(e instanceof SyntaxError)r=(new Function(s))();else throw e}" +
                        "return JSON.stringify({result:r===undefined?null:(typeof r==='object'?JSON.stringify(r):String(r)),log:o.join('\\n')})}" +
                        "catch(e){return JSON.stringify({error:String(e),log:o.join('\\n')})}})()"
                    wv.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            view.evaluateJavascript(script) { if (cont.isActive) cont.resume(it) }
                        }
                    }
                    wv.loadDataWithBaseURL(null, "<html></html>", "text/html", "utf-8", null)
                }
            }.let { raw ->
                val o = JSONObject(JSONTokener(raw).nextValue() as String)
                listOfNotNull(
                    o.optString("log").ifEmpty { null },
                    if (o.has("error")) "Error: ${o.getString("error")}" else "Result: ${o.opt("result")}",
                ).joinToString("\n")
            }
        } finally {
            wv.destroy()
        }
    }
}

/** Keeps a file name the AI chose inside its chat folder: sub-folders are fine, "..", "." and absolute paths are dropped. */
fun safeName(name: String): String? = name.replace('\\', '/').split('/').map { it.trim() }
    .filter { it.isNotBlank() && it != "." && it != ".." }
    .joinToString("/").takeIf { it.isNotEmpty() && it.length <= 200 }

/** Zips the files under [dir] (all but other zips, or only [only]) into [out]; returns how many went in. */
fun zipFiles(dir: File, only: Set<String>, out: File): Int {
    val files = dir.walkTopDown().filter { it.isFile && !it.name.endsWith(".zip", true) }
        .map { it.relativeTo(dir).invariantSeparatorsPath to it }
        .filter { only.isEmpty() || it.first in only }.toList()
    if (files.isEmpty()) return 0
    ZipOutputStream(out.outputStream()).use { z ->
        files.forEach { (p, f) ->
            z.putNextEntry(ZipEntry(p))
            f.inputStream().use { it.copyTo(z) }
            z.closeEntry()
        }
    }
    return files.size
}

/** A complete web page or drawing the model pasted as a code block, to show as a file instead. */
class Pasted(val name: String, val code: String, val block: String)

private val FENCE = Regex("```[\\w-]*[ \\t]*\\n([\\s\\S]*?)\\n?```")

fun pastedFiles(text: String): List<Pasted> = FENCE.findAll(text).mapNotNull { m ->
    val code = m.groupValues[1].trim()
    val svg = code.startsWith("<svg", true) || (code.startsWith("<?xml", true) && "<svg" in code)
    if (code.length < 200 || !(svg || code.startsWith("<!doctype html", true) || code.startsWith("<html", true))) return@mapNotNull null
    val ext = if (svg) "svg" else "html"
    val title = Regex("<title>([^<]{1,60})</title>", RegexOption.IGNORE_CASE).find(code)?.groupValues?.get(1)
        ?.lowercase()?.replace(Regex("[^a-z0-9]+"), "-")?.trim('-')?.ifEmpty { null }
    val name = Regex("[\\w-]+\\.$ext").find(text.substringBefore(m.value))?.value
        ?: title?.let { "$it.$ext" } ?: if (svg) "drawing.svg" else "page.html"
    Pasted(name, code, m.value)
}.toList()
