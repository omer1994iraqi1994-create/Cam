package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.media.QrCodeUtils
import com.example.core.network.DiscoveryProgress
import com.example.core.security.InputValidator
import com.example.data.local.*
import com.example.ui.components.GlassCard
import com.example.ui.components.MonospaceBadge
import com.example.ui.components.QrScannerView
import com.example.ui.theme.LocalSmartCamGlass
import com.example.ui.viewmodel.SmartCamViewModel

@Composable
fun AddCameraScreen(
    initialTab: Int,
    editCameraId: Long?,
    viewModel: SmartCamViewModel,
    onSaved: (Long) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cameras by viewModel.allCameras.collectAsStateWithLifecycle()
    val discoveryState by viewModel.discoveryState.collectAsStateWithLifecycle()
    val testLoading by viewModel.connectionTestLoading.collectAsStateWithLifecycle()
    val testResult by viewModel.connectionTestResult.collectAsStateWithLifecycle()
    val glass = LocalSmartCamGlass.current
    val isArabic = viewModel.isArabic()

    val existing = remember(editCameraId, cameras) {
        editCameraId?.takeIf { it > 0 }?.let { id -> cameras.firstOrNull { it.id == id } }
    }

    var selectedTab by remember(initialTab, existing) {
        mutableIntStateOf(if (existing != null) 2 else initialTab.coerceIn(0, 2))
    }

    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var location by remember(existing) { mutableStateOf(existing?.locationLabel ?: "") }
    var brand by remember(existing) { mutableStateOf(existing?.brand ?: CameraBrand.HIKVISION) }
    var deviceType by remember(existing) { mutableStateOf(existing?.deviceType ?: DeviceType.IP_CAMERA) }
    var protocol by remember(existing) { mutableStateOf(existing?.protocol ?: StreamProtocol.RTSP) }
    var host by remember(existing) { mutableStateOf(existing?.host ?: "") }
    var portText by remember(existing) { mutableStateOf((existing?.port ?: 554).toString()) }
    var onvifPortText by remember(existing) { mutableStateOf((existing?.onvifPort ?: 80).toString()) }
    var channelText by remember(existing) { mutableStateOf((existing?.channelNumber ?: 1).toString()) }
    var mainPath by remember(existing) {
        mutableStateOf(existing?.mainStreamPath ?: VendorTemplates.forBrand(CameraBrand.HIKVISION, 1).mainStreamPath)
    }
    var subPath by remember(existing) {
        mutableStateOf(existing?.subStreamPath ?: VendorTemplates.forBrand(CameraBrand.HIKVISION, 1).subStreamPath)
    }
    var onvifPath by remember(existing) {
        mutableStateOf(existing?.onvifServicePath ?: VendorTemplates.forBrand(CameraBrand.HIKVISION, 1).onvifPtzPath)
    }
    var profileToken by remember(existing) {
        mutableStateOf(existing?.onvifProfileToken ?: VendorTemplates.forBrand(CameraBrand.HIKVISION, 1).defaultProfileToken)
    }
    var username by remember(existing) { mutableStateOf(existing?.username ?: "") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var remoteUrl by remember(existing) { mutableStateOf(existing?.remoteUrl ?: "") }
    var supportsPtz by remember(existing) { mutableStateOf(existing?.supportsPtz ?: false) }
    var supportsZoom by remember(existing) { mutableStateOf(existing?.supportsOpticalZoom ?: false) }
    var supportsAudio by remember(existing) { mutableStateOf(existing?.supportsAudio ?: true) }
    var preferTls by remember(existing) { mutableStateOf(existing?.preferTls ?: false) }
    var recordingMode by remember(existing) { mutableStateOf(existing?.recordingMode ?: RecordingMode.MANUAL) }
    var authConfirmed by remember(existing) { mutableStateOf(existing?.authorizationConfirmed ?: false) }
    var qrStatus by remember { mutableStateOf<String?>(null) }
    var manualQrInput by remember { mutableStateOf("") }

    fun applyVendorTemplate(nextBrand: CameraBrand, ch: Int) {
        val tpl = VendorTemplates.forBrand(nextBrand, ch)
        brand = nextBrand
        portText = tpl.defaultRtspPort.toString()
        onvifPortText = tpl.defaultOnvifPort.toString()
        mainPath = tpl.mainStreamPath
        subPath = tpl.subStreamPath
        onvifPath = tpl.onvifPtzPath
        profileToken = tpl.defaultProfileToken
    }

    fun applyQrString(raw: String) {
        InputValidator.parseCameraQrPayload(raw).onSuccess { parsed ->
            name = parsed.name
            brand = CameraBrand.entries.firstOrNull { it.name == parsed.brand } ?: CameraBrand.GENERIC
            protocol = StreamProtocol.entries.firstOrNull { it.name == parsed.protocol } ?: StreamProtocol.RTSP
            host = parsed.host
            portText = parsed.port.toString()
            onvifPortText = parsed.onvifPort.toString()
            channelText = parsed.channel.toString()
            mainPath = parsed.streamPath
            subPath = parsed.subStreamPath
            username = parsed.username
            if (parsed.password.isNotEmpty()) password = parsed.password
            qrStatus = if (isArabic) "تم استخراج البيانات: ${parsed.rawSummary}" else "Imported: ${parsed.rawSummary}"
            selectedTab = 2
        }.onFailure { err ->
            qrStatus = err.message ?: "Unsupported QR content."
        }
    }

    // Zero-permission Android Photo Picker for importing QR images!
    val qrPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream)
                    val decoded = bmp?.let { QrCodeUtils.decodeBitmap(it) }
                    if (decoded != null) {
                        applyQrString(decoded)
                    } else {
                        qrStatus = if (isArabic) "لم يتم العثور على رمز QR صالح في الصورة." else "No valid QR code found in image."
                    }
                }
            }.onFailure {
                qrStatus = it.localizedMessage
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopOnvifDiscovery()
            viewModel.clearConnectionTestResult()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("add_camera_screen")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("add_camera_back_btn")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            Text(
                text = if (existing != null) {
                    "${stringResource(R.string.action_edit)}: ${existing.name}"
                } else {
                    stringResource(R.string.nav_add_camera)
                },
                style = MaterialTheme.typography.titleLarge
            )
        }

        if (existing == null) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.add_tab_qr), maxLines = 1) },
                    icon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("add_tab_qr")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.add_tab_discover), maxLines = 1) },
                    icon = { Icon(Icons.Filled.Radar, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("add_tab_discover")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text(stringResource(R.string.add_tab_manual), maxLines = 1) },
                    icon = { Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("add_tab_manual")
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (selectedTab) {
                    // ---- TAB 0: QR CODE ----
                    0 -> {
                        QrScannerView(onQrDecoded = { applyQrString(it) })

                        OutlinedButton(
                            onClick = {
                                qrPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("qr_pick_image_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.add_qr_pick_image))
                        }

                        GlassCard {
                            Text(
                                text = if (isArabic) "أو الصق رابط RTSP / محتوى QR مباشرة" else "Or paste RTSP URI / JSON QR payload",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = manualQrInput,
                                onValueChange = { manualQrInput = it },
                                placeholder = { Text("rtsp://user:pass@192.168.1.50:554/Streaming/Channels/101") },
                                modifier = Modifier.fillMaxWidth().testTag("qr_paste_input"),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { applyQrString(manualQrInput) },
                                enabled = manualQrInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isArabic) "تحليل وتعبئة الحقول" else "Parse & Fill Form")
                            }
                        }

                        qrStatus?.let { msg ->
                            GlassCard(accentBorder = glass.info) {
                                Text(msg, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    // ---- TAB 1: REAL ONVIF WI-FI DISCOVERY ----
                    1 -> {
                        GlassCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Filled.WifiFind, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isArabic) "اكتشاف كاميرات ONVIF تلقائياً" else "Automatic ONVIF WS-Discovery",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "UDP Multicast 239.255.255.250:3702",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            val scanning = discoveryState is DiscoveryProgress.Scanning || discoveryState is DiscoveryProgress.Starting
                            Button(
                                onClick = {
                                    if (scanning) viewModel.stopOnvifDiscovery()
                                    else viewModel.startOnvifDiscovery()
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("onvif_scan_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(if (scanning) Icons.Filled.Stop else Icons.Filled.Radar, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (scanning) stringResource(R.string.action_cancel)
                                    else stringResource(R.string.add_discover_start)
                                )
                            }

                            when (val st = discoveryState) {
                                is DiscoveryProgress.Starting -> {
                                    Spacer(Modifier.height(12.dp))
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Spacer(Modifier.height(6.dp))
                                    Text(stringResource(R.string.add_discover_scanning), style = MaterialTheme.typography.bodySmall)
                                }
                                is DiscoveryProgress.Scanning -> {
                                    Spacer(Modifier.height(12.dp))
                                    LinearProgressIndicator(
                                        progress = { (st.elapsedMs.toFloat() / st.totalMs.coerceAtLeast(1)).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(stringResource(R.string.add_discover_scanning), style = MaterialTheme.typography.bodySmall)
                                }
                                is DiscoveryProgress.Completed -> {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = st.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (st.devices.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else glass.online
                                    )
                                }
                                is DiscoveryProgress.Error -> {
                                    Spacer(Modifier.height(10.dp))
                                    Text(st.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                                null -> Unit
                            }
                        }

                        val foundDevices = when (val st = discoveryState) {
                            is DiscoveryProgress.Scanning -> st.found
                            is DiscoveryProgress.Completed -> st.devices
                            else -> emptyList()
                        }
                        foundDevices.forEach { dev ->
                            GlassCard(accentBorder = MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dev.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "${dev.brand} • ${dev.host}:${dev.onvifPort}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        Text(
                                            text = dev.xAddr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            val b = CameraBrand.entries.firstOrNull { it.name == dev.brand } ?: CameraBrand.GENERIC
                                            applyVendorTemplate(b, 1)
                                            name = dev.name
                                            host = dev.host
                                            onvifPortText = dev.onvifPort.toString()
                                            supportsPtz = dev.supportsPtz
                                            protocol = StreamProtocol.ONVIF
                                            selectedTab = 2
                                        }
                                    ) {
                                        Text(stringResource(R.string.add_discover_use))
                                    }
                                }
                            }
                        }
                    }

                    // ---- TAB 2: MANUAL / FULL CONFIGURATION ----
                    else -> {
                        val template = VendorTemplates.forBrand(brand, channelText.toIntOrNull() ?: 1)

                        GlassCard {
                            Text(stringResource(R.string.add_field_brand), style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(CameraBrand.entries) { item ->
                                    FilterChip(
                                        selected = brand == item,
                                        onClick = { applyVendorTemplate(item, channelText.toIntOrNull() ?: 1) },
                                        label = { Text(item.name) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (isArabic) template.noteAr else template.noteEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        GlassCard {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text(stringResource(R.string.add_field_name)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("camera_name_input"),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = location,
                                onValueChange = { location = it },
                                label = { Text(stringResource(R.string.add_field_location)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Spacer(Modifier.height(10.dp))

                            // Device Type (IP / DVR / NVR)
                            Text(stringResource(R.string.add_field_device_type), style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DeviceType.entries.forEach { dt ->
                                    FilterChip(
                                        selected = deviceType == dt,
                                        onClick = { deviceType = dt },
                                        label = { Text(dt.name.replace("_", " ")) }
                                    )
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(R.string.add_field_protocol), style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(StreamProtocol.entries) { pr ->
                                    FilterChip(
                                        selected = protocol == pr,
                                        onClick = {
                                            protocol = pr
                                            if (pr == StreamProtocol.RTSPS) {
                                                preferTls = true
                                                if (portText == "554") portText = "322"
                                            }
                                        },
                                        label = { Text(pr.name.replace("_", " ")) }
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = host,
                                onValueChange = { host = it; viewModel.clearConnectionTestResult() },
                                label = { Text(stringResource(R.string.add_field_host)) },
                                placeholder = { Text("192.168.1.50") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier.fillMaxWidth().testTag("camera_host_input"),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = portText,
                                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                                    label = { Text(stringResource(R.string.add_field_port)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f).testTag("camera_port_input"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                OutlinedTextField(
                                    value = onvifPortText,
                                    onValueChange = { onvifPortText = it.filter(Char::isDigit).take(5) },
                                    label = { Text(stringResource(R.string.add_field_onvif_port)) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                if (deviceType != DeviceType.IP_CAMERA) {
                                    OutlinedTextField(
                                        value = channelText,
                                        onValueChange = { chTxt ->
                                            val clean = chTxt.filter(Char::isDigit).take(2)
                                            channelText = clean
                                            clean.toIntOrNull()?.let { ch ->
                                                val t = VendorTemplates.forBrand(brand, ch)
                                                mainPath = t.mainStreamPath
                                                subPath = t.subStreamPath
                                            }
                                        },
                                        label = { Text("CH") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.width(76.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = mainPath,
                                onValueChange = { mainPath = it },
                                label = { Text(stringResource(R.string.add_field_main_path)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = subPath,
                                onValueChange = { subPath = it },
                                label = { Text(stringResource(R.string.add_field_sub_path)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = username,
                                    onValueChange = { username = it },
                                    label = { Text(stringResource(R.string.add_field_user)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("camera_user_input"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = {
                                        Text(
                                            if (existing != null) (if (isArabic) "تغيير كلمة المرور" else "New password")
                                            else stringResource(R.string.add_field_pass)
                                        )
                                    },
                                    singleLine = true,
                                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showPassword = !showPassword }) {
                                            Icon(
                                                if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                                contentDescription = "Toggle password"
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f).testTag("camera_pass_input"),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = remoteUrl,
                                onValueChange = { remoteUrl = it },
                                label = { Text(stringResource(R.string.add_field_remote)) },
                                placeholder = { Text("rtsps://relay.yourdomain.example:322/cam1") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }

                        // Capabilities & Authorization
                        GlassCard {
                            ToggleRow(stringResource(R.string.add_opt_ptz), supportsPtz) { supportsPtz = it }
                            if (supportsPtz) {
                                ToggleRow(stringResource(R.string.add_opt_zoom), supportsZoom) { supportsZoom = it }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = onvifPath,
                                        onValueChange = { onvifPath = it },
                                        label = { Text(stringResource(R.string.add_field_onvif_path)) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    OutlinedTextField(
                                        value = profileToken,
                                        onValueChange = { profileToken = it },
                                        label = { Text(stringResource(R.string.add_field_profile)) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                            }
                            ToggleRow(stringResource(R.string.add_opt_audio), supportsAudio) { supportsAudio = it }
                            ToggleRow(stringResource(R.string.add_opt_tls), preferTls) { preferTls = it }

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = authConfirmed,
                                    onCheckedChange = { authConfirmed = it },
                                    modifier = Modifier.testTag("camera_auth_checkbox")
                                )
                                Text(
                                    text = stringResource(R.string.add_opt_auth_confirm),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Live Connection Test Result
                        testResult?.let { res ->
                            val accent = when {
                                res.reachable && res.authenticated -> glass.online
                                res.reachable -> glass.warning
                                else -> glass.offline
                            }
                            GlassCard(accentBorder = accent, modifier = Modifier.testTag("connection_test_result_card")) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(res.protocolSummary, style = MaterialTheme.typography.titleSmall, color = accent)
                                    MonospaceBadge(text = "${res.latencyMs}ms", color = accent)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(res.message, style = MaterialTheme.typography.bodySmall)
                                if (res.serverBanner.isNotBlank()) {
                                    Text(
                                        text = "Server: ${res.serverBanner}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.testCameraConnection(
                                        host = host,
                                        port = portText.toIntOrNull() ?: 554,
                                        protocol = protocol,
                                        streamPath = subPath.ifBlank { mainPath },
                                        username = username,
                                        password = password
                                    )
                                },
                                enabled = !testLoading && host.isNotBlank(),
                                modifier = Modifier.weight(1f).height(52.dp).testTag("camera_test_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (testLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.add_test_connection), maxLines = 1)
                            }
                            Button(
                                onClick = {
                                    viewModel.saveCamera(
                                        existingId = existing?.id,
                                        name = name,
                                        locationLabel = location,
                                        brand = brand,
                                        deviceType = deviceType,
                                        protocol = protocol,
                                        host = host,
                                        port = portText.toIntOrNull() ?: 554,
                                        onvifPort = onvifPortText.toIntOrNull() ?: 80,
                                        onvifServicePath = onvifPath,
                                        onvifProfileToken = profileToken,
                                        mainStreamPath = mainPath,
                                        subStreamPath = subPath,
                                        channelNumber = channelText.toIntOrNull() ?: 1,
                                        username = username,
                                        rawPassword = password,
                                        remoteUrl = remoteUrl,
                                        supportsPtz = supportsPtz,
                                        supportsOpticalZoom = supportsZoom,
                                        supportsAudio = supportsAudio,
                                        recordingMode = recordingMode,
                                        preferTls = preferTls,
                                        authorizationConfirmed = authConfirmed,
                                        onSaved = onSaved
                                    )
                                },
                                enabled = name.isNotBlank() && host.isNotBlank() && authConfirmed,
                                modifier = Modifier.weight(1f).height(52.dp).testTag("camera_save_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.action_save), maxLines = 1)
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
