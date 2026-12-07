package com.bin624.reeds.ui.drama

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.bin624.reeds.ui.profile.AppThemeDark
import com.bin624.reeds.ui.profile.AppThemeFieldSurface
import com.bin624.reeds.ui.profile.AppThemeMutedColor
import com.bin624.reeds.ui.profile.AppThemePageBackground
import com.bin624.reeds.ui.profile.AppThemeTextColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

private const val SHORT_DRAMA_LIST = "https://duanjubaike.cn/drama/list"

private data class ShortDramaItem(
    val id: String,
    val title: String,
    val poster: String,
    val rating: String,
    val tags: String,
    val badge: String,
    val url: String
)

private object ShortDramaImages {
    private val cache = ConcurrentHashMap<String, Bitmap>()
    fun get(url: String): Bitmap? = cache[url]
    fun put(url: String, bitmap: Bitmap) { if (cache.size > 80) cache.clear(); cache[url] = bitmap }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ShortDramaScreen(modifier: Modifier = Modifier, isActive: Boolean = true) {
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<ShortDramaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var reloadKey by remember { mutableIntStateOf(0) }
    val featured = remember(items) { items.take(8) }
    val pagerState = rememberPagerState(pageCount = { featured.size })

    LaunchedEffect(isActive, reloadKey) {
        if (!isActive || items.isNotEmpty()) return@LaunchedEffect
        loading = true
        error = ""
        delay(15000)
        if (items.isEmpty() && loading) {
            loading = false
            error = "短剧列表加载超时，请点击重试"
        }
    }

    LaunchedEffect(items.size, reloadKey) {
        if (items.size < 2) return@LaunchedEffect
        while (true) {
            delay(5000)
            if (featured.isNotEmpty()) pagerState.animateScrollToPage((pagerState.currentPage + 1) % featured.size)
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
                    Text("点击重新加载", Modifier.padding(top = 12.dp).clip(RoundedCornerShape(20.dp))
                        .background(AppThemeAccent.value).clickable { reloadKey++ }
                        .padding(horizontal = 18.dp, vertical = 9.dp), color = Color.White, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(horizontal = 18.dp)) {
                        Text("精选短剧", color = AppThemeTextColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("发现正在热播的短剧作品", color = AppThemeMutedColor, fontSize = 11.sp)
                    }
                }
                if (featured.isNotEmpty()) {
                    item {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier.fillMaxWidth().height(218.dp)
                        ) { page ->
                            val item = featured[page]
                            ShortDramaFeaturedCard(item) {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) }
                            }
                        }
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("热门推荐", color = AppThemeTextColor, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("${items.size} 部", color = AppThemeMutedColor, fontSize = 11.sp)
                    }
                }
                items(items, key = { it.id }) { item ->
                    ShortDramaListCard(item, Modifier.padding(horizontal = 18.dp)) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) }
                    }
                }
            }
        }

        // The source page is used only as a catalog transport. The visible interface is native Compose.
        if (isActive && items.isEmpty()) AndroidView(
            modifier = Modifier.size(1.dp).alpha(0f),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    tag = reloadKey
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadsImagesAutomatically = false
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            loading = true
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
                                    if (!m || u.pathname === location.pathname || /\\.(css|js|png|jpg|jpeg|webp|svg)$/i.test(u.pathname) || seen.has(m[1])) continue;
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
                                    val array = org.json.JSONArray(decoded)
                                    val parsed = buildList {
                                        for (index in 0 until array.length()) {
                                            val row = array.optJSONObject(index) ?: continue
                                            val title = row.optString("title").trim()
                                            if (title.isBlank()) continue
                                            add(ShortDramaItem(
                                                id = row.optString("id"), title = title,
                                                poster = row.optString("poster"), rating = row.optString("rating"),
                                                tags = row.optString("tags"), badge = row.optString("badge"),
                                                url = row.optString("url")
                                            ))
                                        }
                                    }
                                    if (parsed.isNotEmpty()) {
                                        items = parsed
                                        error = ""
                                    } else if (items.isEmpty()) {
                                        error = "暂时没有获取到短剧列表，请点击重试"
                                    }
                                }.onFailure { if (items.isEmpty()) error = "短剧列表解析失败，请点击重试" }
                                loading = false
                            }
                        }
                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, webError: WebResourceError?) {
                            if (request?.isForMainFrame == true && items.isEmpty()) {
                                loading = false
                                error = "短剧数据加载失败，请检查网络"
                            }
                        }
                    }
                    loadUrl(SHORT_DRAMA_LIST)
                }
            },
            update = { view ->
                if (view.tag != reloadKey) {
                    view.tag = reloadKey
                    loading = true
                    view.reload()
                }
            },
            onRelease = { view ->
                view.stopLoading()
                view.destroy()
            }
        )
    }
}

@Composable
private fun ShortDramaFeaturedCard(item: ShortDramaItem, onClick: () -> Unit) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(AppThemeFieldSurface).clickable(onClick = onClick)) {
        ShortDramaPoster(item.poster, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))))
        Column(Modifier.align(Alignment.BottomStart).padding(17.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (item.badge.isNotBlank()) Text(item.badge, Modifier.clip(RoundedCornerShape(6.dp)).background(AppThemeAccent.value)
                .padding(horizontal = 7.dp, vertical = 3.dp), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
            Text(item.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(item.rating.takeIf { it.isNotBlank() }?.let { "评分 $it" }, item.tags).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                color = Color.White.copy(alpha = 0.82f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ShortDramaListCard(item: ShortDramaItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().height(116.dp).clip(RoundedCornerShape(16.dp))
        .background(AppThemeCardSurface).clickable(onClick = onClick).padding(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShortDramaPoster(item.poster, Modifier.width(72.dp).fillMaxHeight().clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f).padding(start = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.title, color = AppThemeTextColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.rating.isNotBlank()) Text("评分 ${item.rating}", color = AppThemeAccent.value, fontSize = 10.sp)
            Text(item.tags.ifBlank { "短剧推荐" }, color = AppThemeMutedColor, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text("›", color = AppThemeMutedColor, fontSize = 23.sp, modifier = Modifier.padding(horizontal = 5.dp))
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
                    connection.connectTimeout = 7000
                    connection.readTimeout = 9000
                    connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/122.0 Mobile Safari/537.36")
                    try { connection.inputStream.use { BitmapFactory.decodeStream(it) } }
                    finally { connection.disconnect() }
                }.getOrNull()?.also { ShortDramaImages.put(url, it) }
            }
        }
    }
    Box(modifier.background(AppThemeFieldSurface), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap!!.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("短剧", color = AppThemeMutedColor, fontSize = 10.sp)
    }
}
