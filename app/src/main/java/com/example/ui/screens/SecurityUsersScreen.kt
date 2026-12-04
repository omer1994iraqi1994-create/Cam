package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.media.QrCodeUtils
import com.example.core.security.InputValidator
import com.example.data.local.UserRole
import com.example.ui.components.GlassCard
import com.example.ui.components.MonospaceBadge
import com.example.ui.components.RoleBadge
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SecurityUsersScreen(
    viewModel: SmartCamViewModel,
    canUseBiometric: Boolean,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val users by viewModel.users.collectAsStateWithLifecycle()
    val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
    val cameras by viewModel.allCameras.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()
    val isAdmin = activeUser?.role == UserRole.ADMIN

    var showPinDialog by remember { mutableStateOf(false) }
    var showAddUserDialog by remember { mutableStateOf(false) }
    var shareQrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var shareQrTitle by remember { mutableStateOf("") }

    var selectedShareUserId by remember(users) {
        mutableStateOf(users.firstOrNull { it.role != UserRole.ADMIN }?.id ?: users.firstOrNull()?.id)
    }
    var selectedShareCameraId by remember(cameras) { mutableStateOf(cameras.firstOrNull()?.id) }
    var grantPtz by remember { mutableStateOf(false) }
    var grantExport by remember { mutableStateOf(false) }

    val timeFmt = SimpleDateFormat("dd MMM HH:mm", Locale.US)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("security_users_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("security_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            Text(stringResource(R.string.security_title), style = MaterialTheme.typography.titleLarge)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ---- Android Keystore Vault Status ----
            item {
                GlassCard(accentBorder = glass.online.copy(alpha = 0.55f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, tint = glass.online)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.security_keystore_title), style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (isArabic) "تشفير AES-256-GCM لبيانات دخول الكاميرات • تجزئة PBKDF2-HMAC-SHA256 لكلمات المرور"
                                else "AES-256-GCM camera credential encryption • PBKDF2-HMAC-SHA256 salted password hashes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        MonospaceBadge(
                            text = if (viewModel.isHardwareKeystoreAvailable) "ACTIVE" else "SW",
                            color = glass.online
                        )
                    }
                }
            }

            // ---- PIN & Biometric App Lock ----
            item {
                GlassCard {
                    Text(stringResource(R.string.security_pin_title), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (isArabic) "تفعيل قفل رمز PIN (4–6 أرقام)" else "Enable PIN lock (4–6 digits)", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = settings.pinLockEnabled,
                            onCheckedChange = { enable ->
                                if (enable) showPinDialog = true else viewModel.disablePin()
                            },
                            modifier = Modifier.testTag("security_pin_switch")
                        )
                    }
                    if (settings.pinLockEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(if (isArabic) "فتح بالبصمة / الوجه" else "Fingerprint / Face unlock", style = MaterialTheme.typography.bodyMedium)
                                if (!canUseBiometric) {
                                    Text(
                                        text = if (isArabic) "غير متوفر أو غير مسجل على هذا الجهاز" else "Not enrolled on this device",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = settings.biometricEnabled && canUseBiometric,
                                enabled = canUseBiometric,
                                onCheckedChange = { v -> viewModel.updateSettings { it.copy(biometricEnabled = v) } }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showPinDialog = true }, modifier = Modifier.weight(1f)) {
                                Text(if (isArabic) "تغيير PIN" else "Change PIN")
                            }
                            FilledTonalButton(onClick = { viewModel.lockNow() }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_lock_now))
                            }
                        }
                    }
                }
            }

            // ---- Multi-User Accounts & RBAC ----
            item {
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.security_users_title), style = MaterialTheme.typography.titleMedium)
                        if (isAdmin) {
                            TextButton(
                                onClick = { showAddUserDialog = true },
                                modifier = Modifier.testTag("security_add_user_btn")
                            ) {
                                Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.security_add_user))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    users.forEach { u ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = u.displayName + if (u.id == activeUser?.id) (if (isArabic) " (أنت)" else " (You)") else "",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text("@${u.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                RoleBadge(role = u.role)
                                if (isAdmin && u.id != activeUser?.id) {
                                    IconButton(onClick = { viewModel.deleteUser(u) }) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete user", tint = glass.offline, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---- Authorized Camera Sharing & Safe QR Token Generator ----
            if (isAdmin && cameras.isNotEmpty()) {
                item {
                    GlassCard {
                        Text(stringResource(R.string.security_share_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (isArabic) "لا يتم تضمين كلمة مرور الكاميرا بنص واضح داخل رمز QR."
                            else "Camera passwords are never embedded in clear text inside share QR codes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(if (isArabic) "اختر الكاميرا" else "Select Camera", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            cameras.take(4).forEach { cam ->
                                FilterChip(
                                    selected = selectedShareCameraId == cam.id,
                                    onClick = { selectedShareCameraId = cam.id },
                                    label = { Text(cam.name, maxLines = 1) }
                                )
                            }
                        }
                        if (users.size > 1) {
                            Spacer(Modifier.height(6.dp))
                            Text(if (isArabic) "المستخدم المصرح له" else "Authorized User", style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                users.filter { it.role != UserRole.ADMIN }.forEach { u ->
                                    FilterChip(
                                        selected = selectedShareUserId == u.id,
                                        onClick = { selectedShareUserId = u.id },
                                        label = { Text(u.displayName, maxLines = 1) }
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = grantPtz, onCheckedChange = { grantPtz = it })
                            Text("PTZ", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.width(12.dp))
                            Checkbox(checked = grantExport, onCheckedChange = { grantExport = it })
                            Text(if (isArabic) "تصدير/حذف" else "Export/Delete", style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = {
                                val cam = cameras.firstOrNull { it.id == selectedShareCameraId } ?: return@Button
                                val targetUser = users.firstOrNull { it.id == selectedShareUserId } ?: activeUser ?: return@Button
                                viewModel.shareCameraWithUser(targetUser.id, cam.id, grantPtz, grantExport) { token ->
                                    val payload = InputValidator.buildShareQrPayload(
                                        name = cam.name,
                                        brand = cam.brand.name,
                                        host = cam.host,
                                        port = cam.port,
                                        onvifPort = cam.onvifPort,
                                        protocol = cam.protocol.name,
                                        streamPath = cam.mainStreamPath,
                                        subStreamPath = cam.subStreamPath,
                                        username = cam.username,
                                        channel = cam.channelNumber,
                                        shareToken = token,
                                        role = targetUser.role.name
                                    )
                                    shareQrTitle = "${cam.name} → ${targetUser.displayName}"
                                    shareQrBitmap = QrCodeUtils.generateQrBitmap(payload, 520)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.QrCode2, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (isArabic) "منح الصلاحية وتوليد رمز QR آمن" else "Grant Access & Generate Safe QR")
                        }

                        if (permissions.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            permissions.forEach { perm ->
                                val uName = users.firstOrNull { it.id == perm.userId }?.displayName ?: "#${perm.userId}"
                                val cName = cameras.firstOrNull { it.id == perm.cameraId }?.name ?: "#${perm.cameraId}"
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("$uName ↔ $cName", style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { viewModel.revokeCameraShare(perm.userId, perm.cameraId) }) {
                                        Text(if (isArabic) "إلغاء" else "Revoke", color = glass.offline)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---- Security Audit Log ----
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.security_audit_title), style = MaterialTheme.typography.titleMedium)
                    if (isAdmin && auditLogs.isNotEmpty()) {
                        TextButton(onClick = { viewModel.clearAuditLogs() }) {
                            Text(if (isArabic) "مسح" else "Clear")
                        }
                    }
                }
            }
            items(auditLogs.take(25), key = { it.id }) { log ->
                GlassCard(contentPadding = PaddingValues(11.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MonospaceBadge(text = log.action, color = MaterialTheme.colorScheme.secondary)
                        Text(timeFmt.format(Date(log.timestamp)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text("${log.actorName}: ${log.detail}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (showPinDialog) {
        var newPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(if (isArabic) "تعيين رمز PIN (4–6 أرقام)" else "Set App PIN (4–6 digits)") },
            text = {
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { newPin = it.filter(Char::isDigit).take(6) },
                    label = { Text("PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.configurePin(newPin)
                        showPinDialog = false
                    },
                    enabled = newPin.length in 4..6
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showAddUserDialog) {
        var uName by remember { mutableStateOf("") }
        var dName by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(UserRole.VIEWER) }
        AlertDialog(
            onDismissRequest = { showAddUserDialog = false },
            title = { Text(stringResource(R.string.security_add_user)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = dName, onValueChange = { dName = it }, label = { Text(stringResource(R.string.auth_display_name)) }, singleLine = true)
                    OutlinedTextField(value = uName, onValueChange = { uName = it }, label = { Text(stringResource(R.string.auth_username)) }, singleLine = true)
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text(stringResource(R.string.auth_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        UserRole.entries.forEach { r ->
                            FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.name) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addUser(uName, dName, pass, role) { showAddUserDialog = false }
                    },
                    enabled = uName.length >= 3 && dName.isNotBlank() && pass.length >= 6
                ) { Text(stringResource(R.string.action_add)) }
            },
            dismissButton = {
                TextButton(onClick = { showAddUserDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    shareQrBitmap?.let { bmp ->
        AlertDialog(
            onDismissRequest = { shareQrBitmap = null },
            title = { Text(shareQrTitle) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Camera share QR code",
                        modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Text(
                        text = if (isArabic) "لا يحتوي هذا الرمز على كلمة مرور الكاميرا لحماية خصوصيتك."
                        else "Password omitted for safety; the recipient enters authorized credentials on import.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(onClick = { shareQrBitmap = null }) { Text(stringResource(R.string.action_close)) }
            }
        )
    }
}
