package com.localrunner

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Gray = Color(0xFF8A8A8A)
private val Dim = Color(0xFF4A4A4A)
private val Panel = Color(0xFF141414)
private val Line = Color(0xFF262626)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.BLACK), SystemBarStyle.dark(android.graphics.Color.BLACK))
        App.init(this)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color.White, onPrimary = Color.Black, background = Color.Black, onBackground = Color.White,
                    surface = Color.Black, onSurface = Color.White, surfaceVariant = Panel, onSurfaceVariant = Gray,
                    surfaceContainer = Panel, surfaceContainerHigh = Panel, surfaceContainerHighest = Panel, outline = Line,
                    secondaryContainer = Color.White, onSecondaryContainer = Color.Black,
                ),
            ) { Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) { Root() } }
        }
    }
}

@Composable
private fun Root() {
    var screen by rememberSaveable { mutableStateOf(if (App.introDone) "chat" else "intro") }
    BackHandler(screen == "settings") { screen = "chat" }
    Crossfade(screen, animationSpec = tween(250), label = "screen") { s ->
        when (s) {
            "intro" -> Intro {
                App.introDone = true
                App.save()
                screen = if (App.modelPath() == null) "settings" else "chat"
            }
            "settings" -> Settings { screen = "chat" }
            else -> Chat { screen = "settings" }
        }
    }
}

@Composable
private fun Intro(done: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(900), label = "fade")
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(32.dp).alpha(a),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.drawable.logo), null, Modifier.size(150.dp))
        Text("LocalRunner", fontSize = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp)
        Spacer(Modifier.height(28.dp))
        listOf("Qwen3.5-9B on your phone.", "Skills load only when needed.", "Images, web and MCP on demand.").forEach {
            Text(it, color = Gray, fontSize = 15.sp, modifier = Modifier.padding(vertical = 3.dp))
        }
        Spacer(Modifier.height(56.dp))
        Button(done, shape = CircleShape, modifier = Modifier.height(52.dp).widthIn(min = 180.dp)) {
            Text("Start", fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun Chat(openSettings: () -> Unit) {
    LaunchedEffect(Unit) { Agent.warmup() }
    val view = LocalView.current
    DisposableEffect(Agent.busy) {
        // keep the screen awake while the model works so the CPU is not throttled by a dozing phone
        view.keepScreenOn = Agent.busy
        onDispose { view.keepScreenOn = false }
    }
    var input by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ Agent.newChat() }) { Icon(Icons.Default.Add, "New chat") }
            Text(Agent.status, color = Gray, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Text(
                "Think",
                color = if (App.think) Color.Black else Gray, fontSize = 13.sp,
                modifier = Modifier.clip(CircleShape)
                    .background(if (App.think) Color.White else Color.Transparent)
                    .border(1.dp, if (App.think) Color.White else Line, CircleShape)
                    .clickable { App.think = !App.think; App.save() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
            IconButton(openSettings) { Icon(Icons.Default.Settings, "Settings") }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (Agent.msgs.isEmpty()) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(120.dp).align(Alignment.Center).alpha(0.12f))
            }
            // reversed list: new text grows from the bottom with no scroll bookkeeping
            LazyColumn(Modifier.fillMaxSize(), reverseLayout = true, contentPadding = PaddingValues(16.dp)) {
                items(Agent.msgs.asReversed(), key = { it.id }) { m -> Message(m) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Bottom) {
            TextField(
                input, { input = it },
                placeholder = { Text("Message", color = Dim) },
                shape = RoundedCornerShape(26.dp), maxLines = 6,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Panel, unfocusedContainerColor = Panel,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = Color.White,
                ),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                {
                    if (Agent.busy) Agent.stop()
                    else if (input.isNotBlank()) { Agent.send(input); input = "" }
                },
                modifier = Modifier.size(54.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black),
            ) {
                if (Agent.busy) Icon(Icons.Default.Close, "Stop") else Icon(Icons.Default.KeyboardArrowUp, "Send", Modifier.size(30.dp))
            }
        }
    }
}

@Composable
private fun Message(m: Msg) {
    when (m.role) {
        "user" -> Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.CenterEnd) {
            SelectionContainer {
                Text(
                    m.text, fontSize = 16.sp,
                    modifier = Modifier.widthIn(max = 300.dp).background(Panel, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
        "image" -> {
            val bmp = remember(m.image) { m.image?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() } }
            if (bmp != null) Image(bmp, null, Modifier.padding(vertical = 8.dp).size(280.dp).clip(RoundedCornerShape(18.dp)))
        }
        else -> Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).animateContentSize()) {
            if (m.thought.isNotEmpty()) {
                var open by remember { mutableStateOf(false) }
                val live = m.text.isEmpty() && Agent.busy
                Text(
                    if (open || live) m.thought.takeLast(if (open) Int.MAX_VALUE else 280) else "Thought",
                    color = Dim, fontSize = 13.sp, fontStyle = FontStyle.Italic,
                    modifier = Modifier.clickable { open = !open }.padding(bottom = 6.dp),
                )
            }
            m.tools.forEach { Text("◦ $it", color = Gray, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(bottom = 4.dp)) }
            if (m.text.isNotEmpty()) SelectionContainer { Md(m.text) }
            else if (m.thought.isEmpty() && m.tools.isEmpty()) Pulse()
        }
    }
}

@Composable
private fun Pulse() {
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { on = !on; delay(500) } }
    val a by animateFloatAsState(if (on) 1f else 0.25f, tween(500), label = "pulse")
    Box(Modifier.padding(vertical = 8.dp).size(10.dp).alpha(a).background(Color.White, CircleShape))
}

/** Small Markdown subset: fenced code, headings, bullets, **bold**, *italic*, `code`. */
@Composable
private fun Md(text: String, color: Color = Color.White) {
    Column {
        text.split("```").forEachIndexed { i, part ->
            if (i % 2 == 1) {
                Text(
                    part.substringAfter('\n', part).trimEnd(), fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = color,
                    modifier = Modifier.padding(vertical = 6.dp).fillMaxWidth().background(Panel, RoundedCornerShape(12.dp))
                        .horizontalScroll(rememberScrollState()).padding(12.dp),
                )
            } else if (part.isNotBlank()) {
                Text(inline(part.trim('\n')), color = color, fontSize = 16.sp, lineHeight = 23.sp)
            }
        }
    }
}

private fun inline(src: String): AnnotatedString = buildAnnotatedString {
    src.lines().forEachIndexed { n, raw ->
        if (n > 0) append('\n')
        val heading = Regex("^#{1,6} ").find(raw)
        val bullet = Regex("^(\\s*)[-*] ").find(raw)
        when {
            heading != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp)) { spans(raw.drop(heading.value.length)) }
            bullet != null -> { append(bullet.groupValues[1] + "•  "); spans(raw.drop(bullet.value.length)) }
            raw.trim().matches(Regex("-{3,}|\\*{3,}")) -> append("—")
            else -> spans(raw)
        }
    }
}

private fun AnnotatedString.Builder.spans(s: String) {
    var last = 0
    for (m in Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|(?<![*\\w])\\*(?!\\s)(.+?)\\*(?!\\w)").findAll(s)) {
        append(s.substring(last, m.range.first))
        when {
            m.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
            m.groups[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Panel)) { append(m.groupValues[2]) }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(m.groupValues[3]) }
        }
        last = m.range.last + 1
    }
    append(s.substring(last))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Settings(back: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(700); tick++ } }
    var edit by remember { mutableStateOf<Pair<Server, String>?>(null) }
    var skill by remember { mutableStateOf<Skill?>(null) }
    val ctx = App.ctx
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            App.clearImport()
            App.imported = uri.toString()
            App.save()
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
            IconButton(back, Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }

        Section("Model")
        key(tick) { ModelRow(App.LLM) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ pick.launch(arrayOf("*/*")) }) { Text(if (App.imported != null) "Imported .gguf ✓" else "Import .gguf", color = Gray) }
            if (App.imported != null) TextButton({ App.clearImport() }) { Text("Remove", color = Dim) }
        }

        Section("Image")
        key(tick) { ModelRow(App.IMG) }

        Section("Context")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(4096, 8192, 16384, 32768).forEach { n ->
                Pill("${n / 1024}K", App.nCtx == n) { App.nCtx = n; App.save() }
            }
        }

        Section("Connectors")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CONNECTORS.forEach { c -> Pill(c.name, App.servers.any { it.name == c.name }) { edit = Server(c.name, c.url, "") to c.hint } }
        }

        Section("MCP")
        App.servers.toList().forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(s.name, fontSize = 16.sp)
                    Text(s.url, color = Dim, fontSize = 12.sp, maxLines = 1)
                }
                IconButton({ App.servers.remove(s); App.save(); Tools.resetMcp() }) { Icon(Icons.Default.Close, "Remove", tint = Gray) }
            }
        }
        TextButton({ edit = Server("", "", "") to "Token (optional)" }, Modifier.offset(x = (-12).dp)) { Text("+ Add server", color = Gray) }

        Section("Skills · ${Skills.all.size}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Skills.all.forEach { s -> Pill(s.name, false) { skill = s } }
        }
        Spacer(Modifier.height(40.dp))
    }

    edit?.let { (s, hint) ->
        var name by remember(s) { mutableStateOf(s.name) }
        var url by remember(s) { mutableStateOf(App.servers.find { it.name == s.name }?.url ?: s.url) }
        var token by remember(s) { mutableStateOf(App.servers.find { it.name == s.name }?.token.orEmpty()) }
        AlertDialog(
            onDismissRequest = { edit = null },
            containerColor = Panel,
            confirmButton = {
                TextButton({
                    if (name.isNotBlank() && url.startsWith("http")) {
                        App.servers.removeAll { it.name == name.trim() }
                        App.servers += Server(name.trim(), url.trim(), token.trim())
                        App.save()
                        Tools.resetMcp()
                        edit = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ edit = null }) { Text("Cancel", color = Gray) } },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("URL") }, singleLine = true)
                    OutlinedTextField(token, { token = it }, label = { Text(hint.ifEmpty { "Token (optional)" }) }, singleLine = true)
                }
            },
        )
    }

    skill?.let { s ->
        AlertDialog(
            onDismissRequest = { skill = null },
            containerColor = Panel,
            confirmButton = { TextButton({ skill = null }) { Text("Close") } },
            title = { Text(s.name, fontSize = 18.sp) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Md(s.body, Color(0xFFD0D0D0)) } },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 28.dp, bottom = 10.dp))
}

@Composable
private fun Pill(text: String, on: Boolean, click: () -> Unit) {
    Text(
        text, fontSize = 14.sp, color = if (on) Color.Black else Color.White,
        modifier = Modifier.clip(CircleShape).background(if (on) Color.White else Panel).clickable(onClick = click)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun ModelRow(m: ModelFile) {
    val p = m.progress()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Text(m.label, fontSize = 16.sp)
            Text(m.gb, color = Dim, fontSize = 12.sp)
        }
        when {
            p != null -> Text("${(p * 100).toInt()}%", color = Gray)
            m.ready -> Text("Ready", color = Gray)
            else -> OutlinedButton({ m.download() }, shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, Line)) {
                Text("Download", color = Color.White)
            }
        }
    }
}
