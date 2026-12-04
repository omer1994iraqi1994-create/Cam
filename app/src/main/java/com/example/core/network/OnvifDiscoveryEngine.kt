package com.example.core.network

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.util.UUID

data class DiscoveredOnvifDevice(
    val host: String,
    val onvifPort: Int,
    val xAddr: String,
    val name: String,
    val brand: String,
    val scopes: String,
    val supportsPtz: Boolean = false
)

sealed interface DiscoveryProgress {
    data object Starting : DiscoveryProgress
    data class Scanning(val elapsedMs: Long, val totalMs: Long, val found: List<DiscoveredOnvifDevice>) : DiscoveryProgress
    data class Completed(val devices: List<DiscoveredOnvifDevice>, val note: String) : DiscoveryProgress
    data class Error(val message: String) : DiscoveryProgress
}

/**
 * Genuine ONVIF WS-Discovery engine over UDP multicast (239.255.255.250:3702).
 * Acquires WifiManager.MulticastLock briefly during scan and emits only real responding devices.
 */
class OnvifDiscoveryEngine(private val context: Context) {

    fun discover(timeoutMs: Long = 5_000L): Flow<DiscoveryProgress> = flow {
        emit(DiscoveryProgress.Starting)
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("smartcam_onvif_probe")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val discovered = linkedMapOf<String, DiscoveredOnvifDevice>()
        var socket: DatagramSocket? = null

        try {
            val probeId = UUID.randomUUID().toString()
            val probeXml = buildWsDiscoveryProbeXml(probeId).toByteArray(Charsets.UTF_8)
            val multicastAddress = InetAddress.getByName(WS_DISCOVERY_MULTICAST_IP)

            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 450
            }

            // Send two UDP Probe waves to improve discovery reliability over busy Wi-Fi.
            val packet = DatagramPacket(probeXml, probeXml.size, multicastAddress, WS_DISCOVERY_PORT)
            socket.send(packet)

            val startMs = System.currentTimeMillis()
            var sentSecondWave = false
            val receiveBuffer = ByteArray(8192)

            while (currentCoroutineContext().isActive) {
                val elapsed = System.currentTimeMillis() - startMs
                if (elapsed >= timeoutMs) break
                if (!sentSecondWave && elapsed >= timeoutMs / 2) {
                    runCatching { socket.send(packet) }
                    sentSecondWave = true
                }

                val responsePacket = DatagramPacket(receiveBuffer, receiveBuffer.size)
                try {
                    socket.receive(responsePacket)
                    val xml = String(responsePacket.data, 0, responsePacket.length, Charsets.UTF_8)
                    val senderIp = responsePacket.address?.hostAddress.orEmpty()
                    parseProbeMatch(xml, senderIp)?.let { device ->
                        discovered[device.host + ":" + device.onvifPort] = device
                    }
                } catch (_: SocketTimeoutException) {
                    // Normal receive slice timeout; keep listening until total timeoutMs.
                }

                emit(DiscoveryProgress.Scanning(elapsed, timeoutMs, discovered.values.toList()))
            }

            val list = discovered.values.toList()
            val note = if (list.isEmpty()) {
                "No ONVIF devices responded to WS-Discovery (239.255.255.250:3702). " +
                    "Confirm your phone and cameras share the same Wi-Fi VLAN and ONVIF is enabled, or add manually."
            } else {
                "Found ${list.size} ONVIF-compatible device(s) on your local network."
            }
            emit(DiscoveryProgress.Completed(list, note))
        } catch (e: Exception) {
            emit(
                DiscoveryProgress.Error(
                    e.localizedMessage ?: "WS-Discovery multicast scan failed. Ensure Wi-Fi is connected."
                )
            )
        } finally {
            runCatching { socket?.close() }
            runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val WS_DISCOVERY_MULTICAST_IP = "239.255.255.250"
        private const val WS_DISCOVERY_PORT = 3702

        private val xAddrsRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?XAddrs[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?XAddrs>", RegexOption.IGNORE_CASE)
        private val scopesRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?Scopes[^>]*>([^<]+)</(?:[a-zA-Z0-9_-]+:)?Scopes>", RegexOption.IGNORE_CASE)

        fun buildWsDiscoveryProbeXml(messageUuid: String): String = """
            <?xml version="1.0" encoding="UTF-8"?>
            <e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope"
                        xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing"
                        xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery"
                        xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
              <e:Header>
                <w:MessageID>uuid:$messageUuid</w:MessageID>
                <w:To e:mustUnderstand="true">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>
                <w:Action a:mustUnderstand="true" xmlns:a="http://schemas.xmlsoap.org/ws/2004/08/addressing">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action>
              </e:Header>
              <e:Body>
                <d:Probe>
                  <d:Types>dn:NetworkVideoTransmitter</d:Types>
                </d:Probe>
              </e:Body>
            </e:Envelope>
        """.trimIndent()

        fun parseProbeMatch(xml: String, fallbackIp: String): DiscoveredOnvifDevice? {
            if (!xml.contains("ProbeMatch", ignoreCase = true) && !xml.contains("XAddrs", ignoreCase = true)) {
                return null
            }
            val rawXAddrs = xAddrsRegex.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val primaryUrl = rawXAddrs.split(Regex("\\s+")).firstOrNull {
                it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
            }.orEmpty()

            val uri = runCatching { if (primaryUrl.isNotBlank()) URI(primaryUrl) else null }.getOrNull()
            val host = uri?.host?.takeIf { it.isNotBlank() } ?: fallbackIp.takeIf { it.isNotBlank() } ?: return null
            val port = uri?.port?.takeIf { it in 1..65535 } ?: if (primaryUrl.startsWith("https", true)) 443 else 80
            val scopes = scopesRegex.find(xml)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val lower = (scopes + " " + primaryUrl).lowercase()

            val brand = when {
                "hikvision" in lower || "ds-" in lower -> "HIKVISION"
                "dahua" in lower || "dh-" in lower || "ipc-hfw" in lower -> "DAHUA"
                "reolink" in lower -> "REOLINK"
                "uniview" in lower || "unv" in lower -> "UNIVIEW"
                "axis" in lower -> "AXIS"
                "tapo" in lower || "tp-link" in lower -> "TAPO"
                else -> "GENERIC"
            }

            val nameMatch = Regex("onvif://www\\.onvif\\.org/name/([^\\s]+)", RegexOption.IGNORE_CASE)
                .find(scopes)?.groupValues?.getOrNull(1)
                ?.replace("%20", " ")
                ?.replace("_", " ")
            val hwMatch = Regex("onvif://www\\.onvif\\.org/hardware/([^\\s]+)", RegexOption.IGNORE_CASE)
                .find(scopes)?.groupValues?.getOrNull(1)
                ?.replace("%20", " ")

            val displayName = nameMatch ?: hwMatch ?: "$brand ONVIF ($host)"
            val ptz = "ptz" in lower || "profile/t" in lower

            return DiscoveredOnvifDevice(
                host = host,
                onvifPort = port,
                xAddr = primaryUrl.ifBlank { "http://$host:$port/onvif/device_service" },
                name = displayName.take(64),
                brand = brand,
                scopes = scopes.take(300),
                supportsPtz = ptz
            )
        }
    }
}
