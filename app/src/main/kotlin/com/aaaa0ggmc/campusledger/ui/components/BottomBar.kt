package com.aaaa0ggmc.campusledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.ui.theme.LT

enum class Tab(val glyph: String, val label: String) {
    LEDGER("账", "流水"), ENTRY("记", "记一笔"), IMPORT("入", "导入"), ME("我", "我的")
}

/** 竖排单字 + 选中时下方朱红短线，像账册侧标。 */
@Composable
fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    val c = LT.c
    Column(Modifier.fillMaxWidth().background(c.paper).navigationBarsPadding()) {
        Rule()
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Tab.entries.forEach { t ->
                val sel = t == current
                Column(
                    Modifier.weight(1f).pressable { onSelect(t) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LText(t.glyph, if (t == Tab.ENTRY) 28 else 24, FontWeight.Bold,
                        if (sel) c.vermilion else c.inkSoft, serif = true)
                    Gap(2.dp)
                    Box(Modifier.width(if (sel) 18.dp else 0.dp).height(2.dp).background(c.vermilion))
                }
            }
        }
    }
}
