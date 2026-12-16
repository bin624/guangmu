package com.bin624.reeds.ui.detail

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.material.AlertDialog
import androidx.compose.material.TextButton
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.runtime.*
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bin624.reeds.data.source.SubscriptionLookupResult
import com.bin624.reeds.data.source.SubscriptionSourceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import android.widget.Toast
import com.bin624.reeds.ui.profile.startMediaDownload
import com.bin624.reeds.ui.profile.OfflineMediaStore
import com.bin624.reeds.ui.profile.AppThemePageBackground
import com.bin624.reeds.ui.profile.AppThemeCardSurface
import com.bin624.reeds.ui.profile.AppThemeAccent
import com.bin624.reeds.ui.profile.AppThemeTextColor
import com.bin624.reeds.ui.profile.AppThemeMutedColor
import com.bin624.reeds.ui.profile.AppThemeFieldSurface
import com.bin624.reeds.ui.profile.AppThemeOutline
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class MediaDetailTarget(
    val mediaType: String,
    val id: String,
    val title: String = "",
    val posterUrl: String? = null,
    val resourceName: String = "",
    val sourceSiteName: String = "",
    val sourceVodId: String = "",
    val sourceMediaType: String = ""
)

private data class DetailCast(val name: String, val role: String, val profileUrl: String?)
private data class SimilarMedia(
    val id: String,
    val mediaType: String,
    val title: String,
    val posterUrl: String?,
    val year: String
)
private data class MediaDetailData(
    val title: String,
    val overview: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val year: String,
    val genres: List<String>,
    val rating: String,
    val runtime: String,
    val cast: List<DetailCast>,
    val gallery: List<String>,
    val similar: List<SimilarMedia>
)


private fun findResumeEpisodeIndex(
    episodes: List<com.bin624.reeds.data.source.SourceEpisode>,
    savedEpisode: String,
    savedUrl: String
): Int {
    if (episodes.isEmpty()) return -1
    if (savedUrl.isNotBlank()) episodes.indexOfFirst { it.url == savedUrl }.takeIf { it >= 0 }?.let { return it }
    val wanted = savedEpisode.trim().lowercase()
    if (wanted.isBlank()) return 0
    episodes.indexOfFirst { it.name.trim().lowercase() == wanted }.takeIf { it >= 0 }?.let { return it }
    episodes.indexOfFirst {
        val candidate = it.name.trim().lowercase()
        candidate.contains(wanted) || wanted.contains(candidate)
    }.takeIf { it >= 0 }?.let { return it }
    val numberPattern = Regex("(?:第\\s*)?(\\d{1,4})\\s*(?:集|期|话|回)|(?:EP|E)\\s*0*(\\d{1,4})", RegexOption.IGNORE_CASE)
    val wantedNumber = numberPattern.find(wanted)?.let { it.groupValues.drop(1).firstOrNull(String::isNotBlank) }
    if (wantedNumber != null) {
        episodes.indexOfFirst { episode ->
            numberPattern.find(episode.name.lowercase())?.let { it.groupValues.drop(1).firstOrNull(String::isNotBlank) } == wantedNumber
        }.takeIf { it >= 0 }?.let { return it }
    }
    return if (savedEpisode.isBlank() && savedUrl.isBlank()) 0 else -1
}

private fun orderedEpisodesForPlayback(
    episodes: List<com.bin624.reeds.data.source.SourceEpisode>,
    isVariety: Boolean
): List<com.bin624.reeds.data.source.SourceEpisode> {
    val deduplicated = episodes.distinctBy { episode ->
        val urlKey = episode.url.trim().substringBefore("#").trimEnd('/').lowercase()
        val key = if (isVariety) varietyEpisodeSortKey(episode.name) ?: episodeNumberSortKey(episode.name)
            else episodeNumberSortKey(episode.name) ?: varietyEpisodeSortKey(episode.name)
        when {
            key != null -> "episode:$key"
            urlKey.isNotBlank() -> "url:$urlKey"
            else -> "name:${episode.name.trim().lowercase()}"
        }
    }
    val indexed = deduplicated.mapIndexed { index, episode ->
        val key = if (isVariety) varietyEpisodeSortKey(episode.name) ?: episodeNumberSortKey(episode.name)
            else episodeNumberSortKey(episode.name) ?: varietyEpisodeSortKey(episode.name)
        Triple(episode, key, index)
    }
    return if (indexed.count { it.second != null } >= 2) {
        indexed.sortedWith(compareBy<Triple<com.bin624.reeds.data.source.SourceEpisode, Long?, Int>>(
            { it.second ?: Long.MAX_VALUE }, { it.third }
        )).map { it.first }
    } else deduplicated
}

private suspend fun resolveSharePlaybackUrl(
    pageUrl: String,
    headers: Map<String, String>,
    depth: Int = 0
): String = withContext(Dispatchers.IO) {
    val parsed = pageUrl.toHttpUrlOrNull() ?: throw IOException("播放地址格式无效")
    val requestHeaders = headers.toMutableMap().apply {
        putIfAbsent("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
        putIfAbsent("Referer", parsed.scheme + "://" + parsed.host + "/")
        putIfAbsent("Accept", "text/html,application/xhtml+xml,application/json,*/*")
    }
    val http = OkHttpClient.Builder().followRedirects(true).followSslRedirects(true)
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS).build()
    val request = Request.Builder().url(parsed).apply { requestHeaders.forEach { (key, value) -> header(key, value) } }.get().build()
    http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw IOException("分享页请求失败：HTTP ${response.code}")
        val body = response.body?.string().orEmpty()
        if (body.isBlank()) throw IOException("分享页内容为空")
        val html = body.replace("&amp;", "&").replace("\\/", "/").replace("\\u0026", "&")
            .replace("&#x3D;", "=").replace("&quot;", "\"")
        val patterns = listOf(
            Regex("""(?is)<video[^>]+src\s*=\s*["']([^"']+)["']"""),
            Regex("""(?is)<source[^>]+src\s*=\s*["']([^"']+)["']"""),
            Regex("""(?is)<meta[^>]+(?:property|name)=["']og:video(?::url)?["'][^>]+content=["']([^"']+)["']"""),
            Regex("""(?is)["'](?:url|file|src|playUrl|play_url)["']\s*:\s*["']([^"']+)["']"""),
            Regex("""(?is)(?:url|file|src)\s*[:=]\s*["']([^"']+)["']""")
        )
        val candidates = patterns.flatMap { regex -> regex.findAll(html).map { it.groupValues[1] }.toList() }
            .map { it.trim().replace("\\/", "/").replace("&amp;", "&") }
            .mapNotNull { raw ->
                val candidate = when {
                    raw.startsWith("//") -> parsed.scheme + ":" + raw
                    raw.startsWith("/") -> parsed.scheme + "://" + parsed.host + raw
                    else -> raw
                }
                candidate.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            }
        val direct = candidates.firstOrNull { candidate ->
            val lower = candidate.lowercase()
            listOf(".m3u8", ".mp4", ".m4v", ".flv", ".mpd", ".ts", ".webm").any { lower.contains(it) }
        }
        if (direct != null) return@withContext direct
        val iframe = Regex("""(?is)<iframe[^>]+src\s*=\s*["']([^"']+)["']""").find(html)?.groupValues?.getOrNull(1)
        if (iframe != null && depth < 2) {
            val nested = when {
                iframe.startsWith("//") -> parsed.scheme + ":" + iframe
                iframe.startsWith("/") -> parsed.scheme + "://" + parsed.host + iframe
                else -> java.net.URI(parsed.toString()).resolve(iframe).toString()
            }
            if (!nested.isNullOrBlank()) return@withContext resolveSharePlaybackUrl(nested, requestHeaders, depth + 1)
        }
        throw IOException("已打开分享页，但未提取到实际视频地址（可能需要专用解析接口或页面脚本解密）")
    }
}

private fun imageUrl(size: String, path: String?): String? =
    path?.takeIf { it.startsWith("/") }?.let { "https://api.ayougm.cn/image/t/p/$size$it" }

private fun parseMediaDetail(target: MediaDetailTarget, json: JSONObject): MediaDetailData {
    val isMovie = target.mediaType == "movie"
    val title = json.optString("title").ifBlank { json.optString("name") }.ifBlank { target.title }
    val date = json.optString("release_date").ifBlank { json.optString("first_air_date") }
    val genres = json.optJSONArray("genres")?.let { array ->
        buildList {
            for (index in 0 until array.length()) {
                array.optJSONObject(index)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }.orEmpty()
    val cast = json.optJSONObject("credits")?.optJSONArray("cast")?.let { array ->
        buildList {
            for (index in 0 until minOf(14, array.length())) {
                val person = array.optJSONObject(index) ?: continue
                val name = person.optString("name")
                if (name.isBlank()) continue
                val role = person.optString("character").ifBlank { person.optString("known_for_department") }
                add(DetailCast(name, role, imageUrl("w185", person.optString("profile_path"))))
            }
        }
    }.orEmpty()
    val images = json.optJSONObject("images")
    val gallery = buildList {
        val backdrops = images?.optJSONArray("backdrops")
        if (backdrops != null) {
            for (index in 0 until minOf(8, backdrops.length())) {
                imageUrl("w780", backdrops.optJSONObject(index)?.optString("file_path"))?.let(::add)
            }
        }
        val posters = images?.optJSONArray("posters")
        if (posters != null) {
            for (index in 0 until minOf(6, posters.length())) {
                imageUrl("w342", posters.optJSONObject(index)?.optString("file_path"))?.let(::add)
            }
        }
    }.distinct()
    val similar = json.optJSONObject("similar")?.optJSONArray("results")?.let { array ->
        buildList {
            for (index in 0 until minOf(12, array.length())) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                val name = item.optString("title").ifBlank { item.optString("name") }
                if (id.isBlank() || name.isBlank()) continue
                val itemDate = item.optString("release_date").ifBlank { item.optString("first_air_date") }
                add(
                    SimilarMedia(
                        id, target.mediaType, name,
                        imageUrl("w342", item.optString("poster_path")), itemDate.take(4)
                    )
                )
            }
        }
    }.orEmpty()
    val runtime = if (isMovie) {
        json.optInt("runtime", 0).takeIf { it > 0 }?.let { "$it 分钟" }.orEmpty()
    } else {
        json.optJSONArray("episode_run_time")?.optInt(0, 0)?.takeIf { it > 0 }?.let { "单集 $it 分钟" }.orEmpty()
    }
    return MediaDetailData(
        title = title,
        overview = json.optString("overview"),
        posterUrl = imageUrl("w342", json.optString("poster_path")) ?: target.posterUrl,
        backdropUrl = imageUrl("w780", json.optString("backdrop_path")) ?: target.posterUrl,
        year = date.take(4),
        genres = genres,
        rating = json.optDouble("vote_average", 0.0).takeIf { it > 0.0 }
            ?.let { String.format(java.util.Locale.US, "%.1f", it) }.orEmpty(),
        runtime = runtime,
        cast = cast,
        gallery = gallery,
        similar = similar
    )
}


private fun parseDoubanDetail(target: MediaDetailTarget, html: String): MediaDetailData {
    fun meta(key: String): String {
        val tag = Regex("(?is)<meta[^>]+(?:property|name)=[\\\"']" + Regex.escape(key) + "[\\\"'][^>]*>").find(html)?.value.orEmpty()
        return Regex("(?is)content=[\\\"'](.*?)[\\\"']").find(tag)?.groupValues?.getOrNull(1).orEmpty()
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
    }
    val jsonLdText = Regex("(?is)<script[^>]+type=[\\\"']application/ld\\+json[\\\"'][^>]*>(.*?)</script>").find(html)?.groupValues?.getOrNull(1).orEmpty()
    val jsonLd = runCatching { JSONObject(jsonLdText) }.getOrNull()
    val title = meta("og:title").ifBlank { jsonLd?.optString("name").orEmpty() }
        .ifBlank { Regex("(?is)<title>(.*?)</title>").find(html)?.groupValues?.getOrNull(1).orEmpty() }
        .replace(Regex("\\s*[-|_]\\s*豆瓣.*$"), "").ifBlank { target.title }
    val overview = meta("og:description").ifBlank { meta("description") }
        .ifBlank { jsonLd?.optString("description").orEmpty() }
    val poster = meta("og:image").takeIf { it.startsWith("http") } ?: target.posterUrl
    val year = Regex("(?:19|20)\\d{2}").find(html)?.value.orEmpty()
    val rating = jsonLd?.optJSONObject("aggregateRating")?.optDouble("ratingValue", 0.0)
        ?.takeIf { it > 0 }?.let { String.format(java.util.Locale.US, "%.1f", it) }
        ?: Regex("(?is)(?:rating_num|ratingValue)[^0-9]{0,20}([0-9]\\.[0-9])").find(html)?.groupValues?.getOrNull(1).orEmpty()
    val genres = Regex("(?is)<meta[^>]+name=[\\\"']keywords[\\\"'][^>]+content=[\\\"'](.*?)[\\\"']").find(html)
        ?.groupValues?.getOrNull(1)?.split(",", "，")?.map { it.trim() }?.filter { it.isNotBlank() }?.take(8).orEmpty()
    val cast = jsonLd?.optJSONArray("actor")?.let { actors ->
        buildList {
            for (i in 0 until minOf(12, actors.length())) {
                val actor = actors.optJSONObject(i) ?: continue
                val name = actor.optString("name")
                if (name.isNotBlank()) add(DetailCast(name, "演员", null))
            }
        }
    }.orEmpty()
    val gallery = Regex("(?is)<img[^>]+(?:src|data-src)=[\\\"'](https?://[^\\\"']+)[\\\"']").findAll(html)
        .map { it.groupValues[1] }.filter { it.contains("douban") }.distinct().take(8).toList()
    return MediaDetailData(title, overview, poster, poster, year, genres, rating, "", cast, gallery, emptyList())
}

private fun parseShortDramaDetail(target: MediaDetailTarget, html: String): MediaDetailData {
    fun meta(property: String): String {
        val tag = Regex("(?is)<meta[^>]+(?:property|name)=[\\\"']$property[\\\"'][^>]*>").find(html)?.value.orEmpty()
        return Regex("(?is)content=[\\\"'](.*?)[\\\"']").find(tag)?.groupValues?.getOrNull(1).orEmpty()
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
    }
    val title = meta("og:title").ifBlank {
        Regex("(?is)<title[^>]*>(.*?)</title>").find(html)?.groupValues?.getOrNull(1).orEmpty()
    }.replace(Regex("\\s*[-|_]\\s*.*$"), "").ifBlank { target.title }
    val overview = meta("og:description").ifBlank { meta("description") }
    val poster = meta("og:image").takeIf { it.startsWith("http") } ?: target.posterUrl
    val tags = meta("keywords").split(",", "，").map { it.trim() }.filter { it.isNotBlank() }.take(8)
    val year = Regex("(?:19|20)\\d{2}").find(html)?.value.orEmpty()
    val gallery = Regex("(?is)<img[^>]+(?:src|data-src)=[\\\"'](https?://[^\\\"']+)[\\\"']").findAll(html)
        .map { it.groupValues[1] }.distinct().take(8).toList()
    return MediaDetailData(title, overview, poster, poster, year, tags, "", "", emptyList(), gallery, emptyList())
}

private object MediaDetailRepository {
    private val memory = ConcurrentHashMap<String, Pair<Long, MediaDetailData>>()
    @Volatile private var client: OkHttpClient? = null

    private fun client(context: Context): OkHttpClient {
        client?.let { return it }
        synchronized(this) {
            client?.let { return it }
            val cache = Cache(File(context.applicationContext.cacheDir, "tmdb_detail_http"), 32L * 1024L * 1024L)
            return OkHttpClient.Builder()
                .cache(cache)
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .callTimeout(10, TimeUnit.SECONDS)
                .build()
                .also { client = it }
        }
    }

    fun cached(target: MediaDetailTarget): MediaDetailData? {
        val key = target.mediaType + "-" + target.id + if (target.mediaType == "search") "|${target.resourceName}|${target.sourceSiteName}" else ""
        val entry = memory[key] ?: return null
        return entry.second.takeIf { System.currentTimeMillis() - entry.first < 15 * 60 * 1000L }
    }

    fun clearDiskCache() {
        memory.clear()
        runCatching { client?.cache?.close() }
        client = null
    }

    suspend fun load(context: Context, target: MediaDetailTarget): MediaDetailData = withContext(Dispatchers.IO) {
        val key = target.mediaType + "-" + target.id + if (target.mediaType == "search") "|${target.resourceName}|${target.sourceSiteName}" else ""
        cached(target)?.let { return@withContext it }
        if (target.mediaType == "short_drama") {
            val prefs = context.applicationContext.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
            val configuredBase = prefs.getString("short_drama_base", "https://duanjubaike.cn/drama/list").orEmpty().trim()
            val detailUrl = target.id.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                ?: throw IOException("短剧详情地址无效")
            val request = Request.Builder().url(detailUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36")
                .header("Referer", configuredBase)
                .build()
            val html = client(context).newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("短剧详情加载失败：HTTP " + response.code)
                response.body?.string().orEmpty()
            }
            val result = parseShortDramaDetail(target, html)
            memory[key] = System.currentTimeMillis() to result
            return@withContext result
        }
        if (target.mediaType == "douban") {
            val request = Request.Builder().url("https://m.douban.com/subject/" + target.id + "/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36")
                .header("Referer", "https://m.douban.com/")
                .build()
            val html = client(context).newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("豆瓣详情加载失败：HTTP " + response.code)
                response.body?.string().orEmpty()
            }
            val result = parseDoubanDetail(target, html)
            memory[key] = System.currentTimeMillis() to result
            return@withContext result
        }
        if (target.mediaType == "search") {
            val posterPrefs = context.applicationContext.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
            val doubanEnabled = posterPrefs.getBoolean("douban_enabled", false)
            val fallback = MediaDetailData(
                title = target.title, overview = "",
                posterUrl = target.posterUrl, backdropUrl = target.posterUrl,
                year = "", genres = emptyList(), rating = "", runtime = "",
                cast = emptyList(), gallery = emptyList(), similar = emptyList()
            )
            if (doubanEnabled) {
                val doubanMatch = runCatching {
                    val queryUrl = okhttp3.HttpUrl.Builder().scheme("https").host("m.douban.com")
                        .addPathSegments("rexxar/api/v2/search")
                        .addQueryParameter("q", target.title.ifBlank { target.id })
                        .addQueryParameter("start", "0").addQueryParameter("count", "20")
                        .addQueryParameter("cat", "1002").build()
                    val payload = client(context).newCall(Request.Builder().url(queryUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36")
                        .header("Referer", "https://m.douban.com/")
                        .header("X-Requested-With", "XMLHttpRequest").build()).execute().use { response ->
                        if (!response.isSuccessful) JSONObject() else JSONObject(response.body?.string().orEmpty())
                    }
                    val subjects = payload.optJSONArray("subjects")
                        ?: payload.optJSONObject("subjects")?.optJSONArray("items")
                        ?: payload.optJSONArray("items") ?: org.json.JSONArray()
                    (0 until subjects.length()).asSequence().mapNotNull { subjects.optJSONObject(it) }
                        .map { it.optJSONObject("target") ?: it }
                        .firstOrNull { subject ->
                            val title = subject.optString("title").ifBlank { subject.optString("name") }
                            val type = subject.optString("target_type").ifBlank { subject.optString("type") }
                            (type.isBlank() || type == "movie" || type == "tv") &&
                                (title.equals(target.title, true) || title.contains(target.title, true) || target.title.contains(title, true))
                        }
                }.getOrNull()
                val doubanId = doubanMatch?.optString("id").orEmpty()
                if (doubanId.isNotBlank()) {
                    val doubanTitle = doubanMatch?.optString("title").orEmpty().ifBlank { target.title }
                    val doubanPoster = doubanMatch?.optString("cover_url")?.takeIf { it.startsWith("http") } ?: target.posterUrl
                    val resolved = target.copy(mediaType = "douban", id = doubanId, title = doubanTitle, posterUrl = doubanPoster)
                    val result = load(context, resolved)
                    if (result.overview.isNotBlank() || result.posterUrl != null || result.genres.isNotEmpty()) {
                        val preferred = if (target.posterUrl != null) result.copy(posterUrl = target.posterUrl, backdropUrl = target.posterUrl) else result
                        memory[key] = System.currentTimeMillis() to preferred
                        return@withContext preferred
                    }
                }
                // If Douban search has no usable subject, continue to the metadata fallback below.
                // The selected poster provider remains Douban; the subscription poster is retained as fallback.
            }

            val configuredBase = posterPrefs.getString("tmdb_custom_base", "").orEmpty().trim().trimEnd('/')
                .ifBlank { "https://api.ayougm.cn" }
            val apiBase = if (configuredBase.endsWith("/3")) configuredBase else "$configuredBase/3"
            val searchUrl = (apiBase.toHttpUrlOrNull()?.newBuilder()
                ?.addPathSegments("search/multi")
                ?.addQueryParameter("query", target.title.ifBlank { target.id })
                ?.addQueryParameter("language", "zh-CN")
                ?.addQueryParameter("include_adult", "false")
                ?.apply {
                    posterPrefs.getString("tmdb_custom_key", "").orEmpty().trim()
                        .takeIf { it.isNotBlank() }?.let { addQueryParameter("api_key", it) }
                }?.build()) ?: throw IOException("TMDB 地址无效")
            val response = client(context).newCall(Request.Builder().url(searchUrl).header("Accept", "application/json").build()).execute()
            val match = response.use { res ->
                if (!res.isSuccessful) null
                else {
                    val results = JSONObject(res.body?.string().orEmpty()).optJSONArray("results")
                    (0 until (results?.length() ?: 0)).asSequence()
                        .mapNotNull { results?.optJSONObject(it) }
                        .firstOrNull { candidate ->
                            val candidateType = candidate.optString("media_type")
                            val candidateTitle = candidate.optString("title").ifBlank { candidate.optString("name") }
                            (candidateType == "movie" || candidateType == "tv") &&
                                (candidateTitle.equals(target.title, true) || candidateTitle.contains(target.title, true) || target.title.contains(candidateTitle, true))
                        }
                }
            }
            if (match != null) {
                val resolvedType = match.optString("media_type")
                val resolvedId = match.optString("id")
                val resolvedTarget = target.copy(mediaType = resolvedType, id = resolvedId)
                val result = load(context, resolvedTarget)
                val preferred = if (target.posterUrl != null) result.copy(posterUrl = target.posterUrl, backdropUrl = target.posterUrl) else result
                memory[key] = System.currentTimeMillis() to preferred
                return@withContext preferred
            }
            memory[key] = System.currentTimeMillis() to fallback
            return@withContext fallback
        }
        if (target.mediaType != "movie" && target.mediaType != "tv") throw IOException("不支持的影视类型")
        val prefs = context.applicationContext.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
        val configuredBase = prefs.getString("tmdb_custom_base", "").orEmpty().trim().trimEnd('/')
            .ifBlank { "https://api.ayougm.cn" }
        val apiBase = if (configuredBase.endsWith("/3")) configuredBase else "$configuredBase/3"
        val url = (apiBase.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegments(target.mediaType + "/" + target.id)
            ?.addQueryParameter("language", "zh-CN")
            ?.addQueryParameter("append_to_response", "credits,similar,images")
            ?.apply {
                prefs.getString("tmdb_custom_key", "").orEmpty().trim()
                    .takeIf { it.isNotBlank() }?.let { addQueryParameter("api_key", it) }
            }?.build()) ?: throw IOException("TMDB 地址无效")
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        val json = client(context).newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("详情加载失败：HTTP " + response.code)
            JSONObject(response.body?.string().orEmpty())
        }
        val result = parseMediaDetail(target, json)
        memory[key] = System.currentTimeMillis() to result
        result
    }



}

private object DetailImageLoader {
    private val memory = object : LruCache<String, Bitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<Bitmap?>>()
    @Volatile private var client: OkHttpClient? = null

    fun initialize(context: Context) {
        if (client != null) return
        synchronized(this) {
            if (client == null) {
                client = OkHttpClient.Builder()
                    .cache(Cache(File(context.applicationContext.cacheDir, "tmdb_detail_images"), 64L * 1024L * 1024L))
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .callTimeout(10, TimeUnit.SECONDS)
                    .build()
            }
        }
    }

    fun cached(url: String?): Bitmap? = url?.let(memory::get)

    fun clearCache() {
        memory.evictAll()
        runCatching { client?.cache?.close() }
        client = null
    }

    suspend fun load(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        memory.get(url)?.let { return it }
        val task = inFlight.computeIfAbsent(url) {
            scope.async {
                try {
                    (client ?: return@async null).newCall(
                        Request.Builder().url(url).header("Accept", "image/*").build()
                    ).execute().use { response ->
                        if (!response.isSuccessful) null
                        else response.body?.byteStream()?.use(BitmapFactory::decodeStream)
                    }?.also { memory.put(url, it) }
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    null
                }
            }
        }
        return try { task.await() } finally { inFlight.remove(url, task) }
    }
}

@Composable
fun MediaDetailScreen(
    target: MediaDetailTarget,
    onBack: () -> Unit,
    onOpenRelated: (MediaDetailTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hostActivity = remember(context) {
        generateSequence(context as Context?) { current ->
            (current as? ContextWrapper)?.baseContext
        }.filterIsInstance<Activity>().firstOrNull()
    }
    var fullscreenPlayer by remember(target) { mutableStateOf(false) }
    SideEffect {
        hostActivity?.let { activity ->
            activity.requestedOrientation = if (fullscreenPlayer && target.mediaType != "short_drama")
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.isAppearanceLightStatusBars = fullscreenPlayer
            activity.window.statusBarColor = android.graphics.Color.BLACK
            controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreenPlayer) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
                controller.hide(WindowInsetsCompat.Type.navigationBars())
            }
        }
    }
    var detail by remember(target) { mutableStateOf(MediaDetailRepository.cached(target)) }
    var loading by remember(target) { mutableStateOf(true) }
    var error by remember(target) { mutableStateOf<String?>(null) }
    val bookmarkKey = target.mediaType + "-" + target.id
    val bookmarkPrefs = remember(context) {
        context.getSharedPreferences("media_detail_bookmarks", Context.MODE_PRIVATE)
    }
    var bookmarked by remember(target) { mutableStateOf(bookmarkPrefs.getBoolean(bookmarkKey, false)) }
    val libraryPrefs = remember(context) {
        context.getSharedPreferences("media_library", Context.MODE_PRIVATE)
    }
    val savedPlayback = remember(target) {
        runCatching { JSONObject(libraryPrefs.getString("history_${bookmarkKey}", "{}").orEmpty()) }.getOrNull()
    }
    var autoPlaybackStarted by remember(target) { mutableStateOf(false) }
    var pendingResumePosition by remember(target) { mutableLongStateOf(0L) }
    var showOverviewDialog by remember(target) { mutableStateOf(false) }
    var showDownloadDialog by remember(target) { mutableStateOf(false) }
    var downloadOptions by remember(target) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var downloadHeaders by remember(target) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selectedDownloadUrls by remember(target) { mutableStateOf<Set<String>>(emptySet()) }
    val downloadScope = rememberCoroutineScope()

    LaunchedEffect(target) {
        DetailImageLoader.initialize(context.applicationContext)
        loading = true
        error = null
        try {
            detail = MediaDetailRepository.load(context.applicationContext, target)
        } catch (problem: Throwable) {
            if (problem is CancellationException) throw problem
            error = problem.message ?: "详情暂时无法加载"
        } finally {
            loading = false
        }
    }

    var sourceLookup by remember(target) { mutableStateOf<SubscriptionLookupResult?>(null) }
    var selectedPlaybackSource by remember(target) { mutableStateOf("") }
    var selectedSourceYear by remember(target) { mutableStateOf("") }
    var episodeOrderAscending by remember(target) { mutableStateOf(true) }
    var sourceLoading by remember(target) { mutableStateOf(false) }
    var sourceReloadKey by remember(target) { mutableIntStateOf(0) }
    var playbackSourceManuallySelected by remember(target) { mutableStateOf(false) }
    var playingUrl by remember(target) { mutableStateOf<String?>(null) }
    var playingEpisodeName by remember(target) { mutableStateOf("") }
    var autoAdvancedEpisodeUrl by remember(target) { mutableStateOf<String?>(null) }
    var playingHeaders by remember(target) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var playbackError by remember(target) { mutableStateOf<String?>(null) }
    var playbackBuffering by remember(target) { mutableStateOf(false) }
    var playbackResolving by remember(target) { mutableStateOf(false) }
    var sourceCompletedSites by remember(target) { mutableIntStateOf(0) }
    var sourceTotalSites by remember(target) { mutableIntStateOf(0) }
    var playbackRetryKey by remember(target) { mutableIntStateOf(0) }
    var playbackFailoverKey by remember(target) { mutableIntStateOf(0) }
    var failedPlaybackUrls by remember(target) { mutableStateOf<Set<String>>(emptySet()) }
    val playbackHttpFactory = remember(context, target) {
        DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(45_000)
    }
    val detailPlayer = remember(context, target) {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(context)
            .setTrackSelector(DefaultTrackSelector(context))
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(OfflineMediaStore.playbackDataSourceFactory(context, playbackHttpFactory)))
            .build()
            .apply {
                playWhenReady = false
                repeatMode = Player.REPEAT_MODE_OFF
                setHandleAudioBecomingNoisy(true)
                setWakeMode(C.WAKE_MODE_NETWORK)
            }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, detailPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) detailPlayer.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = fullscreenPlayer) { fullscreenPlayer = false }
    DisposableEffect(detailPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                playbackBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) playbackResolving = false
            }
            override fun onPlayerError(error: PlaybackException) {
                playbackResolving = false
                playbackBuffering = false
                val cause = generateSequence(error as Throwable?) { it.cause }
                    .mapNotNull { it.localizedMessage?.takeIf(String::isNotBlank) }
                    .distinct()
                    .take(3)
                    .joinToString(" · ")
                playbackError = error.errorCodeName + if (cause.isNotBlank()) "：" + cause else ""
                playbackFailoverKey++
                android.util.Log.e("MediaDetail", "Playback failed (" + error.errorCodeName + ")", error)
            }
        }
        detailPlayer.addListener(listener)
        onDispose {
            detailPlayer.removeListener(listener)
            detailPlayer.release()
        }
    }
    LaunchedEffect(playingUrl, playingHeaders, playbackRetryKey) {
        val url = playingUrl
        if (url.isNullOrBlank()) {
            playbackResolving = false
            playbackBuffering = false
            detailPlayer.playWhenReady = false
            detailPlayer.stop()
        } else {
            playbackError = null
            playbackResolving = true
            playbackBuffering = false
            val resumePositionForThisLoad = pendingResumePosition
            try {
                val path = Uri.parse(url).path.orEmpty().lowercase()
                val isSharePage = path.contains("/share/") || path.endsWith(".html") || path.endsWith(".htm")
                val resolvedUrl = if (isSharePage) resolveSharePlaybackUrl(url, playingHeaders) else url
                val requestHeaders = playingHeaders.toMutableMap()
                if (isSharePage) requestHeaders.putIfAbsent("Referer", url.substringBefore("/share/").trimEnd('/') + "/")
                playbackHttpFactory.setDefaultRequestProperties(requestHeaders)
                val uri = Uri.parse(resolvedUrl)
                val mediaPath = uri.path.orEmpty().lowercase()
                val mimeType = when {
                    mediaPath.endsWith(".m3u8") || resolvedUrl.contains(".m3u8", true) -> MimeTypes.APPLICATION_M3U8
                    mediaPath.endsWith(".mpd") || resolvedUrl.contains(".mpd", true) -> MimeTypes.APPLICATION_MPD
                    else -> null
                }
                val mediaItem = MediaItem.Builder().setUri(uri)
                    .apply { if (mimeType != null) setMimeType(mimeType) }.build()
                detailPlayer.setMediaItem(mediaItem)
                detailPlayer.prepare()
                if (resumePositionForThisLoad > 0L) detailPlayer.seekTo(resumePositionForThisLoad)
                pendingResumePosition = 0L
                detailPlayer.playWhenReady = true
            } catch (problem: Throwable) {
                if (problem is CancellationException) throw problem
                playbackError = problem.message ?: "分享页解析失败"
                playbackResolving = false
                playbackBuffering = false
                playbackFailoverKey++
                android.util.Log.e("MediaDetail", "Share page resolution failed", problem)
            }
        }
    }

    LaunchedEffect(playbackFailoverKey, sourceLookup?.lines?.size) {
        if (playbackFailoverKey == 0) return@LaunchedEffect
        val failedUrl = playingUrl ?: return@LaunchedEffect
        failedPlaybackUrls = failedPlaybackUrls + failedUrl
        val availableLines = sourceLookup?.lines.orEmpty()
        val currentLineIndex = availableLines.indexOfFirst { line -> line.episodes.any { it.url == failedUrl } }
        val orderedCandidates = if (currentLineIndex >= 0)
            availableLines.drop(currentLineIndex + 1) + availableLines.take(currentLineIndex)
        else availableLines
        val currentPosition = detailPlayer.currentPosition.coerceAtLeast(0L)
        val isVarietyForFallback = detail?.genres.orEmpty().any {
            it.contains("综艺") || it.contains("真人秀") || it.contains("脱口秀") || it.contains("游戏秀")
        }
        val next = orderedCandidates.firstNotNullOfOrNull { line ->
            val sortedEpisodes = orderedEpisodesForPlayback(line.episodes, isVarietyForFallback)
            val matchingIndex = findResumeEpisodeIndex(sortedEpisodes, playingEpisodeName, "")
            val matching = sortedEpisodes.getOrNull(matchingIndex)?.takeIf { it.url !in failedPlaybackUrls }
            val episode = matching ?: sortedEpisodes.firstOrNull { it.url !in failedPlaybackUrls }
            episode?.let { Triple(line, it, currentPosition) }
        }
        if (next != null) {
            selectedPlaybackSource = next.first.siteName
            playingHeaders = next.first.headers
            playingEpisodeName = next.second.name
            pendingResumePosition = currentPosition
            playbackError = null
            playingUrl = next.second.url
            Toast.makeText(context, "当前线路播放失败，正在切换线路", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(detailPlayer, playingUrl, playingEpisodeName) {
        val activeUrl = playingUrl ?: return@LaunchedEffect
        while (playingUrl == activeUrl) {
            delay(5_000)
            val position = detailPlayer.currentPosition.coerceAtLeast(0L)
            val duration = detailPlayer.duration.takeIf { it > 0L } ?: 0L
            if (detailPlayer.isPlaying && position > 0L) {
                val media = detail
                val entry = runCatching {
                    org.json.JSONObject(libraryPrefs.getString("history_${bookmarkKey}", "{}").orEmpty())
                }.getOrElse { org.json.JSONObject() }
                entry.put("id", target.id)
                entry.put("mediaType", target.mediaType)
                entry.put("title", media?.title?.ifBlank { target.title } ?: target.title)
                entry.put("poster", media?.posterUrl ?: target.posterUrl.orEmpty())
                entry.put("year", media?.year.orEmpty())
                entry.put("genres", org.json.JSONArray(media?.genres.orEmpty()))
                entry.put("lastPlaybackUrl", activeUrl)
                entry.put("episode", playingEpisodeName)
                entry.put("playbackSource", selectedPlaybackSource)
                entry.put("resourceName", target.resourceName)
                entry.put("sourceSiteName", target.sourceSiteName)
                entry.put("sourceVodId", target.sourceVodId)
                entry.put("sourceMediaType", target.sourceMediaType)
                entry.put("playbackPosition", position)
                entry.put("playbackDuration", duration)
                entry.put("updatedAt", System.currentTimeMillis())
                libraryPrefs.edit().putString("history_${bookmarkKey}", entry.toString()).apply()
            }
        }
    }
    LaunchedEffect(target, sourceReloadKey) {
        // Start source lookup immediately from the tapped search result. Metadata lookup
        // continues independently; don't cancel and restart all provider searches when it completes.
        val sourceTitle = target.title.ifBlank { detail?.title.orEmpty() }
        if (sourceTitle.isBlank()) return@LaunchedEffect
        sourceLoading = true
        sourceCompletedSites = 0
        sourceTotalSites = 0
        sourceLookup = null
        selectedPlaybackSource = ""
        playbackSourceManuallySelected = false
        try {
            SubscriptionSourceRepository.searchPlaybackFlow(
                context.applicationContext,
                sourceTitle,
                "",
                target.sourceSiteName,
                target.sourceVodId
            ).collect { update ->
                sourceCompletedSites = update.completedSites
                sourceTotalSites = update.totalSites
                // Keep the tapped search provider at the front while accepting each
                // provider's result immediately as it arrives.
                val preferredSiteNames = update.sites.filter { site ->
                    (target.sourceSiteName.isNotBlank() && site.name.equals(target.sourceSiteName, true)) ||
                        (target.resourceName.isNotBlank() &&
                            (site.resourceName.equals(target.resourceName, true) ||
                                site.name.equals(target.resourceName, true)))
                }.map { it.name }.toSet()
                fun isPreferredLine(line: com.bin624.reeds.data.source.SourcePlaybackLine): Boolean =
                    (target.sourceVodId.startsWith("drive:") &&
                        line.siteName.equals(target.sourceSiteName, true)) ||
                    preferredSiteNames.any { siteName ->
                        line.siteName.equals(siteName, true) ||
                            line.siteName.startsWith("$siteName ·", true) ||
                            line.siteName.startsWith("$siteName -", true)
                    }
                val orderedLines = update.lines.withIndex()
                    .sortedWith(compareBy<IndexedValue<com.bin624.reeds.data.source.SourcePlaybackLine>>(
                        { if (isPreferredLine(it.value)) 0 else 1 },
                        { it.index }
                    )).map { it.value }
                sourceLookup = SubscriptionLookupResult(
                    sites = update.sites,
                    lines = orderedLines,
                    unsupportedSites = 0,
                    failedSites = update.failedSites,
                    diagnostics = update.diagnostics
                )
                val preferredLine = orderedLines.firstOrNull { isPreferredLine(it) }
                if (!playbackSourceManuallySelected) {
                    selectedPlaybackSource = preferredLine?.siteName
                        ?: orderedLines.firstOrNull()?.siteName.orEmpty()
                }
                if (!autoPlaybackStarted) {
                    val playableLines = orderedLines.filter { it.episodes.isNotEmpty() }
                    if (playableLines.isNotEmpty()) {
                        val savedSource = savedPlayback?.optString("playbackSource").orEmpty()
                        val chosenLine = playableLines.firstOrNull { it.siteName == savedSource }
                            ?: preferredLine?.takeIf { it.episodes.isNotEmpty() }
                            ?: playableLines.first()
                        val savedEpisode = savedPlayback?.optString("episode").orEmpty()
                        val savedUrl = savedPlayback?.optString("lastPlaybackUrl").orEmpty()
                        val isVariety = detail?.genres.orEmpty().any {
                            it.contains("综艺") || it.contains("真人秀") || it.contains("脱口秀") || it.contains("游戏秀")
                        }
                        val sortedEpisodes = orderedEpisodesForPlayback(chosenLine.episodes, isVariety)
                        val matchedIndex = findResumeEpisodeIndex(sortedEpisodes, savedEpisode, savedUrl)
                        val hasResume = (savedEpisode.isNotBlank() || savedUrl.isNotBlank()) && matchedIndex >= 0
                        val episodeIndex = if (hasResume) matchedIndex else 0
                        val chosenEpisode = sortedEpisodes[episodeIndex.coerceIn(sortedEpisodes.indices)]
                        autoPlaybackStarted = true
                        playbackSourceManuallySelected = true
                        selectedPlaybackSource = chosenLine.siteName
                        playingHeaders = chosenLine.headers
                        playingEpisodeName = chosenEpisode.name
                        pendingResumePosition = if (hasResume) (savedPlayback?.optLong("playbackPosition", 0L) ?: 0L) else 0L
                        failedPlaybackUrls = emptySet()
                        playingUrl = chosenEpisode.url
                        Toast.makeText(
                            context,
                            if (hasResume) "继续上次观看：${chosenEpisode.name}" else "正在播放第一集",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                if (update.isComplete) sourceLoading = false
            }
        } catch (problem: Throwable) {
            if (problem is CancellationException) throw problem
            android.util.Log.w("MediaDetail", "Subscription source lookup failed", problem)
            sourceLookup = sourceLookup?.copy(
                diagnostics = sourceLookup?.diagnostics.orEmpty() + (problem.message ?: "播放源加载失败")
            )
        } finally {
            sourceLoading = false
        }
    }

    val activePlaybackLine = sourceLookup?.lines?.firstOrNull { it.siteName == selectedPlaybackSource }
        ?: sourceLookup?.lines?.firstOrNull()
    val activeMediaIsVariety = detail?.genres.orEmpty().any {
        it.contains("综艺") || it.contains("真人秀") || it.contains("脱口秀") || it.contains("游戏秀")
    }
    val playerEpisodes = orderedEpisodesForPlayback(activePlaybackLine?.episodes.orEmpty(), activeMediaIsVariety)
        .map { it.name to it.url }
    val currentPlayerEpisodeIndex = playerEpisodes.indexOfFirst { it.second == playingUrl }

    // Short dramas automatically advance once when the current episode reaches its end.
    DisposableEffect(detailPlayer, target.mediaType, playingUrl, playerEpisodes, activePlaybackLine) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val finishedUrl = playingUrl
                if (target.mediaType == "short_drama" &&
                    playbackState == Player.STATE_ENDED &&
                    !finishedUrl.isNullOrBlank() &&
                    autoAdvancedEpisodeUrl != finishedUrl
                ) {
                    autoAdvancedEpisodeUrl = finishedUrl
                    val nextIndex = playerEpisodes.indexOfFirst { it.second == finishedUrl } + 1
                    playerEpisodes.getOrNull(nextIndex)?.let { next ->
                        failedPlaybackUrls = emptySet()
                        pendingResumePosition = 0L
                        playingHeaders = activePlaybackLine?.headers.orEmpty()
                        playingEpisodeName = next.first
                        playingUrl = next.second
                    }
                }
            }
        }
        detailPlayer.addListener(listener)
        onDispose { detailPlayer.removeListener(listener) }
    }

    if (showDownloadDialog) {
        AlertDialog(
            onDismissRequest = { showDownloadDialog = false },
            title = { Text("选择下载集数", color = AppThemeTextColor, fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            selectedDownloadUrls = if (selectedDownloadUrls.size == downloadOptions.size) emptySet() else downloadOptions.map { it.second }.toSet()
                        }) { Text(if (selectedDownloadUrls.size == downloadOptions.size) "取消全选" else "全选", color = AppThemeAccent.value) }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(downloadOptions) { option ->
                            Row(Modifier.fillMaxWidth().clickable {
                                selectedDownloadUrls = if (option.second in selectedDownloadUrls) selectedDownloadUrls - option.second else selectedDownloadUrls + option.second
                            }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material.Checkbox(
                                    checked = option.second in selectedDownloadUrls,
                                    onCheckedChange = { checked -> selectedDownloadUrls = if (checked) selectedDownloadUrls + option.second else selectedDownloadUrls - option.second },
                                    colors = androidx.compose.material.CheckboxDefaults.colors(checkedColor = AppThemeAccent.value)
                                )
                                Text(option.first, color = AppThemeTextColor, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val selected = downloadOptions.filter { it.second in selectedDownloadUrls }
                    showDownloadDialog = false
                    downloadScope.launch {
                        var queued = 0
                        selected.forEach { (episodeName, episodeUrl) ->
                            runCatching {
                                val path = Uri.parse(episodeUrl).path.orEmpty().lowercase()
                                val resolved = if (path.contains("/share/") || path.endsWith(".html") || path.endsWith(".htm"))
                                    resolveSharePlaybackUrl(episodeUrl, downloadHeaders) else episodeUrl
                                startMediaDownload(context, (detail?.title ?: target.title) + " - " + episodeName, resolved, downloadHeaders)
                                queued++
                            }.onFailure { problem ->
                                Toast.makeText(context, problem.message ?: "下载任务创建失败", Toast.LENGTH_LONG).show()
                            }
                        }
                        if (queued > 0) Toast.makeText(context, "已加入 " + queued + " 个下载任务", Toast.LENGTH_SHORT).show()
                    }
                }, enabled = selectedDownloadUrls.isNotEmpty()) { Text("确认下载（" + selectedDownloadUrls.size + "）", color = AppThemeAccent.value) }
            },
            dismissButton = { TextButton(onClick = { showDownloadDialog = false }) { Text("取消", color = Color.Gray) } },
            backgroundColor = AppThemeCardSurface,
            shape = RoundedCornerShape(20.dp)
        )
    }

    if (showOverviewDialog) {
        AlertDialog(
            onDismissRequest = { showOverviewDialog = false },
            title = {
                Text("简介", color = AppThemeTextColor, fontWeight = FontWeight.Bold)
            },
            text = {
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        detail?.overview.orEmpty(),
                        color = AppThemeTextColor,
                        fontSize = 14.sp,
                        lineHeight = 22.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showOverviewDialog = false }) {
                    Text("关闭", color = AppThemeAccent.value)
                }
            },
            shape = RoundedCornerShape(22.dp),
            backgroundColor = AppThemeCardSurface
        )
    }

    if (fullscreenPlayer) {
        MediaPlayerSurface(
            player = detailPlayer,
            title = detail?.title ?: target.title,
            episode = playingEpisodeName,
            episodes = playerEpisodes,
            currentEpisodeIndex = currentPlayerEpisodeIndex,
            landscape = target.mediaType != "short_drama",
            portraitFullscreen = target.mediaType == "short_drama",
            buffering = playbackBuffering,
            resolving = playbackResolving,
            error = playbackError,
            onRetry = { playbackError = null; playbackRetryKey++ },
            onBack = { fullscreenPlayer = false },
            onExitFullscreen = { fullscreenPlayer = false },
            onEnterFullscreen = {},
            onSelectEpisode = { index ->
                playerEpisodes.getOrNull(index)?.let { selected ->
                    failedPlaybackUrls = emptySet()
                    pendingResumePosition = 0L
                    playingHeaders = activePlaybackLine?.headers.orEmpty()
                    playingEpisodeName = selected.first
                    playingUrl = selected.second
                }
            },
            modifier = modifier.fillMaxSize()
        )
    } else {
    LazyColumn(
        modifier = modifier.fillMaxSize().background(AppThemePageBackground),
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item { Spacer(Modifier.height(20.dp)) }
        item {
            DetailHero(
                target = target, detail = detail, bookmarked = bookmarked,
                playerContent = {
                    Column(Modifier.fillMaxWidth().background(Color.Black)) {
                        MediaPlayerSurface(
                            player = detailPlayer,
                            title = detail?.title ?: target.title,
                            episode = playingEpisodeName.ifBlank { "正片" },
                            episodes = playerEpisodes,
                            currentEpisodeIndex = currentPlayerEpisodeIndex,
                            landscape = false,
                            buffering = playbackBuffering,
                            resolving = playbackResolving,
                            error = playbackError,
                            onRetry = { playbackError = null; playbackRetryKey++ },
                            onBack = onBack,
                            onExitFullscreen = {},
                            onEnterFullscreen = { fullscreenPlayer = true },
                            onSelectEpisode = { index ->
                                playerEpisodes.getOrNull(index)?.let { selected ->
                                    failedPlaybackUrls = emptySet()
                                    pendingResumePosition = 0L
                                    playingHeaders = activePlaybackLine?.headers.orEmpty()
                                    playingEpisodeName = selected.first
                                    playingUrl = selected.second
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                onBookmark = {
                    bookmarked = !bookmarked
                    bookmarkPrefs.edit().putBoolean(bookmarkKey, bookmarked).apply()
                    if (bookmarked) {
                        val media = detail
                        val entry = org.json.JSONObject().apply {
                            put("id", target.id)
                            put("mediaType", target.mediaType)
                            put("title", media?.title?.ifBlank { target.title } ?: target.title)
                            put("poster", media?.posterUrl ?: target.posterUrl.orEmpty())
                            put("year", media?.year.orEmpty())
                            put("genres", org.json.JSONArray(media?.genres.orEmpty()))
                            put("updatedAt", System.currentTimeMillis())
                        }
                        libraryPrefs.edit().putString("favorite_${bookmarkKey}", entry.toString()).apply()
                    } else {
                        libraryPrefs.edit().remove("favorite_${bookmarkKey}").apply()
                    }
                },
                onRefresh = {
                    sourceReloadKey++
                    sourceCompletedSites = 0
                    sourceTotalSites = 0
                    sourceLookup = null
                    selectedPlaybackSource = ""
                    playbackSourceManuallySelected = false
                },
                onDownload = {
                    val activeLine = sourceLookup?.lines?.firstOrNull { it.siteName == selectedPlaybackSource }
                        ?: sourceLookup?.lines?.firstOrNull()
                    if (activeLine == null || activeLine.episodes.isEmpty()) {
                        Toast.makeText(context, "当前没有可下载的选集，请等待播放源加载完成", Toast.LENGTH_SHORT).show()
                    } else {
                        downloadOptions = activeLine.episodes.mapIndexed { index, episode ->
                            episode.name to episode.url
                        }
                        downloadHeaders = activeLine.headers
                        selectedDownloadUrls = emptySet()
                        showDownloadDialog = true
                    }
                },
                onShowOverview = { showOverviewDialog = true }
            )
        }
        item {
            Column(Modifier.padding(horizontal = 22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                if (detail != null || sourceLoading || sourceLookup != null) {
                    if (sourceLoading || sourceLookup != null) {
                        DetailSectionTitle("播放源")
                        when {
                            sourceLoading && sourceLookup?.lines.isNullOrEmpty() -> {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    androidx.compose.material.CircularProgressIndicator(
                                        modifier = Modifier.size(17.dp), color = AppThemeAccent.value, strokeWidth = 2.dp
                                    )
                                    val done = sourceLookup?.let { it.sites.size.coerceAtMost(it.failedSites + it.lines.size) } ?: 0
                                    Text(
                                        if (sourceLookup?.lines?.isNotEmpty() == true)
                                            "已加载 ${sourceLookup?.lines?.map { it.siteName }?.distinct()?.size ?: 0} 个播放源，正在继续查询其他来源…"
                                        else "正在等待首条可播放线路（${sourceCompletedSites}/${sourceTotalSites}）…",
                                        color = AppThemeMutedColor, fontSize = 12.sp
                                    )
                                }
                            }
                            sourceLookup?.lines?.isNotEmpty() == true -> {
                                val sourceLines = sourceLookup!!.lines
                                val sourceNames = sourceLines.map { it.siteName }.distinct()
                                val activeSource = sourceLines.firstOrNull { it.siteName == selectedPlaybackSource }
                                    ?: sourceLines.first()
                                val isVariety = detail?.genres.orEmpty().any {
                                    it.contains("综艺") || it.contains("真人秀") || it.contains("脱口秀") || it.contains("游戏秀")
                                }
                                val sourceEpisodes = remember(activeSource, isVariety) {
                                    val deduplicated = activeSource.episodes.distinctBy { episode ->
                                        val urlKey = episode.url.trim().substringBefore("#").trimEnd('/').lowercase()
                                        val key = if (isVariety) varietyEpisodeSortKey(episode.name) ?: episodeNumberSortKey(episode.name)
                                            else episodeNumberSortKey(episode.name) ?: varietyEpisodeSortKey(episode.name)
                                        when {
                                            key != null -> "episode:$key"
                                            urlKey.isNotBlank() -> "url:$urlKey"
                                            else -> "name:${episode.name.trim().lowercase()}"
                                        }
                                    }
                                    val indexed = deduplicated.mapIndexed { index, episode ->
                                        val key = if (isVariety) varietyEpisodeSortKey(episode.name) ?: episodeNumberSortKey(episode.name)
                                            else episodeNumberSortKey(episode.name) ?: varietyEpisodeSortKey(episode.name)
                                        Triple(episode, key, index)
                                    }
                                    if (indexed.count { it.second != null } >= 2) {
                                        indexed.sortedWith(compareBy<Triple<com.bin624.reeds.data.source.SourceEpisode, Long?, Int>>(
                                            { it.second ?: Long.MAX_VALUE }, { it.third }
                                        )).map { it.first }
                                    } else deduplicated
                                }
                                val sourceYears = sourceEpisodes.mapNotNull { episode ->
                                    Regex("(?:19|20)\\d{2}").find(episode.name)?.value
                                }.distinct().sortedDescending()
                                val activeYear = selectedSourceYear.takeIf { it in sourceYears } ?: sourceYears.firstOrNull().orEmpty()
                                val yearFilteredEpisodes = if (isVariety && activeYear.isNotBlank()) {
                                    sourceEpisodes.filter { Regex("(?:19|20)\\d{2}").find(it.name)?.value == activeYear }
                                } else sourceEpisodes
                                val visibleEpisodes = if (episodeOrderAscending) yearFilteredEpisodes else yearFilteredEpisodes.asReversed()
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (sourceLoading) {
                                        Text(
                                            "已找到 ${sourceNames.size} 个播放源，正在补充查询其他节点（${sourceCompletedSites}/${sourceTotalSites}）",
                                            color = AppThemeMutedColor, fontSize = 10.sp
                                        )
                                    }
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(sourceNames) { sourceName ->
                                            val selected = sourceName == activeSource.siteName
                                            Text(
                                                sourceName,
                                                Modifier.clip(RoundedCornerShape(18.dp))
                                                    .background(AppThemeCardSurface)
                                                    .clickable { playbackSourceManuallySelected = true; selectedPlaybackSource = sourceName }
                                                    .padding(horizontal = 15.dp, vertical = 8.dp),
                                                color = AppThemeTextColor,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        Text(
                                            if (episodeOrderAscending) "正序" else "倒序",
                                            Modifier.clip(RoundedCornerShape(12.dp))
                                                .background(AppThemeCardSurface)
                                                .clickable { episodeOrderAscending = !episodeOrderAscending }
                                                .padding(horizontal = 13.dp, vertical = 7.dp),
                                            color = AppThemeTextColor, fontSize = 11.sp
                                        )
                                    }
                                    if (isVariety && sourceYears.isNotEmpty()) {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                            items(sourceYears) { year ->
                                                val selected = activeYear == year
                                                Text(
                                                    year,
                                                    Modifier.clip(RoundedCornerShape(9.dp))
                                                        .background(AppThemeCardSurface)
                                                        .clickable { selectedSourceYear = year }
                                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                                    color = AppThemeTextColor,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                            }
                                        }
                                    }
                                    visibleEpisodes.mapIndexed { index, episode ->
                                        episode to episode.name
                                    }.chunked(4).forEach { rowEpisodes ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                            rowEpisodes.forEach { (episode, displayName) ->
                                                Box(
                                                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp))
                                                        .background(AppThemeCardSurface)
                                                        .clickable {
                                                            failedPlaybackUrls = emptySet()
                                                            pendingResumePosition = 0L
                                                            playingHeaders = activeSource.headers
                                                            playingEpisodeName = episode.name
                                                            playingUrl = episode.url
                                                        }.padding(horizontal = 7.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        displayName,
                                                        Modifier.fillMaxWidth().basicMarquee(),
                                                        color = AppThemeTextColor, fontSize = 11.sp,
                                                        maxLines = 1, overflow = TextOverflow.Clip
                                                    )
                                                }
                                            }
                                            repeat(4 - rowEpisodes.size) {
                                                Spacer(Modifier.weight(1f).height(38.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                val unsupported = sourceLookup?.unsupportedSites ?: 0
                                val failed = sourceLookup?.failedSites ?: 0
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        if (sourceLookup?.lines?.isEmpty() == true)
                                            "已查询 ${sourceLookup?.sites?.size ?: 0} 个订阅节点，暂未获取到可播放线路。"
                                        else "播放源加载完成；失败节点：$failed" + if (unsupported > 0) "，暂不支持：$unsupported" else "",
                                        color = AppThemeMutedColor, fontSize = 11.sp, lineHeight = 17.sp
                                    )
                                    sourceLookup?.diagnostics.orEmpty().forEach { message ->
                                        Text(message, color = Color(0xFF9A6B55), fontSize = 10.sp, lineHeight = 15.sp)
                                    }
                                    Text(
                                        "重新加载播放源",
                                        Modifier.clickable {
                                            sourceReloadKey++
                                            sourceLookup = null
                                            selectedPlaybackSource = ""
                                        }.padding(vertical = 6.dp),
                                        color = AppThemeAccent.value, fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                } else if (loading) {
                    androidx.compose.material.CircularProgressIndicator(
                        modifier = Modifier.size(26.dp), color = AppThemeAccent.value, strokeWidth = 2.dp
                    )
                    Text("正在获取影片详情", color = AppThemeMutedColor, fontSize = 13.sp)
                } else {
                    Text(error ?: "详情暂时无法加载", color = AppThemeMutedColor, fontSize = 13.sp)
                }
            }
        }
    }
    }
}

private fun episodeNumberSortKey(name: String): Long? {
    val value = name.trim()
    Regex("""(?i)S\s*(\d{1,3})\s*E\s*(\d{1,4})""").find(value)?.let { match ->
        val season = match.groupValues[1].toLongOrNull() ?: return@let
        val episode = match.groupValues[2].toLongOrNull() ?: return@let
        return season * 1_000_000L + episode
    }
    Regex("""(?i)(?:EP|E)\s*0*(\d{1,4})\b""").find(value)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { return it }
    Regex("""第\s*(\d{1,4})\s*[集话話回期]""").find(value)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { return it }
    Regex("""(?<!\d)(\d{1,4})\s*(?:集|话|話|回)""").find(value)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { return it }
    return null
}

private fun varietyEpisodeSortKey(name: String): Long? {
    val normalized = name.trim()
    val year = Regex("(?:19|20)\\d{2}").find(normalized)?.value?.toLongOrNull() ?: 0L
    val issue = Regex("(?:第\\s*)?(\\d{1,4})\\s*期").find(normalized)?.groupValues?.getOrNull(1)?.toLongOrNull()
    if (issue != null) {
        val part = when {
            Regex("(?:上半|前半|上篇|上集|上)").containsMatchIn(normalized) -> 1L
            Regex("(?:下半|后半|下篇|下集|下)").containsMatchIn(normalized) -> 2L
            else -> 0L
        }
        return year * 10_000_000L + issue * 10L + part
    }
    val date = Regex("((?:19|20)\\d{2})[-/.年]?(\\d{1,2})?[-/.月]?(\\d{1,2})?").find(normalized)
    if (date != null) {
        val y = date.groupValues[1].toLongOrNull() ?: return null
        val month = date.groupValues[2].toLongOrNull() ?: 0L
        val day = date.groupValues[3].toLongOrNull() ?: 0L
        return y * 10_000_000L + month * 100_000L + day * 100L
    }
    return null
}

private fun displayEpisodeLabel(name: String, index: Int, isVariety: Boolean): String {
    if (!isVariety) return name
    val normalized = name.trim()
    val issueMatch = Regex("(?:第\\s*)?(\\d{1,4})\\s*期").find(normalized)
    if (issueMatch != null) {
        val number = issueMatch.groupValues[1].toIntOrNull() ?: (index + 1)
        val suffix = when {
            Regex("(?:上半|前半|上篇|上集|上)").containsMatchIn(normalized) -> "上"
            Regex("(?:下半|后半|下篇|下集|下)").containsMatchIn(normalized) -> "下"
            else -> ""
        }
        return "第${number}期${suffix}"
    }
    val numericIssue = Regex("(?<!\\d)(\\d{1,4})\\s*期").find(normalized)?.groupValues?.getOrNull(1)
    if (numericIssue != null) return "第\${numericIssue.toIntOrNull() ?: (index + 1)}期"
    return "第\${index + 1}期"
}

@Composable
private fun DetailHero(
    target: MediaDetailTarget,
    detail: MediaDetailData?,
    bookmarked: Boolean,
    onBookmark: () -> Unit,
    onRefresh: () -> Unit,
    onDownload: () -> Unit,
    playerContent: @Composable () -> Unit,
    onShowOverview: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().background(AppThemePageBackground),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        playerContent()
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    Modifier.width(104.dp).height(148.dp).clip(RoundedCornerShape(13.dp))
                        .background(AppThemeFieldSurface)
                        .border(1.dp, AppThemeOutline, RoundedCornerShape(13.dp))
                ) {
                    DetailPhoto(target.posterUrl ?: detail?.posterUrl, Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        detail?.title ?: target.title,
                        color = AppThemeTextColor,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        detail?.year?.takeIf { it.isNotBlank() },
                        if (target.mediaType == "tv") "剧集" else "电影",
                        detail?.genres?.takeIf { it.isNotEmpty() }?.take(2)?.joinToString(" · ")
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(meta, color = AppThemeMutedColor, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (detail?.overview?.isNotBlank() == true) {
                        Text(
                            detail.overview,
                            Modifier.fillMaxWidth().clickable(onClick = onShowOverview),
                            color = Color(0xFF55515B), fontSize = 12.sp, lineHeight = 18.sp,
                            maxLines = 4, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "查看全文", Modifier.clickable(onClick = onShowOverview),
                            color = AppThemeAccent.value, fontSize = 11.sp, fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DetailActionPill(
                    icon = if (bookmarked) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                    label = if (bookmarked) "已收藏" else "收藏",
                    modifier = Modifier.weight(1f),
                    onClick = onBookmark
                )
                DetailActionPill(
                    icon = Icons.Outlined.Refresh,
                    label = "刷新",
                    modifier = Modifier.weight(1f),
                    onClick = onRefresh
                )
                DetailActionPill(
                    icon = Icons.Outlined.FileDownload,
                    label = "下载",
                    modifier = Modifier.weight(1f),
                    onClick = onDownload
                )
            }
        }
    }
}

@Composable
private fun DetailActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier.height(42.dp).clip(RoundedCornerShape(24.dp))
            .background(AppThemeCardSurface).clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(7.dp))
        Text(label, color = AppThemeTextColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DetailRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(AppThemeCardSurface).border(1.dp, com.bin624.reeds.ui.profile.AppThemeOutline, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = AppThemeTextColor, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun DetailSectionTitle(title: String) {
    Text(title, color = AppThemeTextColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun DetailPhoto(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    DetailImageLoader.initialize(context.applicationContext)
    val bitmap by produceState<Bitmap?>(DetailImageLoader.cached(url), url) {
        value = DetailImageLoader.load(url)
    }
    Box(modifier.background(Color(0xFFE2DEE8)), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = contentScale)
        } else if (url.isNullOrBlank()) {
            Text("光幕", color = AppThemeMutedColor, fontSize = 12.sp)
        } else {
            androidx.compose.material.CircularProgressIndicator(
                modifier = Modifier.size(16.dp), color = AppThemeMutedColor, strokeWidth = 1.5.dp
            )
        }
    }
}


internal fun clearMediaDetailHttpCache() {
    MediaDetailRepository.clearDiskCache()
}

internal fun clearMediaDetailImageCache() {
    DetailImageLoader.clearCache()
}

internal fun clearMediaDetailCaches() {
    clearMediaDetailHttpCache()
    clearMediaDetailImageCache()
}
