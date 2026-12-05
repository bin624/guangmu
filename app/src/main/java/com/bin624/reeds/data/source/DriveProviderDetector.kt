package com.bin624.reeds.data.source

import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

/**
 * Detect cloud-drive providers from subscription payloads and embedded share URLs.
 * The subscription itself is fetched once; detection then scans the raw payload,
 * decoded URL text, and common Base64-encoded config values.
 */
object DriveProviderDetector {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val providers = listOf(
        "115 网盘" to Regex("""(?:https?://)?(?:(?:[a-z0-9-]+)\.)?115\.com(?:/|\b)|115cdn\.com""", RegexOption.IGNORE_CASE),
        "百度网盘" to Regex("""(?:https?://)?(?:pan\.baidu\.com|yun\.baidu\.com)(?:/|\b)""", RegexOption.IGNORE_CASE),
        "阿里云盘" to Regex("""(?:https?://)?(?:www\.)?(?:aliyundrive\.com|alipan\.com)(?:/|\b)""", RegexOption.IGNORE_CASE),
        "夸克网盘" to Regex("""(?:https?://)?(?:pan\.quark\.cn|drive\.quark\.cn)(?:/|\b)""", RegexOption.IGNORE_CASE),
        "123 云盘" to Regex("""(?:https?://)?(?:www\.)?123pan\.com(?:/|\b)""", RegexOption.IGNORE_CASE),
        "移动云盘" to Regex("""(?:https?://)?caiyun\.139\.com(?:/|\b)""", RegexOption.IGNORE_CASE),
        "天翼云盘" to Regex("""(?:https?://)?cloud\.189\.cn(?:/|\b)""", RegexOption.IGNORE_CASE),
        "UC 网盘" to Regex("""(?:https?://)?(?:drive|fast)\.uc\.cn(?:/|\b)|(?:https?://)?pan\.uc\.cn(?:/|\b)""", RegexOption.IGNORE_CASE)
    )
    private val providerHints = listOf(
        "115 网盘" to Regex("""(?:115网盘|115分享|115drive|115\.com)""", RegexOption.IGNORE_CASE),
        "百度网盘" to Regex("""(?:百度网盘|百度云盘|baidupan|pan\.baidu)""", RegexOption.IGNORE_CASE),
        "阿里云盘" to Regex("""(?:阿里云盘|阿里盘|aliyundrive|alipan)""", RegexOption.IGNORE_CASE),
        "夸克网盘" to Regex("""(?:夸克网盘|夸克云盘|quark)""", RegexOption.IGNORE_CASE),
        "123 云盘" to Regex("""(?:123云盘|123pan)""", RegexOption.IGNORE_CASE),
        "移动云盘" to Regex("""(?:移动云盘|和彩云|139云盘|caiyun\.139)""", RegexOption.IGNORE_CASE),
        "天翼云盘" to Regex("""(?:天翼云盘|电信云盘|cloud189|cloud\.189)""", RegexOption.IGNORE_CASE),
        "UC 网盘" to Regex("""(?:UC网盘|UC云盘|drive\.uc\.cn|fast\.uc\.cn)""", RegexOption.IGNORE_CASE)
    )

    fun scan(subscriptionUrl: String): List<String> {
        val payload = runCatching {
            val request = Request.Builder()
                .url(subscriptionUrl.trim())
                .header("User-Agent", "GuangMu/1.0 Android")
                .header("Accept", "application/json,text/plain,*/*")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("订阅源读取失败：HTTP ${response.code}")
                response.body?.string().orEmpty()
            }
        }.getOrElse { return emptyList() }

        return detectInText(payload)
    }

    internal fun detectInText(payload: String): List<String> {
        if (payload.isBlank()) return emptyList()
        val candidates = StringBuilder(payload)
        // JSON/config payloads frequently escape URLs or URL-encode share links.
        runCatching { candidates.append('\n').append(URLDecoder.decode(payload, "UTF-8")) }

        // Some subscription formats put provider links in Base64 fields.
        Regex("""[A-Za-z0-9_+/=-]{28,}""").findAll(payload).take(500).forEach { match ->
            val token = match.value
            runCatching {
                val normalized = token.replace('-', '+').replace('_', '/')
                val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
                val decoded = String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
                if (decoded.any { it.isLetterOrDigit() }) candidates.append('\n').append(decoded)
            }
        }

        val searchable = candidates.toString()
        val detected = linkedSetOf<String>()
        providers.filter { (_, regex) -> regex.containsMatchIn(searchable) }.forEach { detected += it.first }
        // Some catalogues declare providers by name or config key without embedding share URLs.
        providerHints.filter { (_, regex) -> regex.containsMatchIn(searchable) }.forEach { detected += it.first }
        return detected.toList()
    }
}
