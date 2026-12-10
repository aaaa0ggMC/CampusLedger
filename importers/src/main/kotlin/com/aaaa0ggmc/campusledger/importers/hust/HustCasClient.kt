package com.aaaa0ggmc.campusledger.importers.hust

import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher

data class HustLoginChallenge(
    val lt: String,
    val execution: String,
    val publicKey: String,
    val captchaGif: ByteArray,
)

data class HustMfaChallenge(
    val message: String,
    val channel: String?,
    val html: String,
    val ul: String,
    val pl: String,
)

sealed class HustLoginOutcome {
    data class Success(val sessionId: String) : HustLoginOutcome()
    data class MfaRequired(val challenge: HustMfaChallenge) : HustLoginOutcome()
    data class Failure(val message: String) : HustLoginOutcome()
}

/**
 * HUST 统一身份认证（CAS）协议实现（移植自 ~/Projs/Auth/hustpass/src/cas.ts）。
 * 验证码由 UI 呈现给用户填写；登录成功后保存 CASTGC，后续免密换票。
 */
class HustCasClient(val session: HustHttpSession) {

    /** 尝试用已有 CASTGC 免密换票兑换 ecard JSESSIONID；失败返回 null。 */
    fun tryRenewEcard(): String? {
        val resp = session.get(casLoginUrl(ECARD_SERVICE))
        val loc = resp.header("Location")
        if (resp.status in 300..399 && loc != null && "ticket=" in loc) {
            return runCatching { exchangeEcardTicket(loc) }.getOrNull()
        }
        return null
    }

    /** 第一步：建立会话、抓取 lt/execution、RSA 公钥与验证码 GIF 字节。 */
    fun beginLogin(): Result<HustLoginChallenge> = runCatching {
        runCatching { session.get(ECARD_SERVICE) }
        val page = session.get(casLoginUrl(ECARD_SERVICE))
        val html = page.bodyText
        val lt = hiddenValue(html, "lt")
        val execution = hiddenValue(html, "execution")

        val rsaResp = session.post(CAS_RSA)
        val pubKey = parsePublicKey(rsaResp.bodyText)
            ?: error("未能获取 CAS RSA 公钥")

        val gif = session.get(CAS_CODE).bodyBytes
        if (gif.isEmpty()) error("未能获取验证码图片")

        HustLoginChallenge(lt = lt, execution = execution, publicKey = pubKey, captchaGif = gif)
    }

    /** 刷新验证码图片（保持当前登录页会话）。 */
    fun refreshCaptcha(): Result<ByteArray> = runCatching {
        val gif = session.get("$CAS_CODE?r=${System.currentTimeMillis()}").bodyBytes
        if (gif.isEmpty()) error("刷新验证码失败")
        gif
    }

    /** 第二步：RSA 加密账密并提交登录表单；若触发 2FA 返回 MfaRequired。 */
    fun submitCredentials(
        challenge: HustLoginChallenge,
        username: String,
        password: String,
        captchaCode: String,
    ): HustLoginOutcome {
        return try {
            val ul = encryptRsa(challenge.publicKey, username.trim())
            val pl = encryptRsa(challenge.publicKey, password)
            val form = encodeForm(
                linkedMapOf(
                    "un" to username.trim(),
                    "pd" to "",
                    "ul" to ul,
                    "pl" to pl,
                    "code" to captchaCode.trim(),
                    "lt" to challenge.lt,
                    "execution" to challenge.execution,
                    "_eventId" to "submit",
                ),
            )
            val resp = session.post(
                casLoginUrl(ECARD_SERVICE),
                body = form,
                headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            )
            val loc = resp.header("Location")
            if (loc != null) {
                val sid = exchangeEcardTicket(loc)
                return HustLoginOutcome.Success(sid)
            }
            val html = resp.bodyText
            val mfa = parseMfaChallenge(html, ul, pl)
            if (mfa != null) return HustLoginOutcome.MfaRequired(mfa)
            val err = extractErrorMessage(html) ?: "登录失败，请检查学号、密码或验证码"
            HustLoginOutcome.Failure(err)
        } catch (e: Exception) {
            HustLoginOutcome.Failure(e.message ?: "登录过程发生异常")
        }
    }

    /** 第三步（命中 2FA 时）：提交企业微信动态验证码 phoneCode。 */
    fun submitMfa(mfa: HustMfaChallenge, phoneCode: String): HustLoginOutcome {
        val code = phoneCode.trim()
        if (code.isEmpty()) return HustLoginOutcome.Failure("请输入动态验证码")
        return try {
            val fields = parseHiddenFields(mfa.html).toMutableMap()
            if (fields["ul"].isNullOrEmpty()) fields["ul"] = mfa.ul
            if (fields["pl"].isNullOrEmpty()) fields["pl"] = mfa.pl
            fields["phoneCode"] = code
            if (fields["_eventId"].isNullOrEmpty()) fields["_eventId"] = "submit"

            val nonEmpty = fields.filterValues { it.isNotEmpty() }
            val resp = session.post(
                casLoginUrl(ECARD_SERVICE),
                body = encodeForm(nonEmpty),
                headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            )
            val loc = resp.header("Location")
            if (loc != null) {
                val sid = exchangeEcardTicket(loc)
                return HustLoginOutcome.Success(sid)
            }
            val html = resp.bodyText
            if (parseMfaChallenge(html, mfa.ul, mfa.pl) != null) {
                return HustLoginOutcome.Failure("动态验证码校验失败，请重试")
            }
            HustLoginOutcome.Failure(extractErrorMessage(html) ?: "二次验证后未拿到通行凭证")
        } catch (e: Exception) {
            HustLoginOutcome.Failure(e.message ?: "二次验证异常")
        }
    }

    fun exchangeEcardTicket(location: String): String {
        var current = URL(URL(ECARD_BASE), location).toString()
        for (hop in 0 until 8) {
            val resp = session.get(current, omitCookies = hop == 0)
            val next = resp.header("Location")
            if (resp.status in 300..399 && next != null) {
                current = URL(URL(current), next).toString()
                continue
            }
            break
        }
        return session.getCookie(ECARD_SESSION_COOKIE, ECARD_SERVICE)
            ?: session.getCookie(ECARD_SESSION_COOKIE, ECARD_HOST)
            ?: error("未在 $ECARD_HOST 拿到 $ECARD_SESSION_COOKIE")
    }

    companion object {
        const val CAS_HOST = "pass.hust.edu.cn"
        const val CAS_ORIGIN = "https://$CAS_HOST"
        const val CAS_LOGIN = "$CAS_ORIGIN/cas/login"
        const val CAS_RSA = "$CAS_ORIGIN/cas/rsa"
        const val CAS_CODE = "$CAS_ORIGIN/cas/code"
        const val CASTGC_COOKIE = "CASTGC"

        const val ECARD_HOST = "ecard.m.hust.edu.cn"
        const val ECARD_BASE = "http://ecard.m.hust.edu.cn:80/wechat-web"
        const val ECARD_SERVICE = "$ECARD_BASE/"
        const val ECARD_SESSION_COOKIE = "JSESSIONID"

        fun casLoginUrl(service: String): String =
            "$CAS_LOGIN?service=${URLEncoder.encode(service, StandardCharsets.UTF_8.name())}"

        fun isCasLoginRedirect(reply: HttpReply): Boolean {
            val loc = reply.header("Location")
            if (reply.status in 300..399 && loc != null && ("/cas/login" in loc || "/login" in loc.lowercase())) {
                return true
            }
            val ct = reply.header("Content-Type").orEmpty()
            val body = reply.bodyText
            return "text/html" in ct && ("name=\"_eventId\"" in body || "/cas/login?redirectUrl=" in body)
        }

        internal fun encryptRsa(publicKeyBase64: String, plainText: String): String {
            val clean = publicKeyBase64.replace("\\s".toRegex(), "")
            val keyBytes = Base64.getDecoder().decode(clean)
            val pubKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, pubKey)
            val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            return Base64.getEncoder().encodeToString(encrypted)
        }

        internal fun parsePublicKey(json: String): String? =
            Regex(""""publicKey"\s*:\s*"([^"]+)"""").find(json)?.groupValues?.get(1)

        internal fun hiddenValue(html: String, name: String): String {
            val re = Regex("""name\s*=\s*["']${Regex.escape(name)}["'][^>]*value\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
            return re.find(html)?.groupValues?.get(1) ?: error("登录页缺少表单字段: $name")
        }

        internal fun parseHiddenFields(html: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            val inputRe = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
            val typeRe = Regex("""\btype\s*=\s*["']?([^"'\s>]+)""", RegexOption.IGNORE_CASE)
            val nameRe = Regex("""\bname\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
            val valRe = Regex("""\bvalue\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
            for (m in inputRe.findAll(html)) {
                val tag = m.value
                val type = typeRe.find(tag)?.groupValues?.get(1)?.lowercase()
                if (type != null && type != "hidden") continue
                val name = nameRe.find(tag)?.groupValues?.get(1) ?: continue
                val value = valRe.find(tag)?.groupValues?.get(1) ?: ""
                if (name !in out || value.isNotEmpty()) out[name] = value
            }
            return out
        }

        internal fun extractErrorMessage(html: String): String? {
            val raw = Regex("""id\s*=\s*["']errormsghide["'][^>]*>([\s\S]*?)</""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1) ?: return null
            return stripTags(raw).ifEmpty { null }
        }

        internal fun parseMfaChallenge(html: String, ul: String, pl: String): HustMfaChallenge? {
            val hasPhoneCode = Regex("""name\s*=\s*["']phoneCode["']|id\s*=\s*["']phoneCode2?["']""", RegexOption.IGNORE_CASE)
                .containsMatchIn(html)
            if (!hasPhoneCode) return null

            val msg = extractErrorMessage(html)
            val text = visibleText(html)
            val twoFactor = TWO_FACTOR_RE.containsMatchIn(text)
            val msgIsMfa = msg != null && MFA_MESSAGE_RE.containsMatchIn(msg)
            if (!twoFactor && !msgIsMfa) return null

            val channelSource = if (msg != null && "企业微信" in msg) msg else text
            val channel = if ("企业微信" in channelSource) "企业微信" else null
            return HustMfaChallenge(
                message = msg ?: "双因子认证：请输入动态验证码",
                channel = channel,
                html = html,
                ul = ul,
                pl = pl,
            )
        }

        private fun stripTags(html: String): String =
            html.replace(Regex("<[^>]*>"), "")
                .replace("&nbsp;", " ", ignoreCase = true)
                .replace("&amp;", "&", ignoreCase = true)
                .replace(Regex("\\s+"), " ")
                .trim()

        private fun visibleText(html: String): String = stripTags(
            html.replace(Regex("""<script\b[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("""<style\b[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " "),
        )

        private fun encodeForm(params: Map<String, String>): String =
            params.entries.joinToString("&") { (k, v) ->
                "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
            }

        private val MFA_MESSAGE_RE = Regex("动态验证码|二次验证|双因子|双因素|验证码已发送|手机验证码|企业微信|MFA", RegexOption.IGNORE_CASE)
        private val TWO_FACTOR_RE = Regex("双因子|双因素")
    }
}
