package com.localrunner

import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Renders every screen with fake state so the UI can be reviewed without a phone. */
class ScreensTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, theme = "android:Theme.Material.NoActionBar")

    @Before
    fun setUp() {
        val tmp = File("build/screens-tmp").apply { mkdirs() }
        App.ctx = object : ContextWrapper(paparazzi.context) {
            override fun getExternalFilesDir(type: String?) = File(tmp, type ?: "external").apply { mkdirs() }
            override fun getFilesDir() = File(tmp, "files").apply { mkdirs() }
            override fun getCacheDir() = File(tmp, "cache").apply { mkdirs() }
        }
        App.prefs = Prefs()
        App.imported = null
        Skills.all = File("src/main/assets/skills").listFiles()!!.sorted().map { parse(it.readText()) }
        App.servers.clear()
        History.chats.clear()
        Agent.msgs.clear()
        Agent.chatId = null
        App.brainId = App.BRAINS[0].id
        App.painterId = App.PAINTERS[0].id
        App.cloudId = ""
        Cloud.PROVIDERS.forEach { it.key = ""; it.model = it.default }
        models(true)
    }

    private fun models(on: Boolean) = listOf(App.LLM, App.IMG).forEach {
        if (on) it.file.createNewFile() else it.file.delete()
    }

    private fun shot(name: String, content: @Composable () -> Unit) = paparazzi.snapshot(name) {
        CompositionLocalProvider(LocalInspectionMode provides true) {
            LocalRunnerTheme { Surface(Modifier.fillMaxSize(), color = Color.Black) { content() } }
        }
    }

    @Test
    fun intro() = (0..3).forEach { p -> shot("intro_$p") { Intro({}, p) {} } }

    @Test
    fun welcome() = shot("chat_welcome") { ChatScreen {} }

    @Test
    fun welcomeWithoutModel() {
        models(false)
        shot("chat_no_model") { ChatScreen {} }
    }

    @Test
    fun conversation() {
        Agent.msgs += Msg("user", "Plan a relaxed 3-day trip to Lisbon with food tips.")
        Agent.msgs += Msg("assistant").apply {
            thought = "The user wants a relaxed pace. I should load the travel skill and check current food spots."
            steps += Step("load_skill", "Used the Travel planning skill")
            steps += Step("web_search", "Searched the web for “best pastéis de nata Lisbon”")
        }
        Agent.msgs += Msg(
            "assistant",
            "## Day 1 · Alfama and Baixa\n- Morning walk up to **Miradouro de Santa Luzia**\n- Lunch: grilled sardines at a *tasca*\n" +
                "- Sunset at [São Jorge Castle](https://castelodesaojorge.pt)\n\n## Day 2 · Belém\n1. Jerónimos Monastery\n2. Pastéis de Belém (go before 10am)\n\n" +
                "| Day | Area | Food |\n|---|---|---|\n| 1 | Alfama | Sardines |\n| 2 | Belém | Pastel de nata |",
        )
        shot("chat_conversation") { ChatScreen {} }
    }

    @Test
    fun code() {
        Agent.msgs += Msg("user", "Write a Python script that renames photos by date.")
        Agent.msgs += Msg("assistant").apply { steps += Step("load_skill", "Used the Python skill") }
        Agent.msgs += Msg(
            "assistant",
            "Here's a small script using `Pillow`:\n\n```python\nfrom pathlib import Path\nfrom PIL import Image\n\nfor p in Path('photos').glob('*.jpg'):\n    date = Image.open(p).getexif().get(306, '').replace(':', '-')\n    if date:\n        p.rename(p.with_name(date + p.suffix))\n```\n\n> Back up the folder first.",
        )
        shot("chat_code") { ChatScreen {} }
    }

    @Test
    fun gettingReady() {
        Agent.msgs += Msg("user", "code me a snake game")
        Agent.busy = true
        Agent.status = "Getting ready…"
        Agent.percent = 45
        try {
            shot("chat_getting_ready") { ChatScreen {} }
        } finally {
            Agent.busy = false
            Agent.status = ""
            Agent.percent = null
        }
    }

    @Test
    fun files() {
        val dir = Tools.outDir("demo").apply { mkdirs() }
        val page = File(dir, "snake.html").apply { writeText("<!doctype html><title>Snake</title>" + "x".repeat(9000)) }
        val zip = File(dir, "snake-game.zip").apply { writeText("z".repeat(4000)) }
        Agent.msgs += Msg("user", "code me a snake game")
        Agent.msgs += Msg("assistant").apply {
            plan = "Goal: a complete Snake game that runs in the phone's browser."
            steps += Step("load_skill", "Used the Coding skill")
            steps += Step("create_file", "Created snake.html")
        }
        Agent.msgs += Msg("file", path = page.path)
        Agent.msgs += Msg("assistant", "Here's your game. Tap **Open** to play: arrow keys or swipe to steer.")
        Agent.msgs += Msg("user", "zip it with a readme")
        Agent.msgs += Msg("assistant").apply { steps += Step("make_zip", "Packed files into snake-game.zip") }
        Agent.msgs += Msg("file", path = zip.path)
        shot("chat_files") { ChatScreen {} }
    }

    @Test
    fun drawer() {
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        listOf("Trip to Lisbon" to 0L, "Email to my landlord" to 0L, "Fix my Python script" to day, "Explain vaccines simply" to 3 * day, "Birthday poem for mum" to 20 * day)
            .forEachIndexed { i, (t, ago) -> History.chats += ChatInfo("c$i", t, now - ago) }
        Agent.chatId = "c0"
        shot("chat_drawer") { ChatScreen(drawerOpen = true) {} }
    }

    @Test
    fun settings() = shot("settings") { SettingsScreen({}, {}, {}) }

    @Test
    fun settingsBothAis() {
        (1..2).forEach { File(App.LLM4.file.parentFile, "Qwen4-35B-A3B-UD-IQ2_XXS-0000$it-of-00002.gguf").createNewFile() }
        (0..2).forEach { File(App.KLEIN4.path(it)).createNewFile() }
        App.brainId = App.BRAINS[1].id
        App.painterId = "klein4b"
        try {
            shot("settings_both_ais") { SettingsScreen({}, {}, {}) }
        } finally {
            App.LLM4.remove()
            App.KLEIN4.remove()
        }
    }

    @Test
    fun online() {
        Cloud.PROVIDERS[1].key = "x"
        Cloud.PROVIDERS[2].key = "x"
        App.cloudId = Cloud.PROVIDERS[1].id
        shot("online") { OnlineScreen {} }
    }

    @Test
    fun connectors() {
        App.servers += Server("Notion", "https://mcp.notion.com/mcp", "x", "{}")
        App.servers += Server("GitHub", "https://api.githubcopilot.com/mcp/", "x")
        Connections.working = "Linear"
        try {
            shot("connectors") { ConnectorsScreen {} }
        } finally {
            Connections.working = null
        }
    }

    @Test
    fun skills() = shot("skills") { SkillsScreen {} }

    private class Prefs : SharedPreferences {
        private val m = mutableMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = m
        override fun getString(k: String?, d: String?) = m[k] as String? ?: d
        override fun getStringSet(k: String?, d: MutableSet<String>?) = d
        override fun getInt(k: String?, d: Int) = m[k] as Int? ?: d
        override fun getLong(k: String?, d: Long) = m[k] as Long? ?: d
        override fun getFloat(k: String?, d: Float) = d
        override fun getBoolean(k: String?, d: Boolean) = m[k] as Boolean? ?: d
        override fun contains(k: String?) = m.containsKey(k)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            override fun putString(k: String?, v: String?) = apply { m[k!!] = v }
            override fun putStringSet(k: String?, v: MutableSet<String>?) = this
            override fun putInt(k: String?, v: Int) = apply { m[k!!] = v }
            override fun putLong(k: String?, v: Long) = apply { m[k!!] = v }
            override fun putFloat(k: String?, v: Float) = this
            override fun putBoolean(k: String?, v: Boolean) = apply { m[k!!] = v }
            override fun remove(k: String?) = apply { m.remove(k) }
            override fun clear() = apply { m.clear() }
            override fun commit() = true
            override fun apply() {}
        }
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }
}
