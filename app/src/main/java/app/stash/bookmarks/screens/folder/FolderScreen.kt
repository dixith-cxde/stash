package app.stash.bookmarks.screens.folder

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.Dir
import app.stash.bookmarks.data.model.DirOption
import app.stash.bookmarks.data.model.DirPatch
import app.stash.bookmarks.data.model.FeedFolders
import app.stash.bookmarks.data.model.FilterField
import app.stash.bookmarks.data.model.FolderModel
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.SmartFilter
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.StashModel.FeedFilter
import app.stash.bookmarks.data.model.StashModel.StashFeedItem
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.collection.Entry
import app.stash.bookmarks.screens.collection.HeroDecor
import app.stash.bookmarks.screens.collection.entryGrid
import app.stash.bookmarks.screens.collection.entryList
import app.stash.bookmarks.screens.components.FolderPicker
import app.stash.bookmarks.screens.components.rememberCollections
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.screens.select.ItemSelection
import app.stash.bookmarks.screens.select.SelectionMode
import app.stash.bookmarks.screens.select.bookmarkKey
import app.stash.bookmarks.screens.select.rememberPageFocused
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.EmptyState
import app.stash.bookmarks.ui.kit.GroupItem
import app.stash.bookmarks.ui.kit.HeroIconButton
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.SelectionScope
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonGroup
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.StashToolbarDefaults
import app.stash.bookmarks.ui.kit.rememberSelectionController
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.theme.CollectionTones
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

private val FILTERS = listOf(
    GroupItem(FeedFilter.ALL, "All"),
    GroupItem(FeedFilter.LINKS, "Links"),
    GroupItem(FeedFilter.PDFS, "PDFs"),
    GroupItem(FeedFilter.NOTES, "Notes"),
)

/**
 * A folder: its path, subfolders, and the items in it (from any collection). Add saves
 * straight into this folder; long-press items to move them out or elsewhere.
 * Port of `src/app/folder/[id].tsx`.
 */
@Composable
fun FolderScreen(route: Route.Folder, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.CONTAINER, onDismiss = onDismiss, originId = originId) {
        FolderBody(route.id)
    }
}

private data class Crumb(val key: String, val label: String, val route: Route)

@Composable
private fun FolderBody(id: String) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val springs = rememberStashSprings()
    val close = LocalTransitionClose.current

    val pathQ = rememberDbQuery(emptyList<Dir>(), id) { dirPath(id) }
    val path = pathQ.data
    val dir = path.lastOrNull()
    val collections = rememberCollections().data
    // Subfolders are listed first among the items, like in a file manager.
    val feed = rememberDbQuery(emptyList<StashFeedItem>(), id) {
        loadFeed(SmartFilter(dirId = FilterField.Is(id)), includeHighlights = false, folders = FeedFolders.Parent(id))
    }.data
    var filter by rememberSaveable { mutableStateOf(FeedFilter.ALL) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<List<DirOption>?>(null) }
    val seed = if (dir != null) FolderModel.dirSeed(dir) else StashModel.seedFor("dir:$id")
    val tone = remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }

    val all = remember(feed) { feed.mapNotNull { (it as? StashFeedItem.BookmarkEntry)?.item } }
    val items = remember(feed, filter) {
        feed.filter { it is StashFeedItem.BookmarkEntry && StashModel.matchesFilter(it, filter) }
            .map { (it as StashFeedItem.BookmarkEntry).item }
    }
    val subdirs = remember(feed) { feed.mapNotNull { (it as? StashFeedItem.FolderEntry)?.dir } }
    val entries = remember(subdirs, items, filter) {
        (if (filter == FeedFilter.ALL) subdirs else emptyList()).map { Entry.DirEntry(it) } + items.map { Entry.ItemEntry(it) }
    }
    val selection = rememberSelectionController()
    val visibleKeys = remember(items) { items.map { bookmarkKey(it.id) } }
    SelectionMode(selection, visibleKeys, rememberPageFocused())
    val selecting = selection.active
    val collection = dir?.collectionId?.let { cid -> collections.firstOrNull { it.node.id == cid } }
    val summary = remember(all, subdirs) {
        val fromCollections = all.mapNotNull { it.folderId }.toSet().size
        listOfNotNull(
            Formatters.plural(all.size, "item"),
            if (subdirs.isNotEmpty()) Formatters.plural(subdirs.size, "folder") else null,
            if (fromCollections > 1) "from $fromCollections collections" else null,
        ).joinToString(" \u00B7 ")
    }

    val listState = rememberLazyListState()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    if (dir == null) {
        if (pathQ.loading) return
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding()
                .padding(top = 12.dp),
        ) {
            Box(Modifier.padding(horizontal = 12.dp)) {
                BackPill(label = "Back", onClick = close)
            }
            EmptyState(title = "Folder not found", body = "It may have been deleted.")
        }
        return
    }

    val share: () -> Unit = {
        val text = (listOf(dir.name) + all.map { b -> if (b.url != null) "${b.title}\n${b.url}" else b.title })
            .joinToString("\n\n")
        shareText(context, text, dir.name)
    }

    val crumbs = buildList {
        if (collection != null) add(Crumb("c:${collection.node.id}", collection.node.name, Route.Collection(collection.node.id)))
        path.dropLast(1).forEach { d -> add(Crumb(d.id, d.name, Route.Folder(d.id))) }
    }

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
                    FolderHero(
                        dir = dir,
                        crumbs = crumbs,
                        tone = tone,
                        summary = summary,
                        listState = listState,
                        onBack = close,
                        onMenu = { menu = true },
                        onCrumb = { nav.push(it) },
                    )
                }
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
                            onClick = { nav.push(Route.Capture(dirId = dir.id, folderId = dir.collectionId)) },
                        )
                        StashButton(
                            label = "Subfolder",
                            icon = IconName.CreateNewFolder,
                            variant = StashButtonVariant.TONAL,
                            height = 52.dp,
                            corners = Corners4(10.dp, 10.dp, 10.dp, 10.dp),
                            modifier = Modifier.weight(1f),
                            onClick = { nav.push(Route.FolderNew(parentId = dir.id)) },
                        )
                        StashIconButton(
                            icon = IconName.Share,
                            accessibilityLabel = "Share folder",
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
                when {
                    entries.isEmpty() -> item(key = "empty", contentType = "empty") {
                        EmptyState(
                            title = "Nothing in this folder yet",
                            body = "Tap Add to save into it, or long-press items anywhere and choose Move to folder.",
                        )
                    }
                    grid -> entryGrid(entries, springs)
                    else -> entryList(entries, springs)
                }
            }
        }

        ItemSelection(controller = selection, bookmarks = items, dirId = dir.id)
    }

    if (menu) {
        ActionSheet(
            title = dir.name,
            onDismiss = { menu = false },
            actions = listOf(
                SheetAction("Edit folder", IconName.Edit) { nav.push(Route.FolderNew(id = dir.id)) },
                SheetAction("Move into another folder", IconName.DriveFileMove) {
                    scope.launch { moving = repo.dirMoveTargets(dir.id) }
                },
                SheetAction("Delete folder", IconName.Delete, destructive = true) {
                    scope.launch {
                        repo.deleteDir(dir.id)
                        haptics.remove()
                        showSnackbar("Deleted ${dir.name}. Its items stay in your stash.")
                        close()
                    }
                },
            ),
        )
    }

    val options = moving
    if (options != null) {
        FolderPicker(
            title = "Move folder into",
            noneLabel = "Top level (Home)",
            current = dir.parentId,
            options = options,
            onDismiss = { moving = null },
            onPick = { to, name ->
                val from = dir.parentId
                scope.launch {
                    try {
                        repo.updateDir(dir.id, DirPatch(parentId = Patch.Set(to)))
                        showSnackbar(
                            if (name != null) "Moved into $name" else "Moved to the top level",
                            StashSnackAction("Undo") {
                                scope.launch { runCatching { repo.updateDir(dir.id, DirPatch(parentId = Patch.Set(from))) } }
                            },
                        )
                    } catch (e: Exception) {
                        showSnackbar(e.message ?: "Couldn\u2019t move the folder")
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderHero(
    dir: Dir,
    crumbs: List<Crumb>,
    tone: CollectionTones,
    summary: String,
    listState: LazyListState,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onCrumb: (Route) -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 268.dp)
            .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
            .background(tone.container),
    ) {
        HeroDecor(listState = listState, shape = MaterialShapeName.COOKIE_9_SIDED, color = tone.accent)
        Column(Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BackPill(label = "Back", onClick = onBack, onHero = true)
                HeroIconButton(icon = IconName.MoreVert, label = "Folder options", onClick = onMenu, onHero = true)
            }
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp)) {
                if (crumbs.isNotEmpty()) Crumbs(crumbs, tone.onContainer, onCrumb)
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(tone.onContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(FolderModel.dirIcon(dir), size = 26.dp, tint = tone.container)
                }
                StashText(
                    text = dir.name,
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

/** "Collection › Parent › " above the title; each part opens its page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Crumbs(parts: List<Crumb>, color: Color, onOpen: (Route) -> Unit) {
    FlowRow(
        modifier = Modifier
            .offset(x = (-6).dp)
            .padding(bottom = 12.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        parts.forEachIndexed { i, p ->
            androidx.compose.runtime.key(p.key) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (i > 0) Ico(IconName.ChevronRight, size = 16.dp, tint = color)
                    PressableSurface(
                        corner = 12.dp,
                        pressedScale = 0.96f,
                        onPress = { onOpen(p.route) },
                        accessibilityRole = Role.Button,
                        accessibilityLabel = "Open ${p.label}",
                    ) {
                        StashText(
                            text = p.label,
                            variant = StashTypeVariant.LabelLarge,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 140.dp)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
