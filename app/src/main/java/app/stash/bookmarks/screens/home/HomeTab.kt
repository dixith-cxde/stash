package app.stash.bookmarks.screens.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.R
import app.stash.bookmarks.data.model.FeedFolders
import app.stash.bookmarks.data.model.SmartFilter
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.StashModel.FeedFilter
import app.stash.bookmarks.data.model.StashModel.StashFeedItem
import app.stash.bookmarks.data.model.Totals
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.nav.Tab
import app.stash.bookmarks.screens.components.CollectionCarousel
import app.stash.bookmarks.screens.components.MasonryGrid
import app.stash.bookmarks.screens.components.fullBleed
import app.stash.bookmarks.screens.components.fullLine
import app.stash.bookmarks.screens.components.masonryItems
import app.stash.bookmarks.screens.components.rememberCollections
import app.stash.bookmarks.screens.select.ItemSelection
import app.stash.bookmarks.screens.select.SelectionMode
import app.stash.bookmarks.screens.select.rememberTabFocused
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.data.rememberSettings
import app.stash.bookmarks.ui.kit.EmptyState
import app.stash.bookmarks.ui.kit.GroupItem
import app.stash.bookmarks.ui.kit.SearchPill
import app.stash.bookmarks.ui.kit.SelectionScope
import app.stash.bookmarks.ui.kit.StashButtonGroup
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.StatusScrim
import app.stash.bookmarks.ui.kit.TopRow
import app.stash.bookmarks.ui.kit.rememberSelectionController
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.rememberChromeNestedScroll
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val FILTERS = listOf(
    GroupItem(FeedFilter.ALL, "All"),
    GroupItem(FeedFilter.FAVORITES, "Favorites"),
    GroupItem(FeedFilter.LINKS, "Links"),
    GroupItem(FeedFilter.PDFS, "PDFs"),
    GroupItem(FeedFilter.NOTES, "Notes"),
    GroupItem(FeedFilter.QUOTES, "Quotes"),
)

/**
 * Home: brand line, search pill, the collection carousel, type filters and the masonry feed of
 * everything saved (folders first; what's inside a folder shows only in it). Long press a card
 * to start selecting; the selection bar replaces the nav bar meanwhile. On first launch it
 * opens the welcome pages, then a short tour; once a day it looks for a newer release.
 * Port of `src/app/(tabs)/index.tsx`.
 */
@Composable
fun HomeTab() {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    val stash = LocalStash.current
    val springs = rememberStashSprings()
    val gridState = rememberLazyStaggeredGridState()
    val chromeScroll = rememberChromeNestedScroll()

    val totals = rememberDbQuery(Totals()) { loadTotals() }.data
    val collections = rememberCollections().data
    val feedResult = rememberDbQuery(emptyList<StashFeedItem>()) {
        loadFeed(SmartFilter(), folders = FeedFolders.Home)
    }
    val feed = feedResult.data
    var filter by rememberSaveable { mutableStateOf(FeedFilter.ALL) }
    val visible = remember(feed, filter) { feed.filter { StashModel.matchesFilter(it, filter) } }

    val selection = rememberSelectionController()
    val focused = rememberTabFocused(Tab.HOME)
    val visibleKeys = remember(visible) { visible.filter { it !is StashFeedItem.FolderEntry }.map { it.key } }
    SelectionMode(selection, visibleKeys, focused)
    val shownBookmarks = remember(visible) { visible.mapNotNull { (it as? StashFeedItem.BookmarkEntry)?.item } }
    val shownHighlights = remember(visible) { visible.mapNotNull { (it as? StashFeedItem.HighlightEntry)?.highlight } }

    // First launch: the welcome pages, then a short tour of Home.
    val settings by rememberSettings()
    val onboarded = settings.onboarded
    LaunchedEffect(onboarded) {
        if (onboarded) return@LaunchedEffect
        delay(300)
        nav.push(Route.Welcome)
    }
    // Once a day at most: a quiet look for a newer release on GitHub.
    LaunchedEffect(onboarded) {
        if (!onboarded) return@LaunchedEffect
        val updates = stash.app.updateManager
        val r = runCatching { updates.dailyUpdateCheck() }.getOrNull() ?: return@LaunchedEffect
        showSnackbar(
            "Stash ${r.version} is available",
            // Downloads right here; Settings shows the progress.
            StashSnackAction("Update") {
                // The download must outlive this screen (Settings shows its progress).
                MainScope().launch { runCatching { updates.installRelease(r) } }
                nav.push(Route.Settings)
            },
        )
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val firstOffsetPx = { if (gridState.firstVisibleItemIndex > 0) 10_000f else gridState.firstVisibleItemScrollOffset.toFloat() }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        SelectionScope(selection) {
            MasonryGrid(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(chromeScroll),
                state = gridState,
                contentPadding = PaddingValues(
                    start = StashLayout.gutter,
                    end = StashLayout.gutter,
                    top = statusTop,
                    bottom = StashLayout.navBarClearance + navBottom,
                ),
            ) {
                fullLine(key = "home-header", contentType = "header") {
                    Column(Modifier.fullBleed()) {
                        TopRow(
                            leading = { Brand(detail = "${totals.all} saved \u00B7 ${totals.unread} to read") },
                            trailing = {
                                StashIconButton(
                                    icon = IconName.Settings,
                                    accessibilityLabel = "Settings",
                                    onClick = { nav.push(Route.Settings) },
                                )
                            },
                        )
                        SearchPill(onOpen = { origin -> nav.push(Route.Find(), origin) })
                        CollectionCarousel(collections = collections)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = StashLayout.gutter, end = StashLayout.gutter, top = 20.dp, bottom = 4.dp),
                        ) {
                            StashButtonGroup(
                                items = FILTERS,
                                value = filter,
                                onChange = { filter = it },
                                accessibilityLabel = "Filter by type",
                            )
                        }
                    }
                }
                if (visible.isNotEmpty()) {
                    masonryItems(visible, springs)
                } else if (!feedResult.loading) {
                    fullLine(key = "home-empty", contentType = "empty") {
                        EmptyState(
                            title = if (filter == FeedFilter.ALL) "Nothing saved yet" else "Nothing here yet",
                            body = if (filter == FeedFilter.ALL) {
                                "Share a link, PDF or text to Stash from any app, or tap + to add one."
                            } else if (filter == FeedFilter.FAVORITES) {
                                "Star something and it shows up here, and at the top of Home."
                            } else {
                                "Items of this type will show up here."
                            },
                        )
                    }
                }
            }
        }
        StatusScrim(scrollOffsetPx = firstOffsetPx)
        ItemSelection(controller = selection, bookmarks = shownBookmarks, highlights = shownHighlights)
    }
    if (onboarded && !settings.tourDone && focused) {
        HomeTour(onDone = { stash.settings.setTourDone(true) })
    }
}

/** The quiet brand line in Home's top row: the loop mark, "Stash" and the counts. */
@Composable
private fun Brand(detail: String) {
    val colors = StashTheme.colors
    Row(
        modifier = Modifier.clearAndSetSemantics {
            heading()
            contentDescription = "Stash, $detail"
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The splash logo is a 864px canvas whose loop sits centered in ~51% of it: draw it
        // larger and let the 24x20 box frame the loop.
        Box(Modifier.size(width = 24.dp, height = 20.dp), contentAlignment = Alignment.Center) {
            Image(
                painter = painterResource(R.drawable.splashscreen_logo),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colors.primary),
                modifier = Modifier
                    .wrapContentSize(unbounded = true)
                    .requiredSize(47.dp),
            )
        }
        StashText(
            text = "Stash",
            variant = StashTypeVariant.TitleMediumEmphasized,
            color = colors.onSurface,
            style = TextStyle(fontWeight = FontWeight.Bold),
        )
        StashText(
            text = detail,
            variant = StashTypeVariant.LabelMedium,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
