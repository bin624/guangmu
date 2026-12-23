package com.bin624.reeds.data.source

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Aliyun Drive Open adapter.
 * Refresh tokens come from the dedicated AList Aliyun Open OAuth flow; regular browser
 * cookies are not interchangeable with these tokens.
 */
object DriveAliyunAuth {
    private const val PROVIDER = "阿里云盘"
    private const val TOKEN_API = "https://api.alistgo.com/alist/ali_open/token"
    private const val API = "https://openapi.alipan.com"
    private const val OAUTH_PAGE = "https://alist.nn.ci/zh/tool/aliyundrive/request"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .build()

    fun authorizationPage(): String = OAUTH_PAGE

    fun hasCredentials(context: Context, scope: String): Boolean =
        !DriveCredentialVault.readSecret(context, PROVIDER, scope).isNullOrBlank()

    fun saveAndValidate(context: Context, scope: String, refreshToken: String): String {
        val clean = refreshToken.trim()
        require(clean.isNotBlank()) { "请先获取并粘贴阿里云盘 Open 刷新令牌" }
        val tokenPair = refreshWithService(clean)
        val info = postApi("/adrive/v1.0/user/getDriveInfo", tokenPair.second, JSONObject())
        val defaultDrive = info.optString("default_drive_id")
            .ifBlank { info.optString("resource_drive_id") }
            .ifBlank { info.optString("backup_drive_id") }
        if (defaultDrive.isBlank()) error("阿里云盘账号验证成功，但没有返回可用的云盘 ID")
        val secret = JSONObject()
            .put("refresh_token", tokenPair.first)
            .put("access_token", tokenPair.second)
            .put("drive_id", defaultDrive)
            .toString()
        DriveCredentialVault.saveSecret(context, PROVIDER, scope, secret)
        return info.optString("user_id").ifBlank { "阿里云盘账号已验证" }
    }

    fun clear(context: Context, scope: String) {
        DriveCredentialVault.deleteSecret(context, PROVIDER, scope)
    }

    private fun readSecret(context: Context, scope: String): JSONObject {
        val raw = DriveCredentialVault.readSecret(context, PROVIDER, scope)
            ?: error("阿里云盘尚未授权，请先获取并保存刷新令牌")
        return JSONObject(raw)
    }

    private fun saveSecret(context: Context, scope: String, value: JSONObject) {
        DriveCredentialVault.saveSecret(context, PROVIDER, scope, value.toString())
    }

    private fun refreshWithService(refreshToken: String): Pair<String, String> {
        val url = okhttp3.HttpUrl.Builder().scheme("https").host("api.alistgo.com")
            .addPathSegments("alist/ali_open/token")
            .addQueryParameter("refresh_ui", refreshToken)
            .addQueryParameter("server_use", "true")
            .addQueryParameter("driver_txt", "alicloud_qr")
            .build()
        val request = Request.Builder().url(url).get()
            .header("Accept", "application/json").build()
        val json = executeJson(request, "阿里云盘令牌刷新失败")
        val nextRefresh = json.optString("refresh_token")
        val access = json.optString("access_token")
        if (nextRefresh.isBlank() || access.isBlank()) {
            val message = json.optString("text").ifBlank { json.optString("message") }
            error(message.ifBlank { "阿里云盘令牌服务没有返回有效令牌" })
        }
        return nextRefresh to access
    }

    fun list(context: Context, scope: String, parentId: String): List<CloudDriveItem> {
        val output = mutableListOf<CloudDriveItem>()
        var marker = ""
        var page = 0
        do {
            val secret = readSecret(context, scope)
            val driveId = secret.optString("drive_id")
            if (driveId.isBlank()) error("阿里云盘授权信息缺少 drive_id，请重新授权")
            val body = JSONObject()
                .put("drive_id", driveId)
                .put("limit", 200)
                .put("parent_file_id", parentId.ifBlank { "root" })
                .put("order_by", "name")
                .put("order_direction", "ASC")
            if (marker.isNotBlank()) body.put("marker", marker)
            val response = authorizedPost(context, scope, "/adrive/v1.0/openFile/list", body)
            val rows = response.optJSONArray("items") ?: JSONArray()
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                val id = item.optString("file_id")
                val name = item.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                output += CloudDriveItem(
                    id = id,
                    name = name,
                    parentId = parentId,
                    isDirectory = item.optString("type") == "folder",
                    size = item.optLong("size"),
                    path = name
                )
            }
            marker = response.optString("next_marker")
            page++
        } while (marker.isNotBlank() && page < 30)
        return output.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    fun directDownloadUrl(context: Context, scope: String, file: CloudDriveItem): String {
        val secret = readSecret(context, scope)
        val driveId = secret.optString("drive_id")
        if (driveId.isBlank()) error("阿里云盘授权信息缺少 drive_id，请重新授权")
        val request = JSONObject()
            .put("drive_id", driveId)
            .put("file_id", file.id)
            .put("expire_sec", 14400)
        val response = authorizedPost(context, scope, "/adrive/v1.0/openFile/getDownloadUrl", request)
        return response.optString("url").takeIf { it.startsWith("http", true) }
            ?: error("阿里云盘没有返回可用的下载地址")
    }

    private fun authorizedPost(
        context: Context,
        scope: String,
        path: String,
        body: JSONObject
    ): JSONObject {
        val secret = readSecret(context, scope)
        var access = secret.optString("access_token")
        if (access.isBlank()) {
            val pair = refreshWithService(secret.optString("refresh_token"))
            secret.put("refresh_token", pair.first)
            secret.put("access_token", pair.second)
            saveSecret(context, scope, secret)
            access = pair.second
        }
        var response = postApi(path, access, body)
        val code = response.optString("code")
        if (code in setOf("AccessTokenInvalid", "AccessTokenExpired", "I400JD")) {
            val pair = refreshWithService(secret.optString("refresh_token"))
            secret.put("refresh_token", pair.first)
            secret.put("access_token", pair.second)
            saveSecret(context, scope, secret)
            response = postApi(path, pair.second, body)
        }
        val errorCode = response.optString("code")
        if (errorCode.isNotBlank()) {
            error(response.optString("message").ifBlank { errorCode })
        }
        return response
    }

    private fun postApi(path: String, accessToken: String, body: JSONObject): JSONObject {
        val request = Request.Builder().url(API + path).post(
            body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        ).header("Authorization", "Bearer " + accessToken)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/132.0.0.0 Mobile Safari/537.36")
            .build()
        return executeJson(request, "阿里云盘接口请求失败")
    }

    private fun executeJson(request: Request, fallback: String): JSONObject =
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
                error(detail.ifBlank { fallback + "（HTTP " + response.code + "）" })
            }
            runCatching { JSONObject(text) }.getOrElse { error(fallback + "：服务器返回内容无法识别") }
        }
}
