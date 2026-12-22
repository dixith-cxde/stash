package app.stash.bookmarks.screens.feeds

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.net.Uri
import app.stash.bookmarks.data.model.FeedItemWithFeed
import app.stash.bookmarks.data.model.FeedWithCounts
import app.stash.bookmarks.data.model.SmartFilter
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.feeds.FeedNotifier
import app.stash.bookmarks.domain.feeds.dayLabel
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Tab
import app.stash.bookmarks.state.IntentEvent
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.EmptyState
import app.stash.bookmarks.ui.kit.GroupItem
import app.stash.bookmarks.ui.kit.ListPosition
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashButtonGroup
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashPullToRefresh
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.StatusScrim
import app.stash.bookmarks.ui.kit.listPosition
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.rememberChromeNestedScroll
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Show { NEW, ALL, SAVED }

/** Wait (ms) after focusing the tab before checking feeds. */
private const val REFRESH_DELAY = 1200L

/** One row of the article list. */
@Immutable
private sealed interface FeedRow {
    val key: String
    val type: String

    data class Lead(val a: FeedItemWithFeed) : FeedRow {
        override val key: String get() = "lead-${a.item.id}"
        override val type: String get() = "lead"
    }

    data class Day(val title: String, val count: Int) : FeedRow {
        override val key: String get() = "day-$title"
        override val type: String get() = "day"
    }

    data class Item(val a: FeedItemWithFeed, val pos: ListPosition) : FeedRow {
        override val key: String get() = a.item.id
        override val type: String get() = "item"
    }
}

/** Groups articles by day, the newest unread one lifted out as the top story. */
private fun toRows(items: List<FeedItemWithFeed>, withLead: Boolean): List<FeedRow> {
    val rows = ArrayList<FeedRow>(items.size + 8)
    var rest = items
    val first = items.firstOrNull()
    if (withLead && first != null && first.item.readAt == null) {
        rows.add(FeedRow.Lead(first))
        rest = items.subList(1, items.size)
    }
    val groups = LinkedHashMap<String, MutableList<FeedItemWithFeed>>()
    for (a in rest) {
        val label = dayLabel(a.item.publishedAt ?: a.item.createdAt)
        groups.getOrPut(label) { ArrayList() }.add(a)
    }
    for ((title, list) in groups) {
        rows.add(FeedRow.Day(title, list.size))
        list.forEachIndexed { i, a -> rows.add(FeedRow.Item(a, listPosition(i, list.size))) }
    }
    return rows
}

/** The notification tap last applied (`at` of stash://feeds?show=new&at=…), once per process. */
private var appliedNotificationAt: String? = null

/**
 * RSS / Atom intake (design: Feeds): the latest from followed sites, one tap to keep.
 * Port of `src/app/(tabs)/feeds.tsx` (and the Feeds half of `src/features/feeds/NotificationTaps.tsx`).
 *
 * One lean query feeds New / All / Saved, filtered in memory; rows are keyed and typed so the
 * list recycles them; feeds are checked a moment after the tab gains focus (older-than-interval
 * only), and everything fetched while it is on screen counts as seen.
 */
@Composable
fun FeedsTab() {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val stash = LocalStash.current
    val engine = stash.domain.feedSyncEngine
    val nav = LocalNavigator.current
    val haptics = rememberStashHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var feedId by rememberSaveable { mutableStateOf<String?>(null) }
    var show by rememberSaveable { mutableStateOf(Show.NEW) }
    var adding by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    /** First run stays up while following starters, until "Show my feed". */
    var firstRun by rememberSaveable { mutableStateOf<Boolean?>(null) }

    // The new-posts notification opens stash://feeds?show=new&at=<time>: show every feed's New.
    LaunchedEffect(stash) {
        stash.app.intentEventBus.events.collect { e ->
            if (e !is IntentEvent.DeepLink) return@collect
            val uri = runCatching { Uri.parse(e.uri) }.getOrNull() ?: return@collect
            if (uri.host != "feeds") return@collect
            val at = uri.getQueryParameter("at") ?: return@collect
            if (at == appliedNotificationAt) return@collect
            appliedNotificationAt = at
            val target = when (uri.getQueryParameter("show")) {
                "new" -> Show.NEW
                "all" -> Show.ALL
                "saved" -> Show.SAVED
                else -> null
            }
            if (target != null) {
                show = target
                feedId = null
            }
        }
    }

    val feedsResult = rememberDbQuery(emptyList<FeedWithCounts>()) { listFeeds() }
    val feeds = feedsResult.data
    val feedsLoading = feedsResult.loading

    // Continue reading: saved feed articles you have not finished.
    val saved = rememberDbQuery(emptyList<StashModel.StashFeedItem>()) { loadFeed(SmartFilter(), includeHighlights = false) }.data
    val queue = remember(saved) {
        StashModel.readingQueue(
            saved.mapNotNull { f -> (f as? StashModel.StashFeedItem.BookmarkEntry)?.item?.takeIf { it.sourceApp == "Feeds" } },
        )
    }

    // One query feeds all three tabs; switching filters in memory instead of re-querying.
    // Rows are data classes: an unchanged article compares equal and its row skips recomposing.
    val allResult = rememberDbQuery(emptyList<FeedItemWithFeed>(), feedId) { listFeedItems(feedId) }
    val all = allResult.data
    val loading = allResult.loading
    val items = remember(all, show) {
        when (show) {
            Show.NEW -> all.filter { it.item.readAt == null }
            Show.SAVED -> all.filter { it.item.bookmarkId != null }
            Show.ALL -> all.take(150)
        }
    }

    // Decided once, when feeds first load.
    if (!feedsLoading && firstRun == null) firstRun = feeds.isEmpty()

    val selected = remember(feeds, feedId) { feeds.firstOrNull { it.feed.id == feedId } }
    val unread = selected?.unread ?: feeds.sumOf { it.unread }
    val rows = remember(items, feedId, show) { toRows(items, feedId == null && show != Show.SAVED) }
    val showFirstRun = !feedsLoading && (feeds.isEmpty() || firstRun == true)

    // Battery: only feeds older than the refresh interval are fetched, and only while here.
    // Started after the tab has settled so the first taps stay quick.
    // Whatever was fetched while Feeds is on screen counts as seen (no notification about it).
    val focused = nav.tab == Tab.FEEDS && nav.stack.isEmpty()
    val seen = { FeedNotifier.feedsSeen(context, stash.settings) }
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        try {
            seen()
            delay(REFRESH_DELAY)
            runCatching { engine.refreshFeeds() }
            seen()
        } finally {
            seen()
        }
    }

    fun pull() {
        scope.launch {
            refreshing = true
            val added = runCatching { engine.refreshFeeds(force = true) }.getOrDefault(0)
            seen()
            refreshing = false
            showSnackbar(if (added > 0) "$added new article${if (added == 1) "" else "s"}" else "You’re up to date")
        }
    }

    val tabs = listOf(
        GroupItem(Show.NEW, if (unread > 0) "New · $unread" else "New"),
        GroupItem(Show.ALL, "All"),
        GroupItem(Show.SAVED, "Saved"),
    )

    val listState = rememberLazyListState()
    val chrome = rememberChromeNestedScroll()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bigPx = with(density) { 48.dp.toPx() }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        StashPullToRefresh(
            refreshing = refreshing,
            onRefresh = { pull() },
            topOffset = topInset,
            enabled = !showFirstRun,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(chrome),
                contentPadding = PaddingValues(top = topInset + 4.dp, bottom = StashLayout.navBarClearance + bottomInset),
            ) {
                if (showFirstRun) {
                    item(key = "first-run", contentType = "first-run") {
                        FirstRun(onDone = { firstRun = false })
                    }
                } else {
                    item(key = "sources", contentType = "sources") {
                        SourceRail(feeds = feeds, value = feedId, onChange = { feedId = it }, onAdd = { adding = true })
                    }
                    if (feedId == null && queue.isNotEmpty()) {
                        item(key = "queue", contentType = "queue") { ReadingQueue(queue) }
                    }
                    item(key = "tabs", contentType = "tabs") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = StashLayout.gutter, end = StashLayout.gutter - 8.dp, top = 16.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            StashButtonGroup(
                                items = tabs,
                                value = show,
                                onChange = { show = it },
                                accessibilityLabel = "Show",
                                modifier = Modifier.weight(1f),
                            )
                            StashIconButton(icon = IconName.MoreVert, accessibilityLabel = "Feed options", onClick = { menu = true })
                        }
                    }
                    items(rows, key = { it.key }, contentType = { it.type }) { r ->
                        when (r) {
                            is FeedRow.Lead -> LeadCard(
                                r.a,
                                Modifier.padding(start = StashLayout.gutter, end = StashLayout.gutter, top = 12.dp),
                            )
                            is FeedRow.Day -> Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = StashLayout.gutter + 8.dp, end = StashLayout.gutter + 8.dp, top = 24.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                StashText(
                                    text = r.title,
                                    variant = StashTypeVariant.TitleLargeEmphasized,
                                    style = TextStyle(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.alignByBaseline(),
                                )
                                StashText(
                                    text = r.count.toString(),
                                    variant = StashTypeVariant.TitleMediumEmphasized,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.alignByBaseline(),
                                )
                            }
                            is FeedRow.Item -> ArticleRow(
                                r.a,
                                Modifier.padding(start = StashLayout.gutter, end = StashLayout.gutter, bottom = ROW_GAP),
                                r.pos,
                            )
                        }
                    }
                    if (rows.isEmpty() && !loading) {
                        item(key = "empty-$show", contentType = "empty") {
                            EmptyState(
                                title = when (show) {
                                    Show.SAVED -> "Nothing saved here"
                                    Show.NEW -> "All caught up"
                                    Show.ALL -> "No articles yet"
                                },
                                body = when (show) {
                                    Show.SAVED -> "Tap the bookmark on any article to keep it in your stash."
                                    Show.NEW -> "New articles will land here. Pull down to check now."
                                    Show.ALL -> "Pull down to fetch the latest articles."
                                },
                            )
                        }
                    }
                }
            }
        }

        StatusScrim(
            scrollOffsetPx = {
                if (listState.firstVisibleItemIndex > 0) bigPx else listState.firstVisibleItemScrollOffset.toFloat()
            },
        )
    }

    if (adding) {
        AddFeedSheet(onDismiss = { adding = false }, onAdded = { id -> feedId = id })
    }
    if (menu) {
        val sel = selected
        ActionSheet(
            title = sel?.feed?.title ?: "Feeds",
            onDismiss = { menu = false },
            actions = buildList {
                add(
                    SheetAction(
                        if (sel != null) "Mark ${sel.feed.title} as read" else "Mark everything as read",
                        IconName.DoneAll,
                    ) { feedActionScope.launch { stash.repo.markAllFeedItemsRead(sel?.feed?.id) } },
                )
                add(SheetAction("Check for new articles", IconName.RssFeed) { pull() })
                if (sel != null) {
                    add(
                        SheetAction("Unfollow ${sel.feed.title}", IconName.Delete, destructive = true) {
                            feedActionScope.launch {
                                engine.deleteFeed(sel.feed.id)
                                haptics.remove()
                                feedId = null
                                showSnackbar("Unfollowed ${sel.feed.title}")
                            }
                        },
                    )
                }
            },
        )
    }
}
