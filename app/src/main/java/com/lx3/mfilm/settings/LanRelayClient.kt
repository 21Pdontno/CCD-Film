package com.lx3.mfilm.settings

import com.google.gson.Gson
import com.lx3.mfilm.model.DevelopSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Lightweight zero-dependency HTTP client for pushing RAW/JPEG photos + star ratings + DevelopSettings
 * from CCD-Film Android directly to CCD-Film Studio on Windows over local Wi-Fi.
 */
object LanRelayClient {
    private val gson = Gson()
    private const val MAX_PING_RESPONSE_BYTES = 4096

    data class Endpoint(val baseUrl: String, val pin: String)

    private fun isPrivateLanHost(host: String): Boolean {
        val h = host.trim().trim('[', ']').lowercase()
        if (h.isBlank()) return false
        if (h == "localhost" || h == "::1") return true
        val addr = runCatching {
            // Only parse numeric IP literals to avoid DNS rebinding to external/metadata hosts
            if (h.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) || h.contains(':')) {
                InetAddress.getByName(h)
            } else null
        }.getOrNull() ?: return false
        return when (addr) {
            is Inet4Address -> {
                val b = addr.address
                val o0 = b[0].toInt() and 0xFF
                val o1 = b[1].toInt() and 0xFF
                o0 == 127 || o0 == 10 || (o0 == 172 && o1 in 16..31) || (o0 == 192 && o1 == 168)
            }
            is Inet6Address -> addr.isLoopbackAddress || addr.isSiteLocalAddress
            else -> false
        }
    }

    private fun extractPinParam(part: String?): String {
        if (part.isNullOrBlank()) return ""
        return part.split('&')
            .firstOrNull { it.startsWith("pin=") }
            ?.substringAfter("pin=")
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault("") }
            .orEmpty()
    }

    /** Accepts full QR URL (`http://192.168.1.5:19532/#pin=123456` or `?pin=123456`) or manual LAN host + pin. */
    fun parseEndpoint(rawUrlOrHost: String, manualPin: String = ""): Endpoint? {
        val trimmed = rawUrlOrHost.trim()
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return runCatching {
            val uri = URI.create(withScheme)
            val scheme = uri.scheme?.lowercase() ?: return@runCatching null
            if (scheme != "http" && scheme != "https") return@runCatching null
            val host = uri.host ?: return@runCatching null
            if (!isPrivateLanHost(host)) return@runCatching null
            val portPart = if (uri.port > 0) ":${uri.port}" else ":19532"
            val hostFormatted = if (host.contains(':')) "[$host]" else host
            val base = "$scheme://$hostFormatted$portPart"
            val pinFromUrl = extractPinParam(uri.rawFragment).ifBlank { extractPinParam(uri.rawQuery) }
            val finalPin = pinFromUrl.ifBlank { manualPin.trim() }
            if (finalPin.length < 4 || finalPin.length > 64) null else Endpoint(base, finalPin)
        }.getOrNull()
    }

    private fun readBounded(stream: java.io.InputStream?, maxBytes: Int): String {
        if (stream == null) return ""
        return stream.use { inp ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            var total = 0
            while (total < maxBytes) {
                val n = inp.read(buf, 0, minOf(buf.size, maxBytes - total))
                if (n < 0) break
                out.write(buf, 0, n)
                total += n
            }
            out.toString(Charsets.UTF_8.name())
        }
    }

    suspend fun ping(endpoint: Endpoint): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = URI.create("${endpoint.baseUrl}/ping")
            require(isPrivateLanHost(uri.host.orEmpty())) { "仅允许连接局域网私有地址" }
            val conn = (uri.toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("X-CCD-Pin", endpoint.pin)
            }
            try {
                val code = conn.responseCode
                readBounded(if (code in 200..299) conn.inputStream else conn.errorStream, MAX_PING_RESPONSE_BYTES)
                check(code in 200..299) { "连接被拒绝 (HTTP $code)：请核对 PIN 码" }
                "已连接电脑端 CCD-Film Studio"
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun uploadPhoto(
        endpoint: Endpoint,
        file: File,
        rating: Int,
        group: String,
        settings: DevelopSettings?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val q = "name=${enc(file.name)}&rating=$rating&group=${enc(group)}"
            val uri = URI.create("${endpoint.baseUrl}/upload?$q")
            require(isPrivateLanHost(uri.host.orEmpty())) { "仅允许上传至局域网私有地址" }
            val conn = (uri.toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 30000
                instanceFollowRedirects = false
                requestMethod = "POST"
                doOutput = true
                setFixedLengthStreamingMode(file.length())
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("X-CCD-Pin", endpoint.pin)
                if (settings != null) {
                    val safe = RecipeStore.sanitizeImportedSettings(settings)
                    val b64 = Base64.getEncoder().encodeToString(gson.toJson(safe).toByteArray(StandardCharsets.UTF_8))
                    setRequestProperty("X-CCD-Settings", b64)
                }
            }
            try {
                conn.outputStream.buffered().use { out ->
                    file.inputStream().buffered().use { it.copyTo(out) }
                }
                val code = conn.responseCode
                check(code in 200..299) { "上传 ${file.name} 失败 (HTTP $code)" }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}
