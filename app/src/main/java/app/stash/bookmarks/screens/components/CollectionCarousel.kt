package app.stash.bookmarks.screens.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.CollectionSummary
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.nav.Tab
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TransformCard
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/** M3 carousel values (androidx CarouselDefaults + samples): small item 56, gap 8, corner 28. */
private val SMALL = 56.dp
private val GAP = 8.dp
private val CORNER = 28.dp
private val HEIGHT = 112.dp

@Immutable
private data class CarouselEntry(
    val key: String,
    val route: Route,
    val label: String,
    val detail: String,
    val icon: String,
    val bg: Color,
    val fg: Color,
    val accent: Color,
)

/**
 * Hero carousel of collections: one large item and a small one peeking at the end. As you
 * scroll, the large item shrinks out to the left while the small one grows into its place.
 * Ends with a "New collection" card and a "Show all" text button (opens Library).
 * Port of `src/features/collections/CollectionCarousel.tsx`.
 */
@Composable
fun CollectionCarousel(collections: List<CollectionSummary>, modifier: Modifier = Modifier) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val nav = LocalNavigator.current
    val entries = remember(collections, dark, colors) {
        collections.map { c ->
            val tone = CollectionTonesEngine.collectionTones(StashModel.folderSeed(c.node.folder), dark)
            CarouselEntry(
                key = c.node.id,
                route = Route.Collection(c.node.id),
                label = c.node.name,
                detail = Formatters.plural(c.node.itemCount, "item"),
                icon = StashModel.folderIcon(c.node.folder),
                bg = tone.container,
                fg = tone.onContainer,
                accent = tone.accent,
            )
        } + CarouselEntry(
            key = "new",
            route = Route.CollectionNew(),
            label = "New collection",
            detail = "Group what you save",
            icon = "add",
            bg = colors.primaryContainer,
            fg = colors.onPrimaryContainer,
            accent = colors.primary,
        )
    }

    Column(modifier.padding(top = 16.dp)) {
        BoxWithConstraints(
            Modifier
                .padding(horizontal = StashLayout.gutter)
                .fillMaxWidth()
                .height(HEIGHT),
        ) {
            val density = LocalDensity.current
            val view = maxWidth
            // A lone card (no collections yet) takes the whole width instead of leaving a gap.
            val large = if (entries.size == 1) view else view - SMALL - GAP
            val step = large + GAP
            val stepPx = with(density) { step.toPx() }
            val largePx = with(density) { large.toPx() }
            val smallPx = with(density) { SMALL.toPx() }
            val gapPx = with(density) { GAP.toPx() }
            val scroll = rememberScrollState()
            val springs = rememberStashSprings()
            val decay = rememberSplineBasedDecay<Float>()
            val fling = remember(scroll, stepPx, decay, springs) {
                StepSnapFling(scroll, stepPx, decay, springs.defaultSpatialSpec())
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "Collections" }
                    .horizontalScroll(scroll, flingBehavior = fling),
            ) {
                Box(
                    Modifier
                        .width(step * (entries.size - 1) + view)
                        .height(HEIGHT),
                ) {
                    entries.forEachIndexed { index, e ->
                        androidx.compose.runtime.key(e.key) {
                            CarouselItem(
                                e = e,
                                index = index,
                                scroll = scroll,
                                stepPx = stepPx,
                                largePx = largePx,
                                smallPx = smallPx,
                                gapPx = gapPx,
                            )
                        }
                    }
                }
            }
        }
        StashButton(
            onClick = { nav.selectTab(Tab.LIBRARY) },
            label = "Show all",
            variant = StashButtonVariant.TEXT,
            size = ButtonSizeName.XS,
            modifier = Modifier
                .align(Alignment.End)
                .padding(end = StashLayout.gutter, top = 4.dp),
        )
    }
}

/** Keylines: item k shrinks out to the left while k+1 grows to large; later items wait small. */
private fun frameOf(x: Float, index: Int, step: Float, large: Float, small: Float, gap: Float): Pair<Float, Float> {
    val f = x / step
    val k = floor(f).toInt()
    val u = f - k
    val d = index - k
    var left: Float
    val w: Float
    if (d < 0) {
        w = small
        left = -(small + gap) * (u - d)
    } else if (d == 0) {
        w = large - (large - small) * u
        left = -(small + gap) * u
    } else {
        val firstW = large - (large - small) * u
        val secondW = small + (large - small) * u
        left = -(small + gap) * u + firstW + gap
        w = if (d == 1) secondW else small
        if (d > 1) left += secondW + gap + (d - 2) * (small + gap)
    }
    return (x + left) to w
}

@Composable
private fun CarouselItem(
    e: CarouselEntry,
    index: Int,
    scroll: ScrollState,
    stepPx: Float,
    largePx: Float,
    smallPx: Float,
    gapPx: Float,
) {
    val nav = LocalNavigator.current
    Box(
        Modifier
            // Width and position follow the scroll in the layout phase: no recomposition per frame.
            .layout { measurable, constraints ->
                val (tx, w) = frameOf(scroll.value.toFloat(), index, stepPx, largePx, smallPx, gapPx)
                val wPx = w.roundToInt().coerceAtLeast(0)
                val h = constraints.maxHeight
                val p = measurable.measure(Constraints.fixed(wPx, h))
                layout(wPx, h) { p.place(tx.roundToInt(), 0) }
            },
    ) {
        TransformCard(
            color = e.bg,
            onOpen = { origin -> nav.push(e.route, origin) },
            modifier = Modifier.fillMaxSize(),
            corner = CORNER,
            accessibilityLabel = "${e.label}, ${e.detail}",
        ) {
            ShapeView(
                name = MaterialShapeName.PILL,
                size = 104.dp,
                color = e.accent,
                rotation = if (index % 2 == 1) 18f else -12f,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 30.dp, y = (-28).dp),
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(Modifier.size(24.dp)) {
                    Ico(e.icon, size = 24.dp, tint = e.fg)
                }
                Column(
                    Modifier
                        .layout { measurable, constraints ->
                            // Fixed 240dp text column, clipped by the card when narrow.
                            val p = measurable.measure(Constraints.fixedWidth(240.dp.roundToPx()))
                            layout(min(p.width, constraints.maxWidth), p.height) { p.place(0, 0) }
                        }
                        .graphicsLayer {
                            val f = scroll.value / stepPx
                            val near = 1f - min(1f, abs(index - f))
                            alpha = near * near
                        },
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    StashText(
                        text = e.label,
                        variant = StashTypeVariant.TitleMediumEmphasized,
                        color = e.fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    StashText(
                        text = e.detail,
                        variant = StashTypeVariant.LabelMedium,
                        color = e.fg.copy(alpha = e.fg.alpha * 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Snaps the rail to whole steps after a fling (RN `snapToInterval` + `decelerationRate="fast"`):
 * at most one step from where the fling started.
 */
private class StepSnapFling(
    private val state: ScrollState,
    private val stepPx: Float,
    private val decay: DecayAnimationSpec<Float>,
    private val snapSpec: AnimationSpec<Float>,
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (stepPx <= 0f) return initialVelocity
        val start = state.value.toFloat()
        val projected = decay.calculateTargetValue(start, initialVelocity)
        val base = floor(start / stepPx)
        val raw = (projected / stepPx).roundToInt().toFloat()
        val targetIndex = raw.coerceIn(base, base + 1f)
        val target = (targetIndex * stepPx).coerceIn(0f, state.maxValue.toFloat())
        var last = start
        animate(
            initialValue = start,
            targetValue = target,
            initialVelocity = initialVelocity,
            animationSpec = snapSpec,
        ) { value, _ ->
            val consumed = scrollBy(value - last)
            last += consumed
        }
        return 0f
    }
}
