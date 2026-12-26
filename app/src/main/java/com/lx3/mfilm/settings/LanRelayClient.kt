package com.lx3.mfilm.settings

import com.lx3.mfilm.model.DevelopSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.Url
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.OutputStreamContent
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Ktor OkHttp LAN relay client (reuses already-installed `io.ktor:ktor-client-okhttp:3.0.2`).
 * Fixes IPv6 private range checks (ULA `fc00::/7` + link-local `fe80::/10`) and replaces raw
 * `HttpURLConnection` + Gson.
 */
object LanRelayClient {
    private const val MAX_PING_RESPONSE_BYTES = 4096

    private val client by lazy {
        HttpClient(OkHttp) {
            followRedirects = false
            install(HttpTimeout) {
                connectTimeoutMillis = 4_000
                requestTimeoutMillis = 35_000
                socketTimeoutMillis = 30_000
            }
        }
    }

    data class Endpoint(val baseUrl: String, val pin: String)

    internal fun isPrivateLanHost(host: String): Boolean {
        val h = host.trim().trim('[', ']').substringBefore('%').lowercase()
        if (h.isBlank()) return false
        if (h == "localhost" || h == "::1") return true
        val addr = runCatching {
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
            is Inet6Address -> {
                val b = addr.address
                val b0 = b[0].toInt() and 0xFF
                val b1 = b[1].toInt() and 0xFF
                val isUla = (b0 and 0xFE) == 0xFC            // fc00::/7
                val isLinkLocal = b0 == 0xFE && (b1 and 0xC0) == 0x80 // fe80::/10
                addr.isLoopbackAddress || isUla || isLinkLocal
            }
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

    fun parseEndpoint(rawUrlOrHost: String, manualPin: String = ""): Endpoint? {
        val trimmed = rawUrlOrHost.trim()
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return runCatching {
            val url = Url(withScheme)
            val scheme = url.protocol.name.lowercase()
            if (scheme != "http" && scheme != "https") return@runCatching null
            val host = url.host.trim('[', ']')
            if (!isPrivateLanHost(host)) return@runCatching null
            val port = if (url.specifiedPort > 0) url.specifiedPort else 19532
            val hostFmt = if (host.contains(':')) "[$host]" else host
            val base = "$scheme://$hostFmt:$port"
            val pinFromFrag = extractPinParam(url.fragment)
            val pinFromQuery = url.parameters["pin"].orEmpty()
            val finalPin = pinFromFrag.ifBlank { pinFromQuery }.ifBlank { manualPin.trim() }
            if (finalPin.length < 4 || finalPin.length > 64) null else Endpoint(base, finalPin)
        }.getOrNull()
    }

    suspend fun ping(endpoint: Endpoint): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = Url("${endpoint.baseUrl}/ping")
            require(isPrivateLanHost(url.host)) { "仅允许连接局域网私有地址" }
            val resp = client.get(url) {
                header("X-CCD-Pin", endpoint.pin)
            }
            // Drain bounded body cleanly
            val ch = resp.bodyAsChannel()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (out.size() < MAX_PING_RESPONSE_BYTES) {
                val n = ch.readAvailable(buf, 0, minOf(buf.size, MAX_PING_RESPONSE_BYTES - out.size()))
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            check(resp.status.isSuccess()) { "连接被拒绝 (HTTP ${resp.status.value})：请核对 PIN 码" }
            "已连接电脑端 CCD-Film Studio"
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
            val q = "name=${file.name.encodeURLQueryComponent()}&rating=$rating&group=${group.encodeURLQueryComponent()}"
            val url = Url("${endpoint.baseUrl}/upload?$q")
            require(isPrivateLanHost(url.host)) { "仅允许上传至局域网私有地址" }
            val resp = client.post(url) {
                header("X-CCD-Pin", endpoint.pin)
                if (settings != null) {
                    val safe = RecipeStore.sanitizeImportedSettings(settings)
                    val b64 = Base64.getEncoder().encodeToString(DarkroomJson.encodeToString(safe).toByteArray(StandardCharsets.UTF_8))
                    header("X-CCD-Settings", b64)
                }
                setBody(
                    if (file.length() <= 8L * 1024L * 1024L) {
                        ByteArrayContent(file.readBytes(), ContentType.Application.OctetStream)
                    } else {
                        OutputStreamContent(
                            body = { file.inputStream().buffered().use { inp -> inp.copyTo(this) } },
                            contentType = ContentType.Application.OctetStream,
                            contentLength = file.length()
                        )
                    }
                )
            }
            check(resp.status.isSuccess()) { "上传 ${file.name} 失败 (HTTP ${resp.status.value})" }
        }
    }
}
