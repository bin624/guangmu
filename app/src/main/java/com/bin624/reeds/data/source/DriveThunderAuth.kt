package com.bin624.reeds.data.source

import android.content.Context
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/** 迅雷网盘适配：刷新令牌、设备标识和验证码令牌单独加密保存。 */
object DriveThunderAuth {
    private const val PROVIDER = "迅雷网盘"
    private const val API = "https://api-pan.xunlei.com/drive/v1"
    private const val XLUSER = "https://xluser-ssl.xunlei.com/v1"
    private const val CLIENT_ID = "Xp6vsxz_7IYVw2BB"
    private const val CLIENT_SECRET = "Xp6vsy4tN9toTVdMSpomVdXpRmES"
    private const val CLIENT_VERSION = "8.31.0.9726"
    private const val PACKAGE_NAME = "com.xunlei.downloadprovider"
    private const val API_UA = "ANDROID-com.xunlei.downloadprovider/8.31.0.9726 netWorkType/5G appid/40 deviceName/Xiaomi_M2004j7ac deviceModel/M2004J7AC OSVersion/12 protocolVersion/301 platformVersion/10 sdkVersion/512000 Oauth2Client/0.9 (Linux 4_14_186-perf-gddfs8vbb238b) (JAVA 0)"
    private const val DOWNLOAD_UA = "Dalvik/2.1.0 (Linux; U; Android 12; M2004J7AC Build/SP1A.210812.016)"
    private val algorithms = listOf(
        "9uJNVj/wLmdwKrJaVj/omlQ", "Oz64Lp0GigmChHMf/6TNfxx7O9PyopcczMsnf",
        "Eb+L7Ce+Ej48u", "jKY0", "ASr0zCl6v8W4aidjPK5KHd1Lq3t+vBFf41dqv5+fnOd",
        "wQlozdg6r1qxh0eRmt3QgNXOvSZO6q/GXK", "gmirk+ciAvIgA/cxUUCema47jr/YToixTT+Q6O",
        "5IiCoM9B1/788ntB", "P07JH0h6qoM6TSUAK2aL9T5s2QBVeY9JWvalf", "+oK0AN"
    )
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS).followRedirects(true).build()

    fun downloadUserAgent(): String = DOWNLOAD_UA
    fun hasCredentials(context: Context, scope: String): Boolean =
        !DriveCredentialVault.readSecret(context, PROVIDER, scope).isNullOrBlank()

    fun clear(context: Context, scope: String) {
        DriveCredentialVault.deleteSecret(context, PROVIDER, scope)
    }

    fun saveAndValidate(context: Context, scope: String, refreshToken: String): String {
        val clean = refreshToken.trim()
        require(clean.isNotBlank()) { "请填写迅雷网盘 RefreshToken" }
        val session = JSONObject()
            .put("refresh_token", clean)
            .put("device_id", UUID.randomUUID().toString().replace("-", ""))
            .put("client_id", CLIENT_ID)
            .put("client_secret", CLIENT_SECRET)
        refreshAccessToken(session)
        session.put("captcha_token", requestCaptcha(session))
        val firstPage = listJson(session, "")
        DriveCredentialVault.saveSecret(context, PROVIDER, scope, session.toString())
        return firstPage.optString("kind").ifBlank { "迅雷网盘账号已验证" }
    }

    private fun readSession(context: Context, scope: String): JSONObject {
        val raw = DriveCredentialVault.readSecret(context, PROVIDER, scope)
            ?: error("迅雷网盘尚未授权，请先填写 RefreshToken")
        return JSONObject(raw)
    }

    private fun refreshAccessToken(session: JSONObject) {
        val body = JSONObject()
            .put("grant_type", "refresh_token")
            .put("refresh_token", session.optString("refresh_token"))
            .put("client_id", session.optString("client_id", CLIENT_ID))
            .put("client_secret", session.optString("client_secret", CLIENT_SECRET))
            .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(XLUSER + "/auth/token").post(body)
            .header("User-Agent", API_UA).header("Accept", "application/json").build()
        val response = executeJson(request, "迅雷网盘令牌刷新失败")
        if (response.optString("access_token").isBlank()) {
            error(response.optString("error_description").ifBlank { "迅雷未返回 AccessToken" })
        }
        session.put("refresh_token", response.optString("refresh_token").ifBlank { session.optString("refresh_token") })
            .put("access_token", response.optString("access_token"))
            .put("token_type", response.optString("token_type").ifBlank { "Bearer" })
            .put("user_id", response.optString("user_id"))
            .put("expires_at", System.currentTimeMillis() + response.optLong("expires_in", 3600) * 1000L)
    }

    private fun md5(value: String): String =
        MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun requestCaptcha(session: JSONObject): String {
        val timestamp = System.currentTimeMillis().toString()
        var signature = CLIENT_ID + CLIENT_VERSION + PACKAGE_NAME + session.optString("device_id") + timestamp
        algorithms.forEach { signature = md5(signature + it) }
        val body = JSONObject()
            .put("action", "GET:/drive/v1/files")
            .put("captcha_token", session.optString("captcha_token"))
            .put("client_id", CLIENT_ID)
            .put("device_id", session.optString("device_id"))
            .put("meta", JSONObject()
                .put("client_version", CLIENT_VERSION)
                .put("package_name", PACKAGE_NAME)
                .put("user_id", session.optString("user_id"))
                .put("timestamp", timestamp)
                .put("captcha_sign", "1." + signature))
            .put("redirect_uri", "xlaccsdk01://xunlei.com/callback?state=harbor")
            .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(XLUSER + "/shield/captcha/init").post(body)
            .header("User-Agent", API_UA).header("x-client-id", CLIENT_ID)
            .header("x-client-version", CLIENT_VERSION)
            .header("x-device-id", session.optString("device_id"))
            .header("Accept", "application/json").build()
        val response = executeJson(request, "迅雷验证码令牌获取失败")
        val verifyUrl = response.optString("url")
        if (verifyUrl.isNotBlank()) {
            error("迅雷账号触发了额外安全验证，请先在官方验证页完成验证，然后重新授权：" + verifyUrl)
        }
        return response.optString("captcha_token").takeIf { it.isNotBlank() }
            ?: error("迅雷没有返回验证码令牌")
    }

    private fun ensureSession(context: Context, scope: String): JSONObject {
        val session = readSession(context, scope)
        if (session.optString("access_token").isBlank() ||
            session.optLong("expires_at", 0L) < System.currentTimeMillis() + 60_000L
        ) {
            refreshAccessToken(session)
            session.put("captcha_token", requestCaptcha(session))
            DriveCredentialVault.saveSecret(context, PROVIDER, scope, session.toString())
        }
        return session
    }

    fun list(context: Context, scope: String, parentId: String): List<CloudDriveItem> {
        val session = ensureSession(context, scope)
        val output = mutableListOf<CloudDriveItem>()
        var cursor = ""
        var page = 0
        do {
            val response = listJson(session, parentId, cursor)
            val rows = response.optJSONArray("files") ?: JSONArray()
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                val id = item.optString("id")
                val name = item.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                output += CloudDriveItem(
                    id = id, name = name, parentId = parentId,
                    isDirectory = item.optString("kind") == "drive#folder",
                    size = item.optString("size").toLongOrNull() ?: item.optLong("size"),
                    path = name
                )
            }
            cursor = response.optString("next_page_token")
            page++
        } while (cursor.isNotBlank() && page < 30)
        return output.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun listJson(session: JSONObject, parentId: String, cursor: String = ""): JSONObject {
        val url = HttpUrl.Builder().scheme("https").host("api-pan.xunlei.com")
            .addPathSegments("drive/v1/files")
            .addQueryParameter("space", "").addQueryParameter("__type", "drive")
            .addQueryParameter("refresh", "true").addQueryParameter("__sync", "true")
            .addQueryParameter("parent_id", parentId).addQueryParameter("page_token", cursor)
            .addQueryParameter("with_audit", "true").addQueryParameter("limit", "100")
            .addQueryParameter("filters", """{"phase":{"eq":"PHASE_TYPE_COMPLETE"},"trashed":{"eq":false}}""")
            .build()
        return apiCall(session, url.toString(), "GET", null, "迅雷网盘目录读取失败")
    }

    fun directDownloadUrl(context: Context, scope: String, file: CloudDriveItem): String {
        val session = ensureSession(context, scope)
        val requestUrl = API + "/files/" + java.net.URLEncoder.encode(file.id, "UTF-8")
        val response = apiCall(session, requestUrl, "GET", null, "迅雷文件信息读取失败")
        val media = response.optJSONArray("medias") ?: JSONArray()
        val streamUrl = (0 until media.length()).firstNotNullOfOrNull { index ->
            media.optJSONObject(index)?.optJSONObject("link")?.optString("url")?.takeIf { it.isNotBlank() }
        }.orEmpty()
        val direct = response.optString("web_content_link").ifBlank { streamUrl }
        return direct.takeIf { it.startsWith("http", true) }
            ?: error("迅雷没有返回可用的视频播放链接")
    }

    private fun apiCall(
        session: JSONObject, url: String, method: String, body: okhttp3.RequestBody?, fallback: String
    ): JSONObject {
        val builder = Request.Builder().url(url)
            .header("Authorization", session.optString("token_type", "Bearer") + " " + session.optString("access_token"))
            .header("X-Captcha-Token", session.optString("captcha_token"))
            .header("User-Agent", API_UA).header("x-device-id", session.optString("device_id"))
            .header("x-client-id", CLIENT_ID).header("x-client-version", CLIENT_VERSION)
            .header("Accept", "application/json;charset=UTF-8")
        if (method == "POST") builder.post(body ?: "{}".toRequestBody("application/json".toMediaType()))
        else builder.get()
        val response = executeJson(builder.build(), fallback)
        val code = response.optLong("error_code", 0L)
        if (code != 0L) {
            error(response.optString("error_description").ifBlank { response.optString("error").ifBlank { fallback + "（" + code + "）" } })
        }
        return response
    }

    private fun executeJson(request: Request, fallback: String): JSONObject =
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching { JSONObject(text).optString("error_description") }.getOrNull().orEmpty()
                error(detail.ifBlank { fallback + "（HTTP " + response.code + "）" })
            }
            runCatching { JSONObject(text) }.getOrElse { error(fallback + "：服务器返回内容无法识别") }
        }
}
