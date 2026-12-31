package com.localrunner

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import java.io.File

private val WEB = setOf("html", "htm", "svg")

private fun File.kind() = when (extension.lowercase()) {
    "html", "htm" -> "Web page"
    "svg" -> "Drawing"
    "zip" -> "Zip archive"
    "md" -> "Notes"
    "csv" -> "Spreadsheet"
    "json" -> "Data"
    "txt" -> "Text"
    else -> extension.uppercase().ifEmpty { "File" }
}

private fun File.icon() = when (extension.lowercase()) {
    "zip" -> R.drawable.ic_file_archive
    "html", "htm" -> R.drawable.ic_globe
    "svg", "png", "jpg", "jpeg", "webp" -> R.drawable.ic_image
    "md", "txt", "csv" -> R.drawable.ic_file_text
    else -> R.drawable.ic_file_code
}

private fun size(bytes: Long) = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "%.1f MB".format(bytes / 1048576.0)
}

private fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"

private fun uri(ctx: Context, f: File) = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)

fun share(ctx: Context, f: File) = runCatching {
    val send = Intent(Intent.ACTION_SEND).setType(mime(f)).putExtra(Intent.EXTRA_STREAM, uri(ctx, f))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, f.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** Copies a file to Downloads/LocalRunner (pictures to Pictures/LocalRunner) where any app can see it. */
fun saveCopy(ctx: Context, f: File): Boolean = runCatching {
    val image = mime(f).startsWith("image/") && f.extension != "svg"
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime(f))
        put(MediaStore.MediaColumns.RELATIVE_PATH, (if (image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS) + "/LocalRunner")
    }
    val target = if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
    val uri = ctx.contentResolver.insert(target, values)!!
    ctx.contentResolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } }
    true
}.getOrDefault(false)

@Composable
fun Action(icon: Int, text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.padding(end = 8.dp).glassButton(enabled = enabled, inCard = true, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(icon, 16.dp, Muted)
        Spacer(Modifier.width(7.dp))
        Text(text, color = Muted, fontSize = 13.sp)
    }
}

/** A file the AI made: what it is, and Open / Save / Share. */
@Composable
fun FileMessage(m: Msg) {
    val ctx = LocalContext.current
    val f = File(m.path ?: return)
    var viewing by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val canOpen = f.extension.lowercase() != "zip"
    Column(Modifier.padding(vertical = 8.dp).fillMaxWidth(0.92f)) {
        Panel(onClick = if (canOpen) ({ viewing = true }) else null) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconTile(f.icon(), 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (f.exists()) "${f.kind()} · ${size(f.length())}" else "No longer on this phone",
                        color = Muted, fontSize = 13.sp,
                    )
                }
                if (canOpen && f.extension.lowercase() in setOf("html", "htm")) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Ico(R.drawable.ic_play, 16.dp, Color.Black, "Open")
                    }
                }
            }
        }
        if (f.exists()) Row(Modifier.padding(top = 4.dp)) {
            if (canOpen) Action(R.drawable.ic_external_link, "Open") { viewing = true }
            Action(if (saved) R.drawable.ic_check else R.drawable.ic_download, if (saved) "In Downloads" else "Save", enabled = !saved) {
                saved = saveCopy(ctx, f)
            }
            Action(R.drawable.ic_share, "Share") { share(ctx, f) }
        }
    }
    if (viewing) FileViewer(f) { viewing = false }
}

/** Full-screen view: web pages, games and drawings run in a WebView, everything else shows as text. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FileViewer(f: File, close: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIcon(R.drawable.ic_x, "Close", close)
                Text(f.name, Modifier.weight(1f).padding(horizontal = 12.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                GlassIcon(R.drawable.ic_share, "Share") { share(ctx, f) }
            }
            if (f.extension.lowercase() in WEB) {
                AndroidView(
                    factory = {
                        WebView(it).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            // lets a page load its own css/js next to it; pages still can't read other files
                            settings.allowFileAccess = true
                            setBackgroundColor(android.graphics.Color.WHITE)
                            loadUrl("file://${f.path}")
                        }
                    },
                    onRelease = { it.destroy() },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val text = remember(f) { runCatching { f.readText().take(300_000) }.getOrDefault("") }
                SelectionContainer(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                    Text(text, Modifier.padding(16.dp), fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp, color = Color(0xFFE6E6E6))
                }
            }
        }
    }
}
