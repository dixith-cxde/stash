package app.stash.bookmarks.screens.feeds

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * One swipe action of a [SwipeRow].
 *
 * @param bg container color of the revealed action.
 * @param fg content color of the revealed action.
 * @param removes the row leaves the list (it slides out); otherwise it springs back after committing.
 */
@Immutable
data class SwipeAction(
    val icon: IconName,
    val label: String,
    val bg: Color,
    val fg: Color,
    val removes: Boolean = false,
    val onCommit: () -> Unit,
)

/** Past this share of the row width, or a fling, the action commits. */
private const val COMMIT_FRACTION = 0.3f

/** Fling speed (dp/s) that commits regardless of distance. */
private const val FLING = 900f

/**
 * Swipe actions for a list row (M3 list item swipe): the row follows the finger 1:1 over a
 * tonal action that grows in as it is revealed. Releasing past the threshold commits:
 * removing actions slide the row out (fastSpatial), others spring back (defaultSpatial).
 * Horizontal only, so the list still scrolls vertically. Port of `src/features/feeds/SwipeRow.tsx`.
 *
 * @param corners per-corner radii of the under-layer (use `uniformCorners(r)` for a uniform radius).
 * @param resetKey recycled rows: a new key puts the row back in place (a hidden row slid away).
 * @param start revealed when swiping right.
 * @param end revealed when swiping left.
 */
@Composable
fun SwipeRow(
    corners: Corners4,
    modifier: Modifier = Modifier,
    resetKey: Any? = null,
    start: SwipeAction? = null,
    end: SwipeAction? = null,
    content: @Composable () -> Unit,
) {
    val springs = rememberStashSprings()
    val density = LocalDensity.current
    val widthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val flingPx = with(density) { FLING.dp.toPx() }
    val x = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val startLatest by rememberUpdatedState(start)
    val endLatest by rememberUpdatedState(end)

    LaunchedEffect(resetKey) { x.snapTo(0f) }

    // The finger's own travel; the row shows it 1:1, or a sixth of it where there is no action.
    val drag = remember { FloatArray(1) }
    val dragState = rememberDraggableState { delta ->
        drag[0] += delta
        val t = drag[0]
        val shown = if ((t > 0 && startLatest == null) || (t < 0 && endLatest == null)) t / 6f else t
        scope.launch { x.snapTo(shown) }
    }

    val shape = remember(corners) { corners.toShape() }

    Box(modifier) {
        start?.let { a ->
            UnderLayer(
                action = a,
                trailing = false,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = if (x.value > 0f) 1f else 0f }
                    .clip(shape)
                    .background(a.bg),
                progress = { (x.value.coerceAtLeast(0f) / (widthPx * COMMIT_FRACTION)).coerceAtMost(1f) },
            )
        }
        end?.let { a ->
            UnderLayer(
                action = a,
                trailing = true,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = if (x.value < 0f) 1f else 0f }
                    .clip(shape)
                    .background(a.bg),
                progress = { ((-x.value).coerceAtLeast(0f) / (widthPx * COMMIT_FRACTION)).coerceAtMost(1f) },
            )
        }
        Box(
            Modifier
                .graphicsLayer { translationX = x.value }
                .draggable(
                    state = dragState,
                    orientation = Orientation.Horizontal,
                    onDragStarted = { drag[0] = x.value },
                    onDragStopped = { velocity ->
                        val t = x.value
                        val action = if (t > 0) startLatest else endLatest
                        val dir = sign(if (velocity != 0f) velocity else t)
                        val passed = (abs(t) > widthPx * COMMIT_FRACTION || abs(velocity) > flingPx) && dir == sign(t)
                        if (action != null && passed && action.removes) {
                            launch {
                                x.animateTo(sign(t) * widthPx, springs.fastSpatial, velocity)
                                action.onCommit()
                            }
                        } else {
                            if (action != null && passed) action.onCommit()
                            launch { x.animateTo(0f, springs.defaultSpatial, velocity) }
                        }
                    },
                ),
        ) {
            content()
        }
    }
}

@Composable
private fun UnderLayer(action: SwipeAction, trailing: Boolean, modifier: Modifier, progress: () -> Float) {
    Row(
        modifier.padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (trailing) Arrangement.End else Arrangement.Start,
    ) {
        Row(
            Modifier.graphicsLayer {
                val p = progress()
                alpha = if (p > 0f) 1f else 0f
                val s = 0.6f + 0.4f * p
                scaleX = s
                scaleY = s
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!trailing) Ico(action.icon, size = 22.dp, tint = action.fg)
            StashText(
                text = action.label,
                variant = StashTypeVariant.LabelLargeEmphasized,
                color = action.fg,
                style = TextStyle(fontWeight = FontWeight.Bold),
            )
            if (trailing) Ico(action.icon, size = 22.dp, tint = action.fg)
        }
    }
}
