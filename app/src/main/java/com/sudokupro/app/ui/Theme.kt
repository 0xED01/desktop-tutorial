package com.sudokupro.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class BoardColors(
    val boardBg: Color,
    val thinLine: Color,
    val thickLine: Color,
    val given: Color,
    val user: Color,
    val error: Color,
    val errorBg: Color,
    val selected: Color,
    val related: Color,
    val sameDigit: Color,
    val note: Color,
    val noteHighlight: Color,
    val hintArea: Color,
    val hintFocus: Color,
    val flash: Color,
)

val LightBoard = BoardColors(
    boardBg = Color(0xFFFFFFFF),
    thinLine = Color(0xFFD5DCE6),
    thickLine = Color(0xFF3A4B66),
    given = Color(0xFF1B2433),
    user = Color(0xFF2F5BEA),
    error = Color(0xFFE5484D),
    errorBg = Color(0xFFFDE8E8),
    selected = Color(0xFFBCD3FF),
    related = Color(0xFFEAF0F9),
    sameDigit = Color(0xFFCCDCF7),
    note = Color(0xFF6B778A),
    noteHighlight = Color(0xFF2F5BEA),
    hintArea = Color(0xFFFFF4D6),
    hintFocus = Color(0xFFFFD873),
    flash = Color(0xFF8FB2FF),
)

val DarkBoard = BoardColors(
    boardBg = Color(0xFF181C24),
    thinLine = Color(0xFF2C3341),
    thickLine = Color(0xFF8C9AB3),
    given = Color(0xFFE7EAF0),
    user = Color(0xFF7EA6FF),
    error = Color(0xFFFF6B6F),
    errorBg = Color(0xFF3A1F24),
    selected = Color(0xFF2F4A80),
    related = Color(0xFF212835),
    sameDigit = Color(0xFF2A3A5C),
    note = Color(0xFF8D97A8),
    noteHighlight = Color(0xFF9DBBFF),
    hintArea = Color(0xFF3A3420),
    hintFocus = Color(0xFF7A6526),
    flash = Color(0xFF3F64C4),
)

val LocalBoardColors = staticCompositionLocalOf { LightBoard }

private val LightScheme = lightColorScheme(
    primary = Color(0xFF2F5BEA),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF0E2A80),
    secondary = Color(0xFF6A3DE8),
    secondaryContainer = Color(0xFFEDE6FF),
    background = Color(0xFFF4F6FA),
    onBackground = Color(0xFF1B2433),
    surface = Color(0xFFF4F6FA),
    onSurface = Color(0xFF1B2433),
    surfaceVariant = Color(0xFFE6EBF3),
    onSurfaceVariant = Color(0xFF5B6678),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFEEF2F8),
    outline = Color(0xFFC3CBD8),
    error = Color(0xFFE5484D),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF7EA6FF),
    onPrimary = Color(0xFF0B1A44),
    primaryContainer = Color(0xFF243A73),
    onPrimaryContainer = Color(0xFFDCE6FF),
    secondary = Color(0xFFB59CFF),
    secondaryContainer = Color(0xFF35285E),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE7EAF0),
    surface = Color(0xFF0E1116),
    onSurface = Color(0xFFE7EAF0),
    surfaceVariant = Color(0xFF1E2430),
    onSurfaceVariant = Color(0xFF9AA4B5),
    surfaceContainer = Color(0xFF181C24),
    surfaceContainerHigh = Color(0xFF1C212B),
    surfaceContainerHighest = Color(0xFF232937),
    outline = Color(0xFF3A4254),
    error = Color(0xFFFF6B6F),
)

@Composable
fun SudokuTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBoardColors provides if (dark) DarkBoard else LightBoard) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
    }
}

fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
