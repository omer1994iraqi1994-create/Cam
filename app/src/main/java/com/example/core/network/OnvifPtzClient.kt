package com.example.core.network

import android.util.Base64
import com.example.core.security.InputValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class OnvifCommandResult(
    val success: Boolean,
    val httpCode: Int?,
    val message: String,
    val returnedToken: String? = null
)

/**
 * Genuine ONVIF PTZ SOAP 1.2 client implementing WS-Security UsernameToken PasswordDigest
 * authentication (SHA-1(nonce + created + password)) for ContinuousMove, Stop, GotoPreset,
 * SetPreset, and RemovePreset commands.
 */
class OnvifPtzClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()
) {
    private val random = SecureRandom()
    private val soapMediaType = "application/soap+xml; charset=utf-8".toMediaType()

    suspend fun continuousMove(
        endpointUrl: String,
        profileToken: String,
        username: String,
        password: String,
        pan: Float,
        tilt: Float,
        zoom: Float
    ): OnvifCommandResult {
        val safeToken = InputValidator.escapeXml(profileToken.ifBlank { "Profile_1" })
        val x = pan.coerceIn(-1f, 1f)
        val y = tilt.coerceIn(-1f, 1f)
        val z = zoom.coerceIn(-1f, 1f)
        val body = """
            <tptz:ContinuousMove xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl"
                                 xmlns:tt="http://www.onvif.org/ver10/schema">
              <tptz:ProfileToken>$safeToken</tptz:ProfileToken>
              <tptz:Velocity>
                <tt:PanTilt x="${formatFloat(x)}" y="${formatFloat(y)}" />
                <tt:Zoom x="${formatFloat(z)}" />
              </tptz:Velocity>
              <tptz:Timeout>PT5S</tptz:Timeout>
            </tptz:ContinuousMove>
        """.trimIndent()
        return sendSoap(
            endpointUrl = endpointUrl,
            action = "http://www.onvif.org/ver20/ptz/wsdl/ContinuousMove",
            bodyXml = body,
            username = username,
            password = password
        )
    }

    suspend fun stop(
        endpointUrl: String,
        profileToken: String,
        username: String,
        password: String
    ): OnvifCommandResult {
        val safeToken = InputValidator.escapeXml(profileToken.ifBlank { "Profile_1" })
        val body = """
            <tptz:Stop xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl">
              <tptz:ProfileToken>$safeToken</tptz:ProfileToken>
              <tptz:PanTilt>true</tptz:PanTilt>
              <tptz:Zoom>true</tptz:Zoom>
            </tptz:Stop>
        """.trimIndent()
        return sendSoap(
            endpointUrl = endpointUrl,
            action = "http://www.onvif.org/ver20/ptz/wsdl/Stop",
            bodyXml = body,
            username = username,
            password = password
        )
    }

    suspend fun gotoPreset(
        endpointUrl: String,
        profileToken: String,
        presetToken: String,
        username: String,
        password: String
    ): OnvifCommandResult {
        val safeProfile = InputValidator.escapeXml(profileToken.ifBlank { "Profile_1" })
        val safePreset = InputValidator.escapeXml(presetToken)
        val body = """
            <tptz:GotoPreset xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl">
              <tptz:ProfileToken>$safeProfile</tptz:ProfileToken>
              <tptz:PresetToken>$safePreset</tptz:PresetToken>
            </tptz:GotoPreset>
        """.trimIndent()
        return sendSoap(
            endpointUrl = endpointUrl,
            action = "http://www.onvif.org/ver20/ptz/wsdl/GotoPreset",
            bodyXml = body,
            username = username,
            password = password
        )
    }

    suspend fun setPreset(
        endpointUrl: String,
        profileToken: String,
        presetName: String,
        username: String,
        password: String
    ): OnvifCommandResult {
        val safeProfile = InputValidator.escapeXml(profileToken.ifBlank { "Profile_1" })
        val safeName = InputValidator.escapeXml(presetName.take(32))
        val body = """
            <tptz:SetPreset xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl">
              <tptz:ProfileToken>$safeProfile</tptz:ProfileToken>
              <tptz:PresetName>$safeName</tptz:PresetName>
            </tptz:SetPreset>
        """.trimIndent()
        val result = sendSoap(
            endpointUrl = endpointUrl,
            action = "http://www.onvif.org/ver20/ptz/wsdl/SetPreset",
            bodyXml = body,
            username = username,
            password = password
        )
        return result
    }

    suspend fun removePreset(
        endpointUrl: String,
        profileToken: String,
        presetToken: String,
        username: String,
        password: String
    ): OnvifCommandResult {
        val safeProfile = InputValidator.escapeXml(profileToken.ifBlank { "Profile_1" })
        val safePreset = InputValidator.escapeXml(presetToken)
        val body = """
            <tptz:RemovePreset xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl">
              <tptz:ProfileToken>$safeProfile</tptz:ProfileToken>
              <tptz:PresetToken>$safePreset</tptz:PresetToken>
            </tptz:RemovePreset>
        """.trimIndent()
        return sendSoap(
            endpointUrl = endpointUrl,
            action = "http://www.onvif.org/ver20/ptz/wsdl/RemovePreset",
            bodyXml = body,
            username = username,
            password = password
        )
    }

    private suspend fun sendSoap(
        endpointUrl: String,
        action: String,
        bodyXml: String,
        username: String,
        password: String
    ): OnvifCommandResult = withContext(Dispatchers.IO) {
        if (!InputValidator.isValidStreamUrl(endpointUrl)) {
            return@withContext OnvifCommandResult(false, null, "Invalid ONVIF endpoint URL.")
        }
        val securityHeader = if (username.isNotBlank()) buildWsSecurityHeader(username, password) else ""
        val envelope = """
            <?xml version="1.0" encoding="UTF-8"?>
            <s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope">
              <s:Header>$securityHeader</s:Header>
              <s:Body>$bodyXml</s:Body>
            </s:Envelope>
        """.trimIndent()

        try {
            val request = Request.Builder()
                .url(endpointUrl)
                .header("Content-Type", "application/soap+xml; charset=utf-8; action=\"$action\"")
                .post(envelope.toRequestBody(soapMediaType))
                .build()
            httpClient.newCall(request).execute().use { resp ->
                val respBody = resp.body?.string().orEmpty()
                val token = presetTokenRegex.find(respBody)?.groupValues?.getOrNull(1)
                if (resp.isSuccessful) {
                    OnvifCommandResult(
                        success = true,
                        httpCode = resp.code,
                        message = "ONVIF PTZ OK (HTTP ${resp.code})",
                        returnedToken = token
                    )
                } else {
                    val fault = soapFaultRegex.find(respBody)?.groupValues?.getOrNull(1)?.trim()
                    OnvifCommandResult(
                        success = false,
                        httpCode = resp.code,
                        message = fault ?: "ONVIF rejected command (HTTP ${resp.code})"
                    )
                }
            }
        } catch (e: Exception) {
            OnvifCommandResult(
                success = false,
                httpCode = null,
                message = e.localizedMessage ?: "Camera ONVIF endpoint unreachable."
            )
        }
    }

    fun buildWsSecurityHeader(username: String, password: String): String {
        val nonceBytes = ByteArray(16).also { random.nextBytes(it) }
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val created = sdf.format(Date())
        val sha1 = MessageDigest.getInstance("SHA-1").apply {
            update(nonceBytes)
            update(created.toByteArray(Charsets.UTF_8))
            update(password.toByteArray(Charsets.UTF_8))
        }.digest()

        val digestB64 = Base64.encodeToString(sha1, Base64.NO_WRAP)
        val nonceB64 = Base64.encodeToString(nonceBytes, Base64.NO_WRAP)
        val safeUser = InputValidator.escapeXml(username)

        return """
            <Security s:mustUnderstand="1" xmlns="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd">
              <UsernameToken>
                <Username>$safeUser</Username>
                <Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordDigest">$digestB64</Password>
                <Nonce EncodingType="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-soap-message-security-1.0#Base64Binary">$nonceB64</Nonce>
                <Created xmlns="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-utility-1.0.xsd">$created</Created>
              </UsernameToken>
            </Security>
        """.trimIndent()
    }

    private fun formatFloat(value: Float): String = String.format(Locale.US, "%.2f", value)

    companion object {
        private val presetTokenRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?PresetToken[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?PresetToken>")
        private val soapFaultRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?Text[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?Text>")
    }
}
