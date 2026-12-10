package com.aaaa0ggmc.campusledger.data

import com.aaaa0ggmc.campusledger.core.Clock
import com.aaaa0ggmc.campusledger.core.RateProvider
import com.aaaa0ggmc.campusledger.core.RateRepository
import com.aaaa0ggmc.campusledger.data.db.ExchangeRateEntity
import com.aaaa0ggmc.campusledger.data.db.LedgerDatabase
import com.aaaa0ggmc.campusledger.data.db.MetaEntity

/**
 * 汇率查询顺序：手动覆盖 → 未过期缓存（直查或 USD 桥接） → [provider] 刷新 → 过期缓存 → 离线兜底参考汇率。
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

        // 1. 手动覆盖优先（直查或反向）
        rates.get(src, dst)?.takeIf { it.manual }?.let { return it.rate }
        rates.get(dst, src)?.takeIf { it.manual && it.rate > 0.0 }?.let { return 1.0 / it.rate }

        // 2. 未过期缓存（直查或 USD 桥接）
        lookupCached(src, dst, onlyFresh = true)?.let { return it }

        // 3. 尝试刷新网络汇率
        refresh()
        lookupCached(src, dst, onlyFresh = false)?.let { return it }

        // 4. 离线兜底（首次无网也能记外币账）
        val s = FALLBACK_PER_USD[src]
        val d = FALLBACK_PER_USD[dst]
        if (s != null && d != null && s > 0.0) return d / s
        return null
    }

    private suspend fun lookupCached(src: String, dst: String, onlyFresh: Boolean): Double? {
        val now = clock.nowMillis()
        fun valid(e: ExchangeRateEntity?) =
            e != null && e.rate > 0.0 && (!onlyFresh || now - e.fetchedAtMillis <= ttlMillis)

        rates.get(src, dst)?.takeIf(::valid)?.let { return it.rate }
        rates.get(dst, src)?.takeIf(::valid)?.let { return 1.0 / it.rate }

        // 通过 USD 桥接：src -> USD -> dst
        if (src != "USD" && dst != "USD") {
            val usdToSrc = rates.get("USD", src)?.takeIf(::valid)?.rate
            val usdToDst = rates.get("USD", dst)?.takeIf(::valid)?.rate
            if (usdToSrc != null && usdToDst != null) return usdToDst / usdToSrc
        }
        return null
    }

    override suspend fun refresh(): Result<Int> {
        val url = currentSourceUrl()
        if (url.isNullOrBlank()) return Result.failure(IllegalStateException("汇率源 URL 为空"))
        val fetched = provider.fetch("USD")
        return fetched.map { table ->
            val now = clock.nowMillis()
            var n = 0
            for ((code, value) in table) {
                if (value <= 0.0) continue
                val upper = code.uppercase()
                // 不覆盖用户手动设置的汇率
                if (rates.get("USD", upper)?.manual != true) {
                    rates.upsert(ExchangeRateEntity("USD", upper, value, now, manual = false))
                }
                if (rates.get(upper, "USD")?.manual != true) {
                    rates.upsert(ExchangeRateEntity(upper, "USD", 1.0 / value, now, manual = false))
                }
                n++
            }
            n
        }
    }

    override suspend fun setManualOverride(from: String, to: String, rate: Double?) {
        val src = from.uppercase()
        val dst = to.uppercase()
        if (rate == null || rate <= 0.0) {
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

    override suspend fun currentSourceUrl(): String? {
        val stored = meta.get(KEY_SOURCE_URL)
        return if (stored == null) DefaultRateProvider.DEFAULT_URL else stored.value
    }

    override suspend fun setSourceUrl(url: String?) {
        meta.put(MetaEntity(KEY_SOURCE_URL, url?.trim()))
    }

    override suspend fun currentRatesPath(): String =
        meta.get(KEY_RATES_PATH)?.value?.takeIf { it.isNotBlank() } ?: DefaultRateProvider.DEFAULT_RATES_PATH

    override suspend fun setRatesPath(path: String) {
        meta.put(MetaEntity(KEY_RATES_PATH, path.trim().ifBlank { DefaultRateProvider.DEFAULT_RATES_PATH }))
    }

    companion object {
        const val KEY_SOURCE_URL = "rate_source_url"
        const val KEY_RATES_PATH = "rate_source_path"
        const val DEFAULT_TTL_MILLIS = 12L * 60L * 60L * 1000L

        /** 离线参考汇率（以 1 USD 计），仅在网络与本地缓存均不可用时兜底。 */
        val FALLBACK_PER_USD: Map<String, Double> = mapOf(
            "USD" to 1.0,
            "CNY" to 7.25,
            "EUR" to 0.92,
            "GBP" to 0.79,
            "JPY" to 152.0,
            "HKD" to 7.78,
            "KRW" to 1380.0,
            "SGD" to 1.34,
            "CAD" to 1.39,
            "AUD" to 1.53,
        )
    }
}
