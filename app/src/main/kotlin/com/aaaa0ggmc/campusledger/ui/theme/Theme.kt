package com.aaaa0ggmc.campusledger.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** 现代毛玻璃设计语言：通透半透明层次、细腻高光描边、温润珊瑚与翡翠点缀。 */
data class Palette(
    val dark: Boolean,
    val paper: Color,
    val paperDeep: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassSurfaceSoft: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val scrim: Color,
    val ink: Color,
    val inkSoft: Color,
    val rule: Color,
    val vermilion: Color,
    val vermilionSoft: Color,
    val income: Color,
    val incomeSoft: Color,
    val gold: Color,
    val onVermilion: Color,
)

val LightPalette = Palette(
    dark = false,
    paper = Color(0xFFEAF0F4),
    paperDeep = Color(0xB8FFFFFF),
    glassSurface = Color(0xA6FFFFFF),
    glassSurfaceStrong = Color(0xD9FFFFFF),
    glassSurfaceSoft = Color(0x66FFFFFF),
    glassBorderTop = Color(0xD9FFFFFF),
    glassBorderBottom = Color(0x40FFFFFF),
    scrim = Color(0x4D0E1722),
    ink = Color(0xFF131D29),
    inkSoft = Color(0xFF4F6073),
    rule = Color(0x20131D29),
    vermilion = Color(0xFFD9533F),
    vermilionSoft = Color(0x22D9533F),
    income = Color(0xFF1E8762),
    incomeSoft = Color(0x201E8762),
    gold = Color(0xFFC98F2E),
    onVermilion = Color(0xFFFFFFFF),
)

val DarkPalette = Palette(
    dark = true,
    paper = Color(0xFF0A1320),
    paperDeep = Color(0x99162438),
    glassSurface = Color(0x78132033),
    glassSurfaceStrong = Color(0xCC0F1A2A),
    glassSurfaceSoft = Color(0x521E324B),
    glassBorderTop = Color(0x4DFFFFFF),
    glassBorderBottom = Color(0x14FFFFFF),
    scrim = Color(0x7A040911),
    ink = Color(0xFFF1F6FB),
    inkSoft = Color(0xFF9EB3C9),
    rule = Color(0x22FFFFFF),
    vermilion = Color(0xFFFF7A63),
    vermilionSoft = Color(0x30FF7A63),
    income = Color(0xFF4ED1A1),
    incomeSoft = Color(0x284ED1A1),
    gold = Color(0xFFF0C36D),
    onVermilion = Color(0xFF1A0D0B),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

object LT {
    val c: Palette @Composable get() = LocalPalette.current
}

@Composable
fun LedgerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val target = if (dark) DarkPalette else LightPalette
    val spec = tween<Color>(380)
    val animated = Palette(
        dark = dark,
        paper = animateColorAsState(target.paper, spec, label = "paper").value,
        paperDeep = animateColorAsState(target.paperDeep, spec, label = "paperDeep").value,
        glassSurface = animateColorAsState(target.glassSurface, spec, label = "glassSurface").value,
        glassSurfaceStrong = animateColorAsState(target.glassSurfaceStrong, spec, label = "glassStrong").value,
        glassSurfaceSoft = animateColorAsState(target.glassSurfaceSoft, spec, label = "glassSoft").value,
        glassBorderTop = animateColorAsState(target.glassBorderTop, spec, label = "borderTop").value,
        glassBorderBottom = animateColorAsState(target.glassBorderBottom, spec, label = "borderBottom").value,
        scrim = animateColorAsState(target.scrim, spec, label = "scrim").value,
        ink = animateColorAsState(target.ink, spec, label = "ink").value,
        inkSoft = animateColorAsState(target.inkSoft, spec, label = "inkSoft").value,
        rule = animateColorAsState(target.rule, spec, label = "rule").value,
        vermilion = animateColorAsState(target.vermilion, spec, label = "vermilion").value,
        vermilionSoft = animateColorAsState(target.vermilionSoft, spec, label = "vermilionSoft").value,
        income = animateColorAsState(target.income, spec, label = "income").value,
        incomeSoft = animateColorAsState(target.incomeSoft, spec, label = "incomeSoft").value,
        gold = animateColorAsState(target.gold, spec, label = "gold").value,
        onVermilion = animateColorAsState(target.onVermilion, spec, label = "onVermilion").value,
    )
    CompositionLocalProvider(LocalPalette provides animated, content = content)
}
