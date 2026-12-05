package com.bin624.reeds.ui.profile

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.AlertDialog
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TextField
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bin624.reeds.data.source.Drive115Auth
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Drive115LoginCard(
    context: Context,
    preferences: SharedPreferences,
    loggedIn: Boolean,
    onLoginChanged: (Boolean) -> Unit
) {
    val ink = Color(0xFF292731)
    val muted = Color(0xFF96919D)
    var appId by remember { mutableStateOf(preferences.getString("115_client_id", "").orEmpty()) }
    var showDialog by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("正在申请二维码…") }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var authJob by remember { mutableStateOf<Job?>(null) }
    var tokenNotice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(loggedIn) {
        if (loggedIn) {
            tokenNotice = "正在检查授权凭证…"
            tokenNotice = runCatching {
                withContext(Dispatchers.IO) { Drive115Auth.refresh(context) }
                "授权凭证有效"
            }.getOrElse { "凭证检查失败：${it.message ?: "请检查网络或重新授权"}" }
        } else {
            tokenNotice = ""
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Color.White)
            .border(1.dp, Color.White, RoundedCornerShape(17.dp)).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("115 网盘", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (loggedIn) "登录状态：已登录" else "登录状态：未登录",
                    color = if (loggedIn) Color(0xFF6C9A80) else muted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
            Text(
                if (loggedIn) "重新授权" else "扫码登录",
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(15.dp))
                    .background(Color(0xFF8581A8))
                    .clickable {
                        showDialog = true
                        qrBitmap = null
                        status = "正在申请二维码…"
                        authJob?.cancel()
                        authJob = scope.launch {
                            runCatching {
                                val session = withContext(Dispatchers.IO) { Drive115Auth.begin(appId) }
                                qrBitmap = makeQr(session.qrcode)
                                status = "请使用 115 手机客户端扫描二维码"
                                var authorized = false
                                for (attempt in 0 until 180) {
                                    delay(2000)
                                    when (withContext(Dispatchers.IO) { Drive115Auth.poll(session) }) {
                                        -1 -> error("二维码已失效，请重新获取")
                                        1 -> status = "已扫码，请在 115 客户端确认授权"
                                        2 -> {
                                            status = "授权已确认，正在保存登录凭证…"
                                            val tokens = withContext(Dispatchers.IO) { Drive115Auth.exchange(session) }
                                            withContext(Dispatchers.IO) { Drive115Auth.saveTokens(context, tokens) }
                                            authorized = true
                                            onLoginChanged(true)
                                            status = "登录成功，凭证已加密保存"
                                            break
                                        }
                                    }
                                }
                                if (!authorized) error("等待扫码超时，请重新获取二维码")
                            }.onFailure {
                                status = it.message ?: "授权失败，请重试"
                            }
                        }
                    }.padding(horizontal = 13.dp, vertical = 8.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "官方 OAuth 2.0 + PKCE 扫码授权。令牌通过 Android Keystore 加密后保存在本机。",
            color = muted, fontSize = 10.sp, lineHeight = 15.sp
        )
        if (tokenNotice.isNotBlank()) {
            Text(tokenNotice, color = muted, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text("115 开放平台 AppID", color = muted, fontSize = 11.sp)
        TextField(
            value = appId,
            onValueChange = {
                appId = it
                preferences.edit().putString("115_client_id", it.trim()).apply()
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("填写你的 115 开放平台 client_id", fontSize = 11.sp) },
            colors = TextFieldDefaults.textFieldColors(
                backgroundColor = Color(0xFFF5F3F7),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            )
        )
        if (loggedIn) {
            Text(
                "退出 115 登录",
                color = Color(0xFFB77F87),
                fontSize = 11.sp,
                modifier = Modifier.clickable {
                    Drive115Auth.logout(context)
                    onLoginChanged(false)
                }.padding(top = 12.dp)
            )
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = {
                showDialog = false
                authJob?.cancel()
                qrBitmap = null
            },
            title = { Text("115 网盘扫码授权") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    qrBitmap?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = "115 登录二维码",
                            modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Text(status, color = ink, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                    Text(
                        "请勿将二维码转发给他人。授权成功后，登录凭证仅保存在本机加密存储中。",
                        color = muted, fontSize = 10.sp, lineHeight = 15.sp,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showDialog = false
                    authJob?.cancel()
                    qrBitmap = null
                }) { Text("关闭") }
            }
        )
    }
}

private fun makeQr(content: String): Bitmap {
    val dimension = 640
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, dimension, dimension)
    val pixels = IntArray(dimension * dimension)
    for (y in 0 until dimension) for (x in 0 until dimension) {
        pixels[y * dimension + x] = if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, dimension, dimension, Bitmap.Config.ARGB_8888)
}
