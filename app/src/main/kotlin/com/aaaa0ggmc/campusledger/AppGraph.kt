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
import com.aaaa0ggmc.campusledger.importers.AlipayCsvSource
import com.aaaa0ggmc.campusledger.importers.WechatXlsxSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
        }
        val dc = requireContainer()
        scope.launch {
            dc.meta.ensureDefaults()
            dc.auditLog.loadIfNeeded()
            persistentGrantStore.load()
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
