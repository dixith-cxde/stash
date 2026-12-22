@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.StashTheme

/**
 * Material 3 Expressive motion tokens, ported 1:1 from `src/motion/tokens.ts` and `docs/animation.md`.
 *
 * Spatial = position, size, scale, rotation, corner/shape (overshoots in Expressive).
 * Effects = color, opacity (critically damped, zeta = 1, never overshoots).
 */
@Immutable
data class StashSprings(
    val fastSpatial: SpringSpec<Float>,
    val defaultSpatial: SpringSpec<Float>,
    val slowSpatial: SpringSpec<Float>,
    val fastEffects: SpringSpec<Float>,
    val defaultEffects: SpringSpec<Float>,
    val slowEffects: SpringSpec<Float>,
) {
    fun <T> fastSpatialSpec(): SpringSpec<T> = spring(
        dampingRatio = fastSpatial.dampingRatio,
        stiffness = fastSpatial.stiffness,
    )

    fun <T> defaultSpatialSpec(): SpringSpec<T> = spring(
        dampingRatio = defaultSpatial.dampingRatio,
        stiffness = defaultSpatial.stiffness,
    )

    fun <T> slowSpatialSpec(): SpringSpec<T> = spring(
        dampingRatio = slowSpatial.dampingRatio,
        stiffness = slowSpatial.stiffness,
    )

    fun <T> fastEffectsSpec(): SpringSpec<T> = spring(
        dampingRatio = fastEffects.dampingRatio,
        stiffness = fastEffects.stiffness,
    )

    fun <T> defaultEffectsSpec(): SpringSpec<T> = spring(
        dampingRatio = defaultEffects.dampingRatio,
        stiffness = defaultEffects.stiffness,
    )

    fun <T> slowEffectsSpec(): SpringSpec<T> = spring(
        dampingRatio = slowEffects.dampingRatio,
        stiffness = slowEffects.stiffness,
    )
}

object MotionTokens {
    /** ExpressiveMotionTokens (`docs/animation.md` §2). */
    val Expressive = StashSprings(
        fastSpatial = spring(dampingRatio = 0.6f, stiffness = 800f),
        defaultSpatial = spring(dampingRatio = 0.8f, stiffness = 380f),
        slowSpatial = spring(dampingRatio = 0.8f, stiffness = 200f),
        fastEffects = spring(dampingRatio = 1.0f, stiffness = 3800f),
        defaultEffects = spring(dampingRatio = 1.0f, stiffness = 1600f),
        slowEffects = spring(dampingRatio = 1.0f, stiffness = 800f),
    )

    /** StandardMotionTokens (near-critical, no bounce): used when reduced motion is on. */
    val Standard = StashSprings(
        fastSpatial = spring(dampingRatio = 0.9f, stiffness = 1400f),
        defaultSpatial = spring(dampingRatio = 0.9f, stiffness = 700f),
        slowSpatial = spring(dampingRatio = 0.9f, stiffness = 300f),
        fastEffects = spring(dampingRatio = 1.0f, stiffness = 3800f),
        defaultEffects = spring(dampingRatio = 1.0f, stiffness = 1600f),
        slowEffects = spring(dampingRatio = 1.0f, stiffness = 800f),
    )

    /** Component-specific springs that aren't scheme tokens. */
    val loaderMorph: SpringSpec<Float> = spring(
        dampingRatio = 0.6f,
        stiffness = 200f,
        visibilityThreshold = 0.1f,
    )

    val carouselSnap: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 400f,
    )
}

/**
 * Spring tokens adjusted for reduced motion (`src/motion/springs.ts`):
 * spatial springs lose their bounce (MotionScheme.standard()), effects springs are unchanged.
 */
@Composable
fun rememberStashSprings(): StashSprings {
    val reduced = StashTheme.isReducedMotion
    return if (reduced) MotionTokens.Standard else MotionTokens.Expressive
}

/** Duration tokens (ms), `tokens/MotionTokens.kt`. */
object MotionDuration {
    const val short1 = 50
    const val short2 = 100
    const val short3 = 150
    const val short4 = 200
    const val medium1 = 250
    const val medium2 = 300
    const val medium3 = 350
    const val medium4 = 400
    const val long1 = 450
    const val long2 = 500
    const val long3 = 550
    const val long4 = 600
    const val extraLong1 = 700
    const val extraLong2 = 800
    const val extraLong3 = 900
    const val extraLong4 = 1000
}

/** Easing tokens, `tokens/MotionTokens.kt`. */
object MotionEase {
    val emphasized: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val emphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val emphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val standardDecelerate: Easing = CubicBezierEasing(0f, 0f, 0f, 1f)
    val standardAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 1f, 1f)
    val backCommit: Easing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
    val linear: Easing = LinearEasing
}

/** Values from component specs used by the motion primitives (`src/motion/tokens.ts`). */
object MotionSpec {
    const val buttonGroupExpandedRatio = 0.15f
    const val cardPressScale = 0.97f
    val cardPressCorner: Dp = 14.dp
    const val buttonPressScale = 0.94f
    const val fadeThroughScale = 0.92f
    val sharedAxisDistance: Dp = 30.dp
    const val scrimOpacity = 0.32f
    const val backMinScale = 0.9f
    val backMargin: Dp = 8.dp
    val backCorner: Dp = 28.dp
    const val loaderMorphIntervalMs = 650
    const val loaderRotationMs = 4666
}
