package app.stash.bookmarks.screens.select

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.FolderPicker
import app.stash.bookmarks.screens.components.copyToClipboard
import app.stash.bookmarks.screens.components.itemRoute
import app.stash.bookmarks.screens.components.rememberCollections
import app.stash.bookmarks.screens.components.shareFile
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.screens.detail.CollectionPicker
import app.stash.bookmarks.screens.detail.EditItemSheet
import app.stash.bookmarks.screens.detail.TagPicker
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.SelectionController
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.theme.IconName
import kotlinx.coroutines.launch

private enum class SheetKind { MOVE, FOLDER, TAGS, EDIT, DELETE }

/** What a sheet acts on, frozen when it opens (the selection may change underneath). */
private data class SheetTarget(val kind: SheetKind, val bs: List<BookmarkWithTags>, val hs: List<HighlightWithTags>)

/**
 * The selection bar for saved items and highlights, with every bulk action and the sheets they
 * open. One item: edit, open, copy, favorite, read state, tags, archive, move, delete. Several:
 * share, move, tag, read state, favorite, archive, delete all. Inside a collection ([folderId])
 * it can also take items out of it; inside a folder ([dirId]), out of that. Draw it last inside
 * the screen's root Box.
 * Port of `src/features/select/ItemSelection.tsx`.
 */
@Composable
fun BoxScope.ItemSelection(
    controller: SelectionController,
    bookmarks: List<BookmarkWithTags>,
    highlights: List<HighlightWithTags> = emptyList(),
    folderId: String? = null,
    dirId: String? = null,
) {
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val collections = rememberCollections().data
    var sheet by remember { mutableStateOf<SheetTarget?>(null) }
    var tagIds by remember { mutableStateOf<List<String>>(emptyList()) }

    val keys = controller.selectedKeys
    val bs = bookmarks.filter { bookmarkKey(it.id) in keys }
    val hs = highlights.filter { highlightKey(it.id) in keys }
    val count = bs.size + hs.size
    val total = bookmarks.size + highlights.size
    val done: () -> Unit = { controller.clear() }
    val open: (SheetKind) -> Unit = { kind ->
        // One item starts from its own tags; several start empty (picked tags are added to all).
        tagIds = if (bs.size == 1) bs[0].tags.map { it.id } else emptyList()
        sheet = SheetTarget(kind, bs, hs)
    }
    val ids = bs.map { it.id }
    val what: (Int) -> String = { n ->
        if (hs.isNotEmpty() && bs.isEmpty()) Formatters.plural(n, "highlight") else Formatters.plural(n, "item")
    }

    val share: () -> Unit = share@{
        if (bs.size == 1 && hs.isEmpty() && bs[0].filePath != null) {
            shareFile(context, bs[0].filePath, bs[0].mimeType, bs[0].title)
            return@share
        }
        val message = (
            bs.map { b -> if (b.url != null) "${b.title}\n${b.url}" else b.title } +
                hs.map { h ->
                    listOfNotNull(
                        "\u201C${h.text}\u201D",
                        (h.sourceTitle ?: h.bookmarkTitle)?.takeIf { it.isNotEmpty() },
                        h.sourceUrl?.takeIf { it.isNotEmpty() },
                    ).joinToString("\n")
                }
            ).joinToString("\n\n")
        shareText(context, message, if (count == 1) (bs.firstOrNull()?.title ?: "Highlight") else "$count from Stash")
    }

    val copy: () -> Unit = copy@{
        val links = bs.mapNotNull { it.url }
        val text = if (hs.isNotEmpty()) hs.joinToString("\n\n") { it.text } else links.joinToString("\n")
        if (text.isEmpty()) return@copy
        copyToClipboard(context, if (hs.isNotEmpty() && links.isNotEmpty()) "$text\n\n${links.joinToString("\n")}" else text)
        showSnackbar(
            when {
                hs.isNotEmpty() -> if (hs.size == 1 && bs.isEmpty()) "Highlight copied" else "Copied"
                links.size == 1 -> "Link copied"
                else -> "${links.size} links copied"
            },
        )
    }

    val archive: () -> Unit = {
        val n = ids.size
        val label = what(n)
        scope.launch {
            repo.setArchived(ids, true)
            showSnackbar("Archived $label", StashSnackAction("Undo") { scope.launch { repo.setArchived(ids, false) } })
            done()
        }
    }

    val removeFromCollection: () -> Unit = {
        val label = what(ids.size)
        if (folderId != null) {
            scope.launch {
                repo.moveBookmarks(ids, null)
                showSnackbar(
                    "Removed $label from this collection",
                    StashSnackAction("Undo") { scope.launch { repo.moveBookmarks(ids, folderId) } },
                )
                done()
            }
        }
    }

    val removeFromFolder: () -> Unit = {
        val label = what(ids.size)
        if (dirId != null) {
            scope.launch {
                repo.moveToDir(ids, null)
                showSnackbar(
                    "Took $label out of this folder",
                    StashSnackAction("Undo") { scope.launch { repo.moveToDir(ids, dirId) } },
                )
                done()
            }
        }
    }

    val allRead = bs.all { it.readAt != null }
    val allFavorite = bs.all { it.isFavorite }
    val hasLinks = bs.any { it.url != null }
    val one = if (count == 1) bs.firstOrNull() else null

    val actions = buildList {
        if (one != null) add(SelectionAction("Edit", IconName.Edit, quick = true) { open(SheetKind.EDIT) })
        add(SelectionAction("Share", IconName.Share, quick = true, onPress = share))
        if (bs.isNotEmpty()) add(SelectionAction("Move to folder", IconName.Folder, quick = true) { open(SheetKind.FOLDER) })
        if (bs.isNotEmpty()) add(SelectionAction("Move to collection", IconName.DriveFileMove) { open(SheetKind.MOVE) })
        if (bs.isNotEmpty() && one == null) add(SelectionAction("Tag", IconName.NewLabel, quick = true) { open(SheetKind.TAGS) })
        add(
            SelectionAction(if (count > 1) "Delete all" else "Delete", IconName.Delete, destructive = true, quick = true) {
                open(SheetKind.DELETE)
            },
        )
        if (one != null) {
            add(
                SelectionAction("Open", IconName.OpenInNew) {
                    done()
                    nav.push(itemRoute(one))
                },
            )
        }
        if (hasLinks || hs.isNotEmpty()) {
            val label = when {
                hs.isNotEmpty() -> "Copy text"
                bs.size > 1 -> "Copy links"
                else -> "Copy link"
            }
            add(SelectionAction(label, IconName.ContentCopy, onPress = copy))
        }
        val sourceId = if (count == 1) hs.firstOrNull()?.bookmarkId else null
        if (sourceId != null) {
            add(
                SelectionAction("Go to source", IconName.OpenInNew) {
                    done()
                    nav.push(Route.Item(sourceId))
                },
            )
        }
        if (bs.isNotEmpty()) {
            add(
                SelectionAction(
                    if (allFavorite) "Remove from favorites" else "Add to favorites",
                    if (allFavorite) IconName.StarFill else IconName.Star,
                ) { scope.launch { repo.setFavorite(ids, !allFavorite); done() } },
            )
            add(
                SelectionAction(
                    if (allRead) "Mark as unread" else "Mark as read",
                    if (allRead) IconName.MarkEmailUnread else IconName.DoneAll,
                ) { scope.launch { repo.setRead(ids, !allRead); done() } },
            )
            if (one != null) add(SelectionAction("Tags", IconName.Sell) { open(SheetKind.TAGS) })
            add(SelectionAction("Archive", IconName.Archive, onPress = archive))
            if (folderId != null && bs.any { it.folderId == folderId }) {
                add(SelectionAction("Remove from collection", IconName.FolderOpen, onPress = removeFromCollection))
            }
            if (dirId != null && bs.any { it.dirId == dirId }) {
                add(SelectionAction("Remove from folder", IconName.FolderOpen, onPress = removeFromFolder))
            }
        }
    }

    SelectionBar(
        count = count,
        total = total,
        onClose = done,
        onSelectAll = {
            controller.setKeys(bookmarks.map { bookmarkKey(it.id) } + highlights.map { highlightKey(it.id) })
        },
        actions = actions,
    )

    val target = sheet ?: return
    val tIds = target.bs.map { it.id }
    val tCount = target.bs.size + target.hs.size
    val tWhat = if (target.hs.isNotEmpty() && target.bs.isEmpty()) {
        Formatters.plural(tCount, "highlight")
    } else {
        Formatters.plural(tCount, "item")
    }

    when (target.kind) {
        SheetKind.EDIT -> {
            val b = target.bs.firstOrNull()
            if (b != null) {
                EditItemSheet(b = b, onDismiss = {
                    sheet = null
                    done()
                })
            }
        }
        SheetKind.MOVE -> CollectionPicker(
            current = if (target.bs.size == 1) target.bs[0].folderId else null,
            onPick = { to ->
                val before = target.bs.map { it.id to it.folderId }
                val name = if (to != null) collections.firstOrNull { it.node.id == to }?.node?.name ?: "collection" else null
                scope.launch {
                    repo.moveBookmarks(tIds, to)
                    val n = Formatters.plural(tIds.size, "item")
                    showSnackbar(
                        if (name != null) "Moved $n to $name" else "Took $n out of their collection",
                        StashSnackAction("Undo") {
                            scope.launch {
                                before.groupBy({ it.second }, { it.first }).forEach { (f, gIds) -> repo.moveBookmarks(gIds, f) }
                            }
                        },
                    )
                    done()
                }
            },
            onDismiss = { sheet = null },
        )
        SheetKind.FOLDER -> FolderPicker(
            current = if (target.bs.size == 1) target.bs[0].dirId else null,
            onPick = { to, name ->
                val before = target.bs.map { it.id to it.dirId }
                scope.launch {
                    repo.moveToDir(tIds, to)
                    val n = Formatters.plural(tIds.size, "item")
                    showSnackbar(
                        if (name != null) "Moved $n to $name" else "Took $n out of their folder",
                        StashSnackAction("Undo") {
                            scope.launch {
                                before.groupBy({ it.second }, { it.first }).forEach { (d, gIds) -> repo.moveToDir(gIds, d) }
                            }
                        },
                    )
                    done()
                }
            },
            onDismiss = { sheet = null },
        )
        SheetKind.TAGS -> TagPicker(
            selected = tagIds,
            onChange = { next -> tagIds = next },
            onDismiss = {
                val picked = tagIds
                sheet = null
                val single = if (target.bs.size == 1) target.bs[0] else null
                val unchanged = if (single != null) {
                    picked.size == single.tags.size && single.tags.all { it.id in picked }
                } else {
                    picked.isEmpty()
                }
                if (!unchanged) {
                    scope.launch {
                        if (single != null) {
                            repo.setBookmarkTags(single.id, picked)
                            showSnackbar("Tags updated")
                        } else {
                            for (tagId in picked) repo.addTagToBookmarks(tIds, tagId)
                            showSnackbar("Tagged ${Formatters.plural(tIds.size, "item")}")
                        }
                        done()
                    }
                }
            },
        )
        SheetKind.DELETE -> ConfirmSheet(
            title = if (tCount == 1) "Delete this?" else "Delete $tWhat?",
            body = if (target.bs.any { it.filePath != null }) {
                "Saved files are removed from this phone too. This can\u2019t be undone."
            } else {
                "This can\u2019t be undone."
            },
            confirmLabel = if (tCount == 1) "Delete" else "Delete all",
            onDismiss = { sheet = null },
            onConfirm = {
                val hIds = target.hs.map { it.id }
                scope.launch {
                    if (tIds.isNotEmpty()) repo.deleteBookmarks(tIds)
                    if (hIds.isNotEmpty()) repo.deleteHighlights(hIds)
                    haptics.remove()
                    showSnackbar("Deleted $tWhat")
                    done()
                }
            },
        )
    }
}
