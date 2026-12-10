package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
fun AgentPrivacyOverlay(onDismiss: () -> Unit) {
    val c = LT.c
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

    PaperOverlay(onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LText("Agent 与隐私网关", 18, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
                Tag("授权(${grants.count { !it.revoked }})", subTab == 0) { subTab = 0 }
                Spacer(Modifier.width(6.dp))
                Tag("审计(${audits.size})", subTab == 1) { subTab = 1 }
            }
            Gap(10.dp)

            if (subTab == 0) {
                LText("新增 / 更新 Agent 授权", 14, FontWeight.Bold, serif = true)
                Gap(4.dp)
                LInput(agentName, { agentName = it }, "Agent 标识（如 assistant-daily）", mono = true)
                Gap(8.dp)
                LText("披露等级", 12, color = c.inkSoft)
                Gap(4.dp)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Tag("仅分类聚合", level == DisclosureLevel.AGGREGATE_ONLY) { level = DisclosureLevel.AGGREGATE_ONLY }
                    Spacer(Modifier.width(6.dp))
                    Tag("脱敏逐笔", level == DisclosureLevel.MASKED) { level = DisclosureLevel.MASKED }
                    Spacer(Modifier.width(6.dp))
                    Tag("原文逐笔", level == DisclosureLevel.FULL) { level = DisclosureLevel.FULL }
                }
                Gap(8.dp)
                LText("金额精度", 12, color = c.inkSoft)
                Gap(4.dp)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Tag("区间", precision == AmountPrecision.RANGE) { precision = AmountPrecision.RANGE }
                    Spacer(Modifier.width(6.dp))
                    Tag("取整到元", precision == AmountPrecision.YUAN) { precision = AmountPrecision.YUAN }
                    Spacer(Modifier.width(6.dp))
                    Tag("精确到分", precision == AmountPrecision.EXACT) { precision = AmountPrecision.EXACT }
                }
                Gap(8.dp)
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
                        "会话条数预算",
                        modifier = Modifier.weight(1f),
                        mono = true,
                        keyboardType = KeyboardType.Number,
                    )
                }
                Gap(10.dp)
                Stamp("授予权限") {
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
                            testOutput = "已为 $id 授权（$level / $precision / 预算 $rows 条）"
                        }
                    }
                }

                Gap(14.dp)
                Rule()
                Gap(10.dp)
                LText("已配置 Agent", 14, FontWeight.Bold, serif = true)
                Gap(6.dp)
                if (grants.isEmpty()) {
                    LText("暂无授权，所有外部 Agent 默认拒绝访问。", 12, color = c.inkSoft)
                } else {
                    grants.forEach { g ->
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                .border(1.dp, c.rule).padding(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LText(g.agentId, 14, FontWeight.Bold, mono = true, modifier = Modifier.weight(1f))
                                LText(
                                    if (g.revoked) "已撤销" else "${g.level.name} · ${g.amountPrecision.name}",
                                    11,
                                    color = if (g.revoked) c.vermilion else c.income,
                                    mono = true,
                                )
                            }
                            LText("条数预算 ${g.maxRows} · 可见账本 ${g.ledgerIds.size} 个", 11, color = c.inkSoft)
                            Gap(6.dp)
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
                                            testOutput = "已撤销 ${g.agentId} 的授权"
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                testOutput?.let {
                    Gap(8.dp)
                    Box(Modifier.fillMaxWidth().background(c.paperDeep).padding(10.dp)) {
                        LText(it, 12, mono = true)
                    }
                }
            } else {
                if (audits.isEmpty()) {
                    LText("暂无 Agent 访问记录。", 13, color = c.inkSoft)
                } else {
                    audits.take(30).forEach { rec ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Row {
                                LText(rec.agentId, 13, FontWeight.Bold, mono = true, modifier = Modifier.weight(1f))
                                LText(fmtDateTime(rec.atMillis), 11, color = c.inkSoft, mono = true)
                            }
                            LText(rec.detail, 11, color = c.inkSoft, mono = true)
                        }
                        Rule()
                    }
                }
            }

            Gap(14.dp)
            Stamp("关闭", onClick = onDismiss)
        }
    }
}
