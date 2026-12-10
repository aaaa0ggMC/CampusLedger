package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT

private data class SourceCard(val glyph: String, val name: String, val desc: String, val state: String)

private val sources = listOf(
    SourceCard("华", "HUST 校园", "登录后拉取校园卡账本，可定时同步", "未连接"),
    SourceCard("支", "支付宝", "导入账单 CSV（自动识别 GBK）", "选择文件"),
    SourceCard("微", "微信", "导入账单 xlsx", "选择文件"),
    SourceCard("听", "通知读取（无障碍）", "自动捕获支付通知，进入待确认队列", "未授权 · 实验"),
)

/** 入：导入中心。每个来源一张卡，统一流程：选来源 → 预览 → 确认入账 → 可整批撤销。 */
@Composable
fun ImportScreen() {
    val c = LT.c
    LazyColumn(Modifier.background(c.paper).statusBarsPadding()) {
        item { ScreenTitle("导入") }
        items(sources) { s ->
            Row(Modifier.fillMaxWidth().padding(20.dp, 6.dp).border(1.dp, c.rule).pressable { }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).border(1.5.dp, c.vermilion), contentAlignment = Alignment.Center) {
                    LText(s.glyph, 22, FontWeight.Bold, c.vermilion, serif = true)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    LText(s.name, 17, FontWeight.Bold, serif = true)
                    LText(s.desc, 12, color = c.inkSoft)
                }
                LText(s.state, 12, color = c.inkSoft)
            }
        }
    }
}
