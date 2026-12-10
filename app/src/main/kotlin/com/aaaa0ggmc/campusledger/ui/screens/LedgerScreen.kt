package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** 账：日历式总览（每格默认显示当天花费最大的分类图标）+ 月度统计 + 流水编辑/软删恢复。 */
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

    Box(Modifier.fillMaxSize().background(c.paper)) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
            item {
                ScreenTitle(
                    title = "${month.year} 年 ${month.monthValue} 月",
                    subtitle = "${currentLedger?.name ?: "校园"} · $baseCur",
                ) {
                    Tag(if (showStats) "日历" else "统计", showStats) { showStats = !showStats }
                    Spacer(Modifier.width(6.dp))
                    LText("‹", 28, color = c.inkSoft, modifier = Modifier.pressable { month = month.minusMonths(1) }.padding(6.dp))
                    LText("›", 28, color = c.inkSoft, modifier = Modifier.pressable { month = month.plusMonths(1) }.padding(6.dp))
                }

                // 多账本快捷切换（存在 2 个及以上账本时显示）
                if (ledgers.size > 1) {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp).horizontalScroll(rememberScrollState())) {
                        ledgers.forEach { l ->
                            Tag("${l.name}(${l.baseCurrency})", l.id == ledgerId) { AppGraph.selectLedger(l.id) }
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                }

                // 软删除撤回提示
                deletedId?.let { id ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                            .background(c.paperDeep).padding(12.dp, 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LText("已删除一笔流水", 13, color = c.inkSoft, modifier = Modifier.weight(1f))
                        LText(
                            "撤销恢复",
                            13,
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

                // 本月收支结余
                Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Column(Modifier.weight(1f)) {
                        LText("本月支出", 11, color = c.inkSoft)
                        LText(symbol(baseCur) + fmtMinor(monthExpense, baseCur), 22, FontWeight.Bold, c.vermilion, serif = true)
                    }
                    Column(Modifier.weight(1f)) {
                        LText("本月收入", 11, color = c.inkSoft)
                        LText(symbol(baseCur) + fmtMinor(monthIncome, baseCur), 22, FontWeight.Bold, c.income, serif = true)
                    }
                    Column(Modifier.weight(1f)) {
                        LText("本月结余", 11, color = c.inkSoft)
                        val sign = if (monthNet < 0) "-" else ""
                        LText(
                            sign + symbol(baseCur) + fmtMinor(kotlin.math.abs(monthNet), baseCur),
                            22,
                            FontWeight.Bold,
                            if (monthNet < 0) c.ink else c.income,
                            serif = true,
                        )
                    }
                }
                Gap(6.dp)
            }

            if (showStats) {
                item {
                    MonthCategoryStats(monthEntries, cats, baseCur)
                }
            } else {
                item {
                    // 星期头
                    Row(Modifier.padding(horizontal = 12.dp)) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                LText(it, 12, color = c.inkSoft, serif = true)
                            }
                        }
                    }
                    Gap(4.dp)
                    val lead = first.dayOfWeek.value - 1
                    val rows = (lead + month.lengthOfMonth() + 6) / 7
                    val today = LocalDate.now(zone)
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        for (r in 0 until rows) Row {
                            for (col in 0 until 7) {
                                val dayNum = r * 7 + col - lead + 1
                                Box(Modifier.weight(1f).height(62.dp)) {
                                    if (dayNum in 1..month.lengthOfMonth()) {
                                        val date = month.atDay(dayNum)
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
                    Gap(12.dp)
                    Rule(Modifier.padding(horizontal = 20.dp))
                    Row(Modifier.padding(20.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        LText("${selected.monthValue}月${selected.dayOfMonth}日", 18, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
                        LText("${dayEntries.size} 笔", 13, color = c.inkSoft)
                    }
                }

                if (dayEntries.isEmpty()) {
                    item {
                        LText("这一天还没有流水", 14, color = c.inkSoft, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    }
                } else {
                    items(dayEntries, key = { it.id }) { e ->
                        EntryRow(e, cats.firstOrNull { it.id == e.categoryId }) { editing = e }
                    }
                }
            }
            item { Gap(24.dp) }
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
private fun MonthCategoryStats(entries: List<Entry>, cats: List<Category>, baseCur: String) {
    val c = LT.c
    val expenses = entries.filter { it.kind == EntryKind.EXPENSE }
    val total = expenses.sumOf { it.base.minor }.coerceAtLeast(1L)
    val grouped = expenses.groupBy { it.categoryId }
        .map { (catId, list) -> Triple(cats.firstOrNull { it.id == catId }, list.sumOf { it.base.minor }, list.size) }
        .sortedByDescending { it.second }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        LText("分类支出占比", 16, FontWeight.Bold, serif = true)
        Gap(10.dp)
        if (grouped.isEmpty()) {
            LText("本月暂无支出记录", 14, color = c.inkSoft)
        } else {
            grouped.forEach { (cat, sum, cnt) ->
                val ratio = (sum.toFloat() / total.toFloat()).coerceIn(0.02f, 1f)
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LText("${cat?.icon ?: "·"} ${cat?.name ?: "未分类"}", 14, serif = true, modifier = Modifier.weight(1f))
                        LText("${cnt}笔  ${symbol(baseCur)}${fmtMinor(sum, baseCur)}", 13, mono = true)
                    }
                    Gap(4.dp)
                    Box(Modifier.fillMaxWidth().height(6.dp).background(c.paperDeep)) {
                        Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().background(c.vermilion))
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
    Column(
        Modifier
            .fillMaxSize()
            .padding(1.dp)
            .pressable(onClick)
            .then(
                if (selected) Modifier.border(1.5.dp, c.vermilion)
                else if (today) Modifier.border(1.dp, c.rule)
                else Modifier
            )
            .padding(top = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LText("${date.dayOfMonth}", 11, color = if (today) c.vermilion else c.inkSoft, mono = true)
        if (s != null && s.expenseMinor > 0) {
            LText(s.topCategory?.icon ?: "·", 20)
            LText(fmtShort(s.expenseMinor, baseCur), 10, color = c.ink, mono = true)
        } else if (s != null) {
            LText("＋", 18, color = c.income)
        }
    }
}

private fun sourceTag(s: EntrySource): String? = when (s) {
    EntrySource.MANUAL -> null
    EntrySource.SUBSCRIPTION -> "订阅"
    EntrySource.HUST -> "校园"
    EntrySource.ALIPAY -> "支付宝"
    EntrySource.WECHAT -> "微信"
    EntrySource.NOTIFICATION -> "通知"
    EntrySource.AGENT -> "Agent"
}

@Composable
fun EntryRow(e: Entry, cat: Category?, onClick: () -> Unit = {}) {
    val c = LT.c
    Row(
        Modifier.fillMaxWidth().pressable(onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LText(cat?.icon ?: "·", 24)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            LText(e.merchant.ifEmpty { cat?.name ?: "" }, 16, serif = true, maxLines = 1)
            val sub = listOfNotNull(
                fmtTime(e.epochMillis),
                cat?.name,
                sourceTag(e.source),
                e.note.ifEmpty { null },
            ).joinToString(" · ")
            LText(sub, 12, color = c.inkSoft, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            val sign = if (e.kind == EntryKind.INCOME) "+" else "-"
            LText(
                sign + fmt(e.original),
                17,
                FontWeight.Bold,
                if (e.kind == EntryKind.INCOME) c.income else c.ink,
                mono = true,
            )
            if (e.original.currency != e.base.currency) {
                LText("≈" + fmt(e.base), 11, color = c.inkSoft, mono = true)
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
    val c = LT.c
    var merchant by remember(entry) { mutableStateOf(entry.merchant) }
    var note by remember(entry) { mutableStateOf(entry.note) }
    var catId by remember(entry) { mutableStateOf(entry.categoryId) }
    val validCats = cats.filter { it.kind == entry.kind }

    PaperOverlay(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LText("编辑流水 · r${entry.revision}", 18, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
            LText(fmt(entry.original), 16, FontWeight.Bold, mono = true)
        }
        Gap(12.dp)
        LInput(merchant, { merchant = it }, "商家")
        Gap(6.dp)
        LInput(note, { note = it }, "备注")
        Gap(10.dp)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            validCats.forEach { cat ->
                Tag("${cat.icon} ${cat.name}", cat.id == catId) { catId = cat.id }
                Spacer(Modifier.width(6.dp))
            }
        }
        Gap(16.dp)
        Row {
            Stamp("删除", filled = false, onClick = onDelete)
            Spacer(Modifier.weight(1f))
            Stamp("保存") {
                onSave(entry.copy(merchant = merchant.trim(), note = note.trim(), categoryId = catId))
            }
        }
    }
}
