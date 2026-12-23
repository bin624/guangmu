package com.bin624.reeds.data.source

import android.content.Context
import android.util.Base64
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/** 中国移动云盘新个人云 API 适配，仅接受 Basic 前缀后的 Authorization 值。 */
object Drive139Auth {
    private const val PROVIDER = "移动云盘"
    private const val ROUTE_URL = "https://user-njs.yun.139.com/user/route/qryRoutePolicy"
    private const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36"
    private const val CLIENT_INFO = "||13|7.14.0|chrome|120.0.0.0|||windows 10||zh-CN|||dW5kZWZpbmVk||"
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS).followRedirects(true).build()

    fun hasCredentials(context: Context, scope: String): Boolean =
        !DriveCredentialVault.readSecret(context, PROVIDER, scope).isNullOrBlank()

    fun clear(context: Context, scope: String) {
        DriveCredentialVault.deleteSecret(context, PROVIDER, scope)
    }

    private fun md5(value: String, uppercase: Boolean = false): String {
        val hash = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return if (uppercase) hash.uppercase(Locale.US) else hash
    }

    private fun requestHeaders(body: String, authorization: String): Map<String, String> {
        val timestamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            .format(java.util.Date())
        val random = UUID.randomUUID().toString().replace("-", "").take(16)
        val encoded = URLEncoder.encode(body, "UTF-8")
            .replace("%21", "!").replace("%27", "'").replace("%28", "(")
            .replace("%29", ")").replace("%2A", "*").replace("+", "%20")
        val sorted = encoded.toCharArray().sorted().joinToString("")
        val base64 = Base64.encodeToString(sorted.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val sign = md5(md5(base64) + md5(timestamp + ":" + random), uppercase = true)
        return linkedMapOf(
            "Accept" to "application/json, text/plain, */*",
            "Authorization" to "Basic " + authorization,
            "CMS-DEVICE" to "default",
            "mcloud-channel" to "1000101",
            "mcloud-client" to "10701",
            "mcloud-route" to "001",
            "mcloud-sign" to timestamp + "," + random + "," + sign,
            "mcloud-version" to "7.14.0",
            "Origin" to "https://yun.139.com",
            "Referer" to "https://yun.139.com/w/",
            "x-DeviceInfo" to "||9|7.14.0|chrome|120.0.0.0|||windows 10||zh-CN|||",
            "x-huawei-channelSrc" to "10000034",
            "x-inner-ntwk" to "2",
            "x-m4c-caller" to "PC",
            "x-m4c-src" to "10002",
            "x-SvcType" to "1",
            "Inner-Hcy-Router-Https" to "1",
            "Caller" to "web",
            "X-Yun-Api-Version" to "v1",
            "X-Yun-App-Channel" to "10000034",
            "X-Yun-Channel-Source" to "10000034",
            "X-Yun-Client-Info" to CLIENT_INFO,
            "X-Yun-Module-Type" to "100",
            "X-Yun-Svc-Type" to "1",
            "User-Agent" to USER_AGENT
        )
    }

    private fun executeJson(request: Request, fallback: String): JSONObject =
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error(fallback + "（HTTP " + response.code + "）")
            runCatching { JSONObject(text) }.getOrElse { error(fallback + "：返回内容无法识别") }
        }

    private fun requestJson(url: String, method: String, body: JSONObject, authorization: String, fallback: String): JSONObject {
        val bodyText = body.toString()
        val headers = okhttp3.Headers.Builder()
        requestHeaders(bodyText, authorization).forEach { (name, value) -> headers.add(name, value) }
        val builder = Request.Builder().url(url).headers(headers.build())
        if (method == "POST") {
            builder.post(bodyText.toRequestBody("application/json; charset=utf-8".toMediaType()))
        } else {
            builder.get()
        }
        val result = executeJson(builder.build(), fallback)
        if (result.has("success") && !result.optBoolean("success")) {
            error(result.optString("message").ifBlank { fallback })
        }
        return result
    }

    private fun readSecret(context: Context, scope: String): JSONObject {
        val raw = DriveCredentialVault.readSecret(context, PROVIDER, scope)
            ?: error("移动云盘尚未授权，请先填写 Authorization")
        return JSONObject(raw)
    }

    fun saveAndValidate(context: Context, scope: String, authorization: String): String {
        val clean = authorization.trim().removePrefix("Basic ").trim()
        require(clean.isNotBlank()) { "请粘贴 Basic 后面的 Authorization 内容" }
        val decoded = runCatching { String(Base64.decode(clean, Base64.DEFAULT), Charsets.UTF_8) }.getOrNull().orEmpty()
        val chunks = decoded.split(":")
        if (chunks.size < 3 || chunks[1].isBlank()) {
            error("Authorization 格式无法识别，请确认复制的是请求头中 Basic 后面的完整值")
        }
        val account = chunks[1]
        val routeBody = JSONObject()
            .put("userInfo", JSONObject().put("userType", 1).put("accountType", 1).put("accountName", account))
            .put("modAddrType", 1)
        val route = requestJson(ROUTE_URL, "POST", routeBody, clean, "移动云盘服务节点查询失败")
        val routes = route.optJSONObject("data")?.optJSONArray("routePolicyList") ?: JSONArray()
        var host = ""
        for (i in 0 until routes.length()) {
            val item = routes.optJSONObject(i) ?: continue
            if (item.optString("modName") == "personal") {
                host = item.optString("httpsUrl").ifBlank { item.optString("httpUrl") }
                if (host.isNotBlank()) break
            }
        }
        if (host.isBlank()) error("移动云盘没有返回新个人云服务节点，请更新 Authorization 后重试")
        host = host.trimEnd('/')
        val value = JSONObject().put("authorization", clean).put("account", account).put("host", host)
        val first = listJson(value, "/")
        DriveCredentialVault.saveSecret(context, PROVIDER, scope, value.toString())
        return first.optString("success").ifBlank { "移动云盘授权已验证" }
    }

    fun list(context: Context, scope: String, parentId: String): List<CloudDriveItem> {
        val value = readSecret(context, scope)
        val result = mutableListOf<CloudDriveItem>()
        var cursor = ""
        var page = 0
        do {
            val body = JSONObject()
                .put("imageThumbnailStyleList", JSONArray().put("Small").put("Large"))
                .put("orderBy", "updated_at").put("orderDirection", "DESC")
                .put("pageInfo", JSONObject().put("pageCursor", cursor).put("pageSize", 100))
                .put("parentFileId", parentId.ifBlank { "/" })
            val response = requestJson(
                value.optString("host") + "/file/list", "POST", body,
                value.optString("authorization"), "移动云盘目录读取失败"
            )
            val data = response.optJSONObject("data") ?: JSONObject()
            val rows = data.optJSONArray("items") ?: JSONArray()
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                val id = item.optString("fileId")
                val name = item.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                result += CloudDriveItem(
                    id = id, name = name, parentId = parentId.ifBlank { "/" },
                    isDirectory = item.optString("type") == "folder",
                    size = item.optLong("size"), path = name
                )
            }
            cursor = data.optString("nextPageCursor")
            page++
        } while (cursor.isNotBlank() && page < 30)
        return result.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun listJson(value: JSONObject, parentId: String): JSONObject {
        val body = JSONObject()
            .put("imageThumbnailStyleList", JSONArray().put("Small").put("Large"))
            .put("orderBy", "updated_at").put("orderDirection", "DESC")
            .put("pageInfo", JSONObject().put("pageCursor", "").put("pageSize", 1))
            .put("parentFileId", parentId)
        return requestJson(
            value.optString("host") + "/file/list", "POST", body,
            value.optString("authorization"), "移动云盘授权验证失败"
        )
    }

    fun directDownloadUrl(context: Context, scope: String, file: CloudDriveItem): String {
        val value = readSecret(context, scope)
        val body = JSONObject().put("fileId", file.id)
        val response = requestJson(
            value.optString("host") + "/file/getDownloadUrl", "POST", body,
            value.optString("authorization"), "移动云盘下载地址获取失败"
        )
        val data = response.optJSONObject("data") ?: JSONObject()
        return data.optString("cdnUrl").ifBlank { data.optString("url") }
            .takeIf { it.startsWith("http", true) }
            ?: error("移动云盘没有返回可用的下载地址")
    }
}
