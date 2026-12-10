package com.aaaa0ggmc.campusledger.data

import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.RateProvider
import com.aaaa0ggmc.campusledger.core.RateRepository
import com.aaaa0ggmc.campusledger.data.db.ExchangeRateEntity
import com.aaaa0ggmc.campusledger.data.db.LedgerDatabase
import com.aaaa0ggmc.campusledger.data.db.MetaEntity

/**
 * 汇率查询顺序：手动覆盖 → 未过期缓存 → [provider] → 过期缓存。
 * URL 为空时 refresh 返回 Failure，不绑定具体服务商。
 */
class RateRepositoryImpl(
    private val db: LedgerDatabase,
    private val clock: Clock,
    private val provider: RateProvider,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
) : RateRepository {
    private val rates = db.rates()
    private val meta = db.meta()

    override suspend fun rate(from: String, to: String): Double? {
        val src = from.uppercase()
        val dst = to.uppercase()
        if (src == dst) return 1.0
        rates.get(src, dst)?.takeIf { it.manual }?.let { return it.rate }
        val fresh = rates.get(src, dst)?.takeIf { clock.nowMillis() - it.fetchedAtMillis <= ttlMillis }
        if (fresh != null) return fresh.rate
        refresh()
        rates.get(src, dst)?.let { return it.rate }
        return null
    }

    override suspend fun refresh(): Result<Int> {
        val url = currentSourceUrl()
        if (url.isNullOrBlank()) return Result.failure(IllegalStateException("rate source url is empty"))
        val fetched = provider.fetch("USD")
        return fetched.map { table ->
            val now = clock.nowMillis()
            var n = 0
            for ((code, value) in table) {
                if (value == 0.0) continue
                rates.upsert(
                    ExchangeRateEntity(
                        fromCurrency = "USD",
                        toCurrency = code.uppercase(),
                        rate = value,
                        fetchedAtMillis = now,
                        manual = false,
                    ),
                )
                rates.upsert(
                    ExchangeRateEntity(
                        fromCurrency = code.uppercase(),
                        toCurrency = "USD",
                        rate = 1.0 / value,
                        fetchedAtMillis = now,
                        manual = false,
                    ),
                )
                n++
            }
            n
        }
    }

    override suspend fun setManualOverride(from: String, to: String, rate: Double?) {
        val src = from.uppercase()
        val dst = to.uppercase()
        if (rate == null) {
            rates.deleteManual(src, dst)
            return
        }
        rates.upsert(
            ExchangeRateEntity(
                fromCurrency = src,
                toCurrency = dst,
                rate = rate,
                fetchedAtMillis = clock.nowMillis(),
                manual = true,
            ),
        )
    }

    override suspend fun currentSourceUrl(): String? = meta.get(KEY_SOURCE_URL)?.value

    override suspend fun setSourceUrl(url: String?) {
        meta.put(MetaEntity(KEY_SOURCE_URL, url))
    }

    companion object {
        const val KEY_SOURCE_URL = "rate_source_url"
        const val DEFAULT_TTL_MILLIS = 12L * 60L * 60L * 1000L
    }
}
