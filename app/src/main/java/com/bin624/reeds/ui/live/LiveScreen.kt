package com.bin624.reeds.ui.live

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.bin624.reeds.ui.profile.AppThemeDark
import com.bin624.reeds.ui.profile.AppThemeAccent
import com.bin624.reeds.ui.profile.AppThemePageBackground
import com.bin624.reeds.ui.profile.AppThemeCardSurface
import com.bin624.reeds.ui.profile.AppThemeTextColor
import com.bin624.reeds.ui.profile.AppThemeMutedColor
import com.bin624.reeds.ui.profile.AppThemeAccentContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

private data class LiveSource(val id: Long, val name: String, val address: String)
private data class LiveChannel(val id: String, val name: String, val category: String, val url: String)
private data class PlaylistResult(val channels: List<LiveChannel>, val error: String? = null)

private val playlistHttpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(25, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

private tailrec fun Context.findLiveActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findLiveActivity()
    else -> null
}

@Composable
fun LiveScreen(modifier: Modifier = Modifier, isActive: Boolean = true, onFullscreenChange: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var appForeground by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val activity = remember(context) { context.findLiveActivity() }
    val preferences = remember(context) {
        context.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
    }
    var sources by remember { mutableStateOf(readLiveSources(preferences)) }
    var selectedSourceId by rememberSaveable { mutableStateOf("") }
    var channels by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var selectedChannel by remember { mutableStateOf<LiveChannel?>(null) }
    var selectedCategory by rememberSaveable { mutableStateOf("全部") }
    var loading by remember { mutableStateOf(false) }
    var sourceError by remember { mutableStateOf<String?>(null) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var playerIsPlaying by remember { mutableStateOf(false) }

    val selectedSource = sources.firstOrNull { it.id.toString() == selectedSourceId } ?: sources.firstOrNull()
    val categories = listOf("全部") + channels.map { it.category }.filter { it.isNotBlank() }.distinct()
    val visibleChannels = if (selectedCategory == "全部") channels else channels.filter { it.category == selectedCategory }

    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "items") sources = readLiveSources(preferences)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    LaunchedEffect(sources) {
        if (sources.none { it.id.toString() == selectedSourceId }) {
            selectedSourceId = sources.firstOrNull()?.id?.toString().orEmpty()
        }
    }

    LaunchedEffect(selectedSource?.id, selectedSource?.address) {
        val source = selectedSource
        channels = emptyList()
        selectedChannel = null
        selectedCategory = "全部"
        playbackError = null
        sourceError = null
        if (source == null) {
            loading = false
        } else {
            loading = true
            val result = withContext(Dispatchers.IO) { fetchPlaylist(source.address) }
            channels = result.channels
            sourceError = result.error
            loading = false
            selectedChannel = result.channels.firstOrNull()
        }
    }

    val player = remember { ExoPlayer.Builder(context).build() }

    BackHandler(enabled = fullscreen) { fullscreen = false }

    LaunchedEffect(fullscreen) {
        activity?.requestedOrientation = if (fullscreen) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onFullscreenChange(fullscreen)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> appForeground = true
                Lifecycle.Event.ON_STOP -> appForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            onFullscreenChange(false)
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playbackError = error.localizedMessage ?: error.errorCodeName
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playerIsPlaying = isPlaying
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(selectedChannel?.url, isActive, appForeground) {
        val channel = selectedChannel
        if (!isActive || !appForeground || channel == null) {
            player.playWhenReady = false
            player.stop()
            if (channel == null) player.clearMediaItems()
        } else {
            playbackError = null
            player.setMediaItem(MediaItem.fromUri(Uri.parse(channel.url)))
            player.prepare()
            player.playWhenReady = true
        }
    }

    if (fullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext -> PlayerView(viewContext).apply {
                    this.player = player
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                } },
                update = { it.player = player }
            )
            IconButton(onClick = { fullscreen = false }, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(42.dp)) {
                Icon(Icons.Default.FullscreenExit, contentDescription = "退出横屏", tint = Color.White)
            }
            IconButton(onClick = { player.playWhenReady = !player.playWhenReady }, modifier = Modifier.align(Alignment.Center).size(54.dp).clip(RoundedCornerShape(27.dp)).background(Color.Black.copy(alpha = 0.48f))) {
                Icon(if (playerIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "播放控制", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().background(AppThemePageBackground),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 145.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {

        item {
            if (selectedChannel == null) {
                Box(Modifier.fillMaxWidth().height(205.dp).clip(RoundedCornerShape(22.dp))
                    .background(AppThemeCardSurface), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (loading) {
                            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp, color = Color.White)
                            Spacer(Modifier.height(10.dp))
                            Text("正在读取直播频道", color = Color.White, fontSize = 12.sp)
                        } else {
                            Text(if (sources.isEmpty()) "尚未添加直播源" else "暂无可用频道",
                                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(7.dp))
                            Text(
                                if (sources.isEmpty()) "前往「我的 - 配置管理 - 直播源」添加地址"
                                else sourceError ?: "检查直播源格式或网络连接",
                                color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp
                            )
                        }
                    }
                }
            } else {
                Box(Modifier.fillMaxWidth().height(205.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                this.player = player
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                        },
                        update = { it.player = player }
                    )
                    IconButton(onClick = { fullscreen = true }, modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(40.dp)) {
                        Icon(Icons.Default.Fullscreen, contentDescription = "切换横屏", tint = Color.White)
                    }
                    IconButton(onClick = { player.playWhenReady = !player.playWhenReady }, modifier = Modifier.align(Alignment.Center).size(48.dp).clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.45f))) {
                        Icon(if (playerIsPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "播放控制", tint = Color.White, modifier = Modifier.size(27.dp))
                    }
                }
            }
        }
        if (playbackError != null) {
            item {
                Text("播放失败：$playbackError。可尝试同一频道的其他线路。",
                    color = Color(0xFFB46D76), fontSize = 11.sp)
            }
        }
        if (sources.isNotEmpty()) {
            item {
                Text("直播源", color = AppThemeTextColor, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sources.forEach { source ->
                        val active = source.id == selectedSource?.id
                        Text(source.name, color = if (active) Color.White else AppThemeMutedColor,
                            fontSize = 11.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp))
                                .background(if (active) AppThemeAccent.value else AppThemeCardSurface)
                                .clickable { selectedSourceId = source.id.toString() }
                                .padding(horizontal = 13.dp, vertical = 8.dp))
                    }
                }
            }
        }
        if (channels.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    categories.forEach { category ->
                        val active = category == selectedCategory
                        Text(category, color = if (active) Color.White else AppThemeMutedColor, fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(17.dp))
                                .background(if (active) AppThemeAccent.value else AppThemeCardSurface.copy(alpha = 0.96f))
                                .clickable { selectedCategory = category }
                                .padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("频道列表", color = AppThemeTextColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(7.dp))
                    Text("${visibleChannels.size} 个频道", color = AppThemeMutedColor, fontSize = 10.sp)
                }
            }
            items(visibleChannels, key = { it.id }) { channel ->
                val active = selectedChannel?.id == channel.id
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                    .background(if (active) AppThemeAccentContainer else AppThemeCardSurface)
                    .border(1.dp, if (active) AppThemeAccent.value.copy(alpha = 0.45f) else AppThemeCardSurface, RoundedCornerShape(15.dp))
                    .clickable { selectedChannel = channel }.padding(horizontal = 13.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(AppThemeAccentContainer),
                        contentAlignment = Alignment.Center) {
                        Text(channel.name.take(3), color = AppThemeAccent.value, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(channel.name, color = Color(0xFF302D35), fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(3.dp))
                        Text(channel.category, color = AppThemeMutedColor, fontSize = 10.sp)
                    }
                    Text(if (active) "正在播放" else "播放",
                        color = if (active) AppThemeAccent.value else AppThemeMutedColor,
                        fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        } else if (selectedSource != null && !loading && sourceError != null) {
            item { Text(sourceError.orEmpty(), color = Color(0xFFB46D76), fontSize = 11.sp) }
        }
        item {
            Text("播放效果取决于直播源有效性、网络环境和频道授权状态。",
                Modifier.fillMaxWidth().padding(top = 2.dp), color = AppThemeMutedColor, fontSize = 10.sp)
        }
    }
}

private fun readLiveSources(preferences: SharedPreferences): List<LiveSource> {
    val raw = preferences.getString("items", "[]") ?: "[]"
    return runCatching {
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                if (item.optString("type") == "直播源") {
                    val address = item.optString("address").trim()
                    if (address.isNotEmpty()) {
                        add(LiveSource(item.optLong("id", i.toLong()),
                            item.optString("name").ifBlank { "直播源 ${i + 1}" }, address))
                    }
                }
            }
        }
    }.getOrDefault(emptyList())
}

private fun fetchPlaylist(address: String): PlaylistResult {
    return runCatching {
        val request = Request.Builder().url(address)
            .header("User-Agent", "GuangMu/1.0 Android")
            .header("Accept", "*/*")
            .build()
        playlistHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                PlaylistResult(emptyList(), "读取直播源失败：HTTP ${response.code}")
            } else {
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    PlaylistResult(emptyList(), "直播源内容为空")
                } else {
                    val parsed = parsePlaylist(body)
                    if (parsed.isEmpty()) {
                        PlaylistResult(emptyList(), "没有识别到频道，请检查是否为 M3U 或 TXT 频道列表")
                    } else {
                        PlaylistResult(parsed)
                    }
                }
            }
        }
    }.getOrElse {
        PlaylistResult(emptyList(), "读取失败：${it.message ?: "网络错误"}")
    }
}

private fun parsePlaylist(content: String): List<LiveChannel> =
    if (content.contains("#EXTINF", ignoreCase = true)) parseM3u(content) else parseTextPlaylist(content)

private fun parseM3u(content: String): List<LiveChannel> {
    val channels = mutableListOf<LiveChannel>()
    var pendingName: String? = null
    var pendingGroup = "未分类"
    content.lineSequence().forEach { raw ->
        val line = raw.trim()
        when {
            line.startsWith("#EXTINF", ignoreCase = true) -> {
                val separator = line.lastIndexOf(',')
                pendingName = if (separator >= 0) line.substring(separator + 1).trim().ifBlank { null }
                    else Regex("""tvg-name=["']([^"']+)["']""").find(line)?.groupValues?.getOrNull(1)
                pendingGroup = Regex("""group-title=["']([^"']+)["']""")
                    .find(line)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { "未分类" }
            }
            line.isNotBlank() && !line.startsWith("#") -> {
                if (pendingName != null && isStreamUrl(line)) {
                    channels.add(LiveChannel(line.hashCode().toString(), pendingName.orEmpty(), pendingGroup, line))
                    pendingName = null
                } else if (pendingName == null) {
                    parseTextEntry(line, pendingGroup)?.let { channels.add(it) }
                }
            }
        }
    }
    return channels.distinctBy { it.url }.take(3000)
}

private fun parseTextPlaylist(content: String): List<LiveChannel> {
    val channels = mutableListOf<LiveChannel>()
    var currentGroup = "未分类"
    content.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.isBlank() || (line.startsWith("#") && !line.contains("#genre#"))) return@forEach
        val genre = line.split(',', limit = 2)
        if (genre.size == 2 && genre[1].trim().equals("#genre#", ignoreCase = true)) {
            currentGroup = genre[0].trim().ifBlank { "未分类" }
            return@forEach
        }
        parseTextEntry(line, currentGroup)?.let { channels.add(it) }
    }
    return channels.distinctBy { it.url }.take(3000)
}

private fun parseTextEntry(line: String, category: String): LiveChannel? {
    val comma = line.split(',', limit = 2)
    val pair = if (comma.size == 2) comma else {
        val pipe = line.split('|', limit = 2)
        if (pipe.size == 2) pipe else Regex("""^(.+?)\s+(https?://\S+|rtsp://\S+)$""", RegexOption.IGNORE_CASE)
            .find(line)?.let { listOf(it.groupValues[1], it.groupValues[2]) } ?: return null
    }
    val first = pair[0].trim()
    val second = pair[1].trim()
    val url = if (isStreamUrl(first)) first else second
    val name = if (isStreamUrl(first)) second else first
    if (name.isBlank() || !isStreamUrl(url)) return null
    return LiveChannel(url.hashCode().toString(), name, category, url)
}

private fun isStreamUrl(value: String): Boolean {
    val lower = value.lowercase()
    return lower.startsWith("http://") || lower.startsWith("https://") ||
        lower.startsWith("rtsp://") || lower.startsWith("rtmp://")
}
