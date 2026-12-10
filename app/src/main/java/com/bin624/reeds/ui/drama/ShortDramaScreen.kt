package com.bin624.reeds.ui.drama

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bin624.reeds.ui.profile.AppThemeAccent
import com.bin624.reeds.ui.profile.AppThemeCardSurface
import com.bin624.reeds.ui.profile.AppThemeFieldSurface
import com.bin624.reeds.ui.profile.AppThemeMutedColor
import com.bin624.reeds.ui.profile.AppThemePageBackground
import com.bin624.reeds.ui.profile.AppThemeTextColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

private const val SHORT_DRAMA_LIST = "https://duanjubaike.cn/drama/list"
internal const val SHORT_DRAMA_PREFS = "guangmu_short_drama_cache"
private const val SHORT_DRAMA_CACHE_TTL = 7L * 24L * 60L * 60L * 1000L

data class ShortDramaItem(
    val id: String,
    val title: String,
    val poster: String,
    val rating: String,
    val tags: String,
    val badge: String,
    val url: String
)

private object ShortDramaCatalogMemory {
    @Volatile var snapshot: Pair<List<ShortDramaItem>, Long>? = null
}

private object ShortDramaImages {
    private val cache = ConcurrentHashMap<String, Bitmap>()
    fun get(url: String): Bitmap? = cache[url]
    fun put(url: String, bitmap: Bitmap) {
        if (cache.size > 80) cache.clear()
        cache[url] = bitmap
    }
}

internal fun readShortDramaCache(context: android.content.Context): Pair<List<ShortDramaItem>, Long> {
    ShortDramaCatalogMemory.snapshot?.let { if (it.first.isNotEmpty()) return it }
    val prefs = context.getSharedPreferences(SHORT_DRAMA_PREFS, android.content.Context.MODE_PRIVATE)
    val updatedAt = prefs.getLong("updated_at", 0L)
    val raw = prefs.getString("items", "[]").orEmpty()
    val parsed = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val row = array.optJSONObject(index) ?: continue
                val title = row.optString("title").trim()
                if (title.isBlank()) continue
                add(
                    ShortDramaItem(
                        id = row.optString("id").ifBlank { row.optString("url") },
                        title = title,
                        poster = row.optString("poster"),
                        rating = row.optString("rating"),
                        tags = row.optString("tags"),
                        badge = row.optString("badge"),
                        url = row.optString("url")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
    return (parsed to updatedAt).also { ShortDramaCatalogMemory.snapshot = it }
}


private fun stripShortDramaMarkup(value: String): String {
    val withoutScripts = value.replace(Regex("(?is)<script\\b.*?</script>|<style\\b.*?</style>"), "")
    return android.text.Html.fromHtml(withoutScripts, android.text.Html.FROM_HTML_MODE_LEGACY)
        .toString().replace(Regex("\\s+"), " ").trim()
}

private fun parseShortDramaCatalog(html: String): List<ShortDramaItem> {
    val flags = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    val cardPattern = Regex(
        """<a\\b[^>]*href\\s*=\\s*["'](?:https?://(?:www\\.)?duanjubaike\\.cn)?/drama/(\\d+)(?:[?#][^"']*)?["'][^>]*>(.*?)</a>""",
        flags
    )
    val titlePattern = Regex("""<h3\\b[^>]*>(.*?)</h3>""", flags)
    val imagePattern = Regex("""<img\\b[^>]*?\\bsrc\\s*=\\s*["']([^"']+)["']""", flags)
    val tagContainerPattern = Regex(
        """<div\\b[^>]*class\\s*=\\s*["'][^"']*mt-2[^"']*flex-wrap[^"']*["'][^>]*>(.*?)</div>""",
        flags
    )
    val spanPattern = Regex("""<span\\b[^>]*>(.*?)</span>""", flags)
    val ratingPattern = Regex("""(?<!\\d)([0-9]\\.[0-9])(?!\\d)""")
    val seen = HashSet<String>()
    return buildList {
        cardPattern.findAll(html).forEach { match ->
            val id = match.groupValues[1]
            if (!seen.add(id)) return@forEach
            val card = match.groupValues[2]
            val titleMarkup = titlePattern.find(card)?.groupValues?.get(1) ?: return@forEach
            val title = stripShortDramaMarkup(titleMarkup)
            if (title.isBlank()) return@forEach
            val poster = imagePattern.find(card)?.groupValues?.get(1).orEmpty()
                .replace("&amp;", "&")
            val text = stripShortDramaMarkup(card)
            val rating = ratingPattern.find(text)?.groupValues?.get(1).orEmpty()
            val tagMarkup = tagContainerPattern.find(card)?.groupValues?.get(1).orEmpty()
            val tags = spanPattern.findAll(tagMarkup)
                .map { stripShortDramaMarkup(it.groupValues[1]) }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" · ")
                .take(48)
            add(
                ShortDramaItem(
                    id = id,
                    title = title,
                    poster = poster,
                    rating = rating,
                    tags = tags,
                    badge = if (text.contains("爆火")) "爆火" else "",
                    url = "https://duanjubaike.cn/drama/$id"
                )
            )
        }
    }.take(80)
}

private fun fetchShortDramaCatalog(url: String): List<ShortDramaItem> {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.instanceFollowRedirects = true
    connection.connectTimeout = 4_000
    connection.readTimeout = 8_000
    connection.requestMethod = "GET"
    connection.setRequestProperty(
        "User-Agent",
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36"
    )
    connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")
    connection.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
    connection.setRequestProperty("Referer", "https://duanjubaike.cn/")
    return try {
        val status = connection.responseCode
        if (status !in 200..299) {
            throw IllegalStateException("短剧站点请求失败（HTTP $status）")
        }
        val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        parseShortDramaCatalog(html)
    } finally {
        connection.disconnect()
    }
}

private fun writeShortDramaCache(context: android.content.Context, items: List<ShortDramaItem>) {
    ShortDramaCatalogMemory.snapshot = items to System.currentTimeMillis()
    val array = JSONArray()
    items.forEach { item ->
        array.put(
            JSONObject()
                .put("id", item.id)
                .put("title", item.title)
                .put("poster", item.poster)
                .put("rating", item.rating)
                .put("tags", item.tags)
                .put("badge", item.badge)
                .put("url", item.url)
        )
    }
    context.getSharedPreferences(SHORT_DRAMA_PREFS, android.content.Context.MODE_PRIVATE)
        .edit()
        .putString("items", array.toString())
        .putLong("updated_at", System.currentTimeMillis())
        .apply()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ShortDramaScreen(
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    onSearch: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val cache = remember(context) { readShortDramaCache(context.applicationContext) }
    var items by remember { mutableStateOf(cache.first) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var reloadKey by remember { mutableIntStateOf(0) }
    var retried by remember { mutableStateOf(false) }
    var shouldFetch by remember {
        mutableStateOf(
            cache.first.isEmpty() ||
                cache.second <= 0L ||
                System.currentTimeMillis() - cache.second >= SHORT_DRAMA_CACHE_TTL
        )
    }
    val visibleItems = remember(items) { items.take(15) }
    val featured = remember(visibleItems) { visibleItems.take(6) }
    val pagerState = rememberPagerState(pageCount = { featured.size })

    val configuredList = remember(context) {
        context.getSharedPreferences("guangmu_resource_configs", android.content.Context.MODE_PRIVATE)
            .getString("short_drama_base", SHORT_DRAMA_LIST).orEmpty().trim().ifBlank { SHORT_DRAMA_LIST }
    }
    val nativeListSource = remember(configuredList) {
        runCatching { URL(configuredList).host.lowercase() == "duanjubaike.cn" ||
            URL(configuredList).host.lowercase() == "www.duanjubaike.cn" }.getOrDefault(false)
    }

    LaunchedEffect(shouldFetch, reloadKey, nativeListSource) {
        if (!shouldFetch || !nativeListSource) return@LaunchedEffect
        loading = items.isEmpty()
        error = ""
        val fetched = runCatching {
            withContext(Dispatchers.IO) { fetchShortDramaCatalog(configuredList) }
        }
        fetched.onSuccess { parsed ->
            if (parsed.isNotEmpty()) {
                items = parsed
                retried = false
                writeShortDramaCache(context.applicationContext, parsed)
                error = ""
            } else if (items.isEmpty()) {
                error = "暂时没有获取到短剧列表，请点击重试"
            }
        }.onFailure { problem ->
            if (items.isEmpty()) {
                error = problem.message ?: "短剧列表加载失败，请检查网络后重试"
            }
        }
        loading = false
        shouldFetch = false
    }

    // Preserve the WebView fallback timeout only for user-configured non-duanjubaike sources.
    LaunchedEffect(isActive, shouldFetch, reloadKey, nativeListSource) {
        if (!shouldFetch || nativeListSource) return@LaunchedEffect
        loading = items.isEmpty()
        error = ""
        delay(20000)
        if (shouldFetch && !nativeListSource) {
            loading = false
            if (items.isEmpty()) error = "短剧列表加载超时，请点击重试"
            shouldFetch = false
        }
    }

    LaunchedEffect(items.size, isActive) {
        if (items.size < 2 || !isActive) return@LaunchedEffect
        while (true) {
            delay(5000)
            if (featured.isNotEmpty()) {
                pagerState.animateScrollToPage((pagerState.currentPage + 1) % featured.size)
            }
        }
    }

    Box(modifier.fillMaxSize().background(AppThemePageBackground)) {
        if (items.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (loading) {
                    CircularProgressIndicator(color = AppThemeAccent.value, strokeWidth = 2.5.dp)
                    Text("正在加载短剧推荐", color = AppThemeMutedColor, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
                } else {
                    Text(if (error.isBlank()) "短剧内容暂未加载" else error, color = AppThemeTextColor, fontSize = 13.sp)
                    Text(
                        "点击重新加载",
                        Modifier.padding(top = 12.dp).clip(RoundedCornerShape(20.dp))
                            .background(AppThemeAccent.value)
                            .clickable {
                                error = ""
                                shouldFetch = true
                                loading = true
                                reloadKey++
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 124.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                if (featured.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 2.dp),
                            pageSpacing = 11.dp,
                            modifier = Modifier.fillMaxWidth().height(214.dp)
                        ) { page ->
                            val item = featured[page]
                            ShortDramaFeaturedCard(item) { onSearch(item.title) }
                        }
                    }
                }
                items(visibleItems.drop(6), key = { it.id }) { item ->
                    ShortDramaGridCard(item) { onSearch(item.title) }
                }
            }
        }

        // A cached catalog is rendered immediately. The hidden WebView is only mounted for an
        // initial load, an expired cache refresh, or an explicit retry.
        if (shouldFetch && !nativeListSource) {
            AndroidView(
                modifier = Modifier.size(1.dp).alpha(0f),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        tag = reloadKey
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                        settings.loadsImagesAutomatically = false
                        settings.blockNetworkImage = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                if (items.isEmpty()) loading = true
                                error = ""
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                val script = """
                                    (function() {
                                      const links = Array.from(document.querySelectorAll('a[href]'));
                                      const seen = new Set();
                                      const out = [];
                                      for (const a of links) {
                                        let u;
                                        try { u = new URL(a.href, location.href); } catch(e) { continue; }
                                        const m = u.pathname.match(/^\/drama\/(\d+)\/?$/);
                                        if (!m || u.pathname === location.pathname || /\.(css|js|png|jpg|jpeg|webp|svg)$/i.test(u.pathname) || seen.has(m[1])) continue;
                                        let node = a, chosen = null;
                                        for (let depth = 0; depth < 6 && node; depth++, node = node.parentElement) {
                                          const img = node.querySelector('img');
                                          const heading = node.querySelector('h1,h2,h3,h4,h5');
                                          const title = (heading ? heading.innerText : a.innerText).trim();
                                          if (img && title) { chosen = {node: node, img: img, title: title}; break; }
                                        }
                                        if (!chosen) continue;
                                        const text = (chosen.node.innerText || '').replace(/\s+/g, ' ').trim();
                                        const image = chosen.img.getAttribute('data-src') || chosen.img.getAttribute('data-original') || chosen.img.getAttribute('data-lazy-src') || chosen.img.currentSrc || chosen.img.src || '';
                                        const rating = (text.match(/(?:^|\s)([0-9]\.[0-9])(?:\s|$)/) || [])[1] || '';
                                        const badge = text.includes('爆火') ? '爆火' : '';
                                        const tags = text.replace(chosen.title, '').replace(rating, '').replace(badge, '').trim().slice(0, 48);
                                        out.push({id:m[1], title:chosen.title, poster:image, rating:rating, badge:badge, tags:tags, url:u.href});
                                      }
                                      return JSON.stringify(out);
                                    })();
                                """.trimIndent()
                                view?.evaluateJavascript(script) { raw ->
                                    runCatching {
                                        val decoded = org.json.JSONTokener(raw).nextValue() as? String ?: "[]"
                                        val array = JSONArray(decoded)
                                        val parsed = buildList {
                                            for (index in 0 until array.length()) {
                                                val row = array.optJSONObject(index) ?: continue
                                                val title = row.optString("title").trim()
                                                if (title.isBlank()) continue
                                                add(
                                                    ShortDramaItem(
                                                        id = row.optString("id"),
                                                        title = title,
                                                        poster = row.optString("poster"),
                                                        rating = row.optString("rating"),
                                                        tags = row.optString("tags"),
                                                        badge = row.optString("badge"),
                                                        url = row.optString("url")
                                                    )
                                                )
                                            }
                                        }
                                        if (parsed.isNotEmpty()) {
                                            items = parsed
                                            retried = false
                                            writeShortDramaCache(context.applicationContext, parsed)
                                            error = ""
                                        } else if (items.isEmpty()) {
                                            error = "暂时没有获取到短剧列表，请点击重试"
                                        }
                                    }.onFailure {
                                        if (items.isEmpty()) error = "短剧列表解析失败，请点击重试"
                                    }
                                    loading = false
                                    shouldFetch = false
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                webError: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    loading = false
                                    if (items.isEmpty() && !retried) {
                                        retried = true
                                        reloadKey++
                                    } else {
                                        if (items.isEmpty()) error = "短剧数据加载失败，请检查网络"
                                        shouldFetch = false
                                    }
                                }
                            }
                        }
                        loadUrl(configuredList)
                    }
                },
                update = { view ->
                    if (view.tag != reloadKey) {
                        view.tag = reloadKey
                        view.reload()
                    }
                },
                onRelease = { view ->
                    view.stopLoading()
                    view.destroy()
                }
            )
        }

        if (items.isNotEmpty() && shouldFetch && loading) {
            Row(
                Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 18.dp)
                    .clip(RoundedCornerShape(12.dp)).background(AppThemeCardSurface.copy(alpha = 0.92f))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.5.dp, color = AppThemeAccent.value)
                Spacer(Modifier.width(6.dp))
                Text("更新中", color = AppThemeMutedColor, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun ShortDramaFeaturedCard(item: ShortDramaItem, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp))
            .background(AppThemeFieldSurface).clickable(onClick = onClick)
    ) {
        ShortDramaPoster(item.poster, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))))
        Column(
            Modifier.align(Alignment.BottomStart).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (item.badge.isNotBlank()) {
                Text(
                    item.badge,
                    Modifier.clip(RoundedCornerShape(6.dp)).background(AppThemeAccent.value)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(item.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.tags.isNotBlank()) {
                Text(item.tags, color = Color.White.copy(alpha = 0.82f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ShortDramaGridCard(item: ShortDramaItem, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        ShortDramaPoster(item.poster, Modifier.fillMaxWidth().aspectRatio(0.73f).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 8.dp)) {
            Text(
                item.title,
                color = AppThemeTextColor,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
}
    }
}

@Composable
private fun ShortDramaPoster(url: String, modifier: Modifier = Modifier) {
    var bitmap by remember(url) { mutableStateOf(ShortDramaImages.get(url)) }
    LaunchedEffect(url) {
        if (bitmap == null && url.startsWith("http")) {
            bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val connection = URL(url).openConnection() as HttpURLConnection
                    connection.connectTimeout = 5000
                    connection.readTimeout = 7000
                    connection.setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36"
                    )
                    try {
                        connection.inputStream.use { BitmapFactory.decodeStream(it) }
                    } finally {
                        connection.disconnect()
                    }
                }.getOrNull()?.also { ShortDramaImages.put(url, it) }
            }
        }
    }
    Box(modifier.background(AppThemeFieldSurface), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text("短剧", color = AppThemeMutedColor, fontSize = 10.sp)
        }
    }
}
