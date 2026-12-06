package com.bin624.reeds.ui.profile

import com.bin624.reeds.R
import android.graphics.BitmapFactory

import android.content.Context
import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog

private val DownloadsPageBg = Color(0xFFF1EFF4)
private val DownloadsInk = Color(0xFF26364A)
private val DownloadsMuted = Color(0xFF8998AA)

data class MediaDownloadTask(
    val id: String,
    val title: String,
    val url: String,
    val status: String,
    val downloaded: Long = 0L,
    val total: Long = 0L,
    val speed: Long = 0L,
    val savedUri: String = "",
    val error: String = "",
    val headers: Map<String, String> = emptyMap(),
    val isSegmented: Boolean = false,
    val mimeType: String = ""
)

@OptIn(UnstableApi::class)
private object DownloadCenter {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val mutableTasks = MutableStateFlow<List<MediaDownloadTask>>(emptyList())
    val tasks: StateFlow<List<MediaDownloadTask>> = mutableTasks
    private val running = mutableSetOf<String>()
    private val segmentedSpeedSamples = mutableMapOf<String, Pair<Long, Long>>()

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences("media_downloads", Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (mutableTasks.value.isNotEmpty()) return
        val raw = preferences(context).getString("tasks", "[]") ?: "[]"
        val loaded = runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                MediaDownloadTask(
                    id = item.optString("id"), title = item.optString("title"),
                    url = item.optString("url"),
                    status = if (item.optString("status") == "下载中") "等待恢复" else item.optString("status"),
                    downloaded = item.optLong("downloaded"), total = item.optLong("total"),
                    savedUri = item.optString("savedUri"), error = item.optString("error"),
                    headers = item.optJSONObject("headers")?.let { obj -> obj.keys().asSequence().associateWith { key -> obj.optString(key) } } ?: emptyMap(),
                    isSegmented = item.optBoolean("isSegmented"),
                    mimeType = item.optString("mimeType")
                )
            }
        }.getOrDefault(emptyList())
        mutableTasks.value = loaded
        if (loaded.any { it.status == "等待恢复" }) persist(context)
    }

    private fun persist(context: Context) {
        val array = JSONArray()
        mutableTasks.value.forEach { task ->
            array.put(JSONObject().apply {
                put("id", task.id); put("title", task.title); put("url", task.url)
                put("status", task.status); put("downloaded", task.downloaded)
                put("total", task.total); put("savedUri", task.savedUri); put("error", task.error)
                put("headers", JSONObject().apply { task.headers.forEach { (key, value) -> put(key, value) } })
                put("isSegmented", task.isSegmented); put("mimeType", task.mimeType)
            })
        }
        preferences(context).edit().putString("tasks", array.toString()).apply()
    }

    private fun update(context: Context, id: String, transform: (MediaDownloadTask) -> MediaDownloadTask) {
        val current = mutableTasks.value
        val existing = current.firstOrNull { it.id == id } ?: return
        val changed = transform(existing)
        if (changed != existing) {
            mutableTasks.value = current.map { if (it.id == id) changed else it }
            persist(context)
        }
    }

    fun setDirectory(context: Context, uri: Uri) {
        preferences(context).edit().putString("directory_uri", uri.toString()).apply()
    }

    fun directory(context: Context): String =
        preferences(context).getString("directory_uri", "").orEmpty()

    fun start(context: Context, title: String, url: String, headers: Map<String, String> = emptyMap()): String {
        load(context)
        val path = Uri.parse(url).path.orEmpty().lowercase()
        val adaptiveMime = when {
            path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
            path.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            else -> ""
        }
        val id = UUID.randomUUID().toString()
        val task = MediaDownloadTask(id, title.ifBlank { "未命名影片" }, url, "等待下载",
            headers = headers, isSegmented = adaptiveMime.isNotBlank(), mimeType = adaptiveMime)
        mutableTasks.value = listOf(task) + mutableTasks.value
        persist(context)
        DownloadNotificationService.start(context)
        if (task.isSegmented) {
            runCatching { OfflineMediaStore.add(context, id, url, adaptiveMime, headers) }
                .onFailure { error -> update(context, id) { it.copy(status = "下载失败", error = error.message ?: "无法创建离线下载任务") } }
        } else runTask(context.applicationContext, id)
        return id
    }

    fun resume(context: Context, id: String) {
        DownloadNotificationService.start(context)
        val task = mutableTasks.value.firstOrNull { it.id == id } ?: return
        if (task.isSegmented) {
            runCatching { OfflineMediaStore.resume(context, id) }
                .onFailure { error -> update(context, id) { it.copy(status = "下载失败", error = error.message ?: "恢复下载失败") } }
        } else runTask(context.applicationContext, id)
    }

    fun refreshSegmented(context: Context) {
        val segmented = mutableTasks.value.filter { it.isSegmented }
        if (segmented.isEmpty()) return
        val downloads = runCatching { OfflineMediaStore.all(context).associateBy { it.request.id } }.getOrNull() ?: return
        segmented.forEach { task ->
            val download = downloads[task.id] ?: return@forEach
            val status = when (download.state) {
                Download.STATE_QUEUED -> "等待下载"
                Download.STATE_STOPPED -> "等待恢复"
                Download.STATE_DOWNLOADING -> "下载中"
                Download.STATE_COMPLETED -> "已完成"
                Download.STATE_FAILED -> "下载失败"
                Download.STATE_REMOVING -> "正在移除"
                Download.STATE_RESTARTING -> "等待下载"
                else -> task.status
            }
            val percent = download.percentDownloaded.takeIf { it >= 0f } ?: 0f
            val bytes = download.bytesDownloaded
            val now = System.currentTimeMillis()
            val previous = synchronized(segmentedSpeedSamples) { segmentedSpeedSamples.put(task.id, bytes to now) }
            val speed = if (status == "下载中" && previous != null && now > previous.second && bytes >= previous.first) {
                ((bytes - previous.first) * 1000L / (now - previous.second)).coerceAtLeast(0L)
            } else 0L
            val total = download.contentLength.takeIf { it > 0L }
                ?: if (percent > 0f) (bytes * 100f / percent).toLong() else if (status == "已完成") bytes else 0L
            update(context, task.id) {
                it.copy(status = status, downloaded = bytes, total = total, speed = speed,
                    error = if (download.state == Download.STATE_FAILED) "分段下载失败（错误码 ${download.failureReason}），可重试" else "")
            }
            if (status != "下载中") synchronized(segmentedSpeedSamples) { segmentedSpeedSamples.remove(task.id) }
        }
    }

    private fun runTask(context: Context, id: String) {
        synchronized(running) {
            if (!running.add(id)) return
        }
        scope.launch {
            try {
                val task = mutableTasks.value.firstOrNull { it.id == id } ?: return@launch
                val path = Uri.parse(task.url).path.orEmpty().lowercase()
                update(context, id) { it.copy(status = "下载中", error = "", speed = 0L) }
                val request = Request.Builder().url(task.url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
                    .header("Accept", "*/*")
                    .apply { task.headers.forEach { (key, value) -> header(key, value) } }
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body ?: throw IOException("下载内容为空")
                    val total = body.contentLength().coerceAtLeast(0L)
                    val fileName = safeFileName(task.title) + fileExtension(task.url, response.header("Content-Type"))
                    val tree = directory(context)
                    val mimeType = response.header("Content-Type")?.substringBefore(";") ?: "video/mp4"
                    var mediaStoreUri: Uri? = null
                    val outputUri = if (tree.isNotBlank()) {
                        val treeUri = Uri.parse(tree)
                        val documentId = DocumentsContract.getTreeDocumentId(treeUri)
                        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
                        DocumentsContract.createDocument(context.contentResolver, parent, mimeType, fileName)
                            ?: throw IOException("无法在所选目录创建文件")
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/GM")
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                        (context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            ?: throw IOException("无法在 Download/GM 创建文件")).also { mediaStoreUri = it }
                    } else null
                    val output = if (outputUri != null) {
                        context.contentResolver.openOutputStream(outputUri, "w") ?: throw IOException("无法写入目标文件")
                    } else {
                        @Suppress("DEPRECATION")
                        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "GM").apply { mkdirs() }
                        File(folder, fileName).outputStream()
                    }
                    var downloaded = 0L
                    var lastBytes = 0L
                    var lastTime = System.currentTimeMillis()
                    try {
                        output.use { sink ->
                            body.byteStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    sink.write(buffer, 0, count)
                                    downloaded += count
                                    val now = System.currentTimeMillis()
                                    if (now - lastTime >= 500L) {
                                        val speed = ((downloaded - lastBytes) * 1000L / (now - lastTime).coerceAtLeast(1L))
                                        update(context, id) { it.copy(downloaded = downloaded, total = total, speed = speed) }
                                        lastBytes = downloaded
                                        lastTime = now
                                    }
                                }
                            }
                        }
                    } catch (error: Throwable) {
                        runCatching { outputUri?.let { context.contentResolver.delete(it, null, null) } }
                        throw error
                    }
                    mediaStoreUri?.let { uri ->
                        val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                        context.contentResolver.update(uri, values, null, null)
                    }
                    update(context, id) { it.copy(status = "已完成", downloaded = downloaded, total = if (total > 0) total else downloaded, speed = 0L, savedUri = outputUri?.toString().orEmpty()) }
                }
            } catch (error: Throwable) {
                update(context, id) { it.copy(status = "下载失败", speed = 0L, error = error.message ?: "网络或存储错误") }
            } finally {
                synchronized(running) { running.remove(id) }
            }
        }
    }

    fun remove(context: Context, id: String) {
        mutableTasks.value.firstOrNull { it.id == id }?.takeIf { it.isSegmented }?.let {
            runCatching { OfflineMediaStore.remove(context, id) }
        }
        mutableTasks.value = mutableTasks.value.filterNot { it.id == id }
        persist(context)
    }

    private fun safeFileName(value: String): String =
        value.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().take(70).ifBlank { "video" }

    private fun fileExtension(url: String, contentType: String?): String {
        val ext = Uri.parse(url).lastPathSegment?.substringAfterLast('.', "")?.takeIf { it.matches(Regex("[A-Za-z0-9]{2,5}")) }
        if (ext != null) return ".$ext"
        return when (contentType?.substringBefore(";")?.lowercase()) {
            "video/mp4" -> ".mp4"
            "video/webm" -> ".webm"
            "video/x-matroska" -> ".mkv"
            else -> ".mp4"
        }
    }
}


class DownloadNotificationService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val notificationId = 5101
    private val channelId = "media_download_progress"
    private val notificationLargeIcon by lazy { BitmapFactory.decodeResource(resources, R.drawable.ic_launcher_foreground) }
    private val refresh = object : Runnable {
        override fun run() {
            DownloadCenter.refreshSegmented(this@DownloadNotificationService)
            val tasks = DownloadCenter.tasks.value
            val active = tasks.filter { it.status == "等待下载" || it.status == "下载中" || it.status == "等待恢复" }
            val task = active.firstOrNull()
            val completed = tasks.firstOrNull { it.status == "已完成" }
            val text = when {
                task == null && completed != null -> "下载完成"
                task == null -> "当前没有进行中的下载"
                else -> buildString {
                    append(if (task.status == "等待恢复") "等待恢复" else "下载中")
                    if (task.total > 0L) append(" · ${(task.downloaded * 100L / task.total).toInt().coerceIn(0, 100)}%")
                    append(" · ${formatDownloadSpeed(task.speed)}")
                    if (active.size > 1) append(" · 另有 ${active.size - 1} 个任务")
                }
            }
            val notification = NotificationCompat.Builder(this@DownloadNotificationService, channelId)
                .setSmallIcon(R.drawable.ic_stat_notification)
                .setLargeIcon(notificationLargeIcon)
                .setContentTitle(task?.title ?: completed?.title ?: "光幕下载")
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(task != null)
                .setProgress(
                    task?.total?.takeIf { it > 0L }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0,
                    task?.downloaded?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0,
                    task != null && task.total <= 0L
                )
                .build()
            getSystemService(NotificationManager::class.java).notify(notificationId, notification)
            if (active.isEmpty()) {
                stopForeground(STOP_FOREGROUND_DETACH)
                stopSelf()
            } else handler.postDelayed(this, 1000L)
        }
    }
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channelId, "下载进度", NotificationManager.IMPORTANCE_LOW).apply {
                description = "显示下载进度和实时网速"
                setShowBadge(false)
            }
        )
        val initial = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_notification)
                .setLargeIcon(notificationLargeIcon)
            .setContentTitle("光幕下载").setContentText("正在准备下载任务")
            .setOngoing(true).setOnlyAlertOnce(true).build()
        startForeground(notificationId, initial)
        handler.post(refresh)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, DownloadNotificationService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                else context.startService(intent)
            }
        }
    }
}

fun startMediaDownload(context: Context, title: String, url: String, headers: Map<String, String> = emptyMap()): String =
    DownloadCenter.start(context, title, url, headers)

@Composable
@OptIn(UnstableApi::class)
fun DownloadsDestinationScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tasks by DownloadCenter.tasks.collectAsState()
    var selectedDirectory by remember { mutableStateOf(DownloadCenter.directory(context)) }
    var offlinePlaybackTask by remember { mutableStateOf<MediaDownloadTask?>(null) }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                DownloadCenter.setDirectory(context, uri)
                selectedDirectory = uri.toString()
            }
        }
    }
    LaunchedEffect(Unit) {
        DownloadCenter.load(context)
        while (true) {
            DownloadCenter.refreshSegmented(context)
            kotlinx.coroutines.delay(1000)
        }
    }
    Column(modifier.fillMaxSize().background(DownloadsPageBg)
        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("下载位置（HLS / DASH 保存在光幕离线缓存）", color = DownloadsInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    selectedDirectory.ifBlank { "Download/GM（默认）" },
                    color = DownloadsMuted, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Text("更改", Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFFEAF1FA))
                .clickable { folderLauncher.launch(null) }.padding(horizontal = 15.dp, vertical = 9.dp),
                color = Color(0xFF347FD1), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        if (tasks.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(top = 90.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("还没有下载内容", color = DownloadsInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("在影视详情页选择可下载的直链后，点按下载按钮", color = DownloadsMuted, fontSize = 11.sp)
                Text("选择下载目录", Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFFEAF1FA)).clickable { folderLauncher.launch(null) }.padding(horizontal = 16.dp, vertical = 9.dp), color = Color(0xFF347FD1), fontSize = 12.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(tasks, key = { it.id }) { task ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(task.title, color = DownloadsInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(task.status, color = if (task.status == "下载失败") Color(0xFFB36E77) else Color(0xFF347FD1), fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            if (task.status == "下载中" && task.total > 0) Text("${(task.downloaded * 100 / task.total).coerceIn(0, 100)}%", color = DownloadsInk, fontSize = 11.sp)
                            if (task.status == "下载中") Text("  ${formatDownloadSpeed(task.speed)}", color = DownloadsMuted, fontSize = 10.sp)
                        }
                        if (task.status == "下载中" || task.status == "已完成") {
                            LinearProgressIndicator(
                                progress = if (task.total > 0) (task.downloaded.toFloat() / task.total).coerceIn(0f, 1f) else 0f,
                                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(8.dp)),
                                color = Color(0xFF347FD1), backgroundColor = Color(0xFFE8EDF4)
                            )
                        }
                        if (task.error.isNotBlank()) Text(task.error, color = Color(0xFFB36E77), fontSize = 10.sp)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            if (task.isSegmented && task.status == "已完成") {
                                Text("离线观看", Modifier.clickable { offlinePlaybackTask = task }.padding(horizontal = 10.dp, vertical = 5.dp),
                                    color = Color(0xFF347FD1), fontSize = 11.sp)
                            }
                            if (task.status == "下载失败" || task.status == "等待恢复") {
                                Text("重试", Modifier.clickable { DownloadCenter.resume(context, task.id) }.padding(horizontal = 10.dp, vertical = 5.dp), color = Color(0xFF347FD1), fontSize = 11.sp)
                            }
                            Text("移除", Modifier.clickable { DownloadCenter.remove(context, task.id) }.padding(horizontal = 10.dp, vertical = 5.dp), color = DownloadsMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        offlinePlaybackTask?.let { task ->
            val player = remember(task.id) {
                ExoPlayer.Builder(context)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(OfflineMediaStore.offlinePlaybackDataSourceFactory(context)))
                    .build()
            }
            DisposableEffect(player) {
                onDispose { player.release() }
            }
            LaunchedEffect(player, task.id) {
                val item = MediaItem.Builder().setUri(task.url).setMimeType(task.mimeType).build()
                player.setMediaItem(item)
                player.prepare()
                player.playWhenReady = true
            }
            Dialog(onDismissRequest = { offlinePlaybackTask = null }) {
                Column(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
                    AndroidView(
                        factory = { viewContext -> PlayerView(viewContext).apply { this.player = player; useController = true } },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

private fun formatDownloadSpeed(bytesPerSecond: Long): String =
    if (bytesPerSecond >= 1024 * 1024) String.format(java.util.Locale.getDefault(), "%.1f MB/s", bytesPerSecond / (1024f * 1024f))
    else String.format(java.util.Locale.getDefault(), "%.0f KB/s", bytesPerSecond / 1024f)
