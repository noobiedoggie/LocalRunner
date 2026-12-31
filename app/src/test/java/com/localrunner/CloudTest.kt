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
        val text = Cloud.chat(provider("good"), JSONArray().put(chatMsg("user", "hi"))) { t, a -> seen += t to a }
        assertEquals("Hello", text)
        assertEquals(listOf("Hmm" to "", "Hmm" to "Hel", "Hmm" to "Hello", "Hmm" to "Hello"), seen)
        assertTrue(body.contains("\"model\":\"m1\"") && body.contains("\"stream\":true"))
    }

    @Test
    fun plainErrors() {
        val bad = runCatching { Cloud.chat(provider("bad"), JSONArray()) { _, _ -> } }.exceptionOrNull()
        assertEquals("Test AI didn't accept the key. Check it in Settings.", bad?.message)
        val mid = runCatching { Cloud.chat(provider("good"), JSONArray().put(chatMsg("user", "broken"))) { _, _ -> } }.exceptionOrNull()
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
    }
}
