package com.aaaa0ggmc.campusledger.data

import android.content.Context
import androidx.room.Room
import com.aaaa0ggmc.campusledger.core.AuditLog
import com.aaaa0ggmc.campusledger.core.AuditRecord
import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.EntryRepository
import com.aaaa0ggmc.campusledger.core.MetaRepository
import com.aaaa0ggmc.campusledger.core.RateRepository
import com.aaaa0ggmc.campusledger.core.SubscriptionRepository
import com.aaaa0ggmc.campusledger.data.db.LedgerDatabase
import com.aaaa0ggmc.campusledger.data.db.MetaEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

class SystemClock : Clock {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun zoneOffsetSeconds(atMillis: Long): Int =
        ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(atMillis)).totalSeconds
}

/**
 * 审计日志：把最近 200 条记录持久化在 meta 表中（无需改数据库 schema），并提供实时 Flow。
 */
class MetaAuditLog(private val db: LedgerDatabase) : AuditLog {
    private val state = MutableStateFlow<List<AuditRecord>>(emptyList())
    @Volatile private var loaded = false

    suspend fun loadIfNeeded() {
        if (loaded) return
        loaded = true
        val raw = db.meta().get(KEY_AUDIT)?.value ?: return
        val parsed = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                AuditRecord(
                    agentId = o.getString("a"),
                    atMillis = o.getLong("t"),
                    action = o.getString("act"),
                    detail = o.getString("d"),
                )
            }
        }.getOrDefault(emptyList())
        state.value = parsed
    }

    override suspend fun append(r: AuditRecord) {
        loadIfNeeded()
        var snapshot: List<AuditRecord> = emptyList()
        state.update { cur ->
            (listOf(r) + cur).take(200).also { snapshot = it }
        }
        val arr = JSONArray()
        snapshot.forEach { rec ->
            arr.put(
                JSONObject()
                    .put("a", rec.agentId)
                    .put("t", rec.atMillis)
                    .put("act", rec.action)
                    .put("d", rec.detail),
            )
        }
        db.meta().put(MetaEntity(KEY_AUDIT, arr.toString()))
    }

    override fun observe(agentId: String?): Flow<List<AuditRecord>> =
        state.map { list -> if (agentId == null) list else list.filter { it.agentId == agentId } }

    companion object {
        private const val KEY_AUDIT = "agent_audit_log_v1"
    }
}

/** `:data` 模块的对外组装入口。上层只需要持有此对象中的 `:core` 接口。 */
class DataContainer(context: Context) {
    val clock: Clock = SystemClock()
    val db: LedgerDatabase = Room.databaseBuilder(
        context.applicationContext,
        LedgerDatabase::class.java,
        "campus_ledger.db",
    ).build()

    private val rateProvider = DefaultRateProvider {
        val url = db.meta().get(RateRepositoryImpl.KEY_SOURCE_URL)?.let { it.value.orEmpty() }
            ?: DefaultRateProvider.DEFAULT_URL
        val path = db.meta().get(RateRepositoryImpl.KEY_RATES_PATH)?.value
            ?.takeIf { it.isNotBlank() } ?: DefaultRateProvider.DEFAULT_RATES_PATH
        RateSourceConfig(url = url, ratesPath = path)
    }

    val rates: RateRepository = RateRepositoryImpl(db, clock, rateProvider)
    private val entryImpl = EntryRepositoryImpl(db, clock)
    val entries: EntryRepository = entryImpl
    val meta: MetaRepository = MetaRepositoryImpl(db)
    val subscriptions: SubscriptionRepository = SubscriptionRepositoryImpl(db, clock, entryImpl, rates)
    val auditLog: MetaAuditLog = MetaAuditLog(db)
    val safeStorage: SafeStorage = SafeStorage(db)

    /** 持久化任意键值（供上层保存当前账本 ID、主题模式、Agent 授权列表等轻量偏好）。 */
    suspend fun getMeta(key: String): String? = db.meta().get(key)?.value
    suspend fun putMeta(key: String, value: String?) = db.meta().put(MetaEntity(key, value))
}
