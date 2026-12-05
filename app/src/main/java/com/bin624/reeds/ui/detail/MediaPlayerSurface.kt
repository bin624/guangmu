package com.bin624.reeds.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.AlertDialog
import androidx.compose.material.Slider
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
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
    buffering: Boolean,
    resolving: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onExitFullscreen: () -> Unit,
    onEnterFullscreen: () -> Unit,
    onSelectEpisode: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var controlsVisible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var showEpisodes by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var resolution by remember { mutableStateOf("等待视频信息") }
    var dragging by remember { mutableStateOf(false) }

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
            resolution = if (videoSize.width > 0 && videoSize.height > 0) "\${videoSize.width} × \${videoSize.height}" else "视频信息加载中"
            delay(500)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (landscape) Modifier.fillMaxHeight() else Modifier.aspectRatio(16f / 9f))
            .background(Color.Black)
            .clickable { if (!locked) controlsVisible = !controlsVisible },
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
        if (buffering || resolving) {
            androidx.compose.material.CircularProgressIndicator(
                modifier = Modifier.size(34.dp), color = Color.White, strokeWidth = 2.5.dp
            )
        }
        if (error != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("播放失败：$error", color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("点击重试", Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xAA222222)).clickable(onClick = onRetry).padding(horizontal = 18.dp, vertical = 8.dp), color = Color.White, fontSize = 12.sp)
            }
        }

        if (locked) {
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 18.dp).clip(RoundedCornerShape(24.dp)).background(Color(0x99000000)).clickable { locked = false; controlsVisible = true }.padding(12.dp)) {
                Text("解锁", color = Color.White, fontSize = 13.sp)
            }
        } else if (controlsVisible) {
            Column(
                Modifier.fillMaxSize().background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color(0x99000000), Color.Transparent, Color(0xAA000000))
                    )
                ).padding(if (landscape) 22.dp else 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("$title  $episode", color = Color.White, fontSize = if (landscape) 17.sp else 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(resolution, color = Color(0xFFDDDDDD), fontSize = 11.sp)
                    }
                    if (landscape) {
                        PlayerTextControl("片头") { player.seekTo((player.currentPosition + 85_000L).coerceAtMost(player.duration.coerceAtLeast(0L))) }
                        PlayerTextControl("片尾") { player.seekTo((player.duration - 90_000L).coerceAtLeast(0L)) }
                        PlayerTextControl("${speed}x") { showSpeed = true }
                        PlayerTextControl("锁定") { locked = true; controlsVisible = false }
                    } else {
                        PlayerTextControl("全屏") { onEnterFullscreen() }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(if (landscape) 12.dp else 5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(formatPlayerTime(position), color = Color.White, fontSize = if (landscape) 16.sp else 12.sp)
                        Slider(
                            value = if (duration > 0L) position.coerceIn(0L, duration).toFloat() else 0f,
                            onValueChange = { dragging = true; position = it.toLong() },
                            onValueChangeFinished = { player.seekTo(position); dragging = false },
                            valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                            modifier = Modifier.weight(1f).height(26.dp)
                        )
                        Text(formatPlayerTime(duration), color = Color.White, fontSize = if (landscape) 16.sp else 12.sp)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(horizontalArrangement = Arrangement.spacedBy(if (landscape) 26.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (landscape) PlayerTextControl("上一集") { if (currentEpisodeIndex > 0) onSelectEpisode(currentEpisodeIndex - 1) }
                            PlayerTextControl(if (player.isPlaying) "暂停" else "播放") { if (player.isPlaying) player.pause() else player.play() }
                            if (landscape) PlayerTextControl("下一集") { if (currentEpisodeIndex in 0 until episodes.lastIndex) onSelectEpisode(currentEpisodeIndex + 1) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(if (landscape) 20.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (landscape) {
                                PlayerTextControl("画面比例") {
                                    resizeMode = when (resizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                }
                                PlayerTextControl("选集") { showEpisodes = true }
                                PlayerTextControl("退出全屏") { onExitFullscreen() }
                            } else {
                                PlayerTextControl("全屏") { onEnterFullscreen() }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEpisodes) {
        AlertDialog(
            onDismissRequest = { showEpisodes = false },
            title = { Text("选择剧集") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(episodes) { index, item ->
                        Text(
                            item.first,
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(if (index == currentEpisodeIndex) Color(0xFFE8EAF5) else Color.Transparent)
                                .clickable { showEpisodes = false; onSelectEpisode(index) }
                                .padding(12.dp),
                            color = Color(0xFF252530), fontSize = 14.sp
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showEpisodes = false }) { Text("关闭") } }
        )
    }
    if (showSpeed) {
        AlertDialog(
            onDismissRequest = { showSpeed = false },
            title = { Text("播放速度") },
            text = {
                Column {
                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { value ->
                        Text(
                            "${value}x",
                            Modifier.fillMaxWidth().clickable {
                                speed = value
                                player.setPlaybackSpeed(value)
                                showSpeed = false
                            }.padding(10.dp),
                            color = if (speed == value) Color(0xFF435C91) else Color.DarkGray
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSpeed = false }) { Text("关闭") } }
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

private fun formatPlayerTime(value: Long): String {
    val seconds = (value / 1000L).coerceAtLeast(0L)
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    val remain = seconds % 60L
    return if (hours > 0) String.format("%d:%02d:%02d", hours, minutes, remain)
    else String.format("%02d:%02d", minutes, remain)
}
