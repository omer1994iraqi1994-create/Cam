package com.example.ui.components

import android.graphics.Bitmap
import android.view.TextureView
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import com.example.data.local.CameraStatus
import com.example.ui.theme.ObsidianDeep
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Controller exposing live bitmap capture directly from the active TextureView
 * (zero surface copy latency, works on Android 7+ for real snapshots & motion analysis).
 */
class LivePlayerController {
    internal var textureView: TextureView? = null
    internal var reconnectTrigger: (() -> Unit)? = null

    fun captureCurrentFrame(): Bitmap? = runCatching {
        val tv = textureView ?: return null
        if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return null
        tv.bitmap
    }.getOrNull()

    fun reconnect() {
        reconnectTrigger?.invoke()
    }
}

@Composable
fun rememberLivePlayerController(): LivePlayerController = remember { LivePlayerController() }

/**
 * Genuine AndroidX Media3 ExoPlayer surface supporting RTSP/RTSPS (TCP or UDP),
 * HTTP streams, and local MP4 archive playback with variable speed, audio volume/mute,
 * pinch-to-zoom (1x..5x), double-tap reset, automatic reconnect backoff, and periodic
 * frame sampling for on-device luminance motion detection.
 */
@OptIn(UnstableApi::class)
@Composable
fun RtspPlayerView(
    streamUrl: String,
    modifier: Modifier = Modifier,
    useRtspTcp: Boolean = true,
    muted: Boolean = true,
    volume: Float = 0.8f,
    playbackSpeed: Float = 1f,
    autoReconnectSec: Int = 8,
    enableZoomGestures: Boolean = true,
    compactOverlay: Boolean = false,
    motionSamplingEnabled: Boolean = false,
    controller: LivePlayerController = rememberLivePlayerController(),
    onStatusChanged: (CameraStatus, String) -> Unit = { _, _ -> },
    onMotionFrame: ((Bitmap) -> Unit)? = null
) {
    val context = LocalContext.current
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var isPlaying by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var attemptCounter by remember { mutableIntStateOf(0) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val exoPlayer = remember(context) {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1_500, 8_000, 600, 1_200)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .build()
    }

    LaunchedEffect(controller) {
        controller.reconnectTrigger = {
            errorMessage = null
            attemptCounter++
        }
    }

    LaunchedEffect(muted, volume) {
        exoPlayer.volume = if (muted) 0f else volume.coerceIn(0f, 1f)
    }

    LaunchedEffect(playbackSpeed) {
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed.coerceIn(0.25f, 4f))
    }

    // Bind media source whenever URL, TCP preference, or manual/auto retry changes.
    LaunchedEffect(streamUrl, useRtspTcp, attemptCounter) {
        if (streamUrl.isBlank()) {
            errorMessage = "Empty stream URL"
            onStatusChanged(CameraStatus.OFFLINE, "Empty stream URL")
            return@LaunchedEffect
        }
        errorMessage = null
        onStatusChanged(CameraStatus.CONNECTING, "")
        runCatching {
            val isRtsp = streamUrl.startsWith("rtsp://", ignoreCase = true) ||
                streamUrl.startsWith("rtsps://", ignoreCase = true)
            val item = MediaItem.fromUri(streamUrl)
            if (isRtsp) {
                val source = RtspMediaSource.Factory()
                    .setForceUseRtpTcp(useRtspTcp)
                    .setTimeoutMs(8_000L)
                    .createMediaSource(item)
                exoPlayer.setMediaSource(source)
            } else {
                exoPlayer.setMediaItem(item)
            }
            exoPlayer.playWhenReady = true
            exoPlayer.prepare()
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "Unsupported stream URI"
            errorMessage = msg
            onStatusChanged(CameraStatus.OFFLINE, msg)
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                playbackState = state
                if (state == Player.STATE_READY) {
                    errorMessage = null
                    onStatusChanged(CameraStatus.ONLINE, "")
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayerError(error: PlaybackException) {
                val msg = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Stream unreachable (${error.errorCodeName})"
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                        "Rejected by camera — check credentials/path"
                    else -> error.localizedMessage ?: error.errorCodeName
                }
                errorMessage = msg
                val isAuth = msg.contains("401", true) || msg.contains("auth", true)
                onStatusChanged(
                    if (isAuth) CameraStatus.AUTH_ERROR else CameraStatus.OFFLINE,
                    msg
                )
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.clearVideoTextureView(controller.textureView)
            controller.textureView = null
            exoPlayer.release()
        }
    }

    // Automatic reconnect on network drop (bounded backoff to protect battery).
    LaunchedEffect(errorMessage, autoReconnectSec) {
        if (errorMessage != null && autoReconnectSec > 0 && attemptCounter < 20) {
            delay(autoReconnectSec.coerceIn(3, 60) * 1000L)
            attemptCounter++
        }
    }

    // Optional on-device motion frame sampler (~1 frame/sec while playing).
    LaunchedEffect(motionSamplingEnabled, isPlaying, onMotionFrame) {
        if (!motionSamplingEnabled || onMotionFrame == null) return@LaunchedEffect
        while (isActive) {
            delay(1_100L)
            if (isPlaying) {
                controller.captureCurrentFrame()?.let { bmp ->
                    onMotionFrame(bmp)
                }
            }
        }
    }

    val gestureModifier = if (enableZoomGestures) {
        Modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        scale = if (scale > 1.2f) 1f else 2.2f
                        offset = Offset.Zero
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = nextScale
                    if (nextScale > 1f) {
                        val maxX = (size.width * (nextScale - 1f)) / 2f
                        val maxY = (size.height * (nextScale - 1f)) / 2f
                        offset = Offset(
                            x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                            y = (offset.y + pan.y).coerceIn(-maxY, maxY)
                        )
                    } else {
                        offset = Offset.Zero
                    }
                }
            }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .background(ObsidianDeep)
            .clip(RoundedCornerShape(0.dp))
            .then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    controller.textureView = this
                    exoPlayer.setVideoTextureView(this)
                }
            },
            update = { tv ->
                controller.textureView = tv
                exoPlayer.setVideoTextureView(tv)
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y
                )
        )

        if (playbackState == Player.STATE_BUFFERING && errorMessage == null) {
            CircularProgressIndicator(
                modifier = Modifier.size(if (compactOverlay) 22.dp else 34.dp),
                strokeWidth = if (compactOverlay) 2.dp else 3.dp,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        if (errorMessage != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianDeep.copy(alpha = 0.88f))
                    .padding(if (compactOverlay) 6.dp else 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.VideocamOff,
                    contentDescription = "Stream offline",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(if (compactOverlay) 20.dp else 34.dp)
                )
                if (!compactOverlay) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = { controller.reconnect() },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reconnect (${autoReconnectSec}s)")
                    }
                } else {
                    Text(
                        text = "Offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1
                    )
                }
            }
        }

        if (scale > 1.05f && !compactOverlay) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = String.format("%.1fx", scale),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}
