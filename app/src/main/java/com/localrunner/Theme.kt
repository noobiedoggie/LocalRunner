package com.localrunner

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

val Surface1 = Color(0xFF111111)
val Surface2 = Color(0xFF1C1C1C)
val Line = Color(0xFF282828)
val Muted = Color(0xFF9A9A9A)
val Dim = Color(0xFF5E5E5E)

val Sans = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_semibold, FontWeight.Bold),
)
val Serif = FontFamily(Font(R.font.serif_regular, FontWeight.Normal), Font(R.font.serif_medium, FontWeight.Medium))

private fun Typography.font(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f),
    displaySmall = displaySmall.copy(fontFamily = f), headlineLarge = headlineLarge.copy(fontFamily = f),
    headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f), bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f),
)

@Composable
fun LocalRunnerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color.White, onPrimary = Color.Black, background = Color.Black, onBackground = Color.White,
            surface = Color.Black, onSurface = Color.White, surfaceVariant = Surface2, onSurfaceVariant = Muted,
            surfaceContainer = Surface1, surfaceContainerLow = Surface1, surfaceContainerHigh = Surface2,
            surfaceContainerHighest = Surface2, outline = Line, outlineVariant = Line,
            secondaryContainer = Surface2, onSecondaryContainer = Color.White,
        ),
        typography = Typography().font(Sans),
        content = content,
    )
}

@Composable
fun Ico(id: Int, size: Dp = 20.dp, tint: Color = Color.White, desc: String? = null, modifier: Modifier = Modifier) =
    Icon(painterResource(id), desc, modifier.size(size), tint = tint)

@Composable
fun IconBtn(id: Int, desc: String, tint: Color = Color.White, onClick: () -> Unit) =
    IconButton(onClick) { Ico(id, 22.dp, tint, desc) }

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick, modifier.height(52.dp), enabled = enabled, shape = CircleShape,
        colors = ButtonDefaults.buttonColors(Color.White, Color.Black, Surface2, Dim),
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, icon: Int? = null, onClick: () -> Unit) {
    OutlinedButton(
        onClick, modifier.height(46.dp), shape = CircleShape, border = BorderStroke(1.dp, Line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
    ) {
        icon?.let { Ico(it, 18.dp); Spacer(Modifier.width(8.dp)) }
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** Rounded dark panel used for every grouped block. */
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(Surface1).border(1.dp, Line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(16.dp),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = modifier.padding(top = 24.dp, bottom = 10.dp, start = 4.dp))

/** Square tile with an icon, like an app icon. */
@Composable
fun IconTile(id: Int, size: Dp = 44.dp, bg: Color = Surface2, tint: Color = Color.White) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(bg), contentAlignment = Alignment.Center) {
        Ico(id, size * 0.5f, tint)
    }
}

/** [full]: [logo] is a full-colour picture that fills the tile as-is. */
class Brand(val logo: Int, val color: Color, val full: Boolean = false)

val BRANDS = mapOf(
    "GitHub" to Brand(R.drawable.brand_github, Color(0xFF181717)),
    "Notion" to Brand(R.drawable.brand_notion, Color(0xFF000000)),
    "Linear" to Brand(R.drawable.brand_linear, Color(0xFF5E6AD2)),
    "Hugging Face" to Brand(R.drawable.brand_huggingface, Color(0xFFFFD21E)),
    "Atlassian" to Brand(R.drawable.brand_atlassian, Color(0xFF0052CC)),
    "Sentry" to Brand(R.drawable.brand_sentry, Color(0xFF362D59)),
    "Stripe" to Brand(R.drawable.brand_stripe, Color(0xFF635BFF)),
    "Supabase" to Brand(R.drawable.brand_supabase, Color(0xFF3FCF8E)),
    "Neon" to Brand(R.drawable.brand_neon, Color(0xFF34D59A)),
    "Cloudflare Docs" to Brand(R.drawable.brand_cloudflare, Color(0xFFF38020)),
    "Zapier" to Brand(R.drawable.brand_zapier, Color(0xFFFF4F00)),
    "Exa" to Brand(R.drawable.brand_exa, Color(0xFF0143D9)),
    "Composio" to Brand(R.drawable.brand_composio, Color(0xFF000000)),
    "Google AI Studio" to Brand(R.drawable.brand_aistudio, Color(0xFF4285F4), full = true),
    "Groq" to Brand(R.drawable.brand_groq, Color(0xFFF55036)),
    "OpenAI" to Brand(R.drawable.brand_openai, Color(0xFF000000)),
    "Cerebras" to Brand(R.drawable.brand_cerebras, Color(0xFFF15A29)),
    "xAI" to Brand(R.drawable.brand_xai, Color(0xFF000000)),
    "OpenRouter" to Brand(R.drawable.brand_openrouter, Color(0xFF090E11), full = true),
    "Mistral" to Brand(R.drawable.brand_mistral, Color(0xFFFA520F)),
    "DeepSeek" to Brand(R.drawable.brand_deepseek, Color(0xFF5786FE)),
    "NVIDIA NIM" to Brand(R.drawable.brand_nvidia, Color(0xFF76B900)),
)

/** The service's real logo on its brand color; services without one get their initial. */
@Composable
fun LogoTile(name: String, size: Dp = 44.dp) {
    val b = BRANDS[name]
    val shape = RoundedCornerShape(size * 0.28f)
    if (b == null) {
        Box(Modifier.size(size).clip(shape).background(Surface2).border(1.dp, Line, shape), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.SemiBold)
        }
        return
    }
    if (b.full) {
        Image(painterResource(b.logo), name, Modifier.size(size).clip(shape), contentScale = ContentScale.Crop)
        return
    }
    // near-black brands (GitHub, Notion) read best as black on white, like their own app icons
    val dark = b.color.luminance() < 0.08f
    val bg = if (dark) Color.White else b.color
    val fg = if (dark || b.color.luminance() > 0.6f) Color.Black else Color.White
    Box(Modifier.size(size).clip(shape).background(bg), contentAlignment = Alignment.Center) {
        Ico(b.logo, size * 0.56f, fg, name)
    }
}

/** Re-reads download progress twice a second while visible. */
@Composable
fun ticker(): Int {
    var t by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(500); t++ } }
    return t
}

fun openTab(ctx: Context, url: String) =
    CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(ctx, Uri.parse(url))
