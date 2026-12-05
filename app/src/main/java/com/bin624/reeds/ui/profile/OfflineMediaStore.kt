package com.bin624.reeds.ui.profile

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloaderFactory
import androidx.media3.datasource.cache.SimpleCache
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors

@UnstableApi
object OfflineMediaStore {
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
    @Volatile private var appContext: Context? = null
    @Volatile private var database: StandaloneDatabaseProvider? = null
    @Volatile private var mediaCache: SimpleCache? = null
    @Volatile private var downloadManager: DownloadManager? = null
    private val executor: Executor = Executors.newFixedThreadPool(3)

    @Synchronized
    private fun ensure(context: Context): DownloadManager {
        downloadManager?.let { return it }
        val app = context.applicationContext
        appContext = app
        val db = StandaloneDatabaseProvider(app)
        database = db
        val cacheDir = File(app.filesDir, "offline_media_cache").apply { mkdirs() }
        val cache = SimpleCache(cacheDir, NoOpCacheEvictor(), db)
        mediaCache = cache
        val factory = DownloaderFactory { request ->
            val headers = runCatching { JSONObject(String(request.data, Charsets.UTF_8)) }
                .getOrElse { JSONObject() }
                .let { json -> json.keys().asSequence().associateWith { key -> json.optString(key) } }
                .toMutableMap()
            headers.putIfAbsent("User-Agent", USER_AGENT)
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(20_000)
                .setReadTimeoutMs(45_000)
                .setDefaultRequestProperties(headers)
            val cacheFactory = CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(httpFactory)
            DefaultDownloaderFactory(cacheFactory, executor).createDownloader(request)
        }
        return DownloadManager(app, DefaultDownloadIndex(db), factory).also {
            it.maxParallelDownloads = 2
            it.resumeDownloads()
            downloadManager = it
        }
    }

    fun add(context: Context, id: String, url: String, mimeType: String, headers: Map<String, String>) {
        val payload = JSONObject().apply { headers.forEach { (key, value) -> put(key, value) } }
        val request = DownloadRequest.Builder(id, Uri.parse(url))
            .setMimeType(mimeType)
            .setData(payload.toString().toByteArray(Charsets.UTF_8))
            .build()
        ensure(context).addDownload(request)
    }

    fun resume(context: Context, id: String) {
        ensure(context).setStopReason(id, androidx.media3.exoplayer.offline.Download.STOP_REASON_NONE)
    }

    fun remove(context: Context, id: String) {
        ensure(context).removeDownload(id)
    }

    fun all(context: Context): List<androidx.media3.exoplayer.offline.Download> {
        val index = ensure(context).downloadIndex
        val cursor = index.getDownloads()
        return try {
            buildList {
                while (cursor.moveToNext()) add(cursor.download)
            }
        } finally {
            cursor.close()
        }
    }

    fun playbackDataSourceFactory(context: Context, upstream: DefaultHttpDataSource.Factory): CacheDataSource.Factory {
        val cache = ensure(context).let { mediaCache!! }
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheWriteDataSinkFactory(null)
    }

    fun offlinePlaybackDataSourceFactory(context: Context): CacheDataSource.Factory {
        val cache = ensure(context).let { mediaCache!! }
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(null)
    }
}
