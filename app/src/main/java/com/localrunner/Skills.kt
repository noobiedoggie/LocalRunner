package com.localrunner

import android.content.Context

class Skill(val name: String, val description: String, val triggers: List<String>, val body: String)

/** Skills live in assets/skills/*.md. Only name + description go in the system prompt; the body is
 *  returned by the load_skill tool when the model asks for it. */
object Skills {
    lateinit var all: List<Skill>

    fun load(ctx: Context) {
        all = ctx.assets.list("skills").orEmpty().filter { it.endsWith(".md") }.sorted().map { file ->
            parse(ctx.assets.open("skills/$file").bufferedReader().readText())
        }
    }

    fun get(name: String): Skill? = all.find { it.name.equals(name.trim(), ignoreCase = true) }

    /** Skills whose trigger words appear in the message, best first. */
    fun match(text: String): List<Skill> {
        val words = text.lowercase()
        return all.map { s -> s to s.triggers.count { t -> words.contains(t) } }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(2).map { it.first }
    }
}

fun parse(md: String): Skill {
    val head = md.substringAfter("---\n").substringBefore("\n---")
    fun field(k: String) = head.lines().find { it.startsWith("$k:") }?.substringAfter(":")?.trim().orEmpty()
    return Skill(
        field("name"), field("description"),
        field("triggers").split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() },
        md.substringAfter("\n---", "").trim(),
    )
}
