package com.localrunner

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

class MainActivity : ComponentActivity() {
    private val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.BLACK), SystemBarStyle.dark(android.graphics.Color.BLACK))
        App.init(this)
        // the download progress notification needs this on Android 13+; asked when a download starts
        App.askNotify = {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // a download stopped by a restart or a kill continues where it was
        if (App.prefs.all.keys.any { it.startsWith(DownloadService.QUEUE) }) startForegroundService(Intent(this, DownloadService::class.java))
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
    var crash by remember { mutableStateOf(App.lastCrash()) }
    crash?.let { report ->
        AlertDialog(
            onDismissRequest = { crash = null },
            containerColor = Surface1,
            title = { Text("LocalRunner closed unexpectedly") },
            text = { Text("Copy the report and send it so it can be fixed.", color = Muted) },
            confirmButton = { TextButton({ copy(ctx, report); crash = null }) { Text("Copy report", color = Color.White) } },
            dismissButton = { TextButton({ crash = null }) { Text("Close", color = Muted) } },
        )
    }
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
            "online" -> OnlineScreen { screen = "settings" }
            "skills" -> SkillsScreen { screen = "settings" }
            else -> ChatScreen { screen = "settings" }
        }
    }
}
