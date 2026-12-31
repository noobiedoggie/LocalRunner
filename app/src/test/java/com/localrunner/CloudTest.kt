package com.localrunner

import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class CloudTest {
    private var body = ""  // the last request body
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use {
                    val inp = it.getInputStream().bufferedReader()
                    val path = inp.readLine().split(' ')[1]
                    val headers = generateSequence { inp.readLine()?.takeIf { l -> l.isNotEmpty() } }
                        .associate { l -> l.substringBefore(':').lowercase() to l.substringAfter(':').trim() }
                    body = CharArray(headers["content-length"]?.toInt() ?: 0).also { c -> inp.read(c) }.concatToString()
                    val (status, type, reply) = when {
                        headers["authorization"] != "Bearer good" -> Triple("401 Unauthorized", "application/json", """[{"error":{"code":401,"message":"API key not valid."}}]""")
                        path.endsWith("/models") -> Triple("200 OK", "application/json", """{"data":[{"id":"models/zeta"},{"id":"text-embedding-3-small"},{"id":"alpha"},{"id":"whisper-large-v3"}]}""")
                        "broken" in body -> Triple("200 OK", "text/event-stream", "data: {\"error\":{\"message\":\"Provider returned error\"}}\n\n")
                        // tool calls in pieces keyed by index, then one whole and without an index, as Gemini sends them
                        "\"tools\"" in body -> Triple("200 OK", "text/event-stream", listOf(
                            """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"web_search","arguments":""}}]}}]}""",
                            """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":null,"function":{"arguments":"{\"query\": \"li"}}]}}]}""",
                            """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"sbon\"}"}}]}}]}""",
                            """{"choices":[{"delta":{"tool_calls":[{"id":"g2","type":"function","extra_content":{"google":{"thought_signature":"s"}},"function":{"name":"run_js","arguments":"{\"code\":\"1+1\",\"n\":2}"}}]}}]}""",
                        ).joinToString("") { d -> "data: $d\n\n" } + "data: [DONE]\n\n")
                        else -> Triple("200 OK", "text/event-stream", listOf(
                            """{"choices":[{"delta":{"role":"assistant","content":null,"reasoning":"Hmm"}}]}""",
                            """{"choices":[{"delta":{"content":"Hel"}}]}""",
                            """{"choices":[{"delta":{"content":"lo"}}]}""",
                            """{"choices":[{"delta":{},"finish_reason":"stop"}]}""",
                        ).joinToString("") { d -> ": keep-alive\n\ndata: $d\n\n" } + "data: [DONE]\n\n")
                    }
                    val bytes = reply.toByteArray()
                    it.getOutputStream().write("HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray() + bytes)
                }
            }
        }
    }
    private fun provider(key: String) = Provider("t", "Test AI", "", "http://127.0.0.1:${server.localPort}/v1/", "m1", "").also { it.key = key }

    @After
    fun tearDown() = server.close()

    @Test
    fun streamsReasoningAndAnswer() {
        val seen = mutableListOf<Pair<String, String>>()
        val reply = Cloud.chat(provider("good"), JSONArray().put(chatMsg("user", "hi")), null, null) { t, a, _, _ -> seen += t to a }
        assertEquals("Hello", reply.text)
        assertEquals("Hmm", reply.think)
        // updates are throttled, but the first piece and the whole answer are always shown
        assertEquals("Hmm" to "", seen.first())
        assertEquals("Hmm" to "Hello", seen.last())
        assertTrue(body.contains("\"model\":\"m1\"") && body.contains("\"stream\":true") && !body.contains("\"tools\""))
    }

    @Test
    fun collectsNativeToolCalls() {
        val reply = Cloud.chat(provider("good"), JSONArray().put(chatMsg("user", "hi")), JSONArray().put(org.json.JSONObject().put("type", "function")), "high", { _, _, _, _ -> })
        assertEquals(listOf("web_search", "run_js"), reply.calls.map { it.name })
        assertEquals(mapOf("query" to "lisbon"), reply.calls[0].args)
        assertEquals(mapOf("code" to "1+1", "n" to "2"), reply.calls[1].args)
        assertEquals(listOf("c1", "g2"), reply.calls.map { it.id })
        assertEquals("{\"google\":{\"thought_signature\":\"s\"}}", reply.calls[1].extra.toString())
        assertTrue(body.contains("\"reasoning_effort\":\"high\""))
    }

    @Test
    fun plainErrors() {
        val bad = runCatching { Cloud.chat(provider("bad"), JSONArray(), null, null) { _, _, _, _ -> } }.exceptionOrNull()
        assertEquals("Test AI didn't accept the key. Check it in Settings.", bad?.message)
        val mid = runCatching { Cloud.chat(provider("good"), JSONArray().put(chatMsg("user", "broken")), null, null) { _, _, _, _ -> } }.exceptionOrNull()
        assertEquals("Test AI: Provider returned error", mid?.message)
    }

    @Test
    fun listsModels() = assertEquals(listOf("alpha", "zeta"), Cloud.models(provider(""), "good"))

    @Test
    fun fitChatTrimsAndMerges() {
        val chat = listOf(chatMsg("user", "a".repeat(50)), chatMsg("assistant", "b"), chatMsg("user", "c"), chatMsg("user", "d"), chatMsg("assistant", "e"))
        assertEquals(listOf("user" to "c\n\nd", "assistant" to "e"), fitChat(chat, 10).map { it.getString("role") to it.getString("content") })
        assertEquals(4, fitChat(chat, 1000).size)
        // a single message over the budget is still sent
        assertEquals(1, fitChat(listOf(chatMsg("user", "x".repeat(99))), 10).size)
        // tool calls and their results are never merged: each result answers one call
        val call = org.json.JSONObject().put("role", "assistant").put("tool_calls", JSONArray().put(org.json.JSONObject().put("id", "a")))
        fun result(id: String) = org.json.JSONObject().put("role", "tool").put("tool_call_id", id).put("content", "r")
        val tools = listOf(chatMsg("user", "q"), call, result("a"), result("b"), chatMsg("assistant", "done"))
        assertEquals(listOf("user", "assistant", "tool", "tool", "assistant"), fitChat(tools, 1000).map { it.getString("role") })
    }
}
