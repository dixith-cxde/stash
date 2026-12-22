package app.stash.bookmarks.ui.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.StashTheme
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private const val COMMIT_FRACTION = 0.28f
private val FLING_DP_PER_SEC = 600.dp
private const val EDGE_RESIST = 0.25f

/**
 * Fade-through transition between unrelated tab screens (`src/motion/tabTransition.ts`,
 * `docs/animation.md` §6):
 * - Outgoing fades out on `defaultEffects`
 * - Incoming fades in on `defaultEffects` while scaling 0.92 -> 1.0 on `defaultSpatial`
 * - Under reduced motion, swaps to plain fade-only without scale.
 */
@Composable
fun <T> FadeThroughTabContent(
    targetState: T,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val springs = rememberStashSprings()
    val reduced = StashTheme.isReducedMotion

    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            if (reduced) {
                ContentTransform(
                    targetContentEnter = fadeIn(animationSpec = springs.defaultEffects),
                    initialContentExit = fadeOut(animationSpec = springs.defaultEffects),
                )
            } else {
                ContentTransform(
                    targetContentEnter = fadeIn(animationSpec = springs.defaultEffects) +
                        scaleIn(initialScale = MotionSpec.fadeThroughScale, animationSpec = springs.defaultSpatial),
                    initialContentExit = fadeOut(animationSpec = springs.fastEffects),
                )
            }
        },
        label = "TabFadeThrough",
    ) { state ->
        content(state)
    }
}

/**
 * Horizontal swipe wrapper for tab screens (`src/motion/TabSwipe.tsx`):
 * - Waits for 24dp of sideways travel and yields to vertical scroll after 14dp.
 * - Rubber-bands at edges with 0.25 resistance.
 * - Commits on 28% width or > 600dp/s fling in the swipe direction; otherwise springs back on `defaultSpatial`.
 */
@Composable
fun <T> TabSwipeContainer(
    order: List<T>,
    current: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val springs = rememberStashSprings()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val activeOffsetXPx = with(density) { 24.dp.toPx() }
    val failOffsetYPx = with(density) { 14.dp.toPx() }
    val flingPxPerSec = with(density) { FLING_DP_PER_SEC.toPx() }

    val index = order.indexOf(current)
    val prev = if (index > 0) order[index - 1] else null
    val next = if (index in 0 until order.lastIndex) order[index + 1] else null

    var widthPx by remember { mutableFloatStateOf(0f) }
    val offsetX = remember { Animatable(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(current, prev, next, widthPx, springs) {
                if (widthPx <= 0f) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startX = down.position.x
                    val startY = down.position.y
                    var tracking = false
                    var rejected = false
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        tracker.addPosition(change.uptimeMillis, change.position)

                        val dx = change.position.x - startX
                        val dy = change.position.y - startY

                        if (!tracking && !rejected) {
                            if (abs(dy) > failOffsetYPx) {
                                rejected = true
                                break
                            }
                            if (abs(dx) > activeOffsetXPx) {
                                tracking = true
                            }
                        }

                        if (tracking) {
                            change.consume()
                            val resisted = if ((dx < 0 && next == null) || (dx > 0 && prev == null)) {
                                dx * EDGE_RESIST
                            } else {
                                dx
                            }
                            scope.launch { offsetX.snapTo(resisted) }
                        }
                    }

                    if (tracking) {
                        val t = offsetX.value
                        val v = tracker.calculateVelocity().x
                        val targetTab = if (t < 0f) next else prev
                        val far = abs(t) > widthPx * COMMIT_FRACTION || abs(v) > flingPxPerSec
                        val sameWay = sign(if (v != 0f) v else t) == sign(t)

                        scope.launch {
                            if (targetTab != null && far && sameWay) {
                                onSelect(targetTab)
                                offsetX.snapTo(0f)
                            } else {
                                offsetX.animateTo(0f, animationSpec = springs.defaultSpatial, initialVelocity = v)
                            }
                        }
                    }
                }
            },
    ) {
        val currentShift = offsetX.value
        if (currentShift > 0f && prev != null && widthPx > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset((currentShift - widthPx).roundToInt(), 0) },
            ) {
                content(prev)
            }
        }
        if (currentShift < 0f && next != null && widthPx > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset((currentShift + widthPx).roundToInt(), 0) },
            ) {
                content(next)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(currentShift.roundToInt(), 0) },
        ) {
            if (currentShift != 0f) {
                content(current)
            } else {
                FadeThroughTabContent(targetState = current, content = content)
            }
        }
    }
}
