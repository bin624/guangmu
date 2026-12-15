package com.bin624.reeds.data.source

import android.content.Context
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class CloudDriveItem(
    val id: String,
    val name: String,
    val parentId: String,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val path: String = ""
)

data class DriveFolderSelection(
    val folderId: String,
    val folderName: String,
    val folderPath: String
)

/**
 * Stores the selected media root independently for every provider and media-source record.
 * Folder metadata is not a credential; cookies/tokens remain in DriveCredentialVault.
 */
object DriveMediaFolderVault {
    private const val PREFS = "guangmu_drive_secure"

    private fun key(provider: String, scope: String): String {
        val providerKey = DriveCredentialVault.providerKey(provider)
        val safeScope = scope.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "drive_media_root_${providerKey}_${safeScope}"
    }

    fun read(context: Context, provider: String, scope: String): DriveFolderSelection? = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key(provider, scope), null) ?: return null
        val json = JSONObject(raw)
        DriveFolderSelection(
            folderId = json.optString("id"),
            folderName = json.optString("name"),
            folderPath = json.optString("path")
        )
    }.getOrNull()

    fun save(context: Context, provider: String, scope: String, selection: DriveFolderSelection) {
        val json = JSONObject().apply {
            put("id", selection.folderId)
            put("name", selection.folderName)
            put("path", selection.folderPath)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key(provider, scope), json.toString()).apply()
    }

    fun deleteSelection(context: Context, provider: String, scope: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key(provider, scope)).apply()
    }

    fun moveSelection(context: Context, provider: String, fromScope: String, toScope: String) {
        if (fromScope == toScope) return
        val selection = read(context, provider, fromScope) ?: return
        save(context, provider, toScope, selection)
        deleteSelection(context, provider, fromScope)
    }
}

/**
 * Provider adapters for browsing a user's own drive. A login cookie alone is not treated
 * as proof that a provider's directory API is supported.
 */
object CloudDriveFolderApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun list(
        context: Context,
        provider: String,
        credentialScope: String,
        folderId: String
    ): List<CloudDriveItem> = when (provider) {
        "夸克网盘" -> listQuark(
            DriveCredentialVault.readCookie(context, provider, credentialScope)
                ?: error("夸克尚未登录，请先完成 Cookie / 扫码 / 网页登录"),
            folderId
        )
        "百度网盘" -> listBaidu(
            DriveCredentialVault.readCookie(context, provider, credentialScope)
                ?: error("百度网盘尚未登录，请先完成网页登录并读取 Cookie"),
            folderId
        ),
        "UC 网盘" -> listUc(
            DriveCredentialVault.readCookie(context, provider, credentialScope)
                ?: error("UC 网盘尚未登录，请先完成网页登录并读取 Cookie"),
            folderId
        )
        "115 网盘" -> Drive115Auth.listFolder(context, folderId).map { file ->
            CloudDriveItem(
                id = file.fileId,
                name = file.name,
                parentId = file.parentId,
                isDirectory = file.isDirectory,
                path = file.name
            )
        }
        else -> error("当前版本已保留该网盘登录凭证，但暂未接入 ${provider} 的真实目录接口。")
    }

    private fun listQuark(cookie: String, parentId: String): List<CloudDriveItem> {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("drive-pc.quark.cn")
            .addPathSegments("1/clouddrive/file/sort")
            .addQueryParameter("pr", "ucpro")
            .addQueryParameter("fr", "pc")
            .addQueryParameter("uc_param_str", "")
            .addQueryParameter("pdir_fid", parentId.ifBlank { "0" })
            .addQueryParameter("_page", "1")
            .addQueryParameter("_size", "100")
            .addQueryParameter("_fetch_total", "1")
            .addQueryParameter("_fetch_sub_dirs", "0")
            .addQueryParameter("_sort", "file_type:asc,file_name:asc")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Cookie", cookie)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/132.0.0.0 Safari/537.36")
            .header("Origin", "https://pan.quark.cn")
            .header("Referer", "https://pan.quark.cn/")
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        val json = executeJson(request, "夸克网盘目录读取失败")
        val code = json.optInt("code", 0)
        val status = json.optInt("status", 2000000)
        if (code != 0 && status != 2000000) {
            error(json.optString("message").ifBlank { "夸克网盘登录状态失效（$code）" })
        }
        val rows = json.optJSONObject("data")?.optJSONArray("list") ?: return emptyList()
        return buildList {
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                val name = item.optString("file_name")
                val id = item.optString("fid")
                if (name.isBlank() || id.isBlank()) continue
                val isDirectory = item.optInt("dir", if (item.optBoolean("dir")) 1 else 0) == 1 ||
                    item.optInt("file_type", -1) == 0
                add(
                    CloudDriveItem(
                        id = id,
                        name = name,
                        parentId = item.optString("pdir_fid", parentId),
                        isDirectory = isDirectory,
                        size = item.optLong("size", 0L)
                    )
                )
            }
        }.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun listUc(cookie: String, parentId: String): List<CloudDriveItem> {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("pc-api.uc.cn")
            .addPathSegments("1/clouddrive/file/sort")
            .addQueryParameter("pr", "UCBrowser")
            .addQueryParameter("fr", "pc")
            .addQueryParameter("uc_param_str", "")
            .addQueryParameter("pdir_fid", parentId.ifBlank { "0" })
            .addQueryParameter("_page", "1")
            .addQueryParameter("_size", "100")
            .addQueryParameter("_fetch_total", "1")
            .addQueryParameter("_fetch_sub_dirs", "0")
            .addQueryParameter("_sort", "file_type:asc,updated_at:desc")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Cookie", cookie)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/132.0.0.0 Safari/537.36")
            .header("Origin", "https://drive.uc.cn")
            .header("Referer", "https://drive.uc.cn/")
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        val json = executeJson(request, "UC 网盘目录读取失败")
        val code = json.optInt("code", 0)
        val status = json.optInt("status", 2000000)
        if (code != 0 && status != 2000000) {
            error(json.optString("message").ifBlank { "UC 网盘登录状态失效（$code）" })
        }
        val rows = json.optJSONObject("data")?.optJSONArray("list") ?: return emptyList()
        return buildList {
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                val name = item.optString("file_name")
                val id = item.optString("fid")
                if (name.isBlank() || id.isBlank()) continue
                val isDirectory = item.optInt("dir", if (item.optBoolean("dir")) 1 else 0) == 1 ||
                    item.optInt("file_type", -1) == 0
                add(
                    CloudDriveItem(
                        id = id,
                        name = name,
                        parentId = item.optString("pdir_fid", parentId),
                        isDirectory = isDirectory,
                        size = item.optLong("size", 0L)
                    )
                )
            }
        }.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun listBaidu(cookie: String, parentPath: String): List<CloudDriveItem> {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("pan.baidu.com")
            .addPathSegments("api/list")
            .addQueryParameter("dir", parentPath.ifBlank { "/" })
            .addQueryParameter("num", "100")
            .addQueryParameter("page", "1")
            .addQueryParameter("order", "name")
            .addQueryParameter("desc", "0")
            .addQueryParameter("web", "1")
            .addQueryParameter("app_id", "250528")
            .addQueryParameter("channel", "chunlei")
            .addQueryParameter("clienttype", "0")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Cookie", cookie)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/132.0.0.0 Safari/537.36")
            .header("Referer", "https://pan.baidu.com/disk/main")
            .header("Accept", "application/json, text/plain, */*")
            .get()
            .build()
        val json = executeJson(request, "百度网盘目录读取失败")
        val errno = json.optInt("errno", 0)
        if (errno != 0) {
            error(json.optString("errmsg").ifBlank { "百度网盘登录状态失效（$errno）" })
        }
        val rows = json.optJSONArray("list") ?: return emptyList()
        return buildList {
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                val name = item.optString("server_filename")
                val id = item.optString("fs_id")
                if (name.isBlank()) continue
                val path = item.optString("path").ifBlank {
                    (parentPath.trimEnd('/') + "/" + name).ifBlank { "/" }
                }
                add(
                    CloudDriveItem(
                        id = if (item.optInt("isdir", 0) == 1) path else id,
                        name = name,
                        parentId = parentPath,
                        isDirectory = item.optInt("isdir", 0) == 1,
                        size = item.optLong("size", 0L),
                        path = path
                    )
                )
            }
        }.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun executeJson(request: Request, fallback: String): JSONObject =
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("$fallback（HTTP ${response.code}）")
            runCatching { JSONObject(body) }.getOrElse { error("$fallback：服务器返回内容无法识别") }
        }
}

/** Filename helpers shared by the folder preview and subsequent media indexing. */
object DriveMediaNameParser {
    private val videoExtensions = setOf(
        "mp4", "mkv", "mov", "avi", "m4v", "ts", "flv", "webm", "wmv",
        "mpg", "mpeg", "m2ts", "mts", "3gp", "vob", "iso"
    )
    private val seasonEpisode = Regex("""(?i)\bS\s*\d{1,2}\s*E\s*(\d{1,3})\b""")
    private val chineseEpisode = Regex("""第\s*0*(\d{1,3})\s*[集话話期]""")
    private val episodePrefix = Regex("""(?i)\b(?:EP?|Episode)\s*[-_. ]*0*(\d{1,3})\b""")
    private val numberedFile = Regex("""^\s*0*(\d{1,3})(?:[ ._-]*(?:集|话|話|期))?(?=[ ._-]|$)""")

    fun isVideo(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in videoExtensions

    fun episodeNumber(name: String): Int? {
        val stem = name.substringBeforeLast('.', name)
        return listOf(seasonEpisode, chineseEpisode, episodePrefix, numberedFile)
            .firstNotNullOfOrNull { regex -> regex.find(stem)?.groupValues?.getOrNull(1)?.toIntOrNull() }
    }

    fun titleFromFolder(folderName: String): String = folderName.trim()
        .removeSuffix("/")
        .ifBlank { "未命名影视" }

    fun titleFromVideoFile(fileName: String): String = fileName.substringBeforeLast('.', fileName)
        .replace(Regex("""(?i)(S\s*\d{1,2}\s*E\s*\d{1,3}|第\s*\d{1,3}\s*[集话話期]|\bEP?\s*\d{1,3}\b)"""), "")
        .replace(Regex("""[._-]+"""), " ")
        .trim()
        .ifBlank { "未命名影视" }
}
