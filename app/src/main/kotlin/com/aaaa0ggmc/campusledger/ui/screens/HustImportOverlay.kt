package com.aaaa0ggmc.campusledger.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aaaa0ggmc.campusledger.AppGraph
import com.aaaa0ggmc.campusledger.core.ImportedEntry
import com.aaaa0ggmc.campusledger.importers.hust.HustLoginChallenge
import com.aaaa0ggmc.campusledger.importers.hust.HustLoginOutcome
import com.aaaa0ggmc.campusledger.importers.hust.HustMfaChallenge
import com.aaaa0ggmc.campusledger.ui.components.*
import com.aaaa0ggmc.campusledger.ui.theme.LT
import kotlinx.coroutines.launch

@Composable
fun HustImportOverlay(
    onDismiss: () -> Unit,
    onLoadedEntries: (List<ImportedEntry>) -> Unit,
) {
    val c = LT.c
    val scope = rememberCoroutineScope()
    val conn by AppGraph.hust.state.collectAsState()

    var username by remember { mutableStateOf(conn.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf("") }
    var rememberSession by remember(conn.safeStorageAvailable) { mutableStateOf(conn.safeStorageAvailable) }

    var challenge by remember { mutableStateOf<HustLoginChallenge?>(null) }
    var captchaBytes by remember { mutableStateOf<ByteArray?>(null) }
    var mfaChallenge by remember { mutableStateOf<HustMfaChallenge?>(null) }
    var mfaCode by remember { mutableStateOf("") }

    var months by remember { mutableStateOf(3) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun loadLoginPage() {
        scope.launch {
            busy = true
            message = "正在连接 pass.hust.edu.cn…"
            val res = AppGraph.hust.beginLogin()
            res.onSuccess { ch ->
                challenge = ch
                captchaBytes = ch.captchaGif
                captcha = ""
                mfaChallenge = null
                message = null
            }.onFailure { err ->
                message = "连接失败：${err.message ?: "请检查网络"}"
            }
            busy = false
        }
    }

    LaunchedEffect(conn.connected) {
        if (!conn.connected && challenge == null && mfaChallenge == null) {
            loadLoginPage()
        }
    }

    PaperOverlay(onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LText("HUST 校园卡", 18, FontWeight.Bold, serif = true, modifier = Modifier.weight(1f))
                LText(
                    text = when {
                        conn.connected && conn.persisted -> "已连接 · SafeStorage"
                        conn.connected -> "已连接 · 一次性会话"
                        else -> "未登录"
                    },
                    size = 11,
                    color = if (conn.connected) c.income else c.inkSoft,
                    mono = true,
                )
            }
            Gap(10.dp)

            when {
                conn.connected -> {
                    val info = listOfNotNull(
                        conn.username?.let { "学号 $it" },
                        conn.account?.let { "一卡通 $it" },
                    ).joinToString(" · ").ifEmpty { "会话已就绪" }
                    LText(info, 13, color = c.inkSoft, mono = true)
                    Gap(12.dp)
                    LText("拉取时间范围", 12, color = c.inkSoft)
                    Gap(6.dp)
                    Row {
                        listOf(1 to "近1月", 3 to "近3月", 6 to "近6月", 12 to "近1年").forEach { (m, label) ->
                            Tag(label, months == m) { months = m }
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                    Gap(14.dp)
                    message?.let {
                        LText(it, 12, color = c.vermilion)
                        Gap(8.dp)
                    }
                    Row {
                        Stamp("退出清除", filled = false) {
                            scope.launch {
                                AppGraph.hust.logout()
                                challenge = null
                                mfaChallenge = null
                                message = "已清除本地会话"
                                loadLoginPage()
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Stamp(if (busy) "拉取中…" else "拉取流水") {
                            if (busy) return@Stamp
                            scope.launch {
                                busy = true
                                message = "正在从一卡通拉取近 $months 个月流水…"
                                val res = AppGraph.hust.fetchRecentMonths(months)
                                busy = false
                                res.onSuccess { list ->
                                    if (list.isEmpty()) {
                                        message = "近 $months 个月暂无一卡通流水"
                                    } else {
                                        onLoadedEntries(list)
                                    }
                                }.onFailure { err ->
                                    message = err.message ?: "拉取失败"
                                    if (!AppGraph.hust.state.value.connected) {
                                        loadLoginPage()
                                    }
                                }
                            }
                        }
                    }
                }

                mfaChallenge != null -> {
                    val mfa = mfaChallenge!!
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.glassSurfaceSoft)
                            .border(1.dp, c.vermilion.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Column {
                            LText("需要双因子认证（2FA）", 14, FontWeight.Bold, c.vermilion, serif = true)
                            Gap(4.dp)
                            LText(mfa.message, 12, color = c.ink)
                            if (mfa.channel != null) {
                                LText("接收渠道：${mfa.channel}", 11, color = c.inkSoft)
                            }
                        }
                    }
                    Gap(12.dp)
                    LInput(
                        value = mfaCode,
                        onValueChange = { mfaCode = it },
                        placeholder = "输入动态验证码",
                        mono = true,
                        keyboardType = KeyboardType.Number,
                    )
                    Gap(10.dp)
                    message?.let {
                        LText(it, 12, color = c.vermilion)
                        Gap(8.dp)
                    }
                    Row {
                        Stamp("返回登录", filled = false) {
                            mfaChallenge = null
                            mfaCode = ""
                            loadLoginPage()
                        }
                        Spacer(Modifier.weight(1f))
                        Stamp(if (busy) "验证中…" else "提交 2FA") {
                            if (busy) return@Stamp
                            scope.launch {
                                busy = true
                                message = "正在校验动态验证码…"
                                val out = AppGraph.hust.submitMfa(mfa, mfaCode, username, rememberSession)
                                busy = false
                                when (out) {
                                    is HustLoginOutcome.Success -> {
                                        mfaChallenge = null
                                        mfaCode = ""
                                        password = ""
                                        message = "2FA 验证通过，已连接一卡通"
                                    }
                                    is HustLoginOutcome.Failure -> {
                                        message = out.message
                                    }
                                    is HustLoginOutcome.MfaRequired -> {
                                        mfaChallenge = out.challenge
                                        message = out.challenge.message
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    LInput(username, { username = it }, "学号 / 统一身份认证账号（如 U2025xxxxx）", mono = true)
                    Gap(8.dp)
                    LInput(password, { password = it }, "密码", password = true)
                    Gap(10.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val bmp = remember(captchaBytes) {
                            captchaBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
                        }
                        Box(
                            Modifier
                                .width(120.dp)
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.dp, c.glassBorderTop.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                                .background(c.glassSurfaceSoft)
                                .pressable {
                                    if (!busy) {
                                        scope.launch {
                                            AppGraph.hust.refreshCaptcha().onSuccess { captchaBytes = it }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = "验证码",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(2.dp),
                                )
                            } else {
                                LText("点此加载", 11, color = c.inkSoft)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        LInput(
                            value = captcha,
                            onValueChange = { captcha = it },
                            placeholder = "图形验证码（点图刷新）",
                            mono = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Gap(10.dp)
                    if (conn.safeStorageAvailable) {
                        Tag(
                            label = if (rememberSession) "✓ 使用 SafeStorage 加密保存登录态" else "○ 仅本次一次性登录（不保存）",
                            selected = rememberSession,
                        ) { rememberSession = !rememberSession }
                    } else {
                        LText("当前设备不支持 Android Keystore SafeStorage，将仅使用一次性登录（退出即清除）。", 11, color = c.inkSoft)
                    }
                    Gap(10.dp)
                    message?.let {
                        LText(it, 12, color = c.vermilion)
                        Gap(8.dp)
                    }
                    Row {
                        Stamp("取消", filled = false, onClick = onDismiss)
                        Spacer(Modifier.weight(1f))
                        Stamp(if (busy) "登录中…" else "登录 HUST") {
                            val ch = challenge
                            if (busy || ch == null) return@Stamp
                            if (username.isBlank() || password.isBlank() || captcha.isBlank()) {
                                message = "请填写学号、密码和验证码"
                                return@Stamp
                            }
                            scope.launch {
                                busy = true
                                message = "正在通过 CAS 验证…"
                                val out = AppGraph.hust.submitCredentials(ch, username, password, captcha, rememberSession)
                                busy = false
                                when (out) {
                                    is HustLoginOutcome.Success -> {
                                        password = ""
                                        captcha = ""
                                        challenge = null
                                        message = "登录成功，点击「拉取流水」导入账单"
                                    }
                                    is HustLoginOutcome.MfaRequired -> {
                                        mfaChallenge = out.challenge
                                        mfaCode = ""
                                        message = null
                                    }
                                    is HustLoginOutcome.Failure -> {
                                        message = out.message
                                        loadLoginPage()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
