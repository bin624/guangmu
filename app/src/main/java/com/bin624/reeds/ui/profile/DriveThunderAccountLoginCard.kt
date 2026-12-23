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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bin624.reeds.data.source.DriveThunderAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun DriveThunderAccountLoginCard(context: Context, credentialScope: String) {
    val ink = Color(0xFF292731)
    val muted = Color(0xFF96919D)
    val accent = Color(0xFF76618F)
    val scope = rememberCoroutineScope()
    var refreshToken by remember(credentialScope) { mutableStateOf("") }
    var saved by remember(credentialScope) { mutableStateOf(DriveThunderAuth.hasCredentials(context, credentialScope)) }
    var saving by remember { mutableStateOf(false) }
    var status by remember(credentialScope) { mutableStateOf(if (saved) "本机已有加密保存的迅雷授权令牌" else "尚未授权") }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White).border(1.dp, Color(0xFFE8E8EC), RoundedCornerShape(20.dp))
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row {
            Column(Modifier.weight(1f)) {
                Text("迅雷网盘", color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("使用 RefreshToken 授权；普通网页 Cookie 不能代替令牌。", color = muted, fontSize = 10.sp)
            }
            if (saved) Text("已授权", Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFFE9F5EE))
                .padding(horizontal = 10.dp, vertical = 5.dp), color = Color(0xFF5C9875), fontSize = 10.sp)
        }
        Text("请填写迅雷已登录客户端的 RefreshToken。首次授权会自动生成设备标识并申请验证码令牌；如触发短信或安全验证，页面会显示需要完成的验证地址。", color = muted, fontSize = 10.sp)
        Text(
            "打开迅雷网盘",
            Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(Color(0xFFEDEAF3))
                .clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://pan.xunlei.com/"))) } }
                .padding(vertical = 11.dp),
            color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
        )
        TextField(
            value = refreshToken, onValueChange = { refreshToken = it },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
            singleLine = false, minLines = 2, maxLines = 4,
            visualTransformation = PasswordVisualTransformation(),
            placeholder = { Text("粘贴 RefreshToken") },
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
                        DriveThunderAuth.clear(context, credentialScope)
                        saved = false
                        status = "已清除本机授权令牌"
                    }.padding(vertical = 12.dp), color = Color(0xFFB77F87), fontSize = 12.sp)
            }
            Text(
                if (saving) "正在验证…" else if (saved) "重新授权并验证" else "验证并保存",
                Modifier.weight(2f).clip(RoundedCornerShape(11.dp))
                    .background(if (saving) Color(0xFFB7B3BF) else accent)
                    .clickable(enabled = !saving) {
                        saving = true
                        status = "正在刷新令牌并测试目录接口…"
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    DriveThunderAuth.saveAndValidate(context.applicationContext, credentialScope, refreshToken)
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
        if (saved) DriveMediaFolderPicker(context, "迅雷网盘", credentialScope)
    }
}
