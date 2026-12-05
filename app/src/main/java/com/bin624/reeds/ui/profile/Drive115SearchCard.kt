package com.bin624.reeds.ui.profile

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TextField
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bin624.reeds.data.source.Drive115Auth
import com.bin624.reeds.data.source.Drive115File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Drive115SearchCard(context: Context, loggedIn: Boolean) {
    val ink = Color(0xFF292731)
    val muted = Color(0xFF96919D)
    var keyword by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var files by remember { mutableStateOf<List<Drive115File>>(emptyList()) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
            .background(Color.White).padding(14.dp)
    ) {
        Text("115 网盘内容搜索", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "直接搜索当前已登录账号中的文件，不依赖订阅源的影视资源站。",
            color = muted, fontSize = 10.sp, lineHeight = 15.sp,
            modifier = Modifier.padding(top = 5.dp)
        )
        Spacer(Modifier.height(10.dp))
        TextField(
            value = keyword,
            onValueChange = { keyword = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = loggedIn && !loading,
            placeholder = { Text("输入影片名称或文件名", fontSize = 11.sp) },
            colors = TextFieldDefaults.textFieldColors(
                backgroundColor = Color(0xFFF5F3F7),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                enabled = loggedIn && keyword.isNotBlank() && !loading,
                onClick = {
                    loading = true
                    message = "正在搜索 115 网盘…"
                    files = emptyList()
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                Drive115Auth.searchFiles(context.applicationContext, keyword)
                            }
                        }.onSuccess { result ->
                            files = result
                            message = if (result.isEmpty()) "没有找到匹配文件" else "找到 ${result.size} 个文件"
                        }.onFailure { error ->
                            message = error.message ?: "搜索失败，请检查登录状态和网络"
                        }
                        loading = false
                    }
                }
            ) {
                Text(if (loading) "搜索中…" else "搜索网盘", color = Color(0xFF8581A8), fontSize = 12.sp)
            }
        }
        if (message.isNotBlank()) {
            Text(message, color = muted, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
        }
        files.forEach { file ->
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF7F6F9)).padding(10.dp)
            ) {
                Text(file.name, color = ink, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        if (file.extension.isNotBlank()) append(file.extension.uppercase())
                        if (file.fileId.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append("文件 ID：").append(file.fileId)
                        }
                    },
                    color = muted, fontSize = 9.sp, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
