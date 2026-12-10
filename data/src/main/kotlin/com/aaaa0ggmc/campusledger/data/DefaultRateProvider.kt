package com.aaaa0ggmc.campusledger.data

import com.aaaa0ggmc.campusledger.core.RateProvider
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 可配置汇率源。url 为空时返回 Failure，不预设服务商。
 * [RateSourceConfig.ratesPath] 用点号下钻 JSON 对象，例如 "rates"。
 * [RateSourceConfig.baseParam] 非空时把基准币种作为 query 参数附上。
 */
data class RateSourceConfig(
    val url: String,
    val ratesPath: String,
    val baseParam: String? = null,
)

class DefaultRateProvider(
    private val config: RateSourceConfig,
) : RateProvider {
    override suspend fun fetch(base: String): Result<Map<String, Double>> {
        if (config.url.isBlank()) {
            return Result.failure(IllegalStateException("rate source url is empty"))
        }
        return runCatching {
            val target = buildUrl(base)
            val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("rate source HTTP $code")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseRates(body)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun buildUrl(base: String): String {
        val param = config.baseParam
        if (param.isNullOrBlank()) return config.url
        val sep = if ('?' in config.url) '&' else '?'
        return config.url + sep + param + "=" + base
    }

    private fun parseRates(body: String): Map<String, Double> {
        var node: Any = JSONObject(body)
        for (part in config.ratesPath.split('.').filter { it.isNotEmpty() }) {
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
            out[key.uppercase()] = number
        }
        return out
    }
}
