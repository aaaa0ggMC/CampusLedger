package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.core.*
import com.aaaa0ggmc.campusledger.ui.*
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** 流水：大气简洁的月度 KPI + 矢量图标日历/分类统计 + 圆角流水卡片。 */
@Composable
fun LedgerScreen() {
    val c = LT.c
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val ledgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val cats by AppGraph.meta.observeCategories().collectAsState(emptyList())
    val currentLedger = ledgers.firstOrNull { it.id == ledgerId } ?: ledgers.firstOrNull()
    val baseCur = currentLedger?.baseCurrency ?: "CNY"

    var month by remember { mutableStateOf(YearMonth.now(zone)) }
    var selected by remember { mutableStateOf(LocalDate.now(zone)) }
    var showStats by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var deletedId by remember { mutableStateOf<Long?>(null) }

    val first = month.atDay(1)
    val monthStartMillis = first.atStartOfDay(zone).toInstant().toEpochMilli()
    val monthEndMillis = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val summaries by remember(ledgerId, month) {
        AppGraph.entries.observeDaySummaries(ledgerId, first.toEpochDay(), month.atEndOfMonth().toEpochDay())
    }.collectAsState(emptyList())
    val byDay = remember(summaries) { summaries.associateBy { it.epochDay } }

    val monthEntries by remember(ledgerId, month) {
        AppGraph.entries.observeEntries(ledgerId, monthStartMillis, monthEndMillis)
    }.collectAsState(emptyList())

    val dayEntries by remember(ledgerId, selected) {
        AppGraph.entries.observeEntries(
            ledgerId,
            selected.atStartOfDay(zone).toInstant().toEpochMilli(),
            selected.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }.collectAsState(emptyList())

    val monthExpense = summaries.sumOf { it.expenseMinor }
    val monthIncome = summaries.sumOf { it.incomeMinor }
    val monthNet = monthIncome - monthExpense

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 112.dp),
        ) {
            item {
                ScreenTitle(
                    title = "${month.year}年${month.monthValue}月",
                    subtitle = if (ledgers.size <= 1) "${currentLedger?.name ?: "校园"} · $baseCur" else null,
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val modeShape = RoundedCornerShape(50)
                            val modeBg by animateColorAsState(if (showStats) c.vermilion else c.glassSurface, tween(200), label = "modeBg")
                            val modeFg by animateColorAsState(if (showStats) c.onVermilion else c.ink, tween(200), label = "modeFg")
                            Row(
                                Modifier
                                    .pressable { showStats = !showStats }
                                    .clip(modeShape)
                                    .background(modeBg, modeShape)
                                    .border(1.dp, c.glassBorderTop.copy(alpha = 0.65f), modeShape)
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                VectorIcon(
                                    icon = if (showStats) AppIcon.CALENDAR else AppIcon.STATS,
                                    tint = modeFg,
                                    size = 16.dp,
                                )
                                Spacer(Modifier.width(6.dp))
                                LText(if (showStats) "日历" else "统计", 13, FontWeight.SemiBold, modeFg)
                            }
                            GlassCircleButton(AppIcon.CHEVRON_LEFT, size = 40.dp) { month = month.minusMonths(1) }
                            GlassCircleButton(AppIcon.CHEVRON_RIGHT, size = 40.dp) { month = month.plusMonths(1) }
                        }
                    },
                )

                if (ledgers.size > 1) {
                    LazyRow(
                        modifier = Modifier.consumeHorizontalScroll().fillMaxWidth().padding(vertical = 4.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(ledgers, key = { it.id }) { l ->
                            Tag("${l.name} (${l.baseCurrency})", l.id == ledgerId) { AppGraph.selectLedger(l.id) }
                        }
                    }
                    Gap(8.dp)
                }

                AnimatedVisibility(
                    visible = deletedId != null,
                    enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
                ) {
                    deletedId?.let { id ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            corner = 20.dp,
                            strong = true,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LText("已删除", 14, color = c.ink, modifier = Modifier.weight(1f))
                                LText(
                                    "撤销恢复",
                                    14,
                                    FontWeight.Bold,
                                    c.vermilion,
                                    modifier = Modifier.pressable {
                                        scope.launch {
                                            AppGraph.entries.restore(id)
                                            deletedId = null
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // 月度 KPI + 日历/统计 + 当日明细：切换账本（校园 ↔ 旅行）时整块卷轴平滑滑动
                val ledgerIndex = ledgers.indexOfFirst { it.id == ledgerId }.coerceAtLeast(0)
                AnimatedContent(
                    targetState = ledgerIndex,
                    transitionSpec = {
                        val dir = if (targetState >= initialState) 1 else -1
                        slideInHorizontally(spring(dampingRatio = 0.76f, stiffness = 310f)) { it * dir }
                            .togetherWith(
                                slideOutHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { -it * dir },
                            )
                    },
                    label = "ledgerSwitch",
                ) { _ ->
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        corner = 26.dp,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            KpiMetric("支出", symbol(baseCur) + fmtMinor(monthExpense, baseCur), c.vermilion, Modifier.weight(1f))
                            Box(Modifier.width(0.8.dp).height(38.dp).background(c.rule))
                            KpiMetric("收入", symbol(baseCur) + fmtMinor(monthIncome, baseCur), c.income, Modifier.weight(1f).padding(start = 14.dp))
                            Box(Modifier.width(0.8.dp).height(38.dp).background(c.rule))
                            val sign = if (monthNet < 0) "-" else ""
                            KpiMetric(
                                "结余",
                                sign + symbol(baseCur) + fmtMinor(kotlin.math.abs(monthNet), baseCur),
                                if (monthNet < 0) c.ink else c.income,
                                Modifier.weight(1f).padding(start = 14.dp),
                            )
                        }
                    }
                }
                Gap(14.dp)
            }

            item {
                val ledgerIndex = ledgers.indexOfFirst { it.id == ledgerId }.coerceAtLeast(0)
                AnimatedContent(
                    targetState = Triple(ledgerIndex, showStats, month),
                    transitionSpec = {
                        val dir = when {
                            targetState.first != initialState.first -> if (targetState.first > initialState.first) 1 else -1
                            targetState.second != initialState.second -> if (targetState.second) 1 else -1
                            else -> if (targetState.third >= initialState.third) 1 else -1
                        }
                        slideInHorizontally(spring(dampingRatio = 0.76f, stiffness = 310f)) { it * dir }
                            .togetherWith(
                                slideOutHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { -it * dir },
                            )
                    },
                    label = "ledgerBody",
                ) { (_, statsMode, m) ->
                    if (statsMode) {
                        MonthCategoryStats(monthEntries, cats, baseCur)
                    } else {
                        val mFirst = m.atDay(1)
                        val mLead = mFirst.dayOfWeek.value - 1
                        val mRows = (mLead + m.lengthOfMonth() + 6) / 7
                        val today = LocalDate.now(zone)
                        Column {
                            GlassCard(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                corner = 26.dp,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
                            ) {
                                Row(Modifier.fillMaxWidth()) {
                                    listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                            LText(it, 13, FontWeight.Medium, color = c.inkSoft)
                                        }
                                    }
                                }
                                Gap(10.dp)
                                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    for (r in 0 until mRows) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            for (col in 0 until 7) {
                                                val dayNum = r * 7 + col - mLead + 1
                                                Box(Modifier.weight(1f).height(64.dp)) {
                                                    if (dayNum in 1..m.lengthOfMonth()) {
                                                        val date = m.atDay(dayNum)
                                                        DayCell(
                                                            date = date,
                                                            s = byDay[date.toEpochDay()],
                                                            baseCur = baseCur,
                                                            selected = date == selected,
                                                            today = date == today,
                                                        ) { selected = date }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Gap(18.dp)
                            AnimatedContent(
                                targetState = Pair(ledgerIndex, selected),
                                transitionSpec = {
                                    val dir = when {
                                        targetState.first != initialState.first -> if (targetState.first > initialState.first) 1 else -1
                                        else -> if (targetState.second >= initialState.second) 1 else -1
                                    }
                                    slideInHorizontally(spring(dampingRatio = 0.76f, stiffness = 330f)) { it / 2 * dir } + fadeIn(tween(180)) togetherWith
                                        (slideOutHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { -it / 2 * dir } + fadeOut(tween(140)))
                                },
                                label = "dayEntriesSwitch",
                            ) { (_, selDate) ->
                                Column {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        LText("${selDate.monthValue}月${selDate.dayOfMonth}日", 19, FontWeight.Bold, modifier = Modifier.weight(1f))
                                        val badgeShape = RoundedCornerShape(50)
                                        Box(
                                            Modifier
                                                .clip(badgeShape)
                                                .background(c.glassSurfaceSoft, badgeShape)
                                                .padding(horizontal = 12.dp, vertical = 5.dp),
                                        ) {
                                            LText("${dayEntries.size} 笔", 13, FontWeight.Medium, color = c.inkSoft)
                                        }
                                    }
                                    Gap(8.dp)
                                    if (dayEntries.isEmpty()) {
                                        GlassCard(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                            corner = 22.dp,
                                            soft = true,
                                            contentPadding = PaddingValues(vertical = 26.dp, horizontal = 20.dp),
                                        ) {
                                            LText(
                                                "当日无记录",
                                                15,
                                                color = c.inkSoft,
                                                modifier = Modifier.align(Alignment.CenterHorizontally),
                                            )
                                        }
                                    } else {
                                        dayEntries.forEach { e ->
                                            EntryRow(e, cats.firstOrNull { it.id == e.categoryId }) { editing = e }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        editing?.let { entry ->
            EntryEditOverlay(
                entry = entry,
                cats = cats,
                onDismiss = { editing = null },
                onSave = { updated ->
                    scope.launch {
                        AppGraph.entries.update(updated)
                        editing = null
                    }
                },
                onDelete = {
                    scope.launch {
                        AppGraph.entries.softDelete(entry.id)
                        deletedId = entry.id
                        editing = null
                    }
                },
            )
        }
    }
}

@Composable
private fun KpiMetric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    val fontSize = when {
        value.length <= 8 -> 20
        value.length <= 10 -> 17
        value.length <= 12 -> 15
        else -> 13
    }
    Column(modifier) {
        LText(label, 12, FontWeight.Medium, color = LT.c.inkSoft, maxLines = 1)
        Gap(5.dp)
        LText(value, fontSize, FontWeight.Bold, color = color, maxLines = 1)
    }
}

@Composable
private fun MonthCategoryStats(entries: List<Entry>, cats: List<Category>, baseCur: String) {
    val c = LT.c
    val expenses = entries.filter { it.kind == EntryKind.EXPENSE }
    val total = expenses.sumOf { it.base.minor }.coerceAtLeast(1L)
    val grouped = expenses.groupBy { it.categoryId }
        .map { (catId, list) -> Triple(cats.firstOrNull { it.id == catId }, list.sumOf { it.base.minor }, list.size) }
        .sortedByDescending { it.second }

    var animateIn by remember { mutableStateOf(false) }
    LaunchedEffect(grouped) { animateIn = true }

    GlassCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        corner = 26.dp,
        contentPadding = PaddingValues(20.dp),
    ) {
        LText("支出分类", 20, FontWeight.Bold)
        Gap(16.dp)
        if (grouped.isEmpty()) {
            LText("本月暂无支出", 16, color = c.inkSoft)
        } else {
            grouped.forEach { (cat, sum, cnt) ->
                val vis = categoryVisual(cat)
                val barTint = vis.tint(c.dark)
                val targetRatio = (sum.toFloat() / total.toFloat()).coerceIn(0.04f, 1f)
                val ratio by animateFloatAsState(
                    targetValue = if (animateIn) targetRatio else 0f,
                    animationSpec = tween(550, easing = FastOutSlowInEasing),
                    label = "statBar",
                )
                val pct = ((sum.toDouble() / total.toDouble()) * 100).toInt()
                Column(Modifier.padding(vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // 卡片内部直接渲染大号纯矢量图标，不再套额外底框/边框
                        VectorIcon(icon = vis.icon, tint = barTint, size = 28.dp, strokeWidth = 2.25.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            LText(cat?.name ?: "未分类", 17, FontWeight.Bold, maxLines = 1)
                            Gap(2.dp)
                            LText("$pct% · ${cnt} 笔", 13, FontWeight.Medium, color = c.inkSoft)
                        }
                        Spacer(Modifier.width(10.dp))
                        LText(
                            "${symbol(baseCur)}${fmtMinor(sum, baseCur)}",
                            18,
                            FontWeight.Bold,
                            color = c.ink,
                            mono = true,
                        )
                    }
                    Gap(10.dp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(c.glassSurfaceSoft),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(ratio)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(Brush.horizontalGradient(listOf(barTint, barTint.copy(alpha = 0.70f)))),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    s: DaySummary?,
    baseCur: String,
    selected: Boolean,
    today: Boolean,
    onClick: () -> Unit,
) {
    val c = LT.c
    val shape = RoundedCornerShape(15.dp)
    val bg by animateColorAsState(
        targetValue = when {
            selected -> c.vermilionSoft
            today -> c.glassSurfaceSoft
            else -> Color.Transparent
        },
        animationSpec = tween(200),
        label = "dayBg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            selected -> c.vermilion
            today -> c.glassBorderTop
            else -> Color.Transparent
        },
        animationSpec = tween(200),
        label = "dayBorder",
    )

    if (s == null) {
        // 无流水的日期：放大日号居中作为视觉主导，画面更均衡舒展
        Box(
            Modifier
                .fillMaxSize()
                .pressable(onClick)
                .clip(shape)
                .background(bg, shape)
                .border(if (selected) 1.4.dp else 0.9.dp, borderColor, shape),
            contentAlignment = Alignment.Center,
        ) {
            LText(
                text = "${date.dayOfMonth}",
                size = 17,
                weight = if (today || selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (today || selected) c.vermilion else c.inkSoft.copy(alpha = 0.80f),
            )
        }
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .pressable(onClick)
                .clip(shape)
                .background(bg, shape)
                .border(if (selected) 1.4.dp else 0.9.dp, borderColor, shape)
                .padding(top = 5.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            LText(
                text = "${date.dayOfMonth}",
                size = 12,
                weight = if (today || selected) FontWeight.Bold else FontWeight.Medium,
                color = if (today || selected) c.vermilion else c.inkSoft,
                mono = true,
            )
            if (s.expenseMinor > 0) {
                val vis = categoryVisual(s.topCategory)
                VectorIcon(icon = vis.icon, tint = vis.tint(c.dark), size = 21.dp, strokeWidth = 2.15.dp)
                LText(fmtShort(s.expenseMinor, baseCur), 10, FontWeight.SemiBold, color = c.ink, mono = true, maxLines = 1)
            } else {
                VectorIcon(icon = AppIcon.PLUS, tint = c.income, size = 18.dp, strokeWidth = 2.2.dp)
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

private fun sourceTag(s: EntrySource): String? = when (s) {
    EntrySource.MANUAL -> null
    EntrySource.SUBSCRIPTION -> "订阅"
    EntrySource.HUST -> "校园卡"
    EntrySource.ALIPAY -> "支付宝"
    EntrySource.WECHAT -> "微信"
    EntrySource.NOTIFICATION -> "通知"
    EntrySource.AGENT -> "Agent"
}

@Composable
fun EntryRow(e: Entry, cat: Category?, onClick: () -> Unit = {}) {
    val c = LT.c
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .pressable(onClick),
        corner = 20.dp,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryBadge(cat = cat, size = 48.dp, iconSize = 27.dp, corner = 16.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                LText(e.merchant.ifEmpty { cat?.name ?: "" }, 16, FontWeight.SemiBold, maxLines = 1)
                Gap(3.dp)
                val sub = listOfNotNull(
                    fmtTime(e.epochMillis),
                    cat?.name,
                    sourceTag(e.source),
                    e.note.ifEmpty { null },
                ).joinToString(" · ")
                LText(sub, 13, color = c.inkSoft, maxLines = 1)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                val sign = if (e.kind == EntryKind.INCOME) "+" else "-"
                LText(
                    sign + fmt(e.original),
                    18,
                    FontWeight.Bold,
                    if (e.kind == EntryKind.INCOME) c.income else c.ink,
                    mono = true,
                )
                if (e.original.currency != e.base.currency) {
                    LText("≈" + fmt(e.base), 12, color = c.inkSoft, mono = true)
                }
            }
        }
    }
}

@Composable
private fun EntryEditOverlay(
    entry: Entry,
    cats: List<Category>,
    onDismiss: () -> Unit,
    onSave: (Entry) -> Unit,
    onDelete: () -> Unit,
) {
    var merchant by remember(entry) { mutableStateOf(entry.merchant) }
    var note by remember(entry) { mutableStateOf(entry.note) }
    var catId by remember(entry) { mutableStateOf(entry.categoryId) }
    val validCats = cats.filter { it.kind == entry.kind }

    PaperOverlay(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LText("编辑流水", 19, FontWeight.Bold, modifier = Modifier.weight(1f))
            LText(fmt(entry.original), 17, FontWeight.Bold, mono = true)
        }
        Gap(14.dp)
        LInput(merchant, { merchant = it }, "商家")
        Gap(10.dp)
        LInput(note, { note = it }, "备注")
        Gap(12.dp)
        Row(Modifier.consumeHorizontalScroll().horizontalScroll(rememberScrollState())) {
            validCats.forEach { cat ->
                Tag(cat.name, cat.id == catId) { catId = cat.id }
                Spacer(Modifier.width(8.dp))
            }
        }
        Gap(18.dp)
        Row {
            Stamp("删除", filled = false, onClick = onDelete)
            Spacer(Modifier.weight(1f))
            Stamp("保存") {
                onSave(entry.copy(merchant = merchant.trim(), note = note.trim(), categoryId = catId))
            }
        }
    }
}
