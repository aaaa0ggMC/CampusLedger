package com.aaaa0ggmc.campusledger.importers.hust

import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class HustCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
)

data class HttpReply(
    val status: Int,
    val headers: Map<String, List<String>>,
    val bodyBytes: ByteArray,
) {
    val bodyText: String get() = bodyBytes.toString(StandardCharsets.UTF_8)
    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

/**
 * 轻量纯 JVM HTTP 会话：不自动跟随 302，按 domain + path 隔离 cookie（兼容 CAS 与 ecard 同名 JSESSIONID）。
 */
class HustHttpSession {
    private val cookies = LinkedHashMap<String, HustCookie>()

    fun snapshotCookies(): List<HustCookie> = synchronized(cookies) { cookies.values.toList() }

    fun restoreCookies(list: List<HustCookie>) = synchronized(cookies) {
        cookies.clear()
        list.forEach { c -> cookies[cookieKey(c.domain, c.path, c.name)] = c }
    }

    fun clearCookies() = synchronized(cookies) { cookies.clear() }

    fun getCookie(name: String, hostOrUrl: String): String? = synchronized(cookies) {
        val (host, reqPath) = parseHostPath(hostOrUrl)
        cookies.values
            .filter { it.name == name && hostMatches(host, it.domain) && pathMatches(reqPath, it.path) }
            .maxByOrNull { it.path.length }
            ?.value
    }

    fun deleteCookie(name: String, host: String) = synchronized(cookies) {
        val target = host.lowercase()
        cookies.entries.removeAll { (_, c) -> c.name == name && c.domain.lowercase() == target }
    }

    fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        omitCookies: Boolean = false,
    ): HttpReply = request("GET", url, null, headers, omitCookies)

    fun post(
        url: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        omitCookies: Boolean = false,
    ): HttpReply = request("POST", url, body?.toByteArray(StandardCharsets.UTF_8), headers, omitCookies)

    private fun request(
        method: String,
        urlStr: String,
        body: ByteArray?,
        headers: Map<String, String>,
        omitCookies: Boolean,
    ): HttpReply {
        val url = URL(urlStr)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (!omitCookies) {
                val cookieHeader = buildCookieHeader(url.host, url.path.ifEmpty { "/" })
                if (cookieHeader.isNotEmpty()) setRequestProperty("Cookie", cookieHeader)
            }
            if (body != null) {
                doOutput = true
                setFixedLengthStreamingMode(body.size)
            } else if (method == "POST") {
                doOutput = true
                setFixedLengthStreamingMode(0)
            }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body) }
            }
            val status = conn.responseCode
            val headerMap = LinkedHashMap<String, List<String>>()
            conn.headerFields.forEach { (k, v) ->
                if (k != null && v != null) headerMap[k] = v
            }
            headerMap.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value }
                .forEach { raw -> storeSetCookie(raw, url.host, url.path.ifEmpty { "/" }) }

            val stream = if (status in 200..399) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val bytes = runCatching { stream?.use { it.readBytes() } ?: ByteArray(0) }.getOrDefault(ByteArray(0))
            return HttpReply(status, headerMap, bytes)
        } finally {
            conn.disconnect()
        }
    }

    private fun storeSetCookie(raw: String, defaultHost: String, defaultPath: String) {
        val parts = raw.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return
        val eq = parts[0].indexOf('=')
        if (eq <= 0) return
        val name = parts[0].substring(0, eq).trim()
        val value = parts[0].substring(eq + 1).trim()
        var domain = defaultHost.lowercase()
        var path = defaultPath.substringBeforeLast('/', "").ifEmpty { "/" }
        var maxAgeZero = false

        for (attr in parts.drop(1)) {
            val idx = attr.indexOf('=')
            val k = (if (idx > 0) attr.substring(0, idx) else attr).trim().lowercase()
            val v = if (idx > 0) attr.substring(idx + 1).trim() else ""
            when (k) {
                "domain" -> if (v.isNotEmpty()) domain = v.trimStart('.').lowercase()
                "path" -> if (v.isNotEmpty()) path = v
                "max-age" -> if (v.toLongOrNull()?.let { it <= 0L } == true) maxAgeZero = true
            }
        }
        val key = cookieKey(domain, path, name)
        synchronized(cookies) {
            if (maxAgeZero || value.isEmpty()) cookies.remove(key)
            else cookies[key] = HustCookie(name, value, domain, path)
        }
    }

    private fun buildCookieHeader(host: String, path: String): String = synchronized(cookies) {
        cookies.values
            .filter { hostMatches(host, it.domain) && pathMatches(path, it.path) }
            .sortedByDescending { it.path.length }
            .joinToString("; ") { "${it.name}=${it.value}" }
    }

    private fun cookieKey(domain: String, path: String, name: String) =
        "${domain.lowercase()}|$path|$name"

    private fun parseHostPath(hostOrUrl: String): Pair<String, String> =
        if (hostOrUrl.startsWith("http://") || hostOrUrl.startsWith("https://")) {
            val u = URL(hostOrUrl)
            u.host.lowercase() to u.path.ifEmpty { "/" }
        } else {
            hostOrUrl.lowercase() to "/"
        }

    private fun hostMatches(reqHost: String, cookieDomain: String): Boolean {
        val h = reqHost.lowercase()
        val d = cookieDomain.lowercase()
        return h == d || h.endsWith(".$d")
    }

    private fun pathMatches(reqPath: String, cookiePath: String): Boolean {
        if (cookiePath == "/") return true
        val norm = if (cookiePath.endsWith("/")) cookiePath.dropLast(1) else cookiePath
        return reqPath == norm || reqPath.startsWith("$norm/")
    }

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}
