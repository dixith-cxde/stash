package app.stash.bookmarks.ui.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Layout animation presets for lists (`src/motion/layout.ts`, `docs/animation.md` §7):
 * - Staying items reflow on `defaultSpatial`
 * - New items fade in (`defaultEffects`) and rise 12dp (`defaultSpatial`)
 * - Removed items fade and shrink to 92% (`short3` + `emphasizedAccelerate`)
 */
object LayoutMotion {
    private const val STAGGER_MS = 40
    private const val STAGGER_MAX = 8

    fun reflowSpec(springs: StashSprings = MotionTokens.Expressive): SpringSpec<IntOffset> =
        springs.defaultSpatialSpec()

    fun fadeInSpec(spec: SpringSpec<Float> = MotionTokens.Expressive.defaultEffects): EnterTransition =
        fadeIn(animationSpec = spec)

    fun fadeOutSpec(spec: SpringSpec<Float> = MotionTokens.Expressive.fastEffects): ExitTransition =
        fadeOut(animationSpec = spec)

    val enterFade: EnterTransition = fadeInSpec()
    val exitFade: ExitTransition = fadeOutSpec()

    fun enterRise(
        risePx: Int = 24,
        springs: StashSprings = MotionTokens.Expressive,
    ): EnterTransition =
        fadeIn(animationSpec = springs.defaultEffects) +
            slideInVertically(animationSpec = springs.defaultSpatialSpec()) { risePx } +
            scaleIn(initialScale = 0.98f, animationSpec = springs.defaultSpatial)

    fun staggerDelayMs(index: Int): Int = index.coerceIn(0, STAGGER_MAX) * STAGGER_MS

    val exitShrink: ExitTransition =
        fadeOut(animationSpec = tween(durationMillis = MotionDuration.short3, easing = MotionEase.emphasizedAccelerate)) +
            scaleOut(
                targetScale = 0.92f,
                animationSpec = tween(durationMillis = MotionDuration.short3, easing = MotionEase.emphasizedAccelerate),
            )
}
