package com.bin624.reeds.ui.profile

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bin624.reeds.data.source.CloudDriveFolderApi
import com.bin624.reeds.data.source.CloudDriveItem
import com.bin624.reeds.data.source.DriveFolderSelection
import com.bin624.reeds.data.source.DriveMediaFolderVault
import com.bin624.reeds.data.source.DriveMediaNameParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class DriveFolderPathPart(val name: String, val id: String)

@Composable
internal fun DriveMediaFolderPicker(
    context: Context,
    provider: String,
    credentialScope: String
) {
    val supported = provider in setOf("夸克网盘", "百度网盘", "阿里云盘", "UC 网盘", "115 网盘", "天翼云盘", "123 云盘", "迅雷网盘", "移动云盘", "光鸭云盘")
    val rootId = when (provider) {
        "百度网盘" -> "/"
        "阿里云盘" -> "root"
        "天翼云盘" -> "-11"
        "移动云盘" -> "/"
        "迅雷网盘" -> ""
        "光鸭云盘" -> ""
        else -> "0"
    }
    val scope = rememberCoroutineScope()
    var selectedFolder by remember(provider, credentialScope) {
        mutableStateOf(DriveMediaFolderVault.read(context, provider, credentialScope))
    }
    var expanded by remember(provider, credentialScope) { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf("") }
    var currentFolderId by remember(provider, credentialScope) { mutableStateOf(rootId) }
    var breadcrumbs by remember(provider, credentialScope) {
        mutableStateOf(listOf(DriveFolderPathPart("全部文件", rootId)))
    }
    var entries by remember { mutableStateOf<List<CloudDriveItem>>(emptyList()) }

    fun loadFolder(folderId: String, nextBreadcrumbs: List<DriveFolderPathPart>) {
        if (!supported || loading) return
        loading = true
        loadError = ""
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    CloudDriveFolderApi.list(context.applicationContext, provider, credentialScope, folderId)
                }
                currentFolderId = folderId
                breadcrumbs = nextBreadcrumbs
                entries = result
            } catch (problem: Throwable) {
                loadError = problem.message ?: "读取网盘目录失败"
            } finally {
                loading = false
            }
        }
    }

    val videoFiles = entries.filter { !it.isDirectory && DriveMediaNameParser.isVideo(it.name) }
    val numberedVideos = videoFiles.count { DriveMediaNameParser.episodeNumber(it.name) != null }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Color(0xFFFAFAFB)).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Text("影视文件夹", color = Color(0xFF292731), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(
            "选择网盘中的一个目录作为影视库根目录。影片文件名不必重复影视名称，系统优先使用所在文件夹名称。",
            color = Color(0xFF96919D), fontSize = 10.sp, lineHeight = 15.sp
        )

        if (selectedFolder != null) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
                    .background(Color(0xFFEAF5F2)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text("当前已选", color = Color(0xFF57917E), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    selectedFolder!!.folderPath.ifBlank { selectedFolder!!.folderName },
                    color = Color(0xFF2F6658), fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            Text("尚未选择影视文件夹", color = Color(0xFF96919D), fontSize = 11.sp)
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (expanded) "收起目录" else "浏览网盘并选择文件夹",
                Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                    .background(Color(0xFF76618F))
                    .clickable(enabled = supported && !loading) {
                        if (expanded) {
                            expanded = false
                        } else {
                            expanded = true
                            currentFolderId = rootId
                            breadcrumbs = listOf(DriveFolderPathPart("全部文件", rootId))
                            loadFolder(rootId, listOf(DriveFolderPathPart("全部文件", rootId)))
                        }
                    }
                    .padding(vertical = 11.dp),
                color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            if (selectedFolder != null) {
                Text(
                    "清除",
                    Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFF1EDEF))
                        .clickable {
                            DriveMediaFolderVault.deleteSelection(context, provider, credentialScope)
                            selectedFolder = null
                        }.padding(horizontal = 13.dp, vertical = 11.dp),
                    color = Color(0xFFB77F87), fontSize = 11.sp
                )
            }
        }

        if (!supported) {
            Text(
                "该网盘的目录读取适配器尚未接入。当前登录凭证已保存在本机，但暂不能浏览或选择文件夹；不会将 Cookie 保存状态误报为目录接入成功。",
                color = Color(0xFF9A7A56), fontSize = 10.sp, lineHeight = 15.sp
            )
        }

        if (provider == "115 网盘") {
            Text(
                "115 文件夹浏览使用 115 Open Platform 授权令牌；如果只在上方粘贴了 Cookie，还需要先在 115 授权入口完成官方授权。",
                color = Color(0xFF96919D), fontSize = 10.sp, lineHeight = 15.sp
            )
        }

        if (expanded && supported) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(Color.White).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    breadcrumbs.joinToString("  /  ") { it.name },
                    color = Color(0xFF5F5969), fontSize = 10.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (breadcrumbs.size > 1) {
                    Text(
                        "‹ 返回上一级",
                        Modifier.clickable(enabled = !loading) {
                            val parent = breadcrumbs.dropLast(1)
                            val previous = parent.last()
                            loadFolder(previous.id, parent)
                        }.padding(vertical = 4.dp),
                        color = Color(0xFF76618F), fontSize = 11.sp
                    )
                }
                if (loading) {
                    Text("正在读取网盘目录…", color = Color(0xFF96919D), fontSize = 11.sp)
                }
                if (loadError.isNotBlank()) {
                    Text(loadError, color = Color(0xFFB45F65), fontSize = 10.sp, lineHeight = 15.sp)
                }
                if (!loading && loadError.isBlank() && entries.isEmpty()) {
                    Text("当前目录为空，或网盘没有返回可读取的文件。", color = Color(0xFF96919D), fontSize = 10.sp)
                }

                Column(
                    Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    entries.forEach { entry ->
                        val isVideo = !entry.isDirectory && DriveMediaNameParser.isVideo(entry.name)
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
                                .background(if (entry.isDirectory) Color(0xFFF3F1F7) else Color(0xFFF7F7F8))
                                .then(
                                    if (entry.isDirectory) Modifier.clickable(enabled = !loading) {
                                        val nextId = if (provider == "百度网盘") entry.path else entry.id
                                        val next = breadcrumbs + DriveFolderPathPart(entry.name, nextId)
                                        loadFolder(nextId, next)
                                    } else Modifier
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (entry.isDirectory) "文件夹" else if (isVideo) "视频" else "文件",
                                    color = if (entry.isDirectory) Color(0xFF76618F) else Color(0xFF92909A),
                                    fontSize = 9.sp,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                Text(
                                    entry.name,
                                    Modifier.weight(1f),
                                    color = Color(0xFF292731), fontSize = 11.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isVideo) {
                                    val episode = DriveMediaNameParser.episodeNumber(entry.name)
                                    Text(
                                        episode?.let { "第 ${it} 集" } ?: "视频",
                                        color = Color(0xFF96919D), fontSize = 9.sp
                                    )
                                } else if (entry.isDirectory) {
                                    Text("›", color = Color(0xFF96919D), fontSize = 18.sp)
                                }
                            }
                        }
                    }
                }

                if (!loading && loadError.isBlank()) {
                    Text(
                        "本层：${entries.count { it.isDirectory }} 个子文件夹 · ${videoFiles.size} 个视频 · 已识别 ${numberedVideos} 个集数标记",
                        color = Color(0xFF96919D), fontSize = 10.sp
                    )
                    Text(
                        "将当前目录设为根目录后：子文件夹名称作为影片/剧名；文件夹内视频按“第几集”、EP、S01E02 等标记排序。没有集数标记时按文件名排序。",
                        color = Color(0xFF77727E), fontSize = 10.sp, lineHeight = 15.sp
                    )
                    Text(
                        "将当前文件夹设为影视根目录",
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFE8F3F0))
                            .clickable {
                                val path = breadcrumbs.joinToString("/") { it.name }
                                val selection = DriveFolderSelection(
                                    folderId = currentFolderId,
                                    folderName = breadcrumbs.lastOrNull()?.name ?: "全部文件",
                                    folderPath = path
                                )
                                DriveMediaFolderVault.save(context, provider, credentialScope, selection)
                                selectedFolder = selection
                                expanded = false
                            }
                            .padding(vertical = 12.dp),
                        color = Color(0xFF3B8272), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}
