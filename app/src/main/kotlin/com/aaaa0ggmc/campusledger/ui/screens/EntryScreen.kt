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
import com.aaaa0ggmc.campusledger.core.*
import com.aaaa0ggmc.campusledger.ui.*
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch

/** 记：打开即输入。金额 → 点分类 → 立即入账。备注/商家/账户默认折叠。 */
@Composable
fun EntryScreen(onSaved: () -> Unit) {
    val c = LT.c
    val scope = rememberCoroutineScope()
    val ledgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val cats by AppGraph.meta.observeCategories().collectAsState(emptyList())
    val accounts by AppGraph.meta.observeAccounts().collectAsState(emptyList())

    val currentLedger = ledgers.firstOrNull { it.id == ledgerId } ?: ledgers.firstOrNull()
    val baseCurrency = currentLedger?.baseCurrency ?: "CNY"

    var kind by remember { mutableStateOf(EntryKind.EXPENSE) }
    var amount by remember { mutableStateOf("") }
    var currency by remember(baseCurrency) { mutableStateOf(baseCurrency) }
    var liveRate by remember { mutableStateOf<Double?>(1.0) }
    var showDetails by remember { mutableStateOf(false) }
    var merchant by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var lastSavedId by remember { mutableStateOf<Long?>(null) }
    var lastSavedText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(currency, baseCurrency) {
        liveRate = if (currency == baseCurrency) 1.0 else AppGraph.rates.rate(currency, baseCurrency)
    }

    val shownCats = cats.filter { it.kind == kind }

    fun save(cat: Category) {
        val minor = parseMinor(amount, currency)
        if (minor <= 0L) return
        val rate = if (currency == baseCurrency) 1.0 else (liveRate ?: 1.0)
        val baseMinor = convertMinor(minor, currency, baseCurrency, rate)
        scope.launch {
            val id = AppGraph.entries.add(
                Entry(
                    id = 0,
                    ledgerId = currentLedger?.id ?: ledgerId,
                    kind = kind,
                    original = Money(minor, currency),
                    base = Money(baseMinor, baseCurrency),
                    rateSnapshot = rate,
                    categoryId = cat.id,
                    accountId = selectedAccountId,
                    merchant = merchant.trim(),
                    note = note.trim(),
                    epochMillis = AppGraph.clock.nowMillis(),
                    source = EntrySource.MANUAL,
                    status = EntryStatus.CONFIRMED,
                    dedupKey = null,
                    subscriptionId = null,
                    deleted = false,
                    revision = 0,
                ),
            )
            lastSavedId = id
            lastSavedText = "${cat.icon} ${cat.name} ${fmt(Money(minor, currency))}"
            amount = ""
            merchant = ""
            note = ""
            showDetails = false
            onSaved()
        }
    }

    Column(Modifier.fillMaxSize().background(c.paper).statusBarsPadding()) {
        // 顶栏：收支切换 + 账本名 + 详情折叠
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tag("支出", kind == EntryKind.EXPENSE) { kind = EntryKind.EXPENSE }
            Spacer(Modifier.width(8.dp))
            Tag("收入", kind == EntryKind.INCOME) { kind = EntryKind.INCOME }
            Spacer(Modifier.weight(1f))
            LText(currentLedger?.name ?: "校园", 13, color = c.inkSoft, serif = true)
            Spacer(Modifier.width(10.dp))
            Tag(if (showDetails) "收起" else "备注", showDetails) { showDetails = !showDetails }
        }

        // 金额大字与币种条
        Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                LText(symbol(currency), 26, color = c.inkSoft, serif = true)
                Spacer(Modifier.width(6.dp))
                LText(
                    text = amount.ifEmpty { "0" },
                    size = 56,
                    weight = FontWeight.Bold,
                    color = if (amount.isEmpty()) c.rule else if (kind == EntryKind.INCOME) c.income else c.ink,
                    serif = true,
                    maxLines = 1,
                )
            }
            if (currency != baseCurrency) {
                val r = liveRate
                val preview = if (r != null && amount.isNotEmpty()) {
                    val bMinor = convertMinor(parseMinor(amount, currency), currency, baseCurrency, r)
                    "≈ ${fmt(Money(bMinor, baseCurrency))}  （汇率 ${"%.4f".format(r)}）"
                } else if (r != null) {
                    "当前汇率 1 $currency ≈ ${"%.4f".format(r)} $baseCurrency"
                } else {
                    "暂无汇率，请在「我 → 币种与汇率」配置"
                }
                LText(preview, 12, color = c.inkSoft, mono = true)
            }
            Gap(8.dp)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                val currencies = (listOf(baseCurrency) + AppGraph.supportedCurrencies).distinct()
                currencies.forEach { cur ->
                    Tag(cur, currency == cur) {
                        currency = cur
                        if (currencyDigits(cur) == 0 && "." in amount) {
                            amount = amount.substringBefore('.')
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                }
            }
        }

        if (showDetails) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                LInput(merchant, { merchant = it }, "商家（如 一食堂、超市）")
                Gap(4.dp)
                LInput(note, { note = it }, "备注（可选）")
                if (accounts.isNotEmpty()) {
                    Gap(8.dp)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        Tag("不指定账户", selectedAccountId == null) { selectedAccountId = null }
                        Spacer(Modifier.width(6.dp))
                        accounts.forEach { acc ->
                            Tag(acc.name, selectedAccountId == acc.id) { selectedAccountId = acc.id }
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                }
            }
        }

        Gap(6.dp)
        Rule(Modifier.padding(horizontal = 20.dp))

        // 分类网格：点击即记一笔
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            shownCats.chunked(4).forEach { row ->
                Row {
                    row.forEach { cat ->
                        Column(
                            Modifier
                                .weight(1f)
                                .pressable { save(cat) }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            LText(cat.icon, 26)
                            LText(cat.name, 12, color = c.inkSoft, serif = true)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // 刚记一笔提示 + 快捷撤销
        val savedMsg = lastSavedText
        val savedId = lastSavedId
        if (savedMsg != null && savedId != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LText("已记 $savedMsg ✓", 13, color = c.income, modifier = Modifier.weight(1f))
                LText(
                    "撤销",
                    13,
                    weight = FontWeight.Bold,
                    color = c.vermilion,
                    modifier = Modifier.pressable {
                        scope.launch {
                            AppGraph.entries.softDelete(savedId)
                            lastSavedId = null
                            lastSavedText = null
                        }
                    }.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        NumPad(
            allowDecimal = currencyDigits(currency) > 0,
            onKey = { k ->
                amount = when (k) {
                    "⌫" -> amount.dropLast(1)
                    "C" -> ""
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
private fun NumPad(allowDecimal: Boolean, onKey: (String) -> Unit) {
    val c = LT.c
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(if (allowDecimal) "." else "C", "0", "⌫"),
    )
    Column(Modifier.fillMaxWidth().background(c.paperDeep)) {
        rows.forEach { row ->
            Row {
                row.forEach { k ->
                    Box(
                        Modifier.weight(1f).height(52.dp).pressable { onKey(k) },
                        contentAlignment = Alignment.Center,
                    ) {
                        LText(k, 24, serif = true)
                    }
                }
            }
        }
    }
}
