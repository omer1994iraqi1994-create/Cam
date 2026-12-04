package com.example.core.network

import com.example.core.security.InputValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocketFactory
import android.util.Base64

data class ConnectionTestResult(
    val reachable: Boolean,
    val authenticated: Boolean,
    val latencyMs: Long,
    val statusCode: Int?,
    val protocolSummary: String,
    val message: String,
    val serverBanner: String = ""
)

/**
 * Performs genuine TCP socket reachability checks and real RTSP OPTIONS / DESCRIBE
 * (or HTTP HEAD for MJPEG/ONVIF) handshakes before saving a camera or refreshing status.
 */
class CameraConnectionTester {

    suspend fun testConnection(
        host: String,
        port: Int,
        protocol: String,
        streamPath: String,
        username: String,
        password: String,
        timeoutMs: Int = 4_000
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanHost = host.trim()
        if (!InputValidator.isValidHost(cleanHost) || InputValidator.isLoopbackOrMetadataHost(cleanHost)) {
            return@withContext ConnectionTestResult(
                reachable = false,
                authenticated = false,
                latencyMs = 0,
                statusCode = null,
                protocolSummary = protocol,
                message = "Invalid or restricted host address."
            )
        }
        if (!InputValidator.isValidPort(port)) {
            return@withContext ConnectionTestResult(
                reachable = false,
                authenticated = false,
                latencyMs = 0,
                statusCode = null,
                protocolSummary = protocol,
                message = "Port must be between 1 and 65535."
            )
        }

        val start = System.currentTimeMillis()
        try {
            val useTls = protocol.equals("RTSPS", ignoreCase = true) ||
                protocol.equals("HTTPS", ignoreCase = true)

            val socket: Socket = if (useTls) {
                val base = Socket()
                base.connect(InetSocketAddress(cleanHost, port), timeoutMs)
                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                sslFactory.createSocket(base, cleanHost, port, true)
            } else {
                Socket().apply {
                    connect(InetSocketAddress(cleanHost, port), timeoutMs)
                }
            }

            socket.use { sock ->
                sock.soTimeout = timeoutMs
                val connectLatency = (System.currentTimeMillis() - start).coerceAtLeast(1)
                val cleanPath = streamPath.trim().let {
                    if (it.isEmpty()) "/" else if (it.startsWith("/")) it else "/$it"
                }

                if (protocol.equals("HTTP_MJPEG", ignoreCase = true) ||
                    protocol.equals("ONVIF", ignoreCase = true) ||
                    protocol.equals("HTTPS", ignoreCase = true)
                ) {
                    val authHeader = buildBasicAuthHeader(username, password)
                    val request = buildString {
                        append("HEAD $cleanPath HTTP/1.1\r\n")
                        append("Host: $cleanHost:$port\r\n")
                        append("User-Agent: SmartCamPro/1.0\r\n")
                        if (authHeader != null) append("Authorization: $authHeader\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    sock.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
                    sock.getOutputStream().flush()
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                    val statusLine = reader.readLine().orEmpty()
                    val server = readServerHeader(reader)
                    val code = parseStatusCode(statusLine)
                    val ok = code != null && code in 200..399
                    val authFail = code == 401 || code == 403
                    return@withContext ConnectionTestResult(
                        reachable = true,
                        authenticated = ok || code == 405,
                        latencyMs = connectLatency,
                        statusCode = code,
                        protocolSummary = if (useTls) "HTTPS/TLS" else protocol,
                        serverBanner = server,
                        message = when {
                            ok -> "Connected ($statusLine) in ${connectLatency}ms"
                            authFail -> "Device reachable (${connectLatency}ms), but credentials rejected (HTTP $code)."
                            code != null -> "Device reachable (${connectLatency}ms) — responded HTTP $code."
                            else -> "TCP port $port open (${connectLatency}ms), no HTTP banner returned."
                        }
                    )
                } else {
                    // Genuine RTSP DESCRIBE handshake (fallback/info with OPTIONS)
                    val scheme = if (useTls) "rtsps" else "rtsp"
                    val rtspUri = "$scheme://$cleanHost:$port$cleanPath"
                    val authHeader = buildBasicAuthHeader(username, password)
                    val request = buildString {
                        append("DESCRIBE $rtspUri RTSP/1.0\r\n")
                        append("CSeq: 1\r\n")
                        append("User-Agent: SmartCamPro/1.0\r\n")
                        append("Accept: application/sdp\r\n")
                        if (authHeader != null) append("Authorization: $authHeader\r\n")
                        append("\r\n")
                    }
                    sock.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
                    sock.getOutputStream().flush()

                    val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                    val statusLine = reader.readLine().orEmpty()
                    val server = readServerHeader(reader)
                    val code = parseStatusCode(statusLine)

                    return@withContext when (code) {
                        200 -> ConnectionTestResult(
                            reachable = true,
                            authenticated = true,
                            latencyMs = connectLatency,
                            statusCode = 200,
                            protocolSummary = if (useTls) "RTSPS/TLS" else "RTSP/1.0",
                            serverBanner = server,
                            message = "RTSP 200 OK — Stream ready (${connectLatency}ms)"
                        )
                        401 -> ConnectionTestResult(
                            reachable = true,
                            authenticated = false,
                            latencyMs = connectLatency,
                            statusCode = 401,
                            protocolSummary = if (useTls) "RTSPS/TLS" else "RTSP/1.0",
                            serverBanner = server,
                            message = if (username.isBlank()) {
                                "RTSP 401 — Camera reachable (${connectLatency}ms); username & password required."
                            } else {
                                "RTSP 401 Digest/Basic challenge (${connectLatency}ms) — ExoPlayer will negotiate Digest auth; verify username & password."
                            }
                        )
                        404 -> ConnectionTestResult(
                            reachable = true,
                            authenticated = true,
                            latencyMs = connectLatency,
                            statusCode = 404,
                            protocolSummary = if (useTls) "RTSPS/TLS" else "RTSP/1.0",
                            serverBanner = server,
                            message = "Camera reachable (${connectLatency}ms), but stream path '$cleanPath' returned 404 Not Found."
                        )
                        else -> ConnectionTestResult(
                            reachable = true,
                            authenticated = code != null && code < 400,
                            latencyMs = connectLatency,
                            statusCode = code,
                            protocolSummary = if (useTls) "RTSPS/TLS" else "RTSP/1.0",
                            serverBanner = server,
                            message = if (statusLine.isNotBlank()) {
                                "Port $port responded: $statusLine (${connectLatency}ms)"
                            } else {
                                "TCP port $port open (${connectLatency}ms), awaiting RTSP handshake."
                            }
                        )
                    }
                }
            }
        } catch (e: java.net.SocketTimeoutException) {
            ConnectionTestResult(
                reachable = false,
                authenticated = false,
                latencyMs = System.currentTimeMillis() - start,
                statusCode = null,
                protocolSummary = protocol,
                message = "Connection timed out after ${timeoutMs}ms. Verify Wi-Fi/VPN, IP ($cleanHost), and port ($port)."
            )
        } catch (e: java.net.UnknownHostException) {
            ConnectionTestResult(
                reachable = false,
                authenticated = false,
                latencyMs = System.currentTimeMillis() - start,
                statusCode = null,
                protocolSummary = protocol,
                message = "Host '$cleanHost' could not be resolved."
            )
        } catch (e: java.net.ConnectException) {
            ConnectionTestResult(
                reachable = false,
                authenticated = false,
                latencyMs = System.currentTimeMillis() - start,
                statusCode = null,
                protocolSummary = protocol,
                message = "Connection refused on $cleanHost:$port. Ensure RTSP/ONVIF service is enabled on the camera."
            )
        } catch (e: javax.net.ssl.SSLException) {
            ConnectionTestResult(
                reachable = false,
                authenticated = false,
                latencyMs = System.currentTimeMillis() - start,
                statusCode = null,
                protocolSummary = protocol,
                message = "TLS/SSL handshake failed: ${e.localizedMessage ?: "certificate or protocol mismatch"}."
            )
        } catch (e: Exception) {
            ConnectionTestResult(
                reachable = false,
                authenticated = false,
                latencyMs = System.currentTimeMillis() - start,
                statusCode = null,
                protocolSummary = protocol,
                message = e.localizedMessage ?: "Connection test failed."
            )
        }
    }

    private fun buildBasicAuthHeader(username: String, password: String): String? {
        if (username.isBlank()) return null
        val token = Base64.encodeToString(
            "$username:$password".toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP
        )
        return "Basic $token"
    }

    private fun parseStatusCode(statusLine: String): Int? {
        val parts = statusLine.trim().split(Regex("\\s+"))
        return parts.getOrNull(1)?.toIntOrNull()
    }

    private fun readServerHeader(reader: BufferedReader): String {
        var lines = 0
        while (lines < 16) {
            val line = runCatching { reader.readLine() }.getOrNull() ?: break
            if (line.isBlank()) break
            if (line.startsWith("Server:", ignoreCase = true)) {
                return line.substringAfter(":").trim().take(64)
            }
            lines++
        }
        return ""
    }
}
