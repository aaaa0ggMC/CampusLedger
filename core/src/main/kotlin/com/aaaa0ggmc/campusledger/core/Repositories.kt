package com.aaaa0ggmc.campusledger.core

import kotlinx.coroutines.flow.Flow

/** 日历格子数据：某一天的汇总（本位币）。topCategory = 当天花费最大的分类，用作格子图标。 */
data class DaySummary(
    val epochDay: Long,
    val expenseMinor: Long,
    val incomeMinor: Long,
    val topCategory: Category?,
    val count: Int,
)

interface EntryRepository {
    fun observeEntries(ledgerId: Long, fromMillis: Long, toMillis: Long): Flow<List<Entry>>
    /** 按本地时区把 [fromEpochDay, toEpochDay] 逐日汇总；无流水的日子不出现。 */
    fun observeDaySummaries(ledgerId: Long, fromEpochDay: Long, toEpochDay: Long): Flow<List<DaySummary>>
    suspend fun add(entry: Entry): Long
    suspend fun update(entry: Entry)          // revision+1，写历史
    suspend fun softDelete(id: Long)
    suspend fun restore(id: Long)
    /** 已存在相同 dedupKey 则返回 false（不插入）。 */
    suspend fun addIfAbsent(entry: Entry): Boolean
}

interface MetaRepository {
    fun observeLedgers(): Flow<List<Ledger>>
    fun observeCategories(): Flow<List<Category>>
    fun observeAccounts(): Flow<List<Account>>
    suspend fun ensureDefaults()               // 首次启动：默认账本/分类/账户
    suspend fun addLedger(name: String, baseCurrency: String): Long
    suspend fun addAccount(name: String, currency: String): Long
}

interface SubscriptionRepository {
    fun observe(ledgerId: Long): Flow<List<Subscription>>
    suspend fun upsert(s: Subscription): Long
    suspend fun delete(id: Long)
    /** 把 nextDue <= today 的订阅补记成 Entry 并推进 nextDue；返回生成条数。幂等。 */
    suspend fun materializeDue(todayEpochDay: Long): Int
}

/** 汇率：先查缓存，过期/缺失时走已配置的接口；失败回落到缓存、手动覆盖或内置兜底。 */
interface RateRepository {
    suspend fun rate(from: String, to: String): Double?
    suspend fun refresh(): Result<Int>
    suspend fun setManualOverride(from: String, to: String, rate: Double?)
    suspend fun currentSourceUrl(): String?
    suspend fun setSourceUrl(url: String?)
    suspend fun currentRatesPath(): String
    suspend fun setRatesPath(path: String)
}
