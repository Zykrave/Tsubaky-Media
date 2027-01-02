package ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Single place to tune all `:desktop` UI animation durations and scales.
 * Pure graphicsLayer / non-blocking animations — never animate or resize the libmpv surface.
 */
object DesktopMotion {
    const val PAGE_DURATION_MS = 180
    const val PAGE_SLIDE_DP = 24f

    const val CARD_HOVER_MS = 160
    const val CARD_HOVER_SCALE = 1.03f
    const val PRESS_SCALE = 0.96f

    const val DIALOG_DURATION_MS = 200
    const val DIALOG_INITIAL_SCALE = 0.95f

    const val TAB_DURATION_MS = 250
    const val EXPAND_DURATION_MS = 300
    const val WHEEL_SCROLL_MS = 85

    /** Multiplier applied to raw mouse-wheel/trackpad scroll deltas for a heavier, weighted feel. */
    const val SCROLL_DAMPING_FACTOR = 0.275f
    internal const val BASE_WHEEL_STEP_PX = 96f
}

/**
 * Non-blocking hover scale (1.03x over 160ms) + press shrink (0.96x) with spring-back.
 * Uses [PointerEventPass.Initial] so clicks are never consumed or delayed.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.desktopCardScale(
    interactionSource: MutableInteractionSource,
    hoverScale: Float = DesktopMotion.CARD_HOVER_SCALE,
    pressScale: Float = DesktopMotion.PRESS_SCALE,
): Modifier = composed {
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val targetScale = when {
        pressed -> pressScale
        hovered -> hoverScale
        else -> 1f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (pressed) {
            tween(durationMillis = 80, easing = FastOutSlowInEasing)
        } else if (hovered) {
            tween(durationMillis = DesktopMotion.CARD_HOVER_MS, easing = FastOutSlowInEasing)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            )
        },
        label = "cardScale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Subtle fade (0 → 1) + scale (0.95 → 1) pop-in over 200ms for dialogs, menus, and popups.
 */
fun Modifier.desktopPopIn(): Modifier = composed {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = DesktopMotion.DIALOG_DURATION_MS,
                easing = FastOutSlowInEasing,
            ),
        )
    }
    this.graphicsLayer {
        alpha = progress.value
        val s = DesktopMotion.DIALOG_INITIAL_SCALE + (1f - DesktopMotion.DIALOG_INITIAL_SCALE) * progress.value
        scaleX = s
        scaleY = s
    }
}

@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.smoothWheelVerticalScroll(
    state: ScrollState,
    @Suppress("UNUSED_PARAMETER") scope: CoroutineScope? = null,
    dampingFactor: Float = DesktopMotion.SCROLL_DAMPING_FACTOR,
): Modifier = composed {
    val internalScope = rememberCoroutineScope()
    onPointerEvent(PointerEventType.Scroll) { event ->
        val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
        if (abs(deltaY) < 0.01f) return@onPointerEvent
        if ((deltaY > 0f && !state.canScrollForward) || (deltaY < 0f && !state.canScrollBackward)) {
            event.changes.forEach { it.consume() }
            return@onPointerEvent
        }
        val stepPx = deltaY * DesktopMotion.BASE_WHEEL_STEP_PX * dampingFactor
        val target = (state.value + stepPx).coerceIn(0f, state.maxValue.toFloat())
        val clamped = target - state.value
        if (clamped != 0f) {
            internalScope.launch {
                state.animateScrollBy(clamped, tween(durationMillis = DesktopMotion.WHEEL_SCROLL_MS, easing = FastOutSlowInEasing))
            }
        }
        event.changes.forEach { it.consume() }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.smoothWheelGridScroll(
    state: LazyGridState,
    @Suppress("UNUSED_PARAMETER") scope: CoroutineScope? = null,
    dampingFactor: Float = DesktopMotion.SCROLL_DAMPING_FACTOR,
): Modifier = composed {
    val internalScope = rememberCoroutineScope()
    onPointerEvent(PointerEventType.Scroll) { event ->
        val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
        if (abs(deltaY) < 0.01f) return@onPointerEvent
        if ((deltaY > 0f && !state.canScrollForward) || (deltaY < 0f && !state.canScrollBackward)) {
            event.changes.forEach { it.consume() }
            return@onPointerEvent
        }
        val stepPx = deltaY * DesktopMotion.BASE_WHEEL_STEP_PX * dampingFactor
        internalScope.launch {
            state.animateScrollBy(stepPx, tween(durationMillis = DesktopMotion.WHEEL_SCROLL_MS, easing = FastOutSlowInEasing))
        }
        event.changes.forEach { it.consume() }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.smoothWheelListScroll(
    state: LazyListState,
    @Suppress("UNUSED_PARAMETER") scope: CoroutineScope? = null,
    dampingFactor: Float = DesktopMotion.SCROLL_DAMPING_FACTOR,
): Modifier = composed {
    val internalScope = rememberCoroutineScope()
    onPointerEvent(PointerEventType.Scroll) { event ->
        val deltaY = event.changes.firstOrNull()?.scrollDelta?.y ?: return@onPointerEvent
        if (abs(deltaY) < 0.01f) return@onPointerEvent
        if ((deltaY > 0f && !state.canScrollForward) || (deltaY < 0f && !state.canScrollBackward)) {
            event.changes.forEach { it.consume() }
            return@onPointerEvent
        }
        val stepPx = deltaY * DesktopMotion.BASE_WHEEL_STEP_PX * dampingFactor
        internalScope.launch {
            state.animateScrollBy(stepPx, tween(durationMillis = DesktopMotion.WHEEL_SCROLL_MS, easing = FastOutSlowInEasing))
        }
        event.changes.forEach { it.consume() }
    }
}
