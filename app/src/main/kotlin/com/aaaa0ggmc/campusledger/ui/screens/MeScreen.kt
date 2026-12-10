package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.core.Period
import com.aaaa0ggmc.campusledger.ui.*
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT

private fun periodLabel(p: Period, n: Int) = when (p) {
    Period.WEEKLY -> "每${if (n > 1) n else ""}周"; Period.MONTHLY -> "每${if (n > 1) n else ""}月"
    Period.QUARTERLY -> "每季"; Period.YEARLY -> "每年"
}

@Composable
fun MeScreen() {
    val c = LT.c
    val subs by AppGraph.subscriptions.observe(AppGraph.LEDGER_ID).collectAsState(emptyList())
    LazyColumn(Modifier.background(c.paper).statusBarsPadding()) {
        item { ScreenTitle("我的") }
        item { SectionHead("周期订阅", "共 ${subs.size} 项") }
        items(subs, key = { it.id }) { s ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    LText(s.name, 16, serif = true)
                    LText(periodLabel(s.period, s.everyN), 12, color = c.inkSoft)
                }
                LText(fmt(s.amount), 16, FontWeight.Bold, mono = true)
            }
        }
        item { SectionHead("账本与账户", "校园 · CNY") }
        item { SectionHead("币种与汇率", "默认源 · 可自定义接口") }
        item { SectionHead("Agent 与隐私", "0 个已授权") }
        item { SectionHead("数据", "备份 · 导出 · 应用锁") }
        item { SectionHead("外观", "跟随系统") }
    }
}

@Composable
private fun SectionHead(title: String, hint: String) {
    val c = LT.c
    Column(Modifier.fillMaxWidth().pressable { }) {
        Row(Modifier.padding(20.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
            LText(title, 18, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
            LText(hint, 12, color = c.inkSoft)
        }
        Rule(Modifier.padding(horizontal = 20.dp))
    }
}
