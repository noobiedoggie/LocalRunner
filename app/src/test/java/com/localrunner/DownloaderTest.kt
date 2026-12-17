package com.localrunner

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class DownloaderTest {
    private val data = Random(7).nextBytes(1_000_003)
    private val served = AtomicInteger()  // bytes sent from /cdn
    private val expireOnce = AtomicInteger(0)
    private val dir = Files.createTempDirectory("dl").toFile()

    // /file redirects to /cdn like Hugging Face does; /cdn serves byte ranges
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/file") { ex ->
            ex.responseHeaders.add("Location", "/cdn")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        createContext("/cdn") { ex ->
            val (a, b) = ex.requestHeaders.getFirst("Range").removePrefix("bytes=").split('-').map { it.toInt() }
            if (a > 0 && expireOnce.getAndDecrement() > 0) {
                ex.sendResponseHeaders(403, -1)
                ex.close()
                return@createContext
            }
            ex.responseHeaders.add("Content-Range", "bytes $a-$b/${data.size}")
            ex.sendResponseHeaders(206, (b - a + 1).toLong())
            ex.responseBody.use { it.write(data, a, b - a + 1) }
            served.addAndGet(b - a + 1)
        }
        executor = java.util.concurrent.Executors.newFixedThreadPool(8)
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}/file"

    @After
    fun tearDown() {
        server.stop(0)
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
