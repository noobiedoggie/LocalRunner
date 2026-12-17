package com.localrunner

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** Downloads [url] into [dest] over [conns] connections at once, one [chunk]-sized range each, like a download
 *  accelerator: one connection is often capped well below the line speed. Data goes to "<dest>.part" and a
 *  one-byte-per-chunk map "<dest>.map", so a stopped or failed download resumes where it was. */
class RangeDownload(private val url: String, private val dest: File, private val conns: Int = 6, private val chunk: Long = 16L shl 20) {
    val got = AtomicLong(0)
    @Volatile var total = 0L
    @Volatile var stop = false
    @Volatile private var cdn = url  // the redirect target; signed CDN links expire, so it is fetched again on 401/403

    /** Content length, read without downloading the file. */
    fun size(): Long = probe().also { total = it }

    /** Blocks until done (true), stopped (false) or failed (throws). */
    fun run(): Boolean {
        val size = if (total > 0) total else size()
        val part = File(dest.path + ".part")
        val mapFile = File(dest.path + ".map")
        val n = ((size + chunk - 1) / chunk).toInt()
        val map = if (part.length() == size && mapFile.length() == n.toLong()) mapFile.readBytes() else ByteArray(n).also { part.delete() }
        RandomAccessFile(part, "rw").use { it.setLength(size) }
        got.set((0 until n).filter { map[it] == DONE }.sumOf { end(it, size) - it * chunk + 1 })
        val next = AtomicInteger(0)
        val error = AtomicReference<Throwable?>()
        (0 until conns).map {
            thread(name = "download-$it") {
                FileChannel.open(part.toPath(), StandardOpenOption.WRITE).use { ch ->
                    while (error.get() == null && !stop) {
                        val i = next.getAndIncrement()
                        if (i >= n) break
                        if (map[i] == DONE) continue
                        try {
                            fetch(i * chunk, end(i, size), ch)
                            synchronized(map) { map[i] = DONE; mapFile.writeBytes(map) }
                        } catch (e: Throwable) {
                            error.compareAndSet(null, e)
                        }
                    }
                }
            }
        }.forEach { it.join() }
        if (stop) return false
        error.get()?.let { throw it }
        dest.delete()
        if (!part.renameTo(dest)) throw IOException("Couldn't save ${dest.name}")
        mapFile.delete()
        return true
    }

    private fun end(i: Int, size: Long) = minOf(size, (i + 1) * chunk) - 1

    private fun open(range: String): HttpURLConnection = (URL(cdn).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000
        readTimeout = 30_000
        setRequestProperty("Range", "bytes=$range")
    }

    private fun probe(): Long {
        cdn = url
        val c = open("0-0")
        try {
            if (c.responseCode != 206) throw IOException("Download server said ${c.responseCode}")
            cdn = c.url.toString()
            return c.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: throw IOException("No file size")
        } finally {
            c.disconnect()
        }
    }

    /** One range, retried with backoff; a failed try takes back the bytes it had counted. */
    private fun fetch(from: Long, to: Long, ch: FileChannel) {
        var attempt = 0
        while (true) {
            var counted = 0L
            try {
                val c = open("$from-$to")
                try {
                    when (c.responseCode) {
                        206 -> {}
                        401, 403, 410 -> { probe(); throw IOException("link expired") }
                        else -> throw IOException("Download server said ${c.responseCode}")
                    }
                    val buf = ByteArray(256 shl 10)
                    var pos = from
                    c.inputStream.use { inp ->
                        while (pos <= to) {
                            if (stop) throw IOException("stopped")
                            val r = inp.read(buf, 0, minOf(buf.size.toLong(), to - pos + 1).toInt())
                            if (r < 0) throw IOException("Connection closed early")
                            val bb = ByteBuffer.wrap(buf, 0, r)
                            while (bb.hasRemaining()) ch.write(bb, pos + bb.position())
                            pos += r
                            counted += r
                            got.addAndGet(r.toLong())
                        }
                    }
                    return
                } finally {
                    c.disconnect()
                }
            } catch (e: IOException) {
                got.addAndGet(-counted)
                if (stop || ++attempt > 6) throw e
                Thread.sleep(1000L shl minOf(attempt, 5))
            }
        }
    }

    private companion object {
        const val DONE: Byte = 1
    }
}

/** Model downloads that are running; the queue itself lives in prefs ("get_<file>" = url) so it survives a restart. */
object Downloads {
    val running = java.util.concurrent.ConcurrentHashMap<String, RangeDownload>()
    val failed = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile var speed = 0L  // bytes per second, smoothed
}
