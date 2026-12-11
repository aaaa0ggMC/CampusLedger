package com.aaaa0ggmc.campusledger.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aaaa0ggmc.campusledger.R
import com.aaaa0ggmc.campusledger.ui.theme.LT
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** 风景背景 Haze 状态：供卡片做实时背景毛玻璃模糊。 */
val LocalBackdropHaze = compositionLocalOf<HazeState?> { null }

/** 整屏内容 Haze 状态（含风景 + 滚动卡片）：供悬浮底栏做实时毛玻璃模糊，彻底消除底层文字穿帮。 */
val LocalContentHaze = compositionLocalOf<HazeState?> { null }

/** 全局毛玻璃浮层 Toast 控制器（不推挤任何页面布局）。 */
class GlassToastState {
    var message by mutableStateOf<String?>(null)
        private set
    var seq by mutableStateOf(0)
        private set

    fun show(msg: String) {
        message = msg
        seq++
    }

    fun clear() {
        message = null
    }
}

val LocalToast = staticCompositionLocalOf { GlassToastState() }

@Composable
fun GlassToastHost(state: GlassToastState, modifier: Modifier = Modifier) {
    val c = LT.c
    val msg = state.message
    val seq = state.seq
    LaunchedEffect(seq) {
        if (msg != null) {
            kotlinx.coroutines.delay(2200)
            state.clear()
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 12.dp, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = msg != null,
            enter = slideInVertically(spring(dampingRatio = 0.76f, stiffness = 360f)) { -it } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160)),
        ) {
            val pillShape = RoundedCornerShape(50)
            val bg = if (c.dark) Color(0xEC111D2F) else Color(0xF5FFFFFF)
            Row(
                Modifier
                    .clip(pillShape)
                    .background(bg, pillShape)
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(c.glassBorderTop, c.glassBorderBottom)),
                        pillShape,
                    )
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VectorIcon(AppIcon.CHECK, tint = c.income, size = 17.dp, strokeWidth = 2.2.dp)
                Spacer(Modifier.width(8.dp))
                LText(msg.orEmpty(), 14, FontWeight.SemiBold, color = c.ink, maxLines = 1)
            }
        }
    }
}

/** 全局风景背景层：支持浅/深模式平滑 Crossfade、呼吸光晕与 API 31+ 实时高斯模糊。 */
@Composable
fun ScenicBackdrop(dark: Boolean, blurRadius: Dp = 0.dp) {
    val infinite = rememberInfiniteTransition(label = "ambient")
    val glowAlpha by infinite.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.18f,
        animationSpec = infiniteRepeatable(tween(4600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow",
    )
    val animBlur by animateDpAsState(blurRadius, tween(280), label = "backdropBlur")
    val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && animBlur > 0.dp) {
        Modifier.blur(animBlur, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else {
        Modifier
    }

    Box(Modifier.fillMaxSize().then(blurMod)) {
        Crossfade(targetState = dark, animationSpec = tween(550), label = "scenicCrossfade") { isDark ->
            Image(
                painter = painterResource(if (isDark) R.drawable.bg_scenic_dark else R.drawable.bg_scenic_light),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // 柔和层次光幕，确保前景毛玻璃卡片上的文字在任意亮度区域都清晰易读
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = if (dark) {
                            listOf(
                                Color(0x5208101C),
                                Color(0x360C1929),
                                Color(0x66060D17),
                            )
                        } else {
                            listOf(
                                Color(0x38FFFFFF),
                                Color(0x1CFFFFFF),
                                Color(0x40D7E4EA),
                            )
                        },
                    ),
                ),
        )
        // 微妙动态呼吸光晕
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            (if (dark) Color(0xFF4ED1A1) else Color(0xFFFFD6B8)).copy(alpha = glowAlpha),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
    }
}

/** 现代真毛玻璃卡片：GPU 实时背景高斯模糊 + 半透明质感 + 顶部高光渐变描边。 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 26.dp,
    strong: Boolean = false,
    soft: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LT.c
    val hazeState = LocalBackdropHaze.current
    val shape = RoundedCornerShape(corner)
    val baseFill = when {
        strong -> c.glassSurfaceStrong
        soft -> c.glassSurfaceSoft
        else -> c.glassSurface
    }
    val tintAlpha = when {
        c.dark && strong -> 0.72f
        c.dark && soft -> 0.44f
        c.dark -> 0.54f
        strong -> 0.80f
        soft -> 0.50f
        else -> 0.62f
    }
    val tintBase = if (c.dark) Color(0xFF0E1929) else Color.White
    val hazeMod = if (hazeState != null) {
        Modifier.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = tintBase,
                tint = HazeTint(tintBase.copy(alpha = tintAlpha)),
                blurRadius = if (strong) 28.dp else 22.dp,
                noiseFactor = 0.04f,
            ),
        )
    } else {
        Modifier.background(baseFill, shape)
    }
    val sheenTop = if (c.dark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.32f)
    val sheenBottom = Color.Transparent

    Column(
        modifier = modifier
            .clip(shape)
            .then(hazeMod)
            .background(Brush.verticalGradient(listOf(sheenTop, sheenBottom)), shape)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(c.glassBorderTop, c.glassBorderBottom)),
                shape = shape,
            )
            .padding(contentPadding),
        content = content,
    )
}

/** 无小边框的柔和底晕图标容器，释放空间让图标更大更干净。 */
@Composable
fun GlassIconBadge(
    icon: AppIcon,
    tint: Color = LT.c.vermilion,
    containerColor: Color = tint.copy(alpha = if (LT.c.dark) 0.16f else 0.10f),
    size: Dp = 44.dp,
    iconSize: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(15.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        VectorIcon(icon = icon, tint = tint, size = iconSize, strokeWidth = 2.15.dp)
    }
}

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
    // 按屏幕宽度自适应微调字号（基准 390dp，小屏防溢出，大屏更舒展大气）
    val screenW = LocalConfiguration.current.screenWidthDp
    val scale = (screenW / 390f).coerceIn(0.94f, 1.14f)
    val scaledSp = (size * scale).sp
    val fam = when {
        mono -> FontFamily.Monospace
        else -> FontFamily.Default
    }
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = scaledSp,
            fontWeight = weight,
            fontFamily = fam,
            letterSpacing = if (size >= 24) (-0.4).sp else 0.sp,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 拦截横向滚动容器边界处溢出的剩余水平拖拽/惯性，防止误触发外层 HorizontalPager 翻页。 */
fun Modifier.consumeHorizontalScroll(): Modifier = nestedScroll(
    object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            Offset(x = available.x, y = 0f)

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
            Velocity(x = available.x, y = 0f)
    },
)

/** 干净单次回弹的果冻按压反馈（零多余抽搐震荡）。 */
fun Modifier.pressable(onClick: () -> Unit): Modifier = composed {
    var down by remember { mutableStateOf(false) }
    val sx by animateFloatAsState(
        targetValue = if (down) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 440f),
        label = "jellyX",
    )
    val sy by animateFloatAsState(
        targetValue = if (down) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 440f),
        label = "jellyY",
    )
    this
        .graphicsLayer {
            scaleX = sx
            scaleY = sy
        }
        .pointerInput(onClick) {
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
    Box(modifier.fillMaxWidth().height(0.75.dp).background(LT.c.rule))

/** 现代圆角主/次按钮（渐变高光填充 / 半透明毛玻璃描边）。 */
@Composable
fun Stamp(
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = LT.c
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .pressable(onClick)
            .clip(shape)
            .then(
                if (filled) {
                    Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(c.vermilion, c.vermilion.copy(alpha = 0.86f)),
                            ),
                            shape,
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
                } else {
                    Modifier
                        .background(c.glassSurfaceSoft, shape)
                        .border(
                            1.dp,
                            Brush.linearGradient(listOf(c.glassBorderTop, c.glassBorderBottom)),
                            shape,
                        )
                },
            )
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        LText(label, 15, FontWeight.SemiBold, if (filled) c.onVermilion else c.ink)
    }
}

/** 圆角胶囊筛选标签，带平滑色彩过渡动画。 */
@Composable
fun Tag(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LT.c
    val shape = RoundedCornerShape(50)
    val bg by animateColorAsState(
        targetValue = if (selected) c.vermilion else c.glassSurfaceSoft,
        animationSpec = tween(220),
        label = "tagBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) c.onVermilion else c.ink,
        animationSpec = tween(220),
        label = "tagFg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.25f) else c.glassBorderTop.copy(alpha = 0.65f),
        animationSpec = tween(220),
        label = "tagBorder",
    )
    Box(
        Modifier
            .pressable(onClick)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 15.dp, vertical = 8.dp),
    ) {
        LText(label, 14, weight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = fg, maxLines = 1)
    }
}

/** 圆角半透明毛玻璃输入框，聚焦时边框柔和点亮。 */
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
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val borderColor by animateColorAsState(
        targetValue = if (focused) c.vermilion else c.glassBorderTop.copy(alpha = 0.55f),
        animationSpec = tween(200),
        label = "inputBorder",
    )
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.glassSurfaceSoft, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        if (value.isEmpty()) {
            LText(placeholder, 15, color = c.inkSoft, mono = mono)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                color = c.ink,
                fontSize = 15.sp,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            ),
            cursorBrush = SolidColor(c.vermilion),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else keyboardType,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
        )
    }
}

/** 玻璃风格页面顶栏。 */
@Composable
fun ScreenTitle(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            LText(title, 30, FontWeight.Bold)
            if (!subtitle.isNullOrBlank()) {
                Gap(2.dp)
                LText(subtitle, 13, color = LT.c.inkSoft)
            }
        }
        trailing?.invoke()
    }
}

/** 圆形毛玻璃小按钮（返回、翻月等）。 */
@Composable
fun GlassCircleButton(
    icon: AppIcon,
    tint: Color = LT.c.ink,
    size: Dp = 42.dp,
    onClick: () -> Unit,
) {
    val c = LT.c
    Box(
        Modifier
            .size(size)
            .pressable(onClick)
            .clip(CircleShape)
            .background(c.glassSurface, CircleShape)
            .border(1.dp, Brush.linearGradient(listOf(c.glassBorderTop, c.glassBorderBottom)), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        VectorIcon(icon = icon, tint = tint, size = 20.dp)
    }
}

/** 毛玻璃底部弹层：独立 Dialog 窗口（始终位于悬浮导航栏上方 + 原生支持返回键关闭）。 */
@Composable
fun PaperOverlay(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = LT.c
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val sheetShape: Shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    val sheetBg = if (c.dark) Color(0xEE0D1726) else Color(0xF5FFFFFF)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180)),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(c.scrim)
                        .pointerInput(onDismiss) { detectTapGestures { onDismiss() } },
                )
            }

            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically(
                    initialOffsetY = { it / 2 },
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 320f),
                ) + fadeIn(tween(200)),
                exit = slideOutVertically(targetOffsetY = { it / 2 }, animationSpec = tween(180)) + fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(sheetShape)
                        .background(sheetBg, sheetShape)
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(listOf(c.glassBorderTop, Color.Transparent)),
                            shape = sheetShape,
                        )
                        .pointerInput(Unit) { detectTapGestures { /* consume */ } }
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(c.inkSoft.copy(alpha = 0.35f)),
                    )
                    Gap(14.dp)
                    content()
                    Gap(6.dp)
                }
            }
        }
    }
}

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun noRipple() = remember { MutableInteractionSource() }
