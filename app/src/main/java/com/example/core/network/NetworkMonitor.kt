package com.example.core.network

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface

enum class TransportKind { WIFI, CELLULAR, ETHERNET, NONE }

enum class ConnectionQuality { EXCELLENT, GOOD, FAIR, POOR, OFFLINE }

data class NetworkTelemetry(
    val isConnected: Boolean = false,
    val transport: TransportKind = TransportKind.NONE,
    val isVpnActive: Boolean = false,
    val isValidated: Boolean = false,
    val isMetered: Boolean = false,
    val downstreamMbps: Float = 0f,
    val upstreamMbps: Float = 0f,
    val localIpv4: String = "",
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val lastChangeEpochMs: Long = System.currentTimeMillis(),
    val reconnectCount: Int = 0
) {
    val quality: ConnectionQuality
        get() = when {
            !isConnected -> ConnectionQuality.OFFLINE
            downstreamMbps >= 50f -> ConnectionQuality.EXCELLENT
            downstreamMbps >= 15f -> ConnectionQuality.GOOD
            downstreamMbps >= 4f -> ConnectionQuality.FAIR
            else -> ConnectionQuality.POOR
        }
}

/**
 * Observes real Android ConnectivityManager state, active VPN transport detection,
 * link bandwidth estimates, local LAN IPv4 address, and battery health telemetry.
 */
class NetworkMonitor(private val context: Context) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _telemetry = MutableStateFlow(snapshotCurrentTelemetry(0))
    val telemetry: StateFlow<NetworkTelemetry> = _telemetry.asStateFlow()

    private var registered = false
    private var reconnectEvents = 0

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (_telemetry.value.isConnected.not()) {
                reconnectEvents++
            }
            refresh()
        }

        override fun onLost(network: Network) {
            refresh()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            refresh()
        }
    }

    fun start() {
        if (registered) return
        runCatching {
            val request = NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
            registered = true
        }
        refresh()
    }

    fun stop() {
        if (!registered) return
        runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        registered = false
    }

    fun refresh() {
        _telemetry.value = snapshotCurrentTelemetry(reconnectEvents)
    }

    private fun snapshotCurrentTelemetry(reconnects: Int): NetworkTelemetry {
        val activeNetwork = runCatching { connectivityManager.activeNetwork }.getOrNull()
        val caps = activeNetwork?.let { runCatching { connectivityManager.getNetworkCapabilities(it) }.getOrNull() }

        // Check across all active networks to detect VPN accurately even when split-tunneled.
        val vpnActive = runCatching {
            @Suppress("DEPRECATION")
            val all = connectivityManager.allNetworks
            all.any { net ->
                connectivityManager.getNetworkCapabilities(net)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            } || (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
        }.getOrDefault(false)

        val transport = when {
            caps == null -> TransportKind.NONE
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TransportKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TransportKind.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TransportKind.CELLULAR
            vpnActive -> TransportKind.WIFI
            else -> TransportKind.NONE
        }

        val isConnected = caps != null && (
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                transport == TransportKind.WIFI ||
                transport == TransportKind.ETHERNET
            )
        val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val isMetered = runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(false)
        val downMbps = (caps?.linkDownstreamBandwidthKbps ?: 0) / 1000f
        val upMbps = (caps?.linkUpstreamBandwidthKbps ?: 0) / 1000f

        val (batteryPct, charging) = readBatteryInfo()

        return NetworkTelemetry(
            isConnected = isConnected,
            transport = transport,
            isVpnActive = vpnActive,
            isValidated = isValidated,
            isMetered = isMetered,
            downstreamMbps = downMbps,
            upstreamMbps = upMbps,
            localIpv4 = resolveLocalIpv4(),
            batteryPercent = batteryPct,
            isCharging = charging,
            lastChangeEpochMs = System.currentTimeMillis(),
            reconnectCount = reconnects
        )
    }

    private fun resolveLocalIpv4(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidate = interfaces
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            candidate?.hostAddress.orEmpty()
        }.getOrDefault("")
    }

    private fun readBatteryInfo(): Pair<Int, Boolean> {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            pct to isCharging
        }.getOrDefault(100 to false)
    }
}
