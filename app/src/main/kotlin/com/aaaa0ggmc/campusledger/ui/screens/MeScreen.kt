package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.ThemeMode
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch

/** 我的：极简单屏总览，所有设置项统一以全屏二级卷轴页打开。 */
@Composable
fun MeScreen(
    onOpenImport: () -> Unit,
    onOpenLedgers: () -> Unit,
    onOpenRates: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenAgent: () -> Unit,
    onOpenManual: () -> Unit,
) {
    val c = LT.c
    val ledgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val accounts by AppGraph.meta.observeAccounts().collectAsState(emptyList())
    val grants by AppGraph.grantsFlow.collectAsState()
    val aiConfig by AppGraph.aiConfig.collectAsState()
    val themeMode by AppGraph.themeMode.collectAsState()
    val hustConn by AppGraph.hust.state.collectAsState()

    val currentLedger = ledgers.firstOrNull { it.id == ledgerId } ?: ledgers.firstOrNull()
    val baseCur = currentLedger?.baseCurrency ?: "CNY"

    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 112.dp),
    ) {
        item { ScreenTitle("我的") }

        // 品牌与当前账本头卡
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandLogo(size = 58.dp, corner = 18.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        LText("CampusLedger", 21, FontWeight.Bold)
                        Gap(3.dp)
                        LText("${currentLedger?.name ?: "校园"} · $baseCur", 14, color = c.inkSoft)
                    }
                    val pillShape = RoundedCornerShape(50)
                    Box(
                        Modifier
                            .pressable(onOpenLedgers)
                            .clip(pillShape)
                            .background(c.vermilionSoft, pillShape)
                            .border(1.dp, c.vermilion.copy(alpha = 0.28f), pillShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        LText("切换", 13, FontWeight.SemiBold, c.vermilion)
                    }
                }
            }
            Gap(14.dp)
        }

        // 账单导入
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .pressable(onOpenImport),
                corner = 24.dp,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconBadge(
                        icon = AppIcon.IMPORT,
                        tint = c.vermilion,
                        size = 48.dp,
                        iconSize = 26.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    LText("账单导入", 17, FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (hustConn.connected) {
                        val badgeShape = RoundedCornerShape(50)
                        Box(
                            Modifier
                                .clip(badgeShape)
                                .background(c.incomeSoft, badgeShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            LText("已连 HUST", 12, FontWeight.SemiBold, c.income)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    VectorIcon(AppIcon.CHEVRON_RIGHT, tint = c.inkSoft, size = 19.dp)
                }
            }
            Gap(14.dp)
        }

        // 简洁设置列表
        item {
            val activeGrants = grants.count { !it.revoked }
            val nextTheme = when (themeMode) {
                ThemeMode.SYSTEM -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.DARK
                ThemeMode.DARK -> ThemeMode.SYSTEM
            }
            val themeLabel = when (themeMode) {
                ThemeMode.SYSTEM -> "跟随系统"
                ThemeMode.LIGHT -> "浅色"
                ThemeMode.DARK -> "深色"
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                SettingsRow(
                    icon = AppIcon.WALLET,
                    tint = c.gold,
                    title = "账本与账户",
                    hint = "${accounts.size} 账户",
                    onClick = onOpenLedgers,
                )
                Rule(Modifier.padding(horizontal = 18.dp))
                SettingsRow(
                    icon = AppIcon.GLOBE,
                    tint = Color(0xFF3B8CE2),
                    title = "币种与汇率",
                    hint = baseCur,
                    onClick = onOpenRates,
                )
                Rule(Modifier.padding(horizontal = 18.dp))
                SettingsRow(
                    icon = AppIcon.CAT_SPARKLE,
                    tint = Color(0xFF9152E8),
                    title = "AI 助手",
                    hint = aiConfig.model.ifBlank { aiConfig.provider.label },
                    onClick = onOpenAiSettings,
                )
                Rule(Modifier.padding(horizontal = 18.dp))
                SettingsRow(
                    icon = AppIcon.SHIELD,
                    tint = c.income,
                    title = "Agent 隐私",
                    hint = "$activeGrants 已授权",
                    onClick = onOpenAgent,
                )
                Rule(Modifier.padding(horizontal = 18.dp))
                SettingsRow(
                    icon = AppIcon.PALETTE,
                    tint = c.vermilion,
                    title = "外观",
                    hint = themeLabel,
                ) { AppGraph.setThemeMode(nextTheme) }
                Rule(Modifier.padding(horizontal = 18.dp))
                SettingsRow(
                    icon = AppIcon.CAT_STUDY,
                    tint = Color(0xFF5465D6),
                    title = "使用指南",
                    hint = "Manual",
                    onClick = onOpenManual,
                )
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: AppIcon,
    tint: Color,
    title: String,
    hint: String,
    onClick: () -> Unit,
) {
    val c = LT.c
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconBadge(icon = icon, tint = tint, size = 44.dp, iconSize = 24.dp)
        Spacer(Modifier.width(14.dp))
        LText(title, 16, FontWeight.SemiBold, modifier = Modifier.weight(1f))
        LText(hint, 13, color = c.inkSoft)
        Spacer(Modifier.width(8.dp))
        VectorIcon(AppIcon.CHEVRON_RIGHT, tint = c.inkSoft.copy(alpha = 0.7f), size = 18.dp)
    }
}

/** 独立全屏二级页：账本与账户管理。 */
@Composable
fun LedgersScreen(onBack: () -> Unit) {
    val c = LT.c
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val activeLedgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val accounts by AppGraph.meta.observeAccounts().collectAsState(emptyList())

    var newLedgerName by remember { mutableStateOf("") }
    var newLedgerCur by remember { mutableStateOf("CNY") }
    var newAccountName by remember { mutableStateOf("") }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item {
            ScreenTitle(
                title = "账本与账户",
                subtitle = "${ledgers.size} 账本 · ${accounts.size} 账户",
                leading = { GlassCircleButton(AppIcon.BACK, onClick = onBack) },
            )
        }

        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                LText("切换账本", 18, FontWeight.Bold)
                Gap(12.dp)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    ledgers.forEach { l ->
                        Tag("${l.name} · ${l.baseCurrency}", l.id == activeLedgerId) {
                            AppGraph.selectLedger(l.id)
                            toast.show("已切换至「${l.name}」")
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                }
                Gap(16.dp)
                Rule()
                Gap(16.dp)
                LText("新建账本", 16, FontWeight.Bold)
                Gap(10.dp)
                LInput(newLedgerName, { newLedgerName = it }, "账本名称（如 旅行、个人）")
                Gap(10.dp)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    AppGraph.supportedCurrencies.forEach { cur ->
                        Tag(cur, newLedgerCur == cur) { newLedgerCur = cur }
                        Spacer(Modifier.width(8.dp))
                    }
                }
                Gap(14.dp)
                Stamp("添加账本", modifier = Modifier.fillMaxWidth()) {
                    val n = newLedgerName.trim()
                    if (n.isNotEmpty()) {
                        scope.launch {
                            val id = AppGraph.meta.addLedger(n, newLedgerCur)
                            AppGraph.selectLedger(id)
                            newLedgerName = ""
                            toast.show("已新建账本「$n」")
                        }
                    }
                }
            }
            Gap(14.dp)
        }

        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                LText("账户列表", 18, FontWeight.Bold)
                Gap(12.dp)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    accounts.forEach { acc ->
                        Tag(acc.name, false) {}
                        Spacer(Modifier.width(8.dp))
                    }
                }
                Gap(16.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LInput(newAccountName, { newAccountName = it }, "新增账户名", modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    Stamp("添加") {
                        val n = newAccountName.trim()
                        if (n.isNotEmpty()) {
                            scope.launch {
                                AppGraph.meta.addAccount(n, "CNY")
                                newAccountName = ""
                                toast.show("已添加账户「$n」")
                            }
                        }
                    }
                }
            }
        }
    }
}
