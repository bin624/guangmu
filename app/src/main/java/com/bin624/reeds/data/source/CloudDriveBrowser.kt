package com.bin624.reeds.data.source

import android.content.Context
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class CloudDriveItem(
    val id: String,
    val name: String,
    val parentId: String,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val path: String = "",
    val pickCode: String = "",
    val etag: String = "",
    val s3KeyFlag: String = "",
    val fileType: Int = 0,
    val bizId: String = ""
)

data class DriveCatalogEntry(
    val title: String,
    val folderPath: String,
    val files: List<CloudDriveItem>,
    val mediaType: String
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
        )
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
                path = file.name,
                pickCode = file.pickCode
            )
        }
        "天翼云盘" -> listTianyi(
            DriveCredentialVault.readCookie(context, provider, credentialScope)
                ?: error("天翼云盘尚未登录，请先打开网页登录并读取 Cookie"),
            folderId.ifBlank { "-11" }
        )
        "123 云盘" -> Drive123Auth.list(context, credentialScope, folderId.ifBlank { "0" })
        "阿里云盘" -> DriveAliyunAuth.list(context, credentialScope, folderId.ifBlank { "root" })
        "迅雷网盘" -> DriveThunderAuth.list(context, credentialScope, folderId)
        "移动云盘" -> Drive139Auth.list(context, credentialScope, folderId.ifBlank { "/" })
        "光鸭云盘" -> DriveGuangYaAuth.list(context, credentialScope, folderId)
        else -> error("当前版本已保留该网盘登录凭证，但暂未接入 ${provider} 的真实目录接口。")
    }

    fun scanMediaFolder(
        context: Context,
        provider: String,
        credentialScope: String,
        root: DriveFolderSelection,
        keyword: String
    ): List<DriveCatalogEntry> {
        val grouped = linkedMapOf<String, Pair<String, MutableList<Pair<CloudDriveItem, String>>>>()
        val visited = hashSetOf<String>()
        var folderCount = 0

        fun isSeasonOrGeneric(name: String): Boolean {
            val value = name.trim()
            return value.isBlank() ||
                Regex("(?i)^(season\\s*\\d+|s\\d{1,2}|disc\\s*\\d+|cd\\s*\\d+|video|videos|media|正片|花絮|特典|第\\s*\\d+\\s*季)$")
                    .matches(value)
        }

        fun addVideo(titleValue: String, file: CloudDriveItem, path: String) {
            val title = titleValue.trim().ifBlank { DriveMediaNameParser.titleFromVideoFile(file.name) }
            if (title.isBlank() || title == "未命名影视") return
            val key = title.lowercase()
            val group = grouped.getOrPut(key) { title to mutableListOf() }
            group.second.add(file to path)
        }

        fun walk(folderId: String, folderName: String, depth: Int, inheritedTitle: String, path: String) {
            if (depth > 7 || folderCount >= 240 || !visited.add(folderId)) return
            folderCount++
            val children = list(context, provider, credentialScope, folderId)
            val currentTitle = when {
                depth == 0 -> inheritedTitle
                isSeasonOrGeneric(folderName) -> inheritedTitle
                else -> folderName.trim()
            }
            val videos = children.filter { !it.isDirectory && DriveMediaNameParser.isVideo(it.name) }
            if (currentTitle.isNotBlank()) videos.forEach { addVideo(currentTitle, it, path) }
            else videos.forEach { addVideo(DriveMediaNameParser.titleFromVideoFile(it.name), it, path) }

            children.asSequence().filter { it.isDirectory }.take(100).forEach { directory ->
                val childTitle = if (currentTitle.isNotBlank() && isSeasonOrGeneric(directory.name)) currentTitle
                    else directory.name.trim()
                val childPath = listOf(path, directory.name).filter { it.isNotBlank() }.joinToString("/")
                walk(directory.id, directory.name, depth + 1, childTitle, childPath)
            }
        }

        walk(root.folderId, root.folderName, 0, "", root.folderPath)
        val query = keyword.trim()
        return grouped.values.mapNotNull { (title, rows) ->
            val files = rows.map { it.first }
                .distinctBy { it.id.ifBlank { it.path + it.name } }
                .sortedWith(compareBy<CloudDriveItem>(
                    { DriveMediaNameParser.episodeNumber(it.name) ?: Int.MAX_VALUE },
                    { it.name.lowercase() }
                ))
            val matches = query.isBlank() || title.contains(query, true) ||
                files.any { it.name.contains(query, true) }
            if (!matches || files.isEmpty()) null else DriveCatalogEntry(
                title = title,
                folderPath = rows.firstOrNull()?.second.orEmpty(),
                files = files,
                mediaType = if (files.size > 1 || files.any { DriveMediaNameParser.episodeNumber(it.name) != null }) "tv" else "movie"
            )
        }.take(200)
    }

    fun directDownloadUrl(
        context: Context,
        provider: String,
        credentialScope: String,
        file: CloudDriveItem
    ): String {
        val json = when (provider) {
            "夸克网盘" -> {
                val cookie = DriveCredentialVault.readCookie(context, provider, credentialScope)
                    ?: error("夸克登录凭证已丢失，请重新登录")
                // Refresh the PC cloud-drive session before requesting a playback URL.
                // Quark's flush endpoint issues __puus, which is also required by its
                // download CDN's OSS playback authorization callback.
                val refreshedCookie = QuarkDriveAuth.refreshCookie(cookie)
                if (refreshedCookie != cookie) {
                    DriveCredentialVault.saveCookie(context, provider, credentialScope, refreshedCookie)
                }
                quarkDownloadJson(refreshedCookie, file.id)
            }
            "UC 网盘" -> {
                val cookie = DriveCredentialVault.readCookie(context, provider, credentialScope)
                    ?: error("UC 网盘登录凭证已丢失，请重新登录")
                val url = HttpUrl.Builder().scheme("https").host("pc-api.uc.cn")
                    .addPathSegments("1/clouddrive/file/download")
                    .addQueryParameter("pr", "UCBrowser").addQueryParameter("fr", "pc")
                    .addQueryParameter("sys", "win32").addQueryParameter("ve", "1.8.8")
                    .addQueryParameter("uc_param_str", "").build()
                val body = JSONObject().put("fids", JSONArray().put(file.id))
                    .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder().url(url).post(body)
                    .header("Cookie", cookie).header("User-Agent", driveUserAgent)
                    .header("Origin", "https://drive.uc.cn").header("Referer", "https://drive.uc.cn/")
                    .header("Accept", "application/json, text/plain, */*").build()
                executeJson(request, "UC 网盘文件下载地址获取失败")
            }
            "百度网盘" -> {
                val cookie = DriveCredentialVault.readCookie(context, provider, credentialScope)
                    ?: error("百度网盘登录凭证已丢失，请重新登录")
                val url = HttpUrl.Builder().scheme("https").host("pan.baidu.com")
                    .addPathSegments("api/filemetas").addQueryParameter("dlink", "1")
                    .addQueryParameter("fsids", JSONArray().put(file.id).toString())
                    .addQueryParameter("web", "5").addQueryParameter("app_id", "250528")
                    .addQueryParameter("channel", "chunlei").addQueryParameter("clienttype", "0").build()
                val request = Request.Builder().url(url).get().header("Cookie", cookie)
                    .header("User-Agent", driveUserAgent).header("Referer", "https://pan.baidu.com/disk/main")
                    .header("Accept", "application/json, text/plain, */*").build()
                executeJson(request, "百度网盘文件下载地址获取失败")
            }
            "115 网盘" -> {
                val pickCode = file.pickCode.ifBlank { error("115 文件缺少 pick_code，无法生成播放地址") }
                val accessToken = Drive115Auth.refresh(context)
                val body = FormBody.Builder().add("pick_code", pickCode).build()
                val request = Request.Builder().url("https://proapi.115.com/open/ufile/downurl")
                    .post(body).header("Authorization", "Bearer $accessToken")
                    .header("User-Agent", driveUserAgent)
                    .header("Accept", "application/json").build()
                executeJson(request, "115 文件下载地址获取失败")
            }
            "天翼云盘" -> {
                val cookie = DriveCredentialVault.readCookie(context, provider, credentialScope)
                    ?: error("天翼云盘登录凭证已丢失，请重新登录")
                val infoUrl = HttpUrl.Builder().scheme("https").host("cloud.189.cn")
                    .addPathSegments("api/portal/getFileInfo.action")
                    .addQueryParameter("fileId", file.id).build()
                val request = Request.Builder().url(infoUrl).get()
                    .header("Cookie", cookie).header("User-Agent", driveUserAgent)
                    .header("Referer", "https://cloud.189.cn/")
                    .header("Accept", "application/json, text/plain, */*").build()
                val info = executeJson(request, "天翼云盘下载信息获取失败")
                val raw = info.optString("downloadUrl").ifBlank { info.optString("fileDownloadUrl") }
                if (raw.isBlank()) error(info.optString("res_message").ifBlank { "天翼云盘未返回下载地址" })
                JSONObject().put("download_url", resolveRedirectUrl(raw, cookie))
            }
            "123 云盘" -> return Drive123Auth.directDownloadUrl(context, credentialScope, file)
            "阿里云盘" -> JSONObject().put("download_url", DriveAliyunAuth.directDownloadUrl(context, credentialScope, file))
            "迅雷网盘" -> JSONObject().put("download_url", DriveThunderAuth.directDownloadUrl(context, credentialScope, file))
            "移动云盘" -> JSONObject().put("download_url", Drive139Auth.directDownloadUrl(context, credentialScope, file))
            "光鸭云盘" -> JSONObject().put("download_url", DriveGuangYaAuth.directDownloadUrl(context, credentialScope, file))
            else -> error("当前版本暂不支持 " + provider + " 的视频直链解析")
        }
        val code = json.optInt("code", 0)
        val errno = json.optInt("errno", 0)
        val status = json.optInt("status", 2000000)
        val stateFailed = json.has("state") && !json.optBoolean("state", false)
        val statusFailed = provider in setOf("夸克网盘", "UC 网盘") && status !in setOf(0, 200, 2000000)
        if (code != 0 || errno != 0 || stateFailed || statusFailed) {
            val detail = json.optString("message")
                .ifBlank { json.optString("errmsg") }
                .ifBlank { json.optString("error") }
                .ifBlank { provider + " 返回下载地址错误（code=" + code + ", errno=" + errno + ", status=" + status + "）" }
            error(detail)
        }
        findDownloadUrl(json)?.let { return it }
        error(provider + " 已返回文件信息，但没有提供可用的视频直链")
    }

    /**
     * Quark's PC download endpoint can reject otherwise valid file IDs with HTTP 400
     * when the web client's common query parameters are omitted. Try the current PC
     * endpoint first, then the browser-compatible drive.quark.cn host as a fallback.
     */
    private fun quarkDownloadJson(cookie: String, fileId: String): JSONObject {
        if (fileId.isBlank()) error("夸克文件 ID 为空，无法获取播放地址")
        fun request(host: String, fullPcParams: Boolean): Request {
            val urlBuilder = HttpUrl.Builder()
                .scheme("https")
                .host(host)
                .addPathSegments("1/clouddrive/file/download")
                .addQueryParameter("pr", "ucpro")
                .addQueryParameter("fr", "pc")
                .addQueryParameter("uc_param_str", "")
                .addQueryParameter("__t", System.currentTimeMillis().toString())
                .addQueryParameter("__dt", "1000")
            if (fullPcParams) {
                urlBuilder.addQueryParameter("sys", "win32")
                    .addQueryParameter("ve", "2.5.56")
                    .addQueryParameter("ut", "")
                    .addQueryParameter("guid", "")
            }
            val body = JSONObject().put("fids", JSONArray().put(fileId))
                .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            return Request.Builder()
                .url(urlBuilder.build())
                .post(body)
                .header("Cookie", cookie)
                .header("User-Agent", quarkDesktopUserAgent)
                .header("Origin", "https://pan.quark.cn")
                .header("Referer", "https://pan.quark.cn/")
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .build()
        }

        var lastError = ""
        val attempts = listOf(
            request("drive-pc.quark.cn", true),
            request("drive.quark.cn", false)
        )
        attempts.forEach { candidate ->
            val attempt = runCatching {
                executeJson(candidate, "夸克文件下载地址获取失败")
            }
            val json = attempt.getOrNull()
            if (json != null) {
                val code = json.optInt("code", 0)
                val status = json.optInt("status", 2000000)
                val errno = json.optInt("errno", 0)
                if (code == 0 && errno == 0 && status in setOf(0, 200, 2000000)) {
                    return json
                }
                lastError = json.optString("message")
                    .ifBlank { json.optString("msg") }
                    .ifBlank { json.optString("errmsg") }
                    .ifBlank { "接口返回 code=$code、errno=$errno、status=$status" }
            } else {
                lastError = attempt.exceptionOrNull()?.message ?: "请求失败"
            }
        }
        error("夸克获取播放地址失败：$lastError")
    }

    fun playbackHeaders(context: Context, provider: String, credentialScope: String): Map<String, String> {
        // Keep Quark's desktop client fingerprint on the actual media requests too.
        // Its download CDN may classify a generic browser UA as a guest channel.
        val playbackUserAgent = when (provider) {
            "夸克网盘" -> quarkDesktopUserAgent
            "百度网盘" -> "pan.baidu.com"
            else -> driveUserAgent
        }
        val headers = linkedMapOf("User-Agent" to playbackUserAgent, "Accept" to "*/*")
        DriveCredentialVault.readCookie(context, provider, credentialScope)
            ?.takeIf { provider != "115 网盘" && it.isNotBlank() }
            ?.let { headers["Cookie"] = it }
        when (provider) {
            "夸克网盘" -> headers["Referer"] = "https://pan.quark.cn/"
            "UC 网盘" -> headers["Referer"] = "https://drive.uc.cn/"
            "百度网盘" -> headers["Referer"] = "https://pan.baidu.com/disk/home"
            "天翼云盘" -> headers["Referer"] = "https://cloud.189.cn/"
            "123 云盘" -> headers["Referer"] = "https://yun.123pan.com/"
            "阿里云盘" -> headers["Referer"] = "https://www.alipan.com/"
            "迅雷网盘" -> headers["User-Agent"] = DriveThunderAuth.downloadUserAgent()
            "移动云盘" -> headers["Referer"] = "https://yun.139.com/"
        }
        return headers
    }

    private fun findDownloadUrl(value: Any?): String? {
        if (value is JSONObject) {
            for (key in listOf("download_url", "dlink", "down_url", "url", "file_url", "downloadUrl")) {
                val candidate = value.opt(key)
                if (candidate is String && candidate.startsWith("http", true)) return candidate
                findDownloadUrl(candidate)?.let { return it }
            }
            val keys = value.keys()
            while (keys.hasNext()) findDownloadUrl(value.opt(keys.next()))?.let { return it }
        } else if (value is JSONArray) {
            for (i in 0 until value.length()) findDownloadUrl(value.opt(i))?.let { return it }
        } else if (value is String) {
            val text = value.trim()
            if (text.startsWith("{")) runCatching { findDownloadUrl(JSONObject(text)) }.getOrNull()?.let { return it }
            if (text.startsWith("[")) runCatching { findDownloadUrl(JSONArray(text)) }.getOrNull()?.let { return it }
        }
        return null
    }

    private val driveUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/132.0.0.0 Safari/537.36"

    // Quark checks this client fingerprint on file/download. A generic browser UA
    // is treated as the guest download channel and can be capped at 50 MiB.
    private val quarkDesktopUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) quark-cloud-drive/2.5.56 Chrome/100.0.4896.160 Electron/18.3.5.12-a038f7b798 Safari/537.36 Channel/pckk_other_ch"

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
            error(json.optString("message").ifBlank { "夸克网盘登录状态失效（" + code + "）" })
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
            error(json.optString("message").ifBlank { "UC 网盘登录状态失效（" + code + "）" })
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


    private fun listTianyi(cookie: String, folderId: String): List<CloudDriveItem> {
        val result = mutableListOf<CloudDriveItem>()
        var page = 1
        while (page <= 50) {
            val url = HttpUrl.Builder().scheme("https").host("cloud.189.cn")
                .addPathSegments("api/open/file/listFiles.action")
                .addQueryParameter("pageSize", "60")
                .addQueryParameter("pageNum", page.toString())
                .addQueryParameter("mediaType", "0")
                .addQueryParameter("folderId", folderId)
                .addQueryParameter("iconOption", "5")
                .addQueryParameter("orderBy", "lastOpTime")
                .addQueryParameter("descending", "true")
                .addQueryParameter("noCache", System.currentTimeMillis().toString())
                .build()
            val request = Request.Builder().url(url).get()
                .header("Cookie", cookie).header("User-Agent", driveUserAgent)
                .header("Referer", "https://cloud.189.cn/")
                .header("Accept", "application/json, text/plain, */*").build()
            val json = executeJson(request, "天翼云盘目录读取失败")
            val resultCode = json.optInt("res_code", 0)
            if (resultCode != 0) error(json.optString("res_message").ifBlank { "天翼云盘登录状态失效（" + resultCode + "）" })
            val catalog = json.optJSONObject("fileListAO") ?: break
            val folders = catalog.optJSONArray("folderList") ?: JSONArray()
            val files = catalog.optJSONArray("fileList") ?: JSONArray()
            for (index in 0 until folders.length()) {
                val item = folders.optJSONObject(index) ?: continue
                val id = item.optString("id")
                val name = item.optString("name")
                if (id.isNotBlank() && name.isNotBlank()) {
                    result += CloudDriveItem(id, name, folderId, true, path = name)
                }
            }
            for (index in 0 until files.length()) {
                val item = files.optJSONObject(index) ?: continue
                val id = item.optString("id")
                val name = item.optString("name")
                if (id.isNotBlank() && name.isNotBlank()) {
                    result += CloudDriveItem(id, name, folderId, false, size = item.optLong("size"))
                }
            }
            if (folders.length() + files.length() < 60) break
            page++
        }
        return result.sortedWith(compareByDescending<CloudDriveItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun resolveRedirectUrl(rawUrl: String, cookie: String): String {
        var current = if (rawUrl.startsWith("//")) "https:" + rawUrl else rawUrl
        val noRedirectClient = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
        repeat(4) {
            val request = Request.Builder().url(current).get()
                .header("Cookie", cookie).header("User-Agent", driveUserAgent)
                .header("Referer", "https://cloud.189.cn/").header("Accept", "*/*").build()
            noRedirectClient.newCall(request).execute().use { response ->
                if (response.code in 300..399) {
                    val location = response.header("Location") ?: return current
                    current = response.request.url.resolve(location)?.toString() ?: location
                } else {
                    return current
                }
            }
        }
        return current
    }

    private fun executeJson(request: Request, fallback: String): JSONObject =
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val serverMessage = runCatching {
                    val errorJson = JSONObject(body)
                    errorJson.optString("message")
                        .ifBlank { errorJson.optString("msg") }
                        .ifBlank { errorJson.optString("errmsg") }
                        .ifBlank { errorJson.optString("error") }
                }.getOrNull().orEmpty()
                val detail = serverMessage.ifBlank {
                    body.trim().take(140).replace(Regex("\\s+"), " ")
                }
                error("$fallback（HTTP ${response.code}${detail.takeIf { it.isNotBlank() }?.let { "：$it" }.orEmpty()}）")
            }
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
    private val trailingEpisodeNumber = Regex("""(?i)(?:^|[ ._-])0*(\d{1,3})$""")

    fun isVideo(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in videoExtensions

    fun episodeNumber(name: String): Int? {
        val stem = name.substringBeforeLast('.', name)
        return listOf(seasonEpisode, chineseEpisode, episodePrefix, numberedFile, trailingEpisodeNumber)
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
