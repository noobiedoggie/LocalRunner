package com.localrunner

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.PowerManager
import androidx.core.content.edit
import java.io.File
import kotlin.concurrent.thread

/** Runs the queued model downloads one file at a time, each over several connections, and keeps going with
 *  the screen off. A failed file leaves its queue entry and is retried by the next Get, from where it stopped. */
class DownloadService : Service() {
    private var worker: Thread? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        App.init(this)
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, note("Starting…", 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (worker?.isAlive != true) worker = thread {
            work()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_STICKY
    }

    private fun queue() = App.prefs.all.filter { it.key.startsWith(QUEUE) && it.value is String }
        .map { it.key.removePrefix(QUEUE) to it.value as String }.filterNot { Downloads.failed.containsKey(it.first) }

    private fun work() {
        val wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "localrunner:download")
        @Suppress("DEPRECATION")
        val wifi = getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "localrunner:download")
        wake.acquire(12 * 3600_000L)
        wifi.acquire()
        try {
            // sizes first, so a model in several parts shows one honest percentage
            queue().filterNot { App.prefs.contains("size_${it.first}") }.forEach { (name, url) ->
                runCatching { RangeDownload(url, File(getExternalFilesDir("models"), name)).size() }
                    .onSuccess { App.prefs.edit { putLong("size_$name", it) } }
            }
            while (true) {
                val (name, url) = queue().firstOrNull() ?: break
                val d = RangeDownload(url, File(getExternalFilesDir("models"), name))
                Downloads.running[name] = d
                val ticker = thread { tick(d) }
                try {
                    if (d.run() || !App.prefs.contains(QUEUE + name)) App.prefs.edit { remove(QUEUE + name) }
                } catch (e: Exception) {
                    Downloads.failed[name] = e.message ?: "Download failed"
                } finally {
                    Downloads.running.remove(name)
                    ticker.interrupt()
                }
            }
        } finally {
            Downloads.speed = 0
            wifi.release()
            wake.release()
        }
    }

    private fun tick(d: RangeDownload) {
        var last = d.got.get()
        try {
            while (true) {
                Thread.sleep(1000)
                val now = d.got.get()
                Downloads.speed = if (Downloads.speed == 0L) now - last else (Downloads.speed * 7 + (now - last) * 3) / 10
                last = now
                if (d.total > 0) {
                    val pct = (now * 100 / d.total).toInt()
                    getSystemService(NotificationManager::class.java).notify(1, note("$pct% · ${rate(Downloads.speed)} · ${eta(d.total - now, Downloads.speed)}", pct))
                }
            }
        } catch (_: InterruptedException) {
        }
    }

    private fun note(text: String, pct: Int): Notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_download)
        .setContentTitle("Downloading the AI")
        .setContentText(text)
        .setProgress(100, pct, pct == 0)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .build()

    companion object {
        const val CHANNEL = "downloads"
        const val QUEUE = "get_"
    }
}

fun rate(bytesPerSec: Long) = if (bytesPerSec >= 1 shl 20) "${bytesPerSec shr 20} MB/s" else "${bytesPerSec shr 10} KB/s"

fun eta(left: Long, bytesPerSec: Long): String {
    if (bytesPerSec <= 0) return "…"
    val s = left / bytesPerSec
    return when {
        s < 60 -> "less than a minute left"
        s < 3600 -> "${s / 60 + 1} min left"
        else -> "${s / 3600} h ${s % 3600 / 60} min left"
    }
}
