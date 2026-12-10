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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import com.bin624.reeds.ui.components.LiquidGlassBottomBar
import com.bin624.reeds.ui.detail.MediaDetailScreen
import com.bin624.reeds.ui.detail.MediaDetailTarget
import com.bin624.reeds.ui.home.HomeScreen
import com.bin624.reeds.ui.live.LiveScreen
import com.bin624.reeds.ui.profile.AppThemeDark
import com.bin624.reeds.ui.profile.AppThemeProgress
import com.bin624.reeds.ui.profile.AppThemeTextColor
import com.bin624.reeds.ui.profile.AppThemeMutedColor
import com.bin624.reeds.ui.profile.AppThemeAccent
import com.bin624.reeds.ui.profile.ProfileScreen
import com.bin624.reeds.ui.profile.ProfileDestination
import com.bin624.reeds.ui.profile.ProfileDestinationScreen
import com.bin624.reeds.ui.search.SearchScreen
import com.bin624.reeds.ui.drama.ShortDramaScreen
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

private val PageBackground: Color get() = if (AppThemeDark.value) Color(0xFF101216) else Color(0xFFF4F5F8)

// One transition spec for every pushed sub-page so open/close feels identical everywhere.
private val PageEnter: EnterTransition =
    slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(300, easing = FastOutSlowInEasing))
private val PageExit: ExitTransition =
    slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(260, easing = FastOutLinearInEasing))

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun ReedsApp() {
    val pagerState = rememberPagerState(pageCount = { 4 })
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var homeInitialReady by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchInitialQuery by remember { mutableStateOf("") }
    var searchIsShortDrama by remember { mutableStateOf(false) }
    var liveFullscreen by remember { mutableStateOf(false) }
    var profileDestination by rememberSaveable { mutableStateOf("") }
    var lastProfileDestination by remember { mutableStateOf(ProfileDestination.SETTINGS) }
    var detailStack by remember { mutableStateOf<List<MediaDetailTarget>>(emptyList()) }
    var lastDetailTarget by remember { mutableStateOf<MediaDetailTarget?>(null) }
    androidx.compose.runtime.SideEffect { detailStack.lastOrNull()?.let { lastDetailTarget = it } }
    androidx.compose.runtime.SideEffect {
        if (profileDestination.isNotEmpty()) {
            runCatching { ProfileDestination.valueOf(profileDestination) }.getOrNull()?.let { lastProfileDestination = it }
        }
    }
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
    val themeProgress by animateFloatAsState(if (AppThemeDark.value) 1f else 0f, animationSpec = tween(320, easing = FastOutSlowInEasing), label = "theme-transition")
    SideEffect { AppThemeProgress.value = themeProgress }
    val immersiveDetailPlayer = detailStack.isNotEmpty() && configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    SideEffect {
        view.context.findActivity()?.let { activity ->
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !AppThemeDark.value && detailStack.isEmpty() && !liveFullscreen
            activity.window.statusBarColor =
                if (detailStack.isNotEmpty() && !immersiveDetailPlayer) android.graphics.Color.BLACK
                else android.graphics.Color.TRANSPARENT
            if (detailStack.isNotEmpty() && !immersiveDetailPlayer) {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                controller.isAppearanceLightStatusBars = false
            }
            controller.isAppearanceLightNavigationBars = !AppThemeDark.value && detailStack.isEmpty() && !liveFullscreen && !immersiveDetailPlayer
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
            selectedTab = page.coerceIn(0, 3)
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
                        beyondViewportPageCount = 1,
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
                                onSearch = { title -> searchInitialQuery = title; searchIsShortDrama = false; showSearch = true }
                            )
                            1 -> ShortDramaScreen(
                                modifier = Modifier.fillMaxSize(),
                                isActive = pagerState.currentPage == 1,
                                onSearch = { title ->
                                    searchInitialQuery = title
                                    searchIsShortDrama = true
                                    showSearch = true
                                }
                            )
                            2 -> LiveScreen(
                                Modifier.fillMaxSize(),
                                isActive = pagerState.currentPage == 2,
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
                                    color = AppThemeAccent.value
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "正在加载首页内容",
                                    color = AppThemeMutedColor,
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
                selectedTab = page.coerceIn(0, 3)
                scope.launch {
                    pagerState.animateScrollToPage(
                        page.coerceIn(0, 3),
                        animationSpec = tween(
                            durationMillis = 260,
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
            onClick = { searchInitialQuery = ""; searchIsShortDrama = false; showSearch = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 25.dp, bottom = 105.dp)
        )
        }

        AnimatedVisibility(
            visible = profileDestination.isNotEmpty() && !liveFullscreen,
            modifier = Modifier.fillMaxSize().zIndex(10f).clipToBounds(),
            enter = PageEnter,
            exit = PageExit
        ) {
            val destination = lastProfileDestination
            ProfileDestinationScreen(
                destination = destination,
                onBack = { profileDestination = "" },
                modifier = Modifier.fillMaxSize().background(PageBackground)
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {},
                onOpenMedia = { target -> detailStack = detailStack + target },
                backdrop = pageBackdrop
            )
        }


        AnimatedVisibility(
            visible = showSearch && !liveFullscreen,
            modifier = Modifier.fillMaxSize().zIndex(12f).clipToBounds(),
            enter = PageEnter,
            exit = PageExit
        ) {
            SearchScreen(
                onBack = { showSearch = false },
                onOpenDetail = { item, title, poster ->
                    detailStack = detailStack + MediaDetailTarget(
                        mediaType = if (searchIsShortDrama) "short_drama" else "search", id = if (searchIsShortDrama) item.vodId else title, title = title, posterUrl = poster,
                        resourceName = item.resourceName, sourceSiteName = item.siteName,
                        sourceVodId = item.vodId, sourceMediaType = item.mediaType
                    )
                },
                initialQuery = searchInitialQuery,
                shortDramaMode = searchIsShortDrama,
                isActive = detailStack.isEmpty(),
                backdrop = pageBackdrop,
                modifier = Modifier.fillMaxSize().clipToBounds().background(PageBackground)
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
            )
        }

        AnimatedVisibility(
            visible = detailStack.isNotEmpty() && !liveFullscreen,
            modifier = Modifier.fillMaxSize().zIndex(20f).clipToBounds().background(PageBackground),
            enter = PageEnter,
            exit = PageExit
        ) {
            val renderTarget = detailStack.lastOrNull() ?: lastDetailTarget
            if (renderTarget != null) {
                MediaDetailScreen(
                    target = renderTarget,
                    onBack = { detailStack = detailStack.dropLast(1) },
                    onOpenRelated = { detailStack = detailStack + it },
                    modifier = Modifier.fillMaxSize().clipToBounds()
                        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                )
            }
        }
    }
}

@Composable
private fun AppTopBar(
    page: Int,
    hazeState: HazeState
) {
    val title = when (page.coerceIn(0, 3)) {
        0 -> "首页"
        1 -> "短剧"
        2 -> "直播"
        else -> "我的"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(54.dp)
            .hazeEffect(
                state = hazeState,
                style = HazeStyle(
                    backgroundColor = Color.Transparent,
                    tints = listOf(HazeTint(PageBackground.copy(alpha = 0.045f))),
                    blurRadius = 12.dp,
                    noiseFactor = 0.03f
                )
            )
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = AppThemeTextColor, fontSize = 22.sp, fontWeight = FontWeight.Bold)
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
            val tint = AppThemeTextColor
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
