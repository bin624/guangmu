package com.bin624.reeds.ui.search

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Text
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.runtime.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bin624.reeds.data.source.SubscriptionMediaResult
import com.bin624.reeds.data.source.SubscriptionSourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import org.json.JSONArray
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.sin
import com.bin624.reeds.ui.profile.AppThemePageBackground
import com.bin624.reeds.ui.profile.AppThemeTextColor
import com.bin624.reeds.ui.profile.AppThemeMutedColor
import com.bin624.reeds.ui.profile.AppThemeAccent
import com.bin624.reeds.ui.profile.AppThemeCardSurface
import com.bin624.reeds.ui.profile.AppThemeFieldSurface
import com.bin624.reeds.ui.profile.AppThemeOutline
import com.bin624.reeds.ui.profile.AppThemeAccentContainer

private val SearchBg get() = AppThemePageBackground
private val SearchInk get() = AppThemeTextColor
private val SearchMuted get() = AppThemeMutedColor
private val SearchAccent get() = AppThemeAccent.value
private val searchImageClientLock = Any()
private val resolvedSearchPosters = ConcurrentHashMap<String, ConfiguredPoster>()
private object SearchPosterBitmapCache {
    private val cache = object : android.util.LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    @Synchronized fun get(url: String): Bitmap? = cache.get(url)
    @Synchronized fun put(url: String, bitmap: Bitmap) { cache.put(url, bitmap) }
}
@Volatile private var searchImageClientInstance: OkHttpClient? = null
private fun searchImageClient(context: Context): OkHttpClient {
    searchImageClientInstance?.let { return it }
    return synchronized(searchImageClientLock) {
        searchImageClientInstance ?: OkHttpClient.Builder()
            .cache(okhttp3.Cache(java.io.File(context.applicationContext.cacheDir, "search_image_http"), 32L * 1024L * 1024L))
            .connectTimeout(3, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).callTimeout(6, TimeUnit.SECONDS)
            .build().also { searchImageClientInstance = it }
    }
}

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenDetail: (SubscriptionMediaResult, String, String?) -> Unit,
    initialQuery: String = "",
    shortDramaMode: Boolean = false,
    isActive: Boolean = true,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = isActive, onBack = onBack)
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    // A non-empty initialQuery comes from tapping a home-page title and should search immediately.
    var pendingSearch by remember(initialQuery) { mutableStateOf(initialQuery.trim().takeIf { it.isNotBlank() }) }
    var searchVersion by remember(initialQuery) { mutableIntStateOf(if (initialQuery.isNotBlank()) 1 else 0) }
    var sources by remember { mutableStateOf<List<String>>(emptyList()) }
    var sourcesLoaded by remember { mutableStateOf(false) }
    var selectedSource by remember { mutableStateOf("全部订阅源") }
    var allResults by remember { mutableStateOf<List<SubscriptionMediaResult>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var searchRequested by remember { mutableStateOf(false) }
    var failedSources by remember { mutableIntStateOf(0) }
    var completedSources by remember { mutableIntStateOf(0) }
    var totalSources by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    val historyPrefs = remember(context) { context.getSharedPreferences("guangmu_search_history", android.content.Context.MODE_PRIVATE) }
    var searchHistory by remember {
        mutableStateOf(runCatching {
            val array = JSONArray(historyPrefs.getString("items", "[]").orEmpty())
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.distinct().take(20)
        }.getOrDefault(emptyList()))
    }
    var hotSearches by remember { mutableStateOf<List<String>>(emptyList()) }
    var hotLoading by remember { mutableStateOf(false) }

    val results = remember(allResults, selectedSource) {
        if (selectedSource == "全部订阅源") allResults
        else allResults.filter { it.resourceName == selectedSource }
    }

    // Read the enabled source list once when the page opens. This does not trigger a media search.
    LaunchedEffect(shortDramaMode) {
        try {
            if (shortDramaMode) {
                val catalog = com.bin624.reeds.ui.drama.readShortDramaCache(context.applicationContext).first
                sources = if (catalog.isNotEmpty()) listOf("短剧百科") else emptyList()
            } else {
            val response = SubscriptionSourceRepository.searchCatalog(context.applicationContext, "")
            sources = response.sources
            if (selectedSource != "全部订阅源" && selectedSource !in sources) {
                selectedSource = "全部订阅源"
            }
            }
        } catch (problem: Throwable) {
            if (problem is kotlinx.coroutines.CancellationException) throw problem
            sources = emptyList()
        } finally {
            sourcesLoaded = true
        }
    }

    LaunchedEffect(shortDramaMode) {
        if (shortDramaMode) { hotSearches = emptyList(); hotLoading = false; return@LaunchedEffect }
        hotLoading = true
        try {
            val prefs = context.getSharedPreferences("guangmu_resource_configs", android.content.Context.MODE_PRIVATE)
            val base = prefs.getString("tmdb_custom_base", "").orEmpty().trim().trimEnd('/').ifBlank { "https://api.ayougm.cn" }
            val apiBase = if (base.endsWith("/3")) base else "$base/3"
            val url = "$apiBase/trending/all/day".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("language", "zh-CN")
                .apply {
                    prefs.getString("tmdb_custom_key", "").orEmpty().trim().takeIf { it.isNotBlank() }?.let { addQueryParameter("api_key", it) }
                }.build()
            val names = withContext(Dispatchers.IO) {
                searchImageClient(context).newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
                    if (!response.isSuccessful) emptyList() else {
                        val array = JSONObject(response.body?.string().orEmpty()).optJSONArray("results") ?: JSONArray()
                        (0 until array.length()).mapNotNull { index ->
                            val item = array.optJSONObject(index) ?: return@mapNotNull null
                            item.optString("title").ifBlank { item.optString("name") }.takeIf { it.isNotBlank() }
                        }.distinct().take(10)
                    }
                }
            }
            hotSearches = names
        } catch (problem: Throwable) {
            if (problem is kotlinx.coroutines.CancellationException) throw problem
        } finally {
            hotLoading = false
        }
    }

    // Only an explicit submit (button or keyboard Search) changes searchVersion and starts a request.
    // Typing in the input field never starts or restarts a network search.
    LaunchedEffect(searchVersion, sourcesLoaded, shortDramaMode) {
        val keyword = pendingSearch?.trim().orEmpty()
        if (keyword.isBlank() || !sourcesLoaded) return@LaunchedEffect

        if (shortDramaMode) {
            val requestVersion = searchVersion
            searchRequested = true
            loading = true
            searched = false
            error = ""
            selectedSource = "全部订阅源"
            delay(60)
            val catalog = com.bin624.reeds.ui.drama.readShortDramaCache(context.applicationContext).first
            val matches = catalog.asSequence().filter { it.title.contains(keyword, ignoreCase = true) }
                .map { item -> SubscriptionMediaResult("短剧百科", "短剧百科", item.title, "", item.poster.takeIf { it.isNotBlank() }, item.tags, item.url.ifBlank { item.id }, "short_drama") }
                .toList()
            if (requestVersion == searchVersion) {
                sources = if (catalog.isNotEmpty()) listOf("短剧百科") else emptyList()
                allResults = matches
                completedSources = 1
                totalSources = 1
                failedSources = 0
                searched = true
                loading = false
                if (catalog.isEmpty()) error = "短剧底座暂无缓存内容，请先打开短剧页面加载目录"
            }
            return@LaunchedEffect
        }

        if (sources.isEmpty()) {
            searchRequested = false
            allResults = emptyList()
            searched = false
            loading = false
            failedSources = 0
            error = "无订阅源，请添加订阅源"
            return@LaunchedEffect
        }

        val requestVersion = searchVersion
        searchHistory = (listOf(keyword) + searchHistory.filterNot { it.equals(keyword, true) }).take(20)
        historyPrefs.edit().putString("items", JSONArray(searchHistory).toString()).apply()
        searchRequested = true
        loading = true
        searched = false
        allResults = emptyList()
        failedSources = 0
        completedSources = 0
        totalSources = 0
        error = ""
        selectedSource = "全部订阅源"
        delay(180)
        try {
            var accumulatedResults = emptyList<SubscriptionMediaResult>()
            SubscriptionSourceRepository.searchCatalogFlow(
                context.applicationContext, keyword, null
            ).collect { update ->
                if (requestVersion == searchVersion) {
                    sources = update.sources
                    if (update.results.isNotEmpty()) {
                        accumulatedResults = (accumulatedResults + update.results)
                            .distinctBy { "${it.resourceName}|${it.siteName}|${it.title.lowercase()}|${it.year}|${it.vodId}" }
                        allResults = accumulatedResults
                    }
                    completedSources = update.completedSources
                    totalSources = update.totalSources
                    failedSources = update.failedSources
                    searched = update.completedSources > 0 || update.isComplete
                    if (update.isComplete) loading = false
                }
            }
        } catch (problem: Throwable) {
            if (problem is kotlinx.coroutines.CancellationException) throw problem
            if (requestVersion == searchVersion) {
                error = problem.message ?: "订阅源搜索失败"
            }
        } finally {
            if (requestVersion == searchVersion) loading = false
        }
    }

    fun submitSearch() {
        val keyword = query.trim()
        if (keyword.isBlank()) {
            error = "请输入影片名称"
            return
        }
        focus.clearFocus()
        error = ""
        pendingSearch = keyword
        searchHistory = (listOf(keyword) + searchHistory.filterNot { it.equals(keyword, true) }).take(20)
        historyPrefs.edit().putString("items", JSONArray(searchHistory).toString()).apply()
        searchVersion += 1
    }

    fun clearSearch() {
        query = ""
        pendingSearch = null
        searchVersion += 1
        searchRequested = false
        allResults = emptyList()
        loading = false
        searched = false
        failedSources = 0
        completedSources = 0
        totalSources = 0
        error = ""
        selectedSource = "全部订阅源"
        focus.clearFocus()
    }

    Column(
        modifier.fillMaxSize().background(SearchBg).statusBarsPadding()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val glassShape = RoundedCornerShape(50)
            val glassBack = if (backdrop != null) Modifier.drawBackdrop(
                backdrop = backdrop, shape = { glassShape },
                effects = { vibrancy(); blur(8.dp.toPx()); lens(10.dp.toPx(), 12.dp.toPx()) },
                highlight = { Highlight.Default.copy(alpha = 0.58f) },
                shadow = { Shadow(alpha = 0.14f) },
                innerShadow = { InnerShadow(radius = 5.dp, alpha = 0.08f) },
                onDrawSurface = { drawRect(Color.White.copy(alpha = 0.18f)) }
            ) else Modifier.background(AppThemeCardSurface)
            Box(
                Modifier.size(42.dp).then(glassBack).border(1.dp, Color.White.copy(alpha = 0.55f), glassShape)
                    .clip(glassShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = SearchInk, modifier = Modifier.size(21.dp)) }
            Spacer(Modifier.width(9.dp))
            Row(
                Modifier.weight(1f).height(46.dp).then(glassBack).border(1.dp, Color.White.copy(alpha = 0.55f), glassShape)
                    .clip(glassShape).padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = TextStyle(color = SearchInk, fontSize = 14.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { submitSearch() }),
                    decorationBox = { inner ->
                        Box {
                            if (query.isEmpty()) Text("搜索影片", color = SearchMuted, fontSize = 12.sp)
                            inner()
                        }
                    }
                )
                if (query.isNotEmpty()) Text("×", Modifier.clickable { clearSearch() }.padding(end = 8.dp), color = SearchMuted, fontSize = 20.sp)
                Box(Modifier.width(1.dp).height(21.dp).background(AppThemeOutline))
                Text("搜索", Modifier.clickable { submitSearch() }.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    color = AppThemeAccent.value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (loading) {
            WaveSearchProgress(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(7.dp))
        } else {
            Spacer(Modifier.fillMaxWidth().height(7.dp))
        }

        Row(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Show source cards only after a search has actually started. Keep the all-sources
            // option visible while searching, then add only sources with returned results.
            if (searchRequested) {
                Column(
                    Modifier.width(112.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp))
                        .background(AppThemeCardSurface).padding(vertical = 8.dp)
                ) {
                    Text(
                        "订阅源",
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        color = SearchMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyColumn(Modifier.fillMaxSize()) {
                        item {
                            SourceFilterItem("全部订阅源", selectedSource == "全部订阅源") {
                                selectedSource = "全部订阅源"
                            }
                        }
                        items(allResults.map { it.resourceName }.distinct(), key = { it }) { source ->
                            SourceFilterItem(source, selectedSource == source) {
                                // Filter the completed result set locally; do not issue another request.
                                selectedSource = source
                            }
                        }
                    }
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (searched && !loading) {
                    Text("已完成", Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 7.dp), color = SearchMuted, fontSize = 10.sp, textAlign = TextAlign.End)
                }
                when {
                    error.isNotBlank() -> SearchEmptyState(error)
                    loading && results.isEmpty() -> SearchEmptyState("已完成 $completedSources/$totalSources 个采集站，正在继续搜索…")
                    !searched && query.isBlank() -> SearchDiscoveryPanel(
                        history = searchHistory,
                        hotSearches = hotSearches,
                        hotLoading = hotLoading,
                        onSearch = { term ->
                            query = term
                            pendingSearch = term
                            searchHistory = (listOf(term) + searchHistory.filterNot { it.equals(term, true) }).take(20)
                            historyPrefs.edit().putString("items", JSONArray(searchHistory).toString()).apply()
                            searchVersion += 1
                        },
                        onDeleteHistory = { term ->
                            searchHistory = searchHistory.filterNot { it == term }
                            historyPrefs.edit().putString("items", JSONArray(searchHistory).toString()).apply()
                        },
                        onClearHistory = {
                            searchHistory = emptyList()
                            historyPrefs.edit().remove("items").apply()
                        }
                    )
                    !searched -> SearchEmptyState("输入影片名称，点击搜索或按回车开始搜索")
                    results.isEmpty() -> SearchEmptyState(
                        if (failedSources > 0) "没有找到影视结果，部分节点搜索失败或超时"
                        else "没有找到相关影视"
                    )
                    else -> LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        items(results, key = { "${it.resourceName}|${it.siteName}|${it.vodId}|${it.title}" }) { item ->
                            SubscriptionResultCard(item) { displayTitle, displayPoster ->
                                focus.clearFocus()
                                onOpenDetail(item, displayTitle, displayPoster ?: item.poster)
                            }
                        }
                        if (loading) item {
                            Text(
                                "已返回结果，正在继续搜索：$completedSources/$totalSources 个采集站完成",
                                Modifier.fillMaxWidth().padding(8.dp),
                                color = SearchMuted,
                                fontSize = 10.sp
                            )
                        }
                        if (!loading && failedSources > 0) item {
                            Text(
                                "$failedSources 个采集站请求失败或超时",
                                Modifier.fillMaxWidth().padding(8.dp),
                                color = SearchMuted,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchDiscoveryPanel(
    history: List<String>,
    hotSearches: List<String>,
    hotLoading: Boolean,
    onSearch: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (history.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(AppThemeCardSurface).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("搜索记录", Modifier.weight(1f), color = SearchInk, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("清空", Modifier.clickable(onClick = onClearHistory).padding(4.dp), color = SearchMuted, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
                history.forEach { term ->
                    Row(Modifier.fillMaxWidth().clickable { onSearch(term) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("◷", color = SearchMuted, fontSize = 13.sp)
                        Text(term, Modifier.weight(1f).padding(start = 8.dp), color = SearchInk, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("×", Modifier.clickable { onDeleteHistory(term) }.padding(horizontal = 7.dp), color = SearchMuted, fontSize = 17.sp)
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(AppThemeCardSurface).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("搜索热榜", Modifier.weight(1f), color = SearchInk, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(if (hotLoading) "更新中" else "实时热门", color = SearchMuted, fontSize = 10.sp)
                }
                Spacer(Modifier.height(8.dp))
                when {
                    hotSearches.isNotEmpty() -> hotSearches.forEachIndexed { index, term ->
                        Row(Modifier.fillMaxWidth().clickable { onSearch(term) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${index + 1}", Modifier.width(22.dp), color = if (index < 3) SearchAccent else SearchMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(term, Modifier.weight(1f), color = SearchInk, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    hotLoading -> Text("正在获取热门影视…", color = SearchMuted, fontSize = 11.sp)
                    else -> Text("暂时无法获取热榜，请稍后重试", color = SearchMuted, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun WaveSearchProgress(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "search-wave")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "wave-phase"
    )
    Canvas(modifier.clip(RoundedCornerShape(50)).background(AppThemeAccentContainer)) {
        val mid = size.height / 2f
        val amp = size.height * 0.34f
        val path = Path()
        for (i in 0..size.width.toInt() step 2) {
            val x = i.toFloat()
            val y = mid + sin(x / size.width * 4.0 * PI + phase).toFloat() * amp
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, SearchAccent, style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.height * 0.65f))
    }
}

@Composable
private fun SourceFilterItem(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 2.dp).clip(RoundedCornerShape(9.dp))
            .background(if (selected) AppThemeAccentContainer else Color.Transparent).clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(3.dp).height(17.dp).clip(RoundedCornerShape(3.dp)).background(if (selected) SearchAccent else Color.Transparent))
        Text(title, Modifier.weight(1f).padding(start = 6.dp), color = if (selected) SearchAccent else SearchInk,
            fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SearchEmptyState(message: String) {
    Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
        Text(message, color = SearchMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

private data class ConfiguredPoster(val title: String, val poster: String?)

private suspend fun resolveConfiguredPoster(context: android.content.Context, item: SubscriptionMediaResult): ConfiguredPoster =
    withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("guangmu_resource_configs", android.content.Context.MODE_PRIVATE)
        val doubanEnabled = prefs.getBoolean("douban_enabled", true)
        val tmdbEnabled = prefs.getBoolean("tmdb_enabled", false) && !doubanEnabled
        if (doubanEnabled) {
            runCatching {
                val queryUrl = "https://m.douban.com/rexxar/api/v2/search".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("q", item.title).addQueryParameter("start", "0")
                    .addQueryParameter("count", "20").addQueryParameter("cat", "1002").build()
                val json = searchImageClient(context).newCall(Request.Builder().url(queryUrl)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36")
                    .header("Referer", "https://m.douban.com/search/?q=${java.net.URLEncoder.encode(item.title, "UTF-8")}")
                    .header("X-Requested-With", "XMLHttpRequest").header("Accept", "application/json").build()).execute().use {
                    if (!it.isSuccessful) JSONObject() else JSONObject(it.body?.string().orEmpty())
                }
                val subjects = json.optJSONArray("subjects")
                    ?: json.optJSONObject("subjects")?.optJSONArray("items")
                    ?: json.optJSONArray("items") ?: JSONArray()
                val match = (0 until subjects.length()).mapNotNull { subjects.optJSONObject(it) }
                    .map { it.optJSONObject("target") ?: it }
                    .firstOrNull { target ->
                        val title = target.optString("title").ifBlank { target.optString("name") }
                        title.equals(item.title, true) || title.contains(item.title, true) || item.title.contains(title, true)
                    }
                if (match != null) {
                    val pic = match.optJSONObject("pic")
                    val coverObject = match.optJSONObject("cover")
                    val image = listOf(
                        match.optString("cover_url"),
                        match.optString("cover"),
                        pic?.optString("url").orEmpty(),
                        pic?.optString("large").orEmpty(),
                        pic?.optString("normal").orEmpty(),
                        coverObject?.optString("url").orEmpty(),
                        match.optString("image"),
                        match.optString("img")
                    ).firstOrNull { it.startsWith("http://") || it.startsWith("https://") || it.startsWith("//") }
                        ?.let { if (it.startsWith("//")) "https:$it" else it }
                    ConfiguredPoster(match.optString("title").ifBlank { item.title }, image ?: item.poster)
                } else ConfiguredPoster(item.title, item.poster)
            }.getOrDefault(ConfiguredPoster(item.title, item.poster))
        } else if (tmdbEnabled) {
            runCatching {
                val base = prefs.getString("tmdb_custom_base", "").orEmpty().trim().trimEnd('/').ifBlank { "https://api.ayougm.cn" }
                val apiBase = if (base.endsWith("/3")) base else "$base/3"
                val url = "$apiBase/search/multi".toHttpUrlOrNull()!!.newBuilder()
                    .addQueryParameter("query", item.title).addQueryParameter("language", "zh-CN")
                    .addQueryParameter("include_adult", "false").apply {
                        prefs.getString("tmdb_custom_key", "").orEmpty().trim().takeIf { it.isNotBlank() }?.let { addQueryParameter("api_key", it) }
                    }.build()
                val json = searchImageClient(context).newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use {
                    if (!it.isSuccessful) JSONObject() else JSONObject(it.body?.string().orEmpty())
                }
                val results = json.optJSONArray("results") ?: JSONArray()
                val match = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
                    .filter { it.optString("media_type") == "movie" || it.optString("media_type") == "tv" }
                    .firstOrNull { result ->
                        val title = result.optString("title").ifBlank { result.optString("name") }
                        title.equals(item.title, true) || title.contains(item.title, true) || item.title.contains(title, true)
                    }
                if (match != null) {
                    val title = match.optString("title").ifBlank { match.optString("name") }.ifBlank { item.title }
                    val imagePath = match.optString("poster_path")
                    val image = imagePath.takeIf { it.startsWith("/") }?.let {
                        val base = prefs.getString("tmdb_custom_base", "").orEmpty().trim().trimEnd('/')
                            .ifBlank { "https://api.ayougm.cn" }
                        "${base.removeSuffix("/3")}/image/t/p/w342$it"
                    }
                    ConfiguredPoster(title, image ?: item.poster)
                } else ConfiguredPoster(item.title, item.poster)
            }.getOrDefault(ConfiguredPoster(item.title, item.poster))
        } else ConfiguredPoster(item.title, item.poster)
    }

@Composable
private fun SubscriptionResultCard(item: SubscriptionMediaResult, onClick: (String, String?) -> Unit) {
    val context = LocalContext.current
    val posterCacheKey = remember(item) { "${item.resourceName}|${item.siteName}|${item.title}|${item.year}|${item.vodId}" }
    var display by remember(posterCacheKey) {
        mutableStateOf(resolvedSearchPosters[posterCacheKey] ?: ConfiguredPoster(item.title, item.poster))
    }
    LaunchedEffect(posterCacheKey) {
        resolvedSearchPosters[posterCacheKey]?.let {
            display = it
        } ?: run {
            val resolved = resolveConfiguredPoster(context.applicationContext, item)
            display = resolved
            if (!resolved.poster.isNullOrBlank()) resolvedSearchPosters.putIfAbsent(posterCacheKey, resolved)
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(AppThemeCardSurface)
            .border(1.dp, AppThemeOutline, RoundedCornerShape(13.dp)).clickable { onClick(display.title, display.poster) }.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SearchPoster(display.poster)
        Column(Modifier.weight(1f).padding(start = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(display.title, color = SearchInk, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(item.year, item.remarks, if (item.mediaType == "tv") "剧集" else "影视").filter { it.isNotBlank() }.joinToString(" · "),
                color = SearchMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("来源：${item.resourceName} / ${item.siteName}", color = SearchAccent, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SearchPoster(url: String?) {
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf(url?.let(SearchPosterBitmapCache::get)) }
    LaunchedEffect(url) {
        if (bitmap == null && !url.isNullOrBlank()) {
            bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    searchImageClient(context).newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36").header("Referer", "https://m.douban.com/").header("Accept", "image/avif,image/webp,image/*,*/*;q=0.8").cacheControl(okhttp3.CacheControl.Builder().maxAge(7, TimeUnit.DAYS).build()).build()).execute().use { response ->
                        if (response.isSuccessful) response.body?.byteStream()?.use(BitmapFactory::decodeStream) else null
                    }
                }.getOrNull()?.also { SearchPosterBitmapCache.put(url, it) }
            }
        }
    }
    Box(
        Modifier.size(width = 62.dp, height = 88.dp).clip(RoundedCornerShape(8.dp)).background(AppThemeFieldSurface)
            .border(1.dp, AppThemeOutline, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (bitmap == null) Text("暂无海报", color = SearchMuted, fontSize = 9.sp)
    }
}
