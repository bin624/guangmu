package com.bin624.reeds.data.source

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypted, provider-scoped storage for cloud-drive cookies.
 * Cookie values never go into ManagedResource JSON or exported configuration.
 */
object DriveCredentialVault {
    private const val PREFS = "guangmu_drive_secure"
    private const val KEY_ALIAS = "guangmu_drive_cookie_key"

    fun providerKey(provider: String): String = when (provider) {
        "夸克网盘" -> "quark"
        "百度网盘" -> "baidu"
        "阿里云盘" -> "aliyun"
        "UC 网盘" -> "uc"
        "115 网盘" -> "115"
        "天翼云盘" -> "tianyi"
        "迅雷网盘" -> "xunlei"
        "123 云盘" -> "123pan"
        "光鸭云盘" -> "guangya"
        "移动云盘" -> "mobile"
        else -> provider.lowercase().replace(Regex("[^a-z0-9_-]"), "_")
    }

    private fun storageKey(provider: String, scopeKey: String): String {
        val scope = scopeKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "drive_cookie_${providerKey(provider)}_$scope"
    }

    fun saveCookie(context: Context, provider: String, scopeKey: String, cookie: String) {
        val clean = cookie.trim()
        require(clean.isNotBlank()) { "Cookie 不能为空" }
        val encrypted = encrypt(clean.toByteArray(StandardCharsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(storageKey(provider, scopeKey), Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun readCookie(context: Context, provider: String, scopeKey: String): String? = runCatching {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(storageKey(provider, scopeKey), null) ?: return null
        val bytes = decrypt(Base64.decode(value, Base64.NO_WRAP))
        String(bytes, StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
    }.getOrNull()

    fun hasCookie(context: Context, provider: String, scopeKey: String): Boolean =
        !readCookie(context, provider, scopeKey).isNullOrBlank()

    private fun secretStorageKey(provider: String, scopeKey: String): String {
        val scope = scopeKey.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "drive_secret_${providerKey(provider)}_$scope"
    }

    fun saveSecret(context: Context, provider: String, scopeKey: String, value: String) {
        require(value.isNotBlank()) { "凭证内容不能为空" }
        val encrypted = encrypt(value.toByteArray(StandardCharsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(secretStorageKey(provider, scopeKey), Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun readSecret(context: Context, provider: String, scopeKey: String): String? = runCatching {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(secretStorageKey(provider, scopeKey), null) ?: return null
        String(decrypt(Base64.decode(value, Base64.NO_WRAP)), StandardCharsets.UTF_8)
            .takeIf { it.isNotBlank() }
    }.getOrNull()

    fun deleteSecret(context: Context, provider: String, scopeKey: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(secretStorageKey(provider, scopeKey)).apply()
    }

    fun deleteCookie(context: Context, provider: String, scopeKey: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(storageKey(provider, scopeKey)).apply()
    }

    fun moveCookie(context: Context, provider: String, fromScope: String, toScope: String) {
        if (fromScope == toScope) return
        val cookie = readCookie(context, provider, fromScope) ?: return
        saveCookie(context, provider, toScope, cookie)
        deleteCookie(context, provider, fromScope)
    }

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
        return byteArrayOf(iv.size.toByte()) + iv + cipher.doFinal(data)
    }

    private fun decrypt(payload: ByteArray): ByteArray {
        require(payload.isNotEmpty()) { "凭证数据无效" }
        val ivSize = payload.first().toInt() and 0xff
        require(ivSize in 12..16 && payload.size > ivSize + 1) { "凭证数据不完整" }
        val iv = payload.copyOfRange(1, 1 + ivSize)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(payload.copyOfRange(1 + ivSize, payload.size))
    }
}

data class QuarkQrSession(
    val token: String,
    val requestId: String,
    val qrContent: String
)

data class QuarkQrPoll(
    val serviceTicket: String?,
    val status: Int
)

/**
 * Quark QR login and Cookie validation.
 *
 * The QR flow uses Quark's one-time ticket endpoints. The full Cookie is read from
 * Set-Cookie headers on /account/info and is then verified before it is stored.
 */
object QuarkDriveAuth {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun beginQrLogin(): QuarkQrSession {
        val requestId = UUID.randomUUID().toString()
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("uop.quark.cn")
            .addPathSegments("cas/ajax/getTokenForQrcodeLogin")
            .addQueryParameter("pr", "ucpro")
            .addQueryParameter("fr", "pc")
            .addQueryParameter("sys", "win32")
            .addQueryParameter("client_id", "386")
            .addQueryParameter("v", "1.2")
            .addQueryParameter("uc_param_str", "utprfr")
            .addQueryParameter("request_id", requestId)
            .build()
        val json = executeJson(Request.Builder().url(url).get().build(), "申请夸克二维码失败")
        if (json.optInt("status", -1) != 2000000) {
            error(json.optString("message").ifBlank { "夸克暂时无法创建扫码登录" })
        }
        val token = json.optJSONObject("data")?.optJSONObject("members")
            ?.optString("token").orEmpty()
        if (token.isBlank()) error("夸克没有返回二维码令牌")
        val qrContent = "https://su.quark.cn/4_eMHBJ?token=$token&client_id=386&sch=pckk@other_ch&sve=3.24.0&ssb=weblogin&uc_param_str=&uc_biz_str=S:custom|OPT:SAREA@0|OPT:IMMERSIVE@1|OPT:BACK_BTN_STYLE@0"
        return QuarkQrSession(token, requestId, qrContent)
    }

    fun pollQrLogin(session: QuarkQrSession): QuarkQrPoll {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("uop.quark.cn")
            .addPathSegments("cas/ajax/getServiceTicketByQrcodeToken")
            .addQueryParameter("pr", "ucpro")
            .addQueryParameter("fr", "pc")
            .addQueryParameter("sys", "win32")
            .addQueryParameter("client_id", "386")
            .addQueryParameter("v", "1.2")
            .addQueryParameter("uc_param_str", "utprfr")
            .addQueryParameter("token", session.token)
            .addQueryParameter("request_id", session.requestId)
            .build()
        val json = executeJson(Request.Builder().url(url).get().build(), "查询夸克扫码状态失败")
        val status = json.optInt("status", -1)
        if (status == 2000000) {
            val ticket = json.optJSONObject("data")?.optJSONObject("members")
                ?.optString("service_ticket").orEmpty()
            if (ticket.isBlank()) error("夸克已返回成功状态，但没有服务票据")
            return QuarkQrPoll(ticket, status)
        }
        if (status == 50004001 || status == 0) return QuarkQrPoll(null, status)
        if (status == 50004002) error("二维码已过期，请重新获取")
        if (status == 50004003) error("夸克登录失败，请重新扫码")
        if (status == 50004004) error("已取消夸克登录")
        error(json.optString("message").ifBlank { "夸克扫码状态异常（$status）" })
    }

    fun exchangeTicketForCookie(serviceTicket: String): String {
        val jar = RecordingCookieJar()
        val sessionClient = client.newBuilder().cookieJar(jar).build()
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("pan.quark.cn")
            .addPathSegments("account/info")
            .addQueryParameter("st", serviceTicket)
            .addQueryParameter("lw", "scan")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", pcUserAgent)
            .header("Referer", "https://pan.quark.cn/")
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        sessionClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("兑换夸克登录凭证失败（HTTP ${response.code}）")
            val cookie = jar.cookieHeader()
            if (cookie.isBlank()) {
                error("夸克没有返回登录 Cookie，请改用 Cookie 或网页登录")
            }
            return refreshCookie(cookie)
        }
    }

    /**
     * Refresh the PC cloud-drive session immediately after login.
     * QR exchange may initially set __pus/__kps; this endpoint commonly issues __puus,
     * which is required by later cloud-drive operations.
     */
    fun refreshCookie(cookie: String): String {
        val clean = cookie.trim()
        if (clean.isBlank()) error("夸克 Cookie 不能为空")
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("drive-pc.quark.cn")
            .addPathSegments("1/clouddrive/auth/pc/flush")
            .addQueryParameter("pr", "ucpro")
            .addQueryParameter("fr", "pc")
            .addQueryParameter("sys", "win32")
            .addQueryParameter("uc_param_str", "")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Cookie", clean)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) quark-cloud-drive/2.5.56 Chrome/100.0.4896.160 Electron/18.3.5.12-a038f7b798 Safari/537.36 Channel/pckk_other_ch"
            )
            .header("Origin", "https://pan.quark.cn")
            .header("Referer", "https://pan.quark.cn/")
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                val additions = response.headers.values("Set-Cookie")
                    .mapNotNull { Cookie.parse(url, it) }
                    .filter {
                        it.domain.endsWith("quark.cn", ignoreCase = true) &&
                            it.expiresAt > System.currentTimeMillis()
                    }
                    .joinToString("; ") { "${it.name}=${it.value}" }
                mergeCookieHeaders(clean, additions)
            }
        }.getOrDefault(clean)
    }

    private fun mergeCookieHeaders(vararg headers: String): String {
        val values = linkedMapOf<String, String>()
        headers.forEach { header ->
            header.split(";").forEach { raw ->
                val part = raw.trim()
                val separator = part.indexOf('=')
                if (separator > 0) {
                    val name = part.substring(0, separator).trim()
                    if (name.isNotBlank()) values[name] = part
                }
            }
        }
        return values.values.joinToString("; ")
    }

    /** Returns the account nickname when the supplied Cookie is accepted by Quark. */
    fun validateCookie(cookie: String): String {
        val clean = cookie.trim()
        val pairs = clean.split(";").mapNotNull {
            val index = it.indexOf('=')
            if (index <= 0) null else it.substring(0, index).trim() to it.substring(index + 1).trim()
        }.toMap()
        if (pairs["__pus"].isNullOrBlank() && pairs["__puus"].isNullOrBlank()) {
            error("Cookie 缺少夸克登录凭证（__pus 或 __puus）")
        }
        if (pairs["__uid"].isNullOrBlank()) {
            error("Cookie 缺少 __uid，请复制完整 Cookie 整串")
        }
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("pan.quark.cn")
            .addPathSegments("account/info")
            .addQueryParameter("fr", "pc")
            .addQueryParameter("platform", "pc")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Cookie", clean)
            .header("User-Agent", pcUserAgent)
            .header("Origin", "https://pan.quark.cn")
            .header("Referer", "https://pan.quark.cn/")
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        val json = executeJson(request, "夸克 Cookie 验证失败")
        val data = json.optJSONObject("data")
        if (data == null || data.length() == 0) {
            error(json.optString("message").ifBlank { "Cookie 无效或已经过期" })
        }
        return data.optString("nickname").ifBlank { data.optString("nick_name") }
            .ifBlank { "夸克账号已验证" }
    }

    private fun executeJson(request: Request, fallback: String): JSONObject {
        return client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("$fallback（HTTP ${response.code}）")
            runCatching { JSONObject(text) }.getOrElse { error("$fallback：服务器返回内容无法识别") }
        }
    }

    private val pcUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/132.0.0.0 Safari/537.36"

    private val userAgent =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/132.0.0.0 Mobile Safari/537.36"

    private class RecordingCookieJar : CookieJar {
        private val lock = Any()
        private val cookies = linkedMapOf<String, Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(lock) {
                cookies.forEach { cookie ->
                    this.cookies["${cookie.name}@${cookie.domain}"] = cookie
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            synchronized(lock) { cookies.values.filter { it.matches(url) } }

        fun cookieHeader(): String = synchronized(lock) {
            cookies.values
                .filter { it.domain.endsWith("quark.cn", ignoreCase = true) && it.expiresAt > System.currentTimeMillis() }
                .joinToString("; ") { "${it.name}=${it.value}" }
        }
    }
}
