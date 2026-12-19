package com.bin624.reeds.data.source

import android.content.Context
import android.util.Base64
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.StringReader
import org.xmlpull.v1.XmlPullParser
import java.util.concurrent.TimeUnit

data class SubscriptionSite(
    val name: String,
    val api: String,
    val type: Int,
    val searchable: Boolean,
    val quickSearch: Boolean,
    val key: String = "",
    val ext: String = "",
    val jar: String = "",
    val headers: Map<String, String> = emptyMap(),
    val resourceName: String = name
)

data class SourceEpisode(val name: String, val url: String)

data class SourcePlaybackLine(val siteName: String, val episodes: List<SourceEpisode>, val headers: Map<String, String> = emptyMap())

data class SubscriptionMediaResult(
    val resourceName: String,
    val siteName: String,
    val title: String,
    val year: String,
    val poster: String?,
    val remarks: String,
    val vodId: String,
    val mediaType: String
)

data class SubscriptionMediaSearch(
    val sources: List<String>,
    val results: List<SubscriptionMediaResult>,
    val failedSources: Int
)

data class SubscriptionMediaSearchUpdate(
    val sources: List<String>,
    val results: List<SubscriptionMediaResult>,
    val completedSources: Int,
    val totalSources: Int,
    val failedSources: Int,
    val isComplete: Boolean
)

data class SubscriptionLookupResult(
    val sites: List<SubscriptionSite>,
    val lines: List<SourcePlaybackLine>,
    val unsupportedSites: Int,
    val failedSites: Int = 0,
    val diagnostics: List<String> = emptyList()
)

data class SubscriptionPlaybackUpdate(
    val sites: List<SubscriptionSite>,
    val lines: List<SourcePlaybackLine>,
    val completedSites: Int,
    val totalSites: Int,
    val failedSites: Int,
    val isComplete: Boolean,
    val diagnostics: List<String> = emptyList()
)

data class ResourceTestReport(
    val resourceName: String,
    val connected: Boolean,
    val searched: Boolean,
    val playbackLinkFound: Boolean,
    val message: String,
    val playbackLineCount: Int = 0,
    val playbackEpisodeCount: Int = 0,
    val sampleUrl: String = ""
)

private data class ConfiguredDriveMediaSource(
    val provider: String,
    val scope: String,
    val resourceName: String,
    val root: DriveFolderSelection
)

private data class DrivePlaybackDescriptor(
    val provider: String,
    val scope: String,
    val resourceName: String,
    val siteName: String,
    val title: String,
    val files: List<CloudDriveItem>
)

object SubscriptionSourceRepository {
    @Volatile private var configuredSitesSnapshot: Pair<String, Pair<Long, List<SubscriptionSite>>>? = null
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun loadNodes(address: String): List<SubscriptionSite> = withContext(Dispatchers.IO) {
        val json = getJson(address)
        val sites = json.optJSONArray("sites") ?: return@withContext emptyList()
        val globalJar = json.optString("spider")
        buildList {
            for (index in 0 until sites.length()) {
                val site = sites.optJSONObject(index) ?: continue
                val extValue = site.opt("ext")
                val ext = when (extValue) {
                    is JSONObject, is JSONArray -> extValue.toString()
                    null, JSONObject.NULL -> ""
                    else -> extValue.toString()
                }
                add(
                    SubscriptionSite(
                        name = site.optString("name").ifBlank { "未命名节点 " + (index + 1) },
                        api = site.optString("api").trim(),
                        type = site.optInt("type", -1),
                        searchable = site.optInt("searchable", 1) == 1,
                        quickSearch = site.optInt("quickSearch", 1) == 1,
                        key = site.optString("key").ifBlank { site.optString("name") },
                        ext = ext,
                        jar = site.optString("jar").ifBlank { globalJar },
                        headers = parseSiteHeaders(site)
                    )
                )
            }
        }
    }

    suspend fun testResource(context: Context, resourceId: Long, title: String): ResourceTestReport =
        withContext(Dispatchers.IO) {
            val prefs = context.applicationContext.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
            val array = runCatching { JSONArray(prefs.getString("items", "[]").orEmpty()) }.getOrDefault(JSONArray())
            val resource = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
                .firstOrNull { it.optLong("id") == resourceId }
                ?: return@withContext ResourceTestReport("资源", false, false, false, "找不到这条资源配置")
            val name = resource.optString("name").ifBlank { "未命名资源" }
            if (title.isBlank()) return@withContext ResourceTestReport(name, false, false, false, "请先填写测试影片名称")

            val resourceType = resource.optString("type")
            if (resourceType == "影视资源采集站") {
                val collectorArray = resource.optJSONArray("collectorSites")
                val endpointPairs = if (collectorArray != null && collectorArray.length() > 0) {
                    (0 until collectorArray.length()).mapNotNull { index ->
                        val item = collectorArray.optJSONObject(index) ?: return@mapNotNull null
                        item.optString("name").trim() to item.optString("address").trim()
                    }
                } else {
                    listOf(name to resource.optString("address").trim())
                }
                val sites = endpointPairs.mapIndexedNotNull { index, endpoint ->
                    val api = normalizeResourceApi(endpoint.second) ?: return@mapIndexedNotNull null
                    SubscriptionSite(
                        name = endpoint.first.ifBlank {
                            if (endpointPairs.size == 1) name else "$name · 站点 " + (index + 1)
                        },
                        api = api,
                        type = 0,
                        searchable = true,
                        quickSearch = true,
                        resourceName = name
                    )
                }.take(8)
                if (sites.isEmpty()) {
                    return@withContext ResourceTestReport(name, false, false, false, "没有可用的采集站地址")
                }
                return@withContext try {
                    val outcomes = withTimeoutOrNull(10_000L) {
                        coroutineScope {
                            sites.map { site ->
                                async {
                                    try {
                                        val lines = withTimeoutOrNull(8_500L) {
                                            searchSite(site, title, "", maxResults = 1)
                                        }
                                        (lines != null) to lines.orEmpty()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Throwable) {
                                        false to emptyList()
                                    }
                                }
                            }.awaitAll()
                        }
                    } ?: return@withContext ResourceTestReport(name, false, false, false, "测试超时：采集站响应过慢，请稍后重试")
                    val connected = outcomes.any { it.first }
                    val lines = outcomes.flatMap { it.second }
                    val sample = lines.firstOrNull()?.episodes?.firstOrNull()?.url.orEmpty()
                    ResourceTestReport(
                        resourceName = name,
                        connected = connected,
                        searched = lines.isNotEmpty(),
                        playbackLinkFound = lines.any { it.episodes.isNotEmpty() },
                        message = when {
                            !connected -> "所有采集站连接失败"
                            lines.isEmpty() -> "至少一个采集站连接成功，但未搜索到测试影片"
                            else -> "连接成功，搜索成功并提取到播放线路"
                        },
                        playbackLineCount = lines.size,
                        playbackEpisodeCount = lines.sumOf { it.episodes.size },
                        sampleUrl = sample
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    ResourceTestReport(name, false, false, false, "测试失败：" + (error.message ?: "接口无响应"))
                }
            }

            if (resourceType != "订阅源" && resourceType != "TVBox订阅源") {
                return@withContext ResourceTestReport(name, false, false, false, "当前测试只支持 TVBox 订阅源和影视资源采集站")
            }

            val nodes = try {
                withTimeoutOrNull(4_000L) { loadNodes(resource.optString("address")) }
                    ?: return@withContext ResourceTestReport(name, false, false, false, "订阅配置读取超时：网络响应超过 4 秒")
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Throwable) {
                return@withContext ResourceTestReport(name, false, false, false, "订阅配置读取失败：${error.message ?: "网络错误"}")
            }
            val candidates = nodes.filter {
                !it.isDriveConfigurationNode() && it.searchable &&
                    ((it.type in 0..1 && it.api.startsWith("http", true)) ||
                        (it.type == 3 && it.api.startsWith("csp_", true) && it.jar.isNotBlank()))
            }.take(3)
            if (candidates.isEmpty()) {
                return@withContext ResourceTestReport(name, true, false, false, "订阅配置读取成功，但没有可测试的影视节点")
            }

            // Test at most three representative nodes concurrently; don't serially crawl every
            // provider in a subscription. Stop waiting after a short overall deadline.
            val outcomes = withTimeoutOrNull(7_000L) {
                coroutineScope {
                    candidates.map { site ->
                        async {
                            withTimeoutOrNull(5_000L) {
                                try {
                                    val lines = if (site.type == 3 && site.api.startsWith("csp_", true)) {
                                        TvBoxSpiderRuntime.search(context.applicationContext, site, title)
                                    } else {
                                        searchSite(site, title, "", maxResults = 1)
                                    }
                                    Triple(site, lines, "")
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (error: Throwable) {
                                    Triple(site, emptyList(), error.message ?: "搜索失败")
                                }
                            } ?: Triple(site, emptyList(), "节点测试超时")
                        }
                    }.awaitAll()
                }
            } ?: emptyList()

            val lines = outcomes.firstOrNull { it.second.any { line -> line.episodes.isNotEmpty() } }?.second.orEmpty()
            val searched = outcomes.any { it.second.isNotEmpty() }
            val playbackLine = lines.firstOrNull { it.episodes.isNotEmpty() }
            val errors = outcomes.filter { it.third.isNotBlank() }.take(2).joinToString("；") { "${it.first.name}：${it.third}" }
            val message = when {
                playbackLine != null -> "订阅配置读取成功，样本节点搜索成功并提取到播放链接"
                searched -> "订阅配置读取成功，搜索有结果但没有可播放链接"
                outcomes.isEmpty() -> "订阅配置已读取，节点测试超过 7 秒时限"
                errors.isNotBlank() -> "订阅配置已读取，但样本节点搜索失败：$errors"
                else -> "订阅配置读取成功，样本节点暂未搜索到「$title」"
            }
            ResourceTestReport(
                resourceName = name,
                connected = true,
                searched = searched,
                playbackLinkFound = playbackLine != null,
                message = message,
                playbackLineCount = lines.size,
                playbackEpisodeCount = lines.sumOf { it.episodes.size },
                sampleUrl = playbackLine?.episodes?.firstOrNull()?.url.orEmpty()
            )
        }

    suspend fun search(
        context: Context,
        title: String,
        year: String,
        resourceName: String = "",
        preferredSiteName: String = ""
    ): SubscriptionLookupResult =
        withContext(Dispatchers.IO) {
            val prefs = context.applicationContext.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
            val raw = prefs.getString("items", "[]").orEmpty()
            val sites = withTimeoutOrNull(12_000L) { readConfiguredSites(raw) }
                ?: return@withContext SubscriptionLookupResult(
                    emptyList(), emptyList(), 0, failedSites = 1,
                    diagnostics = listOf("订阅源配置读取超时（12 秒），请检查订阅地址或网络")
                )
            if (sites.isEmpty() || title.isBlank()) {
                return@withContext SubscriptionLookupResult(sites, emptyList(), 0)
            }

            val scopedSites = sites
            val apiSites = scopedSites.filter {
                !it.isDriveConfigurationNode() && it.type in 0..1 &&
                    it.api.startsWith("http", true) && it.searchable
            }
            val spiderSites = scopedSites.filter {
                !it.isDriveConfigurationNode() && it.type == 3 &&
                    it.api.startsWith("csp_", true) && it.jar.isNotBlank() && it.searchable
            }
            val supported = apiSites.toSet() + spiderSites.toSet()
            val unsupported = scopedSites.count {
                it.searchable && !it.isDriveConfigurationNode() && it !in supported
            }
            val searchableNodes = (apiSites.map { it to false } + spiderSites.map { it to true }).take(32)

            // Query every enabled provider concurrently. The provider that produced the
            // tapped search result is ordered first in the final playback list, but must not
            // short-circuit lookup: users still need playback lines from all subscriptions.
            val orderedSearchableNodes = searchableNodes.sortedBy {
                if (it.first.name.equals(preferredSiteName, true)) 0 else 1
            }
            val outcomes = withTimeoutOrNull(18_000L) {
                coroutineScope {
                    orderedSearchableNodes.map { (site, useSpider) ->
                        async {
                            val outcome = withTimeoutOrNull(14_000L) {
                                try {
                                    val found = if (useSpider) {
                                        TvBoxSpiderRuntime.search(context.applicationContext, site, title)
                                    } else {
                                        searchSite(site, title, year)
                                    }
                                    Triple(site, found, "")
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (error: Throwable) {
                                    Triple(site, emptyList(), error.message ?: error.javaClass.simpleName)
                                }
                            }
                            outcome ?: Triple(site, emptyList(), "节点搜索超时（14 秒）")
                        }
                    }.awaitAll()
                }
            } ?: emptyList()

            val orderedOutcomes = outcomes.sortedBy {
                if (it.first.name.equals(preferredSiteName, true)) 0 else 1
            }
            val lines = orderedOutcomes.flatMap { it.second }
            val diagnostics = outcomes.filter { it.second.isEmpty() && it.third.isNotBlank() }
                .take(8)
                .map { "${it.first.name}：${it.third}" }.toMutableList()
            val failed = outcomes.count { it.second.isEmpty() && it.third.isNotBlank() }
            if (outcomes.size < searchableNodes.size) {
                diagnostics.add(0, "搜索达到 18 秒总时限，已停止等待剩余节点")
            }
            SubscriptionLookupResult(
                sites = scopedSites,
                lines = lines,
                unsupportedSites = unsupported,
                failedSites = failed + (if (outcomes.size < searchableNodes.size) searchableNodes.size - outcomes.size else 0),
                diagnostics = diagnostics
            )
        }

    /**
     * Streams each provider's results as soon as that provider finishes.
     * Quick-search providers run first; remaining enabled providers continue afterwards.
     * Concurrency is bounded globally and per host.
     */
    /**
     * Stream playback lines as each provider completes, instead of waiting for every provider.
     */
    fun searchPlaybackFlow(
        context: Context,
        title: String,
        year: String,
        preferredSiteName: String = "",
        preferredDriveVodId: String = ""
    ): Flow<SubscriptionPlaybackUpdate> = channelFlow {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
        val raw = prefs.getString("items", "[]").orEmpty()
        val driveDescriptor = decodeDrivePlaybackDescriptor(preferredDriveVodId)
        send(SubscriptionPlaybackUpdate(emptyList(), emptyList(), 0, 0, 0, false))
        if (title.isBlank()) {
            send(SubscriptionPlaybackUpdate(emptyList(), emptyList(), 0, 0, 0, true))
            return@channelFlow
        }

        val config = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val configuredNames = (0 until config.length()).mapNotNull { config.optJSONObject(it) }
            .filter { it.optBoolean("enabled", true) }
            .filter { it.optString("type") in listOf("订阅源", "TVBox订阅源", "影视资源采集站") }
            .map { it.optString("name").ifBlank { "未命名资源" } }
        val driveSources = loadConfiguredDriveMediaSources(appContext, raw)
        val resourceNames = (configuredNames + driveSources.map { it.resourceName }).distinct()

        val sites = withTimeoutOrNull(15_000L) { readConfiguredSites(raw) }.orEmpty()
        val apiSites = sites.filter {
            !it.isDriveConfigurationNode() && it.type in 0..1 && it.api.startsWith("http", true) && it.searchable
        }
        val spiderSites = sites.filter {
            !it.isDriveConfigurationNode() && it.type == 3 && it.api.startsWith("csp_", true) &&
                it.jar.isNotBlank() && it.searchable
        }
        val searchable = (apiSites.map { it to false } + spiderSites.map { it to true })
            .sortedWith(compareBy<Pair<SubscriptionSite, Boolean>>(
                { if (it.first.name.equals(preferredSiteName, true)) 0 else 1 },
                { if (it.first.quickSearch) 0 else 1 }
            )).take(40)
        val total = searchable.size + if (driveDescriptor != null) 1 else 0
        val globalLimit = Semaphore(16)
        val hostLimits = ConcurrentHashMap<String, Semaphore>()
        val allLines = java.util.Collections.synchronizedList(mutableListOf<SourcePlaybackLine>())
        val diagnostics = java.util.Collections.synchronizedList(mutableListOf<String>())
        val completed = AtomicInteger(0)
        val failed = AtomicInteger(0)
        if (sites.isEmpty() && configuredNames.isNotEmpty()) diagnostics.add("订阅配置暂时无法读取，仍会尝试当前网盘文件")
        send(SubscriptionPlaybackUpdate(
            sites, emptyList(), 0, total, 0, total == 0,
            if (total == 0) listOf("没有找到已启用且支持搜索的影视节点或当前网盘文件") else diagnostics.toList()
        ))

        coroutineScope {
            searchable.forEach { (site, useSpider) ->
                launch(Dispatchers.IO) {
                    val host = site.api.toHttpUrlOrNull()?.host?.lowercase() ?: "csp:" + site.name.lowercase()
                    val result = try {
                        hostLimits.computeIfAbsent(host) { Semaphore(6) }.withPermit {
                            globalLimit.withPermit {
                                withTimeoutOrNull(16_000L) {
                                    if (useSpider) TvBoxSpiderRuntime.search(appContext, site, title)
                                    else searchSite(site, title, year, maxResults = 1)
                                }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (problem: Throwable) {
                        diagnostics.add(site.name + "：" + (problem.message ?: "查询失败"))
                        null
                    }
                    if (result == null) {
                        failed.incrementAndGet()
                        if (diagnostics.none { it.startsWith(site.name + "：") }) {
                            diagnostics.add(site.name + "：查询超时或未返回结果")
                        }
                    } else if (result.isEmpty()) {
                        failed.incrementAndGet()
                    } else {
                        synchronized(allLines) { allLines.addAll(result) }
                    }
                    val done = completed.incrementAndGet()
                    send(SubscriptionPlaybackUpdate(
                        sites, synchronized(allLines) { allLines.toList() }, done, total, failed.get(),
                        done >= total, synchronized(diagnostics) { diagnostics.toList().take(12) }
                    ))
                }
            }

            // Resolve the selected cloud-drive title alongside ordinary subscription sites.
            // Publish the first usable episode immediately; do not wait for every episode URL.
            if (driveDescriptor != null) {
                launch(Dispatchers.IO) {
                    val files = driveDescriptor.files.take(80)
                    val headers = CloudDriveFolderApi.playbackHeaders(
                        appContext, driveDescriptor.provider, driveDescriptor.scope
                    )
                    val resolvedByIndex = mutableMapOf<Int, SourceEpisode?>()
                    val finishedIndices = mutableSetOf<Int>()
                    val publishMutex = kotlinx.coroutines.sync.Mutex()
                    val parallelism = Semaphore(4)
                    var nextContiguousIndex = 0

                    val completedNormally = withTimeoutOrNull(35_000L) {
                        coroutineScope {
                            files.forEachIndexed { index, file ->
                                launch(Dispatchers.IO) {
                                    val episode = parallelism.withPermit {
                                        runCatching {
                                            withTimeoutOrNull(15_000L) {
                                                CloudDriveFolderApi.directDownloadUrl(
                                                    appContext, driveDescriptor.provider, driveDescriptor.scope, file
                                                )
                                            } ?: error("获取播放地址超时")
                                        }.onFailure {
                                            diagnostics.add(file.name + "：" + (it.message ?: "获取失败"))
                                        }.getOrNull()?.let { url ->
                                            SourceEpisode(
                                                DriveMediaNameParser.episodeNumber(file.name)?.let { "第 " + it + " 集" }
                                                    ?: file.name.substringBeforeLast('.', file.name),
                                                url
                                            )
                                        }
                                    }

                                    publishMutex.withLock {
                                        resolvedByIndex[index] = episode
                                        finishedIndices.add(index)
                                        while (finishedIndices.contains(nextContiguousIndex)) {
                                            nextContiguousIndex++
                                        }
                                        val readyEpisodes = (0 until nextContiguousIndex)
                                            .mapNotNull { resolvedByIndex[it] }
                                        if (readyEpisodes.isNotEmpty()) {
                                            val driveLine = SourcePlaybackLine(
                                                driveDescriptor.siteName, readyEpisodes, headers
                                            )
                                            synchronized(allLines) {
                                                allLines.removeAll { it.siteName == driveDescriptor.siteName }
                                                allLines.add(driveLine)
                                            }
                                            send(SubscriptionPlaybackUpdate(
                                                sites,
                                                synchronized(allLines) { allLines.toList() },
                                                completed.get(),
                                                total,
                                                failed.get(),
                                                false,
                                                synchronized(diagnostics) { diagnostics.toList().take(12) }
                                            ))
                                        }
                                    }
                                }
                            }
                        }
                        true
                    } ?: false

                    val readyEpisodes = publishMutex.withLock {
                        resolvedByIndex.toSortedMap().values.filterNotNull()
                    }
                    if (readyEpisodes.isEmpty()) {
                        failed.incrementAndGet()
                        if (diagnostics.none { it.startsWith(driveDescriptor.siteName + "：") }) {
                            diagnostics.add(driveDescriptor.siteName + "：未能获取可播放的视频直链")
                        }
                    } else if (!completedNormally) {
                        diagnostics.add(driveDescriptor.siteName + "：其余集数仍在等待网盘响应")
                    }
                    if (files.size < driveDescriptor.files.size) {
                        diagnostics.add("网盘选集较多，本次最多加载前 80 个视频")
                    }
                    val done = completed.incrementAndGet()
                    send(SubscriptionPlaybackUpdate(
                        sites,
                        synchronized(allLines) { allLines.toList() },
                        done,
                        total,
                        failed.get(),
                        done >= total,
                        synchronized(diagnostics) { diagnostics.toList().take(12) }
                    ))
                }
            }
        }

        if (total == 0) {
            send(SubscriptionPlaybackUpdate(sites, emptyList(), 0, 0, 0, true, diagnostics.toList()))
        } else if (completed.get() >= total) {
            send(SubscriptionPlaybackUpdate(
                sites, synchronized(allLines) { allLines.toList() }, completed.get(), total,
                failed.get(), true, synchronized(diagnostics) { diagnostics.toList().take(12) }
            ))
        }
    }

    fun searchCatalogFlow(
        context: Context,
        keyword: String,
        selectedResource: String? = null
    ): Flow<SubscriptionMediaSearchUpdate> = channelFlow {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
        val raw = prefs.getString("items", "[]").orEmpty()
        val configArray = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val baseNames = (0 until configArray.length()).mapNotNull { configArray.optJSONObject(it) }
            .filter { it.optBoolean("enabled", true) }
            .filter {
                val type = it.optString("type")
                type == "订阅源" || type == "TVBox订阅源" || type == "影视资源采集站"
            }
            .map { it.optString("name").ifBlank { "未命名资源" } }
        val driveSources = loadConfiguredDriveMediaSources(appContext, raw)
        val sourceNames = (baseNames + driveSources.map { it.resourceName }).distinct()

        if (keyword.isBlank()) {
            send(SubscriptionMediaSearchUpdate(sourceNames, emptyList(), 0, 0, 0, true))
            return@channelFlow
        }

        val sites = withTimeoutOrNull(12_000L) { readConfiguredSites(raw) }.orEmpty()
        val candidates = sites.filter { site ->
            (selectedResource.isNullOrBlank() || site.resourceName == selectedResource) &&
                !site.isDriveConfigurationNode() && site.searchable &&
                ((site.type in 0..1 && site.api.startsWith("http", true)) ||
                    (site.type == 3 && site.api.startsWith("csp_", true) && site.jar.isNotBlank()))
        }
        val selectedDrives = driveSources.filter {
            selectedResource.isNullOrBlank() || it.resourceName == selectedResource
        }
        val total = candidates.size + selectedDrives.size
        val quickSites = candidates.filter { it.quickSearch }
        val remainingSites = candidates.filterNot { it.quickSearch }
        val globalLimit = Semaphore(12)
        val hostLimits = ConcurrentHashMap<String, Semaphore>()
        val completed = AtomicInteger(0)
        val failed = AtomicInteger(0)
        send(SubscriptionMediaSearchUpdate(sourceNames, emptyList(), 0, total, 0, total == 0))

        suspend fun runBatch(batch: List<SubscriptionSite>) = coroutineScope {
            batch.map { site ->
                launch(Dispatchers.IO) {
                    val host = site.api.toHttpUrlOrNull()?.host?.lowercase() ?: "csp:" + site.name.lowercase()
                    val hostLimit = hostLimits.computeIfAbsent(host) { Semaphore(4) }
                    val found = try {
                        val response = hostLimit.withPermit {
                            globalLimit.withPermit {
                                withTimeoutOrNull(12_000L) {
                                    if (site.type == 3 && site.api.startsWith("csp_", true)) {
                                        TvBoxSpiderRuntime.search(appContext, site, keyword)
                                            .filter { it.episodes.isNotEmpty() }
                                            .map {
                                                SubscriptionMediaResult(
                                                    site.resourceName, site.name, keyword, "", null,
                                                    "CSP 节点已匹配播放线路", "", "movie"
                                                )
                                            }
                                    } else {
                                        val url = if (site.type == 1) buildApiUrl(site.api, "detail", "wd", keyword)
                                            else buildQueryUrl(site.api, "wd", keyword)
                                        getVodItems(url, site.headers).take(30).mapNotNull { item ->
                                            val title = item.optString("vod_name")
                                                .ifBlank { item.optString("name") }.trim()
                                            if (title.isBlank()) return@mapNotNull null
                                            val id = item.optString("vod_id").ifBlank { item.optString("id") }
                                            val poster = normalizePosterUrl(site.api, item.optString("vod_pic").ifBlank { item.optString("pic") })
                                            val year = item.optString("vod_year").ifBlank {
                                                Regex("(?:19|20)\\d{2}").find(item.optString("vod_pubdate"))?.value.orEmpty()
                                            }
                                            SubscriptionMediaResult(
                                                site.resourceName, site.name, title, year, poster,
                                                item.optString("vod_remarks"), id,
                                                if (item.optString("type_name").contains("剧") ||
                                                    item.optString("vod_class").contains("剧")) "tv" else "movie"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (response == null) failed.incrementAndGet()
                        response.orEmpty()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        failed.incrementAndGet()
                        emptyList()
                    }

                    val done = completed.incrementAndGet()
                    send(SubscriptionMediaSearchUpdate(sourceNames, found, done, total, failed.get(), false))
                }
            }.joinAll()
        }

        runBatch(quickSites)
        runBatch(remainingSites)

        coroutineScope {
            selectedDrives.map { drive ->
                launch(Dispatchers.IO) {
                    val found = try {
                        withTimeoutOrNull(30_000L) {
                            CloudDriveFolderApi.scanMediaFolder(
                                appContext, drive.provider, drive.scope, drive.root, keyword
                            ).map { entry ->
                                SubscriptionMediaResult(
                                    resourceName = drive.resourceName,
                                    siteName = drive.provider,
                                    title = entry.title,
                                    year = "",
                                    poster = null,
                                    remarks = "网盘 · " + entry.files.size + " 个视频",
                                    vodId = encodeDriveVodId(drive, entry),
                                    mediaType = entry.mediaType
                                )
                            }
                        } ?: error("网盘目录扫描超时")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        failed.incrementAndGet()
                        emptyList()
                    }
                    val done = completed.incrementAndGet()
                    send(SubscriptionMediaSearchUpdate(sourceNames, found, done, total, failed.get(), false))
                }
            }.joinAll()
        }
        send(SubscriptionMediaSearchUpdate(
            sourceNames, emptyList(), completed.get(), total, failed.get(), true
        ))
    }

    suspend fun searchCatalog(
        context: Context,
        keyword: String,
        selectedResource: String? = null
    ): SubscriptionMediaSearch = withContext(Dispatchers.IO) {
        val prefs = context.applicationContext.getSharedPreferences("guangmu_resource_configs", Context.MODE_PRIVATE)
        val array = runCatching { JSONArray(prefs.getString("items", "[]").orEmpty()) }.getOrDefault(JSONArray())
        val driveSources = loadConfiguredDriveMediaSources(context.applicationContext, prefs.getString("items", "[]").orEmpty())
        val sourceNames = ((0 until array.length()).mapNotNull { array.optJSONObject(it) }
            .filter { it.optBoolean("enabled", true) }
            .filter { it.optString("type") == "订阅源" || it.optString("type") == "TVBox订阅源" || it.optString("type") == "影视资源采集站" }
            .map { it.optString("name").ifBlank { "未命名资源" } }
            .toList() + driveSources.map { it.resourceName }).distinct()
        if (keyword.isBlank()) return@withContext SubscriptionMediaSearch(sourceNames, emptyList(), 0)
        val sites = withTimeoutOrNull(12_000L) { readConfiguredSites(prefs.getString("items", "[]").orEmpty()) }
            ?: return@withContext SubscriptionMediaSearch(sourceNames, emptyList(), sourceNames.size)
        val candidates = sites.filter { site ->
            (selectedResource.isNullOrBlank() || site.resourceName == selectedResource) &&
                !site.isDriveConfigurationNode() && site.searchable &&
                ((site.type in 0..1 && site.api.startsWith("http", true)) ||
                    (site.type == 3 && site.api.startsWith("csp_", true) && site.jar.isNotBlank()))
        }.take(40)
        val outcomes = withTimeoutOrNull(22_000L) {
            coroutineScope {
                candidates.map { site ->
                    async {
                        try {
                            withTimeoutOrNull(17_000L) {
                                if (site.type == 3 && site.api.startsWith("csp_", true)) {
                                    TvBoxSpiderRuntime.search(context.applicationContext, site, keyword)
                                        .filter { it.episodes.isNotEmpty() }
                                        .map { line ->
                                            SubscriptionMediaResult(
                                                site.resourceName, site.name, keyword, "", null,
                                                "CSP 节点已匹配播放线路", "", "movie"
                                            )
                                        }
                                } else {
                                val url = if (site.type == 1) buildApiUrl(site.api, "detail", "wd", keyword)
                                    else buildQueryUrl(site.api, "wd", keyword)
                                getVodItems(url, site.headers).take(30).mapNotNull { item ->
                                    val title = item.optString("vod_name").ifBlank { item.optString("name") }.trim()
                                    if (title.isBlank()) return@mapNotNull null
                                    val id = item.optString("vod_id").ifBlank { item.optString("id") }
                                    val poster = normalizePosterUrl(site.api, item.optString("vod_pic").ifBlank { item.optString("pic") })
                                    val year = item.optString("vod_year").ifBlank {
                                        Regex("(?:19|20)\\d{2}").find(item.optString("vod_pubdate"))?.value.orEmpty()
                                    }
                                    SubscriptionMediaResult(
                                        site.resourceName, site.name, title, year, poster,
                                        item.optString("vod_remarks"), id,
                                        if (item.optString("type_name").contains("剧") || item.optString("vod_class").contains("剧")) "tv" else "movie"
                                    )
                                }
                                }
                            } ?: emptyList()
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            emptyList()
                        }
                    }
                }.awaitAll()
            }
        } ?: emptyList()
        val results = outcomes.flatten().distinctBy { it.resourceName + "|" + it.title + "|" + it.year }
        val failed = (candidates.size - outcomes.size).coerceAtLeast(0) +
            outcomes.count { it.isEmpty() }
        SubscriptionMediaSearch(sourceNames, results, failed)
    }

    private fun loadConfiguredDriveMediaSources(context: Context, raw: String): List<ConfiguredDriveMediaSource> {
        val supported = setOf("夸克网盘", "百度网盘", "UC 网盘", "115 网盘")
        val array = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            if (!item.optBoolean("enabled", true)) return@mapNotNull null
            val provider = item.optString("type").trim()
            if (provider !in supported) return@mapNotNull null
            val scope = item.optLong("id").takeIf { it > 0L }?.toString() ?: return@mapNotNull null
            val hasCredential = if (provider == "115 网盘") {
                Drive115Auth.hasValidSession(context)
            } else {
                DriveCredentialVault.hasCookie(context, provider, scope)
            }
            if (!hasCredential) return@mapNotNull null
            val root = DriveMediaFolderVault.read(context, provider, scope)
                ?.takeIf { it.folderId.isNotBlank() } ?: return@mapNotNull null
            ConfiguredDriveMediaSource(
                provider = provider,
                scope = scope,
                resourceName = item.optString("name").trim().ifBlank { provider },
                root = root
            )
        }.distinctBy { it.provider + "|" + it.scope }
    }

    private fun encodeDriveVodId(source: ConfiguredDriveMediaSource, entry: DriveCatalogEntry): String {
        val files = JSONArray().apply {
            entry.files.forEach { file ->
                put(JSONObject().apply {
                    put("id", file.id)
                    put("name", file.name)
                    put("parentId", file.parentId)
                    put("size", file.size)
                    put("path", file.path)
                    put("pickCode", file.pickCode)
                })
            }
        }
        val json = JSONObject().apply {
            put("provider", source.provider)
            put("scope", source.scope)
            put("resourceName", source.resourceName)
            put("siteName", source.provider)
            put("title", entry.title)
            put("files", files)
        }
        val encoded = Base64.encodeToString(
            json.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "drive:" + encoded
    }

    private fun decodeDrivePlaybackDescriptor(raw: String): DrivePlaybackDescriptor? = runCatching {
        if (!raw.startsWith("drive:")) return null
        val decoded = Base64.decode(raw.removePrefix("drive:"), Base64.URL_SAFE or Base64.NO_WRAP)
        val json = JSONObject(String(decoded, Charsets.UTF_8))
        val provider = json.optString("provider")
        val scope = json.optString("scope")
        val rows = json.optJSONArray("files") ?: JSONArray()
        val files = (0 until rows.length()).mapNotNull { index ->
            val item = rows.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id")
            val name = item.optString("name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            CloudDriveItem(
                id = id,
                name = name,
                parentId = item.optString("parentId"),
                isDirectory = false,
                size = item.optLong("size"),
                path = item.optString("path"),
                pickCode = item.optString("pickCode")
            )
        }
        if (provider.isBlank() || scope.isBlank() || files.isEmpty()) return null
        DrivePlaybackDescriptor(
            provider = provider,
            scope = scope,
            resourceName = json.optString("resourceName"),
            siteName = json.optString("siteName").ifBlank { provider },
            title = json.optString("title"),
            files = files
        )
    }.getOrNull()

    private fun SubscriptionSite.isDriveConfigurationNode(): Boolean {
        val signature = "$name $api $key $ext"
        return Regex("(?i)(网盘|drive|115|baidu网盘|百度网盘|aliyun|阿里云盘|quark|夸克网盘|123pan|123云盘|天翼云盘|移动云盘|uc网盘|ucdrive)")
            .containsMatchIn(signature)
    }

    private fun readSites(raw: String): List<SubscriptionSite> {
        val root = runCatching { JSONObject(raw) }.getOrNull()
        val sitesArray = root?.optJSONArray("sites") ?: JSONArray()
        val result = mutableListOf<SubscriptionSite>()
        for (i in 0 until sitesArray.length()) {
            val item = sitesArray.optJSONObject(i) ?: continue
            val api = item.optString("api").trim()
            val name = item.optString("name").ifBlank { "未命名资源站" }
            if (api.isBlank()) continue
            result += SubscriptionSite(
                name = name,
                api = api,
                type = item.optInt("type", 0),
                searchable = item.optInt("searchable", 1) == 1,
                quickSearch = item.optInt("quickSearch", 1) == 1
            )
        }
        return result
    }

    private suspend fun readConfiguredSites(raw: String): List<SubscriptionSite> = coroutineScope {
        val now = System.currentTimeMillis()
        configuredSitesSnapshot?.takeIf { it.first == raw && now - it.second.first < 180_000L }
            ?.let { return@coroutineScope it.second.second }
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: JSONArray()
        val loadLimit = Semaphore(8)
        val loaded = (0 until array.length()).mapNotNull { array.optJSONObject(it) }.map { item ->
            async {
                loadLimit.withPermit {
                if (!item.optBoolean("enabled", true)) return@async emptyList<SubscriptionSite>()
                val address = item.optString("address").trim()
                val resourceType = item.optString("type")
                if (address.isBlank() && resourceType != "影视资源采集站") {
                    return@async emptyList<SubscriptionSite>()
                }

                if (resourceType == "影视资源采集站") {
                    val resourceName = item.optString("name").ifBlank { "影视资源站" }
                    val collectorArray = item.optJSONArray("collectorSites")
                    val endpointPairs = if (collectorArray != null && collectorArray.length() > 0) {
                        (0 until collectorArray.length()).mapNotNull { index ->
                            val endpoint = collectorArray.optJSONObject(index) ?: return@mapNotNull null
                            endpoint.optString("name").trim() to endpoint.optString("address").trim()
                        }
                    } else {
                        listOf(resourceName to address)
                    }
                    return@async endpointPairs.mapIndexedNotNull { index, endpoint ->
                        val api = normalizeResourceApi(endpoint.second) ?: return@mapIndexedNotNull null
                        SubscriptionSite(
                            name = endpoint.first.ifBlank {
                                if (endpointPairs.size == 1) resourceName else "$resourceName · 站点 " + (index + 1)
                            },
                            api = api,
                            type = 0,
                            searchable = true,
                            quickSearch = true,
                            resourceName = resourceName
                        )
                    }
                }
                if (resourceType != "订阅源" && resourceType != "TVBox订阅源") {
                    return@async emptyList<SubscriptionSite>()
                }

                try {
                    val json = getJson(address)
                    val sites = json.optJSONArray("sites") ?: return@async emptyList()
                    val globalJar = json.optString("spider")
                    buildList {
                        for (index in 0 until sites.length()) {
                            val site = sites.optJSONObject(index) ?: continue
                            val api = site.optString("api").trim()
                            if (api.isBlank()) continue
                            val extValue = site.opt("ext")
                            val ext = when (extValue) {
                                is JSONObject, is JSONArray -> extValue.toString()
                                null, JSONObject.NULL -> ""
                                else -> extValue.toString()
                            }
                            add(
                                SubscriptionSite(
                                    name = site.optString("name").ifBlank { item.optString("name") },
                                    api = api,
                                    type = site.optInt("type", 0),
                                    searchable = site.optInt("searchable", 1) == 1,
                                    quickSearch = site.optInt("quickSearch", 1) == 1,
                                    key = site.optString("key").ifBlank { site.optString("name") },
                                    ext = ext,
                                    jar = site.optString("jar").ifBlank { globalJar },
                                    headers = parseSiteHeaders(site),
                                    resourceName = item.optString("name").ifBlank { "未命名订阅源" }
                                )
                            )
                        }
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    emptyList()
                }
                }
            }
        }.awaitAll().flatten().distinctBy { it.name + "|" + it.api }
        configuredSitesSnapshot = raw to (System.currentTimeMillis() to loaded)
        loaded
    }

    /**
     * Follows the TVBox API contract:
     * type=0 is XML and searches with wd only; type=1 is JSON and searches
     * with ac=detail&wd=... . Do not send ac=videolist to every provider.
     */
    private suspend fun searchSite(site: SubscriptionSite, title: String, year: String, maxResults: Int = 3): List<SourcePlaybackLine> {
        val searchUrl = if (site.type == 1) {
            buildApiUrl(site.api, "detail", "wd", title)
        } else {
            buildQueryUrl(site.api, "wd", title)
        }
        val matches = getVodItems(searchUrl, site.headers).take(12)
        val ranked = matches.sortedByDescending { item ->
            val name = item.optString("vod_name").ifBlank { item.optString("name") }
            (if (name.equals(title, true)) 8 else if (name.isNotBlank() && (name.contains(title, true) || title.contains(name, true))) 4 else 0) +
                (if (year.isNotBlank() && item.optString("vod_year") == year) 2 else 0) +
                (if (item.optString("vod_play_url").isNotBlank()) 1 else 0)
        }.take(maxResults.coerceIn(1, 3))
        val lines = mutableListOf<SourcePlaybackLine>()
        for (item in ranked) {
            var detailItem = item
            if (detailItem.optString("vod_play_url").isBlank()) {
                val id = detailItem.optString("vod_id").ifBlank { detailItem.optString("id") }
                if (id.isBlank()) continue
                val detailUrl = buildApiUrl(site.api, "detail", "ids", id)
                detailItem = getVodItems(detailUrl, site.headers).firstOrNull() ?: continue
            }
            val from = detailItem.optString("vod_play_from")
            val play = detailItem.optString("vod_play_url")
            if (play.isBlank()) continue
            val names = from.split("\$\$\$")
            val playlists = play.split("\$\$\$")
            for (index in playlists.indices) {
                val episodes = playlists[index].split("#").mapNotNull { entry ->
                    val split = entry.split("\$", limit = 2)
                    if (split.size != 2) return@mapNotNull null
                    val url = split[1].trim()
                    if (url.isBlank()) return@mapNotNull null
                    SourceEpisode(split[0].ifBlank { "播放" }, url)
                }
                if (episodes.isNotEmpty()) {
                    lines += SourcePlaybackLine(
                        site.name + if (names.getOrNull(index).isNullOrBlank()) "" else " · " + names[index],
                        episodes,
                        site.headers
                    )
                }
            }
        }
        return lines
    }

    private suspend fun getVodItems(url: String, headers: Map<String, String> = emptyMap()): List<JSONObject> {
        val body = getText(url, headers).trim()
        val normalized = body.removePrefix("\uFEFF").trim()
        if (normalized.startsWith("{")) {
            val json = JSONObject(normalized)
            val list = json.optJSONArray("list")
                ?: json.optJSONObject("data")?.optJSONArray("list")
                ?: json.optJSONArray("data")
            if (list != null) {
                return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            }
            val data = json.optJSONObject("data")
            return if (data != null && (data.has("vod_play_url") || data.has("vod_id") || data.has("id"))) {
                listOf(data)
            } else if (json.has("vod_play_url") || json.has("vod_id")) {
                listOf(json)
            } else emptyList()
        }
        if (normalized.startsWith("[")) {
            val array = JSONArray(normalized)
            return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        }
        if (!normalized.startsWith("<")) {
            throw IOException("接口返回的不是 JSON/XML：${normalized.take(80)}")
        }
        return parseXmlVodItems(normalized)
    }

    private fun parseXmlVodItems(xml: String): List<JSONObject> {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        val result = mutableListOf<JSONObject>()
        var current: JSONObject? = null
        var currentField: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.orEmpty()
                    if (tag.equals("video", true) || tag.equals("vod", true)) {
                        current = JSONObject()
                    } else if (current != null) {
                        currentField = tag
                    }
                }
                XmlPullParser.TEXT -> {
                    val field = currentField
                    val item = current
                    if (field != null && item != null) {
                        val previous = item.optString(field)
                        item.put(field, previous + parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.orEmpty()
                    if ((tag.equals("video", true) || tag.equals("vod", true)) && current != null) {
                        result += current!!
                        current = null
                        currentField = null
                    } else if (tag == currentField) {
                        currentField = null
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private suspend fun getText(url: String, headers: Map<String, String> = emptyMap()): String {
        val requestBuilder = Request.Builder().url(url)
            .header("Accept", "application/json, application/xml, text/xml, */*")
        headers.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank()) requestBuilder.header(name, value)
        }
        val call = client.newCall(requestBuilder.build())
        return kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, error: IOException) {
                    if (continuation.isActive) continuation.resumeWith(Result.failure(error))
                }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    response.use {
                        if (!it.isSuccessful) {
                            if (continuation.isActive) continuation.resumeWith(Result.failure(IOException("资源站请求失败：HTTP ${it.code}")))
                        } else {
                            val body = it.body?.string().orEmpty()
                            if (continuation.isActive) continuation.resumeWith(Result.success(body))
                        }
                    }
                }
            })
        }
    }

    private fun normalizeResourceApi(address: String): String? {
        val normalizedAddress = address.trim().let {
            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
        }
        val parsed = normalizedAddress.toHttpUrlOrNull() ?: return null
        val path = parsed.encodedPath.trimEnd('/')
        val knownApiRoot = path.indexOf("/api.php/provide/vod", ignoreCase = true)
        val apiPath = when {
            knownApiRoot >= 0 -> path.substring(0, knownApiRoot) + "/api.php/provide/vod/"
            path.endsWith("/api.php", true) -> "$path/provide/vod/"
            path.isBlank() || path == "/" -> "/api.php/provide/vod/"
            else -> "$path/api.php/provide/vod/"
        }
        return parsed.newBuilder()
            .encodedPath(apiPath)
            .removeAllQueryParameters("ac")
            .removeAllQueryParameters("at")
            .build().toString()
    }

    private fun normalizePosterUrl(api: String, rawValue: String): String? {
        val raw = rawValue.trim().replace("&amp;", "&").replace("\\/", "/").trim('"', '\'')
        if (raw.isBlank() || raw.equals("null", true) || raw.equals("undefined", true)) return null
        val base = api.toHttpUrlOrNull() ?: return null
        val normalized = when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http://", true) || raw.startsWith("https://", true) -> raw
            raw.startsWith("/") -> "${base.scheme}://${base.host}$raw"
            else -> "${base.scheme}://${base.host}/${raw.trimStart('/')}"
        }
        return normalized.takeIf { it.toHttpUrlOrNull() != null }
    }

    private fun buildApiUrl(api: String, action: String, queryName: String, query: String): String {
        val parsed = api.toHttpUrlOrNull() ?: throw IOException("资源站 API 地址无效")
        return parsed.newBuilder()
            .setQueryParameter("ac", action)
            .setQueryParameter(queryName, query)
            .build().toString()
    }

    private fun buildQueryUrl(api: String, queryName: String, query: String): String {
        val parsed = api.toHttpUrlOrNull() ?: throw IOException("资源站 API 地址无效")
        return parsed.newBuilder().setQueryParameter(queryName, query).build().toString()
    }

    private fun parseSiteHeaders(site: JSONObject): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val header = site.optJSONObject("header")
        if (header != null) {
            for (key in header.keys()) {
                val value = header.optString(key)
                if (key.isNotBlank() && value.isNotBlank()) result[key] = value
            }
        }
        val ua = site.optString("ua").trim()
        if (ua.isNotBlank() && result.keys.none { it.equals("User-Agent", true) }) {
            result["User-Agent"] = ua
        }
        val referer = site.optString("referer").trim()
        if (referer.isNotBlank() && result.keys.none { it.equals("Referer", true) }) {
            result["Referer"] = referer
        }
        return result
    }

    private suspend fun getJson(url: String): JSONObject {
        val body = getText(url, emptyMap()).trim().removePrefix("\uFEFF").trim()
        return JSONObject(body)
    }
}