package app.stash.bookmarks.screens.home

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TourTargetsRegistry
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class TourTargetKind { SEARCH, ADD, NAV }

private data class TourStep(val target: TourTargetKind, val icon: IconName, val title: String, val body: String)

private val STEPS = listOf(
    TourStep(TourTargetKind.SEARCH, IconName.Search, "Search everything", "Names, notes, article text, highlights, sites and #tags. It forgives typos."),
    TourStep(TourTargetKind.ADD, IconName.Add, "Save something", "Tap + to add a link, note or file. From other apps, use Share \u2192 Stash."),
    TourStep(
        TourTargetKind.NAV,
        IconName.CollectionsBookmark,
        "Library and Feeds",
        "Library holds collections and highlights. Feeds follows sites you like and reads them here.",
    ),
)

/** Room around the spotlit target, and the pointer's size. */
private val PAD = 6.dp
private val ARROW = 14.dp
/** Same gap as FloatingNavBar between the bar and the + button. */
private val NAV_GAP = 4.dp

private data class SpotRect(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float)

/**
 * Three tips over Home after the welcome pages. The scrim has a rounded cut-out that springs
 * from target to target (search field, + button, nav bar), ringed in primary, and the tip card
 * points at it. Drawn in a full-screen window over everything (RN `Portal`).
 * Port of `src/features/onboarding/HomeTour.tsx`.
 */
@Composable
fun HomeTour(onDone: () -> Unit) {
    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        // The tour draws its own scrim: no window dim.
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
        }
        TourContent(onDone)
    }
}

@Composable
private fun TourContent(onDone: () -> Unit) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val density = LocalDensity.current
    val measured by TourTargetsRegistry.rects.collectAsState()
    var i by remember { mutableIntStateOf(0) }
    val step = STEPS[i]
    val last = i == STEPS.lastIndex
    val navBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
    val topInsetPx = WindowInsets.statusBars.getTop(density).toFloat()

    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, springs.defaultEffects) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value },
    ) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val px = { d: androidx.compose.ui.unit.Dp -> with(density) { d.toPx() } }
        val gutter = px(StashLayout.gutter)
        val navH = px(StashLayout.navBarHeight)
        val navY = hPx - navBottomPx - px(StashLayout.navBarBottom) - navH
        val search = measured["search"]
        val rect = when (step.target) {
            TourTargetKind.ADD -> SpotRect(wPx - gutter - navH, navY, navH, navH, navH / 2)
            TourTargetKind.NAV -> SpotRect(gutter, navY, wPx - gutter * 2 - navH - px(NAV_GAP), navH, navH / 2)
            TourTargetKind.SEARCH -> if (search != null) {
                SpotRect(search.xPx, search.yPx, search.widthPx, search.heightPx, px(search.radiusDp))
            } else {
                SpotRect(gutter, topInsetPx + px(150.dp), wPx - gutter * 2, px(56.dp), px(28.dp))
            }
        }

        // The cut-out springs from target to target; the first one is placed without motion.
        val pad = px(PAD)
        val ax = remember { Animatable(rect.x - pad) }
        val ay = remember { Animatable(rect.y - pad) }
        val aw = remember { Animatable(rect.w + pad * 2) }
        val ah = remember { Animatable(rect.h + pad * 2) }
        val ar = remember { Animatable(rect.r + pad) }
        LaunchedEffect(rect) {
            launch { ax.animateTo(rect.x - pad, springs.defaultSpatial) }
            launch { ay.animateTo(rect.y - pad, springs.defaultSpatial) }
            launch { aw.animateTo(rect.w + pad * 2, springs.defaultSpatial) }
            launch { ah.animateTo(rect.h + pad * 2, springs.defaultSpatial) }
            launch { ar.animateTo(rect.r + pad, springs.defaultSpatial) }
        }

        val scrim = colors.scrim.copy(alpha = 0.6f)
        val ring = colors.primary
        val ringWidth = px(2.dp)
        Canvas(Modifier.fillMaxSize()) {
            val hole = RoundRect(
                left = ax.value,
                top = ay.value,
                right = ax.value + aw.value,
                bottom = ay.value + ah.value,
                cornerRadius = CornerRadius(ar.value, ar.value),
            )
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
                addRoundRect(hole)
            }
            drawPath(path, scrim)
            drawRoundRect(
                color = ring,
                topLeft = Offset(ax.value, ay.value),
                size = Size(aw.value, ah.value),
                cornerRadius = CornerRadius(ar.value, ar.value),
                style = Stroke(width = ringWidth),
            )
        }

        // The card sits on the far side of the target, its pointer aimed at the target's center.
        val below = rect.y + rect.h / 2 < hPx / 2
        val arrow = px(ARROW)
        val cardWidthPx = wPx - gutter * 2
        val arrowX = min(max(rect.x + rect.w / 2 - gutter - arrow / 2, px(28.dp)), cardWidthPx - px(28.dp) - arrow)
        val cardWidth = with(density) { cardWidthPx.toDp() }

        key(i) {
            val cardFade = remember { Animatable(0f) }
            LaunchedEffect(Unit) { cardFade.animateTo(1f, springs.defaultEffects) }
            Box(
                Modifier
                    .width(cardWidth)
                    .layout { measurable, constraints ->
                        val p = measurable.measure(constraints)
                        layout(p.width, p.height) {
                            val y = if (below) {
                                rect.y + rect.h + pad + arrow
                            } else {
                                rect.y - pad - arrow - p.height
                            }
                            p.place(IntOffset(gutter.roundToInt(), y.roundToInt()))
                        }
                    }
                    .graphicsLayer { alpha = cardFade.value },
            ) {
                // Pointer: a small rotated square peeking out of the card's edge.
                Box(
                    Modifier
                        .align(if (below) Alignment.TopStart else Alignment.BottomStart)
                        .offset {
                            IntOffset(
                                arrowX.roundToInt(),
                                if (below) (-arrow / 2 + px(1.dp)).roundToInt() else (arrow / 2 - px(1.dp)).roundToInt(),
                            )
                        }
                        .size(ARROW)
                        .graphicsLayer { rotationZ = 45f }
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.surfaceContainerHigh),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(colors.surfaceContainerHigh)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Ico(step.icon, size = 22.dp, tint = colors.onPrimaryContainer)
                        }
                        StashText(text = step.title, variant = StashTypeVariant.TitleMediumEmphasized, modifier = Modifier.weight(1f))
                        StashText(text = "${i + 1} of ${STEPS.size}", variant = StashTypeVariant.LabelLarge, color = colors.onSurfaceVariant)
                    }
                    StashText(text = step.body, variant = StashTypeVariant.BodyMedium, color = colors.onSurfaceVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        if (!last) {
                            StashButton(onClick = onDone, label = "Skip tour", variant = StashButtonVariant.TEXT, size = ButtonSizeName.S)
                        }
                        StashButton(
                            onClick = { if (last) onDone() else i += 1 },
                            label = if (last) "Done" else "Next",
                            size = ButtonSizeName.S,
                        )
                    }
                }
            }
        }
    }
}
