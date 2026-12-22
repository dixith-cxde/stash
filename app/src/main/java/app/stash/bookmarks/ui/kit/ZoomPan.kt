package app.stash.bookmarks.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Stable
class ZoomPanState internal constructor(
    private val scope: CoroutineScope,
    private val maxScale: Float,
    private val doubleTapScale: Float,
    private val onTap: (() -> Unit)?,
    private val onScrollDown: (() -> Unit)?,
    private val onZoomEnd: ((Float) -> Unit)?,
    private val spatialSpec: androidx.compose.animation.core.AnimationSpec<Float>,
) {
    private val scaleAnim = Animatable(1f)
    private val txAnim = Animatable(0f)
    private val tyAnim = Animatable(0f)
    private val decaySpec: DecayAnimationSpec<Float> = exponentialDecay(frictionMultiplier = 2.2f)

    internal var viewportW by mutableFloatStateOf(0f)
    internal var viewportH by mutableFloatStateOf(0f)
    internal var contentW by mutableFloatStateOf(0f)
    internal var contentH by mutableFloatStateOf(0f)

    val scale: Float get() = scaleAnim.value
    val tx: Float get() = txAnim.value
    val ty: Float get() = tyAnim.value

    private fun range(s: Float, c: Float, v: Float): Pair<Float, Float> {
        val size = s * c
        return if (size <= v) {
            val mid = (v - size) / 2f
            mid to mid
        } else {
            (v - size) to 0f
        }
    }

    private fun clampTo(t: Float, s: Float, c: Float, v: Float): Float {
        val (lo, hi) = range(s, c, v)
        return t.coerceIn(lo, hi)
    }

    private fun resist(t: Float, s: Float, c: Float, v: Float): Float {
        val (lo, hi) = range(s, c, v)
        return when {
            t > hi -> hi + (t - hi) / 3f
            t < lo -> lo + (t - lo) / 3f
            else -> t
        }
    }

    internal fun updateBounds(vw: Float, vh: Float, cw: Float, ch: Float) {
        viewportW = vw
        viewportH = vh
        contentW = cw
        contentH = ch
        scope.launch {
            txAnim.snapTo(clampTo(txAnim.value, scaleAnim.value, contentW, viewportW))
            tyAnim.snapTo(clampTo(tyAnim.value, scaleAnim.value, contentH, viewportH))
        }
    }

    fun zoomTo(target: Float, px: Float, py: Float, centre: Boolean) {
        scope.launch {
            val cs = scaleAnim.value.coerceAtLeast(0.001f)
            val cx = (px - txAnim.value) / cs
            val cy = (py - tyAnim.value) / cs
            val nx = clampTo((if (centre) viewportW / 2f else px) - target * cx, target, contentW, viewportW)
            val ny = clampTo((if (centre) viewportH / 2f else py) - target * cy, target, contentH, viewportH)
            launch { scaleAnim.animateTo(target, spatialSpec) }
            launch { txAnim.animateTo(nx, spatialSpec) }
            launch { tyAnim.animateTo(ny, spatialSpec) }
            onZoomEnd?.invoke(target)
        }
    }

    fun scrollToY(y: Float, offset: Float = 0f) {
        scope.launch {
            tyAnim.stop()
            tyAnim.snapTo(clampTo(offset - scaleAnim.value * y, scaleAnim.value, contentH, viewportH))
        }
    }

    internal fun stopAnimations() {
        scope.launch {
            scaleAnim.stop()
            txAnim.stop()
            tyAnim.stop()
        }
    }

    val gestureModifier: Modifier
        get() = Modifier
            .pointerInput(doubleTapScale, onTap) {
                detectTapGestures(
                    onDoubleTap = { pos ->
                        if (scaleAnim.value > 1.05f) {
                            zoomTo(1f, pos.x, pos.y, centre = false)
                        } else {
                            zoomTo(doubleTapScale, pos.x, pos.y, centre = true)
                        }
                    },
                    onTap = { onTap?.invoke() },
                )
            }
            .pointerInput(maxScale, onScrollDown, onZoomEnd) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    stopAnimations()
                    val velocityTracker = VelocityTracker()
                    var totalDragY = 0f
                    var reportedScrollDown = false
                    var lastCentroid = Offset.Zero
                    var hadPinch = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        val centroid = event.calculateCentroid(useCurrent = true)
                        if (centroid != Offset.Unspecified) {
                            lastCentroid = centroid
                        }

                        if (pressed.size > 1 || zoom != 1f) {
                            hadPinch = true
                            val oldScale = scaleAnim.value
                            var newScale = oldScale * zoom
                            if (newScale < 1f) newScale = 1f - (1f - newScale) / 3f
                            if (newScale > maxScale) newScale = maxScale + (newScale - maxScale) / 3f
                            val cx = if (oldScale > 0f) (lastCentroid.x - txAnim.value) / oldScale else 0f
                            val cy = if (oldScale > 0f) (lastCentroid.y - tyAnim.value) / oldScale else 0f
                            val ntx = lastCentroid.x - newScale * cx + pan.x
                            val nty = lastCentroid.y - newScale * cy + pan.y
                            scope.launch {
                                scaleAnim.snapTo(newScale)
                                txAnim.snapTo(ntx)
                                tyAnim.snapTo(nty)
                            }
                            pressed.forEach { it.consume() }
                        } else if (pan != Offset.Zero) {
                            val change = pressed.first()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val cs = scaleAnim.value
                            val canPanX = cs * contentW > viewportW + 1f
                            val canPanY = cs * contentH > viewportH + 1f
                            if (canPanX || canPanY) {
                                totalDragY += pan.y
                                if (onScrollDown != null && !reportedScrollDown && totalDragY < -24f) {
                                    reportedScrollDown = true
                                    onScrollDown.invoke()
                                }
                                val ntx = if (canPanX) resist(txAnim.value + pan.x, cs, contentW, viewportW) else txAnim.value
                                val nty = if (canPanY) resist(tyAnim.value + pan.y, cs, contentH, viewportH) else tyAnim.value
                                scope.launch {
                                    txAnim.snapTo(ntx)
                                    tyAnim.snapTo(nty)
                                }
                                change.consume()
                            }
                        }
                    }

                    if (hadPinch) {
                        val settled = scaleAnim.value.coerceIn(1f, maxScale)
                        zoomTo(settled, lastCentroid.x, lastCentroid.y, centre = false)
                    } else {
                        val v = velocityTracker.calculateVelocity()
                        val cs = scaleAnim.value
                        val (loX, hiX) = range(cs, contentW, viewportW)
                        val (loY, hiY) = range(cs, contentH, viewportH)
                        scope.launch {
                            launch {
                                txAnim.updateBounds(lowerBound = loX, upperBound = hiX)
                                txAnim.animateDecay(v.x, decaySpec)
                                txAnim.updateBounds(lowerBound = null, upperBound = null)
                            }
                            launch {
                                tyAnim.updateBounds(lowerBound = loY, upperBound = hiY)
                                tyAnim.animateDecay(v.y, decaySpec)
                                tyAnim.updateBounds(lowerBound = null, upperBound = null)
                            }
                        }
                    }
                }
            }

    val contentModifier: Modifier
        get() = Modifier.graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0f)
            translationX = txAnim.value
            translationY = tyAnim.value
            scaleX = scaleAnim.value
            scaleY = scaleAnim.value
        }
}

/**
 * Free pan and zoom controller for images and PDF pages: pinch around fingers, pan with decay
 * fling and edge resistance, and double-tap zoom.
 */
@Composable
fun rememberZoomPanState(
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    contentWidthPx: Float,
    contentHeightPx: Float,
    maxScale: Float = 5f,
    doubleTapScale: Float = 2.5f,
    onTap: (() -> Unit)? = null,
    onScrollDown: (() -> Unit)? = null,
    onZoomEnd: ((Float) -> Unit)? = null,
): ZoomPanState {
    val scope = rememberCoroutineScope()
    val springs = app.stash.bookmarks.ui.motion.rememberStashSprings()
    val state = remember(scope, maxScale, doubleTapScale, onTap, onScrollDown, onZoomEnd, springs) {
        ZoomPanState(
            scope = scope,
            maxScale = maxScale,
            doubleTapScale = doubleTapScale,
            onTap = onTap,
            onScrollDown = onScrollDown,
            onZoomEnd = onZoomEnd,
            spatialSpec = springs.defaultSpatial,
        )
    }
    LaunchedEffect(viewportWidthPx, viewportHeightPx, contentWidthPx, contentHeightPx) {
        state.updateBounds(viewportWidthPx, viewportHeightPx, contentWidthPx, contentHeightPx)
    }
    return state
}
