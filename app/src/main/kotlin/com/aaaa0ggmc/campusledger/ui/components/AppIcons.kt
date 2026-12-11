package com.aaaa0ggmc.campusledger.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.core.Category
import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.ui.theme.LT

/** 统一风格轻量矢量图标集（圆角笔触，纯 Compose Canvas，彻底替代 Emoji 与纯文字占位）。 */
enum class AppIcon {
    // 导航与功能图标
    LEDGER,
    ENTRY,
    ME,
    IMPORT,
    CALENDAR,
    STATS,
    CHEVRON_LEFT,
    CHEVRON_RIGHT,
    BACK,
    BACKSPACE,
    NOTE,
    REPEAT,
    WALLET,
    GLOBE,
    SHIELD,
    PALETTE,
    PLUS,
    CHECK,
    BELL,
    SCHOOL,
    FILE_CSV,
    FILE_SHEET,

    // 记账分类专属矢量图标
    CAT_DINING,
    CAT_TRANSPORT,
    CAT_SHOPPING,
    CAT_STUDY,
    CAT_ENTERTAINMENT,
    CAT_HOUSING,
    CAT_MEDICAL,
    CAT_OTHER,
    CAT_BRIEFCASE,
    CAT_SPARKLE,
}

data class CategoryVisual(val icon: AppIcon, val lightTint: Color, val darkTint: Color) {
    fun tint(dark: Boolean): Color = if (dark) darkTint else lightTint
}

/** 将分类名（含默认与自定义分类）统一映射为协调的现代矢量图标与柔和色调。 */
fun categoryVisual(cat: Category?): CategoryVisual {
    val name = cat?.name.orEmpty()
    return when {
        "餐饮" in name || "美食" in name || "外卖" in name -> CategoryVisual(
            AppIcon.CAT_DINING, Color(0xFFD9533F), Color(0xFFFF8672),
        )
        "交通" in name || "出行" in name -> CategoryVisual(
            AppIcon.CAT_TRANSPORT, Color(0xFF2D7DD2), Color(0xFF6AB0FF),
        )
        "购物" in name || "百货" in name || "超市" in name -> CategoryVisual(
            AppIcon.CAT_SHOPPING, Color(0xFFD64B80), Color(0xFFFF7EB0),
        )
        "学习" in name || "教育" in name || "图书" in name -> CategoryVisual(
            AppIcon.CAT_STUDY, Color(0xFF5465D6), Color(0xFF8C9BFF),
        )
        "娱乐" in name || "游戏" in name || "影音" in name -> CategoryVisual(
            AppIcon.CAT_ENTERTAINMENT, Color(0xFF8152D8), Color(0xFFB58CFF),
        )
        "住宿" in name || "房租" in name || "水电" in name -> CategoryVisual(
            AppIcon.CAT_HOUSING, Color(0xFF1A8F7D), Color(0xFF4ED4BE),
        )
        "医疗" in name || "健康" in name -> CategoryVisual(
            AppIcon.CAT_MEDICAL, Color(0xFFD84552), Color(0xFFFF7683),
        )
        "订阅" in name -> CategoryVisual(
            AppIcon.REPEAT, Color(0xFFCC851E), Color(0xFFF3B958),
        )
        "生活费" in name || "工资" in name -> CategoryVisual(
            AppIcon.WALLET, Color(0xFF1D8A62), Color(0xFF4ED1A1),
        )
        "奖助" in name || "奖学" in name -> CategoryVisual(
            AppIcon.SCHOOL, Color(0xFFC98B24), Color(0xFFF4C56A),
        )
        "兼职" in name || "实习" in name -> CategoryVisual(
            AppIcon.CAT_BRIEFCASE, Color(0xFF3373C4), Color(0xFF74AEFF),
        )
        cat?.kind == EntryKind.INCOME -> CategoryVisual(
            AppIcon.CAT_SPARKLE, Color(0xFF1E937B), Color(0xFF56DFC2),
        )
        else -> CategoryVisual(
            AppIcon.CAT_OTHER, Color(0xFF5A6D80), Color(0xFF9EB4CA),
        )
    }
}

/** 极简现代矢量品牌徽标：与全站圆角笔触毛玻璃风格完全统一（无厚重 3D 拟物感）。 */
@Composable
fun BrandLogo(
    size: Dp = 56.dp,
    corner: Dp = 18.dp,
    modifier: Modifier = Modifier,
) {
    val c = LT.c
    val shape = RoundedCornerShape(corner)
    val grad = if (c.dark) {
        listOf(Color(0xFFFF836B), Color(0xFFD9533F))
    } else {
        listOf(Color(0xFFEA6A52), Color(0xFFD44A36))
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Brush.linearGradient(grad), shape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val sw = w * 0.055f
            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

            // 后层半透明磨砂账页
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset(w * 0.28f, h * 0.27f),
                size = Size(w * 0.48f, h * 0.52f),
                cornerRadius = CornerRadius(w * 0.11f, w * 0.11f),
            )
            // 前层主账页轮廓
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(w * 0.22f, h * 0.21f),
                size = Size(w * 0.48f, h * 0.52f),
                cornerRadius = CornerRadius(w * 0.11f, w * 0.11f),
                style = stroke,
            )
            // 右上角极简书签缺口
            val ribbon = Path().apply {
                moveTo(w * 0.53f, h * 0.21f)
                lineTo(w * 0.63f, h * 0.21f)
                lineTo(w * 0.63f, h * 0.40f)
                lineTo(w * 0.58f, h * 0.35f)
                lineTo(w * 0.53f, h * 0.40f)
                close()
            }
            drawPath(ribbon, Color.White)
            // 两条简洁账目线条
            drawLine(
                Color.White,
                Offset(w * 0.33f, h * 0.50f),
                Offset(w * 0.57f, h * 0.50f),
                sw * 0.92f,
                StrokeCap.Round,
            )
            drawLine(
                Color.White.copy(alpha = 0.85f),
                Offset(w * 0.33f, h * 0.61f),
                Offset(w * 0.48f, h * 0.61f),
                sw * 0.92f,
                StrokeCap.Round,
            )
        }
    }
}

/** 统一分类柔和底晕图标（去掉多余小边框，让矢量图标更大更通透）。 */
@Composable
fun CategoryBadge(
    cat: Category?,
    size: Dp = 46.dp,
    iconSize: Dp = 26.dp,
    corner: Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    val c = LT.c
    val vis = categoryVisual(cat)
    val tint = vis.tint(c.dark)
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tint.copy(alpha = if (c.dark) 0.16f else 0.10f), shape),
        contentAlignment = Alignment.Center,
    ) {
        VectorIcon(icon = vis.icon, tint = tint, size = iconSize, strokeWidth = 2.15.dp)
    }
}

@Composable
fun VectorIcon(
    icon: AppIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    strokeWidth: Dp = 2.0.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = strokeWidth.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (icon) {
            AppIcon.LEDGER -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.14f),
                    size = Size(w * 0.68f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.34f, h * 0.38f), Offset(w * 0.66f, h * 0.38f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.56f), Offset(w * 0.66f, h * 0.56f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.72f), Offset(w * 0.52f, h * 0.72f), sw, StrokeCap.Round)
            }

            AppIcon.ENTRY -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.14f),
                    size = Size(w * 0.72f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.32f), Offset(w * 0.50f, h * 0.68f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.32f, h * 0.50f), Offset(w * 0.68f, h * 0.50f), sw, StrokeCap.Round)
            }

            AppIcon.ME -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.17f,
                    center = Offset(w * 0.50f, h * 0.33f),
                    style = stroke,
                )
                val p = Path().apply {
                    moveTo(w * 0.20f, h * 0.82f)
                    cubicTo(w * 0.20f, h * 0.60f, w * 0.80f, h * 0.60f, w * 0.80f, h * 0.82f)
                }
                drawPath(p, tint, style = stroke)
            }

            AppIcon.IMPORT -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.62f), sw, StrokeCap.Round)
                val arrow = Path().apply {
                    moveTo(w * 0.32f, h * 0.45f)
                    lineTo(w * 0.50f, h * 0.63f)
                    lineTo(w * 0.68f, h * 0.45f)
                }
                drawPath(arrow, tint, style = stroke)
                val tray = Path().apply {
                    moveTo(w * 0.18f, h * 0.64f)
                    lineTo(w * 0.18f, h * 0.76f)
                    quadraticTo(w * 0.18f, h * 0.84f, w * 0.28f, h * 0.84f)
                    lineTo(w * 0.72f, h * 0.84f)
                    quadraticTo(w * 0.82f, h * 0.84f, w * 0.82f, h * 0.76f)
                    lineTo(w * 0.82f, h * 0.64f)
                }
                drawPath(tray, tint, style = stroke)
            }

            AppIcon.CALENDAR -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.22f),
                    size = Size(w * 0.72f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.14f), Offset(w * 0.34f, h * 0.28f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.66f, h * 0.14f), Offset(w * 0.66f, h * 0.28f), sw, StrokeCap.Round)
            }

            AppIcon.STATS -> {
                drawLine(tint, Offset(w * 0.24f, h * 0.78f), Offset(w * 0.24f, h * 0.50f), sw * 1.15f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.78f), Offset(w * 0.50f, h * 0.24f), sw * 1.15f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.76f, h * 0.78f), Offset(w * 0.76f, h * 0.38f), sw * 1.15f, StrokeCap.Round)
            }

            AppIcon.CHEVRON_LEFT -> {
                val p = Path().apply {
                    moveTo(w * 0.62f, h * 0.22f)
                    lineTo(w * 0.34f, h * 0.50f)
                    lineTo(w * 0.62f, h * 0.78f)
                }
                drawPath(p, tint, style = stroke)
            }

            AppIcon.CHEVRON_RIGHT -> {
                val p = Path().apply {
                    moveTo(w * 0.38f, h * 0.22f)
                    lineTo(w * 0.66f, h * 0.50f)
                    lineTo(w * 0.38f, h * 0.78f)
                }
                drawPath(p, tint, style = stroke)
            }

            AppIcon.BACK -> {
                drawLine(tint, Offset(w * 0.78f, h * 0.50f), Offset(w * 0.24f, h * 0.50f), sw, StrokeCap.Round)
                val p = Path().apply {
                    moveTo(w * 0.46f, h * 0.26f)
                    lineTo(w * 0.22f, h * 0.50f)
                    lineTo(w * 0.46f, h * 0.74f)
                }
                drawPath(p, tint, style = stroke)
            }

            AppIcon.BACKSPACE -> {
                val p = Path().apply {
                    moveTo(w * 0.32f, h * 0.24f)
                    lineTo(w * 0.84f, h * 0.24f)
                    lineTo(w * 0.84f, h * 0.76f)
                    lineTo(w * 0.32f, h * 0.76f)
                    lineTo(w * 0.14f, h * 0.50f)
                    close()
                }
                drawPath(p, tint, style = stroke)
                drawLine(tint, Offset(w * 0.48f, h * 0.40f), Offset(w * 0.68f, h * 0.60f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.68f, h * 0.40f), Offset(w * 0.48f, h * 0.60f), sw, StrokeCap.Round)
            }

            AppIcon.NOTE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.18f, h * 0.16f),
                    size = Size(w * 0.64f, h * 0.68f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.34f, h * 0.40f), Offset(w * 0.66f, h * 0.40f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.60f), Offset(w * 0.56f, h * 0.60f), sw, StrokeCap.Round)
            }

            AppIcon.REPEAT -> {
                val p1 = Path().apply {
                    moveTo(w * 0.20f, h * 0.44f)
                    lineTo(w * 0.20f, h * 0.34f)
                    quadraticTo(w * 0.20f, h * 0.24f, w * 0.32f, h * 0.24f)
                    lineTo(w * 0.76f, h * 0.24f)
                }
                drawPath(p1, tint, style = stroke)
                val a1 = Path().apply {
                    moveTo(w * 0.64f, h * 0.14f)
                    lineTo(w * 0.78f, h * 0.24f)
                    lineTo(w * 0.64f, h * 0.34f)
                }
                drawPath(a1, tint, style = stroke)
                val p2 = Path().apply {
                    moveTo(w * 0.80f, h * 0.56f)
                    lineTo(w * 0.80f, h * 0.66f)
                    quadraticTo(w * 0.80f, h * 0.76f, w * 0.68f, h * 0.76f)
                    lineTo(w * 0.24f, h * 0.76f)
                }
                drawPath(p2, tint, style = stroke)
                val a2 = Path().apply {
                    moveTo(w * 0.36f, h * 0.66f)
                    lineTo(w * 0.22f, h * 0.76f)
                    lineTo(w * 0.36f, h * 0.86f)
                }
                drawPath(a2, tint, style = stroke)
            }

            AppIcon.WALLET -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.22f),
                    size = Size(w * 0.72f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.58f, h * 0.42f),
                    size = Size(w * 0.28f, h * 0.18f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                    style = stroke,
                )
            }

            AppIcon.GLOBE -> {
                drawCircle(tint, radius = w * 0.36f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawLine(tint, Offset(w * 0.15f, h * 0.50f), Offset(w * 0.85f, h * 0.50f), sw, StrokeCap.Round)
                drawOval(
                    color = tint,
                    topLeft = Offset(w * 0.34f, h * 0.14f),
                    size = Size(w * 0.32f, h * 0.72f),
                    style = stroke,
                )
            }

            AppIcon.SHIELD -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.12f)
                    lineTo(w * 0.80f, h * 0.24f)
                    lineTo(w * 0.80f, h * 0.50f)
                    cubicTo(w * 0.80f, h * 0.70f, w * 0.64f, h * 0.82f, w * 0.50f, h * 0.88f)
                    cubicTo(w * 0.36f, h * 0.82f, w * 0.20f, h * 0.70f, w * 0.20f, h * 0.50f)
                    lineTo(w * 0.20f, h * 0.24f)
                    close()
                }
                drawPath(p, tint, style = stroke)
            }

            AppIcon.PALETTE -> {
                drawCircle(tint, radius = w * 0.35f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.38f, h * 0.39f))
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.56f, h * 0.34f))
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.64f, h * 0.50f))
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.42f, h * 0.60f))
            }

            AppIcon.PLUS -> {
                drawLine(tint, Offset(w * 0.50f, h * 0.22f), Offset(w * 0.50f, h * 0.78f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.22f, h * 0.50f), Offset(w * 0.78f, h * 0.50f), sw, StrokeCap.Round)
            }

            AppIcon.CHECK -> {
                val p = Path().apply {
                    moveTo(w * 0.20f, h * 0.52f)
                    lineTo(w * 0.42f, h * 0.74f)
                    lineTo(w * 0.82f, h * 0.30f)
                }
                drawPath(p, tint, style = stroke)
            }

            AppIcon.BELL -> {
                val p = Path().apply {
                    moveTo(w * 0.24f, h * 0.68f)
                    lineTo(w * 0.76f, h * 0.68f)
                    lineTo(w * 0.70f, h * 0.44f)
                    cubicTo(w * 0.70f, h * 0.24f, w * 0.30f, h * 0.24f, w * 0.30f, h * 0.44f)
                    close()
                }
                drawPath(p, tint, style = stroke)
                drawLine(tint, Offset(w * 0.42f, h * 0.80f), Offset(w * 0.58f, h * 0.80f), sw, StrokeCap.Round)
            }

            AppIcon.SCHOOL -> {
                val roof = Path().apply {
                    moveTo(w * 0.14f, h * 0.38f)
                    lineTo(w * 0.50f, h * 0.20f)
                    lineTo(w * 0.86f, h * 0.38f)
                    lineTo(w * 0.50f, h * 0.56f)
                    close()
                }
                drawPath(roof, tint, style = stroke)
                val body = Path().apply {
                    moveTo(w * 0.28f, h * 0.48f)
                    lineTo(w * 0.28f, h * 0.72f)
                    quadraticTo(w * 0.50f, h * 0.84f, w * 0.72f, h * 0.72f)
                    lineTo(w * 0.72f, h * 0.48f)
                }
                drawPath(body, tint, style = stroke)
            }

            AppIcon.FILE_CSV -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.20f, h * 0.14f),
                    size = Size(w * 0.60f, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.34f, h * 0.40f), Offset(w * 0.66f, h * 0.40f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.56f), Offset(w * 0.66f, h * 0.56f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.70f), Offset(w * 0.52f, h * 0.70f), sw, StrokeCap.Round)
            }

            AppIcon.FILE_SHEET -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.18f),
                    size = Size(w * 0.68f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.16f, h * 0.42f), Offset(w * 0.84f, h * 0.42f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.62f), Offset(w * 0.84f, h * 0.62f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.46f, h * 0.42f), Offset(w * 0.46f, h * 0.82f), sw, StrokeCap.Round)
            }

            // ---- 分类专属矢量图标 ----
            AppIcon.CAT_DINING -> {
                // 极简餐碗与热气
                val bowl = Path().apply {
                    moveTo(w * 0.16f, h * 0.48f)
                    lineTo(w * 0.84f, h * 0.48f)
                    cubicTo(w * 0.82f, h * 0.78f, w * 0.66f, h * 0.84f, w * 0.50f, h * 0.84f)
                    cubicTo(w * 0.34f, h * 0.84f, w * 0.18f, h * 0.78f, w * 0.16f, h * 0.48f)
                    close()
                }
                drawPath(bowl, tint, style = stroke)
                // 两条轻盈热气弧线
                drawLine(tint, Offset(w * 0.38f, h * 0.22f), Offset(w * 0.38f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.54f, h * 0.17f), Offset(w * 0.54f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.68f, h * 0.24f), Offset(w * 0.68f, h * 0.36f), sw, StrokeCap.Round)
            }

            AppIcon.CAT_TRANSPORT -> {
                // 极简公交/地铁车头
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.20f, h * 0.16f),
                    size = Size(w * 0.60f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.20f, h * 0.48f), Offset(w * 0.80f, h * 0.48f), sw, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.34f, h * 0.62f))
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.66f, h * 0.62f))
                drawLine(tint, Offset(w * 0.30f, h * 0.74f), Offset(w * 0.30f, h * 0.85f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.70f, h * 0.74f), Offset(w * 0.70f, h * 0.85f), sw, StrokeCap.Round)
            }

            AppIcon.CAT_SHOPPING -> {
                // 极简购物袋
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.18f, h * 0.34f),
                    size = Size(w * 0.64f, h * 0.52f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                val handle = Path().apply {
                    moveTo(w * 0.35f, h * 0.34f)
                    cubicTo(w * 0.35f, h * 0.14f, w * 0.65f, h * 0.14f, w * 0.65f, h * 0.34f)
                }
                drawPath(handle, tint, style = stroke)
            }

            AppIcon.CAT_STUDY -> {
                // 极简翻开的书本
                val leftPage = Path().apply {
                    moveTo(w * 0.50f, h * 0.28f)
                    quadraticTo(w * 0.32f, h * 0.20f, w * 0.16f, h * 0.26f)
                    lineTo(w * 0.16f, h * 0.76f)
                    quadraticTo(w * 0.32f, h * 0.70f, w * 0.50f, h * 0.78f)
                }
                val rightPage = Path().apply {
                    moveTo(w * 0.50f, h * 0.28f)
                    quadraticTo(w * 0.68f, h * 0.20f, w * 0.84f, h * 0.26f)
                    lineTo(w * 0.84f, h * 0.76f)
                    quadraticTo(w * 0.68f, h * 0.70f, w * 0.50f, h * 0.78f)
                }
                drawPath(leftPage, tint, style = stroke)
                drawPath(rightPage, tint, style = stroke)
                drawLine(tint, Offset(w * 0.50f, h * 0.28f), Offset(w * 0.50f, h * 0.78f), sw, StrokeCap.Round)
            }

            AppIcon.CAT_ENTERTAINMENT -> {
                // 极简游戏手柄
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.28f),
                    size = Size(w * 0.72f, h * 0.44f),
                    cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.34f, h * 0.42f), Offset(w * 0.34f, h * 0.58f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.26f, h * 0.50f), Offset(w * 0.42f, h * 0.50f), sw, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.63f, h * 0.45f))
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.72f, h * 0.55f))
            }

            AppIcon.CAT_HOUSING -> {
                // 极简小屋
                val roof = Path().apply {
                    moveTo(w * 0.14f, h * 0.48f)
                    lineTo(w * 0.50f, h * 0.18f)
                    lineTo(w * 0.86f, h * 0.48f)
                }
                drawPath(roof, tint, style = stroke)
                val walls = Path().apply {
                    moveTo(w * 0.24f, h * 0.44f)
                    lineTo(w * 0.24f, h * 0.82f)
                    lineTo(w * 0.76f, h * 0.82f)
                    lineTo(w * 0.76f, h * 0.44f)
                }
                drawPath(walls, tint, style = stroke)
                drawLine(tint, Offset(w * 0.43f, h * 0.82f), Offset(w * 0.43f, h * 0.60f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.57f, h * 0.82f), Offset(w * 0.57f, h * 0.60f), sw, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.43f, h * 0.60f), Offset(w * 0.57f, h * 0.60f), sw, StrokeCap.Round)
            }

            AppIcon.CAT_MEDICAL -> {
                // 极简医疗十字圆角盾
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.16f, h * 0.18f),
                    size = Size(w * 0.68f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
                    style = stroke,
                )
                drawLine(tint, Offset(w * 0.50f, h * 0.34f), Offset(w * 0.50f, h * 0.66f), sw * 1.1f, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.50f), Offset(w * 0.66f, h * 0.50f), sw * 1.1f, StrokeCap.Round)
            }

            AppIcon.CAT_BRIEFCASE -> {
                // 极简公文包
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.32f),
                    size = Size(w * 0.72f, h * 0.50f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                val handle = Path().apply {
                    moveTo(w * 0.36f, h * 0.32f)
                    lineTo(w * 0.36f, h * 0.22f)
                    quadraticTo(w * 0.36f, h * 0.18f, w * 0.42f, h * 0.18f)
                    lineTo(w * 0.58f, h * 0.18f)
                    quadraticTo(w * 0.64f, h * 0.18f, w * 0.64f, h * 0.22f)
                    lineTo(w * 0.64f, h * 0.32f)
                }
                drawPath(handle, tint, style = stroke)
                drawLine(tint, Offset(w * 0.14f, h * 0.54f), Offset(w * 0.86f, h * 0.54f), sw, StrokeCap.Round)
            }

            AppIcon.CAT_SPARKLE -> {
                // 极简四角星芒
                val star = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    quadraticTo(w * 0.53f, h * 0.47f, w * 0.86f, h * 0.50f)
                    quadraticTo(w * 0.53f, h * 0.53f, w * 0.50f, h * 0.86f)
                    quadraticTo(w * 0.47f, h * 0.53f, w * 0.14f, h * 0.50f)
                    quadraticTo(w * 0.47f, h * 0.47f, w * 0.50f, h * 0.14f)
                    close()
                }
                drawPath(star, tint, style = stroke)
            }

            AppIcon.CAT_OTHER -> {
                // 极简四宫格圆角点阵
                val r = CornerRadius(w * 0.08f, w * 0.08f)
                val s = Size(w * 0.26f, h * 0.26f)
                drawRoundRect(tint, Offset(w * 0.18f, h * 0.18f), s, r, style = stroke)
                drawRoundRect(tint, Offset(w * 0.56f, h * 0.18f), s, r, style = stroke)
                drawRoundRect(tint, Offset(w * 0.18f, h * 0.56f), s, r, style = stroke)
                drawRoundRect(tint, Offset(w * 0.56f, h * 0.56f), s, r, style = stroke)
            }
        }
    }
}
