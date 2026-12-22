package app.stash.bookmarks.screens.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import app.stash.bookmarks.data.model.StashModel.StashFeedItem
import app.stash.bookmarks.ui.kit.SelectKey
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.StashSprings
import app.stash.bookmarks.ui.theme.StashLayout

/** Content type of a feed card, so the grid reuses compositions of the same kind. */
private fun feedContentType(f: StashFeedItem): String = when (f) {
    is StashFeedItem.FolderEntry -> "folder"
    is StashFeedItem.HighlightEntry -> "quote"
    is StashFeedItem.BookmarkEntry -> "b"
}

/**
 * Adds the masonry cards to a two-column [LazyVerticalStaggeredGrid]. Each card goes to the
 * shorter column (like `masonry()`), keys stay stable across filter changes so cards that stay
 * glide to their new slots (`reflow`) while the rest fade in or out. Every card is wrapped in
 * [SelectKey] with its feed key ("b:…", "h:…", "d:…").
 * Port of `src/features/feed/Masonry.tsx`.
 */
fun LazyStaggeredGridScope.masonryItems(items: List<StashFeedItem>, springs: StashSprings) {
    items(
        count = items.size,
        key = { items[it].key },
        contentType = { feedContentType(items[it]) },
        // A lone card spans both columns so it doesn't sit small beside empty space.
        span = { if (items.size == 1) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane },
    ) { i ->
        val f = items[i]
        SelectKey(f.key) {
            FeedCard(
                f = f,
                modifier = Modifier.animateItem(
                    fadeInSpec = springs.defaultEffects,
                    placementSpec = LayoutMotion.reflowSpec(springs),
                    fadeOutSpec = springs.fastEffects,
                ),
            )
        }
    }
}

/** A full-width row inside a masonry grid (headers, chips, footers). */
fun LazyStaggeredGridScope.fullLine(
    key: Any,
    contentType: Any? = null,
    content: @Composable () -> Unit,
) {
    item(key = key, contentType = contentType, span = StaggeredGridItemSpan.FullLine) { content() }
}

/**
 * The two-column masonry grid with [StashLayout.gutter] side padding and [StashLayout.gridGap]
 * gaps. Use [fullBleed] on full-line rows that must reach the screen edges.
 */
@Composable
fun MasonryGrid(
    modifier: Modifier = Modifier,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = StashLayout.gutter),
    content: LazyStaggeredGridScope.() -> Unit,
) {
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(StashLayout.gridGap),
        verticalItemSpacing = StashLayout.gridGap,
        content = content,
    )
}

/**
 * Lets a full-line grid row ignore the grid's side padding ([bleed] on each side), so headers
 * keep their own edge-to-edge layout.
 */
fun Modifier.fullBleed(bleed: Dp = StashLayout.gutter): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val p = measurable.measure(constraints)
        return@layout layout(p.width, p.height) { p.place(0, 0) }
    }
    val side = bleed.roundToPx()
    val maxW = constraints.maxWidth + side * 2
    val p = measurable.measure(constraints.copy(minWidth = maxW, maxWidth = maxW))
    layout(constraints.maxWidth, p.height) { p.place(-side, 0) }
}
