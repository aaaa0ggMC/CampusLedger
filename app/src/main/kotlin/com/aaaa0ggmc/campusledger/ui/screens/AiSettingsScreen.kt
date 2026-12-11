package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.agent.AiEndpointConfig
import com.aaaa0ggmc.campusledger.agent.AiProvider
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class HeaderRowItem(
    val id: Int,
    val key: String,
    val value: String,
)

/** 独立全屏二级页：AI 助手端点、模型、自定义 Headers 与隐私授权配置。 */
@Composable
fun AiSettingsScreen(onBack: () -> Unit) {
    val c = LT.c
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val initial = remember { AppGraph.aiConfig.value }
    val grants by AppGraph.grantsFlow.collectAsState()

    var provider by remember { mutableStateOf(initial.provider) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(initial.model) }
    var nextHeaderId by remember { mutableIntStateOf(100) }
    var headerRows by remember {
        mutableStateOf(
            initial.customHeaders.entries.mapIndexed { idx, (k, v) -> HeaderRowItem(idx, k, v) },
        )
    }
    var showHeaders by remember { mutableStateOf(false) }
    var headerJsonMode by remember { mutableStateOf(false) }
    var headerJsonText by remember { mutableStateOf("") }
    var agentId by remember { mutableStateOf(initial.agentId) }

    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelFilter by remember { mutableStateOf("") }
    var fetchingModels by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }

    fun rowsToJson(rows: List<HeaderRowItem>): String {
        val obj = JSONObject()
        rows.forEach { r ->
            val k = r.key.trim()
            if (k.isNotEmpty()) obj.put(k, r.value.trim())
        }
        return if (obj.length() == 0) "{\n  \n}" else obj.toString(2)
    }

    fun parseJsonToRows(raw: String): Result<List<HeaderRowItem>> = runCatching {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return@runCatching emptyList()
        val obj = JSONObject(trimmed)
        val list = mutableListOf<HeaderRowItem>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next().trim()
            if (k.isNotEmpty()) {
                val id = nextHeaderId++
                list += HeaderRowItem(id, k, obj.opt(k)?.toString().orEmpty())
            }
        }
        list
    }

    fun currentHeadersMap(): Map<String, String> {
        val rows = if (headerJsonMode) {
            parseJsonToRows(headerJsonText).getOrElse { headerRows }
        } else {
            headerRows
        }
        val headersMap = LinkedHashMap<String, String>()
        rows.forEach { row ->
            val k = row.key.trim()
            if (k.isNotEmpty()) headersMap[k] = row.value.trim()
        }
        return headersMap
    }

    fun buildDraft(): AiEndpointConfig = AiEndpointConfig(
        provider = provider,
        baseUrl = baseUrl.trim().ifBlank { provider.defaultBaseUrl },
        apiKey = apiKey.trim(),
        model = model.trim().ifBlank { provider.defaultModel },
        customHeaders = currentHeadersMap(),
        agentId = agentId.trim().ifBlank { "campus-ai" },
    )

    val effectiveAgentId = agentId.trim().ifBlank { "campus-ai" }
    val activeGrant = grants.firstOrNull { it.agentId == effectiveAgentId && !it.revoked }

    // 任意改动自动防抖保存，离开页面时兜底立即落盘
    var hydrated by remember { mutableStateOf(false) }
    LaunchedEffect(provider, baseUrl, apiKey, model, headerRows, headerJsonMode, headerJsonText, agentId) {
        if (!hydrated) {
            hydrated = true
            return@LaunchedEffect
        }
        delay(220)
        if (!headerJsonMode || parseJsonToRows(headerJsonText).isSuccess) {
            AppGraph.saveAiConfig(buildDraft())
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (!headerJsonMode || parseJsonToRows(headerJsonText).isSuccess) {
                AppGraph.saveAiConfig(buildDraft())
            }
        }
    }

    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item {
            ScreenTitle(
                title = "AI 助手",
                subtitle = "Koog · 已信任用户 CA · 修改自动保存",
                leading = { GlassCircleButton(AppIcon.BACK, onClick = onBack) },
            )
        }

        // 卡片 1：协议与端点
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                LText("协议与端点", 18, FontWeight.Bold)
                Gap(12.dp)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    AiProvider.entries.forEach { p ->
                        Tag(p.label, provider == p) {
                            val wasDefaultUrl = baseUrl.isBlank() || AiProvider.entries.any { it.defaultBaseUrl == baseUrl.trim() }
                            val wasDefaultModel = model.isBlank() || AiProvider.entries.any { it.defaultModel == model.trim() }
                            provider = p
                            if (wasDefaultUrl) baseUrl = p.defaultBaseUrl
                            if (wasDefaultModel) model = p.defaultModel
                            fetchedModels = emptyList()
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                }
                Gap(14.dp)
                LText("Base URL", 13, FontWeight.SemiBold, c.inkSoft)
                Gap(6.dp)
                LInput(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    placeholder = provider.defaultBaseUrl,
                    mono = true,
                    keyboardType = KeyboardType.Uri,
                )
                Gap(12.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LText("API Key", 13, FontWeight.SemiBold, c.inkSoft, modifier = Modifier.weight(1f))
                    LText(
                        text = if (showKey) "隐藏" else "显示",
                        size = 13,
                        weight = FontWeight.SemiBold,
                        color = c.vermilion,
                        modifier = Modifier.pressable { showKey = !showKey },
                    )
                }
                Gap(6.dp)
                LInput(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    placeholder = "sk-...（本地端点可留空）",
                    mono = true,
                    password = !showKey,
                )
            }
            Gap(14.dp)
        }

        // 卡片 2：模型选择与自动拉取
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LText("模型", 18, FontWeight.Bold, modifier = Modifier.weight(1f))
                    Stamp(
                        label = if (fetchingModels) "拉取中…" else "拉取模型",
                        filled = false,
                    ) {
                        if (fetchingModels) return@Stamp
                        fetchingModels = true
                        scope.launch {
                            val res = AppGraph.llmService.fetchModels(buildDraft())
                            fetchingModels = false
                            res.fold(
                                onSuccess = { list ->
                                    fetchedModels = list
                                    if (model.isBlank() && list.isNotEmpty()) model = list.first()
                                    toast.show("已拉取 ${list.size} 个模型")
                                },
                                onFailure = { err ->
                                    toast.show("拉取失败：${err.message?.take(60) ?: "未知错误"}")
                                },
                            )
                        }
                    }
                }
                Gap(10.dp)
                LInput(
                    value = model,
                    onValueChange = { model = it },
                    placeholder = provider.defaultModel,
                    mono = true,
                )
                if (fetchedModels.isNotEmpty()) {
                    Gap(12.dp)
                    if (fetchedModels.size > 12) {
                        LInput(
                            value = modelFilter,
                            onValueChange = { modelFilter = it },
                            placeholder = "筛选模型（共 ${fetchedModels.size} 个）",
                            mono = true,
                        )
                        Gap(10.dp)
                    }
                    val shown = remember(fetchedModels, modelFilter) {
                        val q = modelFilter.trim()
                        val list = if (q.isEmpty()) fetchedModels else fetchedModels.filter { it.contains(q, ignoreCase = true) }
                        list.take(40)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        shown.forEach { m ->
                            Tag(m, model.trim() == m) { model = m }
                            Spacer(Modifier.width(8.dp))
                        }
                    }
                }
            }
            Gap(14.dp)
        }

        // 卡片 3：自定义 Headers（逐项编辑 / JSONObject 互转 + 默认隐藏敏感值）
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LText("自定义 Headers", 18, FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (headerRows.isNotEmpty() || headerJsonMode) {
                        LText(
                            text = if (showHeaders) "隐藏" else "显示",
                            size = 13,
                            weight = FontWeight.SemiBold,
                            color = c.vermilion,
                            modifier = Modifier.pressable { showHeaders = !showHeaders },
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    LText(
                        text = if (headerJsonMode) "逐项" else "JSON",
                        size = 13,
                        weight = FontWeight.SemiBold,
                        color = c.inkSoft,
                        modifier = Modifier.pressable {
                            if (!headerJsonMode) {
                                headerJsonText = rowsToJson(headerRows)
                                headerJsonMode = true
                            } else {
                                parseJsonToRows(headerJsonText).fold(
                                    onSuccess = { parsed ->
                                        headerRows = parsed
                                        headerJsonMode = false
                                    },
                                    onFailure = { toast.show("JSON 格式有误，请检查括号与引号") },
                                )
                            }
                        },
                    )
                    if (!headerJsonMode) {
                        Spacer(Modifier.width(12.dp))
                        Stamp(label = "添加", filled = false) {
                            val id = nextHeaderId++
                            headerRows = headerRows + HeaderRowItem(id, "", "")
                        }
                    }
                }

                if (headerJsonMode) {
                    Gap(10.dp)
                    val boxShape = RoundedCornerShape(16.dp)
                    if (!showHeaders) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(boxShape)
                                .background(c.glassSurfaceSoft, boxShape)
                                .border(1.dp, c.glassBorderTop.copy(alpha = 0.55f), boxShape)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LText(
                                text = "JSON 内容已隐藏（含 ${headerRows.count { it.key.isNotBlank() }} 项），点击右上角「显示」编辑",
                                size = 13,
                                color = c.inkSoft,
                            )
                        }
                    } else {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 110.dp)
                                .clip(boxShape)
                                .background(c.glassSurfaceSoft, boxShape)
                                .border(1.dp, c.glassBorderTop.copy(alpha = 0.55f), boxShape)
                                .padding(14.dp),
                        ) {
                            if (headerJsonText.isEmpty()) {
                                LText("{\n  \"X-Custom-Header\": \"...\"\n}", 13, color = c.inkSoft, mono = true)
                            }
                            BasicTextField(
                                value = headerJsonText,
                                onValueChange = { headerJsonText = it },
                                textStyle = TextStyle(
                                    color = c.ink,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 19.sp,
                                ),
                                cursorBrush = SolidColor(c.vermilion),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else if (headerRows.isEmpty()) {
                    Gap(8.dp)
                    LText("暂无自定义 Header，可点击「添加」逐项配置或切换「JSON」导入", 13, color = c.inkSoft)
                } else {
                    Gap(12.dp)
                    headerRows.forEachIndexed { idx, row ->
                        if (idx > 0) {
                            Gap(12.dp)
                            Rule()
                            Gap(12.dp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LInput(
                                value = row.key,
                                onValueChange = { nk ->
                                    headerRows = headerRows.map { if (it.id == row.id) it.copy(key = nk) else it }
                                },
                                placeholder = "Header 名称（如 X-Custom-Header）",
                                mono = true,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier
                                    .pressable { headerRows = headerRows.filterNot { it.id == row.id } }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.vermilionSoft, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                            ) {
                                LText("删除", 13, FontWeight.SemiBold, c.vermilion)
                            }
                        }
                        Gap(8.dp)
                        LInput(
                            value = row.value,
                            onValueChange = { nv ->
                                headerRows = headerRows.map { if (it.id == row.id) it.copy(value = nv) else it }
                            },
                            placeholder = "Header 值（默认隐藏）",
                            mono = true,
                            password = !showHeaders,
                        )
                    }
                }
            }
            Gap(14.dp)
        }

        // 卡片 4：隐私授权绑定
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LText("账本隐私授权", 18, FontWeight.Bold, modifier = Modifier.weight(1f))
                    val badgeShape = RoundedCornerShape(50)
                    Box(
                        Modifier
                            .clip(badgeShape)
                            .background(if (activeGrant != null) c.incomeSoft else c.vermilionSoft, badgeShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        LText(
                            text = if (activeGrant != null) "已授权" else "未授权",
                            size = 12,
                            weight = FontWeight.SemiBold,
                            color = if (activeGrant != null) c.income else c.vermilion,
                        )
                    }
                }
                Gap(10.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LInput(
                        value = agentId,
                        onValueChange = { agentId = it },
                        placeholder = "campus-ai",
                        mono = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Stamp(label = if (activeGrant != null) "刷新授权" else "一键授权", filled = activeGrant == null) {
                        scope.launch {
                            AppGraph.ensureBuiltInAiGrant(effectiveAgentId)
                            toast.show("已为 $effectiveAgentId 授予脱敏读取权限")
                        }
                    }
                }
            }
            Gap(18.dp)
        }

        // 底部测试连接按钮（配置修改已自动即时保存）
        item {
            Stamp(
                label = if (testing) "测试中…" else "测试连接",
                filled = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                if (testing) return@Stamp
                testing = true
                scope.launch {
                    val res = AppGraph.llmService.testConnection(buildDraft())
                    testing = false
                    res.fold(
                        onSuccess = { msg -> toast.show(msg) },
                        onFailure = { err -> toast.show("连接失败：${err.message?.take(60) ?: "未知错误"}") },
                    )
                }
            }
        }
    }
}
