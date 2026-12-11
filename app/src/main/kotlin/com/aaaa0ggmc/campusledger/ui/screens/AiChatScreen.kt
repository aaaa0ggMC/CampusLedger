package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.agent.AiChatMessage
import com.aaaa0ggmc.campusledger.agent.AiToolTrace
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch

private sealed interface ChatTimelineItem {
    val id: String
    data class UserMsg(override val id: String, val content: String) : ChatTimelineItem
    data class ToolStep(override val id: String, val trace: AiToolTrace) : ChatTimelineItem
    data class AssistantMsg(override val id: String, val content: String) : ChatTimelineItem
}

/** AI 助手主对话页：紧凑顶栏（左配置 / 右会话）+ 内嵌 Tool-Use + 原生 Markdown + 长按复制菜单。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AiChatScreen(onOpenSettings: () -> Unit) {
    val c = LT.c
    val toast = LocalToast.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val cfg by AppGraph.aiConfig.collectAsState()
    val grants by AppGraph.grantsFlow.collectAsState()
    val sessions by AppGraph.aiSessions.collectAsState()
    val activeSessionId by AppGraph.activeAiSessionId.collectAsState()

    val hasGrant = grants.any { it.agentId == cfg.agentId.ifBlank { "campus-ai" } && !it.revoked }

    var history by remember { mutableStateOf<List<AiChatMessage>>(emptyList()) }
    var timeline by remember { mutableStateOf<List<ChatTimelineItem>>(emptyList()) }
    var nextId by remember { mutableIntStateOf(1) }
    var input by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var showSessions by remember { mutableStateOf(false) }
    var menuMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // (isUser, content)
    val listState = rememberLazyListState()

    // 切换或恢复会话时重建消息流与内嵌 Tool-Use 卡片
    LaunchedEffect(activeSessionId) {
        if (running) return@LaunchedEffect
        val session = sessions.firstOrNull { it.id == activeSessionId }
        val msgs = session?.messages.orEmpty()
        history = msgs
        val rebuilt = mutableListOf<ChatTimelineItem>()
        msgs.forEachIndexed { idx, m ->
            if (m.role == "user") {
                rebuilt += ChatTimelineItem.UserMsg("u_${activeSessionId}_$idx", m.content)
            } else {
                m.traces.forEachIndexed { tIdx, tr ->
                    rebuilt += ChatTimelineItem.ToolStep("t_${activeSessionId}_${idx}_$tIdx", tr)
                }
                rebuilt += ChatTimelineItem.AssistantMsg("a_${activeSessionId}_$idx", m.content)
            }
        }
        timeline = rebuilt
    }

    fun scrollToBottom() {
        scope.launch {
            val total = timeline.size + (if (running) 1 else 0) + 1
            listState.animateScrollToItem(total.coerceAtLeast(0))
        }
    }

    fun send(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || running) return
        val nextHistory = history + AiChatMessage(role = "user", content = trimmed)
        history = nextHistory
        timeline = timeline + ChatTimelineItem.UserMsg("u_${nextId++}", trimmed)
        input = ""
        running = true
        statusText = "思考中…"
        scrollToBottom()

        scope.launch {
            val res = AppGraph.aiLoop.run(
                config = cfg,
                history = nextHistory,
                onStatus = { statusText = it },
                onTrace = { trace ->
                    timeline = timeline + ChatTimelineItem.ToolStep("t_${nextId++}", trace)
                    scrollToBottom()
                },
            )
            running = false
            statusText = ""
            res.fold(
                onSuccess = { out ->
                    val updated = history + AiChatMessage(role = "assistant", content = out.reply, traces = out.traces)
                    history = updated
                    timeline = timeline + ChatTimelineItem.AssistantMsg("a_${nextId++}", out.reply)
                    AppGraph.saveAiSessionMessages(updated)
                },
                onFailure = { err ->
                    val reason = err.message ?: "请求失败"
                    val errText = "请求出错：$reason"
                    val updated = history + AiChatMessage(role = "assistant", content = errText)
                    history = updated
                    timeline = timeline + ChatTimelineItem.AssistantMsg("e_${nextId++}", errText)
                    AppGraph.saveAiSessionMessages(updated)
                    toast.show("AI 调用失败")
                },
            )
            scrollToBottom()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding(),
    ) {
        // 紧凑单行顶栏：不浪费顶部空间，左侧模型胶囊直达配置，右侧清空/配置
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val pillShape = RoundedCornerShape(50)
            Row(
                Modifier
                    .weight(1f, fill = false)
                    .pressable(onOpenSettings)
                    .clip(pillShape)
                    .background(c.glassSurface, pillShape)
                    .border(1.dp, c.glassBorderTop.copy(alpha = 0.65f), pillShape)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VectorIcon(AppIcon.CAT_SPARKLE, tint = c.vermilion, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                LText(
                    text = cfg.model.ifBlank { cfg.provider.label },
                    size = 13,
                    weight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            if (timeline.isNotEmpty() && !running) {
                Box(
                    Modifier
                        .pressable {
                            AppGraph.newAiSession()
                            history = emptyList()
                            timeline = emptyList()
                            toast.show("已新建对话")
                        }
                        .clip(pillShape)
                        .background(c.glassSurface, pillShape)
                        .border(1.dp, c.glassBorderTop.copy(alpha = 0.6f), pillShape)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    LText("新对话", 13, FontWeight.Medium, c.inkSoft)
                }
                Spacer(Modifier.width(8.dp))
            }
            Box(
                Modifier
                    .pressable { showSessions = true }
                    .clip(pillShape)
                    .background(c.vermilionSoft, pillShape)
                    .border(1.dp, c.vermilion.copy(alpha = 0.28f), pillShape)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                LText(
                    text = if (sessions.isNotEmpty()) "会话 · ${sessions.size}" else "会话",
                    size = 13,
                    weight = FontWeight.SemiBold,
                    color = c.vermilion,
                )
            }
        }

        if (!hasGrant) {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 22.dp,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconBadge(AppIcon.SHIELD, tint = c.vermilion, size = 36.dp, iconSize = 19.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        LText("尚未授予账本读取权限", 14, FontWeight.SemiBold)
                        LText("授权后 AI 可经隐私网关查询脱敏流水", 12, color = c.inkSoft)
                    }
                    Spacer(Modifier.width(8.dp))
                    Stamp("授权") {
                        scope.launch {
                            AppGraph.ensureBuiltInAiGrant(cfg.agentId)
                            toast.show("已授予内置 AI 隐私权限")
                        }
                    }
                }
            }
            Gap(8.dp)
        }

        // 消息流（上下柔和渐隐边缘 + 内嵌可展开 Tool-Use 时间线 + Markdown 渲染）
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val fadePx = 16.dp.toPx().coerceAtMost(size.height / 6f)
                    if (fadePx > 0f) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                (fadePx / size.height) to Color.Black,
                                (1f - fadePx / size.height) to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                },
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (timeline.isEmpty()) {
                item {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        corner = 26.dp,
                        contentPadding = PaddingValues(20.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconBadge(AppIcon.CAT_SPARKLE, tint = c.vermilion, size = 44.dp, iconSize = 23.dp)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                LText("账本智能助手", 18, FontWeight.Bold)
                                Gap(2.dp)
                                LText("直连你的模型端点，数据经隐私网关脱敏保护", 13, color = c.inkSoft)
                            }
                        }
                        Gap(16.dp)
                        val prompts = listOf(
                            "分析我本月各类支出占比，给两条省钱建议",
                            "最近 7 天一共花了多少钱？哪笔最大？",
                            "列出我所有账本并对比近期消费",
                        )
                        prompts.forEachIndexed { idx, p ->
                            if (idx > 0) Gap(8.dp)
                            val itemShape = RoundedCornerShape(16.dp)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .pressable { send(p) }
                                    .clip(itemShape)
                                    .background(c.glassSurfaceSoft, itemShape)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LText(p, 14, FontWeight.Medium, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                VectorIcon(AppIcon.CHEVRON_RIGHT, tint = c.inkSoft, size = 16.dp)
                            }
                        }
                    }
                }
            } else {
                items(timeline, key = { it.id }) { item ->
                    when (item) {
                        is ChatTimelineItem.UserMsg -> {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                                val bubbleShape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp)
                                Box(
                                    Modifier
                                        .widthIn(max = 300.dp)
                                        .clip(bubbleShape)
                                        .background(c.vermilion, bubbleShape)
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuMessage = true to item.content
                                            },
                                        )
                                        .padding(horizontal = 16.dp, vertical = 11.dp),
                                ) {
                                    LText(item.content, 15, color = c.onVermilion)
                                }
                            }
                        }

                        is ChatTimelineItem.ToolStep -> {
                            InlineToolCard(item.trace)
                        }

                        is ChatTimelineItem.AssistantMsg -> {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                                GlassCard(
                                    modifier = Modifier
                                        .widthIn(max = 340.dp)
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuMessage = false to item.content
                                            },
                                        ),
                                    corner = 22.dp,
                                    contentPadding = PaddingValues(15.dp),
                                ) {
                                    MarkdownText(markdown = item.content)
                                }
                            }
                        }
                    }
                }
            }

            if (running) {
                item(key = "running_status") {
                    GlassCard(
                        corner = 18.dp,
                        soft = true,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VectorIcon(AppIcon.CAT_SPARKLE, tint = c.vermilion, size = 15.dp)
                            Spacer(Modifier.width(8.dp))
                            LText(statusText.ifBlank { "思考中…" }, 13, FontWeight.Medium, c.inkSoft)
                        }
                    }
                }
            }

            item(key = "bottom_anchor") { Spacer(Modifier.height(4.dp)) }
        }

        // 底部毛玻璃输入条（避让悬浮底栏）
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 116.dp),
            corner = 24.dp,
            strong = true,
            contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(vertical = 6.dp)) {
                    if (input.isEmpty()) {
                        LText("问问 AI 你的账本…", 15, color = c.inkSoft)
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        textStyle = TextStyle(color = c.ink, fontSize = 15.sp),
                        cursorBrush = SolidColor(c.vermilion),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Stamp(label = if (running) "…" else "发送", filled = input.isNotBlank() && !running) {
                    send(input)
                }
            }
        }
    }

    if (showSessions) {
        PaperOverlay(onDismiss = { showSessions = false }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LText("会话记录", 20, FontWeight.Bold, modifier = Modifier.weight(1f))
                Stamp(label = "新对话", filled = true) {
                    AppGraph.newAiSession()
                    history = emptyList()
                    timeline = emptyList()
                    showSessions = false
                }
            }
            Gap(14.dp)
            if (sessions.isEmpty()) {
                LText("暂无历史会话，开始提问后会自动保存", 14, color = c.inkSoft)
                Gap(12.dp)
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sessions.take(15).forEach { s ->
                        val active = s.id == activeSessionId
                        val rowShape = RoundedCornerShape(16.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .pressable {
                                    AppGraph.selectAiSession(s.id)
                                    showSessions = false
                                }
                                .clip(rowShape)
                                .background(if (active) c.vermilionSoft else c.glassSurfaceSoft, rowShape)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                LText(
                                    text = s.title,
                                    size = 15,
                                    weight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) c.vermilion else c.ink,
                                    maxLines = 1,
                                )
                                Gap(2.dp)
                                LText("${s.messages.size} 条消息", 12, color = c.inkSoft)
                            }
                            Spacer(Modifier.width(8.dp))
                            LText(
                                text = "删除",
                                size = 12,
                                weight = FontWeight.SemiBold,
                                color = c.inkSoft,
                                modifier = Modifier
                                    .pressable {
                                        AppGraph.deleteAiSession(s.id)
                                        toast.show("已删除会话")
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    menuMessage?.let { (isUser, content) ->
        val plainText = remember(content) { stripMarkdownForPlain(content) }
        PaperOverlay(onDismiss = { menuMessage = null }) {
            LText(if (isUser) "消息操作" else "回复操作", 19, FontWeight.Bold)
            Gap(6.dp)
            LText(
                text = plainText.replace(Regex("\\s+"), " ").trim(),
                size = 13,
                color = c.inkSoft,
                maxLines = 2,
            )
            Gap(14.dp)
            val rowShape = RoundedCornerShape(16.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable {
                        clipboard.setText(AnnotatedString(content))
                        menuMessage = null
                        toast.show("已复制到剪贴板")
                    }
                    .clip(rowShape)
                    .background(c.vermilionSoft, rowShape)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LText(
                    text = if (isUser) "复制消息" else "复制全部内容（Markdown）",
                    size = 15,
                    weight = FontWeight.SemiBold,
                    color = c.vermilion,
                    modifier = Modifier.weight(1f),
                )
            }
            if (!isUser) {
                Gap(8.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable {
                            clipboard.setText(AnnotatedString(plainText))
                            menuMessage = null
                            toast.show("已复制纯文本")
                        }
                        .clip(rowShape)
                        .background(c.glassSurfaceSoft, rowShape)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LText("复制纯文本", 15, FontWeight.Medium, modifier = Modifier.weight(1f))
                }
            } else if (!running) {
                Gap(8.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable {
                            menuMessage = null
                            send(content)
                        }
                        .clip(rowShape)
                        .background(c.glassSurfaceSoft, rowShape)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LText("重新发送", 15, FontWeight.Medium, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** 嵌入消息流的轻量可展开 Tool-Use 卡片。 */
@Composable
private fun InlineToolCard(trace: AiToolTrace) {
    val c = LT.c
    var expanded by remember { mutableStateOf(false) }
    val tint = if (trace.ok) c.income else c.vermilion
    val softBg = if (trace.ok) c.incomeSoft else c.vermilionSoft
    val title = when (trace.toolName) {
        "get_context" -> "读取账本上下文"
        "list_ledgers" -> "列出全部账本"
        "query_ledger" -> "隐私网关查询流水"
        else -> trace.toolName
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .pressable { expanded = !expanded },
        corner = 18.dp,
        soft = true,
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(softBg),
                contentAlignment = Alignment.Center,
            ) {
                VectorIcon(
                    icon = if (trace.ok) AppIcon.CHECK else AppIcon.SHIELD,
                    tint = tint,
                    size = 14.dp,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                LText(title, 13, FontWeight.SemiBold, maxLines = 1)
                LText(trace.summary, 12, color = c.inkSoft, maxLines = 1)
            }
            if (trace.arguments.isNotBlank() || trace.resultPreview.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                LText(if (expanded) "收起" else "详情", 11, FontWeight.SemiBold, tint)
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column(Modifier.padding(top = 8.dp)) {
                Rule()
                Gap(6.dp)
                if (trace.arguments.isNotBlank() && trace.arguments != "{}") {
                    LText("参数：${trace.arguments}", 11, color = c.inkSoft, mono = true)
                    Gap(4.dp)
                }
                if (trace.resultPreview.isNotBlank()) {
                    LText(trace.resultPreview, 11, color = c.inkSoft, mono = true, maxLines = 8)
                }
            }
        }
    }
}

private fun stripMarkdownForPlain(raw: String): String = raw
    .replace(Regex("```[a-zA-Z0-9_-]*\\n?"), "")
    .replace("```", "")
    .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
    .replace(Regex("(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)"), "$1")
    .replace(Regex("~~(.+?)~~"), "$1")
    .replace(Regex("`([^`]+)`"), "$1")
    .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
    .replace(Regex("(?m)^#{1,4}\\s+"), "")
    .replace(Regex("(?m)^[-*•]\\s+"), "")
    .replace(Regex("(?m)^>\\s?"), "")
    .trim()
