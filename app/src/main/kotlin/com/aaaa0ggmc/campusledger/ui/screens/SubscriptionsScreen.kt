package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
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

private enum class SubFilter(val label: String) { ALL("全部"), ACTIVE("启用中"), PAUSED("已暂停") }

/** 独立「订阅」Tab：集中管理周期订阅，补记反馈通过全局毛玻璃 Toast 弹出不推挤布局。 */
@Composable
fun SubscriptionsScreen() {
    val c = LT.c
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val ledgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val cats by AppGraph.meta.observeCategories().collectAsState(emptyList())
    val subs by remember(ledgerId) { AppGraph.subscriptions.observe(ledgerId) }.collectAsState(emptyList())

    val currentLedger = ledgers.firstOrNull { it.id == ledgerId } ?: ledgers.firstOrNull()
    val baseCur = currentLedger?.baseCurrency ?: "CNY"

    var filter by remember { mutableStateOf(SubFilter.ALL) }
    var editing by remember { mutableStateOf<Subscription?>(null) }
    var creating by remember { mutableStateOf(false) }

    val activeCount = subs.count { it.active }
    val pausedCount = subs.size - activeCount

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(bottom = 112.dp),
        ) {
            item {
                ScreenTitle(
                    title = "订阅",
                    subtitle = "${currentLedger?.name ?: "校园"} · $baseCur",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Tag("补记", false) {
                                scope.launch {
                                    val today = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
                                    val n = AppGraph.subscriptions.materializeDue(today)
                                    toast.show(if (n > 0) "已补记 $n 笔到期订阅" else "当前暂无到期订阅")
                                }
                            }
                            Tag("新增", true) { creating = true }
                        }
                    },
                )

                // 概览毛玻璃 KPI 卡
                GlassCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    corner = 26.dp,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            LText("全部", 12, FontWeight.Medium, c.inkSoft)
                            Gap(4.dp)
                            LText("${subs.size} 项", 20, FontWeight.Bold, c.ink)
                        }
                        Box(Modifier.width(0.8.dp).height(34.dp).background(c.rule))
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            LText("启用中", 12, FontWeight.Medium, c.inkSoft)
                            Gap(4.dp)
                            LText("$activeCount 项", 20, FontWeight.Bold, c.income)
                        }
                        Box(Modifier.width(0.8.dp).height(34.dp).background(c.rule))
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            LText("已暂停", 12, FontWeight.Medium, c.inkSoft)
                            Gap(4.dp)
                            LText("$pausedCount 项", 20, FontWeight.Bold, c.inkSoft)
                        }
                    }
                }

                Gap(14.dp)

                // 筛选胶囊栏
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SubFilter.entries.forEach { f ->
                        Tag(f.label, filter == f) { filter = f }
                    }
                }
                Gap(10.dp)
            }

            item {
                AnimatedContent(
                    targetState = filter,
                    transitionSpec = {
                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        slideInHorizontally(spring(dampingRatio = 0.76f, stiffness = 320f)) { it * dir }
                            .togetherWith(slideOutHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { -it * dir })
                    },
                    label = "subFilterSwitch",
                ) { activeFilter ->
                    val shown = when (activeFilter) {
                        SubFilter.ALL -> subs
                        SubFilter.ACTIVE -> subs.filter { it.active }
                        SubFilter.PAUSED -> subs.filter { !it.active }
                    }
                    if (shown.isEmpty()) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            corner = 24.dp,
                            soft = true,
                            contentPadding = PaddingValues(vertical = 32.dp, horizontal = 20.dp),
                        ) {
                            LText(
                                "暂无订阅项",
                                15,
                                color = c.inkSoft,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            shown.forEach { s ->
                                GlassCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .pressable { editing = s },
                                    corner = 22.dp,
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        GlassIconBadge(
                                            icon = AppIcon.REPEAT,
                                            tint = if (s.active) c.income else c.inkSoft,
                                            size = 44.dp,
                                            iconSize = 24.dp,
                                        )
                                        Spacer(Modifier.width(14.dp))
                                        Column(Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                LText(
                                                    text = s.name,
                                                    size = 16,
                                                    weight = FontWeight.Bold,
                                                    color = if (s.active) c.ink else c.inkSoft,
                                                    maxLines = 1,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (!s.active) {
                                                    Spacer(Modifier.width(8.dp))
                                                    val tagShape = RoundedCornerShape(50)
                                                    Box(
                                                        Modifier
                                                            .clip(tagShape)
                                                            .background(c.glassSurfaceSoft, tagShape)
                                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                                    ) {
                                                        LText("已暂停", 11, FontWeight.Medium, c.inkSoft)
                                                    }
                                                }
                                            }
                                            Gap(3.dp)
                                            LText(
                                                "${periodLabel(s.period, s.everyN)} · 下次 ${fmtEpochDay(s.nextDueEpochDay)}",
                                                13,
                                                color = c.inkSoft,
                                                maxLines = 1,
                                            )
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        LText(
                                            fmt(s.amount),
                                            18,
                                            FontWeight.Bold,
                                            if (s.active) c.ink else c.inkSoft,
                                            mono = true,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (creating || editing != null) {
            SubscriptionEditorOverlay(
                initial = editing,
                ledgerId = currentLedger?.id ?: ledgerId,
                defaultCurrency = baseCur,
                cats = cats,
                onDismiss = {
                    creating = false
                    editing = null
                },
                onSave = { sub ->
                    scope.launch {
                        AppGraph.subscriptions.upsert(sub)
                        toast.show(if (editing == null) "已新增订阅「${sub.name}」" else "已保存订阅")
                        creating = false
                        editing = null
                    }
                },
                onDelete = { id ->
                    scope.launch {
                        AppGraph.subscriptions.delete(id)
                        toast.show("已删除订阅")
                        creating = false
                        editing = null
                    }
                },
            )
        }
    }
}

@Composable
fun SubscriptionEditorOverlay(
    initial: Subscription?,
    ledgerId: Long,
    defaultCurrency: String,
    cats: List<Category>,
    onDismiss: () -> Unit,
    onSave: (Subscription) -> Unit,
    onDelete: (Long) -> Unit,
) {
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
        LText(if (initial == null) "新增订阅" else "编辑订阅", 19, FontWeight.Bold)
        Gap(12.dp)
        LInput(name, { name = it }, "名称")
        Gap(10.dp)
        LInput(amountStr, { amountStr = it }, "金额", mono = true, keyboardType = KeyboardType.Decimal)
        Gap(10.dp)
        Row(Modifier.consumeHorizontalScroll().horizontalScroll(rememberScrollState())) {
            AppGraph.supportedCurrencies.forEach { cur ->
                Tag(cur, currency == cur) { currency = cur }
                Spacer(Modifier.width(8.dp))
            }
        }
        Gap(10.dp)
        Row(Modifier.consumeHorizontalScroll().horizontalScroll(rememberScrollState())) {
            listOf(
                Period.WEEKLY to "每周",
                Period.MONTHLY to "每月",
                Period.QUARTERLY to "每季",
                Period.YEARLY to "每年",
            ).forEach { (p, label) ->
                Tag(label, period == p) { period = p }
                Spacer(Modifier.width(8.dp))
            }
        }
        if (initial != null) {
            Gap(10.dp)
            Tag(if (active) "启用中" else "已暂停", active) { active = !active }
        }
        Gap(18.dp)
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
