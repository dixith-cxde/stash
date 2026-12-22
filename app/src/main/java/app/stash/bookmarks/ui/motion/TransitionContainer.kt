package app.stash.bookmarks.ui.motion

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.StashTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class TransitionKind {
    CONTAINER,
    AXIS_Y,
    AXIS_X,
}

@Immutable
data class TransitionOrigin(
    val xPx: Float,
    val yPx: Float,
    val widthPx: Float,
    val heightPx: Float,
    val cornerDp: Dp,
    val color: Color,
)

/**
 * Coordinates container-transform origins between source cards and destination screens,
 * mirroring `src/motion/transition/store.ts` & `useContainerSource.ts`.
 */
object TransitionStore {
    private val seq = AtomicLong(0L)
    val origins = mutableStateMapOf<String, TransitionOrigin>()
    var activeId by mutableStateOf<String?>(null)
        private set
    var claimedId by mutableStateOf<String?>(null)
        private set

    fun nextId(): String = "origin-${seq.incrementAndGet()}"

    fun open(id: String, origin: TransitionOrigin) {
        origins[id] = origin
        activeId = id
        claimedId = null
    }

    fun claim(id: String) {
        claimedId = id
    }

    fun settle(id: String) {
        origins.remove(id)
        if (activeId == id) activeId = null
        if (claimedId == id) claimedId = null
    }

    fun isHidden(id: String): Boolean = activeId == id
}

val LocalTransitionClose = staticCompositionLocalOf<() -> Unit> { {} }

private const val CLAIM_TIMEOUT_MS = 600L
private const val BACK_COMMIT_FRACTION = 0.3f
private val BACK_COMMIT_VELOCITY = 800.dp
private val BACK_EDGE_WIDTH = 24.dp

@Composable
fun rememberContainerSource(
    corner: Dp,
    color: Color,
    onNavigate: (originId: String) -> Unit,
): ContainerSourceHandle {
    val scope = rememberCoroutineScope()
    val id = remember { TransitionStore.nextId() }
    val hidden = TransitionStore.isHidden(id)

    return remember(id, corner, color, hidden, onNavigate) {
        ContainerSourceHandle(
            id = id,
            hidden = hidden,
            openAt = { rect ->
                if (rect == null) {
                    onNavigate(id)
                } else {
                    TransitionStore.open(
                        id,
                        TransitionOrigin(
                            xPx = rect.left,
                            yPx = rect.top,
                            widthPx = rect.width,
                            heightPx = rect.height,
                            cornerDp = corner,
                            color = color,
                        ),
                    )
                    onNavigate(id)
                    scope.launch {
                        delay(CLAIM_TIMEOUT_MS)
                        if (TransitionStore.activeId == id && TransitionStore.claimedId != id) {
                            TransitionStore.settle(id)
                        }
                    }
                }
            },
        )
    }
}

@Immutable
data class ContainerSourceHandle(
    val id: String,
    val hidden: Boolean,
    val openAt: (Rect?) -> Unit,
)

private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)
private fun band(p: Float, a: Float, b: Float): Float = clamp01((p - a) / (b - a))

/**
 * Animates a pushed screen in and out (`src/motion/transition/TransitionScreen.tsx`,
 * `docs/animation.md` §6):
 * - CONTAINER: grows out of the tapped card and shrinks back into it on `defaultSpatial`
 *   (scrim 0..0.32 on `defaultEffects`, page content in 0.12..0.45, card color out 0.12..0.45).
 * - AXIS_Y / AXIS_X: slides 30dp on `defaultSpatial` and fades on `defaultEffects`.
 * - Edge swipe predictive-back preview: scales to 0.9, shifts toward swipe, rounds corners to 28dp.
 * - Reduced motion: plain cross-fade on effects springs.
 */
@Composable
fun TransitionScreen(
    kind: TransitionKind,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    originId: String? = null,
    background: Color = MaterialTheme.colorScheme.surface,
    content: @Composable BoxScope.() -> Unit,
) {
    val springs = rememberStashSprings()
    val reduced = StashTheme.isReducedMotion
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val origin = remember(originId) { originId?.let { TransitionStore.origins[it] } }
    DisposableEffect(originId) {
        if (originId != null) TransitionStore.claim(originId)
        onDispose {
            if (originId != null) TransitionStore.settle(originId)
        }
    }

    val effectiveKind = when {
        reduced -> null // fade-only
        kind == TransitionKind.CONTAINER && origin == null -> TransitionKind.AXIS_Y
        else -> kind
    }
    val fadeOnly = effectiveKind == null

    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val p = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    val back = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch { p.animateTo(1f, springs.defaultSpatial) }
        launch { fade.animateTo(1f, springs.defaultEffects) }
    }

    fun triggerClose(velocity: Float = 0f) {
        if (closing) return
        closing = true
        scope.launch {
            launch { fade.animateTo(0f, springs.fastEffects) }
            p.animateTo(0f, springs.defaultSpatial, initialVelocity = velocity)
            if (originId != null) TransitionStore.settle(originId)
            onDismiss()
        }
    }

    BackHandler { triggerClose(0f) }

    val scrimColor = MaterialTheme.colorScheme.scrim
    val scrimAlpha = MotionSpec.scrimOpacity * clamp01(if (effectiveKind == TransitionKind.CONTAINER) p.value else fade.value)

    val pvB = back.value
    val pvScale = 1f - (1f - MotionSpec.backMinScale) * pvB
    val pvCornerDp = MotionSpec.backCorner * pvB
    val backMarginPx = with(density) { MotionSpec.backMargin.toPx() }
    val pvShiftPx = if (boxSize.width > 0) (boxSize.width / 20f - backMarginPx) * pvB else 0f

    val sharedAxisPx = with(density) { MotionSpec.sharedAxisDistance.toPx() }
    val commitVelocityPx = with(density) { BACK_COMMIT_VELOCITY.toPx() }

    CompositionLocalProvider(LocalTransitionClose provides { triggerClose(0f) }) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onSizeChanged { boxSize = it },
        ) {
            // Scrim
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimColor.copy(alpha = scrimAlpha)),
            )

            val w = boxSize.width.toFloat().coerceAtLeast(1f)
            val h = boxSize.height.toFloat().coerceAtLeast(1f)

            if (effectiveKind == TransitionKind.CONTAINER && origin != null) {
                val t = p.value
                val curX = origin.xPx + (0f - origin.xPx) * t + pvShiftPx
                val curY = origin.yPx + (0f - origin.yPx) * t
                val curW = origin.widthPx + (w - origin.widthPx) * t
                val curH = origin.heightPx + (h - origin.heightPx) * t
                val corner = max(pvCornerDp.value, origin.cornerDp.value * (1f - clamp01(t))).dp

                val curWdp = with(density) { curW.toDp() }
                val curHdp = with(density) { curH.toDp() }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(curX.roundToInt(), curY.roundToInt()) }
                        .size(curWdp, curHdp)
                        .graphicsLayer {
                            scaleX = pvScale
                            scaleY = pvScale
                        }
                        .clip(RoundedCornerShape(corner))
                        .background(background),
                ) {
                    val cardOverlayAlpha = 1f - band(t, 0.12f, 0.45f)
                    if (cardOverlayAlpha > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(origin.color.copy(alpha = cardOverlayAlpha)),
                        )
                    }
                    val contentAlpha = band(t, 0.12f, 0.45f)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = contentAlpha
                                transformOrigin = TransformOrigin(0f, 0f)
                            },
                        content = content,
                    )
                }
            } else {
                val axisOffset = (1f - p.value) * sharedAxisPx
                val tx = (if (effectiveKind == TransitionKind.AXIS_X) axisOffset else 0f) + pvShiftPx
                val ty = if (effectiveKind == TransitionKind.AXIS_Y) axisOffset else 0f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = fade.value
                            translationX = tx
                            translationY = ty
                            scaleX = pvScale
                            scaleY = pvScale
                        }
                        .clip(RoundedCornerShape(pvCornerDp))
                        .background(background),
                    content = content,
                )
            }

            // Left & Right predictive back edge strips
            EdgeBackStrip(
                fromLeft = true,
                widthPx = w,
                commitVelocityPx = commitVelocityPx,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(BACK_EDGE_WIDTH)
                    .fillMaxHeight(),
                onUpdate = { progress -> scope.launch { back.snapTo(progress) } },
                onRelease = { velocity ->
                    if (back.value > BACK_COMMIT_FRACTION || velocity > commitVelocityPx) {
                        scope.launch { back.animateTo(0f, springs.defaultSpatial) }
                        triggerClose(-abs(velocity) / w)
                    } else {
                        scope.launch { back.animateTo(0f, springs.defaultSpatial, initialVelocity = -velocity / w) }
                    }
                },
            )
            EdgeBackStrip(
                fromLeft = false,
                widthPx = w,
                commitVelocityPx = commitVelocityPx,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(BACK_EDGE_WIDTH)
                    .fillMaxHeight(),
                onUpdate = { progress -> scope.launch { back.snapTo(progress) } },
                onRelease = { velocity ->
                    if (back.value > BACK_COMMIT_FRACTION || velocity > commitVelocityPx) {
                        scope.launch { back.animateTo(0f, springs.defaultSpatial) }
                        triggerClose(-abs(velocity) / w)
                    } else {
                        scope.launch { back.animateTo(0f, springs.defaultSpatial, initialVelocity = -velocity / w) }
                    }
                },
            )
        }
    }
}

@Composable
private fun EdgeBackStrip(
    fromLeft: Boolean,
    widthPx: Float,
    commitVelocityPx: Float,
    modifier: Modifier,
    onUpdate: (Float) -> Unit,
    onRelease: (Float) -> Unit,
) {
    val density = LocalDensity.current
    val slopX = with(density) { 8.dp.toPx() }
    val failY = with(density) { 30.dp.toPx() }

    Box(
        modifier = modifier.pointerInput(fromLeft, widthPx, commitVelocityPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startX = down.position.x
                val startY = down.position.y
                var active = false
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    tracker.addPosition(change.uptimeMillis, change.position)

                    val dx = change.position.x - startX
                    val dy = change.position.y - startY
                    if (!active) {
                        if (abs(dy) > failY) break
                        if ((fromLeft && dx > slopX) || (!fromLeft && dx < -slopX)) {
                            active = true
                        }
                    }
                    if (active) {
                        change.consume()
                        val progress = clamp01((if (fromLeft) dx else -dx) / widthPx)
                        onUpdate(progress)
                    }
                }
                if (active) {
                    val vx = tracker.calculateVelocity().x
                    val v = if (fromLeft) vx else -vx
                    onRelease(v)
                }
            }
        },
    )
}
