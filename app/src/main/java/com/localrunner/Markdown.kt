package com.localrunner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

fun copy(ctx: Context, text: String) =
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LocalRunner", text))

/** Markdown subset the model actually writes: headings, lists, quotes, tables, code, bold, italic, links. */
@Composable
fun Markdown(text: String, color: Color = Color.White, size: Int = 16) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        text.split("```").forEachIndexed { i, part ->
            if (i % 2 == 1) CodeBlock(part.substringBefore('\n').trim(), part.substringAfter('\n', "").trimEnd())
            else blocks(part).forEach { Block(it, color, size) }
        }
    }
}

private sealed interface Md
private class Para(val lines: List<String>) : Md
private class Heading(val level: Int, val text: String) : Md
private class Item(val marker: String, val indent: Int, val text: String) : Md
private class Quote(val text: String) : Md
private class Table(val rows: List<List<String>>) : Md
private object Rule : Md

private fun blocks(src: String): List<Md> {
    val out = mutableListOf<Md>()
    val para = mutableListOf<String>()
    val table = mutableListOf<List<String>>()
    fun flush() {
        if (para.isNotEmpty()) out += Para(para.toList()).also { para.clear() }
        if (table.isNotEmpty()) out += Table(table.toList()).also { table.clear() }
    }
    for (raw in src.lines()) {
        val line = raw.trimEnd()
        val t = line.trim()
        when {
            t.startsWith("|") && t.endsWith("|") -> {
                if (para.isNotEmpty()) { out += Para(para.toList()); para.clear() }
                if (!t.matches(Regex("\\|[\\s:|-]+\\|"))) table += t.trim('|').split('|').map { it.trim() }
            }
            t.isEmpty() -> flush()
            Regex("^#{1,6} ").containsMatchIn(t) -> { flush(); out += Heading(t.takeWhile { it == '#' }.length, t.trimStart('#').trim()) }
            t.matches(Regex("(-{3,}|\\*{3,}|_{3,})")) -> { flush(); out += Rule }
            Regex("^\\s*[-*+] ").containsMatchIn(line) -> {
                flush(); out += Item("•", line.takeWhile { it == ' ' }.length / 2, line.trim().drop(2))
            }
            Regex("^\\s*\\d+[.)] ").containsMatchIn(line) -> {
                flush(); out += Item(t.substringBefore(' '), line.takeWhile { it == ' ' }.length / 2, t.substringAfter(' '))
            }
            t.startsWith(">") -> { flush(); out += Quote(t.trimStart('>').trim()) }
            else -> { if (table.isNotEmpty()) flush(); para += t }
        }
    }
    flush()
    return out
}

@Composable
private fun Block(b: Md, color: Color, size: Int) {
    val body = size.sp
    val lh = (size * 1.5f).sp
    when (b) {
        is Para -> Text(inline(b.lines.joinToString("\n")), color = color, fontSize = body, lineHeight = lh)
        is Heading -> Text(
            inline(b.text), color = color, fontWeight = FontWeight.SemiBold,
            fontSize = (size + (if (b.level <= 1) 6 else if (b.level == 2) 4 else 2)).sp,
            modifier = Modifier.padding(top = 6.dp),
        )
        is Item -> Row(Modifier.padding(start = (b.indent * 16).dp)) {
            Text(b.marker, color = Muted, fontSize = body, lineHeight = lh, modifier = Modifier.widthIn(min = 22.dp))
            Text(inline(b.text), color = color, fontSize = body, lineHeight = lh)
        }
        is Quote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(Line, RoundedCornerShape(2.dp)))
            Text(inline(b.text), color = Muted, fontSize = body, lineHeight = lh, modifier = Modifier.padding(start = 12.dp))
        }
        is Table -> TableView(b.rows, color)
        Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Line))
    }
}

@Composable
private fun TableView(rows: List<List<String>>, color: Color) {
    val shape = RoundedCornerShape(14.dp)
    val cols = rows.maxOf { it.size }
    Column(Modifier.clip(shape).border(1.dp, Line, shape).horizontalScroll(rememberScrollState())) {
        rows.forEachIndexed { r, row ->
            Row(Modifier.background(if (r == 0) Color.White.copy(alpha = 0.08f) else Color.Transparent)) {
                for (c in 0 until cols) {
                    Text(
                        inline(row.getOrElse(c) { "" }), color = color, fontSize = 14.sp,
                        fontWeight = if (r == 0) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.width(140.dp).padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
            }
            if (r < rows.size - 1) Box(Modifier.height(1.dp).width((140 * cols).dp).background(Line))
        }
    }
}

@Composable
private fun CodeBlock(lang: String, code: String) {
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().flatGlass(shape, 0.04f)) {
        Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.06f)).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(lang.ifEmpty { "code" }, color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Row(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { copy(ctx, code); copied = true }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico(if (copied) R.drawable.ic_check else R.drawable.ic_copy, 14.dp, Muted)
                Spacer(Modifier.width(6.dp))
                Text(if (copied) "Copied" else "Copy", color = Muted, fontSize = 12.sp)
            }
        }
        Text(
            code, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp, color = Color(0xFFE6E6E6),
            softWrap = false, modifier = Modifier.horizontalScroll(rememberScrollState()).padding(14.dp),
        )
    }
}

private val SPAN = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)|(?<![*\\w])\\*(?!\\s)(.+?)\\*(?!\\w)|(https?://[^\\s)]+)")

fun inline(s: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    val link = TextLinkStyles(SpanStyle(color = Color.White, textDecoration = TextDecoration.Underline))
    for (m in SPAN.findAll(s)) {
        append(s.substring(last, m.range.first))
        val g = m.groups
        when {
            g[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(inline(g[1]!!.value)) }
            g[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color.White.copy(alpha = 0.12f), fontSize = 14.sp)) { append(" ${g[2]!!.value} ") }
            g[3] != null -> withLink(LinkAnnotation.Url(g[4]!!.value, link)) { append(g[3]!!.value) }
            g[5] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[5]!!.value) }
            else -> withLink(LinkAnnotation.Url(g[6]!!.value, link)) { append(g[6]!!.value) }
        }
        last = m.range.last + 1
    }
    append(s.substring(last))
}
