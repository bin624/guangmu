package com.bin624.reeds.ui.components.liquid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign
import kotlin.time.Clock

private data class ValueUpdate(val value: Float, val animate: Boolean)

/**
 * One motion pipeline for touch tracking and click-to-select.
 * Drag samples are conflated and snapped directly to the finger; taps use a
 * a slightly underdamped spring with a restrained rebound. No coroutine is spawned for each pointer sample.
 */
class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {
    // Tab-to-tab click travel uses a fixed 320ms duration. Dragging still snaps to the
    // finger, while the independent press/release springs retain the original rebound.
    private val valueAnimationSpec = tween<Float>(durationMillis = 320)
    private val velocityAnimationSpec =
        spring<Float>(dampingRatio = 0.78f, stiffness = 300f, visibilityThreshold = visibilityThreshold * 10f)
    private val pressProgressAnimationSpec =
        spring<Float>(dampingRatio = 0.74f, stiffness = 480f, visibilityThreshold = 0.001f)
    private val scaleXAnimationSpec =
        spring<Float>(dampingRatio = 0.68f, stiffness = 330f, visibilityThreshold = 0.001f)
    private val scaleYAnimationSpec =
        spring<Float>(dampingRatio = 0.72f, stiffness = 290f, visibilityThreshold = 0.001f)
    private val arrivalScaleXSpec =
        spring<Float>(dampingRatio = 0.68f, stiffness = 2880f, visibilityThreshold = 0.001f)
    private val arrivalScaleYSpec =
        spring<Float>(dampingRatio = 0.72f, stiffness = 2600f, visibilityThreshold = 0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 5f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val travelStretchAnimation = Animatable(0f, 0.001f)
    private var travelDirection = 0f
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()
    private val valueUpdates = Channel<ValueUpdate>(Channel.CONFLATED)
    private val velocityUpdates = Channel<Float>(Channel.CONFLATED)

    init {
        animationScope.launch {
            valueUpdates.receiveAsFlow().collectLatest { update ->
                if (update.animate) {
                    valueAnimation.animateTo(update.value, valueAnimationSpec) {
                        updateVelocity()
                    }
                } else {
                    valueAnimation.snapTo(update.value)
                }
            }
        }
        animationScope.launch {
            velocityUpdates.receiveAsFlow().collect { target ->
                velocityAnimation.snapTo(target)
            }
        }
    }

    val value: Float get() = valueAnimation.value
    val progress: Float get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val travelStretch: Float get() = travelStretchAnimation.value
    val travelDirectionSign: Float get() = travelDirection
    val isTraveling: Boolean get() = travelDirection != 0f
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            }
        ) { change, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    fun press() {
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release(fastArrival: Boolean = false) {
        animationScope.launch {
            withFrameNanos { }
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnimation.value }
                    .filter { abs(it - valueAnimation.targetValue) < threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch {
                scaleXAnimation.animateTo(
                    initialScale,
                    if (fastArrival) arrivalScaleXSpec else scaleXAnimationSpec
                )
            }
            launch {
                scaleYAnimation.animateTo(
                    initialScale,
                    if (fastArrival) arrivalScaleYSpec else scaleYAnimationSpec
                )
            }
            launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
        }
    }

    /** Called for each drag sample. Latest sample replaces stale queued samples. */
    fun updateValue(value: Float, dragVelocity: Float = 0f) {
        valueUpdates.trySend(ValueUpdate(value.coerceIn(valueRange), animate = false))
        velocityUpdates.trySend(dragVelocity)
    }

    /**
     * Click navigation has an isolated 320ms travel phase. The original dsh
     * press/release springs are deliberately started only after travel ends.
     * Same-tab taps keep the original press/release behavior without travel.
     */
    fun animateToValue(value: Float) {
        val target = value.coerceIn(valueRange)
        animationScope.launch {
            mutatorMutex.mutate {
                val startValue = valueAnimation.value
                val hasTravel = abs(target - startValue) > visibilityThreshold

                // Match the original dsh sequence: press begins before movement,
                // and release is deferred until the moving lens reaches its target.
                // The original press deformation remains visible; droplet stretch is additive.
                press()

                if (!hasTravel) {
                    travelDirection = 0f
                    travelStretchAnimation.snapTo(0f)
                    release()
                    return@mutate
                }

                travelDirection = (target - startValue).sign
                velocityUpdates.trySend(0f)

                // The water-drop deformation lasts 360ms; click travel remains 320ms.
                // It never drives or modifies the original press/rebound springs.
                val stretchJob = launch {
                    travelStretchAnimation.animateTo(1f, tween(durationMillis = 65))
                    travelStretchAnimation.animateTo(0.52f, tween(durationMillis = 200))
                    travelStretchAnimation.animateTo(0f, tween(durationMillis = 95))
                }

                valueUpdates.trySend(ValueUpdate(target, animate = true))
                snapshotFlow { valueAnimation.targetValue to valueAnimation.isRunning }
                    .first { (runningTarget, running) -> runningTarget == target && !running }

                // Let the 360ms droplet deformation finish its extra 40ms after
                // the unchanged 320ms position travel, before starting arrival rebound.
                stretchJob.join()

                // End the travel deformation before starting the arrival spring.
                // Never allow the stretched silhouette to participate in the rebound.
                stretchJob.cancel()
                travelStretchAnimation.snapTo(0f)
                travelDirection = 0f

                // The original dsh release spring now produces the arrival bounce.
                // Use the quicker arrival-only spring; drag release remains unchanged.
                release(fastArrival = true)
            }
        }
    }

    private fun updateVelocity() {
        velocityTracker.addPosition(
            Clock.System.now().toEpochMilliseconds(),
            Offset(value, 0f)
        )
        val range = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)
        val targetVelocity = velocityTracker.calculateVelocity().x / range
        velocityUpdates.trySend(targetVelocity)
    }
}
