package com.localrunner

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.random.Random

class DownloaderTest {
    private val data = Random(7).nextBytes(1_000_003)
    private val served = AtomicInteger()  // bytes sent from /cdn
    private val expireOnce = AtomicInteger(0)
    private val dir = Files.createTempDirectory("dl").toFile()

    // /file redirects to /cdn like Hugging Face does; /cdn serves byte ranges. A plain socket server, because
    // Android unit tests have no com.sun.net.httpserver.
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newFixedThreadPool(8)
    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                pool.execute { sock.use { serve(it) } }
            }
        }
    }
    private val url = "http://127.0.0.1:${server.localPort}/file"

    private fun serve(sock: Socket) {
        val inp = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val path = inp.readLine()?.split(' ')?.getOrNull(1) ?: return
        val headers = generateSequence { inp.readLine()?.takeIf { it.isNotEmpty() } }
            .associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
        val out = sock.getOutputStream()
        fun head(status: String, vararg h: String) = out.write(("HTTP/1.1 $status\r\n" + h.joinToString("") { "$it\r\n" } + "Connection: close\r\n\r\n").toByteArray())
        if (path == "/file") return head("302 Found", "Location: /cdn", "Content-Length: 0")
        val (a, b) = headers.getValue("range").removePrefix("bytes=").split('-').map { it.toInt() }
        if (a > 0 && expireOnce.getAndDecrement() > 0) return head("403 Forbidden", "Content-Length: 0")
        head("206 Partial Content", "Content-Range: bytes $a-$b/${data.size}", "Content-Length: ${b - a + 1}")
        out.write(data, a, b - a + 1)
        out.flush()
        served.addAndGet(b - a + 1)
    }

    @After
    fun tearDown() {
        server.close()
        pool.shutdownNow()
        dir.deleteRecursively()
    }

    @Test
    fun downloadsAllRangesInParallel() {
        val dest = File(dir, "m.gguf")
        assertTrue(RangeDownload(url, dest, conns = 4, chunk = 65_536).run())
        assertArrayEquals(data, dest.readBytes())
        assertFalse(File(dest.path + ".part").exists() || File(dest.path + ".map").exists())
    }

    @Test
    fun resumesWithoutFetchingDoneChunksAgain() {
        val dest = File(dir, "m.gguf")
        val first = RangeDownload(url, dest, conns = 2, chunk = 65_536)
        Thread { while (first.got.get() < 400_000) Thread.sleep(1); first.stop = true }.start()
        assertFalse(first.run())
        assertFalse(dest.exists())
        val before = served.get()
        val second = RangeDownload(url, dest, conns = 4, chunk = 65_536)
        assertTrue(second.run())
        assertArrayEquals(data, dest.readBytes())
        // the second run only fetched what the first had not finished (plus the 1-byte size probes)
        assertTrue(served.get() - before < data.size - 300_000)
        assertEquals(data.size.toLong(), second.got.get())
    }

    @Test
    fun followsAnExpiredLinkAgain() {
        expireOnce.set(1)
        val dest = File(dir, "m.gguf")
        assertTrue(RangeDownload(url, dest, conns = 3, chunk = 100_000).run())
        assertArrayEquals(data, dest.readBytes())
    }
}
