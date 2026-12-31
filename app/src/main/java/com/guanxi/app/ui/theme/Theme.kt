package com.guanxi.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.guanxi.app.R

/** 取自夜色、薄雾、鼠尾草、米纸与落日的一组低饱和颜色。 */
@Immutable
data class GxColors(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val raised: Color,
    val line: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val primary: Color,
    val onPrimary: Color,
    val soft: Color,
    val sunset: Color,
    val mauve: Color,
    val mist: Color,
)

val LightGx = GxColors(
    dark = false, bg = Color(0xFFF6F1E7), surface = Color(0xFFFCF9F2), raised = Color(0xFFEFE9DC), line = Color(0x1A2B3440),
    ink = Color(0xFF2B3440), ink2 = Color(0xFF5B6470), ink3 = Color(0xFF7E858D), primary = Color(0xFF4F6B58), onPrimary = Color(0xFFFBF8F1),
    soft = Color(0xFFDFE5D8), sunset = Color(0xFFB8734F), mauve = Color(0xFF85799A), mist = Color(0xFF64809A),
)
val DarkGx = GxColors(
    dark = true, bg = Color(0xFF0F1623), surface = Color(0xFF172031), raised = Color(0xFF202B3E), line = Color(0x1FE9E4D8),
    ink = Color(0xFFEAE5DA), ink2 = Color(0xFFABB2BD), ink3 = Color(0xFF858E9C), primary = Color(0xFFA9BFA6), onPrimary = Color(0xFF16211B),
    soft = Color(0xFF26352F), sunset = Color(0xFFE0AE8E), mauve = Color(0xFFB3A8C6), mist = Color(0xFF93AEC6),
)

val LocalGx = staticCompositionLocalOf { LightGx }

val Serif = FontFamily(Font(R.font.gx_serif, FontWeight.Normal), Font(R.font.gx_serif_medium, FontWeight.Medium))

object Gx {
    val colors: GxColors @Composable get() = LocalGx.current

    private fun serif(size: Int, line: Int, weight: FontWeight = FontWeight.Medium, spacing: Float = 0.5f) = TextStyle(
        fontFamily = Serif, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

    val display = serif(30, 42, spacing = 1.2f)
    val title = serif(24, 34, spacing = 0.8f)
    val heading = serif(19, 28)
    val card = serif(15, 22, spacing = 0.2f)
    val digits = serif(46, 54, FontWeight.Normal, 1f)
    val quote = serif(17, 30, FontWeight.Normal, 0.8f)
    val body = TextStyle(fontSize = 15.sp, lineHeight = 25.sp, letterSpacing = 0.2.sp)
    val label = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp)
    val small = TextStyle(fontSize = 12.5.sp, lineHeight = 19.sp, letterSpacing = 0.2.sp)
}

@Composable
fun GxTheme(theme: String = "system", content: @Composable () -> Unit) {
    val dark = when (theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val c = if (dark) DarkGx else LightGx
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.primary, onPrimary = c.onPrimary, secondary = c.mist, tertiary = c.sunset, background = c.bg, onBackground = c.ink,
        surface = c.bg, onSurface = c.ink, surfaceVariant = c.raised, onSurfaceVariant = c.ink2, surfaceContainerLow = c.surface,
        surfaceContainer = c.surface, surfaceContainerHigh = c.surface, outline = c.ink3, outlineVariant = c.line,
        primaryContainer = c.soft, onPrimaryContainer = c.ink, error = Color(0xFFB5675A),
    )
    CompositionLocalProvider(LocalGx provides c) {
        MaterialTheme(colorScheme = scheme, typography = Typography(bodyLarge = Gx.body, bodyMedium = Gx.body, titleLarge = Gx.title, labelLarge = Gx.label), content = content)
    }
}
