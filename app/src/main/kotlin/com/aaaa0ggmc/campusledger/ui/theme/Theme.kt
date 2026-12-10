package com.aaaa0ggmc.campusledger.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** 「账本纸」设计语言：暖纸底、墨黑字、朱红印章，直线与细线，不用 Material。 */
data class Palette(
    val paper: Color, val paperDeep: Color, val ink: Color, val inkSoft: Color,
    val rule: Color, val vermilion: Color, val income: Color, val onVermilion: Color,
)

val LightPalette = Palette(
    paper = Color(0xFFF6F0E4), paperDeep = Color(0xFFEBE2D0), ink = Color(0xFF1F1B16),
    inkSoft = Color(0xFF7A6F60), rule = Color(0xFFD3C7B0), vermilion = Color(0xFFC8402B),
    income = Color(0xFF2F6B4F), onVermilion = Color(0xFFFFF7EA),
)
val DarkPalette = Palette(
    paper = Color(0xFF1A1714), paperDeep = Color(0xFF26211C), ink = Color(0xFFEFE6D4),
    inkSoft = Color(0xFF9A8F7E), rule = Color(0xFF3A332B), vermilion = Color(0xFFE2573F),
    income = Color(0xFF6FB08F), onVermilion = Color(0xFF1A1714),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

object LT {
    val c: Palette @Composable get() = LocalPalette.current
}

@Composable
fun LedgerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides if (dark) DarkPalette else LightPalette, content = content)
}
