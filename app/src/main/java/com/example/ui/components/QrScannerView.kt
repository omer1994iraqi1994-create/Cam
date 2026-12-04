package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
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
import com.example.core.media.QrCodeUtils
import com.example.ui.theme.ObsidianDeep
import java.util.concurrent.Executors

/**
 * Real CameraX + ZXing QR code scanner with runtime CAMERA permission flow
 * and an animated optical laser scan reticle.
 */
@Composable
fun QrScannerView(
    onQrDecoded: (String) -> Unit,
    modifier: Modifier = Modifier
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
    var lastDecoded by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val laserTransition = rememberInfiniteTransition(label = "laser")
    val laserProgress by laserTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laserY"
    )
    val accentColor = MaterialTheme.colorScheme.secondary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(ObsidianDeep),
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
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = stringResource(R.string.add_qr_hint),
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
                onDispose { executor.shutdown() }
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
                                    val text = QrCodeUtils.decodeImageProxy(imageProxy)
                                    if (!text.isNullOrBlank() && text != lastDecoded) {
                                        lastDecoded = text
                                        previewView.post { onQrDecoded(text) }
                                    }
                                } finally {
                                    imageProxy.close()
                                }
                            }
                            provider.unbindAll()
                            provider.bindToLifecycle(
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

            // Reticle + animated laser line
            Canvas(modifier = Modifier.fillMaxSize()) {
                val frameSize = minOf(size.width, size.height) * 0.68f
                val left = (size.width - frameSize) / 2f
                val top = (size.height - frameSize) / 2f
                val right = left + frameSize
                val bottom = top + frameSize
                val corner = 28.dp.toPx()
                val stroke = 3.5.dp.toPx()

                // Corner brackets
                drawLine(accentColor, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)
                drawLine(accentColor, Offset(left, top), Offset(left, top + corner), stroke, StrokeCap.Round)
                drawLine(accentColor, Offset(right - corner, top), Offset(right, top), stroke, StrokeCap.Round)
                drawLine(accentColor, Offset(right, top), Offset(right, top + corner), stroke, StrokeCap.Round)
                drawLine(accentColor, Offset(left, bottom), Offset(left + corner, bottom), stroke, StrokeCap.Round)
                drawLine(accentColor, Offset(left, bottom - corner), Offset(left, bottom), stroke, StrokeCap.Round)
                drawLine(accentColor, Offset(right - corner, bottom), Offset(right, bottom), stroke, StrokeCap.Round)
                drawLine(accentColor, Offset(right, bottom - corner), Offset(right, bottom), stroke, StrokeCap.Round)

                // Laser scan line
                val ly = top + frameSize * laserProgress
                drawLine(
                    color = Color(0xCC38BDF8),
                    start = Offset(left + 10.dp.toPx(), ly),
                    end = Offset(right - 10.dp.toPx(), ly),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
