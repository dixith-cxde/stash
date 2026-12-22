package app.stash.bookmarks.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Scroll chrome visibility controller (`src/motion/ScrollChrome.tsx`):
 * `0f` = floating nav bar shown, `1f` = hidden.
 * Hides when scrolling down past 12dp, returns on upward scroll or near the top (< 24dp),
 * snapping on `defaultEffects` so it never bounces off-screen.
 */
@Stable
class ChromeHiddenController(
    private val scope: CoroutineScope,
    private val effectsSpec: SpringSpec<Float>,
) {
    val hidden = Animatable(0f)
    private var travelPx = 0f

    val progress: Float get() = hidden.value

    fun show() {
        travelPx = 0f
        if (hidden.targetValue != 0f) {
            scope.launch { hidden.animateTo(0f, effectsSpec) }
        }
    }

    fun hide() {
        if (hidden.targetValue != 1f) {
            scope.launch { hidden.animateTo(1f, effectsSpec) }
        }
    }

    fun setHidden(isHidden: Boolean) {
        if (isHidden) hide() else show()
    }

    /**
     * `1f` = the whole bar is out of the way (selection mode shows its own bar there).
     * Scrolling only collapses the toolbar to its FAB; this moves both off-screen.
     */
    val away = Animatable(0f)

    fun setAway(isAway: Boolean) {
        val target = if (isAway) 1f else 0f
        if (away.targetValue != target) scope.launch { away.animateTo(target, effectsSpec) }
    }

    fun onScroll(scrollYPx: Float, dyPx: Float, thresholdPx: Float, topZonePx: Float) {
        travelPx = if (sign(dyPx) == sign(travelPx)) travelPx + dyPx else dyPx
        val target = when {
            scrollYPx < topZonePx -> 0
            travelPx > thresholdPx -> 1
            travelPx < -thresholdPx -> 0
            else -> -1
        }
        if (target != -1 && target != hidden.targetValue.roundToInt()) {
            scope.launch { hidden.animateTo(target.toFloat(), effectsSpec) }
        }
    }
}

val LocalChromeHidden = staticCompositionLocalOf<ChromeHiddenController?> { null }

@Composable
fun ChromeProvider(content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val springs = rememberStashSprings()
    val controller = remember(scope, springs.defaultEffects) {
        ChromeHiddenController(scope, springs.defaultEffects)
    }
    CompositionLocalProvider(LocalChromeHidden provides controller, content = content)
}

@Composable
fun rememberChromeNestedScroll(
    onScrollYChange: ((Float) -> Unit)? = null,
): NestedScrollConnection {
    val chrome = LocalChromeHidden.current
    val density = LocalDensity.current
    val thresholdPx = with(density) { 12.dp.toPx() }
    val topZonePx = with(density) { 24.dp.toPx() }
    return remember(chrome, thresholdPx, topZonePx, onScrollYChange) {
        var totalY = 0f
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // available.y < 0 means user is dragging up (scrolling content down).
                val dy = -available.y
                totalY = (totalY + dy).coerceAtLeast(0f)
                onScrollYChange?.invoke(totalY)
                if (dy != 0f) {
                    chrome?.onScroll(totalY, dy, thresholdPx, topZonePx)
                }
                return Offset.Zero
            }
        }
    }
}
