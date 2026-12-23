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
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.material.TextField
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.runtime.*
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bin624.reeds.data.source.DriveCredentialVault
import com.bin624.reeds.data.source.QuarkDriveAuth
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DriveAccountLoginCard(
    context: Context,
    provider: String,
    credentialScope: String,
    loginUrl: String?
) {
    if (provider == "阿里云盘") {
        DriveAliyunAccountLoginCard(context, credentialScope)
        return
    }
    if (provider == "迅雷网盘") {
        DriveThunderAccountLoginCard(context, credentialScope)
        return
    }
    if (provider == "移动云盘") {
        Drive139AccountLoginCard(context, credentialScope)
        return
    }
    if (provider == "光鸭云盘") {
        DriveGuangYaAccountLoginCard(context, credentialScope)
        return
    }
    if (provider == "123 云盘") {
        Drive123AccountLoginCard(context, credentialScope)
        return
    }
    val ink = Color(0xFF292731)
    val muted = Color(0xFF96919D)
    val accent = Color(0xFF39B8B3)
    val isQuark = provider == "夸克网盘"
    val scope = rememberCoroutineScope()
    var cookieInput by remember(provider, credentialScope) { mutableStateOf("") }
    var cookieVisible by remember(provider, credentialScope) { mutableStateOf(false) }
    var saved by remember(provider, credentialScope) {
        mutableStateOf(DriveCredentialVault.hasCookie(context, provider, credentialScope))
    }
    var status by remember(provider, credentialScope) {
        mutableStateOf(if (saved) "本机已有加密保存的登录凭证" else "尚未登录")
    }
    var qrBitmap by remember(provider, credentialScope) { mutableStateOf<Bitmap?>(null) }
    var qrStatus by remember(provider, credentialScope) { mutableStateOf("正在准备二维码…") }
    var qrJob by remember { mutableStateOf<Job?>(null) }
    var webViewKey by remember(provider, credentialScope) { mutableIntStateOf(0) }
    var showWebLogin by remember(provider, credentialScope) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun startQuarkQrLogin() {
        if (!isQuark || saving) return
        qrJob?.cancel()
        qrBitmap = null
        qrStatus = "正在申请夸克登录二维码…"
        qrJob = scope.launch {
            while (isActive) {
                try {
                    val session = withContext(Dispatchers.IO) { QuarkDriveAuth.beginQrLogin() }
                    qrBitmap = makeDriveQr(session.qrContent)
                    qrStatus = "请使用夸克 App 扫描二维码，并在手机上确认登录"
                    var shouldRefresh = false
                    for (attempt in 0 until 150) {
                        delay(2_000)
                        val poll = try {
                            withContext(Dispatchers.IO) { QuarkDriveAuth.pollQrLogin(session) }
                        } catch (problem: Throwable) {
                            if (problem is CancellationException) throw problem
                            if (problem.message.orEmpty().contains("二维码已过期")) {
                                shouldRefresh = true
                                break
                            }
                            throw problem
                        }
                        val ticket = poll.serviceTicket
                        if (!ticket.isNullOrBlank()) {
                            qrStatus = "扫码成功，正在获取并刷新登录凭证…"
                            val cookie = withContext(Dispatchers.IO) {
                                QuarkDriveAuth.exchangeTicketForCookie(ticket)
                            }
                            val nickname = withContext(Dispatchers.IO) {
                                QuarkDriveAuth.validateCookie(cookie)
                            }
                            withContext(Dispatchers.IO) {
                                DriveCredentialVault.saveCookie(
                                    context.applicationContext, provider, credentialScope, cookie
                                )
                            }
                            saved = true
                            status = "登录成功：$nickname"
                            qrStatus = "登录成功，完整 Cookie 已加密保存"
                            return@launch
                        }
                        qrStatus = when (poll.status) {
                            50004001, 0 -> "等待扫码确认…（${attempt + 1}/150）"
                            else -> "正在确认夸克登录状态…"
                        }
                    }
                    qrStatus = if (shouldRefresh) "二维码已过期，正在自动刷新…" else "二维码等待超时，正在自动刷新…"
                    delay(900)
                } catch (problem: Throwable) {
                    if (problem is CancellationException) throw problem
                    qrStatus = problem.message ?: "扫码登录失败，请检查网络后重试"
                    return@launch
                }
            }
        }
    }

    DisposableEffect(provider, credentialScope) {
        onDispose { qrJob?.cancel() }
    }

    LaunchedEffect(provider, credentialScope, saved) {
        if (isQuark && !saved && qrJob?.isActive != true) startQuarkQrLogin()
    }

    fun saveCookie(rawCookie: String) {
        val clean = rawCookie.replace("\r", ";").replace("\n", ";")
            .split(";")
            .map { it.trim() }
            .filter { it.contains("=") }
            .distinctBy { it.substringBefore("=").trim() }
            .joinToString("; ")
        if (clean.isBlank()) {
            status = "请先粘贴完整 Cookie"
            return
        }
        if (saving) return
        saving = true
        status = if (isQuark) "正在验证夸克账号并刷新会话…" else "正在加密保存登录凭证…"
        scope.launch {
            try {
                val finalCookie: String
                val result: String
                if (isQuark) {
                    val prepared = withContext(Dispatchers.IO) {
                        val refreshed = QuarkDriveAuth.refreshCookie(clean)
                        refreshed to QuarkDriveAuth.validateCookie(refreshed)
                    }
                    finalCookie = prepared.first
                    result = prepared.second
                } else {
                    if (clean.length < 20) error("Cookie 内容过短，请复制完整 Cookie")
                    finalCookie = clean
                    result = "Cookie 已加密保存（该平台暂未接入在线校验）"
                }
                withContext(Dispatchers.IO) {
                    DriveCredentialVault.saveCookie(
                        context.applicationContext, provider, credentialScope, finalCookie
                    )
                }
                cookieInput = ""
                saved = true
                status = if (isQuark) "登录成功：$result" else result
            } catch (problem: Throwable) {
                if (problem is CancellationException) throw problem
                status = problem.message ?: "登录验证失败，请检查 Cookie"
            } finally {
                saving = false
            }
        }
    }

    val url = loginUrl?.trim()?.takeIf {
        it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White).border(1.dp, Color(0xFFE8E8EC), RoundedCornerShape(20.dp))
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(62.dp).clip(RoundedCornerShape(17.dp))
                    .background(Color(0xFFE8F7F6)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Q", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(provider, color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (isQuark) "支持扫码登录自动填入 Cookie" else "支持 Cookie 登录与官方网页授权",
                    color = muted, fontSize = 11.sp
                )
            }
            if (saved) {
                Text(
                    "已登录",
                    Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFE9F5EE))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    color = Color(0xFF5C9875), fontSize = 10.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
                .background(Color(0xFFFAFAFB)).padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("访问凭证", Modifier.weight(1f), color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                if (saved) {
                    Text(
                        "清除",
                        Modifier.clickable {
                            DriveCredentialVault.deleteCookie(context, provider, credentialScope)
                            saved = false
                            status = "已清除本机登录凭证"
                            cookieInput = ""
                        }.padding(horizontal = 8.dp, vertical = 5.dp),
                        color = Color(0xFFB77F87), fontSize = 11.sp
                    )
                }
            }
            Text("Cookie 整串", color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            TextField(
                value = cookieInput,
                onValueChange = { cookieInput = it },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)),
                singleLine = false,
                minLines = 3,
                maxLines = 5,
                placeholder = {
                    Text(
                        if (isQuark) "请粘贴完整 Cookie（包含 __uid、__pus 或 __puus）"
                        else "请粘贴该网盘网页登录后的完整 Cookie",
                        color = muted, fontSize = 11.sp, lineHeight = 16.sp
                    )
                },
                trailingIcon = {
                    IconButton(onClick = { cookieVisible = !cookieVisible }) {
                        Icon(
                            if (cookieVisible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                            contentDescription = if (cookieVisible) "隐藏 Cookie" else "显示 Cookie",
                            tint = muted
                        )
                    }
                },
                visualTransformation = if (cookieVisible) VisualTransformation.None else PasswordVisualTransformation(),
                colors = TextFieldDefaults.textFieldColors(
                    backgroundColor = Color(0xFFF1F2F5),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    textColor = ink,
                    cursorColor = accent
                )
            )
            Text(
                if (isQuark) "验证通过后会加密保存在本机，并尝试刷新夸克 PC 会话凭证。"
                else "Cookie 使用 Android Keystore 加密保存在本机；当前平台未接入在线有效性校验。",
                color = muted, fontSize = 10.sp, lineHeight = 15.sp
            )
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (saving) Color(0xFFB7B3BF) else Color(0xFF76618F))
                    .clickable(enabled = !saving) { saveCookie(cookieInput) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (saving) "正在验证并保存…" else "验证并保存 Cookie",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
                .background(Color(0xFFFAFAFB)).padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFE4F5F3)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Q", color = accent, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f).padding(start = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (isQuark) "App 扫码登录" else "扫码 / 网页登录", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (isQuark) "请用夸克 App 扫码并在手机上确认" else "在官方网页登录页使用对应网盘 App 扫码或登录",
                        color = muted, fontSize = 10.sp
                    )
                }
                if (isQuark) {
                    Text(
                        "刷新",
                        Modifier.clickable { startQuarkQrLogin() }.padding(horizontal = 7.dp, vertical = 6.dp),
                        color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (isQuark) {
                qrBitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = "夸克网盘登录二维码",
                        modifier = Modifier.size(210.dp).clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                    )
                } ?: Box(
                    Modifier.size(210.dp).clip(RoundedCornerShape(12.dp)).background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (saved) "账号已登录，可重新扫码" else "正在生成二维码…", color = muted, fontSize = 11.sp)
                }
                Text(qrStatus, color = ink, fontSize = 11.sp, textAlign = TextAlign.Center)
                Text("长按二维码可保存图片 · 过期自动刷新", color = muted, fontSize = 10.sp)
                Text(
                    "扫不了码？打开网页登录页面",
                    Modifier.clickable { showWebLogin = true }.padding(vertical = 5.dp),
                    color = Color(0xFF6F628D), fontSize = 12.sp, fontWeight = FontWeight.Medium
                )
            } else {
                Text(
                    "该网盘通过独立网页完成登录，页面提供二维码时可直接扫码。",
                    color = muted, fontSize = 10.sp, lineHeight = 15.sp
                )
                Text(
                    "打开网页登录页面",
                    Modifier.clickable { showWebLogin = true }.padding(vertical = 7.dp),
                    color = Color(0xFF6F628D), fontSize = 12.sp, fontWeight = FontWeight.Medium
                )
            }
        }

        if (saved) {
            DriveMediaFolderPicker(
                context = context,
                provider = provider,
                credentialScope = credentialScope
            )
        }

        if (status.isNotBlank()) {
            Text(status, color = muted, fontSize = 10.sp, lineHeight = 15.sp)
        }

        if (showWebLogin && url != null) {
            Dialog(
                onDismissRequest = { showWebLogin = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Column(Modifier.fillMaxSize().background(Color.White)) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 26.dp, start = 16.dp, end = 16.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "返回",
                            Modifier.clickable { showWebLogin = false }.padding(8.dp),
                            color = ink, fontSize = 14.sp
                        )
                        Text(
                            "网盘网页登录",
                            Modifier.weight(1f),
                            color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            "刷新",
                            Modifier.clickable { webViewKey++ }.padding(8.dp),
                            color = accent, fontSize = 13.sp
                        )
                    }
                    DriveWebLoginPane(url, webViewKey, Modifier.weight(1f))
                    Column(
                        Modifier.fillMaxWidth().background(Color.White).padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "在此页面完成账号登录后，点击下方按钮读取登录 Cookie。",
                            color = muted, fontSize = 11.sp, lineHeight = 16.sp
                        )
                        DriveReadCookieButton(
                            enabled = true,
                            onClick = {
                                readWebCookie(url, provider, credentialScope, context, scope) { ok, message ->
                                    if (ok) {
                                        saved = true
                                        showWebLogin = false
                                    }
                                    status = message
                                }
                            },
                            label = "登录完成，读取并保存 Cookie"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DriveWebLoginPane(url: String, reloadKey: Int, modifier: Modifier = Modifier) {
    key(reloadKey) {
        AndroidView(
            modifier = modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.loadsImagesAutomatically = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    loadUrl(url)
                }
            },
            update = {
                if (it.url.isNullOrBlank()) it.loadUrl(url)
            },
            onRelease = { view ->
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
            .background(if (enabled) Color(0xFF76618F) else Color(0xFFB9B6BF))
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
    onResult: (Boolean, String) -> Unit
) {
    if (url.isNullOrBlank()) {
        onResult(false, "未配置该网盘网页登录地址")
        return
    }
    CookieManager.getInstance().flush()
    val urls = linkedSetOf(url)
    when (provider) {
        "夸克网盘" -> urls.addAll(
            listOf(
                "https://pan.quark.cn/",
                "https://drive.quark.cn/",
                "https://drive-pc.quark.cn/",
                "https://uop.quark.cn/",
                "https://su.quark.cn/",
                "https://quark.cn/"
            )
        )
        "百度网盘" -> urls.addAll(listOf("https://pan.baidu.com/", "https://passport.baidu.com/"))
        "阿里云盘" -> urls.addAll(listOf("https://www.alipan.com/", "https://www.aliyundrive.com/", "https://auth.alipan.com/"))
        "UC 网盘" -> urls.addAll(listOf("https://drive.uc.cn/", "https://fast.uc.cn/", "https://pan.uc.cn/"))
        "115 网盘" -> urls.addAll(listOf("https://115.com/", "https://passport.115.com/"))
        "天翼云盘" -> urls.addAll(listOf("https://cloud.189.cn/", "https://open.e.189.cn/"))
        "迅雷网盘" -> urls.addAll(listOf("https://pan.xunlei.com/", "https://i.xunlei.com/"))
        "123 云盘" -> urls.addAll(listOf("https://www.123pan.com/", "https://auth.123pan.com/"))
        "移动云盘" -> urls.addAll(listOf("https://caiyun.139.com/", "https://login.139.com/"))
    }
    val values = linkedMapOf<String, String>()
    urls.forEach { candidate ->
        CookieManager.getInstance().getCookie(candidate)?.split(";")?.forEach { raw ->
            val item = raw.trim()
            val separator = item.indexOf('=')
            if (separator > 0) values.putIfAbsent(item.substring(0, separator).trim(), item)
        }
    }
    val cookie = values.values.joinToString("; ")
    if (cookie.isBlank()) {
        onResult(false, "没有读取到 Cookie，请先在网页中完成登录")
        return
    }
    scope.launch {
        try {
            val result = if (provider == "夸克网盘") {
                val prepared = withContext(Dispatchers.IO) {
                    val refreshed = QuarkDriveAuth.refreshCookie(cookie)
                    refreshed to QuarkDriveAuth.validateCookie(refreshed)
                }
                withContext(Dispatchers.IO) {
                    DriveCredentialVault.saveCookie(context.applicationContext, provider, credentialScope, prepared.first)
                }
                "登录成功：${prepared.second}"
            } else {
                if (cookie.length < 20) error("Cookie 内容过短，请重新登录后读取")
                withContext(Dispatchers.IO) {
                    DriveCredentialVault.saveCookie(context.applicationContext, provider, credentialScope, cookie)
                }
                "Cookie 已读取并加密保存（该平台暂未接入在线校验）"
            }
            onResult(true, result)
        } catch (problem: Throwable) {
            if (problem is CancellationException) throw problem
            onResult(false, problem.message ?: "Cookie 读取或验证失败")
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
