package com.aaaa0ggmc.campusledger.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT

private data class ManualTopic(
    val icon: AppIcon,
    val lightTint: Color,
    val darkTint: Color,
    val title: String,
    val body: String,
)

private val MANUAL_TOPICS = listOf(
    ManualTopic(
        icon = AppIcon.ENTRY,
        lightTint = Color(0xFFD9533F),
        darkTint = Color(0xFFFF8672),
        title = "快速记账",
        body = "输入金额后直接点击分类即可瞬间入账，无需额外确认按钮。需要填写商家、备注或指定账户时，点击右上角「备注」展开；切换外币会自动按最新汇率折算本位币并保存快照。",
    ),
    ManualTopic(
        icon = AppIcon.CALENDAR,
        lightTint = Color(0xFF2D7DD2),
        darkTint = Color(0xFF6AB0FF),
        title = "日历与统计",
        body = "日历格内展示当日支出最高分类的图标与总额，点击任意日期查看明细，点击单笔流水可修改分类、商家、备注或软删恢复。右上角可随时切换「统计」查看本月分类占比。",
    ),
    ManualTopic(
        icon = AppIcon.IMPORT,
        lightTint = Color(0xFF1A8F7D),
        darkTint = Color(0xFF4ED4BE),
        title = "账单导入与去重",
        body = "支持支付宝 CSV（自动识别 UTF-8 / GBK）、微信 xlsx（跳过中性交易）以及 HUST 校园卡 CAS 登录同步（支持 2FA 与 Android Keystore SafeStorage 加密保存会话）。所有导入均按订单号或哈希自动去重，并支持导入后整批撤销。",
    ),
    ManualTopic(
        icon = AppIcon.REPEAT,
        lightTint = Color(0xFFCC851E),
        darkTint = Color(0xFFF3B958),
        title = "周期订阅",
        body = "为云盘、音乐或 AI 会员设定周期（周/月/季/年）后，App 启动时会自动补记到期账单，也可在「我的 → 周期订阅」点击「补记」手动触发，或暂停某项订阅。",
    ),
    ManualTopic(
        icon = AppIcon.GLOBE,
        lightTint = Color(0xFF5465D6),
        darkTint = Color(0xFF8C9BFF),
        title = "多币种与汇率",
        body = "内置免费公共汇率源并支持自定义 JSON 接口与字段路径，断网时自动使用本地缓存与兜底汇率；也可针对单个币种设置手动覆盖汇率（优先生效）。",
    ),
    ManualTopic(
        icon = AppIcon.SHIELD,
        lightTint = Color(0xFF1E8762),
        darkTint = Color(0xFF4ED1A1),
        title = "Agent 隐私网关",
        body = "外部 AI Agent 默认拒绝访问账本。你可按 Agent 标识授予细粒度权限：披露等级（仅分类聚合 / 脱敏逐笔 / 原文逐笔）、金额精度（区间 / 取整到元 / 精确到分）与单会话条数预算，所有查询均记录本地审计日志。",
    ),
)

/** 独立使用指南（Manual）页面：集中收纳所有功能说明，保持主界面极简纯粹。 */
@Composable
fun ManualScreen(onBack: () -> Unit) {
    val c = LT.c
    LazyColumn(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item {
            ScreenTitle(
                title = "使用指南",
                subtitle = "CampusLedger Manual",
                leading = { GlassCircleButton(AppIcon.BACK, onClick = onBack) },
            )
        }

        items(MANUAL_TOPICS) { topic ->
            val tint = if (c.dark) topic.darkTint else topic.lightTint
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                corner = 24.dp,
                contentPadding = PaddingValues(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconBadge(icon = topic.icon, tint = tint, size = 44.dp, iconSize = 24.dp)
                    Spacer(Modifier.width(12.dp))
                    LText(topic.title, 17, FontWeight.Bold)
                }
                Gap(10.dp)
                LText(topic.body, 14, color = c.inkSoft)
            }
        }
    }
}
