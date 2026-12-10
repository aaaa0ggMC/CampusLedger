package com.aaaa0ggmc.campusledger.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aaaa0ggmc.campusledger.ui.theme.LT

@Composable
fun LText(
    text: String,
    size: Int = 15,
    weight: FontWeight = FontWeight.Normal,
    color: Color = LT.c.ink,
    serif: Boolean = false,
    mono: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    val fam = when {
        mono -> FontFamily.Monospace
        serif -> FontFamily.Serif
        else -> FontFamily.Default
    }
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(color = color, fontSize = size.sp, fontWeight = weight, fontFamily = fam),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 无水波纹，按下轻微缩放：区别于 Material 的反馈。 */
fun Modifier.pressable(onClick: () -> Unit): Modifier = composed {
    var down by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (down) 0.96f else 1f, tween(90), label = "press")
    this.scale(s).pointerInput(onClick) {
        detectTapGestures(
            onPress = {
                down = true
                tryAwaitRelease()
                down = false
            },
            onTap = { onClick() },
        )
    }
}

@Composable
fun Rule(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(1.dp).background(LT.c.rule))

/** 朱红印章式按钮。 */
@Composable
fun Stamp(
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = LT.c
    Box(
        modifier
            .pressable(onClick)
            .then(
                if (filled) Modifier.background(c.vermilion)
                else Modifier.border(BorderStroke(1.5.dp, c.vermilion))
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        LText(label, 15, FontWeight.Bold, if (filled) c.onVermilion else c.vermilion, serif = true)
    }
}

@Composable
fun Tag(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LT.c
    Box(
        Modifier
            .pressable(onClick)
            .then(if (selected) Modifier.background(c.ink) else Modifier.border(BorderStroke(1.dp, c.rule)))
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        LText(label, 13, color = if (selected) c.paper else c.ink)
    }
}

/** 账本纸风格的单行输入框（细下划线，无 Material 气泡）。 */
@Composable
fun LInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val c = LT.c
    Column(modifier) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            if (value.isEmpty()) {
                LText(placeholder, 14, color = c.inkSoft, mono = mono)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = c.ink,
                    fontSize = 14.sp,
                    fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                ),
                cursorBrush = SolidColor(c.vermilion),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password) KeyboardType.Password else keyboardType,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Rule()
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                LText(title, 28, FontWeight.Bold, serif = true)
                if (!subtitle.isNullOrBlank()) {
                    LText(subtitle, 12, color = LT.c.inkSoft)
                }
            }
            trailing?.invoke()
        }
        Spacer(Modifier.height(8.dp))
        Rule()
    }
}

/** 轻量纸面弹窗层，点击遮罩关闭。 */
@Composable
fun PaperOverlay(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = LT.c
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(c.paper)
                .border(BorderStroke(1.dp, c.rule))
                .pointerInput(Unit) { detectTapGestures { /* consume */ } }
                .navigationBarsPadding()
                .padding(20.dp),
            content = content,
        )
    }
}

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun noRipple() = remember { MutableInteractionSource() }
