package com.bin624.reeds.data.source

import android.content.Context
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * GuangYaPan OpenAPI v1.3 adapter.
 * Device-code signing secrets are intentionally not embedded in the APK.
 */
object DriveGuangYaAuth {
    private const val PROVIDER = "光鸭云盘"
    private const val API_HOST = "openapi.guangyapan.com"
    private const val ACCOUNT_HOST = "openapi-account.guangyapan.com"
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun hasCredentials(context: Context, scope: String): Boolean =
        !DriveCredentialVault.readSecret(context, PROVIDER, scope).isNullOrBlank()

    fun clear(context: Context, scope: String) {
        DriveCredentialVault.deleteSecret(context, PROVIDER, scope)
    }

    private fun readSecret(context: Context, scope: String): JSONObject {
        val raw = DriveCredentialVault.readSecret(context, PROVIDER, scope)
            ?: error("光鸭云盘尚未授权，请先填写 RefreshToken 和 Client ID")
        return JSONObject(raw)
    }

    private fun saveSecret(context: Context, scope: String, value: JSONObject) {
        DriveCredentialVault.saveSecret(context, PROVIDER, scope, value.toString())
    }

    fun saveAndValidate(
        context: Context,
        scope: String,
        clientIdValue: String,
        refreshTokenValue: String
    ): String {
        val clientId = clientIdValue.trim()
        val refreshToken = refreshTokenValue.trim()
        require(clientId.isNotBlank()) { "请填写光鸭云盘 OpenAPI Client ID" }
        require(refreshToken.isNotBlank()) { "请填写光鸭云盘 RefreshToken" }
        val session = JSONObject()
            .put("client_id", clientId)
            .put("refresh_token", refreshToken)
        refreshAccessToken(session)
        val user = apiGet(session, "/openapi/v1/user/get_user_info")
        val data = user.optJSONObject("data") ?: JSONObject()
        val userId = data.optString("userId")
        if (userId.isBlank()) error("光鸭云盘令牌已换取，但用户信息校验未通过")
        saveSecret(context, scope, session)
        return data.optString("nickName").ifBlank { userId }
    }

    private fun refreshAccessToken(session: JSONObject) {
        val clientId = session.optString("client_id")
        val refreshToken = session.optString("refresh_token")
        if (clientId.isBlank() || refreshToken.isBlank()) {
            error("光鸭云盘授权信息不完整，请重新登录")
        }
        val body = JSONObject()
            .put("client_id", clientId)
            .put("grant_type", "refresh_token")
            .put("refresh_token", refreshToken)
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("https://" + ACCOUNT_HOST + "/v1/auth/token")
            .post(body)
            .header("x-client-id", clientId)
            .header("Accept", "application/json")
            .build()
        val response = executeJson(request, "光鸭云盘令牌刷新失败")
        val accessToken = response.optString("access_token")
        if (accessToken.isBlank()) {
            val detail = response.optString("error_description")
                .ifBlank { response.optString("error") }
                .ifBlank { response.optString("msg") }
            error(detail.ifBlank { "光鸭云盘没有返回 AccessToken" })
        }
        session.put("access_token", accessToken)
            .put("token_type", response.optString("token_type").ifBlank { "Bearer" })
            .put("expires_at", System.currentTimeMillis() + response.optLong("expires_in", 3600L) * 1000L)
        response.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
            session.put("refresh_token", it)
        }
    }

    private fun ensureAccessToken(context: Context, scope: String): JSONObject {
        val session = readSecret(context, scope)
        val expired = session.optString("access_token").isBlank() ||
            session.optLong("expires_at", 0L) <= System.currentTimeMillis() + 60_000L
        if (expired) {
            refreshAccessToken(session)
            saveSecret(context, scope, session)
        }
        return session
    }

    private fun apiRequest(session: JSONObject, url: HttpUrl, fallback: String): JSONObject {
        val request = Request.Builder().url(url)
            .header("x-client-id", session.optString("client_id"))
            .header("Authorization", session.optString("token_type", "Bearer") + " " + session.optString("access_token"))
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/132.0.0.0 Mobile Safari/537.36")
            .build()
        return executeJson(request, fallback)
    }

    private fun apiGet(context: Context, scope: String, url: HttpUrl, fallback: String): JSONObject {
        val session = ensureAccessToken(context, scope)
        var response = apiRequest(session, url, fallback)
        if (response.optInt("code", 0) == 117) {
            refreshAccessToken(session)
            saveSecret(context, scope, session)
            response = apiRequest(session, url, fallback)
        }
        val code = response.optInt("code", 0)
        if (code != 0) {
            val message = response.optString("msg").ifBlank { response.optString("message") }
            error(message.ifBlank { fallback + "（code=" + code + "）" })
        }
        return response
    }

    private fun apiGet(session: JSONObject, path: String): JSONObject {
        val url = HttpUrl.Builder().scheme("https").host(API_HOST)
            .addPathSegments(path.trimStart('/')).build()
        val response = apiRequest(session, url, "光鸭云盘账号校验失败")
        val code = response.optInt("code", 0)
        if (code != 0) {
            error(response.optString("msg").ifBlank { "光鸭云盘账号校验失败（code=" + code + "）" })
        }
        return response
    }

    fun list(context: Context, scope: String, parentId: String): List<CloudDriveItem> {
        val output = mutableListOf<CloudDriveItem>()
        var page = 0
        var total = Int.MAX_VALUE
        while (page < 100 && output.size < total) {
            val builder = HttpUrl.Builder().scheme("https").host(API_HOST)
                .addPathSegments("openapi/v1/file/get_file_list")
                .addQueryParameter("page", page.toString())
                .addQueryParameter("pageSize", "100")
                .addQueryParameter("orderBy", "3")
                .addQueryParameter("sortType", "1")
            if (parentId.isNotBlank()) builder.addQueryParameter("parentId", parentId)
            val json = apiGet(context, scope, builder.build(), "光鸭云盘目录读取失败")
            val data = json.optJSONObject("data") ?: JSONObject()
            val rows = data.optJSONArray("list") ?: JSONArray()
            total = data.optInt("total", 0)
            if (rows.length() == 0) break
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                val id = item.optString("fileId")
                val name = item.optString("fileName")
                if (id.isBlank() || name.isBlank()) continue
                output += CloudDriveItem(
                    id = id,
                    name = name,
                    parentId = item.optString("parentId").ifBlank { parentId },
                    isDirectory = item.optInt("resType", 0) == 2,
                    size = item.optLong("fileSize"),
                    path = name,
                    bizId = item.optString("bizId")
                )
            }
            if (rows.length() < 100) break
            page++
        }
        return output.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun queryUrl(path: String, vararg parameters: Pair<String, String>): HttpUrl {
        val builder = HttpUrl.Builder().scheme("https").host(API_HOST).addPathSegments(path.trimStart('/'))
        parameters.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        return builder.build()
    }

    fun directDownloadUrl(context: Context, scope: String, file: CloudDriveItem): String {
        if (file.bizId.isNotBlank()) {
            val vod = runCatching {
                apiGet(context, scope, queryUrl(
                    "openapi/v1/file/get_vod_download_url",
                    "fileId" to file.id,
                    "bizId" to file.bizId
                ), "光鸭云盘视频点播地址获取失败")
            }.getOrNull()
            val vodUrl = vod?.optJSONObject("data")?.optString("signedURL").orEmpty()
            if (vodUrl.startsWith("http", true)) return vodUrl
        } else {
            val detail = runCatching {
                apiGet(context, scope, queryUrl(
                    "openapi/v1/file/get_file_detail",
                    "fileId" to file.id
                ), "光鸭云盘文件详情获取失败")
            }.getOrNull()
            val videos = detail?.optJSONObject("data")?.optJSONArray("videoResource")
            if (videos != null && videos.length() > 0) {
                val bizId = videos.optJSONObject(0)?.optString("bizId").orEmpty()
                if (bizId.isNotBlank()) {
                    val vod = runCatching {
                        apiGet(context, scope, queryUrl(
                            "openapi/v1/file/get_vod_download_url",
                            "fileId" to file.id,
                            "bizId" to bizId
                        ), "光鸭云盘视频点播地址获取失败")
                    }.getOrNull()
                    val vodUrl = vod?.optJSONObject("data")?.optString("signedURL").orEmpty()
                    if (vodUrl.startsWith("http", true)) return vodUrl
                }
            }
        }
        val normal = apiGet(context, scope, queryUrl(
            "openapi/v1/file/get_res_download_url",
            "fileId" to file.id
        ), "光鸭云盘下载地址获取失败")
        return normal.optJSONObject("data")?.optString("signedURL")
            ?.takeIf { it.startsWith("http", true) }
            ?: error("光鸭云盘未返回可用下载地址")
    }

    private fun executeJson(request: Request, fallback: String): JSONObject =
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { JSONObject(text).optString("msg") }.getOrNull().orEmpty()
                error(detail.ifBlank { fallback + "（HTTP " + response.code + "）" })
            }
            runCatching { JSONObject(text) }.getOrElse { error(fallback + "：服务器返回内容无法识别") }
        }
}
