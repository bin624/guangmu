package com.bin624.reeds.data.source

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.FormBody
import java.util.concurrent.TimeUnit

data class Drive115DeviceCode(
    val uid: String,
    val time: String,
    val sign: String,
    val qrcode: String,
    val codeVerifier: String
)

data class Drive115Tokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long
)

data class Drive115File(
    val fileId: String,
    val name: String,
    val pickCode: String,
    val parentId: String,
    val extension: String,
    val isDirectory: Boolean = false
)

object Drive115Auth {
    private const val PREFS = "guangmu_drive_secure"
    private const val KEY_ALIAS = "guangmu_115_token_key"
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    fun begin(clientId: String): Drive115DeviceCode {
        require(clientId.isNotBlank()) { "请先填写 115 开放平台 AppID" }
        val verifierBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val challengeBytes = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.UTF_8))
        val challenge = Base64.encodeToString(challengeBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val body = FormBody.Builder()
            .add("client_id", clientId.trim())
            .add("code_challenge", challenge)
            .add("code_challenge_method", "sha256")
            .build()
        val request = Request.Builder().url("https://passportapi.115.com/open/authDeviceCode").post(body).build()
        val json = client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("申请二维码失败（HTTP ${response.code}）")
            JSONObject(text)
        }
        if (json.optInt("code", -1) != 0) error(json.optString("message").ifBlank { "115 暂时无法创建授权" })
        val data = json.optJSONObject("data") ?: error("115 返回的授权数据不完整")
        return Drive115DeviceCode(
            uid = data.optString("uid").takeIf { it.isNotBlank() } ?: error("缺少设备码"),
            time = data.optString("time"),
            sign = data.optString("sign"),
            qrcode = data.optString("qrcode").takeIf { it.isNotBlank() } ?: error("缺少二维码内容"),
            codeVerifier = verifier
        )
    }

    fun poll(session: Drive115DeviceCode): Int {
        val url = "https://qrcodeapi.115.com/get/status/?uid=${enc(session.uid)}&time=${enc(session.time)}&sign=${enc(session.sign)}"
        val request = Request.Builder().url(url).get().build()
        val json = client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("查询扫码状态失败（HTTP ${response.code}）")
            JSONObject(text)
        }
        if (json.optInt("state", 0) == 0) return -1
        val data = json.optJSONObject("data") ?: return 0
        return when (data.optInt("status", 0)) {
            1 -> 1
            2 -> 2
            else -> 0
        }
    }

    fun exchange(session: Drive115DeviceCode): Drive115Tokens {
        val body = FormBody.Builder()
            .add("uid", session.uid)
            .add("code_verifier", session.codeVerifier)
            .build()
        val request = Request.Builder().url("https://passportapi.115.com/open/deviceCodeToToken").post(body).build()
        val json = client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("获取 115 令牌失败（HTTP ${response.code}）")
            JSONObject(text)
        }
        if (json.optInt("code", -1) != 0) error(json.optString("message").ifBlank { "115 授权未完成" })
        val data = json.optJSONObject("data") ?: error("115 未返回令牌")
        return Drive115Tokens(
            data.optString("access_token").takeIf { it.isNotBlank() } ?: error("缺少访问令牌"),
            data.optString("refresh_token").takeIf { it.isNotBlank() } ?: error("缺少刷新令牌"),
            data.optLong("expires_in", 7200L)
        )
    }

    fun saveTokens(context: Context, tokens: Drive115Tokens) {
        val payload = JSONObject().apply {
            put("access_token", tokens.accessToken)
            put("refresh_token", tokens.refreshToken)
            put("expires_at", System.currentTimeMillis() + tokens.expiresIn * 1000L)
        }.toString()
        val encrypted = encrypt(payload.toByteArray(StandardCharsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("115_tokens", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    fun hasValidSession(context: Context): Boolean {
        val tokens = readTokens(context) ?: return false
        return tokens.optString("refresh_token").isNotBlank()
    }

    fun refresh(context: Context): String {
        val old = readTokens(context) ?: error("115 尚未登录")
        if (old.optLong("expires_at") > System.currentTimeMillis() + 60_000L) {
            return old.optString("access_token")
        }
        val body = FormBody.Builder().add("refresh_token", old.getString("refresh_token")).build()
        val request = Request.Builder().url("https://passportapi.115.com/open/refreshToken").post(body).build()
        val json = client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("115 令牌刷新失败（HTTP ${response.code}），请重新授权")
            JSONObject(text)
        }
        if (json.optInt("code", -1) != 0) error(json.optString("message").ifBlank { "115 授权已失效，请重新登录" })
        val data = json.optJSONObject("data") ?: error("115 刷新令牌响应无效")
        val tokens = Drive115Tokens(
            data.optString("access_token").takeIf { it.isNotBlank() } ?: error("刷新后缺少访问令牌"),
            data.optString("refresh_token").takeIf { it.isNotBlank() } ?: error("刷新后缺少刷新令牌"),
            data.optLong("expires_in", 7200L)
        )
        saveTokens(context, tokens)
        return tokens.accessToken
    }

    /**
     * Searches the signed-in user's own 115 drive using the official Open Platform API.
     * The access token is refreshed before every request when it is near expiry.
     */
    fun searchFiles(context: Context, keyword: String, limit: Int = 30): List<Drive115File> {
        require(keyword.isNotBlank()) { "请输入网盘搜索关键词" }
        val accessToken = refresh(context)
        val url = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host("proapi.115.com")
            .addPathSegments("open/ufile/search")
            .addQueryParameter("search_value", keyword.trim())
            .addQueryParameter("limit", limit.coerceIn(1, 100).toString())
            .addQueryParameter("offset", "0")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .get()
            .build()
        val json = client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("115 网盘搜索失败（HTTP ${response.code}）")
            JSONObject(text)
        }
        if (json.has("code") && json.optInt("code", 0) != 0) {
            error(json.optString("message").ifBlank { "115 网盘搜索接口返回错误" })
        }
        val rawData = json.opt("data")
        val rows = when (rawData) {
            is org.json.JSONArray -> rawData
            is JSONObject -> rawData.optJSONArray("data") ?: rawData.optJSONArray("list")
            else -> null
        } ?: return emptyList()
        return buildList {
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                val name = item.optString("file_name").ifBlank { item.optString("fn") }
                if (name.isBlank()) continue
                add(
                    Drive115File(
                        fileId = item.optString("file_id").ifBlank { item.optString("fid") },
                        name = name,
                        pickCode = item.optString("pick_code"),
                        parentId = item.optString("parent_id").ifBlank { item.optString("pid") },
                        extension = item.optString("ico").ifBlank { name.substringAfterLast('.', "") }
                    )
                )
            }
        }
    }

    /**
     * Lists the direct children of a folder through the 115 Open Platform API.
     * Folder IDs use the provider's cid/fid values; "0" is the drive root.
     */
    fun listFolder(context: Context, folderId: String = "0", limit: Int = 200): List<Drive115File> {
        val accessToken = refresh(context)
        val url = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host("proapi.115.com")
            .addPathSegments("open/ufile/files")
            .addQueryParameter("cid", folderId.ifBlank { "0" })
            .addQueryParameter("limit", limit.coerceIn(1, 500).toString())
            .addQueryParameter("offset", "0")
            .addQueryParameter("stdir", "1")
            .addQueryParameter("show_dir", "1")
            .addQueryParameter("custom_order", "2")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .get()
            .build()
        val json = client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("115 网盘目录读取失败（HTTP ${response.code}）")
            JSONObject(text)
        }
        if (json.has("code") && json.optInt("code", 0) != 0) {
            error(json.optString("message").ifBlank { "115 网盘目录接口返回错误" })
        }
        val dataObject = json.optJSONObject("data")
        val rows = json.optJSONArray("data")
            ?: dataObject?.optJSONArray("data")
            ?: dataObject?.optJSONArray("list")
            ?: return emptyList()
        return buildList {
            for (i in 0 until rows.length()) {
                val item = rows.optJSONObject(i) ?: continue
                val name = item.optString("fn")
                    .ifBlank { item.optString("file_name") }
                    .ifBlank { item.optString("n") }
                if (name.isBlank()) continue
                val category = item.optString("fc")
                val isDirectory = category == "0" || item.optInt("is_dir", 0) == 1 ||
                    item.optInt("isdir", 0) == 1 || item.optInt("dir", 0) == 1
                add(
                    Drive115File(
                        fileId = item.optString("fid").ifBlank { item.optString("file_id") },
                        name = name,
                        pickCode = item.optString("pc").ifBlank { item.optString("pick_code") },
                        parentId = item.optString("pid").ifBlank { item.optString("parent_id") },
                        extension = item.optString("ico").ifBlank { name.substringAfterLast('.', "") },
                        isDirectory = isDirectory
                    )
                )
            }
        }
    }

    fun logout(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("115_tokens").apply()
    }

    private fun readTokens(context: Context): JSONObject? = runCatching {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("115_tokens", null) ?: return null
        val decrypted = decrypt(Base64.decode(encoded, Base64.NO_WRAP))
        JSONObject(String(decrypted, StandardCharsets.UTF_8))
    }.getOrNull()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun key(): java.security.Key {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? java.security.Key)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(data)
        return byteArrayOf(iv.size.toByte()) + iv + encrypted
    }

    private fun decrypt(payload: ByteArray): ByteArray {
        val ivSize = payload.first().toInt() and 0xff
        val iv = payload.copyOfRange(1, 1 + ivSize)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(payload.copyOfRange(1 + ivSize, payload.size))
    }
}
