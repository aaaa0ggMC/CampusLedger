package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.PlaceholderRates
import com.aaaa0ggmc.campusledger.core.*
import com.aaaa0ggmc.campusledger.ui.*
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch

/** 记：打开即输入。金额 → 点分类 → 保存。点分类图标即保存（若金额>0）。 */
@Composable
fun EntryScreen(onSaved: () -> Unit) {
    val c = LT.c
    val scope = rememberCoroutineScope()
    val cats by AppGraph.meta.observeCategories().collectAsState(emptyList())
    var kind by remember { mutableStateOf(EntryKind.EXPENSE) }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(AppGraph.BASE) }
    var note by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    val shown = cats.filter { it.kind == kind }

    fun save(cat: Category) {
        val minor = parseMinor(amount, currency)
        if (minor <= 0) return
        val rate = PlaceholderRates.toCny[currency] ?: 1.0
        val baseMinor = Math.round(minor * rate / Math.pow(10.0, (currencyDigits(currency) - currencyDigits(AppGraph.BASE)).toDouble()))
        scope.launch {
            AppGraph.entries.add(Entry(0, AppGraph.LEDGER_ID, kind, Money(minor, currency), Money(baseMinor, AppGraph.BASE), rate,
                cat.id, null, "", note, System.currentTimeMillis(), EntrySource.MANUAL, EntryStatus.CONFIRMED, null, null, false, 0))
            amount = ""; note = ""; saved = true; onSaved()
        }
    }

    Column(Modifier.fillMaxSize().background(c.paper).statusBarsPadding()) {
        Row(Modifier.padding(20.dp, 20.dp, 20.dp, 4.dp)) {
            Tag("支出", kind == EntryKind.EXPENSE) { kind = EntryKind.EXPENSE }
            Spacer(Modifier.width(8.dp))
            Tag("收入", kind == EntryKind.INCOME) { kind = EntryKind.INCOME }
        }
        // 金额大字
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                LText(symbol(currency), 28, color = c.inkSoft, serif = true)
                Spacer(Modifier.width(6.dp))
                LText(amount.ifEmpty { "0" }, 64, FontWeight.Bold,
                    if (amount.isEmpty()) c.rule else if (kind == EntryKind.INCOME) c.income else c.ink, serif = true)
            }
            if (currency != AppGraph.BASE && amount.isNotEmpty()) {
                val r = PlaceholderRates.toCny[currency] ?: 1.0
                LText("≈ ¥" + "%.2f".format((amount.toDoubleOrNull() ?: 0.0) * r) + "  （汇率 $r）", 12, color = c.inkSoft, mono = true)
            }
            Gap(8.dp)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                PlaceholderRates.currencies.forEach {
                    Tag(it, currency == it) { currency = it; amount = "" }
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
        Rule(Modifier.padding(horizontal = 20.dp))
        // 分类网格：点击即记一笔
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            shown.chunked(4).forEach { row ->
                Row {
                    row.forEach { cat ->
                        Column(Modifier.weight(1f).pressable { save(cat) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            LText(cat.icon, 28); LText(cat.name, 12, color = c.inkSoft, serif = true)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (saved) LText("已记一笔 ✓", 13, color = c.income, modifier = Modifier.padding(horizontal = 20.dp))
        NumPad(
            onKey = { k ->
                saved = false
                amount = when (k) {
                    "⌫" -> amount.dropLast(1)
                    "." -> if (currencyDigits(currency) == 0 || "." in amount) amount else (amount.ifEmpty { "0" }) + "."
                    else -> {
                        val dec = amount.substringAfter('.', "")
                        if ("." in amount && dec.length >= currencyDigits(currency) || amount.length >= 10) amount
                        else if (amount == "0") k else amount + k
                    }
                }
            },
        )
    }
}

@Composable
private fun NumPad(onKey: (String) -> Unit) {
    val c = LT.c
    Column(Modifier.fillMaxWidth().background(c.paperDeep)) {
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(".", "0", "⌫")).forEach { row ->
            Row {
                row.forEach { k ->
                    Box(Modifier.weight(1f).height(56.dp).pressable { onKey(k) }, contentAlignment = Alignment.Center) {
                        LText(k, 26, serif = true, mono = false)
                    }
                }
            }
        }
    }
}
