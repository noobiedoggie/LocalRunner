package com.localrunner

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.BLACK), SystemBarStyle.dark(android.graphics.Color.BLACK))
        App.init(this)
        setContent {
            LocalRunnerTheme { Surface(Modifier.fillMaxSize(), color = Color.Black) { Root() } }
        }
    }
}

@Composable
private fun Root() {
    var screen by rememberSaveable { mutableStateOf(if (App.introDone) "chat" else "intro") }
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            App.clearImport()
            App.imported = uri.toString()
            App.save()
        }
    }
    val importModel = { pick.launch(arrayOf("*/*")) }
    BackHandler(screen != "chat" && screen != "intro") { screen = if (screen == "settings") "chat" else "settings" }
    Crossfade(screen, animationSpec = tween(220), label = "screen") { s ->
        when (s) {
            "intro" -> Intro(importModel) {
                App.introDone = true
                App.save()
                screen = "chat"
            }
            "settings" -> SettingsScreen({ screen = "chat" }, { screen = it }, importModel)
            "connectors" -> ConnectorsScreen { screen = "settings" }
            "skills" -> SkillsScreen { screen = "settings" }
            else -> ChatScreen { screen = "settings" }
        }
    }
}
