package com.localrunner

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** [auth] holds the OAuth refresh data (JSON) for servers connected with one-tap sign-in. */
data class Server(val name: String, val url: String, val token: String, val auth: String = "")

enum class Auth { NONE, SIGN_IN, TOKEN, LINK }

/** Preset remote MCP servers. [help] is where the user gets a token (TOKEN) or their personal link (LINK). */
data class Connector(val name: String, val about: String, val url: String, val auth: Auth, val help: String = "")

val CONNECTORS = listOf(
    Connector("Notion", "Search, read and update your pages", "https://mcp.notion.com/mcp", Auth.SIGN_IN),
    Connector("Linear", "Issues, projects and roadmaps", "https://mcp.linear.app/mcp", Auth.SIGN_IN),
    Connector("GitHub", "Repositories, issues and pull requests", "https://api.githubcopilot.com/mcp/", Auth.TOKEN,
        "https://github.com/settings/personal-access-tokens/new"),
    Connector("Hugging Face", "Models, datasets, Spaces and papers", "https://huggingface.co/mcp", Auth.SIGN_IN),
    Connector("Atlassian", "Jira issues and Confluence pages", "https://mcp.atlassian.com/v1/mcp", Auth.SIGN_IN),
    Connector("Sentry", "App errors and performance problems", "https://mcp.sentry.dev/mcp", Auth.SIGN_IN),
    Connector("Stripe", "Payments, customers and invoices", "https://mcp.stripe.com", Auth.SIGN_IN,
        "https://dashboard.stripe.com/apikeys"),
    Connector("Supabase", "Databases, tables and projects", "https://mcp.supabase.com/mcp", Auth.SIGN_IN),
    Connector("Neon", "Serverless Postgres databases", "https://mcp.neon.tech/mcp", Auth.SIGN_IN),
    Connector("Cloudflare Docs", "Cloudflare developer documentation", "https://docs.mcp.cloudflare.com/mcp", Auth.NONE),
    Connector("DeepWiki", "Ask questions about any public GitHub repo", "https://mcp.deepwiki.com/mcp", Auth.NONE),
    Connector("Context7", "Up-to-date docs for any code library", "https://mcp.context7.com/mcp", Auth.NONE),
    Connector("Exa", "Fast web search made for AI", "https://mcp.exa.ai/mcp", Auth.NONE),
    Connector("Zapier", "Thousands of apps through your Zapier account", "", Auth.LINK, "https://mcp.zapier.com"),
    Connector("Composio", "Hundreds of apps through your Composio account", "", Auth.LINK, "https://platform.composio.dev"),
)

/** Minimal MCP client over Streamable HTTP (spec 2025-06-18): initialize, tools/list, tools/call. */
class Mcp(var server: Server) {
    private var session: String? = null
    private var ready = false
    private var nextId = 0
    private var tools: JSONArray? = null

    private fun post(msg: JSONObject, retry: Boolean = true): JSONObject? {
        if (Oauth.expired(server)) Oauth.refresh(server)?.let(::update)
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
            (if (server.auth.isNotEmpty()) "Authorization" to "Bearer ${server.token}" else authHeader(server.token))
                ?.let { c.setRequestProperty(it.first, it.second) }
            c.outputStream.use { it.write(msg.toString().toByteArray()) }
            val code = c.responseCode
            if (code == 401 && retry && server.auth.isNotEmpty()) Oauth.refresh(server)?.let { update(it); return post(msg, false) }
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

    private fun update(s: Server) {
        server = s
        App.replace(s)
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
