package com.aaaa0ggmc.campusledger

import android.content.Context
import com.aaaa0ggmc.campusledger.agent.AgentGateway
import com.aaaa0ggmc.campusledger.agent.AgentGrant
import com.aaaa0ggmc.campusledger.agent.AmountPrecision
import com.aaaa0ggmc.campusledger.agent.DisclosureLevel
import com.aaaa0ggmc.campusledger.agent.GrantStore
import com.aaaa0ggmc.campusledger.core.AuditLog
import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.EntryRepository
import com.aaaa0ggmc.campusledger.core.ImportSource
import com.aaaa0ggmc.campusledger.core.MetaRepository
import com.aaaa0ggmc.campusledger.core.RateRepository
import com.aaaa0ggmc.campusledger.core.SubscriptionRepository
import com.aaaa0ggmc.campusledger.data.DataContainer
import com.aaaa0ggmc.campusledger.data.SafeStorage
import com.aaaa0ggmc.campusledger.importers.AlipayCsvSource
import com.aaaa0ggmc.campusledger.importers.WechatXlsxSource
import com.aaaa0ggmc.campusledger.importers.hust.HustCardSource
import com.aaaa0ggmc.campusledger.importers.hust.HustCasClient
import com.aaaa0ggmc.campusledger.importers.hust.HustCookie
import com.aaaa0ggmc.campusledger.importers.hust.HustEcardClient
import com.aaaa0ggmc.campusledger.importers.hust.HustHttpSession
import com.aaaa0ggmc.campusledger.importers.hust.HustLoginChallenge
import com.aaaa0ggmc.campusledger.importers.hust.HustLoginOutcome
import com.aaaa0ggmc.campusledger.importers.hust.HustMfaChallenge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * 组装根：整个 :app 里唯一引用 :data / :importers / :agent 实现的地方。
 * 所有 UI 页面只消费这里暴露的 :core 接口与状态。
 */
object AppGraph {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var container: DataContainer? = null

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _activeLedgerId = MutableStateFlow(1L)
    val activeLedgerId: StateFlow<Long> = _activeLedgerId.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _materializedCount = MutableStateFlow(0)
    val materializedCount: StateFlow<Int> = _materializedCount.asStateFlow()

    private val _grantsFlow = MutableStateFlow<List<AgentGrant>>(emptyList())
    val grantsFlow: StateFlow<List<AgentGrant>> = _grantsFlow.asStateFlow()

    private lateinit var persistentGrantStore: PersistentGrantStore
    lateinit var agentGateway: AgentGateway
        private set
    lateinit var hust: HustSessionController
        private set

    val alipaySource: ImportSource = AlipayCsvSource()
    val wechatSource: ImportSource = WechatXlsxSource()

    val entries: EntryRepository get() = requireContainer().entries
    val meta: MetaRepository get() = requireContainer().meta
    val subscriptions: SubscriptionRepository get() = requireContainer().subscriptions
    val rates: RateRepository get() = requireContainer().rates
    val auditLog: AuditLog get() = requireContainer().auditLog
    val clock: Clock get() = requireContainer().clock
    val grantStore: GrantStore get() = persistentGrantStore

    val supportedCurrencies = listOf("CNY", "USD", "EUR", "JPY", "HKD", "GBP", "KRW", "SGD")

    private fun requireContainer(): DataContainer =
        checkNotNull(container) { "AppGraph.init(context) must be called before use" }

    fun init(context: Context) {
        if (container != null) return
        synchronized(this) {
            if (container != null) return
            val dc = DataContainer(context.applicationContext)
            container = dc
            persistentGrantStore = PersistentGrantStore(dc, _grantsFlow, scope)
            agentGateway = AgentGateway(dc.entries, persistentGrantStore, dc.auditLog, dc.clock)
            hust = HustSessionController(dc.safeStorage)
        }
        val dc = requireContainer()
        scope.launch {
            dc.meta.ensureDefaults()
            dc.auditLog.loadIfNeeded()
            persistentGrantStore.load()
            hust.restoreFromSafeStorage()
            dc.getMeta(KEY_THEME)?.let { raw ->
                runCatching { ThemeMode.valueOf(raw) }.getOrNull()?.let { _themeMode.value = it }
            }
            val ledgers = dc.meta.observeLedgers().first()
            val savedLedger = dc.getMeta(KEY_LEDGER_ID)?.toLongOrNull()
            _activeLedgerId.value = ledgers.firstOrNull { it.id == savedLedger }?.id
                ?: ledgers.firstOrNull()?.id ?: 1L
            val today = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
            _materializedCount.value = runCatching { dc.subscriptions.materializeDue(today) }.getOrDefault(0)
            _ready.value = true
            // 后台静默更新汇率缓存（失败不影响启动）
            runCatching { dc.rates.refresh() }
        }
    }

    fun selectLedger(id: Long) {
        _activeLedgerId.value = id
        scope.launch { requireContainer().putMeta(KEY_LEDGER_ID, id.toString()) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        scope.launch { requireContainer().putMeta(KEY_THEME, mode.name) }
    }

    fun saveGrant(grant: AgentGrant) {
        persistentGrantStore.put(grant)
    }

    fun revokeGrant(agentId: String) {
        persistentGrantStore.revoke(agentId)
    }

    private const val KEY_LEDGER_ID = "active_ledger_id"
    private const val KEY_THEME = "theme_mode"
}

private class PersistentGrantStore(
    private val dc: DataContainer,
    private val flow: MutableStateFlow<List<AgentGrant>>,
    private val scope: CoroutineScope,
) : GrantStore {
    private val map = ConcurrentHashMap<String, AgentGrant>()

    suspend fun load() {
        val raw = dc.getMeta(KEY_GRANTS) ?: return
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ledgers = o.getJSONArray("ledgers")
                val ids = (0 until ledgers.length()).map { ledgers.getLong(it) }.toSet()
                val g = AgentGrant(
                    agentId = o.getString("id"),
                    ledgerIds = ids,
                    level = DisclosureLevel.valueOf(o.getString("level")),
                    fromMillis = o.getLong("from"),
                    toMillis = o.getLong("to"),
                    amountPrecision = AmountPrecision.valueOf(o.getString("prec")),
                    maxRows = o.getInt("maxRows"),
                    expiresAtMillis = if (o.isNull("exp")) null else o.getLong("exp"),
                    revoked = o.optBoolean("revoked", false),
                )
                map[g.agentId] = g
            }
            flow.value = map.values.sortedBy { it.agentId }
        }
    }

    private fun persistAsync() {
        val sorted = map.values.sortedBy { it.agentId }
        flow.value = sorted
        scope.launch {
            val arr = JSONArray()
            sorted.forEach { g ->
                val ids = JSONArray().apply { g.ledgerIds.forEach { put(it) } }
                arr.put(
                    JSONObject()
                        .put("id", g.agentId)
                        .put("ledgers", ids)
                        .put("level", g.level.name)
                        .put("from", g.fromMillis)
                        .put("to", g.toMillis)
                        .put("prec", g.amountPrecision.name)
                        .put("maxRows", g.maxRows)
                        .put("exp", g.expiresAtMillis ?: JSONObject.NULL)
                        .put("revoked", g.revoked),
                )
            }
            dc.putMeta(KEY_GRANTS, arr.toString())
        }
    }

    override fun get(agentId: String): AgentGrant? = map[agentId]

    override fun put(grant: AgentGrant) {
        map[grant.agentId] = grant
        persistAsync()
    }

    override fun revoke(agentId: String) {
        map.computeIfPresent(agentId) { _, old -> old.copy(revoked = true) }
        persistAsync()
    }

    override fun list(): List<AgentGrant> = map.values.sortedBy { it.agentId }

    companion object {
        private const val KEY_GRANTS = "agent_grants_v1"
    }
}

data class HustConnectionState(
    val connected: Boolean = false,
    val persisted: Boolean = false,
    val safeStorageAvailable: Boolean = false,
    val username: String? = null,
    val account: String? = null,
)

/**
 * HUST 校园卡会话控制器：封装 CAS 登录、2FA 提交、SafeStorage 加密持久化或一次性登录、以及流水拉取。
 */
class HustSessionController(private val safeStorage: SafeStorage) {
    private val http = HustHttpSession()
    private val cas = HustCasClient(http)
    private val ecard = HustEcardClient(cas)
    val source: ImportSource = HustCardSource(ecard)

    private val _state = MutableStateFlow(HustConnectionState(safeStorageAvailable = safeStorage.isAvailable))
    val state: StateFlow<HustConnectionState> = _state.asStateFlow()

    suspend fun restoreFromSafeStorage() = withContext(Dispatchers.IO) {
        val raw = safeStorage.getSecret(KEY_HUST_SESSION) ?: return@withContext
        runCatching {
            val o = JSONObject(raw)
            val arr = o.getJSONArray("cookies")
            val cookies = (0 until arr.length()).map { i ->
                val c = arr.getJSONObject(i)
                HustCookie(c.getString("n"), c.getString("v"), c.getString("d"), c.getString("p"))
            }
            if (cookies.isNotEmpty()) {
                http.restoreCookies(cookies)
                val acc = o.optString("account").ifBlank { null }
                ecard.cachedAccount = acc
                _state.value = HustConnectionState(
                    connected = true,
                    persisted = true,
                    safeStorageAvailable = safeStorage.isAvailable,
                    username = o.optString("un").ifBlank { null },
                    account = acc,
                )
            }
        }
    }

    suspend fun beginLogin(): Result<HustLoginChallenge> = withContext(Dispatchers.IO) {
        cas.beginLogin()
    }

    suspend fun refreshCaptcha(): Result<ByteArray> = withContext(Dispatchers.IO) {
        cas.refreshCaptcha()
    }

    suspend fun submitCredentials(
        challenge: HustLoginChallenge,
        username: String,
        password: String,
        captchaCode: String,
        rememberInSafeStorage: Boolean,
    ): HustLoginOutcome = withContext(Dispatchers.IO) {
        val outcome = cas.submitCredentials(challenge, username, password, captchaCode)
        if (outcome is HustLoginOutcome.Success) {
            onAuthenticated(username.trim(), rememberInSafeStorage)
        }
        outcome
    }

    suspend fun submitMfa(
        mfa: HustMfaChallenge,
        phoneCode: String,
        username: String,
        rememberInSafeStorage: Boolean,
    ): HustLoginOutcome = withContext(Dispatchers.IO) {
        val outcome = cas.submitMfa(mfa, phoneCode)
        if (outcome is HustLoginOutcome.Success) {
            onAuthenticated(username.trim(), rememberInSafeStorage)
        }
        outcome
    }

    suspend fun fetchRecentMonths(months: Int): Result<List<com.aaaa0ggmc.campusledger.core.ImportedEntry>> =
        withContext(Dispatchers.IO) {
            val res = ecard.fetchRecentMonths(monthCount = months)
            if (res.isSuccess) {
                val cur = _state.value
                val acc = ecard.cachedAccount ?: cur.account
                _state.value = cur.copy(account = acc)
                if (cur.persisted) persistSession(cur.username, acc)
            } else if (res.exceptionOrNull()?.message?.startsWith("SESSION_EXPIRED") == true) {
                _state.value = _state.value.copy(connected = false)
            }
            res
        }

    suspend fun logout() = withContext(Dispatchers.IO) {
        http.clearCookies()
        ecard.cachedAccount = null
        safeStorage.clearSecret(KEY_HUST_SESSION)
        _state.value = HustConnectionState(safeStorageAvailable = safeStorage.isAvailable)
    }

    private suspend fun onAuthenticated(username: String, remember: Boolean) {
        val acc = runCatching { ecard.fetchAccount() }.getOrNull()
        val saved = if (remember && safeStorage.isAvailable) persistSession(username, acc) else false
        _state.value = HustConnectionState(
            connected = true,
            persisted = saved,
            safeStorageAvailable = safeStorage.isAvailable,
            username = username.ifBlank { null },
            account = acc,
        )
    }

    private suspend fun persistSession(username: String?, account: String?): Boolean {
        val arr = JSONArray()
        http.snapshotCookies().forEach { c ->
            arr.put(JSONObject().put("n", c.name).put("v", c.value).put("d", c.domain).put("p", c.path))
        }
        val payload = JSONObject()
            .put("un", username.orEmpty())
            .put("account", account.orEmpty())
            .put("cookies", arr)
            .toString()
        return safeStorage.putSecret(KEY_HUST_SESSION, payload)
    }

    companion object {
        private const val KEY_HUST_SESSION = "hust_cas_session_v1"
    }
}
