package com.aaaa0ggmc.campusledger.data

import com.aaaa0ggmc.campusledger.core.RateProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 可配置汇率源。
 * [RateSourceConfig.url] 支持 `{base}` 占位符，或通过 [baseParam] 作为 query 参数附上。
 * [RateSourceConfig.ratesPath] 用点号下钻 JSON 对象，例如 "rates"。
 */
data class RateSourceConfig(
    val url: String,
    val ratesPath: String = "rates",
    val baseParam: String? = null,
)

class DefaultRateProvider(
    private val configSupplier: suspend () -> RateSourceConfig,
) : RateProvider {
    constructor(config: RateSourceConfig) : this({ config })

    override suspend fun fetch(base: String): Result<Map<String, Double>> = withContext(Dispatchers.IO) {
        val cfg = configSupplier()
        if (cfg.url.isBlank()) {
            return@withContext Result.failure(IllegalStateException("rate source url is empty"))
        }
        runCatching {
            val target = buildUrl(cfg, base.uppercase())
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "CampusLedger/0.1")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("rate source HTTP $code")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseRates(body, cfg.ratesPath)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun buildUrl(cfg: RateSourceConfig, base: String): String {
        if ("{base}" in cfg.url) return cfg.url.replace("{base}", base)
        val param = cfg.baseParam
        if (param.isNullOrBlank()) return cfg.url
        val sep = if ('?' in cfg.url) '&' else '?'
        return cfg.url + sep + param + "=" + base
    }

    private fun parseRates(body: String, ratesPath: String): Map<String, Double> {
        var node: Any = JSONObject(body)
        for (part in ratesPath.split('.').filter { it.isNotEmpty() }) {
            node = (node as JSONObject).get(part)
        }
        val obj = node as JSONObject
        val out = LinkedHashMap<String, Double>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = obj.get(key)
            val number = when (value) {
                is Number -> value.toDouble()
                is String -> value.toDoubleOrNull() ?: continue
                else -> continue
            }
            if (number > 0.0) out[key.uppercase()] = number
        }
        return out
    }

    companion object {
        /** 默认免费免 Key 接口：ExchangeRate-API Open Access (每日更新，返回 {"rates":{...}}) */
        const val DEFAULT_URL = "https://open.er-api.com/v6/latest/{base}"
        const val DEFAULT_RATES_PATH = "rates"
    }
}
