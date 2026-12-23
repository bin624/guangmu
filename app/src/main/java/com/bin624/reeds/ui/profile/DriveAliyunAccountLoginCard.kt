package com.bin624.reeds.ui.profile

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.material.TextField
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bin624.reeds.data.source.DriveAliyunAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DriveAliyunAccountLoginCard(context: Context, credentialScope: String) {
    val ink = Color(0xFF292731)
    val muted = Color(0xFF96919D)
    val accent = Color(0xFF76618F)
    val scope = rememberCoroutineScope()
    var refreshToken by remember(credentialScope) { mutableStateOf("") }
    var saved by remember(credentialScope) { mutableStateOf(DriveAliyunAuth.hasCredentials(context, credentialScope)) }
    var saving by remember { mutableStateOf(false) }
    var status by remember(credentialScope) { mutableStateOf(if (saved) "本机已有加密保存的授权令牌" else "尚未授权") }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White).border(1.dp, Color(0xFFE8E8EC), RoundedCornerShape(20.dp))
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row {
            Column(Modifier.weight(1f)) {
                Text("阿里云盘", color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("使用阿里云盘 Open 刷新令牌授权；普通网页 Cookie 不能代替此令牌。", color = muted, fontSize = 10.sp)
            }
            if (saved) {
                Text("已授权", Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFFE9F5EE))
                    .padding(horizontal = 10.dp, vertical = 5.dp), color = Color(0xFF5C9875), fontSize = 10.sp)
            }
        }
        Text(
            "第一步：打开令牌授权页面，登录或扫码获取阿里云盘 Open refresh_token。",
            color = muted, fontSize = 10.sp
        )
        Text(
            "打开授权页面",
            Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Color(0xFFEDEAF3))
                .clickable {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DriveAliyunAuth.authorizationPage())))
                    }.onFailure { status = "无法打开浏览器，请检查系统默认浏览器" }
                }.padding(vertical = 12.dp),
            color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
        )
        TextField(
            value = refreshToken, onValueChange = { refreshToken = it },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
            singleLine = false, minLines = 2, maxLines = 3,
            placeholder = { Text("粘贴 refresh_token") },
            colors = TextFieldDefaults.textFieldColors(
                backgroundColor = Color(0xFFF1F2F5),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                textColor = ink, cursorColor = accent
            )
        )
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (saved) {
                Text("清除", Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                    .background(Color(0xFFF1EDEF)).clickable {
                        DriveAliyunAuth.clear(context, credentialScope)
                        saved = false
                        status = "已清除本机授权令牌"
                    }.padding(vertical = 12.dp), color = Color(0xFFB77F87), fontSize = 12.sp)
            }
            Text(
                if (saving) "正在授权…" else if (saved) "重新授权并验证" else "验证并保存令牌",
                Modifier.weight(2f).clip(RoundedCornerShape(11.dp))
                    .background(if (saving) Color(0xFFB7B3BF) else accent)
                    .clickable(enabled = !saving) {
                        saving = true
                        status = "正在换取访问令牌并验证网盘…"
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    DriveAliyunAuth.saveAndValidate(context.applicationContext, credentialScope, refreshToken)
                                }
                                saved = true
                                refreshToken = ""
                                status = "授权成功：" + result
                            } catch (problem: Throwable) {
                                status = problem.message ?: "授权失败"
                            } finally {
                                saving = false
                            }
                        }
                    }.padding(vertical = 12.dp),
                color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
            )
        }
        if (status.isNotBlank()) Text(status, color = muted, fontSize = 10.sp)
        if (saved) DriveMediaFolderPicker(context, "阿里云盘", credentialScope)
    }
}
