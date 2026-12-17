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

/** A model download of one or more parts (url to file name). A split GGUF keeps its "-0000N-of-0000M" names:
 *  llama.cpp opens the first part and finds the others next to it. */
class ModelFile(val label: String, val gb: String, private val parts: List<Pair<String, String>>) {
    constructor(label: String, url: String, name: String, gb: String) : this(label, gb, listOf(url to name))

    private fun f(name: String) = File(App.ctx.getExternalFilesDir("models"), name)
    private fun key(name: String) = "dl_$name"
    private fun done(name: String) = f(name).exists() && !App.prefs.contains(key(name))
    private val dm get() = App.ctx.getSystemService(DownloadManager::class.java)

    val file get() = f(parts[0].second)
    val ready get() = parts.all { done(it.second) }

    fun download() = parts.filterNot { done(it.second) }.forEach { (url, name) ->
        f(name).delete()
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(url))
                .setTitle(if (parts.size > 1) "$label · part ${parts.indexOfFirst { it.second == name } + 1} of ${parts.size}" else label)
                .setDestinationInExternalFilesDir(App.ctx, "models", name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        )
        App.prefs.edit { putLong(key(name), id) }
    }

    fun remove() = parts.forEach { (_, name) ->
        App.prefs.getLong(key(name), -1).let { if (it >= 0) dm.remove(it) }
        App.prefs.edit { remove(key(name)) }
        f(name).delete()
    }

    /** 0..1 over all parts while any part downloads, null when idle. Clears each part's marker once it finished. */
    fun progress(): Float? {
        var busy = false
        var got = 0L
        var total = 0L
        for ((_, name) in parts) {
            val id = App.prefs.getLong(key(name), -1)
            if (id < 0) {
                if (f(name).exists()) f(name).length().let { got += it; total += it }
                continue
            }
            dm.query(DownloadManager.Query().setFilterById(id)).use { c ->
                if (!c.moveToFirst()) { App.prefs.edit { remove(key(name)) }; return@use }
                val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                if (status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED) {
                    if (status == DownloadManager.STATUS_FAILED) f(name).delete()
                    App.prefs.edit { remove(key(name)) }
                    return@use
                }
                busy = true
                got += c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)).coerceAtLeast(0)
                total += c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).coerceAtLeast(0)
            }
        }
        return if (!busy) null else if (total > 0) got.toFloat() / total else 0f
    }
}

/** A chat model the app can run: its download and how it writes a conversation. */
class Brain(val id: String, val name: String, val about: String, val file: ModelFile, val format: Format)

object App {
    lateinit var ctx: Context
    lateinit var prefs: SharedPreferences

    // Q4_0 is the fastest 4-bit format on phone CPUs: llama.cpp repacks it for dotprod/i8mm and KleidiAI.
    val LLM = ModelFile(
        "Qwen3.5-9B · Q4_0",
        "https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_0.gguf",
        "Qwen3.5-9B-Q4_0.gguf", "5.4 GB",
    )
    // Qwen4 MoE: 3B of 35B weights work per word. 2-bit experts; part 2 is only the n-gram lookup table,
    // which llama.cpp reads row by row from storage (lazy mmap), so it costs storage, not RAM.
    val LLM4 = ModelFile(
        "Qwen4-35B-A3B · 2-bit", "23 GB",
        (1..2).map { "Qwen4-35B-A3B-UD-IQ2_XXS-0000$it-of-00002.gguf" }
            .map { "https://huggingface.co/unsloth/Qwen4-35B-A3B-GGUF/resolve/main/UD-IQ2_XXS/$it" to it },
    )
    val BRAINS = listOf(
        Brain("qwen35-9b", "Qwen3.5 9B", "Fast and light. Works on most phones.", LLM, Qwen35),
        Brain("qwen4-35b", "Qwen4 35B", "Smarter, needs 12 GB of RAM and 25 GB free.", LLM4, Qwen4),
    )
    var brainId by mutableStateOf(BRAINS[0].id)
    val brain get() = BRAINS.find { it.id == brainId } ?: BRAINS[0]

    // One-step SDXS (SD1.5 family): about 0.7 GB, small enough to sit next to the 9B model.
    val IMG = ModelFile(
        "SDXS 512 · Image",
        "https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF/resolve/main/sdxs-512-tinySDdistilled_Q8_0.gguf",
        "sdxs-512.gguf", "0.7 GB",
    )

    var introDone by mutableStateOf(false)
    var nCtx by mutableIntStateOf(8192)
    var think by mutableStateOf(false)
    var expand by mutableStateOf(true)  // short task messages get a detailed prompt written first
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
        brainId = prefs.getString("brain", null) ?: BRAINS[0].id
        expand = prefs.getBoolean("expand", true)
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
        putString("brain", brainId)
        putBoolean("expand", expand)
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
        return brain.file.takeIf { it.ready }?.file?.path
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
