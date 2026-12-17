package com.localrunner

import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ChatInfo(val id: String, val title: String, val time: Long)

/** Saved chats, one JSON file each in filesDir/chats. */
object History {
    val chats = mutableStateListOf<ChatInfo>()  // newest first
    private val dir get() = File(App.ctx.filesDir, "chats").apply { mkdirs() }

    // shortcut: reads every chat file at start for its title, add an index file if people keep thousands of chats
    fun load() {
        chats.clear()
        chats += dir.listFiles().orEmpty().mapNotNull { f ->
            runCatching { JSONObject(f.readText()).let { ChatInfo(it.getString("id"), it.getString("title"), it.getLong("time")) } }.getOrNull()
        }.sortedByDescending { it.time }
    }

    fun save(id: String, msgs: List<Msg>) {
        val title = msgs.firstOrNull { it.role == "user" }?.text?.lineSequence()?.first()?.take(80) ?: return
        val arr = JSONArray(msgs.map { m ->
            JSONObject().put("role", m.role).put("text", m.text).put("thought", m.thought).put("plan", m.plan).put("path", m.path.orEmpty())
                .put("steps", JSONArray(m.steps.map { JSONObject().put("kind", it.kind).put("label", it.label) }))
        })
        val time = System.currentTimeMillis()
        File(dir, "$id.json").writeText(JSONObject().put("id", id).put("title", title).put("time", time).put("msgs", arr).toString())
        chats.removeAll { it.id == id }
        chats.add(0, ChatInfo(id, title, time))
    }

    fun read(id: String): List<Msg> = runCatching {
        val arr = JSONObject(File(dir, "$id.json").readText()).getJSONArray("msgs")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Msg(o.getString("role"), o.optString("text"), o.optString("path").ifEmpty { o.optString("image") }.ifEmpty { null }).apply {
                thought = o.optString("thought")
                plan = o.optString("plan")
                val s = o.optJSONArray("steps") ?: JSONArray()
                for (k in 0 until s.length()) s.getJSONObject(k).let { steps += Step(it.getString("kind"), it.getString("label")) }
            }
        }
    }.getOrDefault(emptyList())

    fun delete(id: String) {
        File(dir, "$id.json").delete()
        Tools.outDir(id).deleteRecursively()
        chats.removeAll { it.id == id }
    }
}
