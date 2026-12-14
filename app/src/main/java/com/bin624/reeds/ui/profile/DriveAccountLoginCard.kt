package com.bin624.reeds.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.material.TextField
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.bin624.reeds.data.source.DriveCredentialVault
import com.bin624.reeds.data.source.QuarkDriveAuth
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DriveAccountLoginCard(
    context: Context,
    provider: String,
    credentialScope: String,
    loginUrl: String?
) {
    val ink = Color(0xFF292731)
    val muted = Color(0xFF96919D)
    val isQuark = provider == "夸克网盘"
    val scope = rememberCoroutineScope()
    val providerKey = remember(provider) { DriveCredentialVault.providerKey(provider) }
    var mode by remember(provider, credentialScope) { mutableStateOf("Cookie 登录") }
    var cookieInput by remember(provider, credentialScope) { mutableStateOf("") }
    var saved by remember(provider, credentialScope) {
        mutableStateOf(DriveCredentialVault.hasCookie(context, provider, credentialScope))
    }
    var status by remember(provider, credentialScope) {
        mutableStateOf(if (saved) "本机已有加密保存的登录凭证" else "尚未登录")
    }
    var qrBitmap by remember(provider, credentialScope) { mutableStateOf<Bitmap?>(null) }
    var qrStatus by remember(provider, credentialScope) { mutableStateOf("点击获取二维码") }
    var qrJob by remember { mutableStateOf<Job?>(null) }
    var webView by remember(provider, credentialScope) { mutableStateOf<WebView?>(null) }
    var webViewKey by remember(provider, credentialScope) { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }

    DisposableEffect(provider, credentialScope) {
        onDispose { qrJob?.cancel() }
    }

    fun setSavedCookie(rawCookie: String) {
        val clean = rawCookie.split(";")
            .map { it.trim() }
            .filter { it.contains("=") }
            .distinctBy { it.substringBefore("=").trim() }
            .joinToString("; ")
        if (clean.isBlank()) {
            status = "没有读取到 Cookie，请先完成网页登录"
            return
        }
        if (saving) return
        saving = true
        status = if (isQuark) "正在验证夸克 Cookie…" else "正在加密保存 Cookie…"
        scope.launch {
            try {
                val result = if (isQuark) {
                    withContext(Dispatchers.IO) { QuarkDriveAuth.validateCookie(clean) }
                } else {
                    if (clean.length < 20) error("Cookie 内容过短，请复制完整 Cookie")
                    "Cookie 已保存（当前版本尚未接入该平台的在线校验）"
                }
                withContext(Dispatchers.IO) {
                    DriveCredentialVault.saveCookie(context.applicationContext, provider, credentialScope, clean)
                }
                cookieInput = ""
                saved = true
                status = if (isQuark) "登录成功：$result" else result
            } catch (problem: Throwable) {
                status = problem.message ?: "登录验证失败，请检查 Cookie"
            } finally {
                saving = false
            }
        }
    }

    fun startQuarkQrLogin() {
        if (!isQuark || saving) return
        qrJob?.cancel()
        qrBitmap = null
        qrStatus = "正在申请夸克登录二维码…"
        qrJob = scope.launch {
            try {
                val session = withContext(Dispatchers.IO) { QuarkDriveAuth.beginQrLogin() }
                qrBitmap = makeDriveQr(session.qrContent)
                qrStatus = "请使用夸克 App 扫描二维码，并在手机上确认登录"
                var completed = false
                for (attempt in 0 until 150) {
                    delay(2_000)
                    val poll = withContext(Dispatchers.IO) { QuarkDriveAuth.pollQrLogin(session) }
                    val ticket = poll.serviceTicket
                    if (!ticket.isNullOrBlank()) {
                        qrStatus = "扫码成功，正在获取 Cookie…"
                        val cookie = withContext(Dispatchers.IO) {
                            QuarkDriveAuth.exchangeTicketForCookie(ticket)
                        }
                        val nickname = withContext(Dispatchers.IO) {
                            QuarkDriveAuth.validateCookie(cookie)
                        }
                        withContext(Dispatchers.IO) {
                            DriveCredentialVault.saveCookie(context.applicationContext, provider, credentialScope, cookie)
                        }
                        saved = true
                        status = "登录成功：$nickname"
                        qrStatus = "登录成功，Cookie 已加密保存"
                        completed = true
                        break
                    }
                    if (poll.status == 50004001 || poll.status == 0) {
                        qrStatus = "等待扫码确认…（${attempt + 1}/150）"
                    }
                }
                if (!completed && qrJob?.isActive != false) {
                    qrStatus = "二维码等待超时，请重新获取"
                }
            } catch (problem: Throwable) {
                qrStatus = problem.message ?: "扫码登录失败，请重新获取二维码"
            }
        }
    }

    val url = loginUrl?.trim()?.takeIf {
        it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp))
            .background(Color.White).border(1.dp, Color(0xFFE8E8EC), RoundedCornerShape(19.dp))
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("访问凭证", color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        saved && isQuark -> "登录状态：已保存凭证（可重新验证）"
                        saved -> "登录信息：已加密保存在本机"
                        else -> "登录状态：未登录"
                    },
                    color = if (saved) Color(0xFF6C9A80) else muted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (saved) {
                Text(
                    "清除",
                    color = Color(0xFFB77F87),
                    fontSize = 11.sp,
                    modifier = Modifier.clickable {
                        DriveCredentialVault.deleteCookie(context, provider, credentialScope)
                        saved = false
                        status = "已清除本机登录凭证"
                    }.padding(horizontal = 8.dp, vertical = 6.dp)
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFFF1F2F5))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            listOf("Cookie 登录", "扫码登录", "网页登录").forEach { label ->
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                        .background(if (mode == label) Color.White else Color.Transparent)
                        .clickable {
                            mode = label
                            if (label != "扫码登录") qrJob?.cancel()
                        }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (mode == label) ink else muted,
                        fontSize = 11.sp,
                        fontWeight = if (mode == label) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        when (mode) {
            "Cookie 登录" -> {
                Text("Cookie 整串", color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                TextField(
                    value = cookieInput,
                    onValueChange = { cookieInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5,
                    placeholder = { Text("请粘贴完整 Cookie，例如 __kps=…; __uid=…; __pus=…", fontSize = 11.sp) },
                    colors = TextFieldDefaults.textFieldColors(
                        backgroundColor = Color(0xFFF4F5F7),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        textColor = ink
                    )
                )
                Text(
                    if (isQuark) "会先验证夸克账号状态，通过后再使用 Android Keystore 加密保存。" else
                        "Cookie 会使用 Android Keystore 加密保存；该平台的在线校验接口尚未接入。",
                    color = muted, fontSize = 10.sp, lineHeight = 15.sp
                )
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF7A6A9A))
                        .clickable(enabled = !saving) { setSavedCookie(cookieInput) }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (saving) "正在处理…" else if (isQuark) "验证并保存 Cookie" else "加密保存 Cookie",
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            "扫码登录" -> {
                if (isQuark) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFFAFAFC)).padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        qrBitmap?.let {
                            Image(
                                bitmap = it.asImageBitmap(),
                                contentDescription = "夸克网盘登录二维码",
                                modifier = Modifier.size(210.dp).clip(RoundedCornerShape(12.dp))
                            )
                        } ?: Text("获取二维码后，使用夸克 App 扫码登录", color = muted, fontSize = 11.sp)
                        Text(qrStatus, color = ink, fontSize = 11.sp, textAlign = TextAlign.Center)
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
                                .background(Color(0xFF7A6A9A))
                                .clickable { startQuarkQrLogin() }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (qrBitmap == null) "获取登录二维码" else "刷新二维码",
                                color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Text(
                        "当前平台的二维码登录由官方网页提供。打开下方页面后，如显示二维码，可使用对应网盘 App 扫描；登录成功后点击读取 Cookie。",
                        color = muted, fontSize = 10.sp, lineHeight = 15.sp
                    )
                    DriveWebLoginPane(url, webViewKey, onWebView = { webView = it })
                    DriveReadCookieButton(
                        enabled = url != null,
                        onClick = { readWebCookie(url, provider, credentialScope, context, scope, onResult = { saved = true; status = it }) },
                        label = "读取网页登录 Cookie"
                    )
                }
            }

            else -> {
                if (url == null) {
                    Text("请先填写该网盘的网页登录地址，再打开网页登录。", color = muted, fontSize = 11.sp)
                } else {
                    Text("在下方网页登录。若页面提供二维码，可使用对应网盘 App 扫码；完成登录后点击读取 Cookie。", color = muted, fontSize = 10.sp, lineHeight = 15.sp)
                    DriveWebLoginPane(url, webViewKey, onWebView = { webView = it })
                    DriveReadCookieButton(
                        enabled = true,
                        onClick = { readWebCookie(url, provider, credentialScope, context, scope, onResult = { saved = true; status = it }) },
                        label = "已登录，读取 Cookie"
                    )
                }
            }
        }

        if (status.isNotBlank()) {
            Text(status, color = muted, fontSize = 10.sp, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun DriveWebLoginPane(
    url: String?,
    reloadKey: Int,
    onWebView: (WebView?) -> Unit
) {
    if (url == null) {
        Text("未配置网页登录地址", color = Color(0xFF96919D), fontSize = 11.sp)
        return
    }
    key(reloadKey) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(12.dp)),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.loadsImagesAutomatically = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    onWebView(this)
                    loadUrl(url)
                }
            },
            update = { onWebView(it) },
            onRelease = { view ->
                onWebView(null)
                view.stopLoading()
                view.destroy()
            }
        )
    }
}

@Composable
private fun DriveReadCookieButton(
    enabled: Boolean,
    onClick: () -> Unit,
    label: String
) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (enabled) Color(0xFF7A6A9A) else Color(0xFFB9B6BF))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun readWebCookie(
    url: String?,
    provider: String,
    credentialScope: String,
    context: Context,
    scope: kotlinx.coroutines.CoroutineScope,
    onResult: (String) -> Unit
) {
    if (url.isNullOrBlank()) return
    CookieManager.getInstance().flush()
    val urls = buildList {
        add(url)
        when (provider) {
            "夸克网盘" -> add("https://pan.quark.cn/")
            "百度网盘" -> add("https://pan.baidu.com/")
            "阿里云盘" -> add("https://www.alipan.com/")
            "UC 网盘" -> add("https://drive.uc.cn/")
            "115 网盘" -> add("https://115.com/")
            "天翼云盘" -> add("https://cloud.189.cn/")
            "迅雷网盘" -> add("https://pan.xunlei.com/")
            "123 云盘" -> add("https://www.123pan.com/")
            "移动云盘" -> add("https://caiyun.139.com/")
        }
    }.distinct()
    val cookie = urls.mapNotNull { CookieManager.getInstance().getCookie(it) }
        .flatMap { it.split(";").map(String::trim) }
        .filter { it.contains("=") }
        .distinctBy { it.substringBefore("=").trim() }
        .joinToString("; ")
    if (cookie.isBlank()) {
        onResult("没有读取到 Cookie，请先在网页中完成登录")
        return
    }
    scope.launch {
        try {
            val result = if (provider == "夸克网盘") {
                withContext(Dispatchers.IO) { QuarkDriveAuth.validateCookie(cookie) }
            } else {
                "Cookie 已读取并加密保存（平台有效性尚未验证）"
            }
            withContext(Dispatchers.IO) {
                DriveCredentialVault.saveCookie(context.applicationContext, provider, credentialScope, cookie)
            }
            onResult(if (provider == "夸克网盘") "登录成功：$result" else result)
        } catch (problem: Throwable) {
            onResult(problem.message ?: "Cookie 读取或验证失败")
        }
    }
}

private fun makeDriveQr(content: String): Bitmap {
    val dimension = 640
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, dimension, dimension)
    val pixels = IntArray(dimension * dimension)
    for (y in 0 until dimension) for (x in 0 until dimension) {
        pixels[y * dimension + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, dimension, dimension, Bitmap.Config.ARGB_8888)
}
