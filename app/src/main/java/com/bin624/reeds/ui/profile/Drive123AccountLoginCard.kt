package com.bin624.reeds.ui.profile

import android.content.Context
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
import com.bin624.reeds.data.source.Drive123Auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Drive123AccountLoginCard(context: Context, credentialScope: String) {
    val ink = Color(0xFF292731)
    val muted = Color(0xFF96919D)
    val accent = Color(0xFF76618F)
    val scope = rememberCoroutineScope()
    var username by remember(credentialScope) { mutableStateOf("") }
    var password by remember(credentialScope) { mutableStateOf("") }
    var saved by remember(credentialScope) { mutableStateOf(Drive123Auth.hasCredentials(context, credentialScope)) }
    var saving by remember { mutableStateOf(false) }
    var status by remember(credentialScope) { mutableStateOf(if (saved) "本机已有加密保存的账号凭证" else "尚未登录") }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Color.White).border(1.dp, Color(0xFFE8E8EC), RoundedCornerShape(20.dp))
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row {
            Column(Modifier.weight(1f)) {
                Text("123 云盘", color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("使用 123 云盘账号登录，账号密码经 Android Keystore 加密保存在本机。", color = muted, fontSize = 10.sp)
            }
            if (saved) {
                Text("已登录", Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFFE9F5EE))
                    .padding(horizontal = 10.dp, vertical = 5.dp), color = Color(0xFF5C9875), fontSize = 10.sp)
            }
        }
        TextField(
            value = username, onValueChange = { username = it },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
            singleLine = true, placeholder = { Text("手机号 / 邮箱") },
            colors = TextFieldDefaults.textFieldColors(
                backgroundColor = Color(0xFFF1F2F5),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                textColor = ink, cursorColor = accent
            )
        )
        TextField(
            value = password, onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            placeholder = { Text("123 云盘密码") },
            colors = TextFieldDefaults.textFieldColors(
                backgroundColor = Color(0xFFF1F2F5),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                textColor = ink, cursorColor = accent
            )
        )
        Text("登录会验证账号并读取网盘目录；若账号触发验证码或安全验证，服务端可能拒绝密码登录。", color = muted, fontSize = 10.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (saved) {
                Text("清除", Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                    .background(Color(0xFFF1EDEF)).clickable {
                        Drive123Auth.clear(context, credentialScope)
                        saved = false
                        username = ""
                        password = ""
                        status = "已清除本机登录凭证"
                    }.padding(vertical = 12.dp), color = Color(0xFFB77F87), fontSize = 12.sp)
            }
            Text(
                if (saving) "正在验证…" else if (saved) "重新登录并验证" else "登录并验证",
                Modifier.weight(2f).clip(RoundedCornerShape(11.dp))
                    .background(if (saving) Color(0xFFB7B3BF) else accent)
                    .clickable(enabled = !saving) {
                        saving = true
                        status = "正在登录并验证账号…"
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    Drive123Auth.saveAndValidate(context.applicationContext, credentialScope, username, password)
                                }
                                saved = true
                                password = ""
                                status = "登录成功：" + result
                            } catch (problem: Throwable) {
                                status = problem.message ?: "登录失败"
                            } finally {
                                saving = false
                            }
                        }
                    }.padding(vertical = 12.dp),
                color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
            )
        }
        if (status.isNotBlank()) Text(status, color = muted, fontSize = 10.sp)
        if (saved) DriveMediaFolderPicker(context, "123 云盘", credentialScope)
    }
}
