package com.localrunner

import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ModelFile(val label: String, val url: String, val name: String, val gb: String) {
    val file get() = File(App.ctx.getExternalFilesDir("models"), name)
    private val key get() = "dl_$name"
    private val dm get() = App.ctx.getSystemService(DownloadManager::class.java)

    val ready get() = file.exists() && !App.prefs.contains(key)

    fun download() {
        file.delete()
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(url))
                .setTitle(label)
                .setDestinationInExternalFilesDir(App.ctx, "models", name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        )
        App.prefs.edit { putLong(key, id) }
    }

    /** 0..1 while downloading, null when idle. Clears the download marker once finished. */
    fun progress(): Float? {
        val id = App.prefs.getLong(key, -1)
        if (id < 0) return null
        dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (!c.moveToFirst()) { App.prefs.edit { remove(key) }; return null }
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            if (status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED) {
                if (status == DownloadManager.STATUS_FAILED) file.delete()
                App.prefs.edit { remove(key) }
                return null
            }
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return if (total > 0) done.toFloat() / total else 0f
        }
    }
}

object App {
    lateinit var ctx: Context
    lateinit var prefs: SharedPreferences

    // Q4_0 is the fastest 4-bit format on phone CPUs: llama.cpp repacks it for dotprod/i8mm and KleidiAI.
    val LLM = ModelFile(
        "Qwen3.5-9B · Q4_0",
        "https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_0.gguf",
        "Qwen3.5-9B-Q4_0.gguf", "5.4 GB",
    )
    // One-step SDXS (SD1.5 family): about 0.7 GB, small enough to sit next to the 9B model.
    val IMG = ModelFile(
        "SDXS 512 · Image",
        "https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF/resolve/main/sdxs-512-tinySDdistilled_Q8_0.gguf",
        "sdxs-512.gguf", "0.7 GB",
    )

    var introDone by mutableStateOf(false)
    var nCtx by mutableIntStateOf(8192)
    var think by mutableStateOf(false)
    var imported by mutableStateOf<String?>(null)
    val servers = mutableStateListOf<Server>()
    val threads by lazy { perfCores() }
    private var importedFd: ParcelFileDescriptor? = null

    fun init(c: Context) {
        if (::ctx.isInitialized) return
        ctx = c.applicationContext
        prefs = ctx.getSharedPreferences("lr", Context.MODE_PRIVATE)
        introDone = prefs.getBoolean("intro", false)
        nCtx = prefs.getInt("ctx", 8192)
        think = prefs.getBoolean("think", false)
        imported = prefs.getString("imported", null)
        val arr = JSONArray(prefs.getString("servers", "[]"))
        for (i in 0 until arr.length()) arr.getJSONObject(i).let {
            servers += Server(it.getString("name"), it.getString("url"), it.optString("token"), it.optString("auth"))
        }
        Skills.load(ctx)
        History.load()
        Llm.init(ctx.applicationInfo.nativeLibraryDir)
    }

    fun save() = prefs.edit {
        putBoolean("intro", introDone)
        putInt("ctx", nCtx)
        putBoolean("think", think)
        putString("imported", imported)
        putString("servers", JSONArray(servers.map {
            JSONObject().put("name", it.name).put("url", it.url).put("token", it.token).put("auth", it.auth)
        }).toString())
    }

    /** Stores a refreshed sign-in from a background thread. */
    fun replace(s: Server) = Handler(Looper.getMainLooper()).post {
        val i = servers.indexOfFirst { it.name == s.name }
        if (i >= 0) servers[i] = s
        save()
    }

    /** An imported .gguf is opened through its content URI and read via /proc/self/fd. */
    fun modelPath(): String? {
        imported?.let { uri ->
            if (importedFd == null) importedFd = runCatching {
                ctx.contentResolver.openFileDescriptor(Uri.parse(uri), "r")
            }.getOrNull()
            importedFd?.let { return "/proc/self/fd/${it.fd}" }
        }
        return if (LLM.ready) LLM.file.path else null
    }

    fun clearImport() {
        importedFd?.close()
        importedFd = null
        imported = null
        save()
    }

    /** Threads = big cores only; little cores slow every matmul down to their pace. */
    private fun perfCores(): Int {
        val freqs = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
            runCatching { File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
        }
        if (freqs.isEmpty()) return 4
        val max = freqs.max()
        return freqs.count { it >= max * 3 / 4 }.coerceIn(2, 8)
    }
}
