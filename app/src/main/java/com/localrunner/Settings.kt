package com.localrunner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Header(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(R.drawable.ic_arrow_left, "Back", onClick = back)
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun NavRow(title: String, sub: String, lead: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        lead()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Ico(R.drawable.ic_chevron_right, 18.dp, Dim)
    }
}

@Composable
fun SettingsScreen(back: () -> Unit, open: (String) -> Unit, importModel: () -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Header("Settings", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SectionTitle("AI")
            App.BRAINS.forEach { b ->
                ModelCard(b.file, b.name, b.about, R.drawable.ic_cpu) {
                    if (b == App.brain && App.cloud == null) Text("In use", color = Muted, fontSize = 13.sp)
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ b.file.remove() }) { Text("Remove", color = Dim) }
                        SecondaryButton("Use") { App.brainId = b.id; App.cloudId = ""; App.save(); Agent.switched() }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(importModel) {
                    Text(if (App.imported != null) "Using your own model file ✓" else "Use my own model file (.gguf)", color = Muted)
                }
                if (App.imported != null) TextButton({ App.clearImport() }) { Text("Stop using it", color = Dim) }
            }
            Panel(onClick = { open("online") }) {
                NavRow("Online AI", App.cloud?.let { "In use: ${it.model} · ${it.name}" } ?: "Use Gemini, Groq, OpenRouter and more with your own key") {
                    IconTile(R.drawable.ic_globe)
                }
            }
            SectionTitle("Pictures")
            App.PAINTERS.forEach { p ->
                ModelCard(p.file, p.name, p.about, R.drawable.ic_palette) {
                    if (p == App.painter) Text("In use", color = Muted, fontSize = 13.sp)
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ p.file.remove() }) { Text("Remove", color = Dim) }
                        SecondaryButton("Use") { App.painterId = p.id; App.save() }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            SectionTitle("Answers")
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Expand short requests", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("For a short task, the AI first writes itself a detailed prompt, then follows it.", color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(App.expand, { App.expand = it; App.save() },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Color.White))
                }
            }

            SectionTitle("Memory")
            Panel {
                Text(
                    "How much of the conversation the AI keeps in mind. More memory needs more RAM and can be slower.",
                    color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().clip(CircleShape).background(Surface2).padding(4.dp)) {
                    listOf(4096 to "Short", 8192 to "Normal", 16384 to "Long", 32768 to "Max").forEach { (n, label) ->
                        val on = App.nCtx == n
                        Box(
                            Modifier.weight(1f).clip(CircleShape).background(if (on) Color.White else Color.Transparent)
                                .clickable { App.nCtx = n; App.save() }.padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (on) Color.Black else Muted) }
                    }
                }
            }

            SectionTitle("Apps and skills")
            Panel(onClick = { open("connectors") }) {
                NavRow("Connectors", if (App.servers.isEmpty()) "Let the AI use apps like Notion or GitHub" else "${App.servers.size} connected") {
                    Box(Modifier.width(64.dp).height(44.dp)) {
                        listOf("Notion", "GitHub", "Linear").forEachIndexed { i, n ->
                            Box(Modifier.padding(start = (i * 10).dp, top = (i * 4).dp)) { LogoTile(n, 32.dp) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Panel(onClick = { open("skills") }) {
                NavRow("Skills", "${Skills.all.size} expert guides the AI opens when needed") { IconTile(R.drawable.ic_book_open) }
            }

            SectionTitle("Privacy")
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(R.drawable.ic_lock)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        App.cloud?.let { "Your messages go to ${it.name} while you use it. Chats are saved only on this phone." }
                            ?: "Your chats stay on this phone. The internet is only used to download the AI, and when it searches the web or uses an app you connected.",
                        color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
                    )
                }
            }
            Text("LocalRunner", color = Dim, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp))
        }
    }
}

@Composable
fun OnlineScreen(back: () -> Unit) {
    var entry by remember { mutableStateOf<Provider?>(null) }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Header("Online AI", back)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "Chat with a big AI on the internet instead of the one on this phone. Faster and smarter, but your messages go to that service. Tap one and paste your key.",
                    color = Muted, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
            }
            items(Cloud.PROVIDERS, key = { it.id }) { p ->
                Panel(onClick = { entry = p }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LogoTile(p.name)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (p.key.isBlank()) p.about else p.model, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(10.dp))
                        when {
                            p == App.cloud -> Text("In use", color = Muted, fontSize = 13.sp)
                            p.key.isNotBlank() -> SecondaryButton("Use") { App.cloudId = p.id; App.save(); Agent.switched() }
                            else -> Text(
                                "Add key", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
            if (App.cloud != null) item {
                TextButton({ App.cloudId = ""; App.save(); Agent.switched() }, Modifier.padding(top = 4.dp)) {
                    Text("Use the AI on this phone instead", color = Muted)
                }
            }
        }
    }
    entry?.let { p -> KeySheet(p) { entry = null } }
}

/** Key and model for an online AI. The model list comes from the provider once the key works. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeySheet(p: Provider, close: () -> Unit) {
    val ctx = LocalContext.current
    var key by remember { mutableStateOf(p.key) }
    var model by remember { mutableStateOf(p.model) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf<String?>(null) }  // null: show every model
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(key) {
        models = emptyList()
        problem = null
        if (key.isBlank()) return@LaunchedEffect
        delay(600)  // wait until the paste or typing is done
        runCatching { withContext(Dispatchers.IO) { Cloud.models(p, key) } }
            .onSuccess { models = it }
            .onFailure { problem = it.message ?: "Couldn't check the key" }
    }
    ModalBottomSheet(onDismissRequest = close, containerColor = Surface1) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoTile(p.name)
                Spacer(Modifier.width(14.dp))
                Text(p.name, fontFamily = Serif, fontSize = 24.sp)
            }
            Spacer(Modifier.height(14.dp))
            Text("Tap “Get key”, create one, then paste it here. It stays on this phone.", color = Muted, fontSize = 15.sp, lineHeight = 21.sp)
            Spacer(Modifier.height(14.dp))
            SecondaryButton("Get key", icon = R.drawable.ic_external_link) { openTab(ctx, p.keys) }
            Spacer(Modifier.height(14.dp))
            val fieldColors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.White, unfocusedBorderColor = Line, cursorColor = Color.White)
            OutlinedTextField(
                key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Key") }, singleLine = true, colors = fieldColors,
                visualTransformation = PasswordVisualTransformation(),
            )
            problem?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(8.dp))
            val shown = models.filter { m -> query.let { it == null || m.contains(it.trim(), true) } }
            ExposedDropdownMenuBox(menu && shown.isNotEmpty(), { menu = it; if (it) query = null }) {
                OutlinedTextField(
                    model, { model = it; query = it; menu = true },
                    Modifier.menuAnchor(MenuAnchorType.PrimaryEditable).fillMaxWidth(),
                    label = { Text("Model") }, singleLine = true, colors = fieldColors,
                    trailingIcon = { if (models.isNotEmpty()) ExposedDropdownMenuDefaults.TrailingIcon(menu) },
                )
                ExposedDropdownMenu(menu && shown.isNotEmpty(), { menu = false }) {
                    shown.forEach { m -> DropdownMenuItem({ Text(m, fontSize = 14.sp) }, { model = m; query = null; menu = false }) }
                }
            }
            Spacer(Modifier.height(18.dp))
            PrimaryButton("Use ${p.name}", Modifier.fillMaxWidth(), enabled = key.isNotBlank() && model.isNotBlank()) {
                p.key = key
                p.model = model.trim()
                App.cloudId = p.id
                App.save()
                Agent.switched()
                close()
            }
            if (p.key.isNotBlank()) TextButton({
                p.key = ""
                if (App.cloudId == p.id) App.cloudId = ""
                App.save()
                Agent.switched()
                close()
            }, Modifier.align(Alignment.CenterHorizontally)) { Text("Remove key", color = Dim) }
        }
    }
}

/** Every model of every saved key (and the AI on this phone), with search. Picking one switches to it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPicker(close: () -> Unit) {
    val keyed = Cloud.PROVIDERS.filter { it.key.isNotBlank() }
    val lists = remember { mutableStateMapOf<String, Result<List<String>>>() }
    LaunchedEffect(Unit) {
        keyed.forEach { p -> launch { lists[p.id] = runCatching { withContext(Dispatchers.IO) { Cloud.models(p, p.key) } } } }
    }
    var query by remember { mutableStateOf("") }
    fun pick(p: Provider?, model: String) {
        if (p != null) p.model = model
        App.cloudId = p?.id.orEmpty()
        App.save()
        Agent.switched()
        close()
    }
    ModalBottomSheet(onDismissRequest = close, containerColor = Surface1) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).imePadding().padding(horizontal = 16.dp)) {
            Text("Choose a model", fontFamily = Serif, fontSize = 24.sp, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search models", color = Dim) },
                leadingIcon = { Ico(R.drawable.ic_search, 18.dp, Dim) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.White, unfocusedBorderColor = Line, cursorColor = Color.White),
            )
            val q = query.trim()
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (App.modelPath() != null && (q.isEmpty() || App.brain.name.contains(q, true))) item {
                    PickRow(App.brain.name, "On this phone", App.cloud == null) { pick(null, "") }
                }
                keyed.forEach { p ->
                    val r = lists[p.id]
                    val models = r?.getOrNull()?.filter { q.isEmpty() || it.contains(q, true) }.orEmpty()
                    if (q.isNotEmpty() && models.isEmpty()) return@forEach
                    item(key = "h-" + p.id) {
                        Row(Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            LogoTile(p.name, 24.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(p.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Muted)
                            if (r == null) {
                                Spacer(Modifier.width(10.dp))
                                CircularProgressIndicator(Modifier.size(14.dp), color = Muted, strokeWidth = 2.dp)
                            }
                        }
                        r?.exceptionOrNull()?.let { Text(it.message ?: "Couldn't load the models", color = Color(0xFFFF8A80), fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp)) }
                    }
                    items(models, key = { p.id + "/" + it }) { m ->
                        PickRow(m, null, App.cloud == p && p.model == m) { pick(p, m) }
                    }
                }
                if (keyed.isEmpty()) item {
                    Text("Add a key in Settings → Online AI to use online models here.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(4.dp))
                }
            }
        }
    }
}

@Composable
private fun PickRow(title: String, sub: String?, on: Boolean, tap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) Surface2 else Color.Transparent)
            .clickable(onClick = tap).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            sub?.let { Text(it, color = Muted, fontSize = 12.sp) }
        }
        if (on) Ico(R.drawable.ic_check, 16.dp, Color.White)
    }
}

@Composable
fun ConnectorsScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    var entry by remember { mutableStateOf<Connector?>(null) }
    var remove by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Connections.needsToken) {
        Connections.needsToken?.let { entry = it; Connections.needsToken = null }
    }
    fun connect(c: Connector) {
        when (c.auth) {
            Auth.NONE, Auth.SIGN_IN -> Connections.start(c.name, c.url, c.auth == Auth.SIGN_IN) { openTab(ctx, it) }
            Auth.TOKEN, Auth.LINK -> entry = c
        }
    }
    val custom = App.servers.filter { s -> CONNECTORS.none { it.name == s.name } }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Header("Connectors", back)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "Let the AI use your apps. Tap one to connect: you sign in on the app's own page and come right back.",
                    color = Muted, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
            }
            items(CONNECTORS, key = { it.name }) { c ->
                ConnectorCard(c.name, c.about, App.servers.any { it.name == c.name }) { connected ->
                    if (connected) remove = c.name else connect(c)
                }
            }
            if (custom.isNotEmpty()) item { SectionTitle("Your servers") }
            items(custom, key = { "custom-" + it.name }) { s ->
                ConnectorCard(s.name, s.url, true) { remove = s.name }
            }
            item {
                SecondaryButton("Add a custom server", Modifier.padding(top = 8.dp), R.drawable.ic_plus) {
                    entry = Connector("", "", "", Auth.TOKEN)
                }
            }
        }
    }
    entry?.let { c -> EntrySheet(c) { entry = null } }
    remove?.let { name ->
        AlertDialog(
            onDismissRequest = { remove = null },
            containerColor = Surface1,
            title = { Text("Disconnect $name?") },
            text = { Text("The AI won't be able to use $name until you connect it again.", color = Muted) },
            confirmButton = { TextButton({ Connections.remove(name); remove = null }) { Text("Disconnect", color = Color.White) } },
            dismissButton = { TextButton({ remove = null }) { Text("Cancel", color = Muted) } },
        )
    }
}

@Composable
private fun ConnectorCard(name: String, about: String, connected: Boolean, tap: (connected: Boolean) -> Unit) {
    val working = Connections.working == name
    val err = Connections.error?.takeIf { it.first == name }?.second
    Panel(onClick = { if (!working) tap(connected) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LogoTile(name)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(about, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            when {
                working -> CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                connected -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Ico(R.drawable.ic_check, 16.dp, Muted)
                    Spacer(Modifier.width(4.dp))
                    Text("Connected", color = Muted, fontSize = 13.sp)
                }
                else -> Text(
                    "Connect", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 14.dp, vertical = 7.dp),
                )
            }
        }
        if (working) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Waiting for you to sign in…", color = Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            TextButton({ Connections.cancel() }) { Text("Cancel", color = Muted) }
        }
        err?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp)) }
    }
}

/** Token, personal link or custom server entry. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EntrySheet(c: Connector, close: () -> Unit) {
    val ctx = LocalContext.current
    val isCustom = c.name.isEmpty()
    val isLink = c.auth == Auth.LINK
    var name by remember { mutableStateOf(c.name) }
    var url by remember { mutableStateOf(c.url) }
    var value by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = close, containerColor = Surface1) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCustom) IconTile(R.drawable.ic_plug) else LogoTile(c.name)
                Spacer(Modifier.width(14.dp))
                Text(if (isCustom) "Add a custom server" else "Connect ${c.name}", fontFamily = Serif, fontSize = 24.sp)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                when {
                    isCustom -> "Paste the address of any MCP server. If it needs a sign-in, LocalRunner opens it for you."
                    isLink -> "${c.name} gives you a personal link. Tap “Get my link”, copy it, then paste it here."
                    c.name == "GitHub" -> "GitHub needs a personal access token. Tap “Create token”, choose the repos it may use, then copy it here."
                    else -> "${c.name} needs an access key. Tap “Get key”, create one, then paste it here."
                },
                color = Muted, fontSize = 15.sp, lineHeight = 21.sp,
            )
            if (c.help.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                SecondaryButton(
                    if (isLink) "Get my link" else if (c.name == "GitHub") "Create token" else "Get key",
                    icon = R.drawable.ic_external_link,
                ) { openTab(ctx, c.help) }
            }
            Spacer(Modifier.height(14.dp))
            val fieldColors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.White, unfocusedBorderColor = Line, cursorColor = Color.White)
            if (isCustom) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true, colors = fieldColors)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Server address (https://…)") }, singleLine = true, colors = fieldColors)
            } else {
                OutlinedTextField(
                    value, { value = it }, Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors,
                    label = { Text(if (isLink) "Your link" else if (c.name == "GitHub") "Token" else "Key") },
                )
            }
            Spacer(Modifier.height(18.dp))
            val ok = if (isCustom) name.isNotBlank() && url.trim().startsWith("https://") else value.isNotBlank()
            PrimaryButton("Connect", Modifier.fillMaxWidth(), enabled = ok) {
                when {
                    isCustom -> Connections.start(name.trim(), url.trim(), false) { openTab(ctx, it) }
                    isLink -> Connections.check(Server(c.name, value.trim(), ""))
                    else -> Connections.check(Server(c.name, c.url, value.trim()))
                }
                close()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillsScreen(back: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<Skill?>(null) }
    val list = remember(query) {
        Skills.all.filter { query.isBlank() || it.title.contains(query, true) || it.description.contains(query, true) }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Header("Skills", back)
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(
                    "Expert guides the AI opens on its own when your question needs one. You don't have to do anything.",
                    color = Muted, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                )
                val shape = CircleShape
                Row(
                    Modifier.fillMaxWidth().clip(shape).background(Surface1).border(1.dp, Line, shape).padding(start = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Ico(R.drawable.ic_search, 18.dp, Dim)
                    TextField(
                        query, { query = it }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("Search skills", color = Dim) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Color.White,
                        ),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            items(list, key = { it.name }) { s ->
                Panel(onClick = { open = s }) {
                    Text(s.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(s.description, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
    }
    open?.let { s ->
        ModalBottomSheet(onDismissRequest = { open = null }, containerColor = Surface1) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                Text(s.title, fontFamily = Serif, fontSize = 26.sp)
                Spacer(Modifier.height(4.dp))
                Text(s.description, color = Muted, fontSize = 15.sp)
                Spacer(Modifier.height(16.dp))
                Markdown(s.body, Color(0xFFD6D6D6), 15)
            }
        }
    }
}
