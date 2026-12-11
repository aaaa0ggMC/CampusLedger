package com.aaaa0ggmc.campusledger.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.core.*
import com.aaaa0ggmc.campusledger.ui.*
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ImportPreview(
    val sourceName: String,
    val items: List<ImportedEntry>,
)

private data class LastBatch(
    val sourceName: String,
    val inserted: Int,
    val skipped: Int,
    val dedupKeys: Set<String>,
    val minMillis: Long,
    val maxMillis: Long,
)

/** 账单导入：清爽极简列表，详细原理与去重规则收录于「使用指南」。 */
@Composable
fun ImportScreen(onBack: () -> Unit = {}) {
    val c = LT.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ledgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val cats by AppGraph.meta.observeCategories().collectAsState(emptyList())
    val currentLedger = ledgers.firstOrNull { it.id == ledgerId } ?: ledgers.firstOrNull()
    val baseCur = currentLedger?.baseCurrency ?: "CNY"
    val hustConn by AppGraph.hust.state.collectAsState()

    var pendingSource by remember { mutableStateOf<Pair<String, ImportSource>?>(null) }
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var lastBatch by remember { mutableStateOf<LastBatch?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var showHustOverlay by remember { mutableStateOf(false) }
    var showNotifyInfo by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val src = pendingSource ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        statusMsg = "正在解析 ${src.first}…"
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null) {
                statusMsg = "无法读取文件"
                return@launch
            }
            val parsed = withContext(Dispatchers.Default) { src.second.load(bytes) }
            parsed.onSuccess { list ->
                if (list.isEmpty()) {
                    statusMsg = "${src.first}：未解析到有效记录"
                } else {
                    statusMsg = null
                    preview = ImportPreview(src.first, list)
                }
            }.onFailure { err ->
                statusMsg = "${src.first} 解析失败：${err.message ?: "格式不支持"}"
            }
        }
    }

    fun commitPreview(p: ImportPreview) {
        scope.launch {
            var inserted = 0
            var skipped = 0
            val insertedKeys = LinkedHashSet<String>()
            var minT = Long.MAX_VALUE
            var maxT = Long.MIN_VALUE
            val targetLedgerId = currentLedger?.id ?: ledgerId

            for (item in p.items) {
                val catId = matchCategory(item, cats)
                val rate = if (item.amount.currency == baseCur) 1.0
                else (AppGraph.rates.rate(item.amount.currency, baseCur) ?: 1.0)
                val baseMinor = convertMinor(item.amount.minor, item.amount.currency, baseCur, rate)
                val ok = AppGraph.entries.addIfAbsent(
                    Entry(
                        id = 0,
                        ledgerId = targetLedgerId,
                        kind = item.kind,
                        original = item.amount,
                        base = Money(baseMinor, baseCur),
                        rateSnapshot = rate,
                        categoryId = catId,
                        accountId = null,
                        merchant = item.merchant,
                        note = item.note,
                        epochMillis = item.epochMillis,
                        source = item.source,
                        status = EntryStatus.CONFIRMED,
                        dedupKey = item.dedupKey,
                        subscriptionId = null,
                        deleted = false,
                        revision = 0,
                    ),
                )
                if (ok) {
                    inserted++
                    insertedKeys += item.dedupKey
                    if (item.epochMillis < minT) minT = item.epochMillis
                    if (item.epochMillis > maxT) maxT = item.epochMillis
                } else {
                    skipped++
                }
            }
            preview = null
            lastBatch = if (inserted > 0) LastBatch(p.sourceName, inserted, skipped, insertedKeys, minT, maxT + 1) else null
            statusMsg = "${p.sourceName}：导入 $inserted 笔，跳过重复 $skipped 笔"
        }
    }

    fun undoBatch(b: LastBatch) {
        scope.launch {
            val existing = AppGraph.entries.observeEntries(currentLedger?.id ?: ledgerId, b.minMillis, b.maxMillis).first()
            var undone = 0
            existing.filter { it.dedupKey != null && it.dedupKey in b.dedupKeys }.forEach {
                AppGraph.entries.softDelete(it.id)
                undone++
            }
            lastBatch = null
            statusMsg = "已撤销 $undone 笔"
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 36.dp),
        ) {
            item {
                ScreenTitle(
                    title = "账单导入",
                    subtitle = "${currentLedger?.name ?: "校园"} · $baseCur",
                    leading = { GlassCircleButton(AppIcon.BACK, onClick = onBack) },
                )
            }

            item {
                AnimatedVisibility(
                    visible = statusMsg != null || lastBatch != null,
                    enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                ) {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        corner = 22.dp,
                        strong = true,
                        contentPadding = PaddingValues(18.dp),
                    ) {
                        statusMsg?.let { LText(it, 14, FontWeight.Medium, color = c.ink) }
                        lastBatch?.let { b ->
                            Gap(10.dp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LText("${b.sourceName} 本批导入", 13, color = c.inkSoft, modifier = Modifier.weight(1f))
                                Stamp("整批撤销", filled = false) { undoBatch(b) }
                            }
                        }
                    }
                }
            }

            item {
                SourceCardRow(
                    icon = AppIcon.FILE_CSV,
                    tint = Color(0xFF1677FF),
                    name = "支付宝账单",
                    meta = "CSV",
                    state = "选择文件",
                ) {
                    pendingSource = "支付宝" to AppGraph.alipaySource
                    picker.launch(arrayOf("text/*", "text/csv", "application/octet-stream", "*/*"))
                }
            }
            item {
                SourceCardRow(
                    icon = AppIcon.FILE_SHEET,
                    tint = Color(0xFF07C160),
                    name = "微信账单",
                    meta = "XLSX",
                    state = "选择文件",
                ) {
                    pendingSource = "微信" to AppGraph.wechatSource
                    picker.launch(
                        arrayOf(
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/octet-stream",
                            "*/*",
                        ),
                    )
                }
            }
            item {
                SourceCardRow(
                    icon = AppIcon.SCHOOL,
                    tint = c.vermilion,
                    name = "HUST 校园卡",
                    meta = if (hustConn.connected) "已连接" else "CAS 登录",
                    state = if (hustConn.connected) "同步" else "登录",
                ) { showHustOverlay = true }
            }
            item {
                SourceCardRow(
                    icon = AppIcon.BELL,
                    tint = c.gold,
                    name = "通知读取",
                    meta = "默认关闭",
                    state = "权限",
                ) { showNotifyInfo = true }
            }
        }

        preview?.let { p ->
            PaperOverlay(onDismiss = { preview = null }) {
                LText("${p.sourceName} · 预览", 19, FontWeight.Bold)
                Gap(3.dp)
                LText("共 ${p.items.size} 笔（自动去重）", 13, color = c.inkSoft)
                Gap(12.dp)
                Rule()
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                    items(p.items.take(30)) { item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                LText(item.merchant.ifEmpty { item.categoryHint ?: "未命名" }, 15, FontWeight.Medium, maxLines = 1)
                                LText(
                                    listOfNotNull(fmtDateTime(item.epochMillis), item.categoryHint, item.note.ifEmpty { null })
                                        .joinToString(" · "),
                                    12,
                                    color = c.inkSoft,
                                    maxLines = 1,
                                )
                            }
                            val sign = if (item.kind == EntryKind.INCOME) "+" else "-"
                            LText(
                                sign + fmt(item.amount),
                                15,
                                FontWeight.Bold,
                                if (item.kind == EntryKind.INCOME) c.income else c.ink,
                                mono = true,
                            )
                        }
                        Rule()
                    }
                }
                if (p.items.size > 30) {
                    LText("其余 ${p.items.size - 30} 笔将一并导入", 12, color = c.inkSoft, modifier = Modifier.padding(top = 6.dp))
                }
                Gap(16.dp)
                Row {
                    Stamp("取消", filled = false) { preview = null }
                    Spacer(Modifier.weight(1f))
                    Stamp("确认入账") { commitPreview(p) }
                }
            }
        }

        if (showHustOverlay) {
            HustImportOverlay(
                onDismiss = { showHustOverlay = false },
                onLoadedEntries = { list ->
                    showHustOverlay = false
                    statusMsg = null
                    preview = ImportPreview("HUST 校园卡", list)
                },
            )
        }

        if (showNotifyInfo) {
            PaperOverlay(onDismiss = { showNotifyInfo = false }) {
                LText("系统权限", 19, FontWeight.Bold)
                Gap(14.dp)
                Row {
                    Stamp("通知使用权", filled = false) {
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    }
                    Spacer(Modifier.width(10.dp))
                    Stamp("无障碍设置", filled = false) {
                        runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceCardRow(
    icon: AppIcon,
    tint: Color,
    name: String,
    meta: String,
    state: String,
    onClick: () -> Unit,
) {
    val c = LT.c
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .pressable(onClick),
        corner = 24.dp,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIconBadge(icon = icon, tint = tint, size = 52.dp, iconSize = 28.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                LText(name, 17, FontWeight.Bold)
                Gap(3.dp)
                LText(meta, 13, color = c.inkSoft)
            }
            val pillShape = RoundedCornerShape(50)
            Box(
                Modifier
                    .clip(pillShape)
                    .background(tint.copy(alpha = 0.14f), pillShape)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                LText(state, 13, FontWeight.SemiBold, tint)
            }
        }
    }
}

private fun matchCategory(item: ImportedEntry, cats: List<Category>): Long {
    val pool = cats.filter { it.kind == item.kind }.ifEmpty { cats }
    val hint = listOfNotNull(item.categoryHint, item.merchant, item.note).joinToString(" ")
    val rules = listOf(
        "餐饮" to listOf("餐饮", "美食", "食堂", "外卖", "咖啡", "奶茶", "小吃", "饭"),
        "交通" to listOf("交通", "出行", "打车", "地铁", "公交", "高铁", "滴滴", "校车"),
        "购物" to listOf("购物", "超市", "百货", "服饰", "日用", "京东", "淘宝", "拼多多"),
        "学习" to listOf("学习", "教育", "图书", "打印", "文具", "课程"),
        "娱乐" to listOf("娱乐", "电影", "游戏", "影音", "会员", "Steam"),
        "住宿" to listOf("住宿", "水电", "房租", "宿舍", "物业"),
        "医疗" to listOf("医疗", "药", "医院", "体检"),
        "订阅" to listOf("订阅", "自动续费", "云盘", "iCloud", "OpenAI", "Gemini"),
    )
    for ((catName, keywords) in rules) {
        if (keywords.any { it in hint }) {
            pool.firstOrNull { it.name == catName }?.let { return it.id }
        }
    }
    return pool.firstOrNull { it.name.contains("其他") }?.id ?: pool.firstOrNull()?.id ?: 1L
}
