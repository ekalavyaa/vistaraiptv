package com.vistara.iptv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.vistara.iptv.health.ProbeResult
import com.vistara.iptv.model.Channel
import com.vistara.iptv.net.StreamHttp
import com.vistara.iptv.settings.AspectMode
import com.vistara.iptv.ZapPosition
import com.vistara.iptv.zap.ZapDirection
import kotlinx.coroutines.delay

private const val MAX_AUTO_RETRIES = 2
private const val CONTROLS_HIDE_MS = 4_000L
private const val NO_VIDEO_GRACE_MS = 4_000L
private const val BANNER_MS = 2_500L
private const val SWIPE_ZAP_DP = 80

/** Errors where trying again can help. Others (404, unsupported codec, ...) fail fast. */
private val retryableErrors = setOf(
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
    PlaybackException.ERROR_CODE_TIMEOUT,
)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    channel: Channel,
    urls: List<String>,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlaybackResult: (url: String, result: ProbeResult) -> Unit,
    aspectMode: AspectMode,
    onCycleAspect: () -> Unit,
    zapPosition: ZapPosition?,
    canRecall: Boolean,
    onZap: (ZapDirection) -> Unit,
    onRecall: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val key = channel.streamUrl

    // Backup streams are tried in order; the user only sees an error once all have failed.
    var urlIndex by remember(key) { mutableIntStateOf(0) }
    val currentUrl = urls.getOrElse(urlIndex) { channel.streamUrl }
    val hasBackup = urlIndex < urls.lastIndex

    var attempt by remember(key) { mutableIntStateOf(0) }
    var autoRetries by remember(key) { mutableIntStateOf(0) }
    var buffering by remember(key) { mutableStateOf(true) }
    var ready by remember(key) { mutableStateOf(false) }
    var errorCode by remember(key) { mutableStateOf<Int?>(null) }
    var errorName by remember(key) { mutableStateOf<String?>(null) }
    var videoWidth by remember(key) { mutableIntStateOf(0) }
    var videoHeight by remember(key) { mutableIntStateOf(0) }
    var noVideo by remember(key) { mutableStateOf(false) }
    var controlsVisible by remember(key) { mutableStateOf(true) }
    var controlsTick by remember(key) { mutableIntStateOf(0) }

    FullscreenLandscape(context)

    val player = remember(key, attempt, urlIndex) {
        // Some streams only play with the Referer / User-Agent their playlist lists for them.
        val headers = channel.headersFor(currentUrl)
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(headers["User-Agent"] ?: StreamHttp.USER_AGENT)
            .setDefaultRequestProperties(headers.filterKeys { it != "User-Agent" })
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().setMaxVideoSize(1920, 1080))
        }
        ExoPlayer.Builder(
            context,
            DefaultRenderersFactory(context).setEnableDecoderFallback(true),
        )
            .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(http))
            .setTrackSelector(trackSelector)
            .build()
    }

    DisposableEffect(player) {
        buffering = true
        ready = false
        errorCode = null
        errorName = null
        videoWidth = 0
        videoHeight = 0

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                ready = state == Player.STATE_READY
                if (state == Player.STATE_READY) {
                    errorCode = null
                    errorName = null
                    autoRetries = 0
                    onPlaybackResult(currentUrl, ProbeResult.Ok())
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                videoWidth = size.width
                videoHeight = size.height
            }

            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    // Fell behind the live edge: jump back to live, no error needed.
                    player.seekToDefaultPosition()
                    player.prepare()
                    return
                }
                buffering = false
                ready = false
                if (error.errorCode !in retryableErrors) autoRetries = MAX_AUTO_RETRIES
                errorName = error.errorCodeName
                errorCode = error.errorCode
            }
        }
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(currentUrl))
        player.prepare()
        player.playWhenReady = true

        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // Auto-retry with backoff for network-type failures; once a URL is given up on,
    // record the failure and silently move to the next backup stream if there is one.
    LaunchedEffect(errorCode, urlIndex) {
        val code = errorCode ?: return@LaunchedEffect
        if (autoRetries < MAX_AUTO_RETRIES) {
            delay(2_000L * (autoRetries + 1))
            autoRetries += 1
            attempt += 1
        } else {
            onPlaybackResult(currentUrl, ProbeResult.Failed(errorName ?: "error $code"))
            if (hasBackup) {
                autoRetries = 0
                urlIndex += 1
            }
        }
    }

    // Audio plays but no picture: tell the user instead of showing black.
    LaunchedEffect(ready, videoWidth) {
        if (ready && videoWidth == 0) {
            delay(NO_VIDEO_GRACE_MS)
            noVideo = true
        } else {
            noVideo = false
        }
    }

    val failed = errorCode != null && autoRetries >= MAX_AUTO_RETRIES && !hasBackup
    val reconnecting = errorCode != null && !failed
    val switching = autoRetries >= MAX_AUTO_RETRIES

    // Auto-hide the top bar while video plays normally.
    LaunchedEffect(controlsVisible, controlsTick, failed, noVideo) {
        if (controlsVisible && !failed && !noVideo) {
            delay(CONTROLS_HIDE_MS)
            controlsVisible = false
        }
    }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    // Channel banner: shown briefly after a zap so you can see where you landed.
    var bannerVisible by remember { mutableStateOf(false) }
    var firstChannel by remember { mutableStateOf(true) }
    LaunchedEffect(channel.favoriteKey) {
        if (firstChannel) {
            firstChannel = false
        } else {
            bannerVisible = true
            delay(BANNER_MS)
            bannerVisible = false
        }
    }

    // Swipe distance in pixels before a drag counts as a zap, so a tap or small wobble never does.
    val swipeThresholdPx = with(LocalDensity.current) { SWIPE_ZAP_DP.dp.toPx() }
    var dragTotal by remember { mutableFloatStateOf(0f) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // Remote and keyboard: channel keys, D-pad up/down, and last-channel.
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Any key press keeps the bar up a little longer.
                controlsTick += 1
                // Left/right/menu/info on a remote reveal the bar first; once it is up, left/right
                // move focus between its buttons.
                val reveal = when (event.key) {
                    Key.DirectionLeft, Key.DirectionRight, Key.Menu, Key.Info -> true
                    else -> false
                }
                if (reveal && !controlsVisible) {
                    controlsVisible = true
                    return@onPreviewKeyEvent true
                }
                val direction = when (event.key) {
                    Key.ChannelUp, Key.DirectionUp -> ZapDirection.NEXT
                    Key.ChannelDown, Key.DirectionDown -> ZapDirection.PREVIOUS
                    else -> null
                }
                when {
                    direction != null -> {
                        onZap(direction)
                        true
                    }
                    event.key == Key.LastChannel || event.key == Key.Zero || event.key == Key.NumPad0 -> {
                        onRecall()
                        true
                    }
                    else -> false
                }
            }
            .focusRequester(focusRequester)
            .focusable()
            // Swipe up for the next channel, down for the previous, like flipping through TV.
            .pointerInput(zapPosition != null) {
                if (zapPosition == null) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onDragEnd = {
                        when {
                            dragTotal <= -swipeThresholdPx -> onZap(ZapDirection.NEXT)
                            dragTotal >= swipeThresholdPx -> onZap(ZapDirection.PREVIOUS)
                        }
                        dragTotal = 0f
                    },
                    onDragCancel = { dragTotal = 0f },
                    onVerticalDrag = { _, delta -> dragTotal += delta },
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                controlsVisible = !controlsVisible
                controlsTick += 1
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    useController = false
                    keepScreenOn = true
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = {
                it.player = player
                it.resizeMode = when (aspectMode) {
                    AspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    AspectMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                }
            },
        )

        // Brief label so the user sees which mode they switched to.
        var aspectToast by remember { mutableStateOf<AspectMode?>(null) }
        var firstAspect by remember { mutableStateOf(true) }
        LaunchedEffect(aspectMode) {
            if (firstAspect) {
                firstAspect = false
            } else {
                aspectToast = aspectMode
                delay(1_200)
                aspectToast = null
            }
        }
        aspectToast?.let { mode ->
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = Color.Black.copy(alpha = 0.7f),
            ) {
                Text(
                    "Screen size: ${mode.label}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }

        // Top bar: back, name, stream info.
        AnimatedVisibility(
            visible = controlsVisible || failed || noVideo,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Circular, semi-opaque so it stays visible on bright video.
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.5f), modifier = Modifier.focusRing(CircleShape)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val info = listOfNotNull(
                        zapPosition?.let { "${it.index} / ${it.total}" },
                        channel.groupTitle,
                        if (videoHeight > 0) "${videoWidth}x$videoHeight" else null,
                    ).joinToString("  •  ")
                    if (info.isNotEmpty()) {
                        Text(info, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
                    }
                }
                if (zapPosition != null) {
                    ZapButton(
                        icon = Icons.Default.KeyboardArrowDown,
                        description = "Previous channel",
                        onClick = {
                            onZap(ZapDirection.PREVIOUS)
                            controlsTick += 1
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    ZapButton(
                        icon = Icons.Default.KeyboardArrowUp,
                        description = "Next channel",
                        onClick = {
                            onZap(ZapDirection.NEXT)
                            controlsTick += 1
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (canRecall) {
                    ZapButton(
                        icon = Icons.Default.Refresh,
                        description = "Last channel",
                        onClick = {
                            onRecall()
                            controlsTick += 1
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.5f), modifier = Modifier.focusRing(CircleShape)) {
                    IconButton(onClick = {
                        onCycleAspect()
                        controlsTick += 1
                    }) {
                        Icon(
                            imageVector = AspectRatioIcon,
                            contentDescription = "Screen size: ${aspectMode.label}. Tap to change",
                            tint = Color.White,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.5f), modifier = Modifier.focusRing(CircleShape)) {
                    IconButton(onClick = {
                        onToggleFavorite()
                        controlsTick += 1 // keep the bar up a bit longer after a tap
                    }) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                            tint = if (isFavorite) Color(0xFFFF5C7A) else Color.White,
                        )
                    }
                }
            }
        }

        // Channel banner after a zap: position and name, bottom-left like a TV overlay.
        AnimatedVisibility(
            visible = bannerVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 32.dp),
        ) {
            Surface(shape = MaterialTheme.shapes.large, color = Color.Black.copy(alpha = 0.75f)) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        listOfNotNull(zapPosition?.let { "${it.index}" }, channel.name).joinToString("   "),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 320.dp),
                    )
                    channel.groupTitle?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
                    }
                }
            }
        }

        // Centre: buffering, reconnecting, error, or no-video notice.
        when {
            failed -> StatusPanel(
                title = "Cannot play this channel",
                message = describeError(errorCode),
                detail = errorName,
                modifier = Modifier.align(Alignment.Center),
                actions = {
                    Button(onClick = {
                        autoRetries = 0
                        urlIndex = 0
                        attempt += 1
                    }) { Text("Retry") }
                    Button(onClick = onBack) { Text("Back to list") }
                },
            )

            reconnecting -> StatusPanel(
                title = if (switching) "Trying backup stream..." else "Reconnecting...",
                message = if (switching) {
                    "Stream ${urlIndex + 2} of ${urls.size}"
                } else {
                    "Attempt ${autoRetries + 1} of $MAX_AUTO_RETRIES"
                },
                modifier = Modifier.align(Alignment.Center),
                showSpinner = true,
            )

            noVideo -> StatusPanel(
                title = "No picture",
                message = "Audio is playing but there is no video. This may be a radio stream, " +
                    "or the phone cannot decode this video format.",
                modifier = Modifier.align(Alignment.Center),
                actions = {
                    Button(onClick = {
                        autoRetries = 0
                        attempt += 1
                    }) { Text("Retry") }
                    Button(onClick = onBack) { Text("Back to list") }
                },
            )

            buffering -> CircularProgressIndicator(
                Modifier.align(Alignment.Center),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun ZapButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.5f), modifier = Modifier.focusRing(CircleShape)) {
        IconButton(onClick = onClick) {
            Icon(icon, contentDescription = description, tint = Color.White)
        }
    }
}

@Composable
private fun StatusPanel(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    showSpinner: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier.padding(24.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Black.copy(alpha = 0.78f),
    ) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showSpinner) CircularProgressIndicator(color = Color.White)
            Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White, textAlign = TextAlign.Center)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.5f))
            }
            if (actions != null) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { actions() }
            }
        }
    }
}

private fun describeError(code: Int?): String = when (code) {
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
        "The stream is offline or blocked by the server."
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
        "Could not reach the stream. Check your connection."
    PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
        "This stream uses plain HTTP, which is blocked."
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
        "The stream data is invalid or not supported."
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
        "This phone cannot decode the video format."
    else -> "Playback failed."
}

/** Immersive full screen and landscape while the player is shown. */
@Composable
private fun FullscreenLandscape(context: Context) {
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
