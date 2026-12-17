package com.localrunner

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Server(val name: String, val url: String, val token: String)

/** Preset remote MCP servers. Tapping one pre-fills the add dialog; `hint` is the credential to paste. */
data class Connector(val name: String, val url: String, val hint: String)

val CONNECTORS = listOf(
    Connector("GitHub", "https://api.githubcopilot.com/mcp/", "GitHub token"),
    Connector("Hugging Face", "https://huggingface.co/mcp", "HF token (optional)"),
    Connector("DeepWiki", "https://mcp.deepwiki.com/mcp", ""),
    Connector("Context7", "https://mcp.context7.com/mcp", ""),
    Connector("Exa Search", "https://mcp.exa.ai/mcp", ""),
    Connector("Cloudflare Docs", "https://docs.mcp.cloudflare.com/mcp", ""),
    Connector("Linear", "https://mcp.linear.app/mcp", "Linear API key"),
    Connector("Stripe", "https://mcp.stripe.com", "Stripe restricted key"),
    Connector("Supabase", "https://mcp.supabase.com/mcp", "Supabase access token"),
    Connector("Zapier", "", "Paste your Zapier MCP URL"),
    Connector("Composio", "", "Paste your Composio MCP URL"),
)

/** Minimal MCP client over Streamable HTTP (spec 2025-06-18): initialize, tools/list, tools/call. */
class Mcp(val server: Server) {
    private var session: String? = null
    private var ready = false
    private var nextId = 0
    private var tools: JSONArray? = null

    private fun post(msg: JSONObject): JSONObject? {
        val c = URL(server.url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15_000
            c.readTimeout = 90_000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Accept", "application/json, text/event-stream")
            c.setRequestProperty("MCP-Protocol-Version", "2025-06-18")
            session?.let { c.setRequestProperty("Mcp-Session-Id", it) }
            authHeader(server.token)?.let { c.setRequestProperty(it.first, it.second) }
            c.outputStream.use { it.write(msg.toString().toByteArray()) }
            val code = c.responseCode
            c.getHeaderField("Mcp-Session-Id")?.let { session = it }
            if (!msg.has("id")) return null
            if (code !in 200..299) {
                throw IOException("HTTP $code ${c.errorStream?.bufferedReader()?.readText()?.take(300).orEmpty()}")
            }
            val id = msg.getInt("id")
            c.inputStream.bufferedReader().use { r ->
                if (c.contentType.orEmpty().startsWith("text/event-stream")) {
                    val data = StringBuilder()
                    for (line in r.lineSequence()) {
                        if (line.startsWith("data:")) data.append(line.substring(5).trim())
                        else if (line.isEmpty() && data.isNotEmpty()) {
                            val m = JSONObject(data.toString())
                            data.clear()
                            if (m.optInt("id", -1) == id) return m
                        }
                    }
                    if (data.isNotEmpty()) return JSONObject(data.toString())
                    throw IOException("stream ended without a response")
                }
                return JSONObject(r.readText())
            }
        } finally {
            c.disconnect()
        }
    }

    private fun rpc(method: String, params: JSONObject): JSONObject {
        if (!ready && method != "initialize") {
            ready = true
            rpc("initialize", JSONObject()
                .put("protocolVersion", "2025-06-18")
                .put("capabilities", JSONObject())
                .put("clientInfo", JSONObject().put("name", "LocalRunner").put("version", "1.0")))
            post(JSONObject().put("jsonrpc", "2.0").put("method", "notifications/initialized"))
        }
        val res = post(JSONObject().put("jsonrpc", "2.0").put("id", ++nextId).put("method", method).put("params", params))
            ?: throw IOException("no response")
        res.optJSONObject("error")?.let { throw IOException(it.optString("message", it.toString())) }
        return res.getJSONObject("result")
    }

    fun tools(): JSONArray = tools ?: JSONArray().also { all ->
        var cursor: String? = null
        do {
            val r = rpc("tools/list", JSONObject().apply { cursor?.let { put("cursor", it) } })
            val page = r.optJSONArray("tools") ?: JSONArray()
            for (i in 0 until page.length()) all.put(page.get(i))
            cursor = r.optString("nextCursor").ifEmpty { null }
        } while (cursor != null)
        tools = all
    }

    /** Compact tool list for the model: name(params) - description. */
    fun describe(): String = buildString {
        val t = tools()
        for (i in 0 until t.length()) {
            val tool = t.getJSONObject(i)
            val schema = tool.optJSONObject("inputSchema")
            val props = schema?.optJSONObject("properties")
            val required = schema?.optJSONArray("required")?.let { r -> (0 until r.length()).map { r.getString(it) } }.orEmpty()
            val params = props?.keys()?.asSequence()?.joinToString(", ") { k ->
                val type = props.optJSONObject(k)?.optString("type").orEmpty()
                (if (k in required) k else "$k?") + if (type.isNotEmpty()) ":$type" else ""
            }.orEmpty()
            append(tool.getString("name")).append("(").append(params).append(") - ")
            append(tool.optString("description").replace(Regex("\\s+"), " ").take(160)).append('\n')
        }
    }

    fun call(name: String, args: JSONObject): String {
        val r = rpc("tools/call", JSONObject().put("name", name).put("arguments", args))
        val content = r.optJSONArray("content") ?: JSONArray()
        val text = (0 until content.length()).joinToString("\n") { i ->
            val c = content.getJSONObject(i)
            when (c.optString("type")) {
                "text" -> c.optString("text")
                "resource" -> c.optJSONObject("resource")?.optString("text").orEmpty()
                else -> "[${c.optString("type")}]"
            }
        }.ifEmpty { r.optJSONObject("structuredContent")?.toString().orEmpty() }
        return if (r.optBoolean("isError")) "Error: $text" else text
    }
}

/** "Name: value" sets that header; anything else is sent as a Bearer token. */
fun authHeader(token: String): Pair<String, String>? {
    val t = token.trim()
    if (t.isEmpty()) return null
    val m = Regex("^([A-Za-z0-9-]+):\\s*(.+)$").find(t)
    return if (m != null) m.groupValues[1] to m.groupValues[2] else "Authorization" to "Bearer $t"
}
