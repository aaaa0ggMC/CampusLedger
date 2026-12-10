package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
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
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch

@Composable
fun RatesOverlay(baseCurrency: String, onDismiss: () -> Unit) {
    val c = LT.c
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("rates") }
    var status by remember { mutableStateOf<String?>(null) }
    var manualFrom by remember { mutableStateOf("USD") }
    var manualVal by remember { mutableStateOf("") }
    var previewRates by remember { mutableStateOf<List<Pair<String, Double?>>>(emptyList()) }

    suspend fun reloadPreview() {
        val list = AppGraph.supportedCurrencies.filter { it != baseCurrency }.map { cur ->
            cur to AppGraph.rates.rate(cur, baseCurrency)
        }
        previewRates = list
    }

    LaunchedEffect(baseCurrency) {
        url = AppGraph.rates.currentSourceUrl().orEmpty()
        path = AppGraph.rates.currentRatesPath()
        reloadPreview()
    }

    PaperOverlay(onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LText("币种与汇率", 18, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
                LText("本位币 $baseCurrency", 12, color = c.inkSoft, mono = true)
            }
            Gap(10.dp)
            LText("汇率接口 URL（支持 {base} 占位符）", 12, color = c.inkSoft)
            LInput(url, { url = it }, "https://open.er-api.com/v6/latest/{base}", mono = true)
            Gap(8.dp)
            LText("JSON 汇率字段路径（如 rates）", 12, color = c.inkSoft)
            LInput(path, { path = it }, "rates", mono = true)
            Gap(10.dp)
            Row {
                Stamp("保存并刷新") {
                    scope.launch {
                        status = "正在拉取汇率…"
                        AppGraph.rates.setSourceUrl(url.ifBlank { null })
                        AppGraph.rates.setRatesPath(path)
                        val res = AppGraph.rates.refresh()
                        status = res.fold(
                            onSuccess = { "已更新 $it 种币种汇率" },
                            onFailure = { "刷新失败：${it.message ?: "网络异常"}（离线仍可用缓存/兜底）" },
                        )
                        reloadPreview()
                    }
                }
                Spacer(Modifier.width(8.dp))
                Stamp("默认源", filled = false) {
                    url = "https://open.er-api.com/v6/latest/{base}"
                    path = "rates"
                }
            }
            status?.let {
                Gap(8.dp)
                LText(it, 12, color = c.income)
            }

            Gap(14.dp)
            Rule()
            Gap(10.dp)
            LText("当前折算参考（→ $baseCurrency）", 14, FontWeight.Bold, serif = true)
            Gap(6.dp)
            previewRates.forEach { (cur, rate) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    LText("1 $cur", 13, mono = true, modifier = Modifier.weight(1f))
                    LText(
                        text = if (rate != null) "${"%.4f".format(rate)} $baseCurrency" else "—",
                        size = 13,
                        mono = true,
                        color = c.ink,
                    )
                }
            }

            Gap(12.dp)
            Rule()
            Gap(10.dp)
            LText("手动覆盖汇率（优先生效）", 14, FontWeight.Bold, serif = true)
            Gap(6.dp)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                AppGraph.supportedCurrencies.filter { it != baseCurrency }.forEach { cur ->
                    Tag(cur, manualFrom == cur) { manualFrom = cur }
                    Spacer(Modifier.width(6.dp))
                }
            }
            Gap(6.dp)
            LInput(
                value = manualVal,
                onValueChange = { manualVal = it },
                placeholder = "1 $manualFrom = ? $baseCurrency（留空则清除覆盖）",
                mono = true,
                keyboardType = KeyboardType.Decimal,
            )
            Gap(10.dp)
            Row {
                Stamp("应用覆盖", filled = false) {
                    scope.launch {
                        val v = manualVal.trim().toDoubleOrNull()
                        AppGraph.rates.setManualOverride(manualFrom, baseCurrency, v)
                        status = if (v == null) "已清除 $manualFrom→$baseCurrency 手动覆盖"
                        else "已手动设定 1 $manualFrom = $v $baseCurrency"
                        manualVal = ""
                        reloadPreview()
                    }
                }
                Spacer(Modifier.weight(1f))
                Stamp("完成", onClick = onDismiss)
            }
        }
    }
}
