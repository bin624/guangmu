package com.bin624.reeds.data.source

import android.content.Context
import android.util.Base64
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32

/** 123 云盘网页登录接口适配；账号密码通过 Android Keystore 加密保存。 */
object Drive123Auth {
    private const val PROVIDER = "123 云盘"
    private const val SIGN_IN = "https://login.123pan.com/api/user/sign_in"
    private const val USER_INFO = "https://yun.123pan.com/b/api/user/info"
    private const val FILE_LIST = "https://yun.123pan.com/b/api/file/list/new"
    private const val DOWNLOAD_INFO = "https://yun.123pan.com/b/api/file/download_info"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    private val noRedirectClient = client.newBuilder().followRedirects(false).build()
    private val tokenCache = ConcurrentHashMap<String, String>()

    fun hasCredentials(context: Context, scope: String): Boolean =
        !DriveCredentialVault.readSecret(context, PROVIDER, scope).isNullOrBlank()

    fun saveAndValidate(context: Context, scope: String, username: String, password: String): String {
        val cleanUser = username.trim()
        require(cleanUser.isNotBlank() && password.isNotBlank()) { "请填写 123 云盘账号和密码" }
        val accessToken = signIn(cleanUser, password)
        val user = userInfo(accessToken)
        val code = user.optInt("code", 0)
        if (code != 0) error(user.optString("message").ifBlank { "123 云盘账号验证失败（" + code + "）" })
        val secret = JSONObject().put("username", cleanUser).put("password", password).toString()
        DriveCredentialVault.saveSecret(context, PROVIDER, scope, secret)
        tokenCache[cacheKey(context, scope)] = accessToken
        val data = user.optJSONObject("data")
        return data?.optString("nickname").orEmpty()
            .ifBlank { data?.optString("username").orEmpty() }
            .ifBlank { "123 云盘账号已验证" }
    }

    fun clear(context: Context, scope: String) {
        DriveCredentialVault.deleteSecret(context, PROVIDER, scope)
        tokenCache.remove(cacheKey(context, scope))
    }

    private fun cacheKey(context: Context, scope: String) = context.applicationContext.packageName + ":" + scope

    private fun readCredentials(context: Context, scope: String): Pair<String, String> {
        val raw = DriveCredentialVault.readSecret(context, PROVIDER, scope)
            ?: error("123 云盘尚未登录，请先填写账号密码")
        val json = JSONObject(raw)
        val username = json.optString("username")
        val password = json.optString("password")
        if (username.isBlank() || password.isBlank()) error("123 云盘本机凭证不完整，请重新登录")
        return username to password
    }

    private fun accessToken(context: Context, scope: String, refresh: Boolean = false): String {
        val key = cacheKey(context, scope)
        if (!refresh) tokenCache[key]?.takeIf { it.isNotBlank() }?.let { return it }
        val (username, password) = readCredentials(context, scope)
        return signIn(username, password).also { tokenCache[key] = it }
    }

    private fun signIn(username: String, password: String): String {
        val body = if (username.contains("@")) {
            JSONObject().put("mail", username).put("password", password).put("type", 2)
        } else {
            JSONObject().put("passport", username).put("password", password).put("remember", true)
        }
        val request = Request.Builder().url(SIGN_IN)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Origin", "https://yun.123pan.com")
            .header("Referer", "https://yun.123pan.com/")
            .header("Platform", "web").header("app-version", "3")
            .header("User-Agent", userAgent).build()
        val json = executeJson(request, "123 云盘登录失败")
        if (json.optInt("code", -1) != 200) {
            error(json.optString("message").ifBlank { "123 云盘登录失败" })
        }
        val token = json.optJSONObject("data")?.optString("token").orEmpty()
        if (token.isBlank()) error("123 云盘登录接口没有返回访问令牌")
        return token
    }

    private fun userInfo(token: String): JSONObject =
        executeJson(apiRequest(USER_INFO, token, "GET"), "123 云盘账号验证失败")

    fun list(context: Context, scope: String, parentId: String): List<CloudDriveItem> {
        val output = mutableListOf<CloudDriveItem>()
        var page = 1
        while (page <= 30) {
            val url = FILE_LIST.toHttpUrl().newBuilder()
                .addQueryParameter("driveId", "0")
                .addQueryParameter("limit", "100")
                .addQueryParameter("next", "0")
                .addQueryParameter("orderBy", "file_id")
                .addQueryParameter("orderDirection", "desc")
                .addQueryParameter("parentFileId", parentId)
                .addQueryParameter("trashed", "false")
                .addQueryParameter("SearchData", "")
                .addQueryParameter("Page", page.toString())
                .addQueryParameter("OnlyLookAbnormalFile", "0")
                .addQueryParameter("event", "homeListFile")
                .addQueryParameter("operateType", "4")
                .addQueryParameter("inDirectSpace", "false")
                .build()
            val json = authorizedJson(context, scope, url, "GET", null, "123 云盘目录读取失败")
            val code = json.optInt("code", 0)
            if (code != 0) error(json.optString("message").ifBlank { "123 云盘目录读取失败（" + code + "）" })
            val data = json.optJSONObject("data")
            val rows = data?.optJSONArray("InfoList") ?: JSONArray()
            if (rows.length() == 0) break
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                val id = item.optString("FileId")
                val name = item.optString("FileName")
                if (id.isBlank() || name.isBlank()) continue
                val type = item.optInt("Type", 0)
                output += CloudDriveItem(
                    id = id,
                    name = name,
                    parentId = parentId,
                    isDirectory = type == 1,
                    size = item.optLong("Size"),
                    path = name,
                    etag = item.optString("Etag"),
                    s3KeyFlag = item.optString("S3KeyFlag"),
                    fileType = type
                )
            }
            val total = data?.optInt("Total", 0) ?: 0
            val next = data?.optString("Next").orEmpty()
            if ((total > 0 && output.size >= total) || next == "-1" || rows.length() < 100) break
            page++
        }
        return output.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    fun directDownloadUrl(context: Context, scope: String, file: CloudDriveItem): String {
        val body = JSONObject()
            .put("driveId", 0)
            .put("etag", file.etag)
            .put("fileId", file.id.toLongOrNull() ?: file.id)
            .put("fileName", file.name)
            .put("s3keyFlag", file.s3KeyFlag)
            .put("size", file.size)
            .put("type", file.fileType)
            .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val response = authorizedJson(
            context, scope, DOWNLOAD_INFO.toHttpUrl(), "POST", body, "123 云盘播放地址获取失败"
        )
        var current = response.optJSONObject("data")?.optString("DownloadUrl").orEmpty()
        if (current.isBlank()) error("123 云盘没有返回文件下载地址")
        val encoded = runCatching { current.toHttpUrl().queryParameter("params") }.getOrNull()
        if (!encoded.isNullOrBlank()) {
            val decoded = runCatching { String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8) }.getOrNull()
            if (decoded?.startsWith("http", true) == true) current = decoded
        }
        repeat(4) {
            val request = Request.Builder().url(current).get()
                .header("Referer", "https://yun.123pan.com/")
                .header("User-Agent", userAgent).build()
            noRedirectClient.newCall(request).execute().use { result ->
                if (result.code in 300..399) {
                    val location = result.header("Location") ?: return current
                    current = result.request.url.resolve(location)?.toString() ?: location
                } else {
                    val responseText = result.body?.string().orEmpty()
                    val redirect = runCatching {
                        JSONObject(responseText).optJSONObject("data")?.optString("redirect_url").orEmpty()
                    }.getOrDefault("")
                    if (redirect.startsWith("http", true)) current = redirect else return current
                }
            }
        }
        return current
    }

    private fun authorizedJson(
        context: Context, scope: String, url: HttpUrl, method: String,
        body: RequestBody?, fallback: String
    ): JSONObject {
        var request = apiRequest(url.toString(), accessToken(context, scope), method, body)
        var json = executeJson(request, fallback)
        if (json.optInt("code", 0) == 401) {
            request = apiRequest(url.toString(), accessToken(context, scope, refresh = true), method, body)
            json = executeJson(request, fallback)
        }
        return json
    }

    private fun apiRequest(rawUrl: String, token: String, method: String, body: RequestBody? = null): Request {
        val request = Request.Builder().url(signedUrl(rawUrl))
            .header("Authorization", "Bearer " + token)
            .header("Origin", "https://yun.123pan.com")
            .header("Referer", "https://yun.123pan.com/")
            .header("Platform", "web").header("app-version", "3")
            .header("User-Agent", userAgent)
        if (method == "POST") request.post(body ?: "{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
        else request.get()
        return request.build()
    }

    private fun signedUrl(rawUrl: String): HttpUrl {
        val original = rawUrl.toHttpUrl()
        val random = (Math.random() * 10_000_000).toLong().toString()
        val timestamp = (System.currentTimeMillis() / 1000L).toString()
        val dateFormat = SimpleDateFormat("yyyyMMddHHmm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT+08:00")
        }
        val mapping = listOf('a','d','e','f','g','h','l','m','y','i','j','n','o','p','k','q','r','s','t','u','b','c','v','w','s','z')
        val encodedDigits = dateFormat.format(Date()).map { digit -> mapping[digit.digitToInt()] }.joinToString("")
        val timeSign = crc32(encodedDigits)
        val payload = listOf(timestamp, random, original.encodedPath, "web", "3", timeSign).joinToString("|")
        val dataSign = crc32(payload)
        return original.newBuilder().addQueryParameter(timeSign, timestamp + "-" + random + "-" + dataSign).build()
    }

    private fun crc32(value: String): String {
        val crc = CRC32()
        crc.update(value.toByteArray(Charsets.UTF_8))
        return crc.value.toString()
    }

    private fun executeJson(request: Request, fallback: String): JSONObject =
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error(fallback + "（HTTP " + response.code + "）")
            runCatching { JSONObject(text) }.getOrElse { error(fallback + "：服务器返回内容无法识别") }
        }

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/132.0.0.0 Safari/537.36"
}
