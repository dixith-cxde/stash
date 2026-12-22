package app.stash.bookmarks.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import kotlin.math.max

@Immutable
data class GlideBounds(
    val leftPx: Float,
    val widthPx: Float,
    val visible: Boolean,
)

/**
 * Selection indicator that glides between equal slots with its two edges on different springs
 * (`src/motion/useGlide.ts`): leading edge moves on `fastSpatial`, trailing edge follows on
 * `defaultSpatial`, so the pill stretches toward its target and settles with a small overshoot.
 */
@Composable
fun rememberGlideBounds(
    index: Int,
    slotWidthPx: Float,
    startPx: Float = 0f,
    insetPx: Float = 0f,
    minWidthPx: Float = 0f,
): GlideBounds {
    val springs = rememberStashSprings()
    val left = remember { Animatable(0f) }
    val right = remember { Animatable(0f) }
    var placed by remember { mutableStateOf(false) }

    LaunchedEffect(index, slotWidthPx, startPx, insetPx, springs) {
        if (slotWidthPx <= 0f) return@LaunchedEffect
        val targetLeft = startPx + index * slotWidthPx + insetPx
        val targetRight = startPx + (index + 1) * slotWidthPx - insetPx
        if (!placed) {
            left.snapTo(targetLeft)
            right.snapTo(targetRight)
            placed = true
            return@LaunchedEffect
        }
        val movingRight = targetLeft > left.value
        launch {
            left.animateTo(targetLeft, if (movingRight) springs.defaultSpatial else springs.fastSpatial)
        }
        launch {
            right.animateTo(targetRight, if (movingRight) springs.fastSpatial else springs.defaultSpatial)
        }
    }

    return GlideBounds(
        leftPx = left.value,
        widthPx = max(minWidthPx, right.value - left.value),
        visible = placed,
    )
}
