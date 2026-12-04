package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.network.ConnectionTestResult
import com.example.core.network.DiscoveryProgress
import com.example.core.security.BarcodeParseResult
import com.example.core.security.ParsedCameraQr
import com.example.core.security.ParsedHardwareSticker
import com.example.data.local.CameraBrand
import com.example.data.local.DeviceType
import com.example.data.local.StreamProtocol
import com.example.data.local.VendorTemplates
import com.example.ui.components.GlassCard
import com.example.ui.components.MonospaceBadge
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSmartCamGlass

@Composable
internal fun SingleCameraConnectCard(
    camera: ParsedCameraQr,
    formatBadge: String,
    isArabic: Boolean,
    canManage: Boolean,
    testLoading: Boolean,
    testResult: ConnectionTestResult?,
    onTest: (host: String, port: Int, protocol: StreamProtocol, path: String, user: String, pass: String) -> Unit,
    onLink: (ParsedCameraQr, authConfirmed: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalSmartCamGlass.current
    var name by remember(camera) { mutableStateOf(camera.name.ifBlank { "Camera ${camera.host}" }) }
    var host by remember(camera) { mutableStateOf(camera.host) }
    var portText by remember(camera) { mutableStateOf(camera.port.toString()) }
    var username by remember(camera) { mutableStateOf(camera.username) }
    var password by remember(camera) { mutableStateOf(camera.password) }
    var showPass by remember { mutableStateOf(false) }
    var authConfirmed by remember(camera) { mutableStateOf(false) }

    val protocol = remember(camera.protocol) {
        runCatching { StreamProtocol.valueOf(camera.protocol.uppercase()) }.getOrDefault(StreamProtocol.RTSP)
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("barcode_single_camera_card"),
        accentBorder = glass.online
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = glass.online)
                Text(
                    text = if (isArabic) "تم التعرف على كاميرا جاهزة للربط" else "Camera Ready to Link",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (formatBadge.isNotBlank()) MonospaceBadge(text = formatBadge)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MonospaceBadge(text = camera.brand)
            MonospaceBadge(text = camera.protocol, color = glass.info)
            if (camera.channel > 1) MonospaceBadge(text = "CH ${camera.channel}")
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.add_field_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("barcode_single_name")
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text(stringResource(R.string.add_field_host)) },
                singleLine = true,
                modifier = Modifier.weight(2f).testTag("barcode_single_host")
            )
            OutlinedTextField(
                value = portText,
                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                label = { Text(stringResource(R.string.add_field_port)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).testTag("barcode_single_port")
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text(stringResource(R.string.add_field_user)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("barcode_single_user")
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.add_field_pass)) },
            singleLine = true,
            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showPass = !showPass }) {
                    Icon(
                        if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (isArabic) "إظهار كلمة المرور" else "Toggle password"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("barcode_single_pass")
        )

        Spacer(Modifier.height(8.dp))
        AuthorizationConfirmRow(
            checked = authConfirmed,
            onCheckedChange = { authConfirmed = it },
            tag = "barcode_single_auth_check"
        )

        testResult?.let { res ->
            Spacer(Modifier.height(8.dp))
            ConnectionTestBanner(result = res, isArabic = isArabic)
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: camera.port
                    onTest(host.trim(), port, protocol, camera.streamPath, username.trim(), password)
                },
                enabled = !testLoading && host.isNotBlank(),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("barcode_single_test_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (testLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.add_test_connection), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Button(
                onClick = {
                    val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: camera.port
                    onLink(
                        camera.copy(
                            name = name.trim(),
                            host = host.trim(),
                            port = port,
                            username = username.trim(),
                            password = password
                        ),
                        authConfirmed
                    )
                },
                enabled = canManage && authConfirmed && host.isNotBlank(),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("barcode_single_link_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.barcode_connect_now), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun MultiCameraBundleCard(
    bundle: BarcodeParseResult.MultiCameraBundle,
    isArabic: Boolean,
    canManage: Boolean,
    onLinkSelected: (List<ParsedCameraQr>, overrideUser: String, overridePass: String, authConfirmed: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalSmartCamGlass.current
    var selectedIndices by remember(bundle) { mutableStateOf(bundle.cameras.indices.toSet()) }
    var overrideUser by remember(bundle) { mutableStateOf("") }
    var overridePass by remember(bundle) { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var authConfirmed by remember(bundle) { mutableStateOf(false) }

    val anyMissingPassword = remember(bundle, selectedIndices) {
        bundle.cameras.withIndex().any { it.index in selectedIndices && it.value.password.isEmpty() }
    }

    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("barcode_multi_bundle_card"),
        accentBorder = MaterialTheme.colorScheme.secondary
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(bundle.bundleLabel, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (isArabic) {
                        "تم العثور على ${bundle.cameras.size} كاميرا في الباركود"
                    } else {
                        "${bundle.cameras.size} camera(s) found in pairing barcode"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isArabic) "المحدد: ${selectedIndices.size}/${bundle.cameras.size}"
                else "Selected: ${selectedIndices.size}/${bundle.cameras.size}",
                style = MaterialTheme.typography.labelMedium
            )
            TextButton(onClick = {
                selectedIndices = if (selectedIndices.size == bundle.cameras.size) emptySet()
                else bundle.cameras.indices.toSet()
            }) {
                Text(
                    if (selectedIndices.size == bundle.cameras.size) {
                        if (isArabic) "إلغاء الكل" else "Clear All"
                    } else {
                        if (isArabic) "تحديد الكل" else "Select All"
                    }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            bundle.cameras.forEachIndexed { idx, cam ->
                val checked = idx in selectedIndices
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
                        .border(
                            0.75.dp,
                            if (checked) MaterialTheme.colorScheme.secondary else glass.glassBorderBottom,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            selectedIndices = if (checked) selectedIndices - idx else selectedIndices + idx
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = {
                            selectedIndices = if (it) selectedIndices + idx else selectedIndices - idx
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cam.name.ifBlank { cam.host }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${cam.brand} • ${cam.host}:${cam.port} • CH${cam.channel}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (cam.password.isNotEmpty()) {
                        MonospaceBadge(text = if (isArabic) "مع كلمة سر" else "PWD", color = glass.online)
                    }
                }
            }
        }

        if (anyMissingPassword) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isArabic) {
                    "لأمانك، هذا الباركود لا يحتوي على كلمات المرور. يمكنك إدخال بيانات دخول موحّدة أدناه أو تعديلها لاحقاً."
                } else {
                    "For privacy, passwords were omitted. Enter shared credentials below (optional) or edit per camera later."
                },
                style = MaterialTheme.typography.bodySmall,
                color = glass.warning
            )
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = overrideUser,
            onValueChange = { overrideUser = it },
            label = {
                Text(if (isArabic) "اسم مستخدم موحّد (اختياري)" else "Shared Username Override (optional)")
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("barcode_bundle_user")
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = overridePass,
            onValueChange = { overridePass = it },
            label = {
                Text(if (isArabic) "كلمة مرور الكاميرات (اختياري)" else "Shared Camera Password (optional)")
            },
            singleLine = true,
            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showPass = !showPass }) {
                    Icon(
                        if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (isArabic) "إظهار كلمة المرور" else "Toggle password"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("barcode_bundle_pass")
        )

        Spacer(Modifier.height(8.dp))
        AuthorizationConfirmRow(
            checked = authConfirmed,
            onCheckedChange = { authConfirmed = it },
            tag = "barcode_bundle_auth_check"
        )

        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                val chosen = bundle.cameras.filterIndexed { i, _ -> i in selectedIndices }
                onLinkSelected(chosen, overrideUser.trim(), overridePass, authConfirmed)
            },
            enabled = canManage && authConfirmed && selectedIndices.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("barcode_bundle_link_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Filled.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("${stringResource(R.string.barcode_connect_all)} (${selectedIndices.size})")
        }
    }
}

@Composable
internal fun EncryptedBundleUnlockCard(
    isArabic: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    onUnlock: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalSmartCamGlass.current
    var passphrase by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }

    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("barcode_encrypted_card"),
        accentBorder = glass.vpn
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, tint = glass.vpn)
                Text(stringResource(R.string.barcode_decrypt_title), style = MaterialTheme.typography.titleMedium)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (isArabic) {
                "هذا الباركود مشفّر بـ AES-256-GCM. أدخل كلمة المرور المشتركة لفك التشفير ومعاينة الكاميرات."
            } else {
                "This barcode is encrypted with AES-256-GCM. Enter the shared passphrase to preview and link cameras."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = passphrase,
            onValueChange = { passphrase = it },
            label = { Text(if (isArabic) "كلمة مرور فك التشفير" else "Decryption Passphrase") },
            singleLine = true,
            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showPass = !showPass }) {
                    Icon(
                        if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (isArabic) "إظهار كلمة المرور" else "Toggle passphrase"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("barcode_decrypt_pass_input")
        )
        if (!errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(errorMessage, style = MaterialTheme.typography.bodySmall, color = glass.offline)
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { onUnlock(passphrase) },
            enabled = !isLoading && passphrase.length >= 6,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("barcode_decrypt_submit_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            } else {
                Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.barcode_decrypt_btn))
        }
    }
}

@Composable
internal fun HardwareStickerConnectCard(
    sticker: ParsedHardwareSticker,
    isArabic: Boolean,
    canManage: Boolean,
    discoveryState: DiscoveryProgress?,
    testLoading: Boolean,
    testResult: ConnectionTestResult?,
    onStartDiscovery: () -> Unit,
    onTest: (host: String, port: Int, protocol: StreamProtocol, path: String, user: String, pass: String) -> Unit,
    onLink: (
        name: String,
        brand: CameraBrand,
        deviceType: DeviceType,
        host: String,
        port: Int,
        onvifPort: Int,
        channelCount: Int,
        username: String,
        password: String,
        serialNote: String,
        supportsPtz: Boolean,
        preferTls: Boolean,
        authConfirmed: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalSmartCamGlass.current
    val initialBrand = remember(sticker.brand) {
        runCatching { CameraBrand.valueOf(sticker.brand.uppercase()) }.getOrDefault(CameraBrand.GENERIC)
    }
    val initialDevType = remember(sticker.suggestedDeviceType) {
        runCatching { DeviceType.valueOf(sticker.suggestedDeviceType.uppercase()) }.getOrDefault(DeviceType.IP_CAMERA)
    }

    var brand by remember(sticker) { mutableStateOf(initialBrand) }
    var deviceType by remember(sticker) { mutableStateOf(initialDevType) }
    var channelCount by remember(sticker) { mutableIntStateOf(if (initialDevType == DeviceType.IP_CAMERA) 1 else 4) }
    var name by remember(sticker) {
        mutableStateOf(
            sticker.model.ifBlank {
                if (sticker.serialNumber.isNotBlank()) "${initialBrand.name} ${sticker.serialNumber.takeLast(6)}"
                else initialBrand.name
            }
        )
    }
    var host by remember(sticker) { mutableStateOf("") }
    var portText by remember(sticker) { mutableStateOf(VendorTemplates.forBrand(initialBrand, 1).defaultRtspPort.toString()) }
    var onvifPortText by remember(sticker) { mutableStateOf(VendorTemplates.forBrand(initialBrand, 1).defaultOnvifPort.toString()) }
    var username by remember(sticker) { mutableStateOf("admin") }
    var password by remember(sticker) { mutableStateOf(sticker.verificationCode) }
    var showPass by remember { mutableStateOf(false) }
    var supportsPtz by remember(sticker) { mutableStateOf(false) }
    var preferTls by remember(sticker) { mutableStateOf(false) }
    var authConfirmed by remember(sticker) { mutableStateOf(false) }

    val template = remember(brand) { VendorTemplates.forBrand(brand, 1) }

    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("barcode_sticker_card"),
        accentBorder = MaterialTheme.colorScheme.secondary
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Text(
                    stringResource(R.string.barcode_sticker_detected),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
            }
        }

        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MonospaceBadge(text = brand.name)
                if (sticker.barcodeFormat.isNotBlank()) {
                    MonospaceBadge(text = sticker.barcodeFormat, color = glass.info)
                }
                MonospaceBadge(text = deviceType.name, color = glass.online)
            }
            if (sticker.model.isNotBlank()) {
                Text(
                    text = "${if (isArabic) "الموديل" else "Model"}: ${sticker.model}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily
                )
            }
            if (sticker.serialNumber.isNotBlank()) {
                Text(
                    text = "${if (isArabic) "الرقم التسلسلي" else "S/N / UID"}: ${sticker.serialNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily
                )
            }
            if (sticker.verificationCode.isNotBlank()) {
                Text(
                    text = "${if (isArabic) "رمز التحقق" else "Verify Code"}: ${sticker.verificationCode}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = glass.online
                )
            }
            if (sticker.macAddress.isNotBlank()) {
                Text(
                    text = "MAC: ${sticker.macAddress}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(glass.warning.copy(alpha = 0.12f))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = glass.warning, modifier = Modifier.size(16.dp))
            Text(
                text = if (isArabic) {
                    "ملصق المصنع يحتوي على الرقم التسلسلي فقط (دون عنوان IP). لربط الكاميرا مباشرةً اضغط \"البحث عبر Wi-Fi\" أو أدخل عنوان IP المحلي / VPN."
                } else {
                    "Factory sticker carries a serial/UID without an IP address. Vendor cloud P2P requires proprietary servers; tap Locate on Wi-Fi or enter the camera's local LAN / VPN IP."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        // 1-tap inline ONVIF Wi-Fi discovery
        val isScanning = discoveryState is DiscoveryProgress.Starting || discoveryState is DiscoveryProgress.Scanning
        val discoveredDevices = when (discoveryState) {
            is DiscoveryProgress.Scanning -> discoveryState.found
            is DiscoveryProgress.Completed -> discoveryState.devices
            else -> emptyList()
        }
        val discoveryStatusNote = when (discoveryState) {
            is DiscoveryProgress.Error -> discoveryState.message
            is DiscoveryProgress.Completed -> discoveryState.note.takeIf { it.isNotBlank() }
            else -> null
        }

        FilledTonalButton(
            onClick = onStartDiscovery,
            enabled = !isScanning,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("barcode_sticker_onvif_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (isScanning) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_discover_scanning), maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.barcode_find_on_wifi))
            }
        }

        if (discoveredDevices.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (isArabic) "اضغط على الجهاز لتعبئة IP تلقائياً:" else "Tap a discovered device to auto-fill IP:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                discoveredDevices.forEach { dev ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                            .clickable {
                                host = dev.host
                                onvifPortText = dev.onvifPort.toString()
                                supportsPtz = dev.supportsPtz
                                runCatching { CameraBrand.valueOf(dev.brand.uppercase()) }
                                    .getOrNull()
                                    ?.takeIf { it != CameraBrand.GENERIC }
                                    ?.let { brand = it }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${dev.host} • ONVIF:${dev.onvifPort} • ${dev.brand}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.Filled.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        } else if (discoveryState != null && !isScanning) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = discoveryStatusNote ?: if (isArabic) {
                    "لم يُعثر على أجهزة ONVIF تلقائياً. أدخل عنوان IP المحلي للكاميرا أدناه."
                } else {
                    "No ONVIF devices replied. Enter the camera's local LAN IP below."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.add_field_brand), style = MaterialTheme.typography.labelMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(CameraBrand.entries) { b ->
                FilterChip(
                    selected = brand == b,
                    onClick = {
                        brand = b
                        val t = VendorTemplates.forBrand(b, 1)
                        portText = t.defaultRtspPort.toString()
                        onvifPortText = t.defaultOnvifPort.toString()
                    },
                    label = { Text(b.name) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.add_field_device_type), style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeviceType.entries.forEach { dt ->
                FilterChip(
                    selected = deviceType == dt,
                    onClick = {
                        deviceType = dt
                        if (dt == DeviceType.IP_CAMERA) channelCount = 1
                        else if (channelCount == 1) channelCount = 4
                    },
                    label = { Text(dt.name.replace("_", " ")) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (deviceType != DeviceType.IP_CAMERA) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.barcode_channels_count), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 4, 8, 16).forEach { count ->
                    FilterChip(
                        selected = channelCount == count,
                        onClick = { channelCount = count },
                        label = { Text("$count CH") },
                        modifier = Modifier.weight(1f).testTag("barcode_ch_$count")
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.add_field_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("barcode_sticker_name")
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text(stringResource(R.string.add_field_host)) },
                placeholder = { Text("192.168.1.64") },
                singleLine = true,
                modifier = Modifier.weight(2f).testTag("barcode_sticker_host")
            )
            OutlinedTextField(
                value = portText,
                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                label = { Text(stringResource(R.string.add_field_port)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).testTag("barcode_sticker_port")
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text(stringResource(R.string.add_field_user)) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("barcode_sticker_user")
            )
            OutlinedTextField(
                value = onvifPortText,
                onValueChange = { onvifPortText = it.filter(Char::isDigit).take(5) },
                label = { Text(stringResource(R.string.add_field_onvif_port)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(0.7f)
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.add_field_pass)) },
            singleLine = true,
            visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showPass = !showPass }) {
                    Icon(
                        if (showPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (isArabic) "إظهار كلمة المرور" else "Toggle password"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("barcode_sticker_pass")
        )

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.add_opt_ptz), style = MaterialTheme.typography.bodySmall)
            Switch(checked = supportsPtz, onCheckedChange = { supportsPtz = it })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.add_opt_tls), style = MaterialTheme.typography.bodySmall)
            Switch(checked = preferTls, onCheckedChange = { preferTls = it })
        }

        AuthorizationConfirmRow(
            checked = authConfirmed,
            onCheckedChange = { authConfirmed = it },
            tag = "barcode_sticker_auth_check"
        )

        testResult?.let { res ->
            Spacer(Modifier.height(8.dp))
            ConnectionTestBanner(result = res, isArabic = isArabic)
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: template.defaultRtspPort
                    onTest(
                        host.trim(),
                        port,
                        if (preferTls) StreamProtocol.RTSPS else StreamProtocol.RTSP,
                        template.mainStreamPath,
                        username.trim(),
                        password
                    )
                },
                enabled = !testLoading && host.isNotBlank(),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("barcode_sticker_test_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (testLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.add_test_connection), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            Button(
                onClick = {
                    val port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: template.defaultRtspPort
                    val oPort = onvifPortText.toIntOrNull()?.coerceIn(1, 65535) ?: template.defaultOnvifPort
                    val note = buildString {
                        if (sticker.serialNumber.isNotBlank()) append("SN:${sticker.serialNumber}")
                        if (sticker.macAddress.isNotBlank()) {
                            if (isNotEmpty()) append(" ")
                            append(sticker.macAddress)
                        }
                    }
                    onLink(
                        name.trim(),
                        brand,
                        deviceType,
                        host.trim(),
                        port,
                        oPort,
                        channelCount,
                        username.trim(),
                        password,
                        note,
                        supportsPtz,
                        preferTls,
                        authConfirmed
                    )
                },
                enabled = canManage && authConfirmed && host.isNotBlank(),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("barcode_sticker_link_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (channelCount > 1) {
                        if (isArabic) "ربط $channelCount قنوات" else "Link $channelCount CH"
                    } else {
                        stringResource(R.string.barcode_connect_now)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AuthorizationConfirmRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
        Text(
            text = stringResource(R.string.add_opt_auth_confirm),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ConnectionTestBanner(result: ConnectionTestResult, isArabic: Boolean) {
    val glass = LocalSmartCamGlass.current
    val ok = result.reachable && result.authenticated
    val accent = when {
        ok -> glass.online
        result.reachable -> glass.warning
        else -> glass.offline
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(0.75.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (ok) {
                    if (isArabic) "الاتصال ناجح (${result.latencyMs}ms)" else "Connection OK (${result.latencyMs}ms)"
                } else {
                    result.message
                },
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                fontWeight = FontWeight.SemiBold
            )
            if (ok && result.message.isNotBlank()) {
                Text(
                    text = result.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
