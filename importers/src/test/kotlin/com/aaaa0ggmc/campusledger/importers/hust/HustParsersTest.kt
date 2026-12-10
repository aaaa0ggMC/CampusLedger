package com.aaaa0ggmc.campusledger.importers.hust

import com.aaaa0ggmc.campusledger.core.EntryKind
import com.aaaa0ggmc.campusledger.core.EntrySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.util.Base64

class HustParsersTest {
    @Test
    fun parseMfaChallengeDetectsWecom2faAndIgnoresCaptchaError() {
        val mfaHtml = """
            <html><body>
            <span id="errormsghide">终端疑似发生变化，动态验证码已发送到您的企业微信</span>
            <input type="hidden" name="lt" value="LT-123" />
            <input type="hidden" name="execution" value="e2s1" />
            <input type="text" name="phoneCode" />
            </body></html>
        """.trimIndent()
        val mfa = HustCasClient.parseMfaChallenge(mfaHtml, "UL_ENC", "PL_ENC")
        assertNotNull(mfa)
        assertEquals("企业微信", mfa!!.channel)
        assertTrue(mfa.message.contains("动态验证码"))

        val hidden = HustCasClient.parseHiddenFields(mfaHtml)
        assertEquals("LT-123", hidden["lt"])
        assertEquals("e2s1", hidden["execution"])

        val captchaErrHtml = """
            <html><body>
            <span id="errormsghide">验证码错误</span>
            <input type="text" name="phoneCode" />
            </body></html>
        """.trimIndent()
        assertNull(HustCasClient.parseMfaChallenge(captchaErrHtml, "u", "p"))
    }

    @Test
    fun rsaEncryptProducesValidBase64() {
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val enc = HustCasClient.encryptRsa(pubB64, "SAMPLE_USER")
        assertTrue(enc.isNotBlank())
        assertTrue(Base64.getDecoder().decode(enc).size == 128)
    }

    @Test
    fun parseEcardJsonpAndConvertToImportedEntries() {
        val jsonp = """
            jQuery_1726000000({
              "retcode":"0",
              "rowcount":"2",
              "pagesize":"20",
              "nextpage":"2",
              "total":[
                {
                  "account":"123456",
                  "tranname":"卡账户消费",
                  "mercacc":"2000205",
                  "mercname":"紫菘一食堂",
                  "tranamt":"1250",
                  "sign_tranamt":"-1250",
                  "occtime":"20260916121500",
                  "remark":"posno:3100"
                },
                {
                  "account":"123456",
                  "tranname":"电子账户银行转账",
                  "mercacc":"1000001",
                  "mercname":"校园卡充值",
                  "tranamt":"10000",
                  "sign_tranamt":"10000",
                  "occtime":"20260916080000",
                  "remark":""
                }
              ]
            })
        """.trimIndent()

        val page = HustEcardClient.parseTransactionPage(jsonp)
        assertEquals(2, page.records.size)
        assertEquals(2, page.nextPage)

        val e1 = HustEcardClient.toImportedEntry(page.records[0])!!
        assertEquals(EntryKind.EXPENSE, e1.kind)
        assertEquals(EntrySource.HUST, e1.source)
        assertEquals(1250L, e1.amount.minor)
        assertEquals("CNY", e1.amount.currency)
        assertEquals("紫菘一食堂", e1.merchant)
        assertEquals("餐饮", e1.categoryHint)
        assertEquals(e1.dedupKey, HustEcardClient.toImportedEntry(page.records[0])!!.dedupKey)

        val e2 = HustEcardClient.toImportedEntry(page.records[1])!!
        assertEquals(EntryKind.INCOME, e2.kind)
        assertEquals(10000L, e2.amount.minor)
    }

    @Test
    fun cookieSnapshotRestoresDomainAndPathIsolation() {
        val s1 = HustHttpSession()
        s1.restoreCookies(
            listOf(
                HustCookie("CASTGC", "TGT-abc", "pass.hust.edu.cn", "/cas/"),
                HustCookie("JSESSIONID", "cas-sid", "pass.hust.edu.cn", "/cas"),
                HustCookie("JSESSIONID", "ecard-sid", "ecard.m.hust.edu.cn", "/wechat-web"),
            ),
        )
        assertEquals("TGT-abc", s1.getCookie("CASTGC", "https://pass.hust.edu.cn/cas/login"))
        assertEquals("ecard-sid", s1.getCookie("JSESSIONID", "http://ecard.m.hust.edu.cn/wechat-web/"))
        assertEquals("cas-sid", s1.getCookie("JSESSIONID", "https://pass.hust.edu.cn/cas/login"))
    }
}
