package com.aaaa0ggmc.campusledger.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.ui.theme.LT
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 底部五大主入口：流水 / 记一笔 / 订阅 / AI / 我的。 */
enum class Tab(val icon: AppIcon, val label: String) {
    LEDGER(AppIcon.LEDGER, "流水"),
    ENTRY(AppIcon.ENTRY, "记一笔"),
    SUBS(AppIcon.REPEAT, "订阅"),
    AI(AppIcon.CAT_SPARKLE, "AI"),
    ME(AppIcon.ME, "我的"),
}

/**
 * 悬浮真毛玻璃胶囊导航栏：
 * 与 HorizontalPager 卷轴进度 1:1 实时联动，滑动过程中水滴胶囊随速度/位移自然拉伸形变。
 */
@Composable
fun BottomBar(
    current: Tab,
    scrollPosition: Float, // 连续页码位置，例如 0.0f..2.0f
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LT.c
    val contentHaze = LocalContentHaze.current
    val dockShape = RoundedCornerShape(34.dp)
    val pillShape = RoundedCornerShape(28.dp)
    val dockBase = if (c.dark) Color(0xFF0C1626) else Color.White
    val dockGlassMod = if (contentHaze != null) {
        Modifier.hazeEffect(
            state = contentHaze,
            style = HazeStyle(
                backgroundColor = dockBase,
                tint = HazeTint(dockBase.copy(alpha = if (c.dark) 0.68f else 0.74f)),
                blurRadius = 28.dp,
                noiseFactor = 0.05f,
            ),
        )
    } else {
        Modifier.background(c.glassSurfaceStrong, dockShape)
    }

    val shadowColor = if (c.dark) Color.Black.copy(alpha = 0.72f) else Color(0xFF0F1D2C).copy(alpha = 0.28f)
    val bottomFade = if (c.dark) {
        listOf(Color.Transparent, Color(0x99050B14))
    } else {
        listOf(Color.Transparent, Color(0x45122334))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(bottomFade))
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(68.dp)
                .shadow(
                    elevation = 20.dp,
                    shape = dockShape,
                    clip = false,
                    ambientColor = shadowColor,
                    spotColor = shadowColor,
                )
                .clip(dockShape)
                .then(dockGlassMod)
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(listOf(c.glassBorderTop, c.glassBorderBottom)),
                    shape = dockShape,
                )
                .padding(5.dp),
        ) {
            val count = Tab.entries.size
            val slotWidth = maxWidth / count
            val clampedPos = scrollPosition.coerceIn(0f, (count - 1).toFloat())
            // 纯连续水滴形变：完全由卷轴实时位移驱动，彻底避免二次 snapTo 引起的额外回弹
            val frac = abs(clampedPos - kotlin.math.round(clampedPos)) * 2f // 0..1
            val stretchX = 1f + 0.14f * frac
            val squashY = 1f - 0.08f * frac

            Box(
                Modifier
                    .offset(x = slotWidth * clampedPos)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = stretchX
                        scaleY = squashY
                    }
                    .clip(pillShape)
                    .background(c.vermilionSoft, pillShape),
            )

            Row(Modifier.fillMaxSize()) {
                Tab.entries.forEach { t ->
                    val sel = t == current
                    val tint by animateColorAsState(
                        targetValue = if (sel) c.vermilion else c.inkSoft,
                        animationSpec = tween(200),
                        label = "tabTint",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (sel) 1.08f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                        label = "tabScale",
                    )

                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressable { onSelect(t) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        VectorIcon(
                            icon = t.icon,
                            tint = tint,
                            size = 24.dp,
                            strokeWidth = if (sel) 2.3.dp else 1.9.dp,
                            modifier = Modifier.scale(iconScale),
                        )
                        Gap(3.dp)
                        LText(
                            text = t.label,
                            size = 12,
                            weight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}
