package com.localrunner

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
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
    private fun key(name: String) = DownloadService.QUEUE + name
    private fun done(name: String) = f(name).exists() && !App.prefs.contains(key(name))

    val file get() = f(parts[0].second)
    fun path(i: Int) = f(parts[i].second).path
    val ready get() = parts.all { done(it.second) }
    val error get() = parts.firstNotNullOfOrNull { Downloads.failed[it.second] }

    fun download() {
        parts.filterNot { done(it.second) }.forEach { (url, name) ->
            Downloads.failed.remove(name)
            App.prefs.edit { putString(key(name), url) }
        }
        App.askNotify()
        App.ctx.startForegroundService(android.content.Intent(App.ctx, DownloadService::class.java))
    }

    fun remove() = parts.forEach { (_, name) ->
        App.prefs.edit { remove(key(name)) }
        Downloads.running[name]?.stop = true
        Downloads.failed.remove(name)
        listOf("", ".part", ".map").forEach { File(f(name).path + it).delete() }
    }

    /** 0..1 over all parts while any part is queued or downloading, null when idle. */
    fun progress(): Float? {
        var busy = false
        var got = 0L
        var total = 0L
        for ((_, name) in parts) {
            val d = Downloads.running[name]
            when {
                d != null -> { busy = true; got += d.got.get(); total += d.total }
                done(name) -> f(name).length().let { got += it; total += it }
                App.prefs.contains(key(name)) && !Downloads.failed.containsKey(name) -> { busy = true; total += App.prefs.getLong("size_$name", 0) }
            }
        }
        return if (!busy) null else if (total > 0) got.toFloat() / total else 0f
    }

    /** "23 MB/s · 4 min left" while downloading. */
    fun detail(): String {
        val p = progress() ?: return ""
        val total = parts.sumOf { (_, n) -> Downloads.running[n]?.total?.takeIf { it > 0 } ?: App.prefs.getLong("size_$n", 0) }
        return if (Downloads.speed <= 0 || total <= 0) "" else "${rate(Downloads.speed)} · ${eta(((1 - p) * total).toLong(), Downloads.speed)}"
    }
}

/** A chat model the app can run: its download and how it writes a conversation. */
class Brain(val id: String, val name: String, val about: String, val file: ModelFile, val format: Format)

/** An image model. A split one has three parts: diffusion model, text encoder, VAE. [hint] tells the AI how to write prompts. */
class Painter(val id: String, val name: String, val about: String, val file: ModelFile, val steps: Int, val split: Boolean, val hint: String)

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
        Brain("qwen4-35b", "Qwen4 35B", "Smarter. For phones with 12 GB of RAM.", LLM4, Qwen4),
    )
    var brainId by mutableStateOf(BRAINS[0].id)
    val brain get() = BRAINS.find { it.id == brainId } ?: BRAINS[0]

    // One-step SDXS (SD1.5 family): about 0.7 GB, small enough to sit next to the 9B model.
    val IMG = ModelFile(
        "SDXS 512 · Image",
        "https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF/resolve/main/sdxs-512-tinySDdistilled_Q8_0.gguf",
        "sdxs-512.gguf", "0.7 GB",
    )
    // FLUX.2 klein 4B, 4 steps. Measured on 4 CPU cores: 263 s and 4.4 GB for 512x512. Its text encoder is plain Qwen3-4B.
    val KLEIN4 = ModelFile(
        "FLUX.2 klein 4B · Image", "5.3 GB",
        listOf(
            "https://huggingface.co/leejet/FLUX.2-klein-4B-GGUF/resolve/main/flux-2-klein-4b-Q4_0.gguf" to "flux-2-klein-4b-Q4_0.gguf",
            "https://huggingface.co/unsloth/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf" to "Qwen3-4B-Q4_K_M.gguf",
            "https://huggingface.co/Comfy-Org/Flux-2-Klein-4B/resolve/main/split_files/vae/flux2-vae.safetensors" to "flux2-vae.safetensors",
        ),
    )
    val PAINTERS = listOf(
        Painter("sdxs", "Quick sketch", "A picture in seconds. Simple images.", IMG, 1, false,
            "English, comma-separated visual keywords: subject, details, style, lighting"),
        Painter("klein4b", "FLUX.2 klein", "Photo quality, can write words in the picture. About 4 minutes each. For 12 GB of RAM.", KLEIN4, 4, true,
            "English description in one or two full sentences: subject, setting, style, lighting, and any words to show, in quotes"),
    )
    var painterId by mutableStateOf(PAINTERS[0].id)
    /** The chosen image model if downloaded, else any downloaded one, else null. */
    val painter get() = PAINTERS.find { it.id == painterId && it.file.ready } ?: PAINTERS.find { it.file.ready }

    var cloudId by mutableStateOf("")  // the online AI in use; empty = the AI on this phone
    /** The online AI in use, if its key is set. */
    val cloud get() = Cloud.PROVIDERS.find { it.id == cloudId && it.key.isNotBlank() }

    var introDone by mutableStateOf(false)
    var nCtx by mutableIntStateOf(8192)
    var think by mutableStateOf(false)
    var effort by mutableIntStateOf(1)  // 0 low, 1 medium, 2 high, 3 persistent (high, then checks and improves its answer)
    var expand by mutableStateOf(true)  // short task messages get a detailed prompt written first
    var imported by mutableStateOf<String?>(null)
    val servers = mutableStateListOf<Server>()
    val threads by lazy { perfCores() }
    private var importedFd: ParcelFileDescriptor? = null

    var askNotify: () -> Unit = {}

    /** Why the app closed last time, if it crashed or froze, once, so the user can send it. Java crashes are saved by
     *  init's handler; native crashes and freezes come from Android's own record (Android 11+). */
    fun lastCrash(): String? {
        val f = File(ctx.filesDir, "crash.txt")
        val saved = runCatching { f.readText() }.getOrNull().also { f.delete() }
        val exit = if (Build.VERSION.SDK_INT < 30) null else runCatching {
            ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()
        }.getOrNull()?.takeIf { it.timestamp > prefs.getLong("seen_exit", 0) }
        exit?.let { prefs.edit { putLong("seen_exit", it.timestamp) } }
        if (saved != null) return saved
        val what = when (exit?.reason) {
            ApplicationExitInfo.REASON_CRASH -> "Crash"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
            ApplicationExitInfo.REASON_ANR -> "Froze (not responding)"
            else -> return null
        }
        // a native crash's record is binary: keep its readable parts (the library and function names)
        val trace = runCatching { exit!!.traceInputStream?.use { String(it.readBytes(), Charsets.ISO_8859_1) } }.getOrNull().orEmpty()
            .replace(Regex("[^\\x20-\\x7E\\n]+"), " ").take(12_000)
        return "$what: ${exit!!.description}\n\n$trace"
    }

    fun init(c: Context) {
        if (::ctx.isInitialized) return
        ctx = c.applicationContext
        prefs = ctx.getSharedPreferences("lr", Context.MODE_PRIVATE)
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { File(ctx.filesDir, "crash.txt").writeText(Log.getStackTraceString(e)) }
            system?.uncaughtException(t, e)
        }
        // a download started by the old system downloader: drop it, Get starts it again with the faster one
        prefs.all.keys.filter { it.startsWith("dl_") }.forEach { k ->
            runCatching { ctx.getSystemService(android.app.DownloadManager::class.java).remove(prefs.getLong(k, -1)) }
            File(ctx.getExternalFilesDir("models"), k.removePrefix("dl_")).delete()
            prefs.edit { remove(k) }
        }
        introDone = prefs.getBoolean("intro", false)
        nCtx = prefs.getInt("ctx", 8192)
        think = prefs.getBoolean("think", false)
        effort = prefs.getInt("effort", 1).coerceIn(0, 3)
        brainId = prefs.getString("brain", null) ?: BRAINS[0].id
        painterId = prefs.getString("painter", null) ?: PAINTERS[0].id
        expand = prefs.getBoolean("expand", true)
        cloudId = prefs.getString("cloud", null).orEmpty()
        Cloud.PROVIDERS.forEach {
            it.key = prefs.getString("key_${it.id}", null).orEmpty()
            it.model = prefs.getString("model_${it.id}", null) ?: it.default
        }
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
        putInt("effort", effort)
        putString("brain", brainId)
        putString("painter", painterId)
        putBoolean("expand", expand)
        putString("cloud", cloudId)
        Cloud.PROVIDERS.forEach {
            putString("key_${it.id}", it.key)
            putString("model_${it.id}", it.model)
        }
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
