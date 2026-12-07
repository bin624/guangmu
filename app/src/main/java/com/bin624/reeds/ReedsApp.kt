package com.bin624.reeds

import android.app.Activity
import android.content.res.Configuration
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import com.bin624.reeds.ui.components.LiquidGlassBottomBar
import com.bin624.reeds.ui.detail.MediaDetailScreen
import com.bin624.reeds.ui.detail.MediaDetailTarget
import com.bin624.reeds.ui.home.HomeScreen
import com.bin624.reeds.ui.live.LiveScreen
import com.bin624.reeds.ui.profile.ProfileScreen
import com.bin624.reeds.ui.profile.ProfileDestination
import com.bin624.reeds.ui.profile.ProfileDestinationScreen
import com.bin624.reeds.ui.search.SearchScreen
import com.bin624.reeds.data.source.SubscriptionMediaResult
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

// Shared neutral surface for the refreshed teal visual system.
private val PageBackground = Color(0xFFF4F6F5)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ReedsApp() {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var homeInitialReady by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchInitialQuery by remember { mutableStateOf("") }
    var liveFullscreen by remember { mutableStateOf(false) }
    var profileDestination by rememberSaveable { mutableStateOf("") }
    var detailStack by remember { mutableStateOf<List<MediaDetailTarget>>(emptyList()) }
    BackHandler(enabled = detailStack.isNotEmpty() || showSearch || profileDestination.isNotEmpty()) {
        when {
            detailStack.isNotEmpty() -> detailStack = detailStack.dropLast(1)
            showSearch -> showSearch = false
            else -> profileDestination = ""
        }
    }
    val pageBackdrop = rememberLayerBackdrop()
    val hazeState = remember { HazeState() }
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val immersiveDetailPlayer = detailStack.isNotEmpty() && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    SideEffect {
        view.context.findActivity()?.let { activity ->
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = detailStack.isEmpty() && !liveFullscreen && pagerState.currentPage != 2
            activity.window.statusBarColor =
                if (detailStack.isNotEmpty() && !immersiveDetailPlayer) android.graphics.Color.BLACK
                else android.graphics.Color.TRANSPARENT
            if (detailStack.isNotEmpty() && !immersiveDetailPlayer) {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                controller.isAppearanceLightStatusBars = false
            }
            controller.isAppearanceLightNavigationBars = detailStack.isEmpty() && !liveFullscreen && !immersiveDetailPlayer
            controller.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (liveFullscreen || immersiveDetailPlayer) {
                controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
                controller.hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            selectedTab = page.coerceIn(0, 2)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBackground)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PageBackground)
        ) {
            Column(Modifier.fillMaxSize()) {
                if (!liveFullscreen) {
                    Box(Modifier.fillMaxWidth().zIndex(1f)) {
                        AppTopBar(
                            page = pagerState.currentPage,
                            hazeState = hazeState
                        )
                    }
                }

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .layerBackdrop(pageBackdrop)
                        .hazeSource(hazeState)
                ) {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = false,
                        modifier = Modifier.fillMaxSize().clipToBounds(),
                        beyondViewportPageCount = 2,
                        pageSpacing = 0.dp,
                        key = { page -> "main-page-$page" }
                    ) { page ->
                        when (page) {
                            0 -> HomeScreen(
                                modifier = Modifier.fillMaxSize(),
                                onInitialContentReady = { homeInitialReady = true },
                                onOpenDetail = { mediaType, id, title, poster ->
                                    detailStack = detailStack + MediaDetailTarget(mediaType, id, title, poster)
                                },
                                onSearch = { title -> searchInitialQuery = title; showSearch = true }
                            )
                            1 -> LiveScreen(
                                Modifier.fillMaxSize(),
                                isActive = pagerState.currentPage == 1,
                                onFullscreenChange = { liveFullscreen = it }
                            )
                            else -> ProfileScreen(
                                modifier = Modifier.fillMaxSize(),
                                onOpenDestination = { profileDestination = it.name },
                                onOpenMedia = { target -> detailStack = detailStack + target }
                            )
                        }
                    }

                    if (pagerState.currentPage == 0 && !homeInitialReady) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(PageBackground),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                androidx.compose.material.CircularProgressIndicator(
                                    modifier = Modifier.size(34.dp),
                                    strokeWidth = 3.dp,
                                    color = Color(0xFF77717F)
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "正在加载首页内容",
                                    color = Color(0xFF85818B),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!liveFullscreen) {
        LiquidGlassBottomBar(
            backdrop = pageBackdrop,
            selectedIndex = selectedTab,
            onSelect = { page ->
                selectedTab = page.coerceIn(0, 2)
                scope.launch {
                    pagerState.animateScrollToPage(
                        page.coerceIn(0, 2),
                        animationSpec = tween(
                            durationMillis = 420,
                            easing = FastOutSlowInEasing
                        )
                    )
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 20.dp, end = 20.dp, bottom = 29.dp)
        )

        LiquidGlassSearchButton(
            backdrop = pageBackdrop,
            onClick = { searchInitialQuery = ""; showSearch = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 25.dp, bottom = 105.dp)
        )
        }

        if (profileDestination.isNotEmpty() && !liveFullscreen) {
            val destination = runCatching { ProfileDestination.valueOf(profileDestination) }.getOrDefault(ProfileDestination.SETTINGS)
            ProfileDestinationScreen(
                destination = destination,
                onBack = { profileDestination = "" },
                modifier = Modifier.fillMaxSize().zIndex(10f),
                onOpenMedia = { target -> detailStack = detailStack + target }
            )
        }


        if (showSearch && !liveFullscreen) {
            SearchScreen(
                onBack = { showSearch = false },
                onOpenDetail = { item, title, poster ->
                    detailStack = detailStack + MediaDetailTarget(
                        mediaType = "search", id = title, title = title, posterUrl = poster,
                        resourceName = item.resourceName, sourceSiteName = item.siteName,
                        sourceVodId = item.vodId, sourceMediaType = item.mediaType
                    )
                },
                initialQuery = searchInitialQuery,
                isActive = detailStack.isEmpty(),
                modifier = Modifier.fillMaxSize().zIndex(10f)
            )
        }

        if (detailStack.isNotEmpty() && !liveFullscreen) {
            MediaDetailScreen(
                target = detailStack.last(),
                onBack = { detailStack = detailStack.dropLast(1) },
                onOpenRelated = { detailStack = detailStack + it },
                modifier = Modifier.fillMaxSize().zIndex(20f)
            )
        }
    }
}

@Composable
private fun AppTopBar(
    page: Int,
    hazeState: HazeState
) {
    val title = when (page.coerceIn(0, 2)) {
        0 -> "首页"
        1 -> "直播"
        else -> "我的"
    }
    val isProfile = page == 2
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isProfile) Brush.verticalGradient(listOf(Color(0xFF25B8B7), Color(0xFF0F7478)))
                else Brush.verticalGradient(listOf(PageBackground, PageBackground))
            )
            .statusBarsPadding()
            .height(if (isProfile) 94.dp else 54.dp)
            .then(
                if (isProfile) Modifier
                else Modifier.hazeEffect(
                    state = hazeState,
                    style = HazeStyle(
                        backgroundColor = Color.Transparent,
                        tints = listOf(HazeTint(PageBackground.copy(alpha = 0.045f))),
                        blurRadius = 12.dp,
                        noiseFactor = 0.03f
                    )
                )
            ),
        contentAlignment = if (isProfile) Alignment.BottomStart else Alignment.CenterStart
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp)
                .padding(bottom = if (isProfile) 15.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(if (isProfile) 3.dp else 0.dp)
        ) {
            Text(
                title,
                color = if (isProfile) Color.White else Color(0xFF253438),
                fontSize = if (isProfile) 25.sp else 22.sp,
                fontWeight = FontWeight.Bold
            )
            if (isProfile) {
                Text("管理观影记录、下载与资源配置", color = Color.White.copy(alpha = 0.82f), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun LiquidGlassSearchButton(
    backdrop: com.kyant.backdrop.Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(52.dp)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    blur(8.dp.toPx())
                    lens(10.dp.toPx(), 12.dp.toPx())
                },
                highlight = { Highlight.Default.copy(alpha = 0.58f) },
                shadow = { Shadow(alpha = 0.14f) },
                innerShadow = { InnerShadow(radius = 5.dp, alpha = 0.08f) },
                onDrawSurface = { drawRect(Color(0xFFE7EEFF).copy(alpha = 0.24f)) }
            )
            .border(0.9.dp, Color.White.copy(alpha = 0.78f), CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(22.dp)) {
            val tint = Color(0xFF344446)
            val stroke = Stroke(
                width = 1.9.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
            drawCircle(
                tint,
                radius = size.width * 0.30f,
                center = Offset(size.width * 0.42f, size.height * 0.42f),
                style = stroke
            )
            drawLine(
                tint,
                Offset(size.width * 0.64f, size.height * 0.64f),
                Offset(size.width * 0.88f, size.height * 0.88f),
                stroke.width
            )
        }
    }
}
