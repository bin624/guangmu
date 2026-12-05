package com.bin624.reeds.data.source

import android.content.Context
import android.util.Base64
import dalvik.system.DexClassLoader
import com.github.catvod.crawler.Spider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Executes user-added TVBox DEX spiders. A subscription is trusted code: its DEX runs
 * inside this app process with the app's permissions, just like a TVBox-compatible client.
 */
internal object TvBoxSpiderRuntime {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    private val loaders = ConcurrentHashMap<String, DexClassLoader>()
    private val spiders = ConcurrentHashMap<String, Spider>()

    private val spiderExecutor = Executors.newCachedThreadPool { task ->
        Thread(task, "guangmu-tvbox-spider").apply { isDaemon = true }
    }

    /**
     * Spider code is synchronous and may ignore coroutine cancellation. Bound the
     * complete load/search/detail/player pipeline so one broken provider cannot pin
     * a search worker forever.
     */
    fun search(context: Context, site: SubscriptionSite, title: String): List<SourcePlaybackLine> {
        if (site.type != 3 || site.jar.isBlank() || !site.api.startsWith("csp_", true)) return emptyList()
        val future = spiderExecutor.submit<List<SourcePlaybackLine>> {
            searchInternal(context, site, title)
        }
        return try {
            future.get(14, TimeUnit.SECONDS)
        } catch (error: TimeoutException) {
            future.cancel(true)
            android.util.Log.w("TvBoxSpider", "Spider search timeout (14s): ${site.name}")
            emptyList()
        } catch (error: Throwable) {
            future.cancel(true)
            android.util.Log.e("TvBoxSpider", "Spider search failed: ${site.name}", error.cause ?: error)
            emptyList()
        }
    }

    private fun searchInternal(context: Context, site: SubscriptionSite, title: String): List<SourcePlaybackLine> {
        val spider = getSpider(context, site) ?: return emptyList()
        val searchJson = spider.searchContent(title, site.quickSearch)
        val list = JSONObject(searchJson.orEmpty()).optJSONArray("list") ?: return emptyList()
        val result = mutableListOf<SourcePlaybackLine>()
        for (i in 0 until minOf(list.length(), 3)) {
            val item = list.optJSONObject(i) ?: continue
            val id = item.optString("vod_id").ifBlank { item.optString("id") }
            if (id.isBlank()) continue
            val detailJson = spider.detailContent(listOf(id))
            val detailList = JSONObject(detailJson.orEmpty()).optJSONArray("list") ?: continue
            val detail = detailList.optJSONObject(0) ?: continue
            val flags = detail.optString("vod_play_from").split("\$\$\$")
            val playlists = detail.optString("vod_play_url").split("\$\$\$")
            for (index in playlists.indices) {
                val flag = flags.getOrNull(index).orEmpty()
                val episodes = playlists[index].split("#").mapNotNull { raw ->
                    val pair = raw.split("\$", limit = 2)
                    if (pair.size != 2) return@mapNotNull null
                    val episodeUrl = pair[1].trim()
                    val playable = resolvePlay(spider, flag, episodeUrl)
                    if (playable.isBlank()) return@mapNotNull null
                    SourceEpisode(pair[0].ifBlank { "播放" }, playable)
                }
                if (episodes.isNotEmpty()) {
                    result += SourcePlaybackLine(site.name + if (flag.isBlank()) "" else " · $flag", episodes, site.headers)
                }
            }
        }
        return result
    }

    private fun getSpider(context: Context, site: SubscriptionSite): Spider? {
        val key = (site.key.ifBlank { site.name + "|" + site.api }) + "|" + site.jar + "|" + site.ext
        spiders[key]?.let { return it }
        synchronized(this) {
            spiders[key]?.let { return it }
            val loader = loadJar(context.applicationContext, site.jar) ?: return null
            return try {
                val className = "com.github.catvod.spider." + site.api.removePrefix("csp_")
                val instance = loader.loadClass(className).getDeclaredConstructor().newInstance() as Spider
                instance.init(context.applicationContext, site.ext)
                spiders[key] = instance
                instance
            } catch (error: Throwable) {
                android.util.Log.e("TvBoxSpider", "Spider init failed: ${site.name}", error)
                null
            }
        }
    }

    private fun loadJar(context: Context, spec: String): DexClassLoader? {
        val parts = spec.split(";md5;", limit = 2)
        val jarUrl = parts[0].removePrefix("img+")
        val expectedMd5 = parts.getOrNull(1).orEmpty().trim()
        val cacheName = md5("$jarUrl|$expectedMd5").ifBlank { "tvbox_spider" }
        loaders[cacheName]?.let { return it }
        synchronized(loaders) {
            loaders[cacheName]?.let { return it }
            return try {
                val jarFile = File(context.filesDir, "tvbox_${cacheName}.jar")
                if (!jarFile.exists() || (expectedMd5.isNotBlank() && md5(jarFile) != expectedMd5.lowercase())) {
                    val request = Request.Builder().url(jarUrl)
                        .header("User-Agent", "okhttp/4.12.0")
                        .header("Accept", "*/*").build()
                    val bytes = client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("Spider 下载失败：HTTP ${response.code}")
                        response.body?.bytes() ?: throw IOException("Spider 文件为空")
                    }
                    val decoded = decodeImageWrappedJar(bytes)
                    if (expectedMd5.isNotBlank() && md5(decoded) != expectedMd5.lowercase()) {
                        throw IOException("Spider JAR MD5 校验失败")
                    }
                    if (jarFile.exists()) jarFile.delete()
                    jarFile.writeBytes(decoded)
                }
                jarFile.setReadOnly()
                val optimized = File(context.codeCacheDir, "tvbox_dex").apply { mkdirs() }
                val classLoader = DexClassLoader(jarFile.absolutePath, optimized.absolutePath, null, context.classLoader)
                runCatching {
                    context.openOrCreateDatabase("tv", Context.MODE_PRIVATE, null).use { db ->
                        db.execSQL("CREATE TABLE IF NOT EXISTS Config(url TEXT, type INTEGER, time INTEGER)")
                    }
                }
                com.github.catvod.Init.set(context)
                runCatching {
                    val init = classLoader.loadClass("com.github.catvod.spider.Init")
                    init.getMethod("init", Context::class.java).invoke(null, context)
                }.onFailure { error ->
                    android.util.Log.w("TvBoxSpider", "Spider global Init unavailable", error)
                }
                loaders[cacheName] = classLoader
                classLoader
            } catch (error: Throwable) {
                android.util.Log.e("TvBoxSpider", "Spider JAR load failed", error)
                null
            }
        }
    }

    private fun decodeImageWrappedJar(bytes: ByteArray): ByteArray {
        val text = String(bytes, Charsets.ISO_8859_1)
        val marker = Regex("[A-Za-z0-9]{8}\\*\\*").find(text) ?: return bytes
        val encoded = text.substring(marker.range.last + 1).trim()
        return try {
            Base64.decode(encoded, Base64.DEFAULT)
        } catch (_: Throwable) {
            throw IOException("伪装图片中的 Spider 数据解码失败")
        }
    }

    private fun resolvePlay(spider: Spider, flag: String, rawUrl: String): String {
        if (rawUrl.startsWith("http", true) && rawUrl.substringBefore("?").let {
                it.endsWith(".m3u8", true) || it.endsWith(".mp4", true) || it.endsWith(".mpd", true)
            }) return rawUrl
        return runCatching {
            val json = JSONObject(spider.playerContent(flag, rawUrl, listOf(flag)).orEmpty())
            json.optString("url").takeIf { it.startsWith("http", true) }.orEmpty()
        }.getOrDefault("")
    }

    private fun md5(value: String): String = md5(value.toByteArray(Charsets.UTF_8))
    private fun md5(file: File): String = md5(file.readBytes())
    private fun md5(bytes: ByteArray): String = MessageDigest.getInstance("MD5").digest(bytes)
        .joinToString("") { "%02x".format(it) }
}
