package com.bin624.reeds.ui.home

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import com.bin624.reeds.ui.profile.AppThemePageBackground
import com.bin624.reeds.ui.profile.AppThemeAccent
import com.bin624.reeds.ui.profile.AppThemeTextColor
import com.bin624.reeds.ui.profile.AppThemeMutedColor
import com.bin624.reeds.ui.profile.AppThemeFieldSurface
import com.bin624.reeds.ui.profile.AppThemeOutline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.time.LocalDate
import java.time.temporal.IsoFields


private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, error: IOException) {
            if (continuation.isActive) continuation.resumeWithException(error)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) continuation.resume(response) else response.close()
        }
    })
}

private data class DoubanTitle(
    val id: String,
    val title: String,
    val rating: String,
    val subtitle: String,
    val cover: String?,
    val fallbackCover: String? = null,
    val url: String,
    val rank: Int
)

private data class ChartSection(val title: String, val items: List<DoubanTitle>)

private object DoubanWeekly {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
    private fun authRequest(path: String, params: Map<String, String> = emptyMap(), baseUrl: String, apiKey: String): Request {
        val base = runCatching { baseUrl.trim().trimEnd('/').ifBlank { "https://api.ayougm.cn" }.toHttpUrl() }
            .getOrElse { "https://api.ayougm.cn".toHttpUrl() }
        val prefix = base.encodedPath.trimEnd('/')
        val url = base.newBuilder()
            .addPathSegments(if (prefix.endsWith("/3")) path else "3/$path")
            .addQueryParameter("language", "zh-CN")
            .apply {
                if (apiKey.isNotBlank()) addQueryParameter("api_key", apiKey)
                params.forEach { (key, value) -> addQueryParameter(key, value) }
            }
            .build()
        return Request.Builder().url(url)
            .header("Accept", "application/json")
            .cacheControl(okhttp3.CacheControl.Builder().maxStale(7, TimeUnit.DAYS).build())
            .build()
    }

    private suspend fun loadResults(path: String, params: Map<String, String> = emptyMap(), mediaType: String, baseUrl: String, apiKey: String): List<DoubanTitle> =
        withContext(Dispatchers.IO) {
            client.newCall(authRequest(path, params, baseUrl, apiKey)).awaitResponse().use { response ->
                if (!response.isSuccessful) throw IOException("TMDB 请求失败：HTTP ${response.code}")
                val results = JSONObject(response.body?.string().orEmpty()).optJSONArray("results") ?: JSONArray()
                buildList {
                    for (i in 0 until minOf(20, results.length())) {
                        val item = results.optJSONObject(i) ?: continue
                        val id = item.optString("id")
                        val title = item.optString("title").ifBlank { item.optString("name") }
                        if (id.isBlank() || title.isBlank()) continue
                        val posterPath = item.optString("poster_path").takeIf { it.startsWith("/") }
                        val imageBase = baseUrl.trim().trimEnd('/').ifBlank { "https://api.ayougm.cn" } + "/image/t/p/w342"
                        val cover = posterPath?.let { imageBase + it }
                        val date = item.optString("release_date").ifBlank { item.optString("first_air_date") }
                        val year = date.take(4)
                        val rating = item.optDouble("vote_average", 0.0).takeIf { it > 0.0 }?.let { String.format(java.util.Locale.US, "%.1f", it) }.orEmpty()
                        val actualType = if (mediaType == "all") item.optString("media_type").ifBlank { "movie" } else mediaType
                        val url = "https://www.themoviedb.org/$actualType/$id"
                        add(DoubanTitle(id, title, rating, year, cover, null, url, i + 1))
                    }
                }
            }
        }

    suspend fun load(path: String, baseUrl: String, apiKey: String): List<DoubanTitle> = when (path) {
        "movie" -> loadResults("trending/all/week", mediaType = "all", baseUrl = baseUrl, apiKey = apiKey)
        "tv_chinese" -> loadResults("discover/tv", mapOf("with_original_language" to "zh", "sort_by" to "popularity.desc", "page" to "1"), "tv", baseUrl, apiKey)
        "tv_global" -> loadResults("discover/tv", mapOf("without_original_language" to "zh", "sort_by" to "popularity.desc", "page" to "1"), "tv", baseUrl, apiKey)
        "show_chinese" -> loadResults("discover/tv", mapOf("with_genres" to "10764", "with_original_language" to "zh", "sort_by" to "popularity.desc", "page" to "1"), "tv", baseUrl, apiKey)
        "show_global" -> loadResults("discover/tv", mapOf("with_genres" to "10764", "without_original_language" to "zh", "sort_by" to "popularity.desc", "page" to "1"), "tv", baseUrl, apiKey)
        else -> emptyList()
    }

    suspend fun loadAll(baseUrl: String, apiKey: String, onSection: suspend (ChartSection) -> Unit): List<ChartSection> {
        val paths = listOf(
            "movie" to "电影",
            "tv_chinese" to "华语剧集",
            "tv_global" to "全球剧集",
            "show_chinese" to "国内综艺",
            "show_global" to "国外综艺"
        )
        return kotlinx.coroutines.coroutineScope {
            val jobs = paths.map { (path, title) ->
                async {
                    val section = ChartSection(title, load(path, baseUrl, apiKey))
                    if (section.items.isNotEmpty()) onSection(section)
                    section
                }
            }
            jobs.map { it.await() }
        }
    }

    private fun currentWeekKey(): String {
        val today = LocalDate.now()
        return "${today.get(IsoFields.WEEK_BASED_YEAR)}-${today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}"
    }

    fun readCache(context: Context): Pair<List<ChartSection>, Boolean> {
        val prefs = context.getSharedPreferences("tmdb_weekly_cache", Context.MODE_PRIVATE)
        val raw = prefs.getString("sections", null) ?: return emptyList<ChartSection>() to true
        val cachedWeek = prefs.getString("week", "")
        val sections = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val section = array.getJSONObject(i)
                    val items = section.getJSONArray("items")
                    val titles = buildList {
                        for (j in 0 until items.length()) {
                            val item = items.getJSONObject(j)
                            add(DoubanTitle(
                                item.optString("id"), item.optString("title"),
                                item.optString("rating"), item.optString("subtitle"),
                                item.optString("cover").takeIf { it.isNotBlank() },
                                item.optString("fallbackCover").takeIf { it.isNotBlank() },
                                item.optString("url"), item.optInt("rank")
                            ))
                        }
                    }
                    add(ChartSection(section.optString("title"), titles))
                }
            }
        }.getOrDefault(emptyList())
        return sections to (cachedWeek != currentWeekKey())
    }

    fun writeCache(context: Context, sections: List<ChartSection>, weekComplete: Boolean = true) {
        val array = JSONArray()
        sections.forEach { section ->
            val items = JSONArray()
            section.items.forEach { item ->
                items.put(JSONObject().apply {
                    put("id", item.id); put("title", item.title); put("rating", item.rating)
                    put("subtitle", item.subtitle); put("cover", item.cover ?: "")
                    put("fallbackCover", item.fallbackCover ?: ""); put("url", item.url); put("rank", item.rank)
                })
            }
            array.put(JSONObject().apply { put("title", section.title); put("items", items) })
        }
        context.getSharedPreferences("tmdb_weekly_cache", Context.MODE_PRIVATE).edit()
            .putString("sections", array.toString())
            .putString("week", if (weekComplete) currentWeekKey() else "")
            .apply()
    }
}

private object DoubanCollectionSource {
    private val paths = listOf(
        "movie" to "电影",
        "tv_chinese" to "华语剧集",
        "tv_global" to "全球剧集",
        "show_chinese" to "国内综艺",
        "show_global" to "国外综艺"
    )
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(16, TimeUnit.SECONDS)
        .build()

    private suspend fun loadSection(path: String, sectionTitle: String, customBase: String): ChartSection = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        val hosts = (listOf(customBase.trim().trimEnd('/').takeIf { it.isNotBlank() }) + listOf("https://60s-api.viki.moe", "https://60s.viki.moe", "https://api.elysiayanyu.top", "https://60s.7se.cn", "https://60s.crystelf.top")).filterNotNull().distinct()
        suspend fun requestHost(host: String): JSONObject {
            val request = Request.Builder().url("$host/v2/douban/weekly/$path")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")
                .header("Accept", "application/json")
                .build()
            return client.newCall(request).awaitResponse().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP " + response.code)
                JSONObject(response.body?.string().orEmpty())
            }
        }
        // Race the configured endpoint and two known mirrors. The first healthy endpoint wins;
        // a slow or dead mirror no longer blocks the whole home page.
        val primaryHosts = hosts.take(3)
        val raced = supervisorScope {
            val winner = CompletableDeferred<JSONObject>()
            val jobs = primaryHosts.map { host ->
                launch(Dispatchers.IO) {
                    try { winner.complete(requestHost(host)) }
                    catch (error: Throwable) {
                        if (error is kotlinx.coroutines.CancellationException) throw error
                        synchronized(this@DoubanCollectionSource) { lastError = error }
                    }
                }
            }
            val result = withTimeoutOrNull(9_000L) { winner.await() }
            jobs.forEach { it.cancel() }
            result
        }
        var payload: JSONObject? = raced
        if (payload == null) {
            for (host in hosts.drop(3)) {
                try { payload = requestHost(host); break }
                catch (error: Throwable) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    lastError = error
                }
            }
        }
        val root = payload ?: throw IOException("豆瓣榜单请求失败：${lastError?.message ?: "接口不可用"}")
        val data = root.optJSONArray("data")
            ?: root.optJSONObject("data")?.optJSONArray("items")
            ?: root.optJSONArray("results")
            ?: throw IOException("豆瓣 ${sectionTitle} 返回格式不正确")
        val items = buildList {
            for (i in 0 until minOf(data.length(), 40)) {
                val item = data.optJSONObject(i) ?: continue
                val url = item.optString("url")
                val id = item.optString("id").ifBlank {
                    Regex("/subject/(\\d+)").find(url)?.groupValues?.getOrNull(1).orEmpty()
                }
                val title = item.optString("title").ifBlank { item.optString("name") }
                if (id.isBlank() || title.isBlank()) continue
                val ratingObject = item.optJSONObject("rating")
                val ratingValue = ratingObject?.optDouble("value", 0.0) ?: item.optDouble("rating", 0.0)
                val rating = if (ratingValue > 0) String.format(java.util.Locale.US, "%.1f", ratingValue) else ""
                val cover = item.optString("cover_proxy").ifBlank {
                    item.optString("cover").ifBlank {
                        item.optJSONObject("pic")?.optString("large")
                            ?.ifBlank { item.optJSONObject("pic")?.optString("normal").orEmpty() }.orEmpty()
                    }
                }.ifBlank { item.optJSONObject("cover")?.optString("url").orEmpty() }
                    .takeIf { it.startsWith("http") }
                val fallback = listOf(item.optString("cover"), item.optJSONObject("pic")?.optString("large").orEmpty(), item.optJSONObject("pic")?.optString("normal").orEmpty())
                    .firstOrNull { it.startsWith("http") && it != cover }
                add(DoubanTitle(id, title, rating,
                    item.optString("card_subtitle").ifBlank { "豆瓣周榜" },
                    cover, fallback, "douban://subject/$id", item.optInt("rank", i + 1)))
            }
        }
        if (items.isEmpty()) throw IOException("豆瓣 ${sectionTitle} 没有返回有效影片")
        ChartSection(sectionTitle, items)
    }

    suspend fun loadAll(
        customBase: String,
        onSection: suspend (ChartSection) -> Unit = {}
    ): List<ChartSection> = kotlinx.coroutines.supervisorScope {
        paths.map { (path, title) ->
            async {
                runCatching { loadSection(path, title, customBase) }
                    .getOrNull()
                    ?.also { onSection(it) }
            }
        }.mapNotNull { it.await() }
    }
}
internal fun clearHomeWeeklyCache(context: Context) {
    context.getSharedPreferences("tmdb_weekly_cache", Context.MODE_PRIVATE).edit().clear().apply()
}

private const val CAROUSEL_INTERVAL_MS = 5_000
private val CarouselColors = listOf(Color(0xFF594C55), Color(0xFF171923))

private data class CardPose(val x: Float, val scale: Float, val alpha: Float, val z: Float)

private fun poseFor(offset: Int): CardPose = when (offset) {
    -2 -> CardPose(-1.08f, 0.62f, 0f, 1f)
    -1 -> CardPose(-0.60f, 0.78f, 0.55f, 10f)
    0 -> CardPose(0f, 1f, 1f, 40f)
    1 -> CardPose(0.60f, 0.78f, 0.55f, 10f)
    2 -> CardPose(1.08f, 0.62f, 0f, 1f)
    else -> CardPose(if (offset < 0) -1.08f else 1.08f, 0.62f, 0f, 0f)
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    onInitialContentReady: () -> Unit = {},
    onOpenDetail: (String, String, String, String?) -> Unit = { _, _, _, _ -> },
    onSearch: (String) -> Unit = {}
) {
    var sections by remember { mutableStateOf<List<ChartSection>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var manualRefreshing by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var timerResetKey by remember { mutableIntStateOf(0) }
    var appliedResetKey by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(0f) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceConfigKey by remember { mutableStateOf("") }
    val sourcePreferences = remember(context) { context.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE) }
    DisposableEffect(sourcePreferences) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "tmdb_enabled" || key == "douban_enabled") sourceConfigKey = key + System.currentTimeMillis()
        }
        sourcePreferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { sourcePreferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var refreshJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun startWeeklyRefresh(force: Boolean, revealWhenDone: Boolean = false) {
        val sourcePrefs = context.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
        val doubanEnabled = sourcePrefs.getBoolean("douban_enabled", true)
        val tmdbEnabled = sourcePrefs.getBoolean("tmdb_enabled", false) && !doubanEnabled
        if (!tmdbEnabled && !doubanEnabled) {
            sections = emptyList()
            loadFailed = false
            onInitialContentReady()
            return
        }
        if (refreshJob?.isActive == true) {
            if (!force) return
            refreshJob?.cancel()
        }
        if (force) clearHomeWeeklyCache(context)
        refreshJob = scope.launch {
            loading = true
            manualRefreshing = force
            loadFailed = false
            try {
                if (doubanEnabled) {
                    val loadedSections = mutableListOf<ChartSection>()
                    val fetched = withTimeoutOrNull(35_000L) {
                        DoubanCollectionSource.loadAll(sourcePrefs.getString("douban_custom_base", "").orEmpty()) { section ->
                            loadedSections.removeAll { it.title == section.title }
                            loadedSections += section
                            sections = loadedSections.toList()
                            // Persist each completed category immediately. A later timeout or
                            // process restart still has useful content to render.
                            DoubanWeekly.writeCache(context, loadedSections.toList(), weekComplete = false)
                            loadFailed = false
                            if (revealWhenDone) onInitialContentReady()
                        }
                    }.orEmpty()
                    if (fetched.isNotEmpty()) {
                        sections = fetched
                        DoubanWeekly.writeCache(context, fetched, weekComplete = fetched.size == 5)
                    }
                    loadFailed = fetched.isEmpty() && sections.isEmpty()
                } else if (tmdbEnabled) {
                    val titles = listOf("电影", "华语剧集", "全球剧集", "国内综艺", "国外综艺")
                    val loadedSections = mutableListOf<ChartSection>()
                    val fetched = withTimeoutOrNull(60_000L) {
                        DoubanWeekly.loadAll(sourcePrefs.getString("tmdb_custom_base", "").orEmpty(), sourcePrefs.getString("tmdb_custom_key", "").orEmpty()) { section ->
                            loadedSections.removeAll { it.title == section.title }
                            loadedSections += section
                            sections = loadedSections.toList()
                            loadFailed = false
                            if (revealWhenDone) onInitialContentReady()
                        }
                    } ?: emptyList()
                    val allFiveSucceeded = fetched.size == titles.size &&
                        fetched.map { it.title }.toSet().containsAll(titles) &&
                        fetched.all { it.items.isNotEmpty() }
                    if (allFiveSucceeded) {
                        loadedSections.removeAll { it.title in titles }
                        loadedSections.addAll(titles.map { title -> fetched.first { it.title == title } })
                        DoubanWeekly.writeCache(context, fetched, weekComplete = true)
                    }
                    sections = loadedSections
                    loadFailed = loadedSections.isEmpty()
                } else {
                    sections = emptyList()
                    loadFailed = false
                }
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                android.util.Log.e("DoubanWeekly", "Weekly refresh failed", error)
                loadFailed = sections.isEmpty()
            } finally {
                loading = false
                manualRefreshing = false
                if (revealWhenDone) onInitialContentReady()
            }
        }
    }

    LaunchedEffect(sourceConfigKey) {
        val sourcePrefs = context.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
        val tmdbEnabled = sourcePrefs.getBoolean("tmdb_enabled", false)
        val doubanEnabled = sourcePrefs.getBoolean("douban_enabled", true)
        if (!doubanEnabled && !tmdbEnabled) {
            onInitialContentReady()
            return@LaunchedEffect
        }
        val (cached, needsWeeklyUpdate) = withContext(Dispatchers.IO) {
            DoubanWeekly.readCache(context)
        }
        if (cached.isNotEmpty() && sourceConfigKey.isEmpty()) {
            sections = cached
            onInitialContentReady()
        }
        if (cached.isEmpty() || needsWeeklyUpdate || sourceConfigKey.isNotEmpty()) {
            startWeeklyRefresh(sourceConfigKey.isNotEmpty(), revealWhenDone = cached.isEmpty())
        }
    }

    val pullRefreshState = rememberPullRefreshState(
        refreshing = manualRefreshing,
        onRefresh = { startWeeklyRefresh(true) }
    )

    val carouselItems = remember(sections) {
        // Build the ten-card carousel from every weekly chart category so a
        // short movie/drama list does not leave the carousel under-filled.
        val carouselSections = sections.sortedBy { section ->
            listOf("电影", "华语剧集", "全球剧集", "国内综艺", "国外综艺")
                .indexOf(section.title).let { if (it < 0) Int.MAX_VALUE else it }
        }
        val maxCount = carouselSections.maxOfOrNull { it.items.size } ?: 0
        val seen = HashSet<String>()
        (0 until maxCount)
            .flatMap { index -> carouselSections.mapNotNull { it.items.getOrNull(index) } }
            .filter { item ->
                val identity = item.id.ifBlank { item.url.ifBlank { item.title } }
                identity.isNotBlank() && seen.add(identity)
            }
            .take(10)
    }

    LaunchedEffect(page, isDragging, timerResetKey, carouselItems.size) {
        if (!isDragging && carouselItems.isNotEmpty()) {
            if (timerResetKey != appliedResetKey) {
                progress.snapTo(0f)
                appliedResetKey = timerResetKey
            }
            val remaining = ((1f - progress.value).coerceIn(0f, 1f) * CAROUSEL_INTERVAL_MS).toInt()
            progress.animateTo(1f, animationSpec = tween(remaining.coerceAtLeast(1), easing = LinearEasing))
            timerResetKey++
            page = (page + 1) % carouselItems.size
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(AppThemePageBackground)) {
        val cardWidth = minOf(maxWidth * (0.68f * 2f / 3f), 265.dp * (2f / 3f))
        val cardHeight = cardWidth * 1.5f
        val stageHeight = maxOf(cardHeight * 1.18f, 350.dp)

        Box(Modifier.fillMaxSize().graphicsLayer { translationY = (-20).dp.toPx() }.pullRefresh(pullRefreshState)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(AppThemePageBackground),
            contentPadding = PaddingValues(top = 0.dp, bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item(key = "featured_carousel") {
                Column(
                    Modifier.offset(y = (-12).dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(stageHeight)
                            .pointerInput(page, carouselItems.size) {
                                detectHorizontalDragGestures(
                                    onDragStart = { isDragging = true; drag = 0f },
                                    onHorizontalDrag = { _, amount -> drag += amount },
                                    onDragEnd = {
                                        if (carouselItems.isNotEmpty()) {
                                            if (drag < -36f) {
                                                page = (page + 1) % carouselItems.size
                                                timerResetKey++
                                            } else if (drag > 36f) {
                                                page = (page - 1 + carouselItems.size) % carouselItems.size
                                                timerResetKey++
                                            }
                                        }
                                        drag = 0f
                                        isDragging = false
                                    },
                                    onDragCancel = { drag = 0f; isDragging = false }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (carouselItems.isNotEmpty()) {
                            for (offset in listOf(-2, 2, -1, 1, 0)) {
                                val index = (page + offset + carouselItems.size) % carouselItems.size
                                val pose = poseFor(offset)
                                key(carouselItems[index].id.ifBlank { "${carouselItems[index].title}-$index" }) {
                                    FeaturedCard(
                                        item = carouselItems[index],
                                        modifier = Modifier.width(cardWidth).height(cardHeight).zIndex(pose.z),
                                        targetX = cardWidth * pose.x,
                                        targetScale = pose.scale,
                                        targetAlpha = pose.alpha,
                                        active = offset == 0,
                                        onClick = {
                                            if (offset != 0) {
                                                page = index
                                                timerResetKey++
                                            } else {
                                                onSearch(carouselItems[index].title)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(2.5.dp))
                    if (carouselItems.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            carouselItems.indices.forEach { index ->
                                val selected = index == page
                                Box(
                                    Modifier.width(if (selected) 26.dp else 9.dp)
                                        .height(9.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF24242A).copy(alpha = if (selected) 0.24f else 0.34f))
                                        .clickable { page = index; timerResetKey++ }
                                ) {
                                    if (selected) {
                                        Box(
                                            Modifier.fillMaxWidth(progress.value).fillMaxHeight()
                                                .clip(CircleShape)
                                                .background(Color(0xFF24242A))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            sections.forEach { section ->
                item(key = "section_${section.title}") {
                    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                section.title,
                                color = AppThemeTextColor,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        if (section.items.isEmpty()) {
                            Text(
                                "暂时没有获取到榜单内容",
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                color = AppThemeMutedColor,
                                fontSize = 12.sp
                            )
                        } else {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(section.items, key = { "${section.title}-${it.id}" }) { item ->
                                    RankingPoster(item = item, onClick = {
                                        onSearch(item.title)
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
        if (sections.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (loading) {
                        androidx.compose.material.CircularProgressIndicator(
                            modifier = Modifier.size(34.dp),
                            strokeWidth = 3.dp,
                            color = AppThemeAccent.value
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("正在加载首页内容", color = AppThemeMutedColor, fontSize = 12.sp)
                    } else if (loadFailed) {
                        Text("首页内容暂时无法加载", color = AppThemeMutedColor, fontSize = 13.sp)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "点击重试",
                            Modifier.clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.8f))
                                .clickable { startWeeklyRefresh(true) }
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                            color = AppThemeTextColor, fontSize = 12.sp
                        )
                    }
                }
            }
        }
        PullRefreshIndicator(
            refreshing = manualRefreshing,
            state = pullRefreshState,
            modifier = Modifier.align(Alignment.TopCenter)
        )
        }
    }
}

@Composable
private fun FeaturedCard(
    item: DoubanTitle,
    modifier: Modifier,
    targetX: Dp,
    targetScale: Float,
    targetAlpha: Float,
    active: Boolean,
    onClick: () -> Unit
) {
    val posterBitmap = rememberPosterBitmap(item.cover, item.fallbackCover)
    val x by androidx.compose.animation.core.animateDpAsState(
        targetValue = targetX,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "carouselPosition"
    )
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "carouselScale"
    )
    val alpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "carouselAlpha"
    )
    Box(
        modifier.offset(x = x)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                cameraDistance = 2000f * density
                shadowElevation = if (active) 22.dp.toPx() else 12.dp.toPx()
            }
            .shadow(
                elevation = if (active) 22.dp else 12.dp,
                shape = RoundedCornerShape(18.dp),
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = Color.Black.copy(alpha = 0.45f)
            )
            .clip(RoundedCornerShape(18.dp))
            .background(AppThemeFieldSurface)
            .clickable(onClick = onClick)
    ) {
        RemotePoster(posterBitmap)
        if (posterBitmap != null) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.42f to Color.Black.copy(alpha = 0.04f),
                        1.0f to Color.Black.copy(alpha = 0.82f)
                    )
                )
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (posterBitmap != null) {
                Text(
                    item.title,
                    color = Color.White,
                    fontSize = if (active) 17.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Box(
                    Modifier.width(76.dp).height(7.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AppThemeOutline.copy(alpha = 0.75f))
                )
            }
        }
    }
}

@Composable
private fun RankingPoster(item: DoubanTitle, onClick: () -> Unit) {
    val posterBitmap = rememberPosterBitmap(item.cover, item.fallbackCover)
    Column(
        Modifier.width(112.dp).clickable(onClick = onClick)
    ) {
        Box(
            Modifier.fillMaxWidth().height(158.dp)
                .shadow(3.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(AppThemeFieldSurface)
        ) {
            RemotePoster(posterBitmap)
            Box(
                Modifier.align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text("NO.${item.rank}", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(7.dp))
        if (posterBitmap != null) {
            Text(
                item.title,
                color = AppThemeTextColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            Box(
                Modifier.padding(top = 3.dp).width(68.dp).height(7.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(AppThemeOutline)
            )
        }
    }
}

private object PosterImageCache {
    private val cache = object : android.util.LruCache<String, android.graphics.Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount / 1024
    }
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )
    @Volatile private var imageClient: OkHttpClient? = null

    fun initialize(context: Context) {
        if (imageClient != null) return
        synchronized(this) {
            if (imageClient == null) {
                val diskCache = okhttp3.Cache(
                    java.io.File(context.applicationContext.cacheDir, "poster_http_cache"),
                    80L * 1024L * 1024L
                )
                imageClient = OkHttpClient.Builder()
                    .cache(diskCache)
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .callTimeout(10, TimeUnit.SECONDS)
                    .build()
            }
        }
    }
    private val inFlight = java.util.concurrent.ConcurrentHashMap<
        String,
        kotlinx.coroutines.Deferred<android.graphics.Bitmap?>
    >()

    fun loadCached(url: String): android.graphics.Bitmap? = cache.get(url)

    suspend fun load(url: String?, fallbackUrl: String? = null): android.graphics.Bitmap? {
        val candidates = listOfNotNull(url, fallbackUrl).filter { it.startsWith("https://") }.distinct()
        for (candidate in candidates) cache.get(candidate)?.let { return it }
        if (candidates.isEmpty()) return null
        val key = candidates.joinToString("|")
        val task = inFlight.computeIfAbsent(key) {
            scope.async {
                for (candidate in candidates) {
                    try {
                        val request = Request.Builder()
                            .url(candidate)
                            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
                            .header("Referer", if (candidate.contains("doubanio.viki.moe")) "https://m.douban.com/" else "https://movie.douban.com/")
                            .header("Accept", "image/webp,image/apng,image/*,*/*;q=0.8")
                            .cacheControl(okhttp3.CacheControl.Builder().maxAge(7, TimeUnit.DAYS).build())
                            .build()
                        val bitmap = (imageClient ?: OkHttpClient()).newCall(request).execute().use { response ->
                            if (!response.isSuccessful) {
                                android.util.Log.w("PosterImageCache", "Image HTTP ${response.code}: $candidate")
                                null
                            } else response.body?.byteStream()?.use(BitmapFactory::decodeStream)
                        }
                        if (bitmap != null) {
                            cache.put(candidate, bitmap)
                            return@async bitmap
                        }
                    } catch (error: Throwable) {
                        if (error is kotlinx.coroutines.CancellationException) throw error
                        android.util.Log.w("PosterImageCache", "Failed image source: $candidate", error)
                    }
                }
                null
            }
        }
        return try { task.await() } finally { inFlight.remove(key, task) }
    }
}

@Composable
private fun rememberPosterBitmap(url: String?, fallbackUrl: String? = null): android.graphics.Bitmap? {
    val context = LocalContext.current
    PosterImageCache.initialize(context)
    val cached = url?.let(PosterImageCache::loadCached) ?: fallbackUrl?.let(PosterImageCache::loadCached)
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = cached, url, fallbackUrl) {
        value = PosterImageCache.load(url, fallbackUrl)
    }
    return bitmap
}

@Composable
private fun RemotePoster(bitmap: android.graphics.Bitmap?) {
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}