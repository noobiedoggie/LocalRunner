package com.localrunner

import android.content.Context

class Skill(val name: String, val description: String, val triggers: List<String>, val body: String) {
    /** "email-writing" -> "Email writing", "sql-databases" -> "SQL databases". */
    val title get() = name.split('-').mapIndexed { i, w ->
        if (w in ACRONYMS) w.uppercase() else if (i == 0) w.replaceFirstChar { it.uppercase() } else w
    }.joinToString(" ")
}

private val ACRONYMS = setOf("sql", "api", "ui", "ux", "cv", "mcp", "diy")

/** Skills live in assets/skills, one .md file each. Only name + description go in the system prompt; the body is
 *  returned by the load_skill tool when the model asks for it. */
object Skills {
    lateinit var all: List<Skill>

    fun load(ctx: Context) {
        all = ctx.assets.list("skills").orEmpty().filter { it.endsWith(".md") }.sorted().map { file ->
            parse(ctx.assets.open("skills/$file").bufferedReader().readText())
        }
    }

    fun get(name: String): Skill? = all.find { it.name.equals(name.trim(), ignoreCase = true) }

    /** Skills whose trigger words start a word in the message ("debug" matches "debugging"), best first. */
    fun match(text: String): List<Skill> {
        val lower = text.lowercase()
        return all.map { s -> s to s.triggers.count { t -> Regex("(?<![\\p{L}\\d])" + Regex.escape(t)).containsMatchIn(lower) } }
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
