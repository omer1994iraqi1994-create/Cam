package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.media.QrCodeUtils
import com.example.core.security.BarcodeParseResult
import com.example.core.security.InputValidator
import com.example.data.local.CameraEntity
import com.example.ui.components.GlassCard
import com.example.ui.components.MonospaceBadge
import com.example.ui.components.QrScannerView
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.ScannedBarcodeEntry
import com.example.ui.viewmodel.SmartCamViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BarcodeLinkScreen(
    viewModel: SmartCamViewModel,
    onLinkedSingle: (Long) -> Unit,
    onLinkedMultiple: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()
    val canManage = viewModel.canCurrentUserManageCameras()

    val cameras by viewModel.visibleCameras.collectAsStateWithLifecycle()
    val barcodeHistory by viewModel.barcodeHistory.collectAsStateWithLifecycle()
    val discoveryState by viewModel.discoveryState.collectAsStateWithLifecycle()
    val testLoading by viewModel.connectionTestLoading.collectAsStateWithLifecycle()
    val testResult by viewModel.connectionTestResult.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var parseResult by remember { mutableStateOf<BarcodeParseResult?>(null) }
    var decodedFormat by remember { mutableStateOf("") }
    var parseError by remember { mutableStateOf<String?>(null) }
    var manualInput by remember { mutableStateOf("") }
    var decryptLoading by remember { mutableStateOf(false) }
    var decryptError by remember { mutableStateOf<String?>(null) }

    // Clear test/discovery on leave
    DisposableEffect(Unit) {
        onDispose {
            viewModel.clearConnectionTestResult()
            viewModel.stopOnvifDiscovery()
        }
    }

    fun handleRawBarcode(raw: String, format: String, record: Boolean = true) {
        val clean = raw.trim()
        if (clean.isBlank()) return
        viewModel.clearConnectionTestResult()
        decryptError = null
        decodedFormat = format.ifBlank { "BARCODE" }
        val res = InputValidator.parseAnyBarcode(clean, decodedFormat)
        res.onSuccess { parsed ->
            parseResult = parsed
            parseError = null
            if (record) viewModel.recordScannedBarcode(clean, decodedFormat)
        }.onFailure { err ->
            parseResult = null
            parseError = err.message ?: if (isArabic) "تعذر قراءة محتوى الباركود." else "Unrecognized barcode content."
        }
    }

    // Zero-permission Android Photo Picker for importing barcode / QR images
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val bmp = BitmapFactory.decodeStream(stream) ?: return@use null
                            try {
                                QrCodeUtils.decodeBarcodeFromBitmap(bmp)
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }.getOrNull()
                }
                if (decoded != null) {
                    handleRawBarcode(decoded.text, decoded.format)
                } else {
                    viewModel.showUserMessage(
                        if (isArabic) "لم يتم العثور على باركود واضح في هذه الصورة."
                        else "No readable barcode or QR code found in the selected image.",
                        isError = true
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("barcode_link_screen")
    ) {
        // ---- Top App Bar ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("barcode_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.nav_barcode_link),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isArabic) "مسح 1D / 2D وربط الأجهزة بالباركود" else "1D / 2D Barcode Scanner & Phone Pairing",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            MonospaceBadge(text = "1D+2D", color = MaterialTheme.colorScheme.secondary)
        }

        // ---- 3-Tab Switcher ----
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.secondary,
            divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                modifier = Modifier.testTag("barcode_tab_scan"),
                text = { Text(stringResource(R.string.barcode_tab_scan), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                modifier = Modifier.testTag("barcode_tab_pair"),
                text = { Text(stringResource(R.string.barcode_tab_pair), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                modifier = Modifier.testTag("barcode_tab_guide"),
                text = { Text(stringResource(R.string.barcode_tab_guide), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        // ---- Tab Content ----
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            when (selectedTab) {
                0 -> ScanBarcodeTab(
                    isArabic = isArabic,
                    canManage = canManage,
                    parseResult = parseResult,
                    decodedFormat = decodedFormat,
                    parseError = parseError,
                    manualInput = manualInput,
                    onManualInputChange = { manualInput = it },
                    onManualParse = { handleRawBarcode(manualInput, "MANUAL") },
                    onBarcodeDecoded = { raw, fmt -> handleRawBarcode(raw, fmt) },
                    onPickImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    discoveryState = discoveryState,
                    onStartDiscovery = { viewModel.startOnvifDiscovery() },
                    testLoading = testLoading,
                    testResult = testResult,
                    onTest = { h, p, proto, path, u, pw ->
                        viewModel.testCameraConnection(h, p, proto, path, u, pw)
                    },
                    onLinkSingle = { cam, authOk ->
                        viewModel.saveMultipleCamerasFromBarcode(
                            cameras = listOf(cam),
                            overrideUsername = "",
                            overridePassword = "",
                            authorizationConfirmed = authOk
                        ) { ids ->
                            ids.firstOrNull()?.let(onLinkedSingle)
                        }
                    },
                    onLinkBundle = { list, u, pw, authOk ->
                        viewModel.saveMultipleCamerasFromBarcode(list, u, pw, authOk) { ids ->
                            if (ids.size == 1) onLinkedSingle(ids.first()) else onLinkedMultiple()
                        }
                    },
                    decryptLoading = decryptLoading,
                    decryptError = decryptError,
                    onDecryptBundle = { envelope, passphrase ->
                        scope.launch {
                            decryptLoading = true
                            decryptError = null
                            val res = viewModel.decryptPairingQrEnvelope(envelope, passphrase)
                            decryptLoading = false
                            res.onSuccess { unlocked ->
                                parseResult = unlocked
                                decryptError = null
                            }.onFailure { err ->
                                decryptError = err.message
                            }
                        }
                    },
                    onLinkSticker = { name, brand, dt, host, port, oPort, chCount, user, pass, note, ptz, tls, authOk ->
                        viewModel.linkHardwareStickerCameras(
                            name = name,
                            brand = brand,
                            deviceType = dt,
                            host = host,
                            port = port,
                            onvifPort = oPort,
                            channelCount = chCount,
                            username = user,
                            password = pass,
                            serialNote = note,
                            supportsPtz = ptz,
                            preferTls = tls,
                            authorizationConfirmed = authOk
                        ) { ids ->
                            if (ids.size == 1) onLinkedSingle(ids.first()) else onLinkedMultiple()
                        }
                    },
                    onClearResult = {
                        parseResult = null
                        parseError = null
                        decryptError = null
                        viewModel.clearConnectionTestResult()
                    }
                )

                1 -> GeneratePairingQrTab(
                    cameras = cameras,
                    isArabic = isArabic,
                    viewModel = viewModel
                )

                else -> FormatsAndHistoryTab(
                    isArabic = isArabic,
                    history = barcodeHistory,
                    glassWarning = glass.warning,
                    onReopenEntry = { entry ->
                        selectedTab = 0
                        handleRawBarcode(entry.raw, entry.format, record = false)
                    },
                    onClearHistory = { viewModel.clearBarcodeHistory() }
                )
            }
        }
    }
}

@Composable
private fun ScanBarcodeTab(
    isArabic: Boolean,
    canManage: Boolean,
    parseResult: BarcodeParseResult?,
    decodedFormat: String,
    parseError: String?,
    manualInput: String,
    onManualInputChange: (String) -> Unit,
    onManualParse: () -> Unit,
    onBarcodeDecoded: (raw: String, format: String) -> Unit,
    onPickImage: () -> Unit,
    discoveryState: com.example.core.network.DiscoveryProgress?,
    onStartDiscovery: () -> Unit,
    testLoading: Boolean,
    testResult: com.example.core.network.ConnectionTestResult?,
    onTest: (String, Int, com.example.data.local.StreamProtocol, String, String, String) -> Unit,
    onLinkSingle: (com.example.core.security.ParsedCameraQr, Boolean) -> Unit,
    onLinkBundle: (List<com.example.core.security.ParsedCameraQr>, String, String, Boolean) -> Unit,
    decryptLoading: Boolean,
    decryptError: String?,
    onDecryptBundle: (String, String) -> Unit,
    onLinkSticker: (
        String,
        com.example.data.local.CameraBrand,
        com.example.data.local.DeviceType,
        String,
        Int,
        Int,
        Int,
        String,
        String,
        String,
        Boolean,
        Boolean,
        Boolean
    ) -> Unit,
    onClearResult: () -> Unit
) {
    val glass = LocalSmartCamGlass.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!canManage) {
            item {
                GlassCard(accentBorder = glass.warning, contentPadding = PaddingValues(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Info, contentDescription = null, tint = glass.warning)
                        Text(
                            text = if (isArabic) "حسابك للعرض فقط. ربط كاميرات جديدة يتطلب صلاحية مدير أو مشغّل."
                            else "Read-only role. Linking new cameras requires Admin or Manager permission.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // ---- Live CameraX 1D/2D Scanner ----
        item {
            QrScannerView(
                onQrDecoded = { text -> onBarcodeDecoded(text, "QR_CODE") },
                onBarcodeDecoded = { decoded -> onBarcodeDecoded(decoded.text, decoded.format) },
                heightDp = 280
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onPickImage,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("barcode_pick_image_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_qr_pick_image))
            }
        }

        // ---- Dynamic Result Panel ----
        if (parseError != null) {
            item {
                GlassCard(accentBorder = glass.offline, contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = glass.offline)
                            Text(parseError, style = MaterialTheme.typography.bodySmall, color = glass.offline)
                        }
                        IconButton(onClick = onClearResult) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    }
                }
            }
        }

        when (val res = parseResult) {
            is BarcodeParseResult.SingleCamera -> item {
                SingleCameraConnectCard(
                    camera = res.camera,
                    formatBadge = decodedFormat,
                    isArabic = isArabic,
                    canManage = canManage,
                    testLoading = testLoading,
                    testResult = testResult,
                    onTest = onTest,
                    onLink = onLinkSingle,
                    onDismiss = onClearResult
                )
            }

            is BarcodeParseResult.MultiCameraBundle -> item {
                MultiCameraBundleCard(
                    bundle = res,
                    isArabic = isArabic,
                    canManage = canManage,
                    onLinkSelected = onLinkBundle,
                    onDismiss = onClearResult
                )
            }

            is BarcodeParseResult.EncryptedBundle -> item {
                EncryptedBundleUnlockCard(
                    isArabic = isArabic,
                    isLoading = decryptLoading,
                    errorMessage = decryptError,
                    onUnlock = { pass -> onDecryptBundle(res.envelope, pass) },
                    onDismiss = onClearResult
                )
            }

            is BarcodeParseResult.HardwareSticker -> item {
                HardwareStickerConnectCard(
                    sticker = res.sticker,
                    isArabic = isArabic,
                    canManage = canManage,
                    discoveryState = discoveryState,
                    testLoading = testLoading,
                    testResult = testResult,
                    onStartDiscovery = onStartDiscovery,
                    onTest = onTest,
                    onLink = onLinkSticker,
                    onDismiss = onClearResult
                )
            }

            null -> Unit
        }

        // ---- Manual Barcode / URI Paste ----
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (isArabic) "لصق نص الباركود أو الرابط يدوياً" else "Paste Barcode Text / RTSP URI Manually",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isArabic) {
                        "يدعم: rtsp://... أو حزمة Smart Cam Pro JSON أو scpro-enc-v1:... أو الرقم التسلسلي للكاميرا."
                    } else {
                        "Supports rtsp://..., Smart Cam Pro JSON, scpro-enc-v1:..., Hikvision/Dahua/Reolink stickers, or 1D serial numbers."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = manualInput,
                    onValueChange = onManualInputChange,
                    placeholder = { Text("rtsp://192.168.1.64:554/Streaming/Channels/101") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("barcode_manual_input")
                )
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = onManualParse,
                    enabled = manualInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("barcode_manual_parse_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isArabic) "تحليل وربط الكود" else "Parse & Link Code")
                }
            }
        }
    }
}

@Composable
private fun GeneratePairingQrTab(
    cameras: List<CameraEntity>,
    isArabic: Boolean,
    viewModel: SmartCamViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = LocalSmartCamGlass.current

    var selectedIds by remember(cameras) { mutableStateOf(cameras.map { it.id }.toSet()) }
    var label by remember { mutableStateOf("") }
    var encryptEnabled by remember { mutableStateOf(false) }
    var passphrase by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var includePasswords by remember { mutableStateOf(false) }
    var generatedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var generatedLength by remember { mutableIntStateOf(0) }
    var generating by remember { mutableStateOf(false) }
    var genError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.barcode_generate_title), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.barcode_generate_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (cameras.isEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Info, contentDescription = null, tint = glass.warning)
                        Text(
                            text = if (isArabic) "أضف كاميرا واحدة على الأقل أولاً لتوليد باركود الربط."
                            else "Add at least one camera first to generate a pairing QR code.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isArabic) "الكاميرات المحددة: ${selectedIds.size}/${cameras.size}"
                            else "Selected: ${selectedIds.size}/${cameras.size}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        TextButton(onClick = {
                            selectedIds = if (selectedIds.size == cameras.size) emptySet()
                            else cameras.map { it.id }.toSet()
                        }) {
                            Text(
                                if (selectedIds.size == cameras.size) {
                                    if (isArabic) "إلغاء الكل" else "Clear All"
                                } else {
                                    if (isArabic) "تحديد الكل" else "Select All"
                                }
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        cameras.forEach { cam ->
                            val checked = cam.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f))
                                    .border(
                                        0.75.dp,
                                        if (checked) MaterialTheme.colorScheme.secondary else glass.glassBorderBottom,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        selectedIds = if (checked) selectedIds - cam.id else selectedIds + cam.id
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedIds = if (it) selectedIds + cam.id else selectedIds - cam.id
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cam.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${cam.brand.name} • ${cam.host}:${cam.port}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it.take(40) },
                        label = { Text(if (isArabic) "اسم الحزمة (اختياري)" else "Bundle Label (optional)") },
                        placeholder = { Text(if (isArabic) "كاميرات المنزل" else "Office Cameras") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("barcode_gen_label_input")
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.barcode_encrypted_mode),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = encryptEnabled,
                            onCheckedChange = {
                                encryptEnabled = it
                                if (!it) includePasswords = false
                            },
                            modifier = Modifier.testTag("barcode_gen_encrypt_switch")
                        )
                    }

                    if (encryptEnabled) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = {
                                Text(if (isArabic) "كلمة مرور التشفير (6+ أحرف)" else "Encryption Passphrase (6+ chars)")
                            },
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
                            modifier = Modifier.fillMaxWidth().testTag("barcode_gen_pass_input")
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { includePasswords = !includePasswords }
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = includePasswords,
                                onCheckedChange = { includePasswords = it },
                                modifier = Modifier.testTag("barcode_gen_include_pwd_check")
                            )
                            Text(
                                text = if (isArabic) "تضمين كلمات مرور الكاميرات (آمن فقط مع التشفير)"
                                else "Include camera passwords (only permitted when encrypted)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(
                            text = if (isArabic) "الوضع القياسي يشارك العناوين والإعدادات فقط بدون كلمات المرور."
                            else "Standard mode shares camera metadata only — passwords are never included in clear text.",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.online
                        )
                    }

                    genError?.let { err ->
                        Spacer(Modifier.height(6.dp))
                        Text(err, style = MaterialTheme.typography.bodySmall, color = glass.offline)
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                generating = true
                                genError = null
                                val payloadRes = viewModel.buildPairingQrPayload(
                                    selectedCameraIds = selectedIds,
                                    label = label,
                                    encryptPassphrase = if (encryptEnabled) passphrase else null,
                                    includePasswords = encryptEnabled && includePasswords
                                )
                                payloadRes.onSuccess { payload ->
                                    generatedLength = payload.length
                                    val bmp = withContext(Dispatchers.Default) {
                                        QrCodeUtils.generateQrBitmap(payload, 640)
                                    }
                                    if (bmp != null) {
                                        generatedBitmap = bmp
                                    } else {
                                        genError = if (isArabic) {
                                            "البيانات كبيرة جداً لباركود واحد. اختر عدداً أقل من الكاميرات."
                                        } else {
                                            "Payload is too large for a single QR code. Select fewer cameras."
                                        }
                                    }
                                }.onFailure { err ->
                                    genError = err.message
                                }
                                generating = false
                            }
                        },
                        enabled = !generating && selectedIds.isNotEmpty() && (!encryptEnabled || passphrase.length >= 6),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("barcode_generate_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (generating) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.barcode_generate_btn))
                    }
                }
            }
        }

        generatedBitmap?.let { bmp ->
            item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("barcode_generated_preview_card"),
                    accentBorder = if (encryptEnabled) glass.vpn else MaterialTheme.colorScheme.secondary
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isArabic) "امسح هذا الباركود من الهاتف الآخر" else "Scan from the other phone",
                            style = MaterialTheme.typography.titleSmall
                        )
                        MonospaceBadge(
                            text = if (encryptEnabled) "AES-256" else "SAFE JSON",
                            color = if (encryptEnabled) glass.vpn else glass.online
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(260.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = stringResource(R.string.barcode_generate_title),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    if (generatedLength > 2000) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (isArabic) {
                                "ملاحظة: الباركود كثيف ($generatedLength حرف). إن صعب مسحه، اختر كاميرات أقل لكل باركود."
                            } else {
                                "Note: High-density QR ($generatedLength chars). If scanning is slow, select fewer cameras per code."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.warning
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    FilledTonalButton(
                        onClick = {
                            val title = label.ifBlank { "SmartCamPro_Pairing" }
                            viewModel.saveQrBitmapForShare(bmp, title) { path ->
                                val intent = viewModel.snapshotStorage.buildShareIntent(
                                    filePath = path,
                                    mimeType = "image/jpeg",
                                    title = title
                                )
                                if (intent != null) {
                                    context.startActivity(intent)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("barcode_share_qr_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.barcode_share_qr_btn))
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatsAndHistoryTab(
    isArabic: Boolean,
    history: List<ScannedBarcodeEntry>,
    glassWarning: Color,
    onReopenEntry: (ScannedBarcodeEntry) -> Unit,
    onClearHistory: () -> Unit
) {
    val timeFmt = remember(isArabic) { SimpleDateFormat("HH:mm:ss", if (isArabic) Locale("ar") else Locale.US) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 640.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (isArabic) "الباركودات المدعومة (1D و 2D)" else "Supported Barcode Formats (1D & 2D)",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isArabic) "ثنائية الأبعاد (2D):" else "2D Matrix Codes:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("QR_CODE", "DATA_MATRIX", "AZTEC", "PDF_417").forEach { f ->
                        MonospaceBadge(text = f)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (isArabic) "خطية (1D) — ملصقات الكاميرا والعلبة:" else "1D Linear Barcodes (Box & Chassis Stickers):",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("CODE_128", "CODE_39", "CODE_93", "EAN_13").forEach { f ->
                            MonospaceBadge(text = f)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("EAN_8", "UPC_A", "UPC_E", "ITF", "CODABAR").forEach { f ->
                            MonospaceBadge(text = f)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (isArabic) "ملصقات وبروتوكولات الكاميرات المتوافقة:" else "Compatible Camera Labels & Payloads:",
                    style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.height(4.dp))
                val itemsList = if (isArabic) listOf(
                    "روابط البث المباشر: rtsp:// و rtsps:// و http:// و https://",
                    "حزم ربط Smart Cam Pro (متعددة الكاميرات أو مشفرة AES-256-GCM)",
                    "ملصقات Hikvision / EZVIZ / HiLook (الموديل + السيريال + رمز التحقق)",
                    "ملصقات Dahua / Imou / XVR / NVR بصيغة {SN:..., DT:..., SC:...}",
                    "معرّفات Reolink UID (16 خانة تبدأ بـ 9527) و Uniview و Tapo و Axis",
                    "عناوين MAC والباركود التسلسلي الخطي 1D"
                ) else listOf(
                    "Direct stream URIs: rtsp://, rtsps://, http://, https://",
                    "Smart Cam Pro pairing bundles (multi-camera JSON & AES-256-GCM)",
                    "Hikvision / EZVIZ / HiLook labels (model + serial + verify code)",
                    "Dahua / Imou / XVR / NVR stickers ({SN:..., DT:..., SC:...})",
                    "Reolink 16-char UID (9527...), Uniview, TP-Link Tapo, Axis",
                    "MAC addresses & plain 1D linear serial barcodes"
                )
                itemsList.forEach { line ->
                    Text(
                        text = "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isArabic) {
                        "ملاحظة أمنية: الأرقام التسلسلية السحابية الخاصة بالشركات (P2P) لا تتصل بدون خوادم المصنّع؛ استخدم البحث التلقائي ONVIF على Wi-Fi أو أدخل IP المحلي / VPN."
                    } else {
                        "Note: Proprietary vendor cloud P2P serials require entering the camera's LAN IP (or locating via Wi-Fi ONVIF) or using a VPN tunnel."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = glassWarning
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isArabic) "سجل المسح في هذه الجلسة (${history.size})" else "Session Scan Log (${history.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClearHistory, modifier = Modifier.testTag("barcode_clear_history_btn")) {
                        Text(if (isArabic) "مسح السجل" else "Clear")
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (isArabic) "لم تقم بمسح أي باركود في هذه الجلسة بعد. يظهر السجل مؤقتاً في الذاكرة فقط."
                            else "No barcodes scanned in this session yet. History stays in memory only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(history, key = { it.id }) { entry ->
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("barcode_history_item"),
                    contentPadding = PaddingValues(12.dp),
                    onClick = { onReopenEntry(entry) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.summary,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                MonospaceBadge(text = entry.format)
                                Text(
                                    text = timeFmt.format(Date(entry.timestampMs)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = if (isArabic) "إعادة فتح" else "Reopen",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
