package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.media.DecodedBarcode
import com.example.core.media.QrCodeUtils
import com.example.ui.theme.ObsidianDeep
import java.util.concurrent.Executors

/**
 * Real CameraX + ZXing multi-format Barcode & QR scanner supporting both
 * 2D (QR, DataMatrix, Aztec, PDF417) and 1D (CODE_128, CODE_39, EAN, UPC, ITF)
 * camera/DVR/NVR stickers, with runtime CAMERA permission, flashlight/torch toggle,
 * 2D/1D reticle switcher, and rescan button.
 */
@Composable
fun QrScannerView(
    onQrDecoded: (String) -> Unit,
    modifier: Modifier = Modifier,
    onBarcodeDecoded: ((DecodedBarcode) -> Unit)? = null,
    heightDp: Int = 290
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var lastDecoded by remember { mutableStateOf<DecodedBarcode?>(null) }
    var paused by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var wideBarcodeMode by remember { mutableStateOf(false) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(torchOn, boundCamera) {
        val cam = boundCamera ?: return@LaunchedEffect
        if (cam.cameraInfo.hasFlashUnit()) {
            runCatching { cam.cameraControl.enableTorch(torchOn) }
        }
    }

    val laserTransition = rememberInfiniteTransition(label = "laser")
    val laserProgress by laserTransition.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.86f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laserY"
    )
    val accentColor = MaterialTheme.colorScheme.secondary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(ObsidianDeep)
            .testTag("barcode_scanner_surface"),
        contentAlignment = Alignment.Center
    ) {
        if (!hasCameraPermission) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.QrCodeScanner,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(46.dp)
                )
                Text(
                    text = stringResource(R.string.barcode_scan_permission_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.testTag("qr_request_camera_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(stringResource(R.string.add_qr_grant_camera))
                }
            }
        } else if (cameraError != null) {
            Text(
                text = cameraError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(20.dp)
            )
        } else {
            val executor = remember { Executors.newSingleThreadExecutor() }
            DisposableEffect(Unit) {
                onDispose {
                    runCatching { boundCamera?.cameraControl?.enableTorch(false) }
                    executor.shutdown()
                }
            }

            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                    val providerFuture = ProcessCameraProvider.getInstance(ctx)
                    providerFuture.addListener({
                        runCatching {
                            val provider = providerFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                            analysis.setAnalyzer(executor) { imageProxy ->
                                try {
                                    if (!paused) {
                                        val decoded = QrCodeUtils.decodeBarcodeFromImageProxy(imageProxy)
                                        if (decoded != null && decoded.text != lastDecoded?.text) {
                                            lastDecoded = decoded
                                            paused = true
                                            previewView.post {
                                                onBarcodeDecoded?.invoke(decoded)
                                                onQrDecoded(decoded.text)
                                            }
                                        }
                                    }
                                } finally {
                                    imageProxy.close()
                                }
                            }
                            provider.unbindAll()
                            boundCamera = provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis
                            )
                        }.onFailure { err ->
                            cameraError = err.localizedMessage ?: "Camera unavailable on this device."
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
                modifier = Modifier.fillMaxSize()
            )

            // Reticle + animated laser line (2D square or 1D wide barcode mode)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val boxWidth = if (wideBarcodeMode) size.width * 0.86f else minOf(size.width, size.height) * 0.66f
                val boxHeight = if (wideBarcodeMode) size.height * 0.38f else boxWidth
                val left = (size.width - boxWidth) / 2f
                val top = (size.height - boxHeight) / 2f
                val right = left + boxWidth
                val bottom = top + boxHeight
                val corner = 26.dp.toPx()
                val stroke = 3.5.dp.toPx()
                val frameColor = if (paused) Color(0xFF22C55E) else accentColor

                drawLine(frameColor, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)
                drawLine(frameColor, Offset(left, top), Offset(left, top + corner), stroke, StrokeCap.Round)
                drawLine(frameColor, Offset(right - corner, top), Offset(right, top), stroke, StrokeCap.Round)
                drawLine(frameColor, Offset(right, top), Offset(right, top + corner), stroke, StrokeCap.Round)
                drawLine(frameColor, Offset(left, bottom), Offset(left + corner, bottom), stroke, StrokeCap.Round)
                drawLine(frameColor, Offset(left, bottom - corner), Offset(left, bottom), stroke, StrokeCap.Round)
                drawLine(frameColor, Offset(right - corner, bottom), Offset(right, bottom), stroke, StrokeCap.Round)
                drawLine(frameColor, Offset(right, bottom - corner), Offset(right, bottom), stroke, StrokeCap.Round)

                if (!paused) {
                    val ly = top + boxHeight * laserProgress
                    drawLine(
                        color = Color(0xD938BDF8),
                        start = Offset(left + 10.dp.toPx(), ly),
                        end = Offset(right - 10.dp.toPx(), ly),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Top overlay format badge
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = lastDecoded?.format ?: if (wideBarcodeMode) "1D BARCODE" else "QR / 2D / 1D",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (paused) Color(0xFF4ADE80) else accentColor
                )
            }

            // Top-right scanner utility controls: Flashlight + 1D/2D frame toggle + Rescan
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = { wideBarcodeMode = !wideBarcodeMode },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .testTag("barcode_mode_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CropFree,
                        contentDescription = stringResource(R.string.barcode_toggle_frame),
                        tint = if (wideBarcodeMode) accentColor else Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = { torchOn = !torchOn },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .testTag("barcode_torch_toggle")
                ) {
                    Icon(
                        imageVector = if (torchOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                        contentDescription = stringResource(R.string.barcode_toggle_torch),
                        tint = if (torchOn) Color(0xFFFBBF24) else Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            if (paused) {
                FilledTonalButton(
                    onClick = {
                        lastDecoded = null
                        paused = false
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                        .testTag("barcode_rescan_btn"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0xD90B162C),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.barcode_rescan))
                }
            }
        }
    }
}
