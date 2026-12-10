package com.aaaa0ggmc.campusledger.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** 入：导入中心。统一流程：选来源 → 预览解析结果 → 确认入账（自动去重）→ 可整批撤销。 */
@Composable
fun ImportScreen() {
    val c = LT.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ledgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val cats by AppGraph.meta.observeCategories().collectAsState(emptyList())
    val currentLedger = ledgers.firstOrNull { it.id == ledgerId } ?: ledgers.firstOrNull()
    val baseCur = currentLedger?.baseCurrency ?: "CNY"

    var pendingSource by remember { mutableStateOf<Pair<String, ImportSource>?>(null) }
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var lastBatch by remember { mutableStateOf<LastBatch?>(null) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var showHustInfo by remember { mutableStateOf(false) }
    var showNotifyInfo by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val src = pendingSource ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        statusMsg = "正在解析 ${src.first} 账单…"
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null) {
                statusMsg = "无法读取所选文件"
                return@launch
            }
            val parsed = withContext(Dispatchers.Default) { src.second.load(bytes) }
            parsed.onSuccess { list ->
                if (list.isEmpty()) {
                    statusMsg = "${src.first}：未解析到有效收支记录"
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
            statusMsg = "${p.sourceName}：成功导入 $inserted 笔，跳过重复 $skipped 笔"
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
            statusMsg = "已撤销本批导入（$undone 笔已移出流水）"
        }
    }

    Box(Modifier.fillMaxSize().background(c.paper)) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
            item {
                ScreenTitle("导入", subtitle = "目标账本：${currentLedger?.name ?: "校园"} ($baseCur)")
            }

            if (statusMsg != null || lastBatch != null) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                            .background(c.paperDeep).padding(14.dp),
                    ) {
                        statusMsg?.let { LText(it, 13, color = c.ink) }
                        lastBatch?.let { b ->
                            Gap(8.dp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LText("可撤销本次 ${b.sourceName} 导入", 12, color = c.inkSoft, modifier = Modifier.weight(1f))
                                Stamp("整批撤销", filled = false) { undoBatch(b) }
                            }
                        }
                    }
                }
            }

            item {
                SourceCardRow(
                    glyph = "支",
                    name = "支付宝账单",
                    desc = "导入支付宝 CSV（自动识别 UTF-8 / GBK，订单号去重）",
                    state = "选择 CSV",
                ) {
                    pendingSource = "支付宝" to AppGraph.alipaySource
                    picker.launch(arrayOf("text/*", "text/csv", "application/octet-stream", "*/*"))
                }
            }
            item {
                SourceCardRow(
                    glyph = "微",
                    name = "微信账单",
                    desc = "导入微信支付 xlsx（纯本地解析，跳过中性交易）",
                    state = "选择 xlsx",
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
                    glyph = "华",
                    name = "HUST 校园",
                    desc = "从华中科技大学校园卡同步流水，支持后续定时同步",
                    state = "配置说明",
                ) { showHustInfo = true }
            }
            item {
                SourceCardRow(
                    glyph = "听",
                    name = "通知 / 无障碍读取",
                    desc = "作为一个导入来源：捕获支付通知进入待确认队列（默认关闭）",
                    state = "权限引导",
                ) { showNotifyInfo = true }
            }
            item { Gap(24.dp) }
        }

        // 解析预览弹窗
        preview?.let { p ->
            PaperOverlay(onDismiss = { preview = null }) {
                LText("${p.sourceName} · 预览导入", 18, FontWeight.Bold, serif = true)
                LText("共解析 ${p.items.size} 笔有效收支（入账时自动按订单号/哈希去重）", 12, color = c.inkSoft)
                Gap(10.dp)
                Rule()
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
                    items(p.items.take(30)) { item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                LText(item.merchant.ifEmpty { item.categoryHint ?: "未命名" }, 14, serif = true, maxLines = 1)
                                LText(
                                    listOfNotNull(fmtDateTime(item.epochMillis), item.categoryHint, item.note.ifEmpty { null })
                                        .joinToString(" · "),
                                    11,
                                    color = c.inkSoft,
                                    maxLines = 1,
                                )
                            }
                            val sign = if (item.kind == EntryKind.INCOME) "+" else "-"
                            LText(
                                sign + fmt(item.amount),
                                14,
                                FontWeight.Bold,
                                if (item.kind == EntryKind.INCOME) c.income else c.ink,
                                mono = true,
                            )
                        }
                        Rule()
                    }
                }
                if (p.items.size > 30) {
                    LText("… 其余 ${p.items.size - 30} 笔将在确认后一并导入", 11, color = c.inkSoft, modifier = Modifier.padding(top = 6.dp))
                }
                Gap(14.dp)
                Row {
                    Stamp("取消", filled = false) { preview = null }
                    Spacer(Modifier.weight(1f))
                    Stamp("确认入账") { commitPreview(p) }
                }
            }
        }

        if (showHustInfo) {
            PaperOverlay(onDismiss = { showHustInfo = false }) {
                LText("HUST 校园卡导入", 18, FontWeight.Bold, serif = true)
                Gap(8.dp)
                LText(
                    "已预留 ImportSource(EntrySource.HUST) 端口。你可以接入校园统一身份认证/一卡通账单接口，或将校园卡账单导出为 CSV 后实现 HustCardSource 直接挂载到此处，与支付宝/微信共用同一套去重与整批撤销流程。",
                    13,
                    color = c.inkSoft,
                )
                Gap(14.dp)
                Stamp("知道了") { showHustInfo = false }
            }
        }

        if (showNotifyInfo) {
            PaperOverlay(onDismiss = { showNotifyInfo = false }) {
                LText("通知 / 无障碍来源（默认关闭）", 18, FontWeight.Bold, serif = true)
                Gap(8.dp)
                LText(
                    "自动记账在架构上作为独立 ImportSource(EntrySource.NOTIFICATION) 存在，捕获的支付通知会进入 PENDING 待确认队列，由你确认后才计入正式账本。可在下方跳转系统设置检查权限状态。",
                    13,
                    color = c.inkSoft,
                )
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
private fun SourceCardRow(glyph: String, name: String, desc: String, state: String, onClick: () -> Unit) {
    val c = LT.c
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .border(1.dp, c.rule)
            .pressable(onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).border(1.5.dp, c.vermilion), contentAlignment = Alignment.Center) {
            LText(glyph, 22, FontWeight.Bold, c.vermilion, serif = true)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            LText(name, 17, FontWeight.Bold, serif = true)
            LText(desc, 12, color = c.inkSoft)
        }
        Spacer(Modifier.width(8.dp))
        LText(state, 12, color = c.vermilion, weight = FontWeight.Bold)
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
