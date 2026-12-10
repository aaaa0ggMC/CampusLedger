package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.ThemeMode
import com.aaaa0ggmc.campusledger.core.*
import com.aaaa0ggmc.campusledger.ui.*
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

private fun periodLabel(p: Period, n: Int) = when (p) {
    Period.WEEKLY -> "每${if (n > 1) n else ""}周"
    Period.MONTHLY -> "每${if (n > 1) n else ""}月"
    Period.QUARTERLY -> "每${if (n > 1) n else ""}季"
    Period.YEARLY -> "每${if (n > 1) n else ""}年"
}

@Composable
fun MeScreen() {
    val c = LT.c
    val scope = rememberCoroutineScope()
    val ledgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val accounts by AppGraph.meta.observeAccounts().collectAsState(emptyList())
    val cats by AppGraph.meta.observeCategories().collectAsState(emptyList())
    val subs by remember(ledgerId) { AppGraph.subscriptions.observe(ledgerId) }.collectAsState(emptyList())
    val grants by AppGraph.grantsFlow.collectAsState()
    val themeMode by AppGraph.themeMode.collectAsState()
    val materialized by AppGraph.materializedCount.collectAsState()

    val currentLedger = ledgers.firstOrNull { it.id == ledgerId } ?: ledgers.firstOrNull()
    val baseCur = currentLedger?.baseCurrency ?: "CNY"

    var showSubEditor by remember { mutableStateOf<Subscription?>(null) }
    var creatingSub by remember { mutableStateOf(false) }
    var showLedgers by remember { mutableStateOf(false) }
    var showRates by remember { mutableStateOf(false) }
    var showAgent by remember { mutableStateOf(false) }
    var subNotice by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(c.paper)) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
            item { ScreenTitle("我的") }

            // 周期订阅管理区块
            item {
                Row(Modifier.fillMaxWidth().padding(20.dp, 12.dp, 20.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        LText("周期订阅", 18, FontWeight.Bold, serif = true)
                        val hint = if (materialized > 0) "启动已自动补记 $materialized 笔" else "共 ${subs.size} 项"
                        LText(hint, 12, color = c.inkSoft)
                    }
                    Tag("补记到期", false) {
                        scope.launch {
                            val today = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
                            val n = AppGraph.subscriptions.materializeDue(today)
                            subNotice = if (n > 0) "已补记 $n 笔到期订阅" else "当前没有到期未记的订阅"
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Tag("＋ 新增", true) { creatingSub = true }
                }
                subNotice?.let {
                    LText(it, 12, color = c.income, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                }
            }

            if (subs.isEmpty()) {
                item {
                    LText(
                        "暂无周期订阅（如云盘、音乐、AI 会员），点右上角「＋ 新增」添加。",
                        13,
                        color = c.inkSoft,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            } else {
                items(subs, key = { it.id }) { s ->
                    Row(
                        Modifier.fillMaxWidth().pressable { showSubEditor = s }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            LText(
                                text = s.name + if (!s.active) "（已暂停）" else "",
                                size = 16,
                                color = if (s.active) c.ink else c.inkSoft,
                                serif = true,
                            )
                            LText("${periodLabel(s.period, s.everyN)} · 下次 ${fmtEpochDay(s.nextDueEpochDay)}", 12, color = c.inkSoft)
                        }
                        LText(fmt(s.amount), 16, FontWeight.Bold, if (s.active) c.ink else c.inkSoft, mono = true)
                    }
                }
            }

            item { Rule(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }

            item {
                SectionHead("账本与账户", "${currentLedger?.name ?: "校园"} · $baseCur · ${accounts.size} 账户") {
                    showLedgers = true
                }
            }
            item {
                SectionHead("币种与汇率", "默认免费源 · 可自配接口") {
                    showRates = true
                }
            }
            item {
                val activeGrants = grants.count { !it.revoked }
                SectionHead("Agent 与隐私", "$activeGrants 个已授权 · 审计日志") {
                    showAgent = true
                }
            }
            item {
                val nextTheme = when (themeMode) {
                    ThemeMode.SYSTEM -> ThemeMode.LIGHT
                    ThemeMode.LIGHT -> ThemeMode.DARK
                    ThemeMode.DARK -> ThemeMode.SYSTEM
                }
                val label = when (themeMode) {
                    ThemeMode.SYSTEM -> "跟随系统"
                    ThemeMode.LIGHT -> "浅色账本纸"
                    ThemeMode.DARK -> "夜间墨纸"
                }
                SectionHead("外观", label) { AppGraph.setThemeMode(nextTheme) }
            }
            item { Gap(24.dp) }
        }

        if (creatingSub || showSubEditor != null) {
            SubscriptionEditorOverlay(
                initial = showSubEditor,
                ledgerId = currentLedger?.id ?: ledgerId,
                defaultCurrency = baseCur,
                cats = cats,
                onDismiss = {
                    creatingSub = false
                    showSubEditor = null
                },
                onSave = { sub ->
                    scope.launch {
                        AppGraph.subscriptions.upsert(sub)
                        creatingSub = false
                        showSubEditor = null
                    }
                },
                onDelete = { id ->
                    scope.launch {
                        AppGraph.subscriptions.delete(id)
                        creatingSub = false
                        showSubEditor = null
                    }
                },
            )
        }

        if (showLedgers) {
            LedgersOverlay(
                ledgers = ledgers,
                accounts = accounts,
                activeLedgerId = ledgerId,
                onDismiss = { showLedgers = false },
            )
        }

        if (showRates) {
            RatesOverlay(baseCurrency = baseCur, onDismiss = { showRates = false })
        }

        if (showAgent) {
            AgentPrivacyOverlay(onDismiss = { showAgent = false })
        }
    }
}

@Composable
private fun SectionHead(title: String, hint: String, onClick: () -> Unit) {
    val c = LT.c
    Column(Modifier.fillMaxWidth().pressable(onClick)) {
        Row(Modifier.padding(20.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
            LText(title, 18, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
            LText(hint, 12, color = c.inkSoft)
        }
        Rule(Modifier.padding(horizontal = 20.dp))
    }
}

@Composable
private fun SubscriptionEditorOverlay(
    initial: Subscription?,
    ledgerId: Long,
    defaultCurrency: String,
    cats: List<Category>,
    onDismiss: () -> Unit,
    onSave: (Subscription) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val c = LT.c
    val today = remember { LocalDate.now(ZoneId.systemDefault()).toEpochDay() }
    val defaultCatId = cats.firstOrNull { it.name == "订阅" }?.id
        ?: cats.firstOrNull { it.kind == EntryKind.EXPENSE }?.id ?: 1L

    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var amountStr by remember(initial) {
        mutableStateOf(initial?.let { fmtMinor(it.amount.minor, it.amount.currency) } ?: "")
    }
    var currency by remember(initial) { mutableStateOf(initial?.amount?.currency ?: defaultCurrency) }
    var period by remember(initial) { mutableStateOf(initial?.period ?: Period.MONTHLY) }
    var active by remember(initial) { mutableStateOf(initial?.active ?: true) }

    PaperOverlay(onDismiss) {
        LText(if (initial == null) "新增周期订阅" else "编辑周期订阅", 18, FontWeight.Bold, serif = true)
        Gap(10.dp)
        LInput(name, { name = it }, "名称（如 云盘会员、Gemini）")
        Gap(8.dp)
        LInput(amountStr, { amountStr = it }, "金额", mono = true, keyboardType = KeyboardType.Decimal)
        Gap(8.dp)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            AppGraph.supportedCurrencies.forEach { cur ->
                Tag(cur, currency == cur) { currency = cur }
                Spacer(Modifier.width(6.dp))
            }
        }
        Gap(8.dp)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf(
                Period.WEEKLY to "每周",
                Period.MONTHLY to "每月",
                Period.QUARTERLY to "每季",
                Period.YEARLY to "每年",
            ).forEach { (p, label) ->
                Tag(label, period == p) { period = p }
                Spacer(Modifier.width(6.dp))
            }
        }
        if (initial != null) {
            Gap(8.dp)
            Tag(if (active) "状态：启用中（点此暂停）" else "状态：已暂停（点此启用）", active) { active = !active }
        }
        Gap(16.dp)
        Row {
            if (initial != null) {
                Stamp("删除", filled = false) { onDelete(initial.id) }
            } else {
                Stamp("取消", filled = false, onClick = onDismiss)
            }
            Spacer(Modifier.weight(1f))
            Stamp("保存") {
                val minor = parseMinor(amountStr, currency)
                if (name.isNotBlank() && minor > 0) {
                    onSave(
                        Subscription(
                            id = initial?.id ?: 0L,
                            ledgerId = initial?.ledgerId ?: ledgerId,
                            name = name.trim(),
                            amount = Money(minor, currency),
                            categoryId = initial?.categoryId ?: defaultCatId,
                            accountId = initial?.accountId,
                            period = period,
                            everyN = initial?.everyN ?: 1,
                            nextDueEpochDay = initial?.nextDueEpochDay ?: today,
                            active = active,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun LedgersOverlay(
    ledgers: List<Ledger>,
    accounts: List<Account>,
    activeLedgerId: Long,
    onDismiss: () -> Unit,
) {
    val c = LT.c
    val scope = rememberCoroutineScope()
    var newLedgerName by remember { mutableStateOf("") }
    var newLedgerCur by remember { mutableStateOf("CNY") }
    var newAccountName by remember { mutableStateOf("") }

    PaperOverlay(onDismiss) {
        LText("账本（点选切换）", 16, FontWeight.Bold, serif = true)
        Gap(8.dp)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            ledgers.forEach { l ->
                Tag("${l.name} · ${l.baseCurrency}", l.id == activeLedgerId) { AppGraph.selectLedger(l.id) }
                Spacer(Modifier.width(6.dp))
            }
        }
        Gap(10.dp)
        LInput(newLedgerName, { newLedgerName = it }, "新建账本名（如 旅行、个人）")
        Gap(6.dp)
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            AppGraph.supportedCurrencies.take(5).forEach { cur ->
                Tag(cur, newLedgerCur == cur) { newLedgerCur = cur }
                Spacer(Modifier.width(6.dp))
            }
            Stamp("添加账本", filled = false) {
                val n = newLedgerName.trim()
                if (n.isNotEmpty()) {
                    scope.launch {
                        val id = AppGraph.meta.addLedger(n, newLedgerCur)
                        AppGraph.selectLedger(id)
                        newLedgerName = ""
                    }
                }
            }
        }
        Gap(14.dp)
        Rule()
        Gap(10.dp)
        LText("账户：${accounts.joinToString(" / ") { it.name }}", 13, color = c.inkSoft)
        Gap(6.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            LInput(newAccountName, { newAccountName = it }, "新增账户名（如 储蓄卡）", modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Stamp("添加", filled = false) {
                val n = newAccountName.trim()
                if (n.isNotEmpty()) {
                    scope.launch {
                        AppGraph.meta.addAccount(n, "CNY")
                        newAccountName = ""
                    }
                }
            }
        }
        Gap(14.dp)
        Stamp("完成", onClick = onDismiss)
    }
}
