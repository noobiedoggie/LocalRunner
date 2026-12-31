package com.localrunner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL

/** An online AI with an OpenAI-style chat API. [keys] is the page where the user makes a key. */
/** One answer: the text, the reasoning, and the tools it calls (native tool calling only). */
class Reply(val text: String, val think: String, val calls: List<Call>)

class Provider(val id: String, val name: String, val about: String, val base: String, val default: String, val keys: String) {
    var key by mutableStateOf("")
    var model by mutableStateOf(default)
}

object Cloud {
    val PROVIDERS = listOf(
        Provider("gemini", "Google AI Studio", "Gemini models. Free to start.", "https://generativelanguage.googleapis.com/v1beta/openai/", "gemini-2.5-flash", "https://aistudio.google.com/apikey"),
        Provider("groq", "Groq", "Open models, very fast. Free to start.", "https://api.groq.com/openai/v1/", "openai/gpt-oss-120b", "https://console.groq.com/keys"),
        Provider("openrouter", "OpenRouter", "Hundreds of models with one key. Type “free” in Model for free ones.", "https://openrouter.ai/api/v1/", "openrouter/auto", "https://openrouter.ai/settings/keys"),
        Provider("openai", "OpenAI", "GPT models.", "https://api.openai.com/v1/", "gpt-5-mini", "https://platform.openai.com/api-keys"),
        Provider("mistral", "Mistral", "Mistral models. Free to start.", "https://api.mistral.ai/v1/", "mistral-medium-latest", "https://console.mistral.ai/api-keys"),
        Provider("deepseek", "DeepSeek", "DeepSeek models.", "https://api.deepseek.com/v1/", "deepseek-chat", "https://platform.deepseek.com/api_keys"),
        Provider("cerebras", "Cerebras", "Open models, very fast. Free to start.", "https://api.cerebras.ai/v1/", "gpt-oss-120b", "https://cloud.cerebras.ai"),
        Provider("xai", "xAI", "Grok models.", "https://api.x.ai/v1/", "grok-4", "https://console.x.ai"),
        Provider("nvidia", "NVIDIA NIM", "Open models hosted by NVIDIA. Free to start.", "https://integrate.api.nvidia.com/v1/", "meta/llama-3.3-70b-instruct", "https://build.nvidia.com/settings/api-keys"),
    )

    // speech, pictures, embeddings and safety classifiers are listed too, but can't chat
    private val NOT_CHAT = Regex("embed|whisper|tts|rerank|moderation|dall-e|imagen|veo|-image|audio|transcribe|realtime|speech|guard", RegexOption.IGNORE_CASE)

    @Volatile private var live: HttpURLConnection? = null

    private fun open(p: Provider, key: String, path: String) = (URL(p.base + path).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000
        readTimeout = 180_000  // reasoning models can think for minutes before the first word
        setRequestProperty("Authorization", "Bearer ${key.trim()}")
    }

    /** The chat models [key] can use, sorted. */
    fun models(p: Provider, key: String): List<String> {
        val c = open(p, key, "models")
        try {
            check(c, p)
            val data = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("data")
            return (0 until data.length()).map { data.getJSONObject(it).getString("id").removePrefix("models/") }
                .filterNot { NOT_CHAT.containsMatchIn(it) }.sorted()
        } finally {
            c.disconnect()
        }
    }

    /** Streams one reply. [tools] go through the API's tool calling (null: none); [effort] is low or high (null: the
     *  model's default). [onDelta] gets the reasoning, the
     *  answer, and the name and arguments of the tool call being written, so far, about 20 times a second.
     *  Errors the user can act on are thrown as IllegalStateException; network trouble as IOException. */
    fun chat(p: Provider, messages: JSONArray, tools: JSONArray?, effort: String?, onDelta: (String, String, String, String) -> Unit): Reply {
        val c = open(p, p.key, "chat/completions")
        live = c
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            val req = JSONObject().put("model", p.model.trim()).put("messages", messages).put("stream", true)
            if (tools != null) req.put("tools", tools)
            // OpenRouter takes the effort its own way and passes it to each model in that model's form
            if (effort != null) if (p.id == "openrouter") req.put("reasoning", JSONObject().put("effort", effort)) else req.put("reasoning_effort", effort)
            c.outputStream.use { it.write(req.toString().toByteArray()) }
            check(c, p)
            val think = StringBuilder()
            val text = StringBuilder()
            val calls = mutableListOf<Part>()
            var shown = 0L
            fun emit() = calls.lastOrNull().let { onDelta(think.toString(), text.toString(), it?.name.orEmpty(), it?.args?.toString().orEmpty()) }
            c.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (!line.startsWith("data:")) continue  // ": keep-alive" comments and blank lines
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val o = JSONObject(data)
                    o.optJSONObject("error")?.let { error("${p.name}: ${short(it.optString("message"))}") }
                    val d = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
                    // a JSON null is not a String, so missing and null fields are both skipped
                    ((d.opt("reasoning") ?: d.opt("reasoning_content")) as? String)?.let { think.append(it) }
                    (d.opt("content") as? String)?.let { text.append(it) }
                    d.optJSONArray("tool_calls")?.let { addCalls(calls, it) }
                    // fast models send hundreds of pieces a second: redrawing each one froze the screen
                    val now = System.nanoTime()
                    if (now - shown > 50_000_000) { shown = now; emit() }
                }
            }
            emit()
            val stamp = System.currentTimeMillis()
            return Reply(text.toString(), think.toString(), calls.filter { it.name.isNotEmpty() }.mapIndexed { i, t ->
                Call(t.name, toolArgs(t.args.toString()), t.id.ifEmpty { "call_${stamp}_$i" }, t.extra)
            })
        } finally {
            live = null
            c.disconnect()
        }
    }

    private class Part(var id: String = "", var name: String = "", val args: StringBuilder = StringBuilder(), var extra: Any? = null)

    /** Tool calls stream in pieces keyed by index; Gemini sends each call whole and without one. */
    private fun addCalls(into: MutableList<Part>, pieces: JSONArray) {
        for (i in 0 until pieces.length()) {
            val tc = pieces.optJSONObject(i) ?: continue
            val at = if (tc.has("index")) tc.optInt("index") else into.size
            if (at !in 0..63) continue
            while (into.size <= at) into += Part()
            val part = into[at]
            (tc.opt("id") as? String)?.let { if (it.isNotEmpty()) part.id = it }
            tc.opt("extra_content")?.let { part.extra = it }
            val f = tc.optJSONObject("function") ?: continue
            (f.opt("name") as? String)?.let { if (it.isNotEmpty()) part.name = it }
            f.opt("arguments")?.let { if (it != JSONObject.NULL) part.args.append(it) }
        }
    }

    /** Stop: closing the connection ends [chat] with an IOException. */
    fun stop() {
        live?.disconnect()
    }

    private fun check(c: HttpURLConnection, p: Provider) {
        val code = c.responseCode
        if (code in 200..299) return
        val body = c.errorStream?.bufferedReader()?.readText().orEmpty()
        // providers nest the message differently (object, array, plain), so look for it anywhere
        val msg = Regex("\"message\"\\s*:\\s*(\"(?:[^\"\\\\]|\\\\.)*\")").find(body)
            ?.let { JSONTokener(it.groupValues[1]).nextValue() as String } ?: "error $code"
        error(when (code) {
            401 -> "${p.name} didn't accept the key. Check it in Settings."
            429 -> "${p.name}: limit reached. Wait a minute and try again."
            else -> "${p.name}: ${short(msg)}"
        })
    }

    private fun short(s: String) = s.substringBefore("\n").let { if (it.length > 160) it.take(160) + "…" else it }
}
