package com.localrunner

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** First-run walkthrough in plain words, ending with the one-time model download. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Intro(importModel: () -> Unit, startPage: Int = 0, done: () -> Unit) {
    val pager = rememberPagerState(startPage) { 4 }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        Ambient()
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.End) {
                if (pager.currentPage < 3) TextButton({ scope.launch { pager.animateScrollToPage(3) } }) { Text("Skip", color = Muted) }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                when (page) {
                    0 -> Page(
                        { Image(painterResource(R.drawable.logo), null, Modifier.size(140.dp)) },
                        "Meet LocalRunner",
                        "Your own AI assistant that lives on your phone. Ask it to write, explain, plan, translate, code and much more.",
                    )
                    1 -> Page(
                        { IconTile(R.drawable.ic_shield_check, 88.dp) },
                        "Private by design",
                        "What you type stays on this phone. No account and no subscription. Once it's set up, chatting works even with no internet.",
                    )
                    2 -> Page({ IconTile(R.drawable.ic_sparkles, 88.dp) }, "Smart when it matters", null) {
                        Feature(R.drawable.ic_book_open, "${Skills.all.size} expert skills", "It opens the right guide by itself, like a pro would.")
                        Feature(R.drawable.ic_image, "Pictures on request", "Ask for an image and it draws one.")
                        Feature(R.drawable.ic_globe, "Web and your apps", "It can search the web and connect to apps like Notion or GitHub.")
                    }
                    else -> Setup(importModel)
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.Center) {
                repeat(4) { i ->
                    val on = pager.currentPage == i
                    val w by animateDpAsState(if (on) 22.dp else 7.dp, label = "dot")
                    val c by animateColorAsState(if (on) Color.White else Line, label = "dot")
                    Box(Modifier.padding(horizontal = 4.dp).height(7.dp).width(w).background(c, CircleShape))
                }
            }
            val last = pager.currentPage == 3
            PrimaryButton(if (last) "Start chatting" else "Next", Modifier.fillMaxWidth()) {
                if (last) done() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
    }
}

@Composable
private fun Page(art: @Composable () -> Unit, title: String, text: String?, extra: @Composable ColumnScope.() -> Unit = {}) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        art()
        Spacer(Modifier.height(32.dp))
        Text(title, fontFamily = Serif, fontSize = 32.sp, textAlign = TextAlign.Center, lineHeight = 38.sp)
        text?.let {
            Spacer(Modifier.height(14.dp))
            Text(it, color = Muted, fontSize = 17.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(20.dp))
        extra()
    }
}

@Composable
private fun Feature(icon: Int, title: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, 44.dp)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun Setup(importModel: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        IconTile(R.drawable.ic_download, 88.dp)
        Spacer(Modifier.height(32.dp))
        Text("One last step", fontFamily = Serif, fontSize = 32.sp)
        Spacer(Modifier.height(14.dp))
        Text(
            "LocalRunner downloads its AI once (${App.LLM.gb}). Use Wi-Fi: it takes a few minutes and runs in the background.",
            color = Muted, fontSize = 17.sp, lineHeight = 25.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        ModelCard(App.LLM, "The AI", "Writes, answers and uses tools.", R.drawable.ic_cpu)
        Spacer(Modifier.height(10.dp))
        ModelCard(App.IMG, "Picture maker (optional)", "Lets it draw images when you ask.", R.drawable.ic_palette)
        TextButton(importModel, Modifier.padding(top = 8.dp)) { Text("I already have a model file", color = Muted) }
        Text("Works best on phones with 12 GB of memory.", color = Dim, fontSize = 13.sp)
    }
}

/** Download card with live progress, shared by the intro and settings. */
@Composable
fun ModelCard(m: ModelFile, title: String, about: String, icon: Int, whenReady: @Composable () -> Unit = { Ico(R.drawable.ic_check, 22.dp) }) {
    val t = ticker()
    val p = remember(t) { m.progress() }
    val ready = remember(t) { m.ready }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        p != null -> "Downloading… ${(p * 100).toInt()}%" + m.detail().let { if (it.isEmpty()) "" else " · $it" }
                        ready -> "Ready"
                        m.error != null -> "Download stopped. Check the connection and free space, then tap Get to continue."
                        else -> "$about ${m.gb}"
                    },
                    color = Muted, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
            Spacer(Modifier.width(10.dp))
            when {
                p != null -> {}
                ready -> whenReady()
                else -> SecondaryButton("Get", icon = R.drawable.ic_download) { m.download() }
            }
        }
        if (p != null) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator({ p }, Modifier.fillMaxWidth().height(4.dp), color = Color.White, trackColor = Line)
        }
    }
}
