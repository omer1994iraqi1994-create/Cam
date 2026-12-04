package com.example.core.security

import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.URLEncoder

data class ParsedCameraQr(
    val name: String = "",
    val brand: String = "GENERIC",
    val host: String = "",
    val port: Int = 554,
    val onvifPort: Int = 80,
    val protocol: String = "RTSP",
    val streamPath: String = "/stream1",
    val subStreamPath: String = "/stream2",
    val username: String = "",
    val password: String = "",
    val channel: Int = 1,
    val rawSummary: String = ""
)

/**
 * Input validation, URL sanitization, XML escaping for SOAP envelopes,
 * path confinement checks, and QR payload parsing for cameras.
 */
object InputValidator {
    private val allowedStreamSchemes = setOf("rtsp", "rtsps", "http", "https")
    private val hostRegex = Regex("^[a-zA-Z0-9._:\\-\\[\\]]{1,253}$")
    private val safeUsernameRegex = Regex("^[a-zA-Z0-9._@\\-]{0,64}$")

    fun isValidHost(host: String): Boolean {
        val trimmed = host.trim()
        if (trimmed.isEmpty() || trimmed.length > 253) return false
        if (trimmed.contains("..") || trimmed.contains("/") || trimmed.contains("\\")) return false
        return hostRegex.matches(trimmed)
    }

    fun isValidPort(port: Int): Boolean = port in 1..65535

    fun isValidStreamPath(path: String): Boolean {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.length > 512) return false
        if (trimmed.contains("\r") || trimmed.contains("\n") || trimmed.contains(" ")) return false
        return trimmed.startsWith("/")
    }

    fun isValidStreamUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isBlank() || trimmed.length > 1024) return false
        if (trimmed.contains("\r") || trimmed.contains("\n")) return false
        return runCatching {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            scheme in allowedStreamSchemes && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun isValidUsername(username: String): Boolean = safeUsernameRegex.matches(username.trim())

    fun isLocalPrivateHost(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h.startsWith("192.168.") || h.startsWith("10.")) return true
        if (h.startsWith("172.")) {
            val second = h.split(".").getOrNull(1)?.toIntOrNull() ?: return false
            return second in 16..31
        }
        return h.endsWith(".local") || h.endsWith(".lan")
    }

    fun isLoopbackOrMetadataHost(host: String): Boolean {
        val h = host.trim().lowercase()
        return h == "169.254.169.254" || h == "metadata.google.internal"
    }

    /** Escapes untrusted values before interpolating inside ONVIF SOAP XML. */
    fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** Safely masks credentials in RTSP/HTTP URLs before logging or displaying to users. */
    fun redactUrlCredentials(url: String): String {
        return runCatching {
            val uri = URI(url)
            if (uri.userInfo.isNullOrBlank()) {
                url
            } else {
                val userOnly = uri.userInfo.substringBefore(":")
                URI(
                    uri.scheme,
                    "$userOnly:****",
                    uri.host,
                    uri.port,
                    uri.path,
                    uri.query,
                    uri.fragment
                ).toString()
            }
        }.getOrDefault(url.replace(Regex("://[^@]+@"), "://****:****@"))
    }

    /** Builds a properly URL-encoded RTSP/RTSPS/HTTP URL without injecting whitespace or newlines. */
    fun buildAuthenticatedUrl(
        scheme: String,
        host: String,
        port: Int,
        path: String,
        username: String,
        password: String
    ): String {
        val normalizedScheme = scheme.lowercase().takeIf { it in allowedStreamSchemes } ?: "rtsp"
        val cleanHost = host.trim()
        val cleanPath = path.trim().let { if (it.isEmpty()) "/" else if (it.startsWith("/")) it else "/$it" }
        val authPart = if (username.isNotBlank()) {
            val encUser = URLEncoder.encode(username.trim(), "UTF-8").replace("+", "%20")
            if (password.isNotEmpty()) {
                val encPass = URLEncoder.encode(password, "UTF-8").replace("+", "%20")
                "$encUser:$encPass@"
            } else {
                "$encUser@"
            }
        } else {
            ""
        }
        return "$normalizedScheme://$authPart$cleanHost:$port$cleanPath"
    }

    /** Verifies a resolved file strictly stays inside the intended base directory. */
    fun isFileConfinedToDir(target: File, baseDir: File): Boolean {
        return runCatching {
            val baseCanonical = baseDir.canonicalPath
            val targetCanonical = target.canonicalPath
            targetCanonical.startsWith(baseCanonical + File.separator)
        }.getOrDefault(false)
    }

    /**
     * Parses common CCTV QR formats:
     * 1. Smart Cam Pro JSON payload: {"app":"smartcampro","host":"...","port":554,...}
     * 2. Direct RTSP/RTSPS/HTTP URI: rtsp://user:pass@192.168.1.50:554/Streaming/Channels/101
     * 3. Key-value vendor labels (e.g. IP=192.168.1.10;PORT=554;BRAND=HIKVISION;USER=admin)
     */
    fun parseCameraQrPayload(raw: String): Result<ParsedCameraQr> {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return Result.failure(IllegalArgumentException("Empty QR payload"))

        // 1. Direct URL format
        if (trimmed.startsWith("rtsp://", ignoreCase = true) ||
            trimmed.startsWith("rtsps://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return runCatching {
                val uri = URI(trimmed)
                val host = uri.host ?: error("Missing host in stream URI")
                require(!isLoopbackOrMetadataHost(host)) { "Disallowed metadata host" }
                val scheme = uri.scheme.lowercase()
                val defaultPort = when (scheme) {
                    "rtsps" -> 322
                    "https" -> 443
                    "http" -> 80
                    else -> 554
                }
                val port = if (uri.port in 1..65535) uri.port else defaultPort
                val userInfo = uri.userInfo.orEmpty()
                val user = userInfo.substringBefore(":", "")
                val pass = if (userInfo.contains(":")) userInfo.substringAfter(":") else ""
                val fullPath = buildString {
                    append(uri.rawPath?.ifEmpty { "/" } ?: "/")
                    if (!uri.rawQuery.isNullOrBlank()) append("?${uri.rawQuery}")
                }
                ParsedCameraQr(
                    name = "Camera $host",
                    brand = inferBrandFromPath(fullPath),
                    host = host,
                    port = port,
                    protocol = when (scheme) {
                        "rtsps" -> "RTSPS"
                        "http", "https" -> "HTTP_MJPEG"
                        else -> "RTSP"
                    },
                    streamPath = fullPath,
                    subStreamPath = fullPath,
                    username = user,
                    password = pass,
                    rawSummary = redactUrlCredentials(trimmed)
                )
            }
        }

        // 2. JSON format (Smart Cam Pro authorized share or generic JSON)
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return runCatching {
                val json = JSONObject(trimmed)
                val host = json.optString("host").ifBlank { json.optString("ip") }
                require(isValidHost(host) && !isLoopbackOrMetadataHost(host)) {
                    "Invalid or missing host in QR JSON"
                }
                val port = json.optInt("port", 554).coerceIn(1, 65535)
                val onvifPort = json.optInt("onvifPort", 80).coerceIn(1, 65535)
                ParsedCameraQr(
                    name = json.optString("name", "Camera $host").take(60),
                    brand = json.optString("brand", "GENERIC").uppercase(),
                    host = host,
                    port = port,
                    onvifPort = onvifPort,
                    protocol = json.optString("protocol", "RTSP").uppercase(),
                    streamPath = json.optString("streamPath", "/stream1"),
                    subStreamPath = json.optString("subStreamPath", "/stream2"),
                    username = json.optString("username", ""),
                    password = json.optString("password", ""),
                    channel = json.optInt("channel", 1).coerceIn(1, 64),
                    rawSummary = "JSON ($host:$port)"
                )
            }
        }

        // 3. Key=Value delimited vendor string
        if (trimmed.contains("=") && (trimmed.contains(";") || trimmed.contains("\n") || trimmed.contains(","))) {
            return runCatching {
                val map = mutableMapOf<String, String>()
                trimmed.split(";", "\n", ",").forEach { token ->
                    val idx = token.indexOf('=')
                    if (idx > 0) {
                        map[token.substring(0, idx).trim().uppercase()] = token.substring(idx + 1).trim()
                    }
                }
                val host = map["HOST"] ?: map["IP"] ?: map["ADDR"] ?: error("No IP/HOST field found")
                require(isValidHost(host) && !isLoopbackOrMetadataHost(host)) { "Invalid host" }
                ParsedCameraQr(
                    name = map["NAME"] ?: "Camera $host",
                    brand = map["BRAND"] ?: "GENERIC",
                    host = host,
                    port = map["PORT"]?.toIntOrNull()?.coerceIn(1, 65535) ?: 554,
                    onvifPort = map["ONVIF_PORT"]?.toIntOrNull()?.coerceIn(1, 65535) ?: 80,
                    protocol = map["PROTOCOL"] ?: "RTSP",
                    streamPath = map["PATH"] ?: "/stream1",
                    username = map["USER"] ?: map["USERNAME"] ?: "",
                    password = map["PASS"] ?: map["PASSWORD"] ?: "",
                    channel = map["CH"]?.toIntOrNull()?.coerceIn(1, 64) ?: 1,
                    rawSummary = "KV ($host)"
                )
            }
        }

        return Result.failure(
            IllegalArgumentException(
                "Unsupported QR format. Use an RTSP/ONVIF URI (rtsp://...) or Smart Cam Pro JSON QR. " +
                    "Vendor cloud P2P serials require entering the camera's LAN IP or RTSP URL."
            )
        )
    }

    /** Generates a privacy-safe JSON payload for authorized camera sharing (password omitted by default). */
    fun buildShareQrPayload(
        name: String,
        brand: String,
        host: String,
        port: Int,
        onvifPort: Int,
        protocol: String,
        streamPath: String,
        subStreamPath: String,
        username: String,
        channel: Int,
        shareToken: String,
        role: String
    ): String {
        return JSONObject().apply {
            put("app", "smartcampro")
            put("v", 1)
            put("name", name)
            put("brand", brand)
            put("host", host)
            put("port", port)
            put("onvifPort", onvifPort)
            put("protocol", protocol)
            put("streamPath", streamPath)
            put("subStreamPath", subStreamPath)
            put("username", username)
            put("channel", channel)
            put("role", role)
            put("token", shareToken)
            put("note", "Credentials are never embedded in clear text; enter authorized password on import.")
        }.toString()
    }

    private fun inferBrandFromPath(path: String): String {
        val p = path.lowercase()
        return when {
            "streaming/channels" in p || "isapi" in p -> "HIKVISION"
            "cam/realmonitor" in p -> "DAHUA"
            "h264preview" in p || "h265preview" in p -> "REOLINK"
            "axis-media" in p -> "AXIS"
            "media/video" in p -> "UNIVIEW"
            p == "/stream1" || p == "/stream2" -> "TAPO"
            else -> "GENERIC"
        }
    }
}
