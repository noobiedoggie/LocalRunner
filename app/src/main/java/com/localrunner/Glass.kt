package com.localrunner

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight

/** What the floating glass shows through. Null in screenshots and before Android 12: there the glass is drawn flat. */
val LocalBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

@Composable
fun rememberGlassBackdrop(): LayerBackdrop? =
    // the condition never changes while the app runs, so the remember inside stays in the same place
    if (Build.VERSION.SDK_INT >= 31 && !LocalInspectionMode.current) rememberLayerBackdrop() else null

/** Light catching the edge of the glass: bright top-left, faint in the middle, softer bottom-right. */
val Rim = Brush.linearGradient(0f to Color.White.copy(alpha = 0.34f), 0.5f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.18f))

// smoked glass: darker than what's behind, with a little light on top
private val GlassTint = Color(0x63272727)
// floating glass without blur would show the text under it, so there it's solid
private val FlatBar = Color(0xFF121212)
private val EdgeFade = listOf(Color.Black.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.45f), Color.Transparent)

/** Frosted glass without the backdrop: cards inside scrolling content, screenshots and older phones. */
fun Modifier.flatGlass(shape: Shape, fill: Float = 0.06f) = clip(shape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = fill + 0.05f), Color.White.copy(alpha = fill))))
    .border(1.dp, Rim, shape)

/**
 * Liquid glass: blurs what's behind it, bends it at the edges and lights the rim. [smoke] darkens it more,
 * for big panels with text on them. Without a backdrop it's drawn as dark frosted glass.
 */
@Composable
fun Modifier.glass(shape: Shape = CircleShape, smoke: Float = 0f, scale: () -> Float = { 1f }): Modifier {
    val b = LocalBackdrop.current
        ?: return graphicsLayer { scaleX = scale(); scaleY = scale() }.clip(shape).background(FlatBar).flatGlass(shape, 0.07f)
    return drawBackdrop(
        b, { shape },
        effects = {
            blur((8f + 40f * smoke).dp.toPx())  // big smoky panels blur the text behind into a soft wash
            lens(14.dp.toPx(), 28.dp.toPx(), chromaticAberration = true)
        },
        highlight = { Highlight(width = 1.dp) },
        layerBlock = { val s = scale(); scaleX = s; scaleY = s },
        onDrawSurface = {
            if (smoke > 0f) drawRect(Color.Black.copy(alpha = smoke))
            drawRect(GlassTint)
        },
    )
}

/** A glass control that squishes when pressed and springs back, like iOS. */
@Composable
fun Modifier.glassButton(shape: Shape = CircleShape, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "press")
    return glass(shape, scale = { s }).clip(shape).clickable(src, null, enabled, role = Role.Button, onClick = onClick)
}

@Composable
fun GlassIcon(id: Int, desc: String, onClick: () -> Unit) =
    Box(Modifier.size(46.dp).glassButton(onClick = onClick), contentAlignment = Alignment.Center) { Ico(id, 20.dp, desc = desc) }

/** The black backdrop with soft white light, so there's something for the glass to catch. */
@Composable
fun Ambient() = Canvas(Modifier.fillMaxSize()) {
    drawRect(Color.Black)
    fun glow(x: Float, y: Float, r: Float, a: Float) {
        val c = Offset(size.width * x, size.height * y)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = a), Color.Transparent), c, size.width * r), size.width * r, c)
    }
    glow(0.9f, 0.08f, 0.85f, 0.13f)
    glow(0f, 0.5f, 0.75f, 0.07f)
    glow(0.75f, 0.92f, 0.9f, 0.09f)
}

/**
 * A screen whose bars float as glass over the content, which scrolls underneath them.
 * [content] gets the room the bars take, to use as its content padding.
 */
@Composable
fun GlassScreen(
    top: @Composable () -> Unit,
    backdrop: LayerBackdrop? = rememberGlassBackdrop(),
    bottom: (@Composable () -> Unit)? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    // Scaffold measures the bars before the content, so the padding is right from the first frame
    Scaffold(
        topBar = { Bar(backdrop, up = true, Modifier.statusBarsPadding(), top) },
        bottomBar = { if (bottom != null) Bar(backdrop, up = false, Modifier.navigationBarsPadding().imePadding(), bottom) },
        containerColor = Color.Transparent, contentColor = Color.White,
    ) { pad ->
        Box(Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
            Ambient()
            content(pad)
        }
    }
}

@Composable
private fun Bar(backdrop: LayerBackdrop?, up: Boolean, insets: Modifier, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().drawBehind {
            // content fades out under the bar, like the scroll edge on iOS
            val extra = 16.dp.toPx()
            val y = if (up) 0f else -extra
            drawRect(Brush.verticalGradient(if (up) EdgeFade else EdgeFade.reversed(), y, y + size.height + extra), Offset(0f, y), Size(size.width, size.height + extra))
        }.then(insets),
    ) { CompositionLocalProvider(LocalBackdrop provides backdrop) { content() } }
}

val SheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

/** Bottom sheet as dark frosted glass. Sheets open in their own window, so they can't see the app behind them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    close, Modifier.border(1.dp, Rim, SheetShape), shape = SheetShape,
    containerColor = Color(0xEB141414), scrimColor = Color.Black.copy(alpha = 0.55f), content = content,
)
