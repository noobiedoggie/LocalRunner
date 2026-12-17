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
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.random.Random

data class Call(val name: String, val args: Map<String, String>)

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
        if (App.IMG.ready) add(fn("generate_image", "Draw a 512x512 image on the phone. Use only when the user wants a picture.", "prompt" to "English, comma-separated visual keywords: subject, details, style, lighting"))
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
        "generate_image" -> "Drawing your image…"
        else -> "Using ${c.args["server"].orEmpty()}…"
    }

    private val mcp = mutableMapOf<String, Mcp>()
    fun resetMcp() = mcp.clear()
    private fun server(name: String?): Mcp {
        val s = App.servers.find { it.name.equals(name?.trim(), true) }
            ?: error("Unknown server. Connected: ${App.servers.joinToString { it.name }}")
        return mcp.getOrPut(s.name) { Mcp(s) }
    }

    suspend fun run(c: Call, onImage: (String) -> Unit): String = try {
        val a = c.args
        when (c.name) {
            "load_skill" -> Skills.get(a["name"].orEmpty())?.body
                ?: "Unknown skill. Available: ${Skills.all.joinToString { it.name }}"
            "web_search" -> io { search(a.getValue("query")) }
            "web_fetch" -> io { fetch(a.getValue("url")) }
            "run_js" -> js(a.getValue("code"))
            "generate_image" -> withContext(Dispatchers.Default) { image(a.getValue("prompt"), onImage) }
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

    private fun image(prompt: String, onImage: (String) -> Unit): String {
        val w = 512
        val rgb = Sd.generate(App.IMG.file.path, prompt, "", w, w, 1, 1.0f, Random.nextLong(1, Int.MAX_VALUE.toLong()), App.threads)
            ?: error(Sd.lastError())
        val px = IntArray(w * w) { i ->
            (0xFF shl 24) or ((rgb[3 * i].toInt() and 0xFF) shl 16) or ((rgb[3 * i + 1].toInt() and 0xFF) shl 8) or (rgb[3 * i + 2].toInt() and 0xFF)
        }
        val f = File(App.ctx.filesDir, "images/${System.currentTimeMillis()}.png").apply { parentFile?.mkdirs() }
        f.outputStream().use { Bitmap.createBitmap(px, w, w, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        onImage(f.path)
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
