package app.stash.bookmarks.screens.select

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.stash.bookmarks.data.model.CollectionSummary
import app.stash.bookmarks.data.model.FilterField
import app.stash.bookmarks.data.model.SmartFilter
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.SelectionController
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.theme.IconName
import kotlinx.coroutines.launch

private enum class CollectionSheetKind { MERGE, DELETE }

private data class CollectionSheet(val kind: CollectionSheetKind, val target: List<CollectionSummary>)

/**
 * The selection bar for collections (keys are folder ids). One: edit, open, share its links,
 * delete. Several: merge into one of them, share, delete all. Deleting a collection never
 * deletes its items; they stay in the stash. Draw it last inside the screen's root Box.
 * Port of `src/features/select/CollectionSelection.tsx`.
 */
@Composable
fun BoxScope.CollectionSelection(controller: SelectionController, collections: List<CollectionSummary>) {
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    var sheet by remember { mutableStateOf<CollectionSheet?>(null) }
    val keys = controller.selectedKeys
    val picked = collections.filter { it.node.id in keys }
    val count = picked.size
    val done: () -> Unit = { controller.clear() }
    val open: (CollectionSheetKind) -> Unit = { sheet = CollectionSheet(it, picked) }

    val share: () -> Unit = {
        val snapshot = picked
        scope.launch {
            val blocks = snapshot.map { c ->
                val items = repo.queryBookmarks(SmartFilter(folderId = FilterField.Is(c.node.id)))
                (listOf(c.node.name) + items.map { b -> if (b.url != null) "${b.title}\n${b.url}" else b.title })
                    .joinToString("\n\n")
            }
            shareText(
                context,
                blocks.joinToString("\n\n\u2014\u2014\u2014\n\n"),
                if (snapshot.size == 1) snapshot[0].node.name else "${snapshot.size} collections",
            )
        }
    }

    val one = if (count == 1) picked[0] else null
    val actions = buildList {
        if (one != null) {
            add(
                SelectionAction("Edit", IconName.Edit, quick = true) {
                    done()
                    nav.push(Route.CollectionNew(one.node.id))
                },
            )
        } else {
            add(SelectionAction("Merge", IconName.Layers, quick = true) { open(CollectionSheetKind.MERGE) })
        }
        add(SelectionAction("Share", IconName.Share, quick = true, onPress = share))
        add(
            SelectionAction(if (count > 1) "Delete all" else "Delete", IconName.Delete, destructive = true, quick = true) {
                open(CollectionSheetKind.DELETE)
            },
        )
        if (one != null) {
            add(
                SelectionAction("Open", IconName.OpenInNew) {
                    done()
                    nav.push(Route.Collection(one.node.id))
                },
            )
        }
    }

    SelectionBar(
        count = count,
        total = collections.size,
        onClose = done,
        onSelectAll = { controller.setKeys(collections.map { it.node.id }) },
        actions = actions,
    )

    val s = sheet ?: return
    val target = s.target
    val items = target.sumOf { it.node.itemCount }
    when (s.kind) {
        CollectionSheetKind.MERGE -> ActionSheet(
            title = "Merge into\u2026",
            onDismiss = { sheet = null },
            actions = target.map { into ->
                SheetAction(label = into.node.name, icon = IconName.Folder) {
                    scope.launch {
                        val moved = repo.mergeFolders(into.node.id, target.map { it.node.id })
                        haptics.save()
                        val movedText = if (moved > 0) " \u00B7 ${Formatters.plural(moved, "item")} moved" else ""
                        showSnackbar("Merged ${Formatters.plural(target.size, "collection")} into ${into.node.name}$movedText")
                        done()
                    }
                }
            },
        )
        CollectionSheetKind.DELETE -> ConfirmSheet(
            title = if (target.size == 1) "Delete ${target[0].node.name}?" else "Delete ${Formatters.plural(target.size, "collection")}?",
            body = if (items > 0) {
                "The ${Formatters.plural(items, "item")} in ${if (target.size == 1) "it" else "them"} stay in your stash."
            } else {
                "Nothing is in them; your stash is not changed."
            },
            confirmLabel = if (target.size == 1) "Delete" else "Delete all",
            onDismiss = { sheet = null },
            onConfirm = {
                scope.launch {
                    repo.deleteFolders(target.map { it.node.id })
                    haptics.remove()
                    showSnackbar(
                        if (target.size == 1) "Deleted ${target[0].node.name}" else "Deleted ${Formatters.plural(target.size, "collection")}",
                    )
                    done()
                }
            },
        )
    }
}
