package app.stash.bookmarks.screens.collection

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.DirNode
import app.stash.bookmarks.data.model.FeedFolders
import app.stash.bookmarks.data.model.FilterField
import app.stash.bookmarks.data.model.Folder
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.data.model.SmartFilter
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.StashModel.FeedFilter
import app.stash.bookmarks.data.model.StashModel.StashFeedItem
import app.stash.bookmarks.data.model.TagWithCount
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.FolderRow
import app.stash.bookmarks.screens.components.FolderTile
import app.stash.bookmarks.screens.components.HighlightCard
import app.stash.bookmarks.screens.components.ItemRow
import app.stash.bookmarks.screens.components.ItemTile
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.screens.select.ItemSelection
import app.stash.bookmarks.screens.select.SelectionMode
import app.stash.bookmarks.screens.select.bookmarkKey
import app.stash.bookmarks.screens.select.highlightKey
import app.stash.bookmarks.screens.select.rememberPageFocused
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.EmptyState
import app.stash.bookmarks.ui.kit.GroupItem
import app.stash.bookmarks.ui.kit.HeroIconButton
import app.stash.bookmarks.ui.kit.MenuOption
import app.stash.bookmarks.ui.kit.SelectionScope
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.SortButton
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonGroup
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.StashToolbarDefaults
import app.stash.bookmarks.ui.kit.rememberSelectionController
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.StashSprings
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.CollectionTones
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import app.stash.bookmarks.ui.theme.ThemeRole
import kotlinx.coroutines.launch

/** What a collection page shows: a smart view, a tag, or a collection (folder). */
@Immutable
private data class Scope(
    val title: String,
    /** Fixed hue (folders, tags, highlights), or… */
    val seed: String? = null,
    /** …a theme role, so the page follows Stash, wallpaper and custom colors (smart views). */
    val role: ThemeRole? = null,
    /** Icon wire name (see [Ico]). */
    val icon: String,
    val filter: SmartFilter,
    val folder: Folder? = null,
    val highlightsOnly: Boolean = false,
)

/**
 * Smart views live at /collection/all|pdfs|notes|highlights; anything else is a folder id.
 * Their colors come from the theme roles (matching the Library tiles), not fixed seeds.
 * Highlights keep the yellow marker hue.
 */
private val SMART: Map<String, Scope> = mapOf(
    "all" to Scope(title = "All items", role = ThemeRole.PRIMARY, icon = "gridView", filter = SmartFilter()),
    "pdfs" to Scope(title = "PDFs", role = ThemeRole.TERTIARY, icon = "pictureAsPdf", filter = SmartFilter(types = listOf(BookmarkType.PDF))),
    "notes" to Scope(title = "Notes", role = ThemeRole.SECONDARY, icon = "markdown", filter = SmartFilter(types = listOf(BookmarkType.TEXT))),
    "highlights" to Scope(title = "Highlights", seed = "#776500", icon = "inkHighlighter", filter = SmartFilter(), highlightsOnly = true),
)

private val FILTERS = listOf(
    GroupItem(FeedFilter.ALL, "All"),
    GroupItem(FeedFilter.FAVORITES, "Favorites"),
    GroupItem(FeedFilter.LINKS, "Links"),
    GroupItem(FeedFilter.PDFS, "PDFs"),
    GroupItem(FeedFilter.NOTES, "Notes"),
)

private enum class ItemSort { RECENT, NAME, SIZE, UNREAD }

private val byRecent: Comparator<BookmarkWithTags> = compareByDescending { it.createdAt }

private fun itemComparator(sort: ItemSort): Comparator<BookmarkWithTags> = when (sort) {
    ItemSort.RECENT -> byRecent
    ItemSort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
    // Files by size, largest first; links and notes (no size) after them, newest first.
    ItemSort.SIZE -> compareByDescending<BookmarkWithTags> { it.fileSize ?: -1L }.then(byRecent)
    ItemSort.UNREAD -> compareBy<BookmarkWithTags> { if (it.readAt != null) 1 else 0 }.then(byRecent)
}

private val ITEM_SORT_OPTIONS = listOf(
    MenuOption(ItemSort.RECENT, "Recent", IconName.Schedule),
    MenuOption(ItemSort.NAME, "Name", IconName.Title),
    MenuOption(ItemSort.SIZE, "Size", IconName.Layers),
    MenuOption(ItemSort.UNREAD, "Unread first", IconName.MarkEmailUnread),
)

/** Tag pages live at /collection/tag-<tagId>: everything with that tag, in its own tone. */
private const val TAG_PREFIX = "tag-"

/** A folder or an item in a collection or folder page's list (also used by FolderScreen). */
@Immutable
internal sealed interface Entry {
    val key: String

    data class DirEntry(val d: DirNode) : Entry {
        override val key: String get() = "d:${d.id}"
    }

    data class ItemEntry(val b: BookmarkWithTags) : Entry {
        override val key: String get() = b.id
    }
}

/**
 * A collection page: a toned hero (parallax shape, icon, title, counts), Add / New note / Share,
 * type filters, list-or-grid, sort, and the folders and items in it. Also serves the smart views
 * (`all`, `pdfs`, `notes`, `highlights`) and tag pages (`tag-<id>`).
 * Port of `src/app/collection/[id].tsx`.
 */
@Composable
fun CollectionScreen(route: Route.Collection, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.CONTAINER, onDismiss = onDismiss, originId = originId) {
        CollectionBody(route.id)
    }
}

private data class ScopeResult(val scope: Scope?, val loading: Boolean)

@Composable
private fun rememberScope(id: String): ScopeResult {
    val tagId = if (id.startsWith(TAG_PREFIX)) id.removePrefix(TAG_PREFIX) else null
    val smart = SMART[id]
    val folderQ = rememberDbQuery<Folder?>(null, id) {
        if (smart != null || tagId != null) null else getFolder(id)
    }
    val tag = rememberDbQuery<TagWithCount?>(null, tagId) {
        if (tagId != null) listTags().firstOrNull { it.id == tagId } else null
    }.data
    if (smart != null) return ScopeResult(smart, false)
    if (tagId != null) {
        if (tag == null) return ScopeResult(null, true)
        return ScopeResult(
            Scope(
                title = "#${tag.name}",
                seed = StashModel.seedFor("tag:${tag.name}"),
                icon = "sell",
                filter = SmartFilter(tagIds = listOf(tag.id)),
            ),
            false,
        )
    }
    val folder = folderQ.data ?: return ScopeResult(null, folderQ.loading)
    return ScopeResult(
        Scope(
            title = folder.name,
            seed = StashModel.folderSeed(folder),
            icon = StashModel.folderIcon(folder),
            filter = SmartFilter(folderId = FilterField.Is(folder.id)),
            folder = folder,
        ),
        folderQ.loading,
    )
}

@Composable
private fun CollectionBody(id: String) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val springs = rememberStashSprings()
    val close = LocalTransitionClose.current
    val s = rememberScope(id).scope
    val material = androidx.compose.material3.MaterialTheme.colorScheme
    val tone: CollectionTones = remember(s?.seed, s?.role, dark, material) {
        if (s?.seed != null) {
            CollectionTonesEngine.collectionTones(s.seed, dark)
        } else {
            CollectionTonesEngine.roleTones(material, s?.role ?: ThemeRole.PRIMARY, dark)
        }
    }
    // A collection lists its folders among its items; what's inside them shows in the folder.
    val filterKey = s?.filter ?: SmartFilter(folderId = FilterField.Is("__none__"))
    val folderId = s?.folder?.id
    val feed = rememberDbQuery(emptyList<StashFeedItem>(), filterKey, folderId) {
        loadFeed(
            filterKey,
            includeHighlights = false,
            folders = folderId?.let { FeedFolders.Collection(it) },
        )
    }.data
    val highlightsOnly = s?.highlightsOnly == true
    val hls = rememberDbQuery(emptyList<HighlightWithTags>(), highlightsOnly) {
        if (highlightsOnly) queryHighlights(standalone = true) else emptyList()
    }.data
    var filter by rememberSaveable { mutableStateOf(FeedFilter.ALL) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(ItemSort.RECENT) }

    val all = remember(feed) { feed.mapNotNull { (it as? StashFeedItem.BookmarkEntry)?.item } }
    val items = remember(feed, filter, sort) {
        feed.filter { it is StashFeedItem.BookmarkEntry && StashModel.matchesFilter(it, filter) }
            .map { (it as StashFeedItem.BookmarkEntry).item }
            .sortedWith(itemComparator(sort))
    }
    // Folders come first, like in a file manager; type filters show items only.
    val entries = remember(feed, items, filter) {
        val dirs = if (filter == FeedFilter.ALL) feed.mapNotNull { (it as? StashFeedItem.FolderEntry)?.dir } else emptyList()
        dirs.map { Entry.DirEntry(it) } + items.map { Entry.ItemEntry(it) }
    }
    // Long press an item (or highlight) to select; the selection bar floats at the bottom.
    val selection = rememberSelectionController()
    val shownHighlights = if (highlightsOnly) hls else emptyList()
    val visibleKeys = remember(items, shownHighlights) {
        items.map { bookmarkKey(it.id) } + shownHighlights.map { highlightKey(it.id) }
    }
    SelectionMode(selection, visibleKeys, rememberPageFocused())
    val selecting = selection.active

    val summary = remember(all, hls, highlightsOnly) {
        if (highlightsOnly) {
            "${hls.size} highlights"
        } else {
            val counts = all.groupingBy { it.type }.eachCount()
            (
                listOf("${all.size} item${if (all.size == 1) "" else "s"}") +
                    listOf(BookmarkType.PDF, BookmarkType.TEXT).mapNotNull { t ->
                        val n = counts[t] ?: 0
                        if (n == 0) {
                            null
                        } else {
                            val label = StashModel.TYPE_COUNT_LABEL[t]
                            "$n ${if (n == 1) label?.first else label?.second}"
                        }
                    }
                ).joinToString(" \u00B7 ")
        }
    }

    val share: () -> Unit = {
        val text = (listOfNotNull(s?.title) + all.map { b -> if (b.url != null) "${b.title}\n${b.url}" else b.title })
            .joinToString("\n\n")
        shareText(context, text, s?.title)
    }

    val listState = rememberLazyListState()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        SelectionScope(selection) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = (if (selecting) StashToolbarDefaults.Clearance else 48.dp) + navBottom),
            ) {
                item(key = "hero", contentType = "hero") {
                    Hero(
                        scope = s,
                        tone = tone,
                        summary = summary,
                        listState = listState,
                        onBack = close,
                        onMenu = { menu = true },
                    )
                }
                if (!highlightsOnly) {
                    item(key = "actions", contentType = "actions") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = StashLayout.gutter)
                                .padding(top = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            StashButton(
                                label = "Add",
                                icon = IconName.Add,
                                height = 52.dp,
                                corners = Corners4(26.dp, 10.dp, 10.dp, 26.dp),
                                modifier = Modifier.weight(1f),
                                onClick = { nav.push(Route.Capture(folderId = s?.folder?.id)) },
                            )
                            StashButton(
                                label = "New note",
                                icon = IconName.Edit,
                                variant = StashButtonVariant.TONAL,
                                height = 52.dp,
                                corners = Corners4(10.dp, 10.dp, 10.dp, 10.dp),
                                modifier = Modifier.weight(1f),
                                onClick = { nav.push(Route.NoteEdit("new", s?.folder?.id)) },
                            )
                            StashIconButton(
                                icon = IconName.Share,
                                accessibilityLabel = "Share collection",
                                variant = StashIconButtonVariant.TONAL,
                                size = 52.dp,
                                corners = Corners4(10.dp, 26.dp, 26.dp, 10.dp),
                                onClick = share,
                            )
                        }
                    }
                    item(key = "filters", contentType = "filters") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = StashLayout.gutter)
                                .padding(top = 20.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.weight(1f)) {
                                StashButtonGroup(
                                    items = FILTERS,
                                    value = filter,
                                    onChange = { filter = it },
                                    accessibilityLabel = "Filter by type",
                                )
                            }
                            StashIconButton(
                                icon = if (grid) IconName.ViewAgenda else IconName.GridView,
                                accessibilityLabel = if (grid) "Show as list" else "Show as grid",
                                variant = StashIconButtonVariant.TONAL,
                                size = 40.dp,
                                onClick = { grid = !grid },
                            )
                        }
                    }
                    if (all.size > 1) {
                        item(key = "sort", contentType = "sort") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = StashLayout.gutter)
                                    .padding(bottom = 12.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                SortButton(options = ITEM_SORT_OPTIONS, value = sort, onChange = { sort = it })
                            }
                        }
                    }
                }

                when {
                    highlightsOnly -> if (hls.isNotEmpty()) {
                        highlightItems(hls, springs)
                    } else {
                        item(key = "empty", contentType = "empty") {
                            EmptyState(
                                title = "No highlights yet",
                                body = "Select text in any app and choose \u201CSave to Stash\u201D.",
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                    entries.isEmpty() -> item(key = "empty", contentType = "empty") {
                        EmptyState(
                            title = "Nothing here yet",
                            body = "Tap Add to save a link, note or file into this collection.",
                        )
                    }
                    grid -> entryGrid(entries, springs)
                    else -> entryList(entries, springs)
                }
            }
        }

        ItemSelection(
            controller = selection,
            bookmarks = items,
            highlights = shownHighlights,
            folderId = s?.folder?.id,
        )
    }

    val sc = s
    val f = sc?.folder
    if (menu && sc != null && f != null) {
        ActionSheet(
            title = sc.title,
            onDismiss = { menu = false },
            actions = listOf(
                SheetAction("New folder", IconName.CreateNewFolder) { nav.push(Route.FolderNew(collectionId = f.id)) },
                SheetAction("Edit collection", IconName.Edit) { nav.push(Route.CollectionNew(f.id)) },
                SheetAction("Delete collection", IconName.Delete, destructive = true) {
                    scope.launch {
                        repo.deleteFolder(f.id)
                        haptics.remove()
                        showSnackbar("Deleted ${f.name}. Its items stay in your stash.")
                        close()
                    }
                },
            ),
        )
    }
}

@Composable
private fun Hero(
    scope: Scope?,
    tone: CollectionTones,
    summary: String,
    listState: LazyListState,
    onBack: () -> Unit,
    onMenu: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 268.dp)
            .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
            .background(tone.container),
    ) {
        HeroDecor(
            listState = listState,
            shape = if (scope?.folder != null) MaterialShapeName.COOKIE_9_SIDED else MaterialShapeName.CLOVER_4_LEAF,
            color = tone.accent,
        )
        Column(Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BackPill(label = "Back", onClick = onBack, onHero = true)
                if (scope?.folder != null) {
                    HeroIconButton(icon = IconName.MoreVert, label = "Collection options", onClick = onMenu, onHero = true)
                }
            }
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp)) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(tone.onContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(scope?.icon ?: "folder", size = 26.dp, tint = tone.container)
                }
                StashText(
                    text = scope?.title.orEmpty(),
                    variant = StashTypeVariant.DisplaySmallEmphasized,
                    color = tone.onContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .semantics { heading() },
                )
                StashText(
                    text = summary,
                    variant = StashTypeVariant.LabelLarge,
                    color = tone.onContainer,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * The hero's 300dp decoration shape, poking out past the top-right corner. It drifts at half the
 * scroll speed and turns slowly (parallax). Never makes the hero taller (matchParentSize).
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.HeroDecor(
    listState: LazyListState,
    shape: MaterialShapeName,
    color: androidx.compose.ui.graphics.Color,
) {
    Box(Modifier.matchParentSize()) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 90.dp, y = (-60).dp)
                .wrapContentSize(align = Alignment.TopEnd, unbounded = true)
                .graphicsLayer {
                    val y = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 0f
                    translationY = y * 0.5f
                    rotationZ = y / density * 0.08f
                },
        ) {
            ShapeView(name = shape, size = 300.dp, color = color)
        }
    }
}

internal fun Modifier.reflowItem(scope: androidx.compose.foundation.lazy.LazyItemScope, springs: StashSprings): Modifier =
    with(scope) {
        this@reflowItem.animateItem(
            fadeInSpec = springs.defaultEffects,
            placementSpec = LayoutMotion.reflowSpec(springs),
            fadeOutSpec = springs.fastEffects,
        )
    }

private fun LazyListScope.highlightItems(hls: List<HighlightWithTags>, springs: StashSprings) {
    items(count = hls.size, key = { "h:${hls[it].id}" }, contentType = { "highlight" }) { i ->
        HighlightCard(
            h = hls[i],
            showSource = true,
            modifier = Modifier
                .reflowItem(this, springs)
                .padding(horizontal = StashLayout.gutter)
                .padding(top = if (i == 0) 16.dp else 8.dp),
        )
    }
}

internal fun LazyListScope.entryList(entries: List<Entry>, springs: StashSprings) {
    items(
        count = entries.size,
        key = { entries[it].key },
        contentType = { if (entries[it] is Entry.DirEntry) "dir" else "item" },
    ) { i ->
        val m = Modifier
            .reflowItem(this, springs)
            .padding(horizontal = StashLayout.gutter)
            .padding(top = if (i == 0) 0.dp else 4.dp)
        when (val e = entries[i]) {
            is Entry.DirEntry -> FolderRow(d = e.d, modifier = m)
            is Entry.ItemEntry -> ItemRow(b = e.b, modifier = m)
        }
    }
}

internal fun LazyListScope.entryGrid(entries: List<Entry>, springs: StashSprings) {
    val rows = entries.chunked(2)
    items(
        count = rows.size,
        key = { r -> rows[r].joinToString("|") { it.key } },
        contentType = { "row" },
    ) { r ->
        val row = rows[r]
        Row(
            modifier = Modifier
                .reflowItem(this, springs)
                .fillMaxWidth()
                .padding(horizontal = StashLayout.gutter)
                .padding(top = if (r == 0) 0.dp else StashLayout.gridGap),
            horizontalArrangement = Arrangement.spacedBy(StashLayout.gridGap),
        ) {
            row.forEach { e ->
                androidx.compose.runtime.key(e.key) {
                    when (e) {
                        is Entry.DirEntry -> FolderTile(d = e.d, modifier = Modifier.weight(1f))
                        is Entry.ItemEntry -> ItemTile(b = e.b, modifier = Modifier.weight(1f))
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
