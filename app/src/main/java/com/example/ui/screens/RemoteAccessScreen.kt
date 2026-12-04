package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.GatewayProtocol
import com.example.ui.components.GlassCard
import com.example.ui.components.MonospaceBadge
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel
import java.util.Locale

@Composable
fun RemoteAccessScreen(
    viewModel: SmartCamViewModel,
    onBack: () -> Unit
) {
    val telemetry by viewModel.networkTelemetry.collectAsStateWithLifecycle()
    val gateways by viewModel.gateways.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val cameras by viewModel.visibleCameras.collectAsStateWithLifecycle()
    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()

    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("remote_access_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("remote_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Text(stringResource(R.string.remote_title), style = MaterialTheme.typography.titleLarge)
            }
            FilledTonalButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.testTag("remote_add_gateway_btn")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.remote_add_gateway))
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.remote_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ---- Live VPN & Connection Quality Telemetry ----
            item {
                GlassCard(
                    accentBorder = if (telemetry.isVpnActive) glass.vpn else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (telemetry.isVpnActive) Icons.Filled.VpnLock else Icons.Filled.Public,
                                contentDescription = null,
                                tint = if (telemetry.isVpnActive) glass.vpn else glass.warning,
                                modifier = Modifier.size(28.dp)
                            )
                            Column {
                                Text(
                                    text = if (telemetry.isVpnActive) {
                                        if (isArabic) "نفق VPN مشفر نشط" else "Active Encrypted VPN Tunnel"
                                    } else {
                                        if (isArabic) "لا يوجد VPN نشط حالياً" else "No Active VPN Detected"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "${telemetry.transport.name} • ${String.format(Locale.US, "%.0f / %.0f Mbps", telemetry.downstreamMbps, telemetry.upstreamMbps)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        MonospaceBadge(
                            text = telemetry.quality.name,
                            color = if (telemetry.isConnected) glass.online else glass.offline
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isArabic) "التحويل التلقائي لرابط VPN/الوسيط على بيانات الجوال"
                            else "Auto-switch to remote relay URL on cellular/VPN",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = settings.preferRemoteOverCellular,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(preferRemoteOverCellular = v) } }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isArabic) "إعادة الاتصال التلقائية: كل ${settings.autoReconnectSec} ثوانٍ • عدد محاولات الاستعادة: ${telemetry.reconnectCount}"
                        else "Auto-reconnect interval: ${settings.autoReconnectSec}s • Network recoveries: ${telemetry.reconnectCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            // ---- Configured Encrypted Gateways ----
            item {
                Text(
                    text = if (isArabic) "بوابات VPN والخوادم الوسيطة المشفرة" else "Configured VPN & Encrypted Relay Gateways",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (gateways.isEmpty()) {
                item {
                    GlassCard {
                        Text(
                            text = if (isArabic) "لم تتم إضافة بوابة بعد. أضف خادم WireGuard / OpenVPN / RTSPS Relay للوصول الآمن خارج الشبكة المحلية دون فتح منفذ 554 للإنترنت."
                            else "No gateways configured yet. Add your WireGuard, OpenVPN, or TLS RTSPS relay server to reach cameras safely from outside without exposing port 554.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(gateways, key = { it.id }) { gw ->
                    GlassCard(
                        accentBorder = if (gw.lastReachable) glass.online.copy(alpha = 0.5f) else null
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(gw.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${gw.protocol.name.replace("_", " ")} • ${gw.host}:${gw.port}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                if (gw.notes.isNotBlank()) {
                                    Text(gw.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row {
                                IconButton(onClick = { viewModel.testRemoteGateway(gw) }) {
                                    Icon(Icons.Filled.NetworkCheck, contentDescription = "Test gateway", tint = glass.info)
                                }
                                IconButton(onClick = { viewModel.deleteRemoteGateway(gw.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete gateway", tint = glass.offline)
                                }
                            }
                        }
                        if (gw.lastLatencyMs > 0) {
                            Spacer(Modifier.height(4.dp))
                            MonospaceBadge(
                                text = if (gw.lastReachable) "REACHABLE • ${gw.lastLatencyMs}ms" else "UNREACHABLE",
                                color = if (gw.lastReachable) glass.online else glass.offline
                            )
                        }
                    }
                }
            }

            // ---- Zero-Exposure Security Checklist ----
            item {
                val exposedCount = cameras.count { !it.preferTls && !com.example.core.security.InputValidator.isLocalPrivateHost(it.host) }
                GlassCard {
                    Text(stringResource(R.string.remote_checklist_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    ChecklistLine(
                        ok = exposedCount == 0,
                        text = if (isArabic) "لا توجد كاميرات مكشوفة مباشرة عبر IP عام بدون TLS ($exposedCount)"
                        else "No cameras exposed on public IP without TLS ($exposedCount found)"
                    )
                    ChecklistLine(
                        ok = telemetry.isVpnActive || gateways.isNotEmpty(),
                        text = if (isArabic) "نفق VPN نشط أو خادم وسيط مشفر مُعدّ"
                        else "Encrypted VPN tunnel active or relay gateway configured"
                    )
                    ChecklistLine(
                        ok = !settings.allowExternalCloudUpload,
                        text = if (isArabic) "التسجيلات تبقى محلية دون إرسال لخوادم خارجية بدون موافقتك"
                        else "Recordings remain local — no unconsented external upload"
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var host by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("51820") }
        var proto by remember { mutableStateOf(GatewayProtocol.WIREGUARD_VPN) }
        var verifyTls by remember { mutableStateOf(true) }
        var notes by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(stringResource(R.string.remote_add_gateway)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (isArabic) "اسم البوابة" else "Gateway Name") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(GatewayProtocol.WIREGUARD_VPN, GatewayProtocol.RTSPS_RELAY).forEach { p ->
                            FilterChip(
                                selected = proto == p,
                                onClick = {
                                    proto = p
                                    port = if (p == GatewayProtocol.WIREGUARD_VPN) "51820" else "322"
                                },
                                label = { Text(if (p == GatewayProtocol.WIREGUARD_VPN) "WireGuard" else "RTSPS") }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(GatewayProtocol.OPENVPN, GatewayProtocol.HTTPS_PROXY).forEach { p ->
                            FilterChip(
                                selected = proto == p,
                                onClick = {
                                    proto = p
                                    port = if (p == GatewayProtocol.OPENVPN) "1194" else "443"
                                },
                                label = { Text(if (p == GatewayProtocol.OPENVPN) "OpenVPN" else "HTTPS") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text(if (isArabic) "عنوان الخادم / النطاق" else "Server Host / Domain") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text(if (isArabic) "المنفذ" else "Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(if (isArabic) "ملاحظات" else "Notes (optional)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveRemoteGateway(
                            name = name,
                            protocol = proto,
                            host = host,
                            port = port.toIntOrNull() ?: 443,
                            verifyTls = verifyTls,
                            notes = notes,
                            onDone = { showAddDialog = false }
                        )
                    },
                    enabled = name.isNotBlank() && host.isNotBlank()
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun ChecklistLine(ok: Boolean, text: String) {
    val glass = LocalSmartCamGlass.current
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
            contentDescription = null,
            tint = if (ok) glass.online else glass.warning,
            modifier = Modifier.size(18.dp)
        )
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
