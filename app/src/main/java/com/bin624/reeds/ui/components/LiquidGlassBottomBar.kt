package com.bin624.reeds.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.bin624.reeds.ui.components.liquid.DampedDragAnimation
import com.bin624.reeds.ui.components.liquid.InteractiveHighlight
import com.bin624.reeds.ui.components.liquid.LiquidBottomTab
import com.bin624.reeds.ui.components.liquid.LocalLiquidBottomTabScale
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.bin624.reeds.ui.profile.AppThemeDark
import com.bin624.reeds.ui.profile.AppThemeAccent
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

private data class NavigationItem(
    val title: String,
    val glyph: NavigationGlyph
)

private enum class NavigationGlyph {
    HOME,
    DRAMA,
    LIVE,
    ME
}

@Composable
fun LiquidGlassBottomBar(
    backdrop: Backdrop,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightTheme = !AppThemeDark.value
    val accentColor = AppThemeAccent.value
    // A low-opacity cool tint lets the sampled page remain visible through the
    // vessel. The bar is glass, not an opaque white card.
    val vesselTint = if (isLightTheme) {
        Color(0xFFDDE5F2).copy(alpha = 0.13f)
    } else {
        Color(0xFF242C3C).copy(alpha = 0.24f)
    }

    val items = listOf(
        NavigationItem("首页", NavigationGlyph.HOME),
        NavigationItem("短剧", NavigationGlyph.DRAMA),
        NavigationItem("直播", NavigationGlyph.LIVE),
        NavigationItem("我的", NavigationGlyph.ME)
    )
    val tabsBackdrop = rememberLayerBackdrop()
    val animationScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr

    var currentIndex by remember { mutableIntStateOf(selectedIndex.coerceIn(items.indices)) }
    LaunchedEffect(selectedIndex) {
        currentIndex = selectedIndex.coerceIn(items.indices)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(63.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / items.size
        }
        val dampedDragAnimation = remember(animationScope) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedIndex.coerceIn(items.indices).toFloat(),
                valueRange = 0f..(items.size - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 1.34f,
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, items.lastIndex)
                    if (targetIndex == currentIndex) {
                        animateToValue(targetIndex.toFloat())
                    } else {
                        currentIndex = targetIndex
                    }
                },
                onDrag = { _, dragAmount ->
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (items.size - 1).toFloat()),
                        dragVelocity = (dragAmount.x / tabWidth) * 18f * if (isLtr) 1f else -1f
                    )
                }
            )
        }

        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    dampedDragAnimation.animateToValue(index.toFloat())
                    onSelect(index)
                }
        }

        val interactiveHighlight = remember(animationScope, dampedDragAnimation, tabWidth) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { size, _ ->
                    Offset(
                        if (isLtr) {
                            (dampedDragAnimation.value + 0.5f) * tabWidth
                        } else {
                            size.width - (dampedDragAnimation.value + 0.5f) * tabWidth
                        },
                        size.height / 2f
                    )
                }
            )
        }

        val tabsContent: @Composable RowScope.() -> Unit = {
            items.forEachIndexed { index, item ->
                val selected = index == currentIndex
                LiquidBottomTab(
                    onClick = {
                        if (index == currentIndex) {
                            dampedDragAnimation.animateToValue(index.toFloat())
                        } else {
                            currentIndex = index
                        }
                    }
                ) {
                    NavigationIcon(
                        glyph = item.glyph,
                        tint = if (selected) accentColor else if (isLightTheme) Color(0xFF454955) else Color(0xFFD8E2F0)
                    )
                    androidx.compose.material.Text(
                        text = item.title,
                        color = if (selected) accentColor else if (isLightTheme) Color(0xFF454955) else Color(0xFFD8E2F0),
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }

        // The fixed vessel remains vertically centered and does not travel with
        // the active lens. Only its backdrop scale responds gently to pressure.
        Row(
            Modifier
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { Capsule() },
                    effects = {
                        vibrancy()
                        blur(6.dp.toPx())
                        lens(18.dp.toPx(), 22.dp.toPx())
                    },
                    highlight = { Highlight.Default.copy(alpha = 0.52f) },
                    shadow = { Shadow(alpha = 0.12f) },
                    innerShadow = { InnerShadow(radius = 7.dp, alpha = 0.08f) },
                    layerBlock = {
                        val progress = dampedDragAnimation.pressProgress
                        val scale = lerp(1f, 1f + 12.dp.toPx() / size.width, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    onDrawSurface = { drawRect(vesselTint) }
                )
                .then(interactiveHighlight.modifier)
                .border(0.8.dp, Color.White.copy(alpha = 0.62f), Capsule())
                .height(57.dp)
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = tabsContent
        )

        // Capture a duplicate tab layer. The active lens samples both this tab
        // layer and the page behind the bar, so labels and glyphs refract through it.
        CompositionLocalProvider(
            LocalLiquidBottomTabScale provides {
                lerp(1f, 1.20f, dampedDragAnimation.pressProgress)
            }
        ) {
            Row(
                Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        effects = {
                            vibrancy()
                        },
                        onDrawSurface = { drawRect(Color.Transparent) }
                    )
                    .height(50.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                verticalAlignment = Alignment.CenterVertically,
                content = tabsContent
            )
        }

        // Centered 56dp moving glass lens. The containing 76dp bar leaves equal
        // vertical breathing room above and below, unlike the previous top-aligned pill.
        Box(
            Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    // Keep the original lens travel path unchanged; deformation
                    // is applied independently and only while the lens is moving.
                    val travelStretch = dampedDragAnimation.travelStretch
                    val travelDirection = dampedDragAnimation.travelDirectionSign
                    // Shift the elongated capsule slightly toward its destination:
                    // the leading edge advances first while the trailing edge follows.
                    val dropletLead = travelDirection * travelStretch * size.width * 0.17f
                    translationX = (if (isLtr) {
                        dampedDragAnimation.value * tabWidth
                    } else {
                        size.width - (dampedDragAnimation.value + 1f) * tabWidth
                    }) + dropletLead
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { Capsule() },
                    effects = {
                        val progress = dampedDragAnimation.pressProgress
                        lens(
                            7.dp.toPx() + 9.dp.toPx() * progress,
                            9.dp.toPx() + 11.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        Highlight.Default.copy(alpha = 0.42f + 0.38f * dampedDragAnimation.pressProgress)
                    },
                    shadow = {
                        Shadow(alpha = 0.09f + 0.13f * dampedDragAnimation.pressProgress)
                    },
                    innerShadow = {
                        InnerShadow(
                            radius = 5.dp + 4.dp * dampedDragAnimation.pressProgress,
                            alpha = 0.08f + 0.12f * dampedDragAnimation.pressProgress
                        )
                    },
                    layerBlock = {
                        val travelStretch = dampedDragAnimation.travelStretch
                        // During click travel, render only the droplet deformation.
                        // Original dsh press/scale and velocity effects resume at arrival.
                        // Preserve the original dsh press/rebound and velocity deformation.
                        // The extra droplet stretch/flatten is layered only during travel.
                        // Keep the traveling lens within its original pressed width.
                        // Droplet deformation is deliberately subtle and cannot push
                        // either side beyond the pressed silhouette.
                        scaleX = (dampedDragAnimation.scaleX * (1f + travelStretch * 0.20f))
                            .coerceAtMost(1.34f)
                        scaleY = dampedDragAnimation.scaleY * (1f - travelStretch * 0.333f)
                        val velocity = dampedDragAnimation.velocity / 10f
                        scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = dampedDragAnimation.pressProgress
                        val lensTint = if (isLightTheme) {
                            Color(0xFFCADBFF).copy(alpha = 0.24f + 0.10f * progress)
                        } else {
                            Color(0xFF8FB8FF).copy(alpha = 0.16f + 0.10f * progress)
                        }
                        drawRect(lensTint)
                    }
                )
                .height(47.dp)
                .fillMaxWidth(1f / items.size)
        )
    }
}

@Composable
private fun NavigationIcon(
    glyph: NavigationGlyph,
    tint: Color
) {
    androidx.compose.foundation.Canvas(Modifier.size(21.dp)) {
        val w = size.width
        val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 1.9.dp.toPx(),
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round
        )
        when (glyph) {
            NavigationGlyph.HOME -> {
                val roof = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.12f, h * 0.48f)
                    lineTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.48f)
                }
                drawPath(roof, tint, style = stroke)
                drawRoundRect(
                    tint,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.43f),
                    size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.46f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.06f),
                    style = stroke
                )
                drawLine(
                    tint,
                    androidx.compose.ui.geometry.Offset(w * 0.47f, h * 0.89f),
                    androidx.compose.ui.geometry.Offset(w * 0.47f, h * 0.63f),
                    strokeWidth = stroke.width
                )
            }
            NavigationGlyph.DRAMA -> {
                drawRoundRect(tint, topLeft = androidx.compose.ui.geometry.Offset(w * 0.13f, h * 0.31f), size = androidx.compose.ui.geometry.Size(w * 0.74f, h * 0.57f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.06f), style = stroke)
                val top = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.13f, h * 0.31f)
                    lineTo(w * 0.87f, h * 0.31f)
                    lineTo(w * 0.76f, h * 0.12f)
                    lineTo(w * 0.23f, h * 0.12f)
                    close()
                }
                drawPath(top, tint, style = stroke)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.39f, h * 0.13f), androidx.compose.ui.geometry.Offset(w * 0.49f, h * 0.30f), strokeWidth = stroke.width)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.63f, h * 0.13f), androidx.compose.ui.geometry.Offset(w * 0.73f, h * 0.30f), strokeWidth = stroke.width)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.43f), androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.76f), strokeWidth = stroke.width)
            }
            NavigationGlyph.LIVE -> {
                // A live-broadcast glyph: central signal point with two pairs of
                // radiating arcs, instead of the previous website/globe symbol.
                drawArc(
                    tint,
                    startAngle = -58f,
                    sweepAngle = 116f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.08f),
                    size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.84f),
                    style = stroke
                )
                drawArc(
                    tint,
                    startAngle = 122f,
                    sweepAngle = 116f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.08f),
                    size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.84f),
                    style = stroke
                )
                drawArc(
                    tint,
                    startAngle = -58f,
                    sweepAngle = 116f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.22f),
                    size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.56f),
                    style = stroke
                )
                drawArc(
                    tint,
                    startAngle = 122f,
                    sweepAngle = 116f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.22f),
                    size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.56f),
                    style = stroke
                )
                drawCircle(
                    tint,
                    radius = w * 0.095f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.50f)
                )
            }
            NavigationGlyph.ME -> {
                drawCircle(
                    tint,
                    radius = w * 0.15f,
                    center = androidx.compose.ui.geometry.Offset(w * 0.50f, h * 0.31f),
                    style = stroke
                )
                val shoulders = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.19f, h * 0.88f)
                    cubicTo(w * 0.20f, h * 0.65f, w * 0.34f, h * 0.53f, w * 0.50f, h * 0.53f)
                    cubicTo(w * 0.66f, h * 0.53f, w * 0.80f, h * 0.65f, w * 0.81f, h * 0.88f)
                }
                drawPath(shoulders, tint, style = stroke)
            }
        }
    }
}
