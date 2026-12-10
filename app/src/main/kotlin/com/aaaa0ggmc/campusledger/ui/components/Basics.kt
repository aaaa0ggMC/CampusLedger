package com.aaaa0ggmc.campusledger.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aaaa0ggmc.campusledger.ui.theme.LT

@Composable
fun LText(
    text: String, size: Int = 15, weight: FontWeight = FontWeight.Normal, color: Color = LT.c.ink,
    serif: Boolean = false, mono: Boolean = false, modifier: Modifier = Modifier,
) {
    val fam = when { mono -> FontFamily.Monospace; serif -> FontFamily.Serif; else -> FontFamily.Default }
    BasicText(text, modifier, TextStyle(color = color, fontSize = size.sp, fontWeight = weight, fontFamily = fam))
}

/** 无水波纹，按下轻微缩放：区别于 Material 的反馈。 */
fun Modifier.pressable(onClick: () -> Unit): Modifier = composed {
    var down by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (down) 0.96f else 1f, tween(90), label = "press")
    this.scale(s).pointerInput(onClick) {
        detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }, onTap = { onClick() })
    }
}

@Composable
fun Rule(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(1.dp).background(LT.c.rule))

/** 朱红印章式按钮。 */
@Composable
fun Stamp(label: String, modifier: Modifier = Modifier, filled: Boolean = true, onClick: () -> Unit) {
    val c = LT.c
    Box(
        modifier.pressable(onClick)
            .then(if (filled) Modifier.background(c.vermilion) else Modifier.border(BorderStroke(1.5.dp, c.vermilion)))
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { LText(label, 16, FontWeight.Bold, if (filled) c.onVermilion else c.vermilion, serif = true) }
}

@Composable
fun Tag(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LT.c
    Box(
        Modifier.pressable(onClick)
            .then(if (selected) Modifier.background(c.ink) else Modifier.border(BorderStroke(1.dp, c.rule)))
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) { LText(label, 14, color = if (selected) c.paper else c.ink) }
}

@Composable
fun ScreenTitle(title: String, trailing: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LText(title, 30, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        Spacer(Modifier.height(10.dp))
        Rule()
    }
}

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))
@Composable
fun noRipple() = remember { MutableInteractionSource() }
