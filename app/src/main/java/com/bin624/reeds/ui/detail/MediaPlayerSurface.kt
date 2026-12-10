package com.bin624.reeds.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.view.WindowManager
import kotlin.math.roundToInt
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@Composable
internal fun MediaPlayerSurface(
    player: ExoPlayer,
    title: String,
    episode: String,
    episodes: List<Pair<String, String>>,
    currentEpisodeIndex: Int,
    landscape: Boolean,
    portraitFullscreen: Boolean = false,
    buffering: Boolean,
    resolving: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onExitFullscreen: () -> Unit,
    onEnterFullscreen: () -> Unit,
    onSelectEpisode: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var showEpisodes by remember { mutableStateOf(false) }
    var episodeDialogMounted by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val playerPrefs = remember(context) { context.getSharedPreferences("guangmu_player_settings", Context.MODE_PRIVATE) }
    val longPressSpeed = remember(playerPrefs) { playerPrefs.getFloat("long_press_speed", 2f) }
    var speed by remember { mutableFloatStateOf(1f) }
    var resizeMode by remember { mutableIntStateOf(when (playerPrefs.getInt("resize_mode", 0)) {
        1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    }) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var resolution by remember { mutableStateOf("等待视频信息") }
    var dragging by remember { mutableStateOf(false) }
    var ratioHint by remember { mutableStateOf<String?>(null) }
    var holdingFastForward by remember { mutableStateOf(false) }
    var gestureHud by remember { mutableStateOf<String?>(null) }
    var gestureLevel by remember { mutableFloatStateOf(0.5f) }
    val activity = remember(context) {
        var current: Context? = context
        while (current is ContextWrapper && current !is Activity) current = current.baseContext
        current as? Activity
    }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var brightnessLevel by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f }
                ?: android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        )
    }
    var volumeLevel by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
    }

    LaunchedEffect(landscape) { if (!landscape) showEpisodes = false }
    LaunchedEffect(player, controlsVisible, locked) {
        if (controlsVisible && !locked) {
            delay(4500)
            controlsVisible = false
        }
    }
    LaunchedEffect(player) {
        while (true) {
            if (!dragging) position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it > 0L } ?: 0L
            val videoSize = player.videoSize
            resolution = when {
                videoSize.width > 0 && videoSize.height > 0 ->
                    "${videoSize.width} × ${videoSize.height}"
                player.playbackState == androidx.media3.common.Player.STATE_READY ->
                    "画面信息暂不可用"
                player.playbackState == androidx.media3.common.Player.STATE_BUFFERING ->
                    "正在缓冲"
                else -> "等待视频信息"
            }
            delay(350)
        }
    }
    LaunchedEffect(showEpisodes, episodeDialogMounted) {
        if (!showEpisodes && episodeDialogMounted) {
            delay(320)
            episodeDialogMounted = false
        }
    }
    LaunchedEffect(ratioHint) {
        if (ratioHint != null) {
            delay(1300)
            ratioHint = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (landscape || portraitFullscreen) Modifier.fillMaxSize() else Modifier.aspectRatio(16f / 9f))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    resizeMode = resizeMode
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    setKeepContentOnPlayerReset(true)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = {
                it.player = player
                it.resizeMode = resizeMode
            }

        )
        Box(
            Modifier.fillMaxSize()
                .pointerInput(locked, player) {
                    detectTapGestures(
                        onTap = { if (!locked) controlsVisible = !controlsVisible },
                        onLongPress = {
                            if (!locked) {
                                holdingFastForward = true
                                player.setPlaybackSpeed(longPressSpeed)
                                controlsVisible = false
                            }
                        },
                        onPress = {
                            try { tryAwaitRelease() }
                            finally {
                                if (holdingFastForward) {
                                    holdingFastForward = false
                                    player.setPlaybackSpeed(speed)
                                }
                            }
                        }
                    )
                }
                .pointerInput(landscape, locked) {
                    var gestureSide = 0
                    var dragTotalY = 0f
                    var volumeStartLevel = 0f
                    var activeBluetoothOutput = false
                    detectDragGestures(
                        onDragStart = { offset ->
                            gestureSide = if (offset.x < size.width / 2f) -1 else 1
                            dragTotalY = 0f
                            activeBluetoothOutput = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
                                device.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                                    device.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                                    device.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET
                            }
                            volumeStartLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                            gestureLevel = if (gestureSide < 0) brightnessLevel else volumeLevel
                            gestureHud = if (gestureSide < 0) "brightness" else if (activeBluetoothOutput) "bluetooth" else "volume"
                        },
                        onDragEnd = { gestureHud = null },
                        onDragCancel = { gestureHud = null }
                    ) { change, dragAmount ->
                        if (landscape && !locked) {
                            dragTotalY += dragAmount.y
                            val delta = -dragAmount.y / size.height.coerceAtLeast(1).toFloat()
                            if (gestureSide < 0) {
                                brightnessLevel = (brightnessLevel + delta).coerceIn(0.01f, 1f)
                                activity?.let { host ->
                                    val attrs = host.window.attributes
                                    attrs.screenBrightness = brightnessLevel
                                    host.window.attributes = attrs
                                }
                                gestureLevel = brightnessLevel
                            } else {
                                val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val next = (volumeStartLevel - dragTotalY / size.height * maxVolume * 2f)
                                    .roundToInt().coerceIn(0, maxVolume)
                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                                volumeLevel = next.toFloat() / maxVolume
                                gestureLevel = volumeLevel
                            }
                            change.consume()
                        }
                    }
                }
        )
        if (gestureHud != null && landscape) {
            Column(
                Modifier.align(if (gestureHud == "volume" || gestureHud == "bluetooth") Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 26.dp)
                    .clip(RoundedCornerShape(18.dp)).background(Color(0xAA111111))
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(when (gestureHud) { "brightness" -> "亮度"; "bluetooth" -> "蓝牙音量"; else -> "媒体音量" }, color = Color.White, fontSize = 12.sp)
                Canvas(Modifier.width(10.dp).height(132.dp)) {
                    val x = size.width / 2f
                    drawLine(Color(0x66FFFFFF), Offset(x, 0f), Offset(x, size.height), 4.dp.toPx(), cap = StrokeCap.Round)
                    val y = size.height * (1f - gestureLevel.coerceIn(0f, 1f))
                    drawLine(Color.White, Offset(x, size.height), Offset(x, y), 4.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(Color.White, 6.dp.toPx(), Offset(x, y))
                }
                Text("${(gestureLevel * 100).roundToInt()}%", color = Color.White, fontSize = 11.sp)
            }
        }
        if (buffering || resolving) {
            androidx.compose.material.CircularProgressIndicator(
                modifier = Modifier.size(34.dp), color = Color.White, strokeWidth = 2.5.dp
            )
        }
        if (error != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("播放失败：$error", color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "点击重试",
                    Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xAA222222))
                        .clickable(onClick = onRetry).padding(horizontal = 18.dp, vertical = 8.dp),
                    color = Color.White, fontSize = 12.sp
                )
            }
        }

        if (holdingFastForward) {
            Text(
                "${longPressSpeed}倍速快进",
                Modifier.align(Alignment.TopCenter)
                    .padding(top = if (landscape) 58.dp else 42.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC111111))
                    .padding(horizontal = 18.dp, vertical = 9.dp),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (ratioHint != null) {
            Text(
                ratioHint.orEmpty(),
                Modifier.align(Alignment.Center),
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (locked) {
            PlayerIconControl(
                icon = Icons.Outlined.LockOpen,
                description = "解锁",
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 18.dp),
                size = 46.dp
            ) {
                locked = false
                controlsVisible = true
            }
        } else if (controlsVisible) {
            Column(
                Modifier.fillMaxSize().background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color(0x99000000), Color.Transparent, Color(0xAA000000))
                    )
                ).padding(if (landscape) 22.dp else 10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                if (landscape || portraitFullscreen) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PlayerIconControl(Icons.Outlined.ArrowBack, "返回详情", size = 40.dp) {
                            onExitFullscreen()
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "$title  $episode", color = Color.White, fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(resolution, color = Color(0xFFDDDDDD), fontSize = 11.sp)
                        }
                        PlayerTextControl("${speed}x") {
                            val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                            val next = (speeds.indexOf(speed).coerceAtLeast(0) + 1) % speeds.size
                            speed = speeds[next]
                            player.setPlaybackSpeed(speed)
                        }
                        PlayerIconControl(Icons.Outlined.Lock, "锁定") {
                            locked = true
                            controlsVisible = false
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(formatPlayerTime(position), color = Color.White, fontSize = 15.sp)
                            PlayerProgressBar(
                                position = position,
                                duration = duration,
                                dragging = dragging,
                                onSeekStart = { dragging = true },
                                onSeek = { position = it },
                                onSeekFinished = { player.seekTo(it); dragging = false },
                                modifier = Modifier.weight(1f)
                            )
                            Text(formatPlayerTime(duration), color = Color.White, fontSize = 15.sp)
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                                PlayerIconControl(Icons.Outlined.SkipPrevious, "上一集", enabled = currentEpisodeIndex > 0) {
                                    if (currentEpisodeIndex > 0) onSelectEpisode(currentEpisodeIndex - 1)
                                }
                                PlayerIconControl(
                                    if (player.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    if (player.isPlaying) "暂停" else "播放",
                                    size = 48.dp
                                ) { if (player.isPlaying) player.pause() else player.play() }
                                PlayerIconControl(Icons.Outlined.SkipNext, "下一集", enabled = currentEpisodeIndex in 0 until episodes.lastIndex) {
                                    if (currentEpisodeIndex in 0 until episodes.lastIndex) onSelectEpisode(currentEpisodeIndex + 1)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                                PlayerTextControl("选集") {
                                    if (episodes.isNotEmpty()) {
                                        episodeDialogMounted = true
                                        showEpisodes = true
                                    }
                                }
                                PlayerIconControl(Icons.Outlined.AspectRatio, "画面比例") {
                                    resizeMode = when (resizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> {
                                            ratioHint = "拉伸"
                                            AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        }
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> {
                                            ratioHint = "裁剪填充"
                                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        }
                                        else -> {
                                            ratioHint = "适应画面"
                                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                                        }
                                    }
                                }
                                PlayerIconControl(Icons.Outlined.FullscreenExit, "退出全屏") { onExitFullscreen() }
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PlayerIconControl(Icons.Outlined.ArrowBack, "返回", size = 38.dp, onClick = onBack)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "$title  $episode", color = Color.White, fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Text(resolution, color = Color(0xFFDDDDDD), fontSize = 10.sp)
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        PlayerIconControl(
                            if (player.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            if (player.isPlaying) "暂停" else "播放",
                            size = 36.dp
                        ) { if (player.isPlaying) player.pause() else player.play() }
                        Text(formatPlayerTime(position), color = Color.White, fontSize = 10.sp)
                        PlayerProgressBar(
                            position = position,
                            duration = duration,
                            dragging = dragging,
                            onSeekStart = { dragging = true },
                            onSeek = { position = it },
                            onSeekFinished = { player.seekTo(it); dragging = false },
                            modifier = Modifier.weight(1f)
                        )
                        Text(formatPlayerTime(duration), color = Color.White, fontSize = 10.sp)
                        PlayerIconControl(Icons.Outlined.Fullscreen, "横屏") { onEnterFullscreen() }
                    }
                }
            }
        }
    }

    if (episodeDialogMounted && (landscape || portraitFullscreen)) {
        Dialog(
            onDismissRequest = { showEpisodes = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color(0x77000000))
                    .clickable { showEpisodes = false }
            ) {
                AnimatedVisibility(
                    visible = showEpisodes,
                    enter = (if (portraitFullscreen) {
                        slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = androidx.compose.animation.core.tween(durationMillis = 280)
                        )
                    } else {
                        slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = androidx.compose.animation.core.tween(durationMillis = 280)
                        )
                    }) + fadeIn(animationSpec = androidx.compose.animation.core.tween(durationMillis = 220)),
                    exit = (if (portraitFullscreen) {
                        slideOutVertically(
                            targetOffsetY = { it },
                            animationSpec = androidx.compose.animation.core.tween(durationMillis = 280)
                        )
                    } else {
                        slideOutHorizontally(
                            targetOffsetX = { it },
                            animationSpec = androidx.compose.animation.core.tween(durationMillis = 280)
                        )
                    }) + fadeOut(animationSpec = androidx.compose.animation.core.tween(durationMillis = 220)),
                    modifier = Modifier.align(if (portraitFullscreen) Alignment.BottomCenter else Alignment.CenterEnd)
                ) {
                    Column(
                        Modifier.then(
                            if (portraitFullscreen) {
                                Modifier.fillMaxWidth()
                                    .fillMaxHeight(0.62f)
                                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                            } else {
                                Modifier.fillMaxHeight()
                                    .fillMaxWidth(0.42f)
                                    .widthIn(min = 300.dp, max = 420.dp)
                                    .clip(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp))
                            }
                        )
                            .background(Color(0xFF17191F))
                            .clickable { }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "选择剧集",
                                Modifier.weight(1f),
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            PlayerIconControl(Icons.Outlined.Close, "关闭选集", size = 34.dp) {
                                showEpisodes = false
                            }
                        }
                        if (episodes.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("当前播放源没有提供可选剧集", color = Color(0xFFD2D7E0), fontSize = 14.sp)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(4),
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                itemsIndexed(episodes) { index, item ->
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (index == currentEpisodeIndex) Color(0xFF34445D)
                                                else Color(0xFF292D36)
                                            )
                                            .clickable {
                                                showEpisodes = false
                                                onSelectEpisode(index)
                                            }
                                            .padding(horizontal = 5.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            item.first,
                                            color = if (index == currentEpisodeIndex) Color.White else Color(0xFFD2D7E0),
                                            fontSize = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerIconControl(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) Color.White else Color(0xFF777777),
            modifier = Modifier.size(if (size >= 46.dp) 29.dp else 24.dp)
        )
    }
}

@Composable
private fun PlayerTextControl(label: String, onClick: () -> Unit) {
    Text(
        label,
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 7.dp, vertical = 6.dp),
        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium
    )
}

@Composable
private fun PlayerProgressBar(
    position: Long,
    duration: Long,
    dragging: Boolean,
    onSeekStart: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekFinished: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = duration.coerceAtLeast(1L)
    val fraction = (position.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val latestPosition by rememberUpdatedState(position)
    val blue = Color(0xFF2196F3)
    BoxWithConstraints(
        modifier = modifier.height(26.dp)
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val next = (offset.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    val seekTo = next.times(safeDuration).toLong()
                    onSeek(seekTo)
                    onSeekFinished(seekTo)
                }
            }
            .pointerInput(safeDuration) {
                detectDragGestures(
                    onDragStart = { onSeekStart() },
                    onDragEnd = { onSeekFinished(latestPosition.coerceIn(0L, safeDuration)) },
                    onDragCancel = { onSeekFinished(latestPosition.coerceIn(0L, safeDuration)) }
                ) { change, _ ->
                    val next = (change.position.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    onSeek(next.times(safeDuration).toLong())
                    change.consume()
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            val y = size.height / 2f
            val stroke = 3.dp.toPx()
            drawLine(Color(0xFF777777), Offset(0f, y), Offset(size.width, y), stroke, cap = StrokeCap.Round)
            val activeX = size.width * fraction
            if (activeX > 0f) drawLine(blue, Offset(0f, y), Offset(activeX, y), stroke, cap = StrokeCap.Round)
            drawCircle(blue, radius = (if (dragging) 6.dp else 3.dp).toPx(), center = Offset(activeX, y))
        }
    }
}

private fun formatPlayerTime(value: Long): String {
    val seconds = (value / 1000L).coerceAtLeast(0L)
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    val remain = seconds % 60L
    return if (hours > 0) String.format("%d:%02d:%02d", hours, minutes, remain)
    else String.format("%02d:%02d", minutes, remain)
}
