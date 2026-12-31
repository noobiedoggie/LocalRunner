package com.localrunner

import android.graphics.BitmapFactory
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun ChatScreen(drawerOpen: Boolean = false, openSettings: () -> Unit) {
    val drawer = rememberDrawerState(if (drawerOpen) DrawerValue.Open else DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // the drawer is glass over the same chat the bars float on
    val backdrop = rememberGlassBackdrop()
    ModalNavigationDrawer(
        drawerContent = {
            CompositionLocalProvider(LocalBackdrop provides backdrop) { HistoryDrawer({ scope.launch { drawer.close() } }, openSettings) }
        },
        drawerState = drawer,
        scrimColor = Color.Black.copy(alpha = 0.4f),
    ) {
        ChatBody(backdrop, { scope.launch { drawer.open() } }, openSettings)
    }
}

@Composable
private fun HistoryDrawer(close: () -> Unit, openSettings: () -> Unit) {
    val shape = RoundedCornerShape(32.dp)
    // a floating panel below the status bar, so all four rounded corners show
    ModalDrawerSheet(
        Modifier.width(300.dp).systemBarsPadding().padding(10.dp).glass(shape, smoke = 0.4f), drawerShape = shape,
        drawerContainerColor = Color.Transparent, drawerTonalElevation = 0.dp, windowInsets = WindowInsets(0),
    ) {
        Column(Modifier.fillMaxHeight().padding(horizontal = 12.dp, vertical = 16.dp)) {
            Row(Modifier.padding(start = 8.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(30.dp))
                Spacer(Modifier.width(10.dp))
                Text("LocalRunner", fontFamily = Serif, fontSize = 22.sp)
            }
            DrawerRow(R.drawable.ic_square_pen, "New chat") { Agent.newChat(); close() }
            Text("Recent", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp))
            LazyColumn(Modifier.weight(1f)) {
                if (History.chats.isEmpty()) item {
                    Text("Your chats will show up here.", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(12.dp))
                }
                items(History.chats, key = { it.id }) { c ->
                    val on = c.id == Agent.chatId
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { Agent.open(c.id); close() }.padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(c.title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(day(c.time), color = Dim, fontSize = 12.sp)
                        }
                        IconButton({ Agent.delete(c.id) }) { Ico(R.drawable.ic_trash_2, 17.dp, Dim, "Delete chat") }
                    }
                }
            }
            HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 8.dp))
            DrawerRow(R.drawable.ic_settings, "Settings") { close(); openSettings() }
        }
    }
}

@Composable
private fun DrawerRow(icon: Int, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(icon, 20.dp)
        Spacer(Modifier.width(14.dp))
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

private fun day(t: Long): String {
    val d = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when {
        d == today -> "Today"
        d == today.minusDays(1) -> "Yesterday"
        d.isAfter(today.minusDays(7)) -> d.format(DateTimeFormatter.ofPattern("EEEE"))
        else -> d.format(DateTimeFormatter.ofPattern("d MMM yyyy"))
    }
}

@Composable
private fun ChatBody(backdrop: LayerBackdrop?, openDrawer: () -> Unit, openSettings: () -> Unit) {
    val preview = LocalInspectionMode.current
    LaunchedEffect(Unit) { if (!preview) Agent.warmup() }
    val view = LocalView.current
    DisposableEffect(Agent.busy) {
        // keep the screen awake while the model works so the phone doesn't doze and slow it down
        view.keepScreenOn = Agent.busy
        onDispose { view.keepScreenOn = false }
    }
    var input by rememberSaveable { mutableStateOf("") }
    var picking by remember { mutableStateOf(false) }
    if (picking) ModelPicker { picking = false }
    GlassScreen(
        backdrop = backdrop,
        top = { ChatTop(openDrawer) { picking = true } },
        bottom = {
            Composer(input, { input = it }) {
                Agent.send(input)
                input = ""
            }
        },
    ) { pad ->
        val list = Agent.msgs
        if (list.isEmpty()) Welcome(pad, { Agent.send(it) }, openSettings)
        else LazyColumn(
            Modifier.fillMaxSize(), reverseLayout = true,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = pad.calculateTopPadding() + 12.dp, bottom = pad.calculateBottomPadding() + 12.dp),
        ) {
            // reversed: new text grows from the bottom with no scroll bookkeeping
            items(list.asReversed(), key = { it.id }) { m ->
                val i = list.indexOf(m)
                val next = list.getOrNull(i + 1)
                Message(m, last = i == list.lastIndex, endOfTurn = next == null || next.role == "user")
            }
        }
    }
}

/** Floating glass bar: chats, the AI in use (tap to switch), new chat. */
@Composable
private fun ChatTop(openDrawer: () -> Unit, pick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassIcon(R.drawable.ic_menu, "Chats", openDrawer)
        Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            // tap the title to switch models once an online key is saved
            val canPick = !Agent.busy && Cloud.PROVIDERS.any { it.key.isNotBlank() }
            Column(
                Modifier.heightIn(min = 46.dp).glassButton(enabled = canPick, onClick = pick).padding(horizontal = 18.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Text("LocalRunner", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                val st = Agent.status
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (st.isEmpty()) App.cloud?.let { "${it.model} · ${it.name}" } ?: "${App.brain.name} · on this phone" else st + Agent.percent?.let { " $it%" }.orEmpty(),
                        color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    if (canPick && st.isEmpty()) Ico(R.drawable.ic_chevron_down, 14.dp, Muted)
                }
            }
        }
        GlassIcon(R.drawable.ic_square_pen, "New chat") { Agent.newChat() }
    }
}

private class Suggestion(val icon: Int, val title: String, val sub: String, val prompt: String)

private val SUGGESTIONS = listOf(
    Suggestion(R.drawable.ic_mail, "Write an email", "asking my landlord to fix the heating", "Write a short, polite email to my landlord asking them to fix the heating this week."),
    Suggestion(R.drawable.ic_image, "Create an image", "of a red fox in the snow", "Draw a cute red fox sitting in fresh snow, soft morning light."),
    Suggestion(R.drawable.ic_plane, "Plan a trip", "3 relaxed days in Lisbon", "Plan a relaxed 3-day trip to Lisbon with food tips."),
    Suggestion(R.drawable.ic_graduation_cap, "Explain simply", "how vaccines work", "Explain how vaccines work, in simple words."),
    Suggestion(R.drawable.ic_globe, "Search the web", "for today's top tech news", "Search the web for today's top tech news and give me a short summary."),
    Suggestion(R.drawable.ic_code, "Help me code", "a script that renames my photos", "Write a Python script that renames all photos in a folder by the date they were taken."),
)

private fun greeting() = when (LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
private fun Welcome(pad: PaddingValues, pick: (String) -> Unit, openSettings: () -> Unit) {
    val t = ticker()
    val hasModel = remember(t) { App.modelPath() != null || App.cloud != null }
    val preview = LocalInspectionMode.current
    LaunchedEffect(hasModel) { if (hasModel && !preview) Agent.warmup() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(40.dp))
        Image(painterResource(R.drawable.logo), null, Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text(greeting(), fontFamily = Serif, fontSize = 34.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("How can I help you today?", color = Muted, fontSize = 17.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        if (!hasModel) {
            ModelCard(App.brain.file, "Get the AI first", "LocalRunner needs its AI to chat. One-time download,", R.drawable.ic_cpu)
            TextButton(openSettings) { Text("More options in Settings", color = Muted) }
        } else {
            val shown = SUGGESTIONS.filter { it.icon != R.drawable.ic_image || App.painter != null }.take(4)
            shown.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { s ->
                        Column(
                            Modifier.weight(1f).fillMaxHeight().flatGlass(RoundedCornerShape(22.dp))
                                .clickable { pick(s.prompt) }.padding(14.dp),
                        ) {
                            Ico(s.icon, 20.dp, Muted)
                            Spacer(Modifier.height(10.dp))
                            Text(s.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(s.sub, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun Message(m: Msg, last: Boolean, endOfTurn: Boolean) {
    when (m.role) {
        "user" -> Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                SelectionContainer {
                    Text(
                        m.text, fontSize = 16.sp, lineHeight = 23.sp,
                        modifier = Modifier.widthIn(max = 310.dp).flatGlass(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp), 0.12f)
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                    )
                }
            }
            // before the answer starts (loading or reading the prompt), say so right under the question
            if (last && Agent.busy) Typing(statusLine())
        }
        "image" -> ImageMessage(m)
        "file" -> FileMessage(m)
        else -> {
            val working = last && Agent.busy
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).animateContentSize()) {
                if (m.thought.isNotEmpty()) (working && m.text.isEmpty() && m.plan.isEmpty()).let {
                    Fold(R.drawable.ic_lightbulb, if (it) "Thinking…" else "Thought process", m.thought, it)
                }
                if (m.plan.isNotEmpty()) (working && m.planning).let {
                    Fold(R.drawable.ic_file_text, if (it) "Writing a detailed prompt…" else "Detailed prompt", m.plan, it)
                }
                m.steps.forEachIndexed { i, s -> StepRow(s, spinning = working && i == m.steps.lastIndex) }
                if (m.text.isNotEmpty()) SelectionContainer { Markdown(m.text) }
                else if (working && m.thought.isEmpty() && m.plan.isEmpty() && m.steps.isEmpty() && Agent.writing.isEmpty()) Typing(statusLine())
                if (working && Agent.writing.isNotEmpty()) StepRow(Step("create_file", Agent.writing), spinning = true)
                if (m.text.isNotEmpty() && endOfTurn && !working) CopyButton(m.text)
            }
        }
    }
}

@Composable
private fun Fold(icon: Int, label: String, body: String, live: Boolean) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(bottom = 6.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).clickable { open = !open }.padding(vertical = 6.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Ico(icon, 16.dp, Muted)
            Spacer(Modifier.width(8.dp))
            Text(label, color = Muted, fontSize = 14.sp)
            Spacer(Modifier.width(4.dp))
            Ico(if (open) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right, 16.dp, Muted)
        }
        if (open || live) Row(Modifier.height(IntrinsicSize.Min).padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(Line))
            Text(
                if (open) body else body.takeLast(300), color = Dim, fontSize = 14.sp, lineHeight = 20.sp,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

private fun stepIcon(kind: String) = when (kind) {
    "load_skill" -> R.drawable.ic_book_open
    "web_search" -> R.drawable.ic_search
    "web_fetch" -> R.drawable.ic_file_text
    "run_js" -> R.drawable.ic_calculator
    "generate_image" -> R.drawable.ic_image
    "create_file" -> R.drawable.ic_file_code
    "make_zip" -> R.drawable.ic_file_archive
    "review" -> R.drawable.ic_sparkles
    else -> R.drawable.ic_plug
}

@Composable
private fun StepRow(s: Step, spinning: Boolean) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).flatGlass(CircleShape), contentAlignment = Alignment.Center) {
            if (spinning) CircularProgressIndicator(Modifier.size(13.dp), color = Color.White, strokeWidth = 1.5.dp)
            else Ico(stepIcon(s.kind), 14.dp, Muted)
        }
        Spacer(Modifier.width(10.dp))
        Text(s.label, color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun statusLine() = Agent.status + Agent.percent?.let { " $it%" }.orEmpty()

@Composable
private fun Typing(label: String = "") {
    val t = rememberInfiniteTransition(label = "typing")
    val a by t.animateFloat(0.2f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.logo), null, Modifier.size(26.dp).alpha(a))
        if (label.isNotEmpty()) Text(label, Modifier.padding(start = 10.dp), color = Muted, fontSize = 14.sp)
    }
}

@Composable
private fun CopyButton(text: String) {
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    Box(
        Modifier.padding(top = 2.dp).size(34.dp).clip(CircleShape).clickable { copy(ctx, text); copied = true },
        contentAlignment = Alignment.Center,
    ) { Ico(if (copied) R.drawable.ic_check else R.drawable.ic_copy, 16.dp, Dim, "Copy") }
}

@Composable
private fun ImageMessage(m: Msg) {
    val ctx = LocalContext.current
    val path = m.path ?: return
    val bmp = remember(path) { BitmapFactory.decodeFile(path)?.asImageBitmap() } ?: return
    var saved by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 8.dp)) {
        Image(bmp, "Created image", Modifier.fillMaxWidth(0.86f).aspectRatio(1f).clip(RoundedCornerShape(20.dp)))
        Row(Modifier.padding(top = 4.dp)) {
            Action(if (saved) R.drawable.ic_check else R.drawable.ic_download, if (saved) "Saved to Photos" else "Save to Photos", enabled = !saved) {
                saved = saveCopy(ctx, File(path))
            }
            Action(R.drawable.ic_share, "Share") { share(ctx, File(path)) }
        }
    }
}

private val EFFORTS = listOf("Low", "Medium", "High", "Persistent")

@Composable
private fun Composer(input: String, onInput: (String) -> Unit, send: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp).glass(RoundedCornerShape(28.dp)).padding(6.dp)) {
        TextField(
            input, onInput, Modifier.fillMaxWidth(),
            placeholder = { Text("Message LocalRunner", color = Dim, fontSize = 16.sp) },
            textStyle = LocalTextStyle.current.copy(fontSize = 16.sp),
            maxLines = 6,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                cursorColor = Color.White,
            ),
        )
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            val think = App.think
            Row(
                Modifier.clip(CircleShape).background(if (think) Color.White else Color.Transparent)
                    .border(1.dp, if (think) Color.White else Line, CircleShape)
                    .clickable { App.think = !think; App.save() }.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico(R.drawable.ic_lightbulb, 16.dp, if (think) Color.Black else Muted)
                Spacer(Modifier.width(6.dp))
                Text("Think deeper", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (think) Color.Black else Muted)
            }
            Spacer(Modifier.width(8.dp))
            val effort = App.effort
            Row(
                Modifier.clip(CircleShape).border(1.dp, Line, CircleShape)
                    .clickable(onClickLabel = "Change effort") { App.effort = (effort + 1) % EFFORTS.size; App.save() }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico(R.drawable.ic_gauge, 16.dp, if (effort == 1) Muted else Color.White)
                Spacer(Modifier.width(6.dp))
                Text(EFFORTS[effort], fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (effort == 1) Muted else Color.White)
            }
            Spacer(Modifier.weight(1f))
            val busy = Agent.busy
            val enabled = busy || input.isNotBlank()
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (enabled) Color.White else Color.White.copy(alpha = 0.1f))
                    .clickable(enabled = enabled) { if (busy) Agent.stop() else send() },
                contentAlignment = Alignment.Center,
            ) {
                if (busy) Box(Modifier.size(12.dp).background(Color.Black, RoundedCornerShape(3.dp)))
                else Ico(R.drawable.ic_arrow_up, 20.dp, if (enabled) Color.Black else Dim, "Send")
            }
        }
    }
}
