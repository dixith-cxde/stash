package app.stash.bookmarks.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class PressMorphKind {
    /** Buttons and icon buttons: no bounce (androidx Button uses effects springs). */
    BUTTON,
    /** Cards, tiles, selectable items: bouncy fastSpatial. */
    CARD,
}

@Immutable
data class SelectionProgress(
    val shape: State<Float>,
    val color: State<Float>,
)

@Immutable
data class Corners4(
    val topStart: Dp,
    val topEnd: Dp,
    val bottomEnd: Dp,
    val bottomStart: Dp,
) {
    fun toShape(): Shape = RoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
    )

    fun max(): Dp = maxOf(topStart, topEnd, bottomEnd, bottomStart)
}

fun uniformCorners(r: Dp): Corners4 = Corners4(r, r, r, r)

fun connectedCorners(index: Int, count: Int, outer: Dp, inner: Dp): Corners4 {
    val first = index == 0
    val last = index == count - 1
    val l = if (first) outer else inner
    val r = if (last) outer else inner
    return Corners4(l, r, r, l)
}

fun lerpCorners(rest: Corners4, pressedCap: Dp, pressed: Float): Corners4 {
    fun at(r: Dp): Dp {
        val target = minOf(r, pressedCap)
        return r + (target - r) * pressed
    }
    return Corners4(
        topStart = at(rest.topStart),
        topEnd = at(rest.topEnd),
        bottomEnd = at(rest.bottomEnd),
        bottomStart = at(rest.bottomStart),
    )
}

fun interpolateCorners(from: Corners4, to: Corners4, progress: Float): Corners4 = Corners4(
    topStart = from.topStart + (to.topStart - from.topStart) * progress,
    topEnd = from.topEnd + (to.topEnd - from.topEnd) * progress,
    bottomEnd = from.bottomEnd + (to.bottomEnd - from.bottomEnd) * progress,
    bottomStart = from.bottomStart + (to.bottomStart - from.bottomStart) * progress,
)

/**
 * Animates a boolean as two progress values (0f -> 1f), per M3 Expressive (`src/motion/useSelection.ts`):
 * - [shape] for size/corners on a spatial spring (bounces in Expressive)
 * - [color] for fills/text on an effects spring (critically damped, never overshoots)
 */
@Composable
fun rememberSelectionProgress(
    selected: Boolean,
    shapeSpec: SpringSpec<Float>? = null,
    colorSpec: SpringSpec<Float>? = null,
): SelectionProgress {
    val springs = rememberStashSprings()
    val target = if (selected) 1f else 0f
    val shape = animateFloatAsState(
        targetValue = target,
        animationSpec = shapeSpec ?: springs.fastSpatial,
        label = "SelectionShape",
    )
    val color = animateFloatAsState(
        targetValue = target,
        animationSpec = colorSpec ?: springs.defaultEffects,
        label = "SelectionColor",
    )
    return remember(shape, color) { SelectionProgress(shape, color) }
}

private const val REPEAT_GUARD_MS = 350L
private const val LONG_PRESS_MS = 300L
private const val PRESS_DELAY_MS = 40L
private val TAP_SLOP_DP = 10.dp

/**
 * State holder for `usePressMorph` (`src/motion/usePressMorph.ts`):
 * - 40 ms hold delay before morphing so scrolling doesn't flash cards under the finger.
 * - 10 dp touch slop cancels cleanly on scroll.
 * - 350 ms repeat-tap guard prevents double-pushes.
 * - Quick tap still plays a fastEffects dip and springs back alongside the action.
 */
class PressMorphState(
    val progress: Animatable<Float, *>,
    var coords: LayoutCoordinates? = null,
) {
    val value: Float get() = progress.value

    fun boundsInWindow(): Rect? = coords?.takeIf { it.isAttached }?.boundsInWindow()
}

@Composable
fun rememberPressMorphState(): PressMorphState {
    val anim = remember { Animatable(0f) }
    return remember(anim) { PressMorphState(anim) }
}

fun Modifier.pressMorphGesture(
    state: PressMorphState,
    kind: PressMorphKind = PressMorphKind.CARD,
    springs: StashSprings,
    enabled: Boolean = true,
    onPressIn: (() -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    onPressMeasured: ((Rect?) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
): Modifier {
    if (!enabled) return this
    return this
        .onGloballyPositioned { state.coords = it }
        .pointerInput(kind, springs, enabled, onPressIn, onPress, onPressMeasured, onLongPress) {
            val pointerScope = CoroutineScope(currentCoroutineContext())
            val slopPx = TAP_SLOP_DP.toPx()
            val pressInSpec = if (kind == PressMorphKind.CARD) springs.fastSpatial else springs.fastEffects
            val releaseSpec = if (kind == PressMorphKind.CARD) springs.fastSpatial else springs.fastEffects
            var lastFiredMs = 0L

            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startPos = down.position
                var activatedLongPress = false
                var cancelled = false

                onPressIn?.invoke()

                // Launch delayed press-in morph + optional long-press timer.
                var delayJob: Job? = null
                var longPressJob: Job? = null
                delayJob = pointerScope.launch {
                    delay(PRESS_DELAY_MS)
                    state.progress.animateTo(1f, pressInSpec)
                }
                if (onLongPress != null) {
                    longPressJob = pointerScope.launch {
                        delay(LONG_PRESS_MS)
                        activatedLongPress = true
                        onLongPress.invoke()
                        delayJob?.cancel()
                        state.progress.animateTo(1f, springs.fastEffects)
                        state.progress.animateTo(0f, releaseSpec)
                    }
                }

                // Track pointer until up, cancel, or slop exceeded.
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) {
                        break
                    }
                    val dist = (change.position - startPos).getDistance()
                    if (dist > slopPx || change.isConsumed) {
                        cancelled = true
                        break
                    }
                }

                longPressJob?.cancel()
                if (!activatedLongPress) {
                    delayJob?.cancel()
                    if (!cancelled) {
                        val now = android.os.SystemClock.uptimeMillis()
                        val isRepeat = (now - lastFiredMs) < REPEAT_GUARD_MS
                        if (!isRepeat) {
                            lastFiredMs = now
                            if (onPressMeasured != null) {
                                onPressMeasured(state.boundsInWindow())
                            } else {
                                onPress?.invoke()
                            }
                        }
                        pointerScope.launch {
                            state.progress.animateTo(1f, springs.fastEffects)
                            state.progress.animateTo(0f, releaseSpec)
                        }
                    } else {
                        pointerScope.launch {
                            state.progress.animateTo(0f, releaseSpec)
                        }
                    }
                }
            }
        }
}
