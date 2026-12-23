package com.bin624.reeds.ui.profile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.AlertDialog
import androidx.compose.material.TextButton
import androidx.compose.material.TextField
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.caverock.androidsvg.SVG
import com.bin624.reeds.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import android.widget.Toast
import android.content.Intent
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt
import com.bin624.reeds.ui.detail.MediaDetailTarget
import com.bin624.reeds.ui.detail.clearMediaDetailCaches
import com.bin624.reeds.ui.detail.clearMediaDetailHttpCache
import com.bin624.reeds.ui.detail.clearMediaDetailImageCache
import com.bin624.reeds.ui.home.clearHomeWeeklyCache
import com.bin624.reeds.data.source.SubscriptionSourceRepository
import com.bin624.reeds.data.source.SubscriptionSite
import com.bin624.reeds.data.source.ResourceTestReport
import com.bin624.reeds.data.source.Drive115Auth
import com.bin624.reeds.data.source.DriveCredentialVault
import com.bin624.reeds.data.source.DriveMediaFolderVault
import com.bin624.reeds.data.source.DriveProviderDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow

val AppThemeDark = mutableStateOf(false)
val AppThemeProgress = mutableFloatStateOf(0f)
val AppThemeAccent = mutableStateOf(Color(0xFF347FD1))
val AppThemePageBackground: Color get() = lerp(Color(0xFFF4F5F8), Color(0xFF101216), AppThemeProgress.value)
val AppThemeTextColor: Color get() = lerp(Color(0xFF202631), Color(0xFFE9EDF3), AppThemeProgress.value)
val AppThemeMutedColor: Color get() = lerp(Color(0xFF778293), Color(0xFFA1AAB8), AppThemeProgress.value)
val AppThemeCardSurface: Color get() = lerp(Color.White, Color(0xFF1B2028), AppThemeProgress.value)
val AppThemeFieldSurface: Color get() = lerp(Color(0xFFF0F3F7), Color(0xFF252C36), AppThemeProgress.value)
val AppThemeAccentContainer: Color get() = AppThemeAccent.value.copy(alpha = 0.12f + 0.10f * AppThemeProgress.value)
val AppThemeOutline: Color get() = lerp(Color(0xFFE2E7EE), Color(0xFF343D49), AppThemeProgress.value)
private val PageBg get() = AppThemePageBackground
private val Ink get() = AppThemeTextColor
private val Muted get() = AppThemeMutedColor
private val CardWhite get() = AppThemeCardSurface
private val FieldSurface get() = AppThemeFieldSurface
private val AccentContainer get() = AppThemeAccentContainer
private val AppOutline get() = AppThemeOutline

// Process-scoped so leaving Configuration Management cannot cancel an active resource test.
private val ResourceValidationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

enum class ProfileDestination(val title: String) {
    FAVORITES("我的收藏"), HISTORY("历史记录"), PLAYLISTS("我的片单"), DOWNLOADS("下载管理"), DATA_SYNC("登录同步"), DATA_BASE("数据底座"), RULE_REPOSITORY("规则仓库"), LIVE_REPOSITORY("直播仓库"), PLAYER_SETTINGS("播放器"), APPEARANCE("外观"), ABOUT("关于"), SETTINGS("设置")
}

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    onOpenDestination: (ProfileDestination) -> Unit = {},
    onOpenMedia: (MediaDetailTarget) -> Unit = {}
) {
    val context = LocalContext.current
    val systemConfiguration = LocalConfiguration.current
    var showClearCacheDialog by remember { mutableStateOf(false) }
    val appearancePrefs = remember(context) { context.getSharedPreferences("guangmu_appearance", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(context, systemConfiguration.uiMode) {
        val mode = appearancePrefs.getString("theme_mode", "system") ?: "system"
        val night = (systemConfiguration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dark = when (mode) { "dark" -> true; "light" -> false; else -> night }
        AppThemeDark.value = dark
        AppThemeProgress.value = if (dark) 1f else 0f
        val hex = appearancePrefs.getString("theme_accent", "347FD1") ?: "347FD1"
        AppThemeAccent.value = runCatching { Color(android.graphics.Color.parseColor("#$hex")) }.getOrDefault(AppThemeAccent.value)
    }
    LazyColumn(
        modifier = modifier.fillMaxSize().background(PageBg),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 150.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)
    ) {
        item {
            Text("观看", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 3.dp, bottom = 7.dp))
            ProfileGroup("") {
                ProfileRow(Icons.Outlined.History, "历史记录", "自动整理浏览与播放过的影片", Color(0xFF398BE8)) { onOpenDestination(ProfileDestination.HISTORY) }
                ProfileRow(Icons.Outlined.FavoriteBorder, "我的收藏", "按影片类型自动归类", Color(0xFF398BE8)) { onOpenDestination(ProfileDestination.FAVORITES) }
                ProfileRow(Icons.Outlined.FileDownload, "下载管理", "查看下载任务与本地影片", Color(0xFF398BE8)) { onOpenDestination(ProfileDestination.DOWNLOADS) }
            }
        }
        item {
            Text("数据管理", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 3.dp, bottom = 7.dp))
            ProfileGroup("") {
                ProfileRow(Icons.Outlined.Sync, "登录同步", "坚果云 WebDAV 数据同步", Color(0xFF398BE8)) { onOpenDestination(ProfileDestination.DATA_SYNC) }
                ProfileRow(Icons.Outlined.Storage, "数据底座", "正剧与短剧数据源", Color(0xFF398BE8)) { onOpenDestination(ProfileDestination.DATA_BASE) }
                ProfileRow(Icons.Outlined.MenuBook, "规则仓库", "管理影视媒体源", Color(0xFF398BE8)) { onOpenDestination(ProfileDestination.RULE_REPOSITORY) }
                ProfileRow(Icons.Outlined.Radio, "直播仓库", "独立管理直播源", Color(0xFF398BE8)) { onOpenDestination(ProfileDestination.LIVE_REPOSITORY) }
            }
        }
        item {
            Text("播放器与外观", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 3.dp, bottom = 7.dp))
            ProfileGroup("") {
                ProfileRow(Icons.Outlined.PlayCircleOutline, "播放器", "播放器相关设置", Color.Gray) { onOpenDestination(ProfileDestination.PLAYER_SETTINGS) }
                ProfileRow(Icons.Outlined.Palette, "外观", "浅色、深色与主题色", Color.Gray) { onOpenDestination(ProfileDestination.APPEARANCE) }
            }
        }
        item {
            Text("关于", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 3.dp, bottom = 7.dp))
            ProfileGroup("") {
                ProfileRow(Icons.Outlined.Info, "关于", "光幕应用信息", Color.Gray) { }
                ProfileRow(Icons.Outlined.DeleteOutline, "清理缓存", "清除图片与临时缓存，不影响个人数据", Color.Gray) { showClearCacheDialog = true }
            }
        }
        item {
            Text("光幕 · 发现值得看的每一部作品", Modifier.fillMaxWidth(), color = Muted, fontSize = 10.sp, textAlign = TextAlign.Center)
        }
    }
    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = null,
            text = {
                Text("将清理以下内容：\n\n• 首页周榜与海报缓存\n• 影片详情图片缓存\n• 网络请求及临时缓存文件\n\n不会删除收藏、观看记录、订阅与直播配置，也不会删除已下载的视频。",
                    color = Ink, fontSize = 13.sp, lineHeight = 20.sp)
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleared = clearAllAppCaches(context)
                    showClearCacheDialog = false
                    Toast.makeText(context, "已清理 " + formatCacheSize(cleared), Toast.LENGTH_SHORT).show()
                }) { Text("清除", color = Color(0xFFE05252), fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) { Text("取消", color = Color(0xFF92949A), fontSize = 14.sp) }
            },
            shape = RoundedCornerShape(30.dp),
            backgroundColor = CardWhite
        )
    }
}

@Composable
fun ProfileDestinationScreen(
    destination: ProfileDestination,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMedia: (MediaDetailTarget) -> Unit = {},
    backdrop: Backdrop? = null
) {
    var filter by rememberSaveable(destination.name) { mutableStateOf("全部") }
    var creatingPlaylist by rememberSaveable { mutableStateOf(false) }
    var playlistName by rememberSaveable { mutableStateOf("") }
    val playlists = remember { mutableStateListOf<String>() }
    var selectedPlaylist by rememberSaveable { mutableStateOf("") }
    var cachePage by rememberSaveable { mutableStateOf(false) }
    var cacheRefresh by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val topBarGlass = if (backdrop != null) Modifier.drawBackdrop(
        backdrop = backdrop, shape = { CircleShape },
        effects = { vibrancy(); blur(8.dp.toPx()); lens(10.dp.toPx(), 12.dp.toPx()) },
        highlight = { Highlight.Default.copy(alpha = 0.58f) },
        shadow = { Shadow(alpha = 0.14f) },
        innerShadow = { InnerShadow(radius = 5.dp, alpha = 0.08f) },
        onDrawSurface = { drawRect(Color.White.copy(alpha = 0.18f)) }
    ) else Modifier.background(CardWhite)

    BackHandler(enabled = (destination == ProfileDestination.PLAYLISTS && selectedPlaylist.isNotEmpty()) || (destination == ProfileDestination.SETTINGS && cachePage)) {
        if (destination == ProfileDestination.PLAYLISTS) selectedPlaylist = "" else cachePage = false
    }

    Column(modifier.fillMaxSize().background(PageBg)) {
        if (destination != ProfileDestination.DATA_BASE && destination != ProfileDestination.RULE_REPOSITORY && destination != ProfileDestination.LIVE_REPOSITORY) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).then(topBarGlass).border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape).clip(CircleShape)
                        .noRippleClickable { if (destination == ProfileDestination.SETTINGS && cachePage) cachePage = false else onBack() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = Ink, modifier = Modifier.size(21.dp)) }
                Spacer(Modifier.width(12.dp))
                Text(if (destination == ProfileDestination.SETTINGS && cachePage) "缓存管理" else if (selectedPlaylist.isNotEmpty() && destination == ProfileDestination.PLAYLISTS) selectedPlaylist else destination.title,
                    color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                if (destination == ProfileDestination.PLAYLISTS && selectedPlaylist.isEmpty()) {
                    Text("＋ 新建", color = AppThemeAccent.value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.then(topBarGlass).border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                            .noRippleClickable { creatingPlaylist = !creatingPlaylist }.padding(horizontal = 13.dp, vertical = 8.dp))
                }
            }
        }
        when (destination) {
            ProfileDestination.FAVORITES -> {
                MediaLibraryCollection(prefix = "favorite_", emptyTitle = "还没有收藏内容", emptySubtitle = "在影片详情中点按收藏，影片会自动归类到这里", filter = filter, onFilter = { filter = it })
            }
            ProfileDestination.DOWNLOADS -> {
                DownloadsDestinationScreen(Modifier.fillMaxSize())
            }
            ProfileDestination.HISTORY -> {
                MediaLibraryCollection(
                    prefix = "history_",
                    emptyTitle = "还没有观影记录",
                    emptySubtitle = "打开影片详情后，系统会自动记录到这里",
                    filter = filter,
                    onFilter = { filter = it },
                    onOpenMedia = onOpenMedia
                )
            }
            ProfileDestination.PLAYLISTS -> {
                if (selectedPlaylist.isNotEmpty()) {
                    EmptyCollection("片单还是空的", "把喜欢的电影和剧集加入「$selectedPlaylist」", "返回片单列表") { selectedPlaylist = "" }
                } else {
                    if (creatingPlaylist) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).clip(RoundedCornerShape(18.dp))
                            .background(CardWhite).padding(14.dp)) {
                            Text("创建新片单", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            TextField(
                                value = playlistName, onValueChange = { playlistName = it },
                                modifier = Modifier.fillMaxWidth(), placeholder = { Text("例如：周末必看电影") }, singleLine = true,
                                colors = TextFieldDefaults.textFieldColors(
                                    backgroundColor = FieldSurface, focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent, cursorColor = AppThemeAccent.value
                                )
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                Text("取消", color = Muted, modifier = Modifier.clickable { creatingPlaylist = false }.padding(10.dp))
                                Text("创建片单", color = Color.White, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(AppThemeAccent.value)
                                        .clickable {
                                            val name = playlistName.trim()
                                            if (name.isNotEmpty() && name !in playlists) playlists.add(name)
                                            playlistName = ""; creatingPlaylist = false
                                        }.padding(horizontal = 15.dp, vertical = 9.dp))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (playlists.isEmpty()) {
                        EmptyCollection("还没有创建片单", "创建主题片单，把喜欢的电影和剧集整理在一起", "创建第一个片单") { creatingPlaylist = true }
                    } else {
                        LazyColumn(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                            items(playlists) { name ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).clip(RoundedCornerShape(17.dp))
                                    .background(CardWhite).clickable { selectedPlaylist = name }.padding(15.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(13.dp)).background(AccentContainer), contentAlignment = Alignment.Center) {
                                        Text("▧", color = Color(0xFF5D91CF), fontSize = 22.sp)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(name, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text("0 部作品", color = Muted, fontSize = 11.sp)
                                    }
                                    Text("›", color = Muted, fontSize = 24.sp)
                                }
                            }
                        }
                    }
                }
            }
            ProfileDestination.DATA_BASE -> {
                ResourceConfigManagerScreen(onBack = onBack, mode = "poster", backdrop = backdrop)
            }
            ProfileDestination.RULE_REPOSITORY -> {
                ResourceConfigManagerScreen(onBack = onBack, mode = "rules", backdrop = backdrop)
            }
            ProfileDestination.LIVE_REPOSITORY -> {
                ResourceConfigManagerScreen(onBack = onBack, mode = "live", backdrop = backdrop)
            }
            ProfileDestination.DATA_SYNC -> {
                WebDavSyncScreen(Modifier.fillMaxSize())
            }
            ProfileDestination.PLAYER_SETTINGS -> {
                PlayerParameterSettingsScreen(Modifier.fillMaxSize())
            }
            ProfileDestination.APPEARANCE -> {
                AppearanceSettingsScreen(Modifier.fillMaxSize())
            }
            ProfileDestination.ABOUT -> {
                EmptyCollection("关于", "关于页面暂未开放", "返回") { onBack() }
            }
            ProfileDestination.SETTINGS -> {
                if (cachePage) {
                    val cacheRows = remember(context, cacheRefresh) { buildCacheRows(context) }
                    val totalCacheBytes = cacheRows.sumOf { it.bytes }
                    LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        item {
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardWhite).padding(16.dp)) {
                                Text("缓存总量", color = Muted, fontSize = 12.sp)
                                Text(formatCacheSize(totalCacheBytes), color = Ink, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                                Text("仅清理缓存文件，不会删除收藏、观影记录或订阅配置。", color = Muted, fontSize = 11.sp)
                                Spacer(Modifier.height(12.dp))
                                Text("全部清理", Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppThemeAccent.value).clickable {
                                    val bytes = clearAllAppCaches(context)
                                    cacheRefresh++
                                    Toast.makeText(context, "已清理 " + formatCacheSize(bytes), Toast.LENGTH_SHORT).show()
                                }.padding(vertical = 11.dp), color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        items(cacheRows, key = { it.id }) { row ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardWhite).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(row.title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(row.description, color = Muted, fontSize = 10.sp)
                                    Text(formatCacheSize(row.bytes), color = AppThemeAccent.value, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                                Text("清理", Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFFEAF1FA)).clickable {
                                    val bytes = clearOneAppCache(context, row.id)
                                    cacheRefresh++
                                    Toast.makeText(context, "已清理 " + formatCacheSize(bytes), Toast.LENGTH_SHORT).show()
                                }.padding(horizontal = 13.dp, vertical = 8.dp), color = AppThemeAccent.value, fontSize = 11.sp)
                            }
                        }
                    }
                } else LazyColumn(contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    item {
                        SettingsGroup("通用") {
                            SettingInfo("清理缓存", "查看缓存占用，单项或全部清理") { cachePage = true }
                            SettingInfo("用户反馈", "加入QQ群反馈问题与建议") {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://qun.qq.com/universal-share/share?ac=1&authKey=e1Kp4s%2FDWcRuH3PN%2FLDxeFeGGfjMdC2P8p3pkriYcSIT5VGzPRrixShgx%2FUB1Xy2&busi_data=eyJncm91cENvZGUiOiI5NzYxOTQwMjgiLCJ0b2tlbiI6Ik5EZWI5WlZEdXdPbWJHeTlSUFU0cFgyQnFWM3M5bE1mNjl4ejJVTlB4alh6ZVZkWTAvb1AzZFk2dEJrMUlqdVYiLCJ1aW4iOiIyMTIzMjg1MjkifQ%3D%3D&data=c-zZzxw60tRDKYIkL0e2OuBxfl1xJ2TgXBYTsdOZkjxXvDNk2bTM3AfsKaXG5IvWHjClVQkPZaxJZ50TxOdPHg&svctype=4&tempid=h5_group_info"))) }
                                    .onFailure { Toast.makeText(context, "无法打开QQ群链接", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    }
                    item {
                        SettingsGroup("关于") {
                            SettingInfo("光幕版本", "1.0.0") { }
                            SettingInfo("QQ群", "加入光幕用户交流群") {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://qun.qq.com/universal-share/share?ac=1&authKey=e1Kp4s%2FDWcRuH3PN%2FLDxeFeGGfjMdC2P8p3pkriYcSIT5VGzPRrixShgx%2FUB1Xy2&busi_data=eyJncm91cENvZGUiOiI5NzYxOTQwMjgiLCJ0b2tlbiI6Ik5EZWI5WlZEdXdPbWJHeTlSUFU0cFgyQnFWM3M5bE1mNjl4ejJVTlB4alh6ZVZkWTAvb1AzZFk2dEJrMUlqdVYiLCJ1aW4iOiIyMTIzMjg1MjkifQ%3D%3D&data=c-zZzxw60tRDKYIkL0e2OuBxfl1xJ2TgXBYTsdOZkjxXvDNk2bTM3AfsKaXG5IvWHjClVQkPZaxJZ50TxOdPHg&svctype=4&tempid=h5_group_info"))) }
                                    .onFailure { Toast.makeText(context, "无法打开QQ群链接", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun directoryBytes(file: File): Long {
    if (!file.exists()) return 0L
    if (file.isFile) return file.length()
    return file.listFiles()?.sumOf { directoryBytes(it) } ?: 0L
}

private data class CacheRow(val id: String, val title: String, val description: String, val bytes: Long)

private fun formatCacheSize(bytes: Long): String = String.format(java.util.Locale.getDefault(), "%.1f MB", bytes / (1024f * 1024f))

private fun buildCacheRows(context: android.content.Context): List<CacheRow> {
    val prefsFile = File(context.applicationInfo.dataDir, "shared_prefs/tmdb_weekly_cache.xml")
    val managed = setOf("tmdb_detail_http", "tmdb_detail_images")
    val otherBytes = context.cacheDir.listFiles().orEmpty().filter { it.name !in managed }.sumOf(::directoryBytes) +
        (context.externalCacheDir?.let(::directoryBytes) ?: 0L)
    return listOf(
        CacheRow("detail_http", "影视详情网络缓存", "TMDB 详情接口响应数据", directoryBytes(File(context.cacheDir, "tmdb_detail_http"))),
        CacheRow("detail_images", "影视图片缓存", "海报、背景图及演职人员图片", directoryBytes(File(context.cacheDir, "tmdb_detail_images"))),
        CacheRow("home_weekly", "首页榜单缓存", "首页热门榜单的本地数据", if (prefsFile.exists()) prefsFile.length() else 0L),
        CacheRow("other", "临时文件缓存", "应用运行产生的其他临时文件及外部缓存", otherBytes)
    )
}

private fun clearOneAppCache(context: android.content.Context, id: String): Long {
    val http = File(context.cacheDir, "tmdb_detail_http")
    val images = File(context.cacheDir, "tmdb_detail_images")
    val prefsFile = File(context.applicationInfo.dataDir, "shared_prefs/tmdb_weekly_cache.xml")
    val bytes = when (id) {
        "detail_http" -> directoryBytes(http).also { clearMediaDetailHttpCache(); http.deleteRecursively() }
        "detail_images" -> directoryBytes(images).also { clearMediaDetailImageCache(); images.deleteRecursively() }
        "home_weekly" -> (if (prefsFile.exists()) prefsFile.length() else 0L).also { clearHomeWeeklyCache(context) }
        "other" -> {
            var total = 0L
            context.cacheDir.listFiles().orEmpty().filter { it.name !in setOf("tmdb_detail_http", "tmdb_detail_images") }.forEach {
                total += directoryBytes(it); it.deleteRecursively()
            }
            context.externalCacheDir?.listFiles().orEmpty().forEach { total += directoryBytes(it); it.deleteRecursively() }
            total
        }
        else -> 0L
    }
    return bytes
}

private fun clearAllAppCaches(context: android.content.Context): Long {
    val total = buildCacheRows(context).sumOf { it.bytes }
    clearMediaDetailCaches()
    clearHomeWeeklyCache(context)
    context.cacheDir.listFiles().orEmpty().forEach { it.deleteRecursively() }
    context.externalCacheDir?.listFiles().orEmpty().forEach { it.deleteRecursively() }
    return total
}

private data class ProfileMediaItem(
    val preferenceKey: String,
    val id: String,
    val mediaType: String,
    val title: String,
    val poster: String,
    val year: String,
    val genres: List<String>,
    val updatedAt: Long,
    val episode: String = "",
    val playbackPosition: Long = 0L,
    val playbackDuration: Long = 0L,
    val resourceName: String = "",
    val sourceSiteName: String = "",
    val sourceVodId: String = "",
    val sourceMediaType: String = ""
)

@Composable
private fun MediaLibraryCollection(
    prefix: String,
    emptyTitle: String,
    emptySubtitle: String,
    filter: String,
    onFilter: (String) -> Unit,
    onOpenMedia: ((MediaDetailTarget) -> Unit)? = null
) {
    val context = LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("media_library", android.content.Context.MODE_PRIVATE)
    }
    var entries by remember(prefix) {
        mutableStateOf(
            preferences.all.entries.filter { it.key.startsWith(prefix) }
                .mapNotNull { (key, value) ->
                    val json = value as? String ?: return@mapNotNull null
                    runCatching {
                        val item = org.json.JSONObject(json)
                        ProfileMediaItem(
                            preferenceKey = key,
                            id = item.optString("id"),
                        mediaType = item.optString("mediaType"),
                        title = item.optString("title"),
                        poster = item.optString("poster"),
                        year = item.optString("year"),
                        genres = item.optJSONArray("genres")?.let { array ->
                            (0 until array.length()).map { index -> array.optString(index) }.filter { it.isNotBlank() }
                        }.orEmpty(),
                        updatedAt = item.optLong("updatedAt"),
                        episode = item.optString("episode"),
                        playbackPosition = item.optLong("playbackPosition"),
                        playbackDuration = item.optLong("playbackDuration"),
                        resourceName = item.optString("resourceName"),
                        sourceSiteName = item.optString("sourceSiteName"),
                        sourceVodId = item.optString("sourceVodId"),
                        sourceMediaType = item.optString("sourceMediaType")
                        )
                    }.getOrNull()?.takeIf { it.title.isNotBlank() }
                }.sortedByDescending { it.updatedAt }
        )
    }
    fun mediaCategory(item: ProfileMediaItem): String {
        val genreText = item.genres.joinToString(" ")
        return if (item.mediaType.contains("short", true) || item.mediaType.contains("短剧") ||
            genreText.contains("短剧") || item.sourceMediaType.contains("短剧")) "短剧" else "正剧"
    }
    val categories = listOf("全部", "正剧", "短剧")
    Column(Modifier.fillMaxSize()) {
        if (entries.isNotEmpty()) {
            FilterChips(categories, filter.takeIf { it in categories } ?: "全部", onFilter)
            val visible = entries.filter {
                filter == "全部" ||
                    mediaCategory(it) == filter
            }
            LazyColumn(
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.mediaType + "_" + it.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
                            .background(CardWhite).border(1.dp, AppOutline, RoundedCornerShape(17.dp))
                            .clickable(enabled = prefix == "history_" && onOpenMedia != null) {
                                onOpenMedia?.invoke(
                                    MediaDetailTarget(
                                        mediaType = item.mediaType,
                                        id = item.id,
                                        title = item.title,
                                        posterUrl = item.poster.ifBlank { null },
                                        resourceName = item.resourceName,
                                        sourceSiteName = item.sourceSiteName,
                                        sourceVodId = item.sourceVodId,
                                        sourceMediaType = item.sourceMediaType
                                    )
                                )
                            }
                            .padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(AccentContainer), contentAlignment = Alignment.Center) {
                            Text(when (mediaCategory(item)) { "电影" -> "影"; "剧集" -> "剧"; "综艺" -> "综"; else -> "漫" }, color = AppThemeAccent.value, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(item.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(mediaCategory(item), item.year, item.episode).filter { it.isNotBlank() }.joinToString(" · "),
                                color = Muted, fontSize = 11.sp)
                            if (prefix == "history_" && item.playbackDuration > 0L) {
                                val progress = (item.playbackPosition.toFloat() / item.playbackDuration.toFloat()).coerceIn(0f, 1f)
                                androidx.compose.material.LinearProgressIndicator(
                                    progress = progress,
                                    modifier = Modifier.fillMaxWidth().padding(top = 3.dp).height(4.dp).clip(RoundedCornerShape(8.dp)),
                                    color = AppThemeAccent.value, backgroundColor = FieldSurface
                                )
                                Text(
                                    "已观看 ${(progress * 100).toInt()}% · ${item.playbackPosition / 60_000} 分钟",
                                    color = Muted, fontSize = 10.sp
                                )
                            }
                        }
                        Text(
                            if (prefix == "favorite_") "取消收藏" else "删除",
                            color = Color(0xFFB66D78),
                            fontSize = 11.sp,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFFFF1F2))
                                .noRippleClickable {
                                    preferences.edit().remove(item.preferenceKey).apply()
                                    if (prefix == "favorite_") {
                                        context.getSharedPreferences("media_detail_bookmarks", android.content.Context.MODE_PRIVATE)
                                            .edit().remove(item.mediaType + "-" + item.id).apply()
                                    }
                                    entries = entries.filterNot { it.preferenceKey == item.preferenceKey }
                                }
                                .padding(horizontal = 11.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        } else {
            EmptyCollection(emptyTitle, emptySubtitle, "返回", {})
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardWhite)
        .border(1.dp, AppOutline, RoundedCornerShape(16.dp)).padding(horizontal = 15.dp, vertical = 13.dp)) {
        Text(title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(7.dp))
        content()
    }
}

@Composable
private fun SettingInfo(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).noRippleClickable(onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Text("›", color = Muted, fontSize = 21.sp)
    }
}

@Composable
private fun ProfileGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardWhite)
        .border(1.dp, AppOutline, RoundedCornerShape(16.dp)).padding(horizontal = 15.dp, vertical = 11.dp)) {
        if (title.isNotBlank()) {
            Text(title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
        }
        content()
    }
}

@Composable
private fun FilterChips(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        items(options) { option ->
            Text(option, color = if (selected == option) Color.White else Muted, fontSize = 11.sp,
                modifier = Modifier.clip(RoundedCornerShape(18.dp))
                    .background(if (selected == option) AppThemeAccent.value else CardWhite)
                    .clickable { onSelect(option) }.padding(horizontal = 12.dp, vertical = 9.dp))
        }
    }
}

@Composable
private fun ConfigTab(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val activeColor = AppThemeAccent.value
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(18.dp))
            .background(if (selected) activeColor else FieldSurface)
            .noRippleClickable(onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color.White else Ink,
            modifier = Modifier.size(21.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            color = if (selected) Color.White else Ink,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun ConfigEmptyState() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.offset(y = 5.dp)
        ) {
            Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension * 0.34f
                    val d = size.minDimension * 0.31f
                    val c = size.minDimension
                    val color = Color(0xFFDCE5FF)
                    drawCircle(color, r, androidx.compose.ui.geometry.Offset(c * 0.35f, c * 0.35f))
                    drawCircle(color, r, androidx.compose.ui.geometry.Offset(c * 0.65f, c * 0.35f))
                    drawCircle(color, r, androidx.compose.ui.geometry.Offset(c * 0.35f, c * 0.65f))
                    drawCircle(color, r, androidx.compose.ui.geometry.Offset(c * 0.65f, c * 0.65f))
                }
                Icon(
                    imageVector = Icons.Outlined.InsertDriveFile,
                    contentDescription = null,
                    tint = Color(0xFF304C7C),
                    modifier = Modifier.size(55.dp).offset(x = (-1).dp, y = (-1).dp)
                )
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = null,
                    tint = Color(0xFF304C7C),
                    modifier = Modifier.size(19.dp).align(Alignment.BottomEnd).offset(x = (-16).dp, y = (-18).dp)
                )
            }
            Text("暂无订阅", color = Color(0xFF4A4A52), fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun EmptyCollection(title: String, subtitle: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(92.dp).clip(CircleShape).background(AccentContainer), contentAlignment = Alignment.Center) {
            Text("▧", color = Color(0xFF8CA9CA), fontSize = 38.sp)
        }
        Spacer(Modifier.height(18.dp))
        Text(title, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(7.dp))
        Text(subtitle, color = Muted, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        if (action != "返回") Text(action, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(AppThemeAccent.value)
                .noRippleClickable(onAction).padding(horizontal = 20.dp, vertical = 10.dp))
    }
}

@Composable
private fun StatItem(value: String, label: String, accent: Color, onClick: () -> Unit) {
    Column(Modifier.width(76.dp).clip(RoundedCornerShape(13.dp)).noRippleClickable(onClick).padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = accent, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(label, color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun ProfileRow(icon: ImageVector, title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(37.dp).clip(RoundedCornerShape(12.dp)).background(AccentContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = title, tint = AppThemeAccent.value, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", color = Muted, fontSize = 23.sp, fontWeight = FontWeight.Light)
    }
}


@Composable
private fun Modifier.noRippleClickable(onClick: () -> Unit): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this.clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
}


private data class CollectorSite(
    val name: String = "",
    val address: String = ""
)

private data class ManagedResource(
    val id: Long,
    val type: String,
    val name: String,
    val address: String,
    val remark: String,
    val account: String = "",
    val secret: String = "",
    val format: String = "",
    val driveProviders: List<String> = emptyList(),
    val driveStatuses: Map<String, String> = emptyMap(),
    val enabled: Boolean = true,
    val collectorSites: List<CollectorSite> = emptyList()
)

private val DriveProviders = listOf(
    "夸克网盘", "百度网盘", "阿里云盘", "UC 网盘", "115 网盘",
    "天翼云盘", "迅雷网盘", "123 云盘", "光鸭云盘", "移动云盘"
)

private fun defaultDriveLoginUrl(provider: String): String? = when (provider) {
    "夸克网盘" -> "https://pan.quark.cn/"
    "百度网盘" -> "https://pan.baidu.com/"
    "阿里云盘" -> "https://www.alipan.com/"
    "UC 网盘" -> "https://drive.uc.cn/"
    "115 网盘" -> "https://115.com/"
    "天翼云盘" -> "https://cloud.189.cn/"
    "迅雷网盘" -> "https://pan.xunlei.com/"
    "123 云盘" -> "https://www.123pan.com/"
    "移动云盘" -> "https://caiyun.139.com/"
    else -> null
}

@Composable
private fun SwipeRevealResourceCard(
    item: ManagedResource,
    selectionMode: Boolean,
    selected: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val shape = RoundedCornerShape(15.dp)
    val deleteWidth = 72.dp
    val deleteWidthPx = with(LocalDensity.current) { deleteWidth.toPx() }
    var swipeOffsetPx by remember(item.id) { mutableFloatStateOf(0f) }
    val swipeScope = rememberCoroutineScope()
    var settleJob by remember(item.id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val dragState = rememberDraggableState { delta ->
        settleJob?.cancel()
        swipeOffsetPx = (swipeOffsetPx + delta).coerceIn(-deleteWidthPx, 0f)
    }

    LaunchedEffect(selectionMode) {
        if (selectionMode) {
            settleJob?.cancel()
            swipeOffsetPx = 0f
        }
    }

    // One clipped card surface: the red delete action is inside the card bounds,
    // while the white content follows the finger directly during a horizontal drag.
    Box(
        Modifier.fillMaxWidth()
            .height(76.dp)
            .clip(shape)
            .background(Color(0xFFE53935))
            .border(1.dp, AppOutline, shape)
    ) {
        Column(
            Modifier.align(Alignment.CenterEnd)
                .width(deleteWidth)
                .fillMaxHeight()
                .noRippleClickable(onDelete),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = "删除媒体源",
                tint = Color.White,
                modifier = Modifier.size(19.dp)
            )
            Text("删除", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }

        Row(
            Modifier.fillMaxSize()
                .offset { IntOffset(swipeOffsetPx.roundToInt(), 0) }
                .clip(shape)
                .background(CardWhite)
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    enabled = !selectionMode,
                    onDragStarted = { settleJob?.cancel() },
                    onDragStopped = {
                        val target = if (swipeOffsetPx <= -deleteWidthPx * 0.45f) -deleteWidthPx else 0f
                        settleJob = swipeScope.launch {
                            animate(
                                initialValue = swipeOffsetPx,
                                targetValue = target,
                                animationSpec = tween(150, easing = FastOutSlowInEasing)
                            ) { value, _ ->
                                swipeOffsetPx = value
                            }
                        }
                    }
                )
                .padding(start = 10.dp, end = 13.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                CircularResourceCheck(checked = selected, onCheckedChange = onCheckedChange)
            }
            val summary = if (item.collectorSites.size > 1) {
                item.collectorSites.size.toString() + " 个站点"
            } else item.address
            Column(
                Modifier.weight(1f).padding(start = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(item.name, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.type, color = AppThemeAccent.value, fontSize = 10.sp)
                Text(summary, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!selectionMode) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    SourceToggle(item.enabled, onToggle)
                    Icon(
                        Icons.Outlined.Edit, contentDescription = "编辑媒体源",
                        tint = AppThemeAccent.value,
                        modifier = Modifier.size(30.dp).clip(CircleShape)
                            .noRippleClickable(onEdit).padding(6.dp)
                    )
                }
            }
        }
    }
}
private val ResourceGroups = listOf(
    "媒体服务器" to listOf("Emby", "Jellyfin"),
    "文件服务" to listOf("Alist", "WebDAV"),
    "网盘" to listOf("夸克网盘", "百度网盘", "阿里云盘", "UC 网盘", "115 网盘", "天翼云盘", "迅雷网盘", "123 云盘", "光鸭云盘", "移动云盘"),
    "影视采集" to listOf("影视资源采集站"),
    "电视直播" to listOf("直播源")
)

private val ResourceTypes = ResourceGroups.flatMap { it.second }.distinct()

@Composable
private fun MediaSourceLogo(type: String, logoSize: androidx.compose.ui.unit.Dp = 58.dp) {
    val iconName = when (type) {
        "Emby" -> "emby"
        "Jellyfin" -> "jellyfin"
        "Alist" -> "alist"
        "WebDAV" -> "webdav"
        "夸克网盘" -> "quark"
        "百度网盘" -> "baidu"
        "阿里云盘" -> "aliyun"
        "UC 网盘" -> "uc"
        "115 网盘" -> "115"
        "天翼云盘" -> "tianyi"
        "迅雷网盘" -> "xunlei"
        "123 云盘" -> "123pan"
        "光鸭云盘" -> "guangya"
        "移动云盘" -> "mobile"
        else -> null
    }
    if (iconName == null) {
        Box(Modifier.size(logoSize).clip(RoundedCornerShape(14.dp)).background(AccentContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Movie, contentDescription = type, tint = AppThemeAccent.value, modifier = Modifier.size(logoSize * 0.52f))
        }
        return
    }
    val context = LocalContext.current
    val picture = remember(context, iconName) {
        context.assets.open("media_source_icons/$iconName.svg").use { input ->
            SVG.getFromInputStream(input).renderToPicture(512, 512)
        }
    }
    Canvas(Modifier.size(logoSize).clip(RoundedCornerShape(14.dp))) {
        drawContext.canvas.nativeCanvas.drawPicture(picture, RectF(0f, 0f, this.size.width, this.size.height))
    }
}

@Composable
private fun ResourceConfigManagerScreen(onBack: () -> Unit, mode: String = "all", backdrop: Backdrop? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember(context) {
        context.getSharedPreferences("guangmu_resource_configs", android.content.Context.MODE_PRIVATE)
    }
    val topBarGlass = if (backdrop != null) Modifier.drawBackdrop(
        backdrop = backdrop, shape = { CircleShape },
        effects = { vibrancy(); blur(8.dp.toPx()); lens(10.dp.toPx(), 12.dp.toPx()) },
        highlight = { Highlight.Default.copy(alpha = 0.58f) },
        shadow = { Shadow(alpha = 0.14f) },
        innerShadow = { InnerShadow(radius = 5.dp, alpha = 0.08f) },
        onDrawSurface = { drawRect(Color.White.copy(alpha = 0.18f)) }
    ) else Modifier.background(CardWhite)
    val resources = remember { mutableStateListOf<ManagedResource>() }
    var page by rememberSaveable { mutableStateOf("list") }
    var editorFromPicker by rememberSaveable { mutableStateOf(false) }
    var editorSheetVisible by rememberSaveable { mutableStateOf(false) }
    var pendingEditorDestination by rememberSaveable { mutableStateOf<String?>(null) }
    // Locked when the editor opens so entry and exit always use the same transition.
    var editorPresentation by rememberSaveable { mutableStateOf("page") }
    val editorVisibilityState = remember { MutableTransitionState(false) }
    var selectedTab by rememberSaveable(mode) { mutableStateOf(when (mode) { "poster" -> "海报"; "live" -> "直播"; else -> "订阅" }) }
    var mediaSourceQuery by rememberSaveable { mutableStateOf("") }
    var selectedResourceIds by remember { mutableStateOf(setOf<Long>()) }
    var showBulkActions by remember { mutableStateOf(false) }
    var showConfigDialog by rememberSaveable { mutableStateOf(false) }
    var dialogName by rememberSaveable { mutableStateOf("") }
    var dialogAddress by rememberSaveable { mutableStateOf("") }
    var tmdbEnabled by rememberSaveable { mutableStateOf(preferences.getBoolean("tmdb_enabled", false)) }
    var doubanEnabled by rememberSaveable { mutableStateOf(preferences.getBoolean("douban_enabled", !preferences.getBoolean("tmdb_enabled", false))) }
    var doubanCustomBase by rememberSaveable { mutableStateOf(preferences.getString("douban_custom_base", "").orEmpty()) }
    var shortDramaBase by rememberSaveable { mutableStateOf(preferences.getString("short_drama_base", "https://duanjubaike.cn/drama/list").orEmpty()) }
    var activeBase by rememberSaveable { mutableStateOf(if (preferences.getBoolean("tmdb_enabled", false) && !preferences.getBoolean("douban_enabled", false)) "TMDB" else "豆瓣") }
    var shortDramaActiveBase by rememberSaveable { mutableStateOf(preferences.getString("short_drama_active_base", "短剧百科")?.takeIf { it == "短剧百科" } ?: "短剧百科") }
    var posterEditingSource by rememberSaveable { mutableStateOf("豆瓣") }
    var tmdbCustomBase by rememberSaveable { mutableStateOf(preferences.getString("tmdb_custom_base", "").orEmpty()) }
    var tmdbCustomKey by rememberSaveable { mutableStateOf(preferences.getString("tmdb_custom_key", "").orEmpty()) }
    var type by rememberSaveable { mutableStateOf("Emby") }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var driveCredentialScope by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var collectorSites by remember { mutableStateOf<List<CollectorSite>>(emptyList()) }
    var account by rememberSaveable { mutableStateOf("") }
    var secret by rememberSaveable { mutableStateOf("") }
    var remark by rememberSaveable { mutableStateOf("") }
    var selectedDriveId by rememberSaveable { mutableStateOf<Long?>(null) }
    var sourceNodes by remember { mutableStateOf<List<SubscriptionSite>>(emptyList()) }
    var nodesLoading by remember { mutableStateOf(false) }
    var nodesError by remember { mutableStateOf("") }
    var selectedNode by remember { mutableStateOf<SubscriptionSite?>(null) }
    var testingResourceId by rememberSaveable { mutableStateOf<Long?>(null) }
    var testRunning by remember { mutableStateOf(false) }
    var pendingDeleteResource by remember { mutableStateOf<ManagedResource?>(null) }
    var is115LoggedIn by remember { mutableStateOf(Drive115Auth.hasValidSession(context)) }
    val drivePreferences = remember(context) { context.getSharedPreferences("guangmu_drive_secure", android.content.Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            val array = org.json.JSONArray()
            resources.filter { item ->
                if (selectedTab == "直播") item.type == "直播源"
                else item.type in ResourceTypes && item.type != "直播源"
            }.forEach { item ->
                array.put(org.json.JSONObject().apply {
                    put("id", item.id); put("type", item.type); put("name", item.name)
                    put("address", item.address); put("remark", item.remark); put("account", item.account)
                    put("secret", item.secret); put("format", item.format)
                    put("driveProviders", org.json.JSONArray(item.driveProviders))
                    put("driveStatuses", org.json.JSONObject().apply { item.driveStatuses.forEach { (key, value) -> put(key, value) } })
                    put("enabled", item.enabled)
                    put("collectorSites", org.json.JSONArray().apply {
                        item.collectorSites.forEach { site ->
                            put(org.json.JSONObject().put("name", site.name).put("address", site.address))
                        }
                    })
                })
            }
            context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(array.toString(2)) }
                ?: error("无法写入导出文件")
            Toast.makeText(context, "导出成功：${array.length()} 条", Toast.LENGTH_SHORT).show()
        }.onFailure { Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show() }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("无法读取导入文件")
            val root = org.json.JSONTokener(raw).nextValue()
            val array = when (root) {
                is org.json.JSONArray -> root
                is org.json.JSONObject -> root.optJSONArray("items") ?: root.optJSONArray("resources") ?: error("文件中没有配置列表")
                else -> error("不支持的配置文件格式")
            }
            val expectedType = if (selectedTab == "直播") "直播源" else "影视资源采集站"
            var added = 0
            var skipped = 0
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val importedType = item.optString("type").ifBlank { expectedType }
                if (if (selectedTab == "直播") importedType != "直播源" else importedType !in ResourceTypes || importedType == "直播源") { skipped++; continue }
                val importSiteArray = item.optJSONArray("collectorSites") ?: org.json.JSONArray()
                val importedCollectorSites = (0 until importSiteArray.length()).mapNotNull { index ->
                    val site = importSiteArray.optJSONObject(index) ?: return@mapNotNull null
                    val siteAddress = site.optString("address").trim()
                    if (siteAddress.isBlank()) null else CollectorSite(site.optString("name").trim(), siteAddress)
                }
                val itemAddress = item.optString("address").trim()
                    .ifBlank { importedCollectorSites.firstOrNull()?.address.orEmpty() }
                val itemName = item.optString("name").trim()
                if (itemAddress.isBlank() || itemName.isBlank()) { skipped++; continue }
                if (resources.any { it.type == importedType && it.address.trim().equals(itemAddress, true) }) { skipped++; continue }
                var id = item.optLong("id", System.currentTimeMillis() + i)
                if (id <= 0 || resources.any { it.id == id }) id = System.currentTimeMillis() + i
                val providers = item.optJSONArray("driveProviders") ?: org.json.JSONArray()
                val statuses = item.optJSONObject("driveStatuses") ?: org.json.JSONObject()
                resources.add(ManagedResource(
                    id, importedType, itemName, itemAddress, item.optString("remark"),
                    item.optString("account"), item.optString("secret"), item.optString("format"),
                    (0 until providers.length()).map { providers.optString(it) }.filter { it in DriveProviders },
                    DriveProviders.mapNotNull { provider -> statuses.optString(provider).takeIf { it.isNotBlank() }?.let { provider to it } }.toMap(),
                    item.optBoolean("enabled", true),
                    importedCollectorSites
                ))
                added++
            }
            persistResources(preferences, resources)
            Toast.makeText(context, "导入完成：新增 $added 条，跳过 $skipped 条", Toast.LENGTH_LONG).show()
        }.onFailure { Toast.makeText(context, "导入失败：${it.message}", Toast.LENGTH_LONG).show() }
    }

    LaunchedEffect(Unit) {
        if (tmdbEnabled && doubanEnabled) {
            tmdbEnabled = false
            doubanEnabled = true
            activeBase = "豆瓣"
            preferences.edit().putBoolean("tmdb_enabled", false).putBoolean("douban_enabled", true).putString("active_base", "豆瓣").apply()
        } else if (!tmdbEnabled && !doubanEnabled) {
            doubanEnabled = true
            activeBase = "豆瓣"
            preferences.edit().putBoolean("douban_enabled", true).putString("active_base", "豆瓣").apply()
        } else {
            activeBase = if (tmdbEnabled) "TMDB" else "豆瓣"
        }
    }

    fun startTmdbConfigTest(baseUrl: String, apiKey: String) {
        if (testRunning) return
        testRunning = true
        Toast.makeText(context, "TMDB 配置检测中", Toast.LENGTH_SHORT).show()
        ResourceValidationScope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    val base = baseUrl.trim().trimEnd('/').ifBlank { "https://api.ayougm.cn" }
                    val path = if (base.endsWith("/3")) "/trending/all/week" else "/3/trending/all/week"
                    val query = buildString {
                        append("?language=zh-CN")
                        if (apiKey.isNotBlank()) append("&api_key=").append(java.net.URLEncoder.encode(apiKey.trim(), "UTF-8"))
                    }
                    val connection = java.net.URL(base + path + query).openConnection() as java.net.HttpURLConnection
                    connection.connectTimeout = 10000
                    connection.readTimeout = 10000
                    connection.instanceFollowRedirects = true
                    try {
                        connection.connect()
                        if (connection.responseCode !in 200..299) false
                        else {
                            val body = connection.inputStream.bufferedReader().use { it.readText() }
                            runCatching { org.json.JSONObject(body).optJSONArray("results")?.length() ?: 0 }.getOrDefault(0) > 0
                        }
                    } finally { connection.disconnect() }
                }
            }.getOrDefault(false)
            testRunning = false
            Toast.makeText(context.applicationContext, if (ok) "TMDB 配置检测成功" else "TMDB 配置检测失败，请检查地址和 Key", Toast.LENGTH_SHORT).show()
        }
    }

    fun startLiveTest(resource: ManagedResource) {
        if (testRunning) return
        testRunning = true
        testingResourceId = resource.id
        Toast.makeText(context, "有效性测试中", Toast.LENGTH_SHORT).show()
        ResourceValidationScope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    val connection = java.net.URL(resource.address).openConnection() as java.net.HttpURLConnection
                    connection.connectTimeout = 7000
                    connection.readTimeout = 7000
                    connection.instanceFollowRedirects = true
                    try {
                        connection.connect()
                        if (connection.responseCode !in 200..299) false
                        else {
                            val body = connection.inputStream.bufferedReader().use { it.readText().take(256 * 1024) }
                            body.contains("#EXTM3U", true) ||
                                body.contains("#EXTINF", true) ||
                                body.lineSequence().any {
                                    val line = it.trim()
                                    line.startsWith("http://", true) || line.startsWith("https://", true)
                                }
                        }
                    } finally { connection.disconnect() }
                }
            }.getOrDefault(false)
            testRunning = false
            Toast.makeText(context.applicationContext, if (ok) "连接成功" else "连接失败", Toast.LENGTH_SHORT).show()
        }
    }

    fun startResourceTest(resourceId: Long, title: String) {
        if (testRunning) return
        testingResourceId = resourceId
        testRunning = true
        Toast.makeText(context, "有效性测试中", Toast.LENGTH_SHORT).show()
        ResourceValidationScope.launch {
            val report = runCatching {
                SubscriptionSourceRepository.testResource(context.applicationContext, resourceId, title)
            }.getOrElse {
                ResourceTestReport("资源站", false, false, false, it.message ?: "测试失败")
            }
            testRunning = false
            val resultText = when {
                !report.connected -> "连接失败"
                !report.searched -> "连接成功，未搜索到测试影片"
                !report.playbackLinkFound -> "连接成功，未提取到播放链接"
                else -> "连接成功，播放链接有效"
            }
            Toast.makeText(context.applicationContext, resultText, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        val raw = preferences.getString("items", "[]") ?: "[]"
        runCatching {
            val array = org.json.JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val savedType = item.optString("type")
                val savedCollectorArray = item.optJSONArray("collectorSites") ?: org.json.JSONArray()
                val savedCollectorSites = (0 until savedCollectorArray.length()).mapNotNull { index ->
                    val site = savedCollectorArray.optJSONObject(index) ?: return@mapNotNull null
                    val siteAddress = site.optString("address").trim()
                    if (siteAddress.isBlank()) null else CollectorSite(site.optString("name").trim(), siteAddress)
                }.ifEmpty {
                    if (savedType == "影视资源采集站" && item.optString("address").isNotBlank()) {
                        listOf(CollectorSite("", item.optString("address").trim()))
                    } else emptyList()
                }
                if (savedType in ResourceTypes) {
                    resources.add(
                        ManagedResource(
                            item.optLong("id"),
                            savedType,
                            item.optString("name"),
                            if (item.optString("name") == "量子资源网" || item.optString("address").contains("lzzyapi.com", true)) "https://api.ukuapi88.com/api.php/provide/vod/?ac=list" else item.optString("address"),
                            item.optString("remark"),
                            item.optString("account"),
                            item.optString("secret"),
                            item.optString("format"),
                            (item.optJSONArray("driveProviders") ?: org.json.JSONArray()).let { a -> (0 until a.length()).map { a.optString(it) }.filter { it in DriveProviders } },
                            item.optJSONObject("driveStatuses")?.let { obj -> DriveProviders.mapNotNull { p -> obj.optString(p).takeIf { it.isNotBlank() }?.let { p to it } }.toMap() } ?: emptyMap(),
                            item.optBoolean("enabled", true),
                            savedCollectorSites
                        )
                    )
                }
            }
            persistResources(preferences, resources)
        }
    }

    fun persist() = persistResources(preferences, resources)

    fun openTabDialog(tab: String) {
        selectedTab = tab
        dialogName = ""
        dialogAddress = ""
        showConfigDialog = true
    }

    LaunchedEffect(editorSheetVisible) {
        editorVisibilityState.targetState = editorSheetVisible
    }

    LaunchedEffect(
        editorVisibilityState.currentState,
        editorVisibilityState.targetState,
        editorVisibilityState.isIdle,
        pendingEditorDestination
    ) {
        if (editorVisibilityState.isIdle &&
            !editorVisibilityState.currentState &&
            !editorVisibilityState.targetState
        ) {
            val destination = pendingEditorDestination
            if (destination != null) {
                page = destination
                editorFromPicker = false
                pendingEditorDestination = null
            }
        }
    }

    fun resetEditor(resourceType: String, existing: ManagedResource? = null, fromPicker: Boolean = false) {
        pendingEditorDestination = null
        type = resourceType
        editingId = existing?.id
        name = existing?.name.orEmpty()
        address = existing?.address?.takeIf { it.isNotBlank() } ?: defaultDriveLoginUrl(resourceType).orEmpty()
        driveCredentialScope = existing?.id?.toString() ?: "draft_${System.currentTimeMillis()}"
        collectorSites = if (resourceType == "影视资源采集站") {
            existing?.collectorSites?.takeIf { it.isNotEmpty() }
                ?: listOf(CollectorSite("", existing?.address.orEmpty()))
        } else emptyList()
        account = existing?.account.orEmpty()
        secret = existing?.secret.orEmpty()
        remark = existing?.remark.orEmpty()
        editorFromPicker = fromPicker
        editorPresentation = if (fromPicker || mode == "live") "sheet" else "page"
        page = if (fromPicker) "source_picker" else "editor"
        editorSheetVisible = true
    }

    fun closeEditor(returnToPicker: Boolean = editorFromPicker) {
        if (!editorSheetVisible || pendingEditorDestination != null) return
        if (driveCredentialScope.startsWith("draft_")) {
            DriveProviders.forEach { DriveCredentialVault.deleteCookie(context, it, driveCredentialScope) }
            DriveProviders.forEach { DriveMediaFolderVault.deleteSelection(context, it, driveCredentialScope) }
        }
        pendingEditorDestination = if (returnToPicker) "source_picker" else "list"
        editorSheetVisible = false
    }

    BackHandler(
        enabled = page != "list" || showConfigDialog ||
            editorSheetVisible || editorVisibilityState.currentState || editorVisibilityState.targetState
    ) {
        when {
            showConfigDialog -> showConfigDialog = false
            editorSheetVisible -> closeEditor()
            editorVisibilityState.currentState || editorVisibilityState.targetState -> Unit
            else -> page = when (page) {
                "source_picker" -> "list"
                "editor" -> "list"
                "poster_editor" -> "list"
                "node_config" -> "nodes"
                "nodes" -> "list"
                else -> "list"
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    Box(
        Modifier.fillMaxSize()
            .background(PageBg)
            .statusBarsPadding()
    ) {
        Column(Modifier.fillMaxSize()) {
        if (page == "list" || page == "source_picker" || page == "editor") {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).then(topBarGlass).border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape).clip(CircleShape).noRippleClickable {
                            when (page) {
                                "source_picker" -> page = "list"
                                "editor" -> closeEditor()
                                else -> onBack()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = Ink, modifier = Modifier.size(21.dp)) }
                Spacer(Modifier.width(10.dp))
                Text(when (mode) { "poster" -> "数据底座"; "rules" -> "规则仓库"; "live" -> "直播仓库"; else -> "数据管理" }, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                if (mode != "poster" && (selectedTab == "订阅" || selectedTab == "直播")) {
                    Box(Modifier.size(38.dp).then(topBarGlass).clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape).noRippleClickable {
                        importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                    }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.FileUpload, contentDescription = "导入", tint = Ink, modifier = Modifier.size(21.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.size(38.dp).then(topBarGlass).clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape).noRippleClickable {
                        exportLauncher.launch(if (selectedTab == "直播") "光幕-直播源.json" else "光幕-订阅源.json")
                    }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.FileDownload, contentDescription = "导出", tint = Ink, modifier = Modifier.size(21.dp)) }
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.size(38.dp).then(topBarGlass).clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape).noRippleClickable {
                            if (mode == "rules" && selectedTab == "订阅") {
                                mediaSourceQuery = ""
                                editorFromPicker = false
                                page = "source_picker"
                            } else if (mode == "live") {
                                resetEditor("直播源")
                            } else {
                                openTabDialog(selectedTab)
                            }
                        },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Outlined.Add, contentDescription = "添加", tint = Ink, modifier = Modifier.size(21.dp)) }
                }
            }
            if (mode == "all" && (resources.isNotEmpty() || mode == "all")) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ConfigTab("订阅", Icons.Outlined.PlayCircleOutline, selectedTab == "订阅", Modifier.weight(1f)) { selectedTab = "订阅" }
                    if (mode == "all") ConfigTab("海报", Icons.Outlined.Movie, selectedTab == "海报", Modifier.weight(1f)) { selectedTab = "海报" }
                    ConfigTab("直播", Icons.Outlined.Radio, selectedTab == "直播", Modifier.weight(1f)) { selectedTab = "直播" }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(46.dp).shadow(6.dp, CircleShape).clip(CircleShape)
                        .background(CardWhite).noRippleClickable {
                            if (page == "editor") closeEditor() else page = when (page) {
                        "source_picker" -> "list"
                        "editor" -> if (editorFromPicker) "source_picker" else "list"
                        "poster_editor" -> "list"
                        "node_config" -> "nodes"
                        "nodes" -> "list"
                        else -> "list"
                    }
                        },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = Ink, modifier = Modifier.size(23.dp)) }
                Spacer(Modifier.width(12.dp))
                Text(
                    when (page) {
                        "categories" -> "规则仓库"
                        "source_picker" -> "添加媒体源"
                        "editor" -> if (editorFromPicker) "添加媒体源" else if (mode == "live") "直播仓库" else "规则仓库"
                        "list" -> if (mode == "live") "直播仓库" else "规则仓库"
                        "nodes" -> resources.firstOrNull { it.id == selectedDriveId }?.name?.plus(" · 节点列表") ?: "节点列表"
                        "node_config" -> selectedNode?.name?.plus(" · 节点配置") ?: "节点配置"
                        "poster_editor" -> "编辑${posterEditingSource}设置"
                        else -> "配置管理"
                    },
                    color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }

        // The picker is rendered only by the animated overlay below.
        // Keep the repository list as the single underlying page while the picker/editor is open.
        androidx.compose.animation.AnimatedContent(
            targetState = when (page) {
                "source_picker", "editor" -> "list"
                else -> page
            },
            transitionSpec = {
                (
                    slideInHorizontally(
                        initialOffsetX = { it / 6 },
                        animationSpec = tween(240, easing = FastOutSlowInEasing)
                    ) + fadeIn(animationSpec = tween(180))
                ).togetherWith(fadeOut(animationSpec = tween(120)))
            },
            label = "configPage"
        ) { animatedPage ->
            when (animatedPage) {
            "categories" -> { page = "list" }

            "poster_editor" -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 45.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardWhite).padding(15.dp)) {
                            Text(when (posterEditingSource) { "TMDB" -> "TMDB 数据源"; "豆瓣" -> "豆瓣周榜数据源"; else -> "短剧百科数据源" }, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(10.dp))
                            if (posterEditingSource == "短剧百科") {
                                Text("短剧页面将从这里读取网站内容。", color = Muted, fontSize = 11.sp)
                                Spacer(Modifier.height(10.dp))
                                ConfigInput("短剧网站地址", shortDramaBase, { shortDramaBase = it }, "https://duanjubaike.cn/drama/list")
                            } else if (posterEditingSource == "TMDB") {
                                Text("默认使用光幕内置 TMDB 服务；填写自定义地址后优先使用自定义服务。", color = Muted, fontSize = 11.sp)
                                Spacer(Modifier.height(10.dp))
                                ConfigInput("API / 中转地址", tmdbCustomBase, { tmdbCustomBase = it }, "例如：https://api.example.com/3")
                                Spacer(Modifier.height(9.dp))
                                ConfigInput("API Key", tmdbCustomKey, { tmdbCustomKey = it }, "填写自定义 TMDB Key")
                            } else {
                                Text("默认使用 60s 豆瓣周榜接口。若当前网络无法访问，可填写可访问的 60s API 兼容服务地址。", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
                                Spacer(Modifier.height(10.dp))
                                ConfigInput("豆瓣 API 地址（选填）", doubanCustomBase, { doubanCustomBase = it }, "默认：https://60s.viki.moe")
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("取消", Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(CardWhite).noRippleClickable { page = "list" }.padding(vertical = 13.dp), color = Muted, textAlign = TextAlign.Center)
                            Text("保存设置", Modifier.weight(1f).clip(RoundedCornerShape(13.dp)).background(AppThemeAccent.value).noRippleClickable {
                                preferences.edit().putString("tmdb_custom_base", tmdbCustomBase.trim()).putString("tmdb_custom_key", tmdbCustomKey.trim())
                                    .putString("douban_custom_base", doubanCustomBase.trim())
                                    .putString("short_drama_base", shortDramaBase.trim().ifBlank { "https://duanjubaike.cn/drama/list" }).apply()
                                page = "list"
                                if (posterEditingSource == "TMDB") startTmdbConfigTest(tmdbCustomBase, tmdbCustomKey)
                                else Toast.makeText(context, "数据底座设置已保存", Toast.LENGTH_SHORT).show()
                            }.padding(vertical = 13.dp), color = Color.White, textAlign = TextAlign.Center)
                        }
                    }
                }
            }



            "nodes" -> {
                val source = resources.firstOrNull { it.id == selectedDriveId }
                if (source == null) {
                    EmptyCollection("订阅源不存在", "该配置可能已被删除", "返回列表") { page = "list" }
                } else if (nodesLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        androidx.compose.material.CircularProgressIndicator(color = AppThemeAccent.value)
                    }
                } else if (nodesError.isNotBlank()) {
                    EmptyCollection("节点读取失败", nodesError, "重新加载") {
                        nodesLoading = true
                        nodesError = ""
                        scope.launch {
                            runCatching { SubscriptionSourceRepository.loadNodes(source.address) }
                                .onSuccess { sourceNodes = it; if (it.isEmpty()) nodesError = "订阅配置中没有 sites 节点列表" }
                                .onFailure { nodesError = it.message ?: "订阅配置读取失败" }
                            nodesLoading = false
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        item {
                            Text(
                                "共 " + sourceNodes.size + " 个节点 · 包含影视节点及网盘配置节点",
                                color = Muted, fontSize = 11.sp
                            )
                        }
                        items(sourceNodes) { node ->
                            val isDriveNode = Regex("(?i)(网盘|drive|115|baidu|百度|aliyun|阿里|quark|夸克|123pan|天翼|移动云|uc)")
                                .containsMatchIn(node.name + " " + node.api + " " + node.key + " " + node.ext)
                            fun openNodeConfig() {
                                selectedNode = node
                                page = "node_config"
                            }
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                    .background(CardWhite).border(1.dp, AppOutline, RoundedCornerShape(16.dp))
                                    .noRippleClickable { openNodeConfig() }
                                    .padding(13.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        node.name, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                    if (isDriveNode) {
                                        Text(
                                            "网盘配置节点", color = Color(0xFF7E79A5), fontSize = 9.sp,
                                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFFF0EEF7)).padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    when (node.type) { 0 -> "XML 节点"; 1 -> "JSON 节点"; 3 -> "Spider 节点"; else -> "类型 " + node.type } +
                                        " · " + (if (node.searchable) "可搜索" else "不参与搜索") +
                                        " · " + (if (node.quickSearch) "快速搜索" else "普通搜索"),
                                    color = AppThemeAccent.value, fontSize = 10.sp
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    node.api.ifBlank { "此节点没有独立 API 地址（保留在订阅配置中）" },
                                    color = Muted, fontSize = 10.sp, lineHeight = 15.sp
                                )
                                if (node.ext.isNotBlank() || node.jar.isNotBlank()) {
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        listOfNotNull(
                                            "扩展配置".takeIf { node.ext.isNotBlank() },
                                            "Spider 扩展包".takeIf { node.jar.isNotBlank() }
                                        ).joinToString(" · "),
                                        color = Muted, fontSize = 10.sp
                                    )
                                }
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    if (isDriveNode) "点击进入网盘配置 ›" else "点击进入节点配置 ›",
                                    color = AppThemeAccent.value, fontSize = 10.sp,
                                    modifier = Modifier.fillMaxWidth().noRippleClickable { openNodeConfig() }.padding(vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            "node_config" -> {
                val node = selectedNode
                if (node == null) {
                    EmptyCollection("节点不存在", "请返回节点列表重新选择", "返回节点列表") { page = "nodes" }
                } else {
                    val detectedProviders = DriveProviderDetector.detectInText(
                        node.name + " " + node.api + " " + node.key + " " + node.ext + " " + node.jar
                    )
                    val providerName = detectedProviders.firstOrNull()
                    val nodeIdentity = node.name + " " + node.api + " " + node.key + " " + node.ext + " " + node.jar
                    val isPanConfigNode = Regex("(?i)(PanConfigGuard|MyPanGuard|WexConfigGuard|csp_.*PanGuard|csp_WexConfig)").containsMatchIn(nodeIdentity)
                    val is115Node = providerName?.contains("115", true) == true ||
                        Regex("(?i)(115网盘|115drive|115\\.com)").containsMatchIn(nodeIdentity)
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        item {
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                    .background(CardWhite).border(1.dp, AppOutline, RoundedCornerShape(18.dp))
                                    .padding(15.dp)
                            ) {
                                Text(node.name, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    when {
                                        providerName != null -> "识别到网盘平台：$providerName"
                                        isPanConfigNode -> "识别到通用网盘配置节点"
                                        else -> "TVBox 节点配置"
                                    },
                                    color = AppThemeAccent.value, fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                                Text(
                                    "节点类型：${node.type} · " + (if (node.searchable) "参与影视搜索" else "不参与影视搜索"),
                                    color = Muted, fontSize = 10.sp,
                                    modifier = Modifier.padding(top = 5.dp)
                                )
                            }
                        }
                        if (isPanConfigNode && !is115Node) {
                            item {
                                Column(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                        .background(CardWhite).padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("网盘配置中心", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "该节点使用 PanConfigGuard / MyPanGuard 管理网盘配置。已识别为网盘配置节点，下面显示当前应用已接入的账号授权能力。",
                                        color = Muted, fontSize = 11.sp, lineHeight = 17.sp
                                    )
                                    Text("115：已有 OAuth 扫码与文件名搜索；当前流程仍需要开放平台 client_id", color = Muted, fontSize = 10.sp, lineHeight = 15.sp)
                                    Text("百度、阿里、夸克、123、移动、天翼、UC：尚未接入真实账号授权与个人网盘搜索，不显示为已登录", color = Muted, fontSize = 10.sp, lineHeight = 15.sp)
                                }
                            }
                            item {
                                Drive115LoginCard(
                                    context = context,
                                    preferences = drivePreferences,
                                    loggedIn = is115LoggedIn,
                                    onLoginChanged = { is115LoggedIn = it }
                                )
                            }
                            item {
                                Drive115SearchCard(context = context, loggedIn = is115LoggedIn)
                            }
                        } else if (is115Node) {
                            item {
                                Drive115LoginCard(
                                    context = context,
                                    preferences = drivePreferences,
                                    loggedIn = is115LoggedIn,
                                    onLoginChanged = { is115LoggedIn = it }
                                )
                            }
                            item {
                                Drive115SearchCard(
                                    context = context,
                                    loggedIn = is115LoggedIn
                                )
                            }
                        } else if (providerName != null) {
                            item {
                                Column(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                        .background(CardWhite).padding(14.dp)
                                ) {
                                    Text("网盘授权", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        "已识别该网盘配置节点。目前应用尚未接入此平台的官方扫码授权，暂不显示伪造二维码。节点原始扩展配置保留在下方，可用于核对 TVBox 节点参数。",
                                        color = Muted, fontSize = 11.sp, lineHeight = 17.sp
                                    )
                                }
                            }
                        }
                        item {
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                    .background(CardWhite).padding(14.dp)
                            ) {
                                Text("节点地址", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(node.api.ifBlank { "未提供独立 API 地址" }, color = Muted, fontSize = 10.sp)
                                Spacer(Modifier.height(10.dp))
                                Text("节点标识", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(node.key.ifBlank { node.name }, color = Muted, fontSize = 10.sp)
                                if (node.ext.isNotBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text("扩展配置（ext）", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        runCatching { org.json.JSONObject(node.ext).toString(2) }.getOrDefault(node.ext),
                                        color = Muted, fontSize = 10.sp, lineHeight = 15.sp
                                    )
                                }
                                if (node.jar.isNotBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text("Spider 扩展包", color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Text(node.jar, color = Muted, fontSize = 10.sp, lineHeight = 15.sp)
                                }
                            }
                        }
                    }
                }
            }

            "list" -> {
                if (selectedTab == "海报") {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 38.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Text("正剧底座", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 2.dp, bottom = 2.dp))
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PosterSourceCard(
                                    title = "TMDB", description = "全球影视数据", domain = "themoviedb.org",
                                    enabled = activeBase == "TMDB", modifier = Modifier.weight(1f),
                                    onToggle = {
                                        activeBase = "TMDB"
                                        preferences.edit().putString("active_base", "TMDB").apply()
                                        tmdbEnabled = true; doubanEnabled = false
                                        preferences.edit().putBoolean("tmdb_enabled", true).putBoolean("douban_enabled", false).apply()
                                        clearHomeWeeklyCache(context)
                                    },
                                    onEdit = { posterEditingSource = "TMDB"; page = "poster_editor" }
                                )
                                PosterSourceCard(
                                    title = "豆瓣", description = "中文影视榜单", domain = "douban.com",
                                    enabled = activeBase == "豆瓣", modifier = Modifier.weight(1f),
                                    onToggle = {
                                        activeBase = "豆瓣"
                                        preferences.edit().putString("active_base", "豆瓣").apply()
                                        doubanEnabled = true; tmdbEnabled = false
                                        preferences.edit().putBoolean("douban_enabled", true).putBoolean("tmdb_enabled", false).apply()
                                        clearHomeWeeklyCache(context)
                                    },
                                    onEdit = { }
                                )
                            }
                        }
                        item {
                            Text("短剧底座", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 2.dp, top = 5.dp, bottom = 2.dp))
                        }
                        item {
                            Row(Modifier.fillMaxWidth()) {
                                PosterSourceCard(
                                    title = "短剧百科", description = "短剧作品与分类", domain = "duanjubaike.cn",
                                    enabled = shortDramaActiveBase == "短剧百科", modifier = Modifier.weight(1f),
                                    onToggle = {
                                        shortDramaActiveBase = "短剧百科"
                                        preferences.edit().putString("short_drama_active_base", "短剧百科").putString("short_drama_base", "https://duanjubaike.cn/drama/list").apply()
                                    },
                                    onEdit = { }
                                )
                                Spacer(Modifier.weight(1f))
                            }
                        }
                        item {
                            if (activeBase == "TMDB") Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(CardWhite)
                                    .border(1.dp, AppOutline, RoundedCornerShape(17.dp))
                                    .noRippleClickable { posterEditingSource = "TMDB"; page = "poster_editor" }
                                    .padding(horizontal = 15.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(38.dp).clip(CircleShape).background(AccentContainer), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, tint = AppThemeAccent.value, modifier = Modifier.size(21.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(activeBase + " 配置", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text("›", color = Muted, fontSize = 24.sp, fontWeight = FontWeight.Light)
                            }
                        }
                    }
                } else {
                val baseResources by remember(selectedTab) {
                    derivedStateOf {
                        when (selectedTab) {
                            "订阅" -> resources.filter { it.type != "直播源" }
                            "直播" -> resources.filter { it.type == "直播源" }
                            else -> emptyList()
                        }
                    }
                }
                val searchableRepository = mode == "rules" || mode == "live"
                val filteredResources by remember(mode, mediaSourceQuery, selectedTab) {
                    derivedStateOf {
                        if (searchableRepository && mediaSourceQuery.isNotBlank()) {
                            val query = mediaSourceQuery.trim()
                            baseResources.filter {
                                it.name.contains(query, true) ||
                                    it.type.contains(query, true) ||
                                    it.address.contains(query, true)
                            }
                        } else baseResources
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    Column(Modifier.fillMaxSize()) {
                        if (searchableRepository) {
                            val searchShape = RoundedCornerShape(50)
                            val searchGlass = Modifier.background(FieldSurface)
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                                    .height(46.dp)
                                    .then(searchGlass)
                                    .border(1.dp, Color.White.copy(alpha = 0.58f), searchShape)
                                    .clip(searchShape)
                                    .padding(horizontal = 15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.Search,
                                    contentDescription = "搜索媒体源",
                                    tint = Muted,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                BasicTextField(
                                    value = mediaSourceQuery,
                                    onValueChange = { mediaSourceQuery = it },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    textStyle = TextStyle(color = Ink, fontSize = 13.sp),
                                    decorationBox = { inner ->
                                        Box {
                                            if (mediaSourceQuery.isEmpty()) {
                                                Text("查找名称", color = Muted, fontSize = 12.sp)
                                            }
                                            inner()
                                        }
                                    }
                                )
                                if (mediaSourceQuery.isNotEmpty()) {
                                    Text(
                                        "×",
                                        color = Muted,
                                        fontSize = 20.sp,
                                        modifier = Modifier.noRippleClickable { mediaSourceQuery = "" }
                                            .padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                        if (baseResources.isEmpty()) {
                            RepositoryEmptyState(
                                modifier = Modifier.weight(1f),
                                onAdd = {
                                    if (mode == "rules") {
                                        mediaSourceQuery = ""
                                        editorFromPicker = false
                                        page = "source_picker"
                                    } else {
                                        resetEditor("直播源")
                                    }
                                }
                            )
                        } else if (filteredResources.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text("没有找到匹配的媒体源", color = Muted, fontSize = 12.sp)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 112.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                items(filteredResources, key = { it.id }) { item ->
                                    val selectionMode = (mode == "rules" || mode == "live") && showBulkActions
                                    SwipeRevealResourceCard(
                                        item = item,
                                        selectionMode = selectionMode,
                                        selected = item.id in selectedResourceIds,
                                        onCheckedChange = { checked ->
                                            selectedResourceIds = if (checked) {
                                                selectedResourceIds + item.id
                                            } else {
                                                selectedResourceIds - item.id
                                            }
                                        },
                                        onToggle = {
                                            val enabled = !item.enabled
                                            val index = resources.indexOfFirst { it.id == item.id }
                                            if (index >= 0) resources[index] = resources[index].copy(enabled = enabled)
                                            persist()
                                        },
                                        onEdit = { resetEditor(item.type, item) },
                                        onDelete = { pendingDeleteResource = item }
                                    )
                                }
                                item {
                                    Text(
                                        if (mediaSourceQuery.isBlank() || mode != "rules") "已加载完全部源" else "已显示全部命中",
                                        color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (searchableRepository && filteredResources.isNotEmpty()) {
                        val floatingGlass = if (backdrop != null) Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { CircleShape },
                            effects = { vibrancy(); blur(8.dp.toPx()); lens(10.dp.toPx(), 12.dp.toPx()) },
                            highlight = { Highlight.Default.copy(alpha = 0.62f) },
                            shadow = { Shadow(alpha = 0.16f) },
                            innerShadow = { InnerShadow(radius = 5.dp, alpha = 0.10f) },
                            onDrawSurface = { drawRect(AppThemeAccent.value.copy(alpha = 0.34f)) }
                        ) else Modifier.background(AppThemeAccent.value)
                        Column(
                            Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 18.dp),
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (showBulkActions) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    GlassResourceAction(backdrop, "删除", Icons.Outlined.DeleteOutline, destructive = true) {
                                        val count = selectedResourceIds.size
                                        if (count > 0) {
                                            resources.removeAll { it.id in selectedResourceIds }
                                            persist()
                                            selectedResourceIds = emptySet()
                                            showBulkActions = false
                                            Toast.makeText(context, "已删除 $count 项", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "请先勾选媒体源", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    GlassResourceAction(backdrop, "反选", null) {
                                        selectedResourceIds = filteredResources
                                            .filterNot { it.id in selectedResourceIds }
                                            .map { it.id }.toSet()
                                    }
                                    GlassResourceAction(backdrop, "全选", null) {
                                        selectedResourceIds = filteredResources.map { it.id }.toSet()
                                    }
                                }
                            }
                            Box(
                                Modifier.size(54.dp)
                                    .shadow(5.dp, CircleShape)
                                    .background(AppThemeAccent.value.copy(alpha = 0.38f), CircleShape)
                                    .then(floatingGlass)
                                    .border(1.dp, Color.White.copy(alpha = 0.72f), CircleShape)
                                    .clip(CircleShape)
                                    .noRippleClickable {
                                        showBulkActions = !showBulkActions
                                        if (!showBulkActions) selectedResourceIds = emptySet()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (showBulkActions) Icons.Outlined.Close else Icons.Outlined.Add,
                                    contentDescription = if (showBulkActions) "关闭批量操作" else "批量操作",
                                    tint = Color.White,
                                    modifier = Modifier.size(25.dp)
                                )
                            }
                        }
                    }
                }
                }
            }
        }
        }
        }
    AnimatedVisibility(
        visible = page == "source_picker",
        modifier = Modifier.fillMaxSize().zIndex(8f),
        enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(300, easing = FastOutSlowInEasing)),
        exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(300, easing = FastOutLinearInEasing))
    ) {
        MediaSourcePickerPage(
            backdrop = backdrop,
            onBack = {
                if (editorSheetVisible) closeEditor()
                else if (!editorVisibilityState.currentState && !editorVisibilityState.targetState) page = "list"
            },
            onSelect = { resourceType ->
                // Initialize the form without ever switching through the full-page editor state.
                resetEditor(resourceType, fromPicker = true)
                name = resourceType
            }
        )
    }

    val editorIsBottomSheet = editorPresentation == "sheet"
    val editorIsFullPage = !editorIsBottomSheet
    val editorScrim by animateFloatAsState(
        targetValue = if (editorSheetVisible) 1f else 0f,
        animationSpec = tween(if (editorSheetVisible) 210 else 180, easing = FastOutLinearInEasing),
        label = "editorScrim"
    )
    if (editorIsBottomSheet && editorScrim > 0.01f) {
        Box(
            Modifier.fillMaxSize().zIndex(8.5f)
                .background(Color.Black.copy(alpha = (if (AppThemeDark.value) 0.62f else 0.34f) * editorScrim))
                .noRippleClickable { closeEditor() }
        )
    }
    AnimatedVisibility(
        visible = editorSheetVisible,
        modifier = Modifier.fillMaxSize().zIndex(9f),
        enter = if (editorIsBottomSheet) {
            slideInVertically(initialOffsetY = { it }, animationSpec = tween(300, easing = FastOutSlowInEasing))
        } else {
            slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(300, easing = FastOutSlowInEasing))
        },
        exit = if (editorIsBottomSheet) {
            slideOutVertically(targetOffsetY = { it }, animationSpec = tween(260, easing = FastOutLinearInEasing))
        } else {
            slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(260, easing = FastOutLinearInEasing))
        }
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(if (editorIsFullPage) PageBg else Color.Transparent),
            contentAlignment = if (editorIsFullPage) Alignment.TopStart else Alignment.BottomCenter
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .then(
                        if (editorIsFullPage) Modifier.fillMaxHeight().statusBarsPadding()
                        else Modifier.fillMaxHeight(0.68f)
                    )
                    .clip(
                        if (editorIsFullPage) RoundedCornerShape(0.dp)
                        else RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    )
                    .background(PageBg)
            ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                androidx.compose.material.IconButton(onClick = { closeEditor() }) {
                                    Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = Ink)
                                }
                                Text(
                                    text = if (editorIsFullPage) {
                                        if (editingId == null) "添加媒体源" else "编辑媒体源"
                                    } else {
                                        if (editingId == null) "添加$type" else "编辑$type"
                                    },
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Ink
                                )
                            }
                val isSimpleSource = type == "直播源"
                val isDriveSource = type in DriveProviders
                val defaultLoginUrl = defaultDriveLoginUrl(type)
                val hasCredentials = type in listOf("Emby", "Jellyfin", "Alist", "WebDAV")
                val addressLabel = when (type) {
                    "直播源" -> "直播源地址"
                    "Emby", "Jellyfin" -> "服务器地址"
                    "Alist", "WebDAV" -> "服务地址"
                    "夸克网盘", "百度网盘", "阿里云盘", "UC 网盘", "115 网盘", "天翼云盘", "迅雷网盘", "123 云盘", "光鸭云盘", "移动云盘" -> "授权/连接地址"
                    "影视资源采集站" -> "接口地址"
                    else -> "连接地址"
                }
                val addressHint = when (type) {
                    "直播源" -> "支持 M3U / TXT 直播列表地址"
                    "Emby" -> "例如：https://emby.example.com"
                    "飞牛影视" -> "填写飞牛影视服务地址"
                    "Jellyfin" -> "例如：http://192.168.1.10:8096"
                    else -> "填写资源站或采集接口地址"
                }
                val showRemark = !isSimpleSource && type != "Emby"

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 45.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp))
                                .background(CardWhite).border(1.dp, AppOutline, RoundedCornerShape(19.dp))
                                .padding(15.dp)
                        ) {
                            Text("基本信息", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(12.dp))
                            ConfigInput("名称", name, { name = it }, "填写便于识别的名称", singleLine = false)
                            Spacer(Modifier.height(10.dp))
                            if (type == "影视资源采集站") {
                                Text("采集站点", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(7.dp))
                                collectorSites.forEachIndexed { index, site ->
                                    Column(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                            .background(FieldSurface).border(1.dp, AppOutline, RoundedCornerShape(14.dp))
                                            .padding(11.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("站点 " + (index + 1), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.weight(1f))
                                            Text("删除", color = Color(0xFFD45E68), fontSize = 11.sp,
                                                modifier = Modifier.noRippleClickable {
                                                    collectorSites = collectorSites.filterIndexed { siteIndex, _ -> siteIndex != index }
                                                }.padding(horizontal = 8.dp, vertical = 5.dp))
                                        }
                                        ConfigInput(
                                            "站点名称（选填）",
                                            site.name,
                                            { value ->
                                                collectorSites = collectorSites.toMutableList().also {
                                                    it[index] = it[index].copy(name = value)
                                                }
                                            },
                                            "例如：主站 / 备用站",
                                            singleLine = false
                                        )
                                        ConfigInput(
                                            "接口地址",
                                            site.address,
                                            { value ->
                                                collectorSites = collectorSites.toMutableList().also {
                                                    it[index] = it[index].copy(address = value)
                                                }
                                            },
                                            "例如：https://example.com/api.php/provide/vod/",
                                            singleLine = false
                                        )
                                    }
                                    Spacer(Modifier.height(9.dp))
                                }
                                Text(
                                    "＋ 添加站点",
                                    color = AppThemeAccent.value,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                        .background(AccentContainer)
                                        .noRippleClickable { collectorSites = collectorSites + CollectorSite() }
                                        .padding(vertical = 11.dp)
                                )
                            } else if (!isDriveSource || defaultLoginUrl == null) {
                                ConfigInput(
                                    if (isDriveSource) "网页登录地址" else addressLabel,
                                    address, { address = it },
                                    if (isDriveSource) "填写该网盘登录网页地址" else addressHint,
                                    singleLine = false
                                )
                            }
                            if (hasCredentials) {
                                Spacer(Modifier.height(10.dp))
                                ConfigInput(
                                    if (type == "影视资源采集站") "网站账号（选填）" else "登录用户名",
                                    account, { account = it }, "填写账号", singleLine = false
                                )
                                Spacer(Modifier.height(10.dp))
                                ConfigInput(
                                    if (type == "影视资源采集站") "网站密码（选填）" else "登录密码",
                                    secret, { secret = it }, "填写密码",
                                    password = true,
                                    singleLine = true
                                )
                            }
                            if (showRemark) {
                                Spacer(Modifier.height(10.dp))
                                ConfigInput("备注（选填）", remark, { remark = it }, "填写补充说明", singleLine = false)
                            }
                        }
                    }
                    if (isDriveSource) {
                        item {
                            DriveAccountLoginCard(
                                context = context,
                                provider = type,
                                credentialScope = driveCredentialScope,
                                loginUrl = address.trim().takeIf { it.isNotBlank() } ?: defaultLoginUrl
                            )
                        }
                    }
                    if (type == "影视资源采集站") {
                        item {
                            Text(
                                "只需填写名称和站点链接。系统会自动识别 MacCMS 采集接口，并使用 JSON 搜索与播放数据。",
                                color = Muted, fontSize = 11.sp, lineHeight = 17.sp,
                                modifier = Modifier.padding(horizontal = 3.dp)
                            )
                        }
                    }
                    if (type == "直播源") {
                        item {
                            Text(
                                "添加后直播页会读取频道列表。支持常见 M3U 与 TXT 格式；实际能否播放取决于源地址和频道流是否有效。",
                                color = Muted, fontSize = 11.sp, lineHeight = 17.sp,
                                modifier = Modifier.padding(horizontal = 3.dp)
                            )
                        }
                    }
                    if (!isDriveSource) item {
                        Text(
                            "测试连接",
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(FieldSurface)
                                .noRippleClickable {
                                    val testSites = if (type == "影视资源采集站") {
                                        collectorSites.map { it.copy(name = it.name.trim(), address = it.address.trim()) }
                                            .filter { it.address.isNotBlank() }
                                    } else emptyList()
                                    val testAddress = if (type == "影视资源采集站") {
                                        testSites.firstOrNull()?.address.orEmpty()
                                    } else address.trim()
                                    if (name.isBlank() || testAddress.isBlank()) {
                                        Toast.makeText(context, "请填写名称和至少一个有效接口地址", Toast.LENGTH_SHORT).show()
                                    } else {
                                        val testItem = ManagedResource(
                                            editingId ?: System.currentTimeMillis(), type, name.trim(), testAddress,
                                            remark.trim(), account.trim(), secret.trim(),
                                            resources.firstOrNull { it.id == editingId }?.format.orEmpty(),
                                            resources.firstOrNull { it.id == editingId }?.driveProviders.orEmpty(),
                                            resources.firstOrNull { it.id == editingId }?.driveStatuses.orEmpty(),
                                            resources.firstOrNull { it.id == editingId }?.enabled ?: true,
                                            testSites
                                        )
                                        val existingIndex = resources.indexOfFirst { it.id == editingId }
                                        if (existingIndex >= 0) resources[existingIndex] = testItem else resources.add(testItem)
                                        editingId = testItem.id
                                        persist()
                                        when (type) {
                                            "影视资源采集站" -> startResourceTest(testItem.id, "流浪地球")
                                            "直播源" -> startLiveTest(testItem)
                                            else -> Toast.makeText(context, "该平台暂未接入在线测试", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }.padding(vertical = 13.dp),
                            color = AppThemeAccent.value, textAlign = TextAlign.Center, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "取消",
                                color = Muted,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(15.dp))
                                    .background(CardWhite).noRippleClickable { closeEditor() }
                                    .padding(vertical = 13.dp),
                                textAlign = TextAlign.Center,
                                fontSize = 13.sp
                            )
                            Text(
                                "保存配置",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(15.dp))
                                    .background(AppThemeAccent.value)
                                    .noRippleClickable {
                                        val savedCollectorSites = if (type == "影视资源采集站") {
                                            collectorSites.map { it.copy(name = it.name.trim(), address = it.address.trim()) }
                                                .filter { it.address.isNotBlank() }
                                        } else emptyList()
                                        val savedAddress = if (type == "影视资源采集站") {
                                            savedCollectorSites.firstOrNull()?.address.orEmpty()
                                        } else address.trim().ifBlank { defaultDriveLoginUrl(type).orEmpty() }
                                        if (name.isNotBlank() && savedAddress.isNotBlank()) {
                                            val savedResourceId = editingId ?: System.currentTimeMillis()
                                            if (driveCredentialScope.startsWith("draft_")) {
                                                DriveProviders.forEach { provider ->
                                                    DriveCredentialVault.moveCookie(
                                                        context, provider, driveCredentialScope, savedResourceId.toString()
                                                    )
                                                    DriveMediaFolderVault.moveSelection(
                                                        context, provider, driveCredentialScope, savedResourceId.toString()
                                                    )
                                                }
                                            }
                                            driveCredentialScope = savedResourceId.toString()
                                            val item = ManagedResource(
                                                savedResourceId,
                                                type,
                                                name.trim(),
                                                savedAddress,
                                                remark.trim(),
                                                account.trim(),
                                                secret.trim(),
                                                resources.firstOrNull { it.id == editingId }?.format.orEmpty(),
                                                resources.firstOrNull { it.id == editingId }?.driveProviders.orEmpty(),
                                                resources.firstOrNull { it.id == editingId }?.driveStatuses.orEmpty(),
                                                resources.firstOrNull { it.id == editingId }?.enabled ?: true,
                                                savedCollectorSites
                                            )
                                            val index = resources.indexOfFirst { it.id == editingId }
                                            if (index >= 0) resources[index] = item else resources.add(item)
                                            persist()
                                            selectedTab = if (type == "直播源") "直播" else "订阅"
                                            closeEditor(returnToPicker = false)
                                        } else {
                                            Toast.makeText(context, "请填写资源名称和至少一个有效接口地址", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    .padding(vertical = 13.dp),
                                textAlign = TextAlign.Center,
                                fontSize = 13.sp
                            )
                        }
                    }
                            }
                        }
                    }
        }
    if (showConfigDialog) {
        AlertDialog(
            onDismissRequest = { showConfigDialog = false },
            title = { Text(if (selectedTab == "直播") "添加直播源" else "添加 CMS 订阅", color = Ink, fontSize = 17.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    ConfigInput(
                        "名称", dialogName, { dialogName = it },
                        "填写名称"
                    )
                    ConfigInput(
                        if (selectedTab == "直播") "直播源地址" else "接口地址",
                        dialogAddress, { dialogAddress = it },
                        if (selectedTab == "直播") "填写 M3U / TXT 地址" else "填写资源站接口地址"
                    )
                    if (selectedTab == "直播") {
                        Text("支持常见 M3U / TXT 直播列表地址。", color = Muted, fontSize = 10.sp)
                        Text(
                            "测试连接",
                            Modifier.align(Alignment.End).clip(RoundedCornerShape(10.dp))
                                .background(FieldSurface).noRippleClickable {
                                    if (dialogName.isBlank() || dialogAddress.isBlank()) {
                                        Toast.makeText(context, "请先填写名称和地址", Toast.LENGTH_SHORT).show()
                                    } else {
                                        startLiveTest(ManagedResource(
                                            System.currentTimeMillis(), "直播源", dialogName.trim(), dialogAddress.trim(), ""
                                        ))
                                    }
                                }.padding(horizontal = 13.dp, vertical = 8.dp),
                            color = AppThemeAccent.value, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (dialogName.isNotBlank() && dialogAddress.isNotBlank()) {
                        val resourceType = if (selectedTab == "直播") "直播源" else "影视资源采集站"
                        val newResourceId = System.currentTimeMillis()
                        resources.add(
                            ManagedResource(
                                newResourceId, resourceType, dialogName.trim(),
                                dialogAddress.trim(), if (resourceType == "影视资源采集站") "CMS" else ""
                            )
                        )
                        persist()
                        showConfigDialog = false

                    }
                }) { Text("保存", color = AppThemeAccent.value, fontSize = 13.sp) }
            },
            dismissButton = {
                TextButton(onClick = { showConfigDialog = false }) {
                    Text("取消", color = Muted, fontSize = 13.sp)
                }
            },
            backgroundColor = CardWhite,
            shape = RoundedCornerShape(18.dp)
        )
    }
    pendingDeleteResource?.let { resource ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { pendingDeleteResource = null }
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(CardWhite)
                    .padding(horizontal = 20.dp, vertical = 20.dp)
            ) {
                Text(
                    "确认删除媒体源「${resource.name}」吗？\n删除后无法恢复。",
                    color = Ink,
                    fontSize = 14.sp,
                    lineHeight = 21.sp
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        Modifier.weight(1f).height(43.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFF0F1F3))
                            .noRippleClickable { pendingDeleteResource = null },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("取消", color = Color(0xFF777B83), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Box(
                        Modifier.weight(1f).height(43.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFE53935))
                            .noRippleClickable {
                                resources.remove(resource)
                                DriveProviders.forEach { provider ->
                                    DriveCredentialVault.deleteCookie(context, provider, resource.id.toString())
                                }
                                persist()
                                pendingDeleteResource = null
                                Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("删除", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

    }

}


// Hoisted out of the composable: rebuilt on every recomposition before.
private val MediaSourceGroups: List<Triple<String, String, List<String>>> = listOf(
    Triple("媒体服务器", "连接你的影视媒体库", listOf("Emby", "Jellyfin")),
    Triple("文件服务", "聚合存储与 WebDAV", listOf("Alist", "WebDAV")),
    Triple("网盘", "添加账号，浏览云端文件", listOf("夸克网盘", "百度网盘", "阿里云盘", "UC 网盘", "115 网盘", "天翼云盘", "迅雷网盘", "123 云盘", "光鸭云盘", "移动云盘")),
    Triple("影视采集", "一个资源配置内管理多个站点", listOf("影视资源采集站"))
)

@Composable
private fun MediaSourcePickerPage(
    backdrop: Backdrop?,
    onBack: () -> Unit,
    onSelect: (String) -> Unit
) {
    val configuration = LocalConfiguration.current
    val scale = (configuration.screenWidthDp / 428f).coerceIn(0.82f, 1f)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 12 }
    }
    val headerSurface = if (scrolled && backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { androidx.compose.ui.graphics.RectangleShape },
            effects = { vibrancy(); blur(26.dp.toPx()) },
            highlight = { Highlight.Default.copy(alpha = 0f) },
            shadow = { Shadow(alpha = 0f) },
            onDrawSurface = { drawRect(PageBg) }
        )
    } else {
        Modifier.background(if (scrolled) PageBg.copy(alpha = 0.94f) else PageBg)
    }

    Column(Modifier.fillMaxSize().background(PageBg).statusBarsPadding()) {
        Box(
            Modifier.fillMaxWidth().then(headerSurface)
                .padding(start = 19.dp * scale, end = 19.dp * scale, top = 9.dp * scale, bottom = 10.dp * scale)
        ) {
            Row(Modifier.fillMaxWidth().height(46.dp * scale), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(46.dp * scale)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (scrolled) 0.72f else 0.50f))
                        .border(1.dp, Color.White.copy(alpha = 0.95f), CircleShape)
                        .noRippleClickable(onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.ArrowBack, contentDescription = "返回", tint = Ink, modifier = Modifier.size(23.dp * scale))
                }
                Spacer(Modifier.width(10.dp * scale))
                Text(
                    "添加媒体源",
                    color = Ink,
                    fontSize = 23.sp * scale,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 19.dp * scale,
                end = 19.dp * scale,
                top = 3.dp * scale,
                bottom = 42.dp * scale
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            item {
                Text(
                    "选择平台，填写连接信息",
                    color = Ink.copy(alpha = 0.78f),
                    fontSize = 13.5.sp * scale,
                    letterSpacing = 0.3.sp,
                    modifier = Modifier.padding(top = 2.dp * scale, bottom = 26.dp * scale)
                )
            }
            items(MediaSourceGroups) { group ->
                Column(Modifier.padding(bottom = 26.dp * scale)) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp * scale)
                    ) {
                        Text(group.first, color = Ink, fontSize = 17.5.sp * scale, fontWeight = FontWeight.Bold)
                        Text(group.second, color = Muted, fontSize = 13.5.sp * scale)
                    }
                    Spacer(Modifier.height(21.dp * scale))
                    group.third.chunked(2).forEach { pair ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 19.dp * scale),
                            horizontalArrangement = Arrangement.spacedBy(12.dp * scale)
                        ) {
                            pair.forEach { resourceType ->
                                Row(
                                    Modifier.weight(1f)
                                        .height(108.dp * scale)
                                        .clip(RoundedCornerShape(18.dp * scale))
                                        .background(CardWhite)
                                        .noRippleClickable { onSelect(resourceType) }
                                        .padding(horizontal = 15.dp * scale),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    MediaSourceLogo(resourceType, 43.dp * scale)
                                    Spacer(Modifier.width(15.dp * scale))
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp * scale)
                                    ) {
                                        Text(
                                            when (resourceType) {
                                                "Emby" -> "Emby 服务器"
                                                "Jellyfin" -> "Jellyfin 服务器"
                                                "Alist" -> "Alist 挂载"
                                                else -> resourceType
                                            },
                                            color = Color(0xFF17191D),
                                            fontSize = 16.2.sp * scale,
                                            fontWeight = FontWeight.Normal,
                                            lineHeight = 21.sp * scale,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "添加连接",
                                            color = Color(0xFF8A8F98),
                                            fontSize = 12.5.sp * scale,
                                            lineHeight = 15.sp * scale
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RepositoryEmptyState(modifier: Modifier = Modifier, onAdd: () -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(82.dp).clip(CircleShape).background(AccentContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Storage, contentDescription = null, tint = AppThemeAccent.value, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("还没有任何源", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(7.dp))
        Text("添加媒体源即可观看", color = Muted, fontSize = 12.sp)
        Spacer(Modifier.height(20.dp))
        Box(Modifier.clip(CircleShape).background(AppThemeAccent.value).noRippleClickable(onAdd).padding(horizontal = 25.dp, vertical = 11.dp)) {
            Text("添加媒体源", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun encryptWebDavPassword(context: android.content.Context, value: String): String {
    if (value.isEmpty()) return ""
    return runCatching {
        val alias = "guangmu_webdav_password"
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(alias)) {
            val generator = javax.crypto.KeyGenerator.getInstance(
                android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
            )
            generator.init(
                android.security.keystore.KeyGenParameterSpec.Builder(
                    alias,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true).build()
            )
            generator.generateKey()
        }
        val key = (store.getKey(alias, null) as java.security.Key)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        android.util.Base64.encodeToString(cipher.iv + encrypted, android.util.Base64.NO_WRAP)
    }.getOrDefault("")
}

private fun decryptWebDavPassword(context: android.content.Context): String {
    val prefs = context.getSharedPreferences("guangmu_webdav", android.content.Context.MODE_PRIVATE)
    val encoded = prefs.getString("password_enc", "").orEmpty()
    if (encoded.isBlank()) return prefs.getString("password", "").orEmpty()
    return runCatching {
        val all = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
        val iv = all.copyOfRange(0, 12)
        val payload = all.copyOfRange(12, all.size)
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = store.getKey("guangmu_webdav_password", null) as java.security.Key
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, iv))
        String(cipher.doFinal(payload), Charsets.UTF_8)
    }.getOrDefault("")
}

@Composable
private fun WebDavSyncScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("guangmu_webdav", android.content.Context.MODE_PRIVATE) }
    var server by remember { mutableStateOf(prefs.getString("server", "").orEmpty()) }
    var username by remember { mutableStateOf(prefs.getString("username", "").orEmpty()) }
    var password by remember(context) { mutableStateOf(decryptWebDavPassword(context)) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("同步收藏、订阅、直播及 TMDB / 豆瓣数据底座配置") }
    val scope = rememberCoroutineScope()

    fun sync(upload: Boolean) {
        if (busy) return
        if (server.isBlank() || username.isBlank() || password.isBlank()) {
            Toast.makeText(context, "请先填写 WebDAV 地址、账号和密码", Toast.LENGTH_SHORT).show()
            return
        }
        val base = server.trim().trimEnd('/')
        if (!base.startsWith("https://") && !base.startsWith("http://")) {
            Toast.makeText(context, "服务器地址需以 http:// 或 https:// 开头", Toast.LENGTH_SHORT).show()
            return
        }
        busy = true
        status = if (upload) "正在上传同步数据…" else "正在从坚果云恢复数据…"
        prefs.edit().putString("server", base).putString("username", username.trim())
            .putString("password_enc", encryptWebDavPassword(context, password)).remove("password").apply()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val contextPrefs = context.getSharedPreferences("media_library", android.content.Context.MODE_PRIVATE)
                    val resourcePrefs = context.getSharedPreferences("guangmu_resource_configs", android.content.Context.MODE_PRIVATE)
                    val snapshot = org.json.JSONObject().put("version", 1).put("updatedAt", System.currentTimeMillis())
                    val favorites = org.json.JSONObject()
                    contextPrefs.all.filterKeys { it.startsWith("favorite_") }.forEach { (k, v) ->
                        favorites.put(k, v)
                    }
                    snapshot.put("favorites", favorites)
                    val bookmarksPrefs = context.getSharedPreferences("media_detail_bookmarks", android.content.Context.MODE_PRIVATE)
                    val bookmarks = org.json.JSONObject()
                    bookmarksPrefs.all.forEach { (k, v) -> bookmarks.put(k, v) }
                    snapshot.put("bookmarks", bookmarks)
                    val resources = org.json.JSONObject()
                    resourcePrefs.all.filterKeys {
                        it == "items" || it == "tmdb_enabled" || it == "douban_enabled" ||
                            it == "tmdb_custom_base" || it == "tmdb_custom_key" || it == "douban_custom_base" ||
                            it == "short_drama_base" || it == "active_base"
                    }.forEach { (k, v) -> resources.put(k, v) }
                    snapshot.put("resources", resources)
                    val endpoint = if (base.endsWith("/guangmu-sync.json")) base else "$base/guangmu-sync.json"
                    val auth = "Basic " + android.util.Base64.encodeToString(
                        "${username.trim()}:$password".toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP
                    )
                    val connection = java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection
                    connection.connectTimeout = 15000
                    connection.readTimeout = 20000
                    connection.setRequestProperty("Authorization", auth)
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    try {
                        if (upload) {
                            connection.requestMethod = "PUT"
                            connection.doOutput = true
                            connection.outputStream.use { it.write(snapshot.toString().toByteArray(Charsets.UTF_8)) }
                            if (connection.responseCode !in 200..299) error("上传失败（HTTP ${connection.responseCode}）")
                            "上传成功"
                        } else {
                            connection.requestMethod = "GET"
                            if (connection.responseCode !in 200..299) error("读取失败（HTTP ${connection.responseCode}）")
                            val remote = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                            val data = org.json.JSONObject(remote)
                            if (data.optInt("version") != 1) error("云端数据版本不兼容")
                            val fav = data.optJSONObject("favorites") ?: org.json.JSONObject()
                            val favEditor = contextPrefs.edit()
                            contextPrefs.all.keys.filter { it.startsWith("favorite_") }.forEach { favEditor.remove(it) }
                            val favKeys = fav.keys()
                            while (favKeys.hasNext()) {
                                val key = favKeys.next()
                                when (val value = fav.get(key)) {
                                    is Boolean -> favEditor.putBoolean(key, value)
                                    is Int -> favEditor.putInt(key, value)
                                    is Long -> favEditor.putLong(key, value)
                                    is Float -> favEditor.putFloat(key, value)
                                    else -> favEditor.putString(key, value.toString())
                                }
                            }
                            favEditor.apply()
                            val bookmarkPrefs = context.getSharedPreferences("media_detail_bookmarks", android.content.Context.MODE_PRIVATE)
                            val bookmarkEditor = bookmarkPrefs.edit()
                            bookmarkPrefs.all.keys.forEach { bookmarkEditor.remove(it) }
                            val bookmarkData = data.optJSONObject("bookmarks") ?: org.json.JSONObject()
                            val bookmarkKeys = bookmarkData.keys()
                            while (bookmarkKeys.hasNext()) {
                                val key = bookmarkKeys.next()
                                when (val value = bookmarkData.get(key)) {
                                    is Boolean -> bookmarkEditor.putBoolean(key, value)
                                    is Int -> bookmarkEditor.putInt(key, value)
                                    is Long -> bookmarkEditor.putLong(key, value)
                                    is Float -> bookmarkEditor.putFloat(key, value)
                                    else -> bookmarkEditor.putString(key, value.toString())
                                }
                            }
                            bookmarkEditor.apply()
                            val cfg = data.optJSONObject("resources") ?: org.json.JSONObject()
                            val editor = resourcePrefs.edit()
                            cfg.keys().forEach { key ->
                                when (val value = cfg.get(key)) {
                                    is Boolean -> editor.putBoolean(key, value)
                                    is Int -> editor.putInt(key, value)
                                    is Long -> editor.putLong(key, value)
                                    else -> editor.putString(key, value.toString())
                                }
                            }
                            editor.apply()
                            "恢复成功，重新进入规则仓库即可刷新配置"
                        }
                    } finally { connection.disconnect() }
                }.getOrElse { "同步失败：${it.message ?: "网络错误"}" }
            }
            status = result
            busy = false
            Toast.makeText(context, result, Toast.LENGTH_LONG).show()
        }
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardWhite).padding(16.dp)) {
                Text("坚果云 WebDAV", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(14.dp))
                ConfigInput("服务器地址", server, { server = it }, "https://dav.jianguoyun.com/dav/")
                Spacer(Modifier.height(11.dp))
                ConfigInput("账号", username, { username = it }, "坚果云登录邮箱")
                Spacer(Modifier.height(11.dp))
                ConfigInput("密码 / 应用密码", password, { password = it }, "填写坚果云第三方应用密码", password = true)
                Spacer(Modifier.height(9.dp))
                Text("建议在坚果云安全选项中生成第三方应用密码，不要填写网页登录密码。", color = Muted, fontSize = 10.sp, lineHeight = 15.sp)
            }
        }
        item {
            Text(status, color = Muted, fontSize = 11.sp, lineHeight = 17.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp))
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (busy) "处理中…" else "上传同步", Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                    .background(if (busy) Color(0xFFB7C5D8) else AppThemeAccent.value)
                    .noRippleClickable { sync(true) }.padding(vertical = 14.dp), color = Color.White,
                    textAlign = TextAlign.Center, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(if (busy) "处理中…" else "从云端恢复", Modifier.weight(1f).clip(RoundedCornerShape(13.dp))
                    .background(if (busy) Color(0xFFB7C5D8) else FieldSurface)
                    .noRippleClickable { sync(false) }.padding(vertical = 14.dp), color = if (busy) Color.White else Ink,
                    textAlign = TextAlign.Center, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PlayerParameterSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("guangmu_player_settings", android.content.Context.MODE_PRIVATE) }
    var holdSpeed by remember { mutableFloatStateOf(prefs.getFloat("long_press_speed", 2f)) }
    var resizeMode by remember { mutableIntStateOf(prefs.getInt("resize_mode", 0)) }
    val speeds = listOf(1.5f, 2f, 2.5f, 3f, 4f)
    val sizes = listOf(0 to "默认尺寸", 1 to "拉伸", 2 to "裁剪填充")
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardWhite).padding(16.dp)) {
                Text("长按倍速", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("播放时长按画面，临时使用所选倍速；松开后恢复正常速度。", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp, bottom = 13.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    speeds.forEach { value ->
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                            .background(if (holdSpeed == value) AppThemeAccent.value else FieldSurface)
                            .noRippleClickable { holdSpeed = value; prefs.edit().putFloat("long_press_speed", value).apply() }
                            .padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text("${value}x", color = if (holdSpeed == value) Color.White else Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardWhite).padding(16.dp)) {
                Text("默认画面尺寸", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("选择播放器打开时默认使用的画面适配方式。", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp, bottom = 13.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sizes.forEach { (value, label) ->
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                            .background(if (resizeMode == value) AppThemeAccent.value else FieldSurface)
                            .noRippleClickable { resizeMode = value; prefs.edit().putInt("resize_mode", value).apply() }
                            .padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (resizeMode == value) Color.White else Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val prefs = remember(context) { context.getSharedPreferences("guangmu_appearance", android.content.Context.MODE_PRIVATE) }
    var theme by remember { mutableStateOf(prefs.getString("theme_mode", "system") ?: "system") }
    var accent by remember { mutableStateOf(prefs.getString("theme_accent", "347FD1") ?: "347FD1") }
    val systemNight = (configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    LaunchedEffect(context, configuration.uiMode) {
        theme = prefs.getString("theme_mode", "system") ?: "system"
        accent = prefs.getString("theme_accent", "347FD1") ?: "347FD1"
        AppThemeAccent.value = runCatching {
            Color(android.graphics.Color.parseColor("#$accent"))
        }.getOrDefault(AppThemeAccent.value)
    }
    LaunchedEffect(theme, systemNight) {
        val dark = when (theme) {
            "dark" -> true
            "light" -> false
            else -> systemNight
        }
        AppThemeDark.value = dark
        AppThemeProgress.value = if (dark) 1f else 0f
    }

    val colors = listOf("347FD1" to "蓝色", "7956C8" to "紫色", "299B78" to "绿色", "E18A35" to "橙色", "D95765" to "红色", "269BA8" to "青色", "5B7CFA" to "靛蓝", "A66DD4" to "薰衣草", "8A9B42" to "橄榄", "D47745" to "陶土")
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardWhite).padding(16.dp)) {
                Text("主题模式", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("light" to "浅色", "dark" to "深色", "system" to "跟随系统").forEach { (value, label) ->
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .background(if (theme == value) AppThemeAccent.value.copy(alpha = 0.16f) else FieldSurface)
                                .noRippleClickable {
                                    theme = value
                                    prefs.edit().putString("theme_mode", value).apply()
                                    val dark = when (value) {
                                        "dark" -> true
                                        "light" -> false
                                        else -> systemNight
                                    }
                                    AppThemeDark.value = dark
                                    AppThemeProgress.value = if (dark) 1f else 0f
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (theme == value) AppThemeAccent.value else Ink,
                                fontSize = 12.sp,
                                fontWeight = if (theme == value) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardWhite).padding(16.dp)) {
                Text("主题色设置", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(13.dp))
                colors.chunked(5).forEach { rowColors ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowColors.forEach { (hex, label) ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f).noRippleClickable {
                                    accent = hex
                                    prefs.edit().putString("theme_accent", hex).apply()
                                    AppThemeAccent.value = Color(android.graphics.Color.parseColor("#$hex"))
                                }
                            ) {
                                Box(
                                    Modifier.size(38.dp).clip(RoundedCornerShape(11.dp))
                                        .background(Color(android.graphics.Color.parseColor("#$hex")))
                                        .border(if (accent == hex) 3.dp else 0.dp, if (accent == hex) Ink else Color.Transparent, RoundedCornerShape(11.dp))
                                )
                                Spacer(Modifier.height(5.dp))
                                Text(label, color = Muted, fontSize = 9.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
private object PosterSourceFaviconCache {
    private val memory = object : android.util.LruCache<String, android.graphics.Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap): Int = value.byteCount
    }

    @Synchronized fun get(domain: String): android.graphics.Bitmap? = memory.get(domain)
    @Synchronized fun put(domain: String, bitmap: android.graphics.Bitmap) {
        memory.put(domain, bitmap)
    }
}

@Composable
private fun WebsiteFavicon(domain: String) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(PosterSourceFaviconCache.get(domain), domain) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            val safeName = domain.replace(Regex("[^A-Za-z0-9.-]"), "_")
            val cacheFile = File(File(context.cacheDir, "poster_source_icons"), "$safeName.png")
            val diskCached = if (cacheFile.isFile) {
                runCatching { BitmapFactory.decodeFile(cacheFile.absolutePath) }.getOrNull()
            } else null
            val loaded = diskCached ?: runCatching {
                val connection = java.net.URL("https://www.google.com/s2/favicons?domain=$domain&sz=128")
                    .openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                try {
                    connection.inputStream.use { BitmapFactory.decodeStream(it) }
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
            if (loaded != null) {
                PosterSourceFaviconCache.put(domain, loaded)
                if (diskCached == null) runCatching {
                    cacheFile.parentFile?.mkdirs()
                    FileOutputStream(cacheFile).use {
                        loaded.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
            }
            loaded
        }
    }
    if (bitmap != null) {
        Image(bitmap!!.asImageBitmap(), contentDescription = "$domain 网站图标", modifier = Modifier.size(42.dp))
    } else {
        Icon(Icons.Outlined.Language, contentDescription = null, tint = AppThemeAccent.value, modifier = Modifier.size(34.dp))
    }
}

@Composable
private fun PosterSourceCard(
    title: String,
    description: String,
    domain: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
    onEdit: () -> Unit
) {
    Column(modifier.aspectRatio(0.94f).clip(RoundedCornerShape(19.dp)).background(CardWhite)
        .border(if (enabled) 1.5.dp else 1.dp, if (enabled) AppThemeAccent.value else AppOutline, RoundedCornerShape(19.dp))
        .noRippleClickable(onToggle).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(15.dp))
            .background(if (enabled) AccentContainer else FieldSurface), contentAlignment = Alignment.Center) {
            WebsiteFavicon(domain)
        }
        Spacer(Modifier.height(9.dp))
        Text(title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(description, color = Muted, fontSize = 10.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(if (enabled) "当前使用" else "点击切换", color = if (enabled) AppThemeAccent.value else Muted, fontSize = 10.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CircularResourceCheck(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Box(
        Modifier.size(23.dp)
            .clip(CircleShape)
            .background(if (checked) AppThemeAccent.value else Color.Transparent)
            .border(1.4.dp, if (checked) AppThemeAccent.value else Muted.copy(alpha = 0.75f), CircleShape)
            .noRippleClickable { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center
    ) {
        if (checked) Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun GlassResourceAction(
    backdrop: Backdrop?,
    title: String,
    icon: ImageVector?,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val shape = CircleShape
    val glass = if (backdrop != null) Modifier.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = { vibrancy(); blur(7.dp.toPx()); lens(8.dp.toPx(), 10.dp.toPx()) },
        highlight = { Highlight.Default.copy(alpha = 0.58f) },
        shadow = { Shadow(alpha = 0.12f) },
        innerShadow = { InnerShadow(radius = 4.dp, alpha = 0.08f) },
        onDrawSurface = { drawRect(Color.White.copy(alpha = 0.20f)) }
    ) else Modifier.background(CardWhite)
    Row(
        Modifier.noRippleClickable(onClick).padding(start = 10.dp, end = 2.dp, top = 1.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Text(title, color = if (destructive) Color(0xFFE16B73) else Ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Box(
            Modifier.size(39.dp).then(glass)
                .border(1.dp, Color.White.copy(alpha = 0.66f), shape)
                .clip(shape),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = title,
                    tint = if (destructive) Color(0xFFE16B73) else AppThemeAccent.value,
                    modifier = Modifier.size(18.dp))
            } else {
                Text(if (title == "反选") "⇄" else "✓",
                    color = AppThemeAccent.value, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SourceToggle(enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.width(37.dp).height(21.dp).clip(RoundedCornerShape(50))
            .background(if (enabled) AppThemeAccent.value else AppOutline)
            .noRippleClickable(onClick).padding(3.dp),
        contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart
    ) { Box(Modifier.size(15.dp).background(Color.White, CircleShape)) }
}

@Composable
private fun ConfigInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
    password: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        androidx.compose.material.TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(
                    1.dp,
                    if (isFocused) AppThemeAccent.value else AppOutline,
                    RoundedCornerShape(12.dp)
                ),
            interactionSource = interactionSource,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 2,
            maxLines = if (singleLine) 1 else 5,
            placeholder = { Text(placeholder, color = Muted, fontSize = 11.sp) },
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            colors = androidx.compose.material.TextFieldDefaults.textFieldColors(
                backgroundColor = FieldSurface,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = AppThemeAccent.value
            )
        )
    }
}

private fun persistResources(
    preferences: android.content.SharedPreferences,
    resources: List<ManagedResource>
) {
    val array = org.json.JSONArray()
    resources.forEach { item ->
        array.put(
            org.json.JSONObject().apply {
                put("id", item.id)
                put("type", item.type)
                put("name", item.name)
                put("address", item.address)
                put("remark", item.remark)
                put("account", item.account)
                put("secret", item.secret)
                put("format", item.format)
                put("driveProviders", org.json.JSONArray(item.driveProviders))
                put("driveStatuses", org.json.JSONObject().apply {
                    item.driveStatuses.forEach { (provider, status) -> put(provider, status) }
                })
                put("enabled", item.enabled)
                put("collectorSites", org.json.JSONArray().apply {
                    item.collectorSites.forEach { site ->
                        put(org.json.JSONObject().put("name", site.name).put("address", site.address))
                    }
                })
            }
        )
    }
    preferences.edit().putString("items", array.toString()).apply()
}
