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
import com.aaaa0ggmc.campusledger.agent.AgentGrant
import com.aaaa0ggmc.campusledger.agent.AmountPrecision
import com.aaaa0ggmc.campusledger.agent.DisclosureLevel
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.fmtDateTime
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch

/** 独立全屏二级页：Agent 与隐私网关。 */
@Composable
fun AgentPrivacyScreen(onBack: () -> Unit) {
    val c = LT.c
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val grants by AppGraph.grantsFlow.collectAsState()
    val audits by AppGraph.auditLog.observe(null).collectAsState(emptyList())
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val activeLedgerId by AppGraph.activeLedgerId.collectAsState()

    var subTab by remember { mutableStateOf(0) } // 0: 授权, 1: 审计日志
    var agentName by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(DisclosureLevel.MASKED) }
    var precision by remember { mutableStateOf(AmountPrecision.YUAN) }
    var daysWindow by remember { mutableStateOf("30") }
    var maxRows by remember { mutableStateOf("20") }
    var testOutput by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item {
            ScreenTitle(
                title = "Agent 隐私",
                subtitle = "${grants.count { !it.revoked }} 已授权 · ${audits.size} 条审计",
                leading = { GlassCircleButton(AppIcon.BACK, onClick = onBack) },
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Tag("授权 (${grants.count { !it.revoked }})", subTab == 0) { subTab = 0 }
                Tag("审计日志 (${audits.size})", subTab == 1) { subTab = 1 }
            }
            Gap(14.dp)
        }

        item {
            AnimatedContent(
                targetState = subTab,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    slideInHorizontally(spring(dampingRatio = 0.76f, stiffness = 320f)) { it * dir }
                        .togetherWith(slideOutHorizontally(spring(dampingRatio = 0.88f, stiffness = 360f)) { -it * dir })
                },
                label = "agentSubTab",
            ) { currentSub ->
                if (currentSub == 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            corner = 26.dp,
                            contentPadding = PaddingValues(18.dp),
                        ) {
                            LText("新增授权", 18, FontWeight.Bold)
                            Gap(10.dp)
                            LInput(agentName, { agentName = it }, "Agent 标识（如 assistant-daily）", mono = true)
                            Gap(12.dp)
                            LText("披露等级", 13, color = c.inkSoft)
                            Gap(6.dp)
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                Tag("仅分类聚合", level == DisclosureLevel.AGGREGATE_ONLY) { level = DisclosureLevel.AGGREGATE_ONLY }
                                Spacer(Modifier.width(8.dp))
                                Tag("脱敏逐笔", level == DisclosureLevel.MASKED) { level = DisclosureLevel.MASKED }
                                Spacer(Modifier.width(8.dp))
                                Tag("原文逐笔", level == DisclosureLevel.FULL) { level = DisclosureLevel.FULL }
                            }
                            Gap(12.dp)
                            LText("金额精度", 13, color = c.inkSoft)
                            Gap(6.dp)
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                Tag("区间", precision == AmountPrecision.RANGE) { precision = AmountPrecision.RANGE }
                                Spacer(Modifier.width(8.dp))
                                Tag("取整到元", precision == AmountPrecision.YUAN) { precision = AmountPrecision.YUAN }
                                Spacer(Modifier.width(8.dp))
                                Tag("精确到分", precision == AmountPrecision.EXACT) { precision = AmountPrecision.EXACT }
                            }
                            Gap(12.dp)
                            Row {
                                LInput(
                                    daysWindow,
                                    { daysWindow = it },
                                    "近 N 天",
                                    modifier = Modifier.weight(1f),
                                    mono = true,
                                    keyboardType = KeyboardType.Number,
                                )
                                Spacer(Modifier.width(12.dp))
                                LInput(
                                    maxRows,
                                    { maxRows = it },
                                    "条数预算",
                                    modifier = Modifier.weight(1f),
                                    mono = true,
                                    keyboardType = KeyboardType.Number,
                                )
                            }
                            Gap(14.dp)
                            Stamp("授予权限", modifier = Modifier.fillMaxWidth()) {
                                val id = agentName.trim()
                                if (id.isNotEmpty()) {
                                    val now = AppGraph.clock.nowMillis()
                                    val days = (daysWindow.toLongOrNull() ?: 30L).coerceIn(1L, 3650L)
                                    val rows = (maxRows.toIntOrNull() ?: 20).coerceIn(1, 500)
                                    val ledgerIds = ledgers.map { it.id }.toSet().ifEmpty { setOf(activeLedgerId) }
                                    scope.launch {
                                        AppGraph.saveGrant(
                                            AgentGrant(
                                                agentId = id,
                                                ledgerIds = ledgerIds,
                                                level = level,
                                                fromMillis = now - days * 86_400_000L,
                                                toMillis = now + 365L * 86_400_000L,
                                                amountPrecision = precision,
                                                maxRows = rows,
                                                expiresAtMillis = null,
                                                revoked = false,
                                            ),
                                        )
                                        agentName = ""
                                        toast.show("已为 $id 授权")
                                    }
                                }
                            }
                        }

                        GlassCard(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            corner = 26.dp,
                            contentPadding = PaddingValues(18.dp),
                        ) {
                            LText("已配置 Agent", 18, FontWeight.Bold)
                            Gap(10.dp)
                            if (grants.isEmpty()) {
                                LText("暂无授权", 14, color = c.inkSoft)
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    grants.forEach { g ->
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(c.glassSurfaceSoft)
                                                .padding(14.dp),
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                LText(g.agentId, 15, FontWeight.Bold, mono = true, modifier = Modifier.weight(1f))
                                                LText(
                                                    if (g.revoked) "已撤销" else "${g.level.name} · ${g.amountPrecision.name}",
                                                    12,
                                                    color = if (g.revoked) c.vermilion else c.income,
                                                    mono = true,
                                                )
                                            }
                                            Gap(4.dp)
                                            LText("条数预算 ${g.maxRows} · 可见账本 ${g.ledgerIds.size} 个", 12, color = c.inkSoft)
                                            Gap(10.dp)
                                            Row {
                                                Tag("模拟查询", false) {
                                                    scope.launch {
                                                        val now = AppGraph.clock.nowMillis()
                                                        val res = AppGraph.agentGateway.query(
                                                            agentId = g.agentId,
                                                            ledgerId = activeLedgerId,
                                                            fromMillis = now - 30L * 86_400_000L,
                                                            toMillis = now + 86_400_000L,
                                                            limit = 5,
                                                        )
                                                        testOutput = res.fold(
                                                            onSuccess = { r ->
                                                                "放行：返回 ${r.entries.size} 笔 / ${r.aggregates.size} 组聚合，剩余预算 ${r.budgetRemaining}"
                                                            },
                                                            onFailure = { e -> "已拦截：${e.message}" },
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                if (!g.revoked) {
                                                    Tag("撤销", false) {
                                                        scope.launch {
                                                            AppGraph.revokeGrant(g.agentId)
                                                            toast.show("已撤销 ${g.agentId}")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            testOutput?.let {
                                Gap(12.dp)
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(c.glassSurfaceSoft)
                                        .padding(14.dp),
                                ) {
                                    LText(it, 13, mono = true)
                                }
                            }
                        }
                    }
                } else {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        corner = 26.dp,
                        contentPadding = PaddingValues(18.dp),
                    ) {
                        if (audits.isEmpty()) {
                            LText("暂无访问记录", 15, color = c.inkSoft)
                        } else {
                            audits.take(30).forEachIndexed { idx, rec ->
                                if (idx > 0) Rule(Modifier.padding(vertical = 8.dp))
                                Column(Modifier.fillMaxWidth()) {
                                    Row {
                                        LText(rec.agentId, 14, FontWeight.Bold, mono = true, modifier = Modifier.weight(1f))
                                        LText(fmtDateTime(rec.atMillis), 12, color = c.inkSoft, mono = true)
                                    }
                                    Gap(3.dp)
                                    LText(rec.detail, 12, color = c.inkSoft, mono = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
