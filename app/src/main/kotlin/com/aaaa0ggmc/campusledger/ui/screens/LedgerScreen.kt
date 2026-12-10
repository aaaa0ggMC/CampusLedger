package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** 账：日历式总览。每格显示当天花费最大的分类图标 + 当日支出。 */
@Composable
fun LedgerScreen() {
    val c = LT.c
    val zone = remember { ZoneId.systemDefault() }
    var month by remember { mutableStateOf(YearMonth.now(zone)) }
    var selected by remember { mutableStateOf(LocalDate.now(zone)) }
    val first = month.atDay(1)
    val summaries by remember(month) {
        AppGraph.entries.observeDaySummaries(AppGraph.LEDGER_ID, first.toEpochDay(), month.atEndOfMonth().toEpochDay())
    }.collectAsState(emptyList())
    val byDay = summaries.associateBy { it.epochDay }
    val cats by AppGraph.meta.observeCategories().collectAsState(emptyList())
    val dayEntries by remember(selected) {
        AppGraph.entries.observeEntries(AppGraph.LEDGER_ID,
            selected.atStartOfDay(zone).toInstant().toEpochMilli(),
            selected.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }.collectAsState(emptyList())
    val monthExpense = summaries.sumOf { it.expenseMinor }
    val monthIncome = summaries.sumOf { it.incomeMinor }

    LazyColumn(Modifier.fillMaxSize().background(c.paper).statusBarsPadding()) {
        item {
            ScreenTitle("${month.year} 年 ${month.monthValue} 月") {
                LText("‹", 30, color = c.inkSoft, modifier = Modifier.pressable { month = month.minusMonths(1) }.padding(8.dp))
                LText("›", 30, color = c.inkSoft, modifier = Modifier.pressable { month = month.plusMonths(1) }.padding(8.dp))
            }
            Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                Column(Modifier.weight(1f)) {
                    LText("本月支出", 12, color = c.inkSoft)
                    LText(symbol(AppGraph.BASE) + fmtMinor(monthExpense, AppGraph.BASE), 26, FontWeight.Bold, c.vermilion, serif = true)
                }
                Column(Modifier.weight(1f)) {
                    LText("本月收入", 12, color = c.inkSoft)
                    LText(symbol(AppGraph.BASE) + fmtMinor(monthIncome, AppGraph.BASE), 26, FontWeight.Bold, c.income, serif = true)
                }
            }
            Gap(8.dp)
            Row(Modifier.padding(horizontal = 12.dp)) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { LText(it, 12, color = c.inkSoft, serif = true) }
                }
            }
            Gap(4.dp)
            val lead = first.dayOfWeek.value - 1
            val rows = (lead + month.lengthOfMonth() + 6) / 7
            Column(Modifier.padding(horizontal = 12.dp)) {
                for (r in 0 until rows) Row {
                    for (col in 0 until 7) {
                        val dayNum = r * 7 + col - lead + 1
                        Box(Modifier.weight(1f).height(62.dp)) {
                            if (dayNum in 1..month.lengthOfMonth()) {
                                val date = month.atDay(dayNum)
                                DayCell(date, byDay[date.toEpochDay()], date == selected, date == LocalDate.now(zone)) { selected = date }
                            }
                        }
                    }
                }
            }
            Gap(14.dp)
            Rule(Modifier.padding(horizontal = 20.dp))
            Row(Modifier.padding(20.dp, 12.dp)) {
                LText("${selected.monthValue}月${selected.dayOfMonth}日", 18, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
                LText("${dayEntries.size} 笔", 13, color = c.inkSoft)
            }
        }
        items(dayEntries, key = { it.id }) { e -> EntryRow(e, cats.firstOrNull { it.id == e.categoryId }) }
        item { Gap(24.dp) }
    }
}

@Composable
private fun DayCell(date: LocalDate, s: DaySummary?, selected: Boolean, today: Boolean, onClick: () -> Unit) {
    val c = LT.c
    Column(
        Modifier.fillMaxSize().padding(1.dp).pressable(onClick)
            .then(if (selected) Modifier.border(1.5.dp, c.vermilion) else if (today) Modifier.border(1.dp, c.rule) else Modifier)
            .padding(top = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LText("${date.dayOfMonth}", 11, color = if (today) c.vermilion else c.inkSoft, mono = true)
        if (s != null && s.expenseMinor > 0) {
            LText(s.topCategory?.icon ?: "·", 22)
            LText(fmtShort(s.expenseMinor, AppGraph.BASE), 10, color = c.ink, mono = true)
        } else if (s != null) {
            LText("＋", 18, color = c.income)
        }
    }
}

@Composable
fun EntryRow(e: Entry, cat: Category?) {
    val c = LT.c
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        LText(cat?.icon ?: "·", 24)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            LText(e.merchant.ifEmpty { cat?.name ?: "" }, 16, serif = true)
            LText(listOfNotNull(cat?.name, e.note.ifEmpty { null }).joinToString(" · "), 12, color = c.inkSoft)
        }
        Column(horizontalAlignment = Alignment.End) {
            val sign = if (e.kind == EntryKind.INCOME) "+" else "-"
            LText(sign + fmt(e.original), 17, FontWeight.Bold, if (e.kind == EntryKind.INCOME) c.income else c.ink, mono = true)
            if (e.original.currency != e.base.currency) LText("≈" + fmt(e.base), 11, color = c.inkSoft, mono = true)
        }
    }
}
