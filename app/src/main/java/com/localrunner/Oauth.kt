package com.localrunner

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** The service has no self-registration, so the user has to paste a token instead. */
class NeedsToken(msg: String) : Exception(msg)

/** One-tap sign-in for remote MCP servers, per the MCP authorization spec: protected-resource discovery,
 *  dynamic client registration, PKCE, and a loopback redirect caught by a tiny local HTTP server. */
object Oauth {
    private const val PORT = 47821
    const val REDIRECT = "http://localhost:$PORT/callback"
    private const val BACK = "intent://connected#Intent;scheme=localrunner;package=com.localrunner;end"
    @Volatile private var sockets: List<ServerSocket> = emptyList()

    /** Blocking. Connects to [url], opening the service's sign-in page through [open] when it needs one.
     *  [signIn] also signs in to servers that work anonymously but offer more when signed in. */
    fun connect(name: String, url: String, signIn: Boolean, open: (String) -> Unit): Server {
        val challenge = probe(url)
        val res = if (challenge != null || signIn) resourceMetadata(url, challenge) else null
        if (challenge == null && res == null) return Server(name, url, "")
        val issuer = res?.optJSONArray("authorization_servers")?.optString(0)?.ifEmpty { null } ?: origin(url)
        val meta = serverMetadata(issuer)
        val client = client(name, issuer, meta)
        val verifier = random(32)
        val state = random(16)
        val resource = res?.optString("resource")?.ifEmpty { null } ?: url
        val scope = client.optString("scope").ifEmpty { res?.optJSONArray("scopes_supported")?.join(" ").orEmpty() }
        val params = linkedMapOf(
            "response_type" to "code",
            "client_id" to client.getString("client_id"),
            "redirect_uri" to REDIRECT,
            "code_challenge" to challengeOf(verifier),
            "code_challenge_method" to "S256",
            "state" to state,
            "resource" to resource,
        )
        if (scope.isNotEmpty()) params["scope"] = scope
        val authorize = meta.optString("authorization_endpoint").ifEmpty { origin(issuer) + "/authorize" }
        val tokenUrl = meta.optString("token_endpoint").ifEmpty { origin(issuer) + "/token" }

        val listening = listen()
        open(authorize + (if ('?' in authorize) "&" else "?") + form(params))
        val code = await(listening, state, name)
        val t = token(tokenUrl, client, mapOf(
            "grant_type" to "authorization_code", "code" to code, "redirect_uri" to REDIRECT,
            "code_verifier" to verifier, "resource" to resource,
        ))
        return signedIn(name, url, t, JSONObject().put("tokenUrl", tokenUrl).put("client", client).put("resource", resource))
    }

    /** Stops waiting for a sign-in that the user abandoned. */
    fun cancel() = sockets.forEach { runCatching { it.close() } }

    /** New access token from the refresh token, or null if this server can't refresh. */
    fun refresh(s: Server): Server? {
        val auth = runCatching { JSONObject(s.auth) }.getOrNull() ?: return null
        val rt = auth.optString("refresh").ifEmpty { return null }
        val t = runCatching {
            token(auth.getString("tokenUrl"), auth.getJSONObject("client"), mapOf(
                "grant_type" to "refresh_token", "refresh_token" to rt, "resource" to auth.optString("resource"),
            ))
        }.getOrNull() ?: return null
        if (!t.has("refresh_token")) t.put("refresh_token", rt)
        return signedIn(s.name, s.url, t, auth)
    }

    fun expired(s: Server): Boolean {
        val exp = runCatching { JSONObject(s.auth).optLong("expires") }.getOrDefault(0L)
        return exp > 0 && System.currentTimeMillis() > exp - 60_000
    }

    private fun signedIn(name: String, url: String, t: JSONObject, auth: JSONObject): Server {
        val access = t.optString("access_token").ifEmpty { throw IOException("Sign-in failed: no access token") }
        auth.put("refresh", t.optString("refresh_token"))
        auth.put("expires", t.optLong("expires_in").let { if (it > 0) System.currentTimeMillis() + it * 1000 else 0L })
        return Server(name, url, access, auth.toString())
    }

    /** null when the server answers without sign-in, else its WWW-Authenticate header ("" if absent). */
    private fun probe(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Accept", "application/json, text/event-stream")
            c.outputStream.use {
                it.write(JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "initialize").put("params", JSONObject()
                    .put("protocolVersion", "2025-06-18").put("capabilities", JSONObject())
                    .put("clientInfo", JSONObject().put("name", "LocalRunner").put("version", "1.0"))).toString().toByteArray())
            }
            return when (val code = c.responseCode) {
                in 200..299 -> null
                401, 403 -> c.getHeaderField("WWW-Authenticate").orEmpty()
                else -> throw IOException("The server answered HTTP $code")
            }
        } finally {
            c.disconnect()
        }
    }

    /** RFC 9728: the URL from the 401 challenge, else the well-known paths for this resource. */
    private fun resourceMetadata(url: String, challenge: String?): JSONObject? {
        val u = URI(url)
        val path = u.path.orEmpty().trimEnd('/')
        val candidates = listOfNotNull(
            challenge?.let { Regex("resource_metadata=\"([^\"]+)\"").find(it)?.groupValues?.get(1) },
            origin(url) + "/.well-known/oauth-protected-resource" + path,
            origin(url) + "/.well-known/oauth-protected-resource",
        ).distinct()
        return candidates.firstNotNullOfOrNull { getJson(it) }
    }

    /** RFC 8414 / OpenID discovery; an empty object means "use the default endpoints". */
    private fun serverMetadata(issuer: String): JSONObject {
        val path = URI(issuer).path.orEmpty().trimEnd('/')
        val o = origin(issuer)
        val candidates = if (path.isEmpty()) listOf("$o/.well-known/oauth-authorization-server", "$o/.well-known/openid-configuration")
        else listOf("$o/.well-known/oauth-authorization-server$path", "$o/.well-known/openid-configuration$path", "$issuer/.well-known/openid-configuration")
        return candidates.firstNotNullOfOrNull { getJson(it) } ?: JSONObject()
    }

    /** Dynamic client registration (RFC 7591), cached per authorization server. */
    private fun client(name: String, issuer: String, meta: JSONObject): JSONObject {
        val key = "oauth_client|$issuer|$REDIRECT"
        App.prefs.getString(key, null)?.let { return JSONObject(it) }
        val endpoint = meta.optString("registration_endpoint").ifEmpty { if (meta.length() == 0) origin(issuer) + "/register" else "" }
        if (endpoint.isEmpty()) throw NeedsToken("$name doesn't offer one-tap sign-in. Paste a token instead.")
        val body = JSONObject()
            .put("client_name", "LocalRunner")
            .put("redirect_uris", JSONArray().put(REDIRECT))
            .put("grant_types", JSONArray().put("authorization_code").put("refresh_token"))
            .put("response_types", JSONArray().put("code"))
            .put("token_endpoint_auth_method", "none")
        val (code, text) = request(endpoint, "application/json", body.toString())
        val client = if (code in 200..299) JSONObject(text) else {
            // some servers only register confidential clients
            val (c2, t2) = request(endpoint, "application/json", body.put("token_endpoint_auth_method", "client_secret_post").toString())
            if (c2 !in 200..299) throw NeedsToken("$name refused sign-in for this app (HTTP $c2). Paste a token instead.")
            JSONObject(t2)
        }
        if (!client.has("client_id")) throw IOException("Sign-in setup failed")
        App.prefs.edit().putString(key, client.toString()).apply()
        return client
    }

    private fun token(url: String, client: JSONObject, params: Map<String, String>): JSONObject {
        val id = client.getString("client_id")
        val secret = client.optString("client_secret")
        val basic = secret.isNotEmpty() && client.optString("token_endpoint_auth_method") == "client_secret_basic"
        val all = params.filterValues { it.isNotEmpty() }.toMutableMap()
        if (!basic) all["client_id"] = id
        if (secret.isNotEmpty() && !basic) all["client_secret"] = secret
        val auth = if (basic) "Basic " + Base64.getEncoder().encodeToString("${enc(id)}:${enc(secret)}".toByteArray()) else null
        val (code, text) = request(url, "application/x-www-form-urlencoded", form(all), auth)
        if (code !in 200..299) throw IOException("Sign-in failed (HTTP $code) ${text.take(200)}")
        return JSONObject(text)
    }

    private fun listen(): List<ServerSocket> {
        cancel()
        sockets = listOf("127.0.0.1", "::1").mapNotNull { h ->
            runCatching { ServerSocket(PORT, 4, InetAddress.getByName(h)).apply { soTimeout = 250 } }.getOrNull()
        }
        if (sockets.isEmpty()) throw IOException("Sign-in is busy, try again")
        return sockets
    }

    /** Waits up to 5 minutes for the browser to come back to the loopback redirect with our state. */
    private fun await(listening: List<ServerSocket>, state: String, name: String): String {
        val deadline = System.currentTimeMillis() + 5 * 60_000
        try {
            while (System.currentTimeMillis() < deadline) {
                for (s in listening) {
                    if (s.isClosed) throw IOException("Sign-in cancelled")
                    val sock = try { s.accept() } catch (_: SocketTimeoutException) { null } ?: continue
                    sock.use { callback(it, state, name) }?.let { return it }
                }
            }
            throw IOException("Sign-in timed out")
        } finally {
            listening.forEach { runCatching { it.close() } }
        }
    }

    /** Handles one browser request: the code if it is our callback, else null. */
    private fun callback(sock: Socket, state: String, name: String): String? {
        sock.soTimeout = 5000
        val target = sock.getInputStream().bufferedReader().readLine().orEmpty().split(" ").getOrNull(1).orEmpty()
        if (!target.startsWith("/callback")) {
            reply(sock, 404, "Not found")
            return null
        }
        val q = target.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        if (q["state"] != state) {
            reply(sock, 400, page("Something went wrong", "Please try connecting again."))
            return null
        }
        q["error"]?.let {
            reply(sock, 200, page("Not connected", q["error_description"] ?: it))
            throw IOException(q["error_description"] ?: "Sign-in was declined")
        }
        val code = q["code"] ?: throw IOException("Sign-in failed")
        reply(sock, 200, page("Connected to $name", "You can go back to LocalRunner now."))
        return code
    }

    private fun page(title: String, text: String) = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>body{margin:0;background:#000;color:#fff;font-family:system-ui,sans-serif;display:flex;flex-direction:column;align-items:center;justify-content:center;min-height:90vh;text-align:center;padding:24px}
p{color:#9a9a9a}a{margin-top:24px;background:#fff;color:#000;padding:14px 28px;border-radius:99px;text-decoration:none;font-weight:600}</style></head>
<body><h2>${esc(title)}</h2><p>${esc(text)}</p><a href="$BACK">Back to LocalRunner</a>
<script>setTimeout(function(){location.href="$BACK"},400)</script></body></html>"""

    private fun reply(sock: Socket, code: Int, body: String) {
        val bytes = body.toByteArray()
        val head = "HTTP/1.1 $code OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        sock.getOutputStream().apply { write(head.toByteArray()); write(bytes); flush() }
    }

    private fun getJson(url: String): JSONObject? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("Accept", "application/json")
            if (c.responseCode != 200) null else JSONObject(c.inputStream.bufferedReader().readText())
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    private fun request(url: String, type: String, body: String, auth: String? = null): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.setRequestProperty("Content-Type", type)
            c.setRequestProperty("Accept", "application/json")
            auth?.let { c.setRequestProperty("Authorization", it) }
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            return code to text
        } finally {
            c.disconnect()
        }
    }

    private fun JSONArray.join(sep: String) = (0 until length()).joinToString(sep) { optString(it) }
    private fun origin(url: String) = URI(url).let { u -> "${u.scheme}://${u.authority}" }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun form(m: Map<String, String>) = m.entries.joinToString("&") { enc(it.key) + "=" + enc(it.value) }
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private fun random(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }.let(::b64url)
    fun challengeOf(verifier: String) = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
    private fun b64url(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
}
