package com.example.core.security

import org.json.JSONArray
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
    val deviceType: String = "IP_CAMERA",
    val supportsPtz: Boolean = false,
    val supportsAudio: Boolean = true,
    val preferTls: Boolean = false,
    val remoteUrl: String = "",
    val rawSummary: String = ""
)

data class ParsedHardwareSticker(
    val brand: String,
    val model: String = "",
    val serialNumber: String = "",
    val verificationCode: String = "",
    val macAddress: String = "",
    val suggestedDeviceType: String = "IP_CAMERA",
    val barcodeFormat: String = "",
    val rawCode: String
)

/** Rich barcode classification supporting single cameras, multi-camera DVR/NVR bundles, encrypted pairing QRs, and vendor stickers. */
sealed interface BarcodeParseResult {
    data class SingleCamera(val camera: ParsedCameraQr) : BarcodeParseResult
    data class MultiCameraBundle(val cameras: List<ParsedCameraQr>, val bundleLabel: String) : BarcodeParseResult
    data class EncryptedBundle(val envelope: String) : BarcodeParseResult
    data class HardwareSticker(val sticker: ParsedHardwareSticker) : BarcodeParseResult
}

/**
 * Input validation, URL sanitization, XML escaping for SOAP envelopes,
 * path confinement checks, and comprehensive 1D/2D CCTV barcode parsing/building.
 */
object InputValidator {
    private val allowedStreamSchemes = setOf("rtsp", "rtsps", "http", "https")
    private val hostRegex = Regex("^[a-zA-Z0-9._:\\-\\[\\]]{1,253}$")
    private val safeUsernameRegex = Regex("^[a-zA-Z0-9._@\\-]{0,64}$")
    private val macRegex = Regex("\\b([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\\b")
    private val plainSerialRegex = Regex("^[A-Za-z0-9\\-_]{6,40}$")
    private val hikModelRegex = Regex("\\b(DS-[A-Za-z0-9\\-_/]+|CS-[A-Za-z0-9\\-_/]+|iDS-[A-Za-z0-9\\-_/]+)\\b", RegexOption.IGNORE_CASE)
    private val dahuaModelRegex = Regex("\\b(DH-[A-Za-z0-9\\-_/]+|IPC-[A-Za-z0-9\\-_/]+|XVR[A-Za-z0-9\\-]+|NVR[A-Za-z0-9\\-]+|DHI-[A-Za-z0-9\\-]+)\\b", RegexOption.IGNORE_CASE)
    private val reolinkUidRegex = Regex("^9527[0-9A-Za-z]{12}$")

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
     * Parses any real-world 1D/2D CCTV barcode or QR code:
     * 1. Smart Cam Pro AES-256-GCM encrypted pairing envelope (`scpro-enc-v1:...`)
     * 2. Direct RTSP/RTSPS/HTTP/HTTPS stream URI
     * 3. Smart Cam Pro multi-camera bundle JSON (`{"app":"smartcampro","cameras":[...]}`)
     * 4. Single-camera JSON (`{"host":"...","port":554,...}`)
     * 5. Key-value camera URI/label (`IP=...;PORT=...;USER=...`)
     * 6. Hardware/vendor stickers (Hikvision/EZVIZ multi-line, Dahua/Imou `{SN:...,SC:...}`, Reolink UID, Uniview, Tapo, MAC, 1D serial barcode)
     */
    fun parseAnyBarcode(raw: String, formatName: String = ""): Result<BarcodeParseResult> {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return Result.failure(IllegalArgumentException("Empty barcode payload."))
        if (trimmed.length > 8192) return Result.failure(IllegalArgumentException("Barcode payload is too large."))

        // 1. Encrypted Smart Cam Pro multi-camera pairing envelope
        if (trimmed.startsWith("scpro-enc-v1:")) {
            return Result.success(BarcodeParseResult.EncryptedBundle(trimmed))
        }

        // 2. Direct stream URI (rejects metadata host!)
        if (trimmed.startsWith("rtsp://", ignoreCase = true) ||
            trimmed.startsWith("rtsps://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return parseCameraQrPayload(trimmed).map { BarcodeParseResult.SingleCamera(it) }
        }

        // 3. JSON payloads (Multi-camera bundle, Single camera, or Dahua/Imou P2P sticker JSON)
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            // Check multi-camera bundle first
            val multiParsed = runCatching {
                val root = JSONObject(trimmed)
                val arr = root.optJSONArray("cameras") ?: return@runCatching null
                val list = mutableListOf<ParsedCameraQr>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val parsed = parseCameraJsonObject(item) ?: continue
                    list.add(parsed)
                }
                if (list.isNotEmpty()) {
                    BarcodeParseResult.MultiCameraBundle(
                        cameras = list,
                        bundleLabel = root.optString("label", "Smart Cam Pro (${list.size})")
                    )
                } else {
                    null
                }
            }.getOrNull()
            if (multiParsed != null) return Result.success(multiParsed)

            // Check single camera JSON with host/ip
            val single = parseCameraQrPayload(trimmed).getOrNull()
            if (single != null) return Result.success(BarcodeParseResult.SingleCamera(single))

            // Check Dahua/Imou JSON sticker: {SN:xxx,DT:IPC-...,SC:xxx} (supports both strict and unquoted keys)
            val snMatch = Regex("(?i)\"?(?:SN|serial|serialNumber|deviceId|uid)\"?\\s*[:=]\\s*\"?([A-Za-z0-9\\-_]{6,36})\"?").find(trimmed)
            if (snMatch != null) {
                val sn = snMatch.groupValues[1]
                val dt = Regex("(?i)\"?(?:DT|model|type)\"?\\s*[:=]\\s*\"?([A-Za-z0-9\\-_/]{2,36})\"?").find(trimmed)?.groupValues?.get(1).orEmpty()
                val sc = Regex("(?i)\"?(?:SC|VC|code|verifyCode|safetyCode)\"?\\s*[:=]\\s*\"?([A-Za-z0-9]{4,24})\"?").find(trimmed)?.groupValues?.get(1).orEmpty()
                val brand = inferBrandFromHardware(trimmed + " " + dt)
                val devType = inferDeviceType(dt + " " + trimmed)
                return Result.success(
                    BarcodeParseResult.HardwareSticker(
                        ParsedHardwareSticker(
                            brand = if (brand == "GENERIC" && trimmed.contains("DT", true)) "DAHUA" else brand,
                            model = dt,
                            serialNumber = sn,
                            verificationCode = sc,
                            macAddress = macRegex.find(trimmed)?.value.orEmpty(),
                            suggestedDeviceType = devType,
                            barcodeFormat = formatName,
                            rawCode = trimmed.take(240)
                        )
                    )
                )
            }
        }

        // 4. Key=Value delimited camera IP config
        if (trimmed.contains("=") && (trimmed.contains(";") || trimmed.contains("\n") || trimmed.contains(","))) {
            val kv = parseCameraQrPayload(trimmed)
            if (kv.isSuccess) return kv.map { BarcodeParseResult.SingleCamera(it) }
        }

        // 5. Vendor Hardware Stickers (Hikvision / EZVIZ multi-line, Dahua/Imou, Reolink UID, Uniview, Tapo, MAC, 1D Serial)
        val lines = trimmed.split("\r\n", "\n", "\r", ",", ";").map { it.trim() }.filter { it.isNotEmpty() }
        val mac = macRegex.find(trimmed)?.value.orEmpty()
        val hikModel = hikModelRegex.find(trimmed)?.value.orEmpty()
        val dahuaModel = dahuaModelRegex.find(trimmed)?.value.orEmpty()

        // Reolink 16-char UID starting with 9527
        if (reolinkUidRegex.matches(trimmed)) {
            return Result.success(
                BarcodeParseResult.HardwareSticker(
                    ParsedHardwareSticker(
                        brand = "REOLINK",
                        serialNumber = trimmed,
                        barcodeFormat = formatName,
                        rawCode = trimmed
                    )
                )
            )
        }

        // Hikvision / EZVIZ multi-line label (often: [optional www] / Serial (9 chars) / VerifyCode (6 uppercase) / DS-model)
        if (hikModel.isNotEmpty() || dahuaModel.isNotEmpty() || mac.isNotEmpty() ||
            trimmed.contains("SN:", true) || trimmed.contains("UID:", true) || trimmed.contains("S/N", true)
        ) {
            val serial = Regex("(?i)(?:S/N|SN|UID|SER|ID)\\s*[:=]\\s*([A-Za-z0-9\\-_]{6,36})")
                .find(trimmed)?.groupValues?.get(1)
                ?: lines.firstOrNull { Regex("^[A-Z0-9]{9,18}$").matches(it) && it != hikModel && it != dahuaModel }
                ?: lines.firstOrNull { it.length in 8..32 && !it.contains(" ") }.orEmpty()
            val verify = Regex("(?i)(?:VC|SC|CODE|VERIFY|PWD)\\s*[:=]\\s*([A-Za-z0-9]{4,16})")
                .find(trimmed)?.groupValues?.get(1)
                ?: lines.firstOrNull { Regex("^[A-Z]{6}$").matches(it) && it != serial }.orEmpty()
            val model = hikModel.ifEmpty { dahuaModel }
            val brand = inferBrandFromHardware("$trimmed $model")
            return Result.success(
                BarcodeParseResult.HardwareSticker(
                    ParsedHardwareSticker(
                        brand = brand,
                        model = model,
                        serialNumber = serial,
                        verificationCode = verify,
                        macAddress = mac,
                        suggestedDeviceType = inferDeviceType("$model $trimmed"),
                        barcodeFormat = formatName,
                        rawCode = trimmed.take(240)
                    )
                )
            )
        }

        // Plain 1D linear barcode serial number / product code (e.g. CODE_128, CODE_39, EAN_13)
        if (plainSerialRegex.matches(trimmed)) {
            return Result.success(
                BarcodeParseResult.HardwareSticker(
                    ParsedHardwareSticker(
                        brand = inferBrandFromHardware(trimmed),
                        serialNumber = trimmed,
                        suggestedDeviceType = inferDeviceType(trimmed),
                        barcodeFormat = formatName.ifBlank { "BARCODE" },
                        rawCode = trimmed
                    )
                )
            )
        }

        return Result.failure(
            IllegalArgumentException(
                "Unrecognized barcode content. Scan an RTSP URI, Smart Cam Pro QR, or camera serial/sticker barcode."
            )
        )
    }

    /**
     * Parses direct-connect camera QR formats containing a concrete IP/host:
     * 1. Direct RTSP/RTSPS/HTTP URI
     * 2. Single-camera JSON payload
     * 3. Key-value label with IP/HOST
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
                    preferTls = scheme == "rtsps" || scheme == "https",
                    rawSummary = redactUrlCredentials(trimmed)
                )
            }
        }

        // 2. JSON format (Smart Cam Pro authorized share or generic JSON)
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return runCatching {
                val json = JSONObject(trimmed)
                parseCameraJsonObject(json) ?: error("Invalid or missing host in QR JSON")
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
                    subStreamPath = map["SUB_PATH"] ?: map["PATH"] ?: "/stream2",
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

    private fun parseCameraJsonObject(json: JSONObject): ParsedCameraQr? {
        val host = json.optString("host").ifBlank { json.optString("ip") }
        if (!isValidHost(host) || isLoopbackOrMetadataHost(host)) return null
        val port = json.optInt("port", 554).coerceIn(1, 65535)
        val onvifPort = json.optInt("onvifPort", 80).coerceIn(1, 65535)
        val remote = json.optString("remoteUrl", "").takeIf { it.isBlank() || isValidStreamUrl(it) }.orEmpty()
        return ParsedCameraQr(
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
            deviceType = json.optString("deviceType", "IP_CAMERA").uppercase(),
            supportsPtz = json.optBoolean("supportsPtz", false),
            supportsAudio = json.optBoolean("supportsAudio", true),
            preferTls = json.optBoolean("preferTls", false),
            remoteUrl = remote,
            rawSummary = "JSON ($host:$port)"
        )
    }

    /** Generates a privacy-safe JSON payload for authorized single-camera sharing (password omitted). */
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

    /** Generates a JSON payload bundling multiple cameras for 1-scan linking on another phone. */
    fun buildMultiCameraQrPayload(
        label: String,
        cameras: List<ParsedCameraQr>,
        includePasswords: Boolean = false
    ): String {
        return JSONObject().apply {
            put("app", "smartcampro")
            put("v", 1)
            put("label", label.take(40))
            put("cameras", JSONArray().apply {
                cameras.forEach { c ->
                    put(JSONObject().apply {
                        put("name", c.name)
                        put("brand", c.brand)
                        put("host", c.host)
                        put("port", c.port)
                        put("onvifPort", c.onvifPort)
                        put("protocol", c.protocol)
                        put("streamPath", c.streamPath)
                        put("subStreamPath", c.subStreamPath)
                        put("username", c.username)
                        if (includePasswords && c.password.isNotEmpty()) {
                            put("password", c.password)
                        }
                        put("channel", c.channel)
                        put("deviceType", c.deviceType)
                        put("supportsPtz", c.supportsPtz)
                        put("supportsAudio", c.supportsAudio)
                        put("preferTls", c.preferTls)
                        if (c.remoteUrl.isNotBlank()) put("remoteUrl", c.remoteUrl)
                    })
                }
            })
        }.toString()
    }

    private fun inferBrandFromPath(path: String): String {
        val p = path.lowercase()
        return when {
            "streaming/channels" in p || "isapi" in p -> "HIKVISION"
            "cam/realmonitor" in p -> "DAHUA"
            "h264preview" in p || "h265preview" in p -> "REOLINK"
            "axis-media" in p -> "AXIS"
            "media/video" in p || "unicast/c" in p -> "UNIVIEW"
            p == "/stream1" || p == "/stream2" -> "TAPO"
            else -> "GENERIC"
        }
    }

    private fun inferBrandFromHardware(text: String): String {
        val t = text.lowercase()
        return when {
            "hikvision" in t || "ezviz" in t || "hilook" in t || "ds-" in t || "ids-" in t -> "HIKVISION"
            "dahua" in t || "imou" in t || "dh-" in t || "dhi-" in t || "xvr" in t || "ipc-hfw" in t || "ipc-hdw" in t -> "DAHUA"
            "reolink" in t || "rlc-" in t || t.startsWith("9527") -> "REOLINK"
            "uniview" in t || "unv" in t || "ezview" in t -> "UNIVIEW"
            "axis" in t -> "AXIS"
            "tapo" in t || "tp-link" in t || "vigi" in t -> "TAPO"
            else -> "GENERIC"
        }
    }

    private fun inferDeviceType(text: String): String {
        val t = text.lowercase()
        return when {
            "nvr" in t || "ds-76" in t || "ds-77" in t || "ds-96" in t -> "NVR"
            "dvr" in t || "xvr" in t || "ds-71" in t || "ds-72" in t -> "DVR"
            else -> "IP_CAMERA"
        }
    }
}
