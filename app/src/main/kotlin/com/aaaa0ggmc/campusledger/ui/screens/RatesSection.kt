package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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

/** 独立全屏二级页：币种与汇率管理。 */
@Composable
fun RatesScreen(onBack: () -> Unit) {
    val c = LT.c
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val ledgerId by AppGraph.activeLedgerId.collectAsState()
    val ledgers by AppGraph.meta.observeLedgers().collectAsState(emptyList())
    val baseCurrency = ledgers.firstOrNull { it.id == ledgerId }?.baseCurrency ?: "CNY"

    var url by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("rates") }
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

    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item {
            ScreenTitle(
                title = "币种与汇率",
                subtitle = "本位币 $baseCurrency",
                leading = { GlassCircleButton(AppIcon.BACK, onClick = onBack) },
            )
        }

        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                corner = 26.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                LText("汇率数据源", 18, FontWeight.Bold)
                Gap(10.dp)
                LInput(url, { url = it }, "https://open.er-api.com/v6/latest/{base}", mono = true)
                Gap(10.dp)
                LInput(path, { path = it }, "JSON 字段路径（如 rates）", mono = true)
                Gap(14.dp)
                Row {
                    Stamp("默认源", filled = false) {
                        url = "https://open.er-api.com/v6/latest/{base}"
                        path = "rates"
                    }
                    Spacer(Modifier.weight(1f))
                    Stamp("保存并刷新") {
                        scope.launch {
                            AppGraph.rates.setSourceUrl(url.ifBlank { null })
                            AppGraph.rates.setRatesPath(path)
                            val res = AppGraph.rates.refresh()
                            toast.show(
                                res.fold(
                                    onSuccess = { "已更新 $it 种币种汇率" },
                                    onFailure = { "刷新失败，离线可用缓存汇率" },
                                ),
                            )
                            reloadPreview()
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
                LText("折算参考（→ $baseCurrency）", 18, FontWeight.Bold)
                Gap(12.dp)
                previewRates.forEachIndexed { idx, (cur, rate) ->
                    if (idx > 0) Rule(Modifier.padding(vertical = 8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        LText("1 $cur", 15, FontWeight.SemiBold, mono = true, modifier = Modifier.weight(1f))
                        LText(
                            text = if (rate != null) "${"%.4f".format(rate)} $baseCurrency" else "—",
                            size = 15,
                            weight = FontWeight.Bold,
                            mono = true,
                            color = c.ink,
                        )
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
                LText("手动覆盖汇率", 18, FontWeight.Bold)
                Gap(12.dp)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    AppGraph.supportedCurrencies.filter { it != baseCurrency }.forEach { cur ->
                        Tag(cur, manualFrom == cur) { manualFrom = cur }
                        Spacer(Modifier.width(8.dp))
                    }
                }
                Gap(10.dp)
                LInput(
                    value = manualVal,
                    onValueChange = { manualVal = it },
                    placeholder = "1 $manualFrom = ? $baseCurrency（留空清除）",
                    mono = true,
                    keyboardType = KeyboardType.Decimal,
                )
                Gap(14.dp)
                Stamp("应用覆盖", modifier = Modifier.fillMaxWidth()) {
                    scope.launch {
                        val v = manualVal.trim().toDoubleOrNull()
                        AppGraph.rates.setManualOverride(manualFrom, baseCurrency, v)
                        toast.show(
                            if (v == null) "已清除 $manualFrom 覆盖"
                            else "已设定 1 $manualFrom = $v $baseCurrency",
                        )
                        manualVal = ""
                        reloadPreview()
                    }
                }
            }
        }
    }
}
