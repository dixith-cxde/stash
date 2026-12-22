package app.stash.bookmarks.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.CollectionSummary
import app.stash.bookmarks.data.model.Totals
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.nav.Tab
import app.stash.bookmarks.screens.components.CollectionCard
import app.stash.bookmarks.screens.components.PILL_LEFT
import app.stash.bookmarks.screens.components.PILL_RIGHT
import app.stash.bookmarks.screens.components.SmartViewTile
import app.stash.bookmarks.screens.components.TileTone
import app.stash.bookmarks.screens.components.rememberCollections
import app.stash.bookmarks.screens.select.CollectionSelection
import app.stash.bookmarks.screens.select.SelectionMode
import app.stash.bookmarks.screens.select.rememberTabFocused
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.EmptyState
import app.stash.bookmarks.ui.kit.MenuOption
import app.stash.bookmarks.ui.kit.Overline
import app.stash.bookmarks.ui.kit.SectionHeader
import app.stash.bookmarks.ui.kit.SelectionScope
import app.stash.bookmarks.ui.kit.SortButton
import app.stash.bookmarks.ui.kit.StatusScrim
import app.stash.bookmarks.ui.kit.rememberSelectionController
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.rememberChromeNestedScroll
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme

private enum class LibrarySort { RECENT, NAME, SIZE }

private val SORT_OPTIONS = listOf(
    MenuOption(LibrarySort.RECENT, "Recent", IconName.Schedule),
    MenuOption(LibrarySort.NAME, "Name", IconName.Title),
    MenuOption(LibrarySort.SIZE, "Size", IconName.Layers),
)

private fun comparatorFor(sort: LibrarySort): Comparator<CollectionSummary> = when (sort) {
    LibrarySort.RECENT -> compareByDescending { it.node.updatedAt }
    LibrarySort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.node.name }
    LibrarySort.SIZE -> compareByDescending { it.node.itemCount }
}

/** RN `LIST_GAP`: the gap between the halves of a pill pair. */
private val LIST_GAP = 2.dp

/**
 * Library: the four smart views (All items, PDFs, Notes, Highlights) as pill pairs, then every
 * collection as two-up cards with a sort menu. Long press a collection to select; several can
 * be merged or deleted together.
 * Port of `src/app/(tabs)/library.tsx`.
 */
@Composable
fun LibraryTab() {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val listState = rememberLazyListState()
    val chromeScroll = rememberChromeNestedScroll()
    val totals = rememberDbQuery(Totals()) { loadTotals() }.data
    val collectionsResult = rememberCollections()
    val collections = collectionsResult.data
    var sort by rememberSaveable { mutableStateOf(LibrarySort.RECENT) }
    val sorted = remember(collections, sort) { collections.sortedWith(comparatorFor(sort)) }
    val rows = remember(sorted) { sorted.chunked(2) }
    val indexOf = remember(sorted) { sorted.withIndex().associate { (i, c) -> c.node.id to i } }

    val selection = rememberSelectionController()
    val focused = rememberTabFocused(Tab.LIBRARY)
    val keys = remember(sorted) { sorted.map { it.node.id } }
    SelectionMode(selection, keys, focused)

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scrollPx = { if (listState.firstVisibleItemIndex > 0) 10_000f else listState.firstVisibleItemScrollOffset.toFloat() }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        SelectionScope(selection) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(chromeScroll),
                contentPadding = PaddingValues(top = statusTop + 8.dp, bottom = StashLayout.navBarClearance + navBottom),
            ) {
                item(key = "smart", contentType = "smart") {
                    Column {
                        Overline("Smart views")
                        Column(
                            Modifier.padding(horizontal = StashLayout.gutter),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(LIST_GAP)) {
                                SmartViewTile(
                                    route = Route.Collection("all"),
                                    label = "All items",
                                    corners = PILL_LEFT,
                                    detail = totals.all.toString(),
                                    icon = IconName.GridView,
                                    tile = TileTone(colors.surfaceContainerHighest, colors.onSecondaryContainer),
                                    modifier = Modifier.weight(1f),
                                )
                                SmartViewTile(
                                    route = Route.Collection("pdfs"),
                                    label = "PDFs",
                                    corners = PILL_RIGHT,
                                    detail = if (totals.pdfsInProgress > 0) {
                                        "${totals.pdfs} \u00B7 ${totals.pdfsInProgress} in progress"
                                    } else {
                                        totals.pdfs.toString()
                                    },
                                    glyph = "PDF",
                                    tile = TileTone(colors.tertiaryContainer, colors.onTertiaryContainer),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(LIST_GAP)) {
                                SmartViewTile(
                                    route = Route.Collection("notes"),
                                    label = "Notes",
                                    corners = PILL_LEFT,
                                    detail = totals.notes.toString(),
                                    icon = IconName.Markdown,
                                    tile = TileTone(colors.secondaryContainer, colors.onSecondaryContainer),
                                    modifier = Modifier.weight(1f),
                                )
                                SmartViewTile(
                                    route = Route.Collection("highlights"),
                                    label = "Highlights",
                                    corners = PILL_RIGHT,
                                    detail = totals.highlights.toString(),
                                    icon = IconName.InkHighlighter,
                                    tile = TileTone(colors.primaryContainer, colors.onPrimaryContainer),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                item(key = "collections-header", contentType = "header") {
                    SectionHeader(
                        title = "Collections",
                        trailing = { SortButton(options = SORT_OPTIONS, value = sort, onChange = { sort = it }) },
                    )
                }
                if (sorted.isEmpty() && !collectionsResult.loading) {
                    item(key = "empty", contentType = "empty") {
                        EmptyState(
                            title = "No collections yet",
                            body = "Group what you save: research, recipes, a trip. Tap + and choose Collection to start one.",
                        )
                    }
                } else {
                    items(
                        count = rows.size,
                        key = { r -> rows[r].joinToString("|") { it.node.id } },
                        contentType = { "row" },
                    ) { r ->
                        val row = rows[r]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = springs.defaultEffects,
                                    placementSpec = LayoutMotion.reflowSpec(springs),
                                    fadeOutSpec = springs.fastEffects,
                                )
                                .padding(horizontal = StashLayout.gutter)
                                .padding(top = if (r == 0) 0.dp else StashLayout.gridGap),
                            horizontalArrangement = Arrangement.spacedBy(StashLayout.gridGap),
                        ) {
                            row.forEach { c ->
                                androidx.compose.runtime.key(c.node.id) {
                                    CollectionCard(
                                        c = c,
                                        index = indexOf[c.node.id] ?: 0,
                                        height = 168.dp,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        StatusScrim(scrollOffsetPx = scrollPx)
        CollectionSelection(controller = selection, collections = sorted)
    }
}
