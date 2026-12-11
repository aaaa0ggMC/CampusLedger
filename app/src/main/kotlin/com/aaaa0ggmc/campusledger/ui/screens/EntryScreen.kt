package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.core.*
import com.aaaa0ggmc.campusledger.ui.*
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch

/** 记一笔：大号毛玻璃金额卡 + 对称矢量分类网格 + 宽大圆角数字键盘。 */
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
    var lastSavedCat by remember { mutableStateOf<Category?>(null) }
    var lastSavedAmount by remember { mutableStateOf<String?>(null) }

    val amountSquashX = remember { Animatable(1f) }
    val amountSquashY = remember { Animatable(1f) }
    LaunchedEffect(amount) {
        if (amount.isNotEmpty()) {
            launch {
                amountSquashX.snapTo(1.06f)
                amountSquashX.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 460f))
            }
            launch {
                amountSquashY.snapTo(0.94f)
                amountSquashY.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 460f))
            }
        }
    }

    LaunchedEffect(currency, baseCurrency) {
        liveRate = if (currency == baseCurrency) 1.0 else AppGraph.rates.rate(currency, baseCurrency)
    }

    val shownCats = cats.filter { it.kind == kind }
    val cols = if (shownCats.size == 9) 3 else if (shownCats.size <= 4) 2 else 3

    val amountColor by animateColorAsState(
        targetValue = when {
            amount.isEmpty() -> c.inkSoft.copy(alpha = 0.42f)
            kind == EntryKind.INCOME -> c.income
            else -> c.ink
        },
        animationSpec = tween(220),
        label = "amountColor",
    )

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
            lastSavedCat = cat
            lastSavedAmount = "${cat.name} ${fmt(Money(minor, currency))}"
            amount = ""
            merchant = ""
            note = ""
            showDetails = false
            onSaved()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(bottom = 86.dp),
    ) {
        // 顶栏：大号收支分段切换 + 账本名 + 备注开关
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val segShape = RoundedCornerShape(50)
            Row(
                Modifier
                    .clip(segShape)
                    .background(c.glassSurface, segShape)
                    .border(1.dp, Brush.linearGradient(listOf(c.glassBorderTop, c.glassBorderBottom)), segShape)
                    .padding(4.dp),
            ) {
                KindPill("支出", kind == EntryKind.EXPENSE, c.vermilion) { kind = EntryKind.EXPENSE }
                KindPill("收入", kind == EntryKind.INCOME, c.income) { kind = EntryKind.INCOME }
            }

            Spacer(Modifier.weight(1f))

            val ledgerShape = RoundedCornerShape(50)
            Box(
                Modifier
                    .clip(ledgerShape)
                    .background(c.glassSurfaceSoft, ledgerShape)
                    .border(1.dp, c.glassBorderTop.copy(alpha = 0.5f), ledgerShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                LText(currentLedger?.name ?: "校园", 13, FontWeight.Medium, c.inkSoft)
            }

            Spacer(Modifier.width(8.dp))

            val noteShape = RoundedCornerShape(50)
            val noteBg by animateColorAsState(
                if (showDetails) c.vermilion else c.glassSurface,
                tween(200),
                label = "noteBg",
            )
            val noteFg by animateColorAsState(
                if (showDetails) c.onVermilion else c.ink,
                tween(200),
                label = "noteFg",
            )
            Row(
                Modifier
                    .pressable { showDetails = !showDetails }
                    .clip(noteShape)
                    .background(noteBg, noteShape)
                    .border(1.dp, c.glassBorderTop.copy(alpha = 0.6f), noteShape)
                    .padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VectorIcon(AppIcon.NOTE, tint = noteFg, size = 16.dp, strokeWidth = 1.9.dp)
                Spacer(Modifier.width(5.dp))
                LText(if (showDetails) "收起" else "备注", 13, FontWeight.Medium, noteFg)
            }
        }

        // 上半区支持小屏/展开备注时平滑滚动，底部键盘始终稳固锚定
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            // 金额主卡
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                corner = 28.dp,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 18.dp),
            ) {
                val amountText = amount.ifEmpty { "0.00" }
                val amountFontSize = when {
                    amountText.length <= 6 -> 56
                    amountText.length <= 8 -> 46
                    amountText.length <= 10 -> 38
                    else -> 32
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    AnimatedContent(
                        targetState = currency,
                        transitionSpec = {
                            (slideInVertically(spring(dampingRatio = 0.76f, stiffness = 380f)) { it / 2 } + fadeIn(tween(160)))
                                .togetherWith(slideOutVertically(tween(140)) { -it / 2 } + fadeOut(tween(120)))
                        },
                        label = "currencySymbol",
                    ) { cur ->
                        LText(symbol(cur), 28, FontWeight.SemiBold, color = c.inkSoft)
                    }
                    Spacer(Modifier.width(8.dp))
                    LText(
                        text = amountText,
                        size = amountFontSize,
                        weight = FontWeight.Bold,
                        color = amountColor,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer {
                            scaleX = amountSquashX.value
                            scaleY = amountSquashY.value
                        },
                    )
                }

                AnimatedVisibility(visible = currency != baseCurrency) {
                    val r = liveRate
                    val preview = if (r != null && amount.isNotEmpty()) {
                        val bMinor = convertMinor(parseMinor(amount, currency), currency, baseCurrency, r)
                        "≈ ${fmt(Money(bMinor, baseCurrency))} · ${"%.4f".format(r)}"
                    } else if (r != null) {
                        "1 $currency ≈ ${"%.4f".format(r)} $baseCurrency"
                    } else {
                        "未配置汇率"
                    }
                    LText(preview, 13, color = c.inkSoft, mono = true, modifier = Modifier.padding(top = 4.dp))
                }

                Gap(12.dp)
                Row(Modifier.consumeHorizontalScroll().horizontalScroll(rememberScrollState())) {
                    val currencies = (listOf(baseCurrency) + AppGraph.supportedCurrencies).distinct()
                    currencies.forEach { cur ->
                        Tag(cur, currency == cur) {
                            currency = cur
                            if (currencyDigits(cur) == 0 && "." in amount) {
                                amount = amount.substringBefore('.')
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                }

                AnimatedVisibility(
                    visible = showDetails,
                    enter = expandVertically(tween(240)) + fadeIn(tween(200)),
                    exit = shrinkVertically(tween(200)) + fadeOut(tween(150)),
                ) {
                    Column(Modifier.padding(top = 12.dp)) {
                        LInput(merchant, { merchant = it }, "商家")
                        Gap(8.dp)
                        LInput(note, { note = it }, "备注")
                        if (accounts.isNotEmpty()) {
                            Gap(10.dp)
                            Row(Modifier.consumeHorizontalScroll().horizontalScroll(rememberScrollState())) {
                                Tag("默认账户", selectedAccountId == null) { selectedAccountId = null }
                                Spacer(Modifier.width(8.dp))
                                accounts.forEach { acc ->
                                    Tag(acc.name, selectedAccountId == acc.id) { selectedAccountId = acc.id }
                                    Spacer(Modifier.width(8.dp))
                                }
                            }
                        }
                    }
                }
            }

            Gap(12.dp)

            // 对称矢量分类网格：支出↔收入切换同样具备统一横向卷轴单次回弹动效
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .animateContentSize(spring(dampingRatio = 0.76f, stiffness = 320f)),
                corner = 26.dp,
                contentPadding = PaddingValues(12.dp),
            ) {
                AnimatedContent(
                    targetState = kind,
                    transitionSpec = {
                        val dir = if (targetState == EntryKind.INCOME) 1 else -1
                        slideInHorizontally(spring(dampingRatio = 0.76f, stiffness = 320f)) { it * dir }
                            .togetherWith(slideOutHorizontally(spring(dampingRatio = 0.86f, stiffness = 360f)) { -it * dir })
                    },
                    label = "catKindSwitch",
                ) { targetKind ->
                    val targetCats = cats.filter { it.kind == targetKind }
                    val targetCols = if (targetCats.size == 9) 3 else if (targetCats.size <= 4) 2 else 3
                    Column {
                        targetCats.chunked(targetCols).forEachIndexed { idx, row ->
                            if (idx > 0) Gap(8.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { cat ->
                                    val vis = categoryVisual(cat)
                                    val tileShape = RoundedCornerShape(18.dp)
                                    Row(
                                        Modifier
                                            .weight(1f)
                                            .pressable { save(cat) }
                                            .clip(tileShape)
                                            .background(c.glassSurfaceSoft, tileShape)
                                            .padding(horizontal = 10.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        VectorIcon(
                                            icon = vis.icon,
                                            tint = vis.tint(c.dark),
                                            size = 24.dp,
                                            strokeWidth = 2.15.dp,
                                        )
                                        Spacer(Modifier.width(9.dp))
                                        LText(cat.name, 15, FontWeight.SemiBold, color = c.ink, maxLines = 1)
                                    }
                                }
                                repeat(targetCols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            Gap(8.dp)
        }

        // 入账撤销胶囊
        AnimatedVisibility(
            visible = lastSavedAmount != null && lastSavedId != null,
            enter = fadeIn(tween(220)) + expandVertically(tween(220)),
            exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
        ) {
            val savedMsg = lastSavedAmount ?: ""
            val savedId = lastSavedId
            val toastShape = RoundedCornerShape(50)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(toastShape)
                    .background(c.glassSurfaceStrong, toastShape)
                    .border(1.dp, c.income.copy(alpha = 0.45f), toastShape)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryBadge(cat = lastSavedCat, size = 26.dp, iconSize = 14.dp, corner = 8.dp)
                Spacer(Modifier.width(10.dp))
                LText("已记 $savedMsg", 14, FontWeight.Medium, color = c.ink, modifier = Modifier.weight(1f), maxLines = 1)
                LText(
                    "撤销",
                    14,
                    weight = FontWeight.Bold,
                    color = c.vermilion,
                    modifier = Modifier
                        .pressable {
                            if (savedId != null) {
                                scope.launch {
                                    AppGraph.entries.softDelete(savedId)
                                    lastSavedId = null
                                    lastSavedCat = null
                                    lastSavedAmount = null
                                }
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        // 大号圆角毛玻璃数字键盘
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
private fun KindPill(label: String, selected: Boolean, activeColor: Color, onClick: () -> Unit) {
    val c = LT.c
    val shape = RoundedCornerShape(50)
    val bg by animateColorAsState(if (selected) activeColor else Color.Transparent, tween(220), label = "kpBg")
    val fg by animateColorAsState(if (selected) c.onVermilion else c.inkSoft, tween(220), label = "kpFg")
    Box(
        Modifier
            .pressable(onClick)
            .clip(shape)
            .background(bg, shape)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        LText(label, 14, FontWeight.SemiBold, fg)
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
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        corner = 26.dp,
        contentPadding = PaddingValues(10.dp),
    ) {
        rows.forEachIndexed { idx, row ->
            if (idx > 0) Gap(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    val keyShape = RoundedCornerShape(18.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(56.dp)
                            .pressable { onKey(k) }
                            .clip(keyShape)
                            .background(c.glassSurfaceSoft, keyShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (k == "⌫") {
                            VectorIcon(AppIcon.BACKSPACE, tint = c.ink, size = 26.dp, strokeWidth = 2.1.dp)
                        } else {
                            LText(k, 26, FontWeight.SemiBold, color = c.ink)
                        }
                    }
                }
            }
        }
    }
}
