package app.stash.bookmarks.screens.select

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.LocalStackEntry
import app.stash.bookmarks.nav.Tab
import app.stash.bookmarks.ui.kit.SelectionController
import app.stash.bookmarks.ui.motion.LocalChromeHidden

/** Selection keys for feed items (the same keys `StashFeedItem.key` uses). */
fun bookmarkKey(id: String): String = "b:$id"
fun highlightKey(id: String): String = "h:$id"

/** Replaces the whole selection with [keys] (RN `selection.set`). */
fun SelectionController.setKeys(keys: Collection<String>) {
    clear()
    if (keys.isNotEmpty()) selectAll(keys)
}

/** True while this tab is shown with no page over it. */
@Composable
fun rememberTabFocused(tab: Tab): Boolean {
    val nav = LocalNavigator.current
    return nav.tab == tab && nav.stack.isEmpty()
}

/** True while this page is the top of the stack. */
@Composable
fun rememberPageFocused(): Boolean {
    val nav = LocalNavigator.current
    val entry = LocalStackEntry.current
    return entry == null || nav.top?.key == entry.key
}

/**
 * Screen side of selection mode: Back clears it, leaving the screen ([focused] false: another
 * tab, a pushed page) clears it, the floating nav bar hides while selecting, and keys whose
 * cards are no longer shown (deleted, filtered out) drop out of the selection.
 * Port of `useSelectionMode` in `src/features/select/store.ts`.
 */
@Composable
fun SelectionMode(
    controller: SelectionController,
    visibleKeys: List<String>,
    focused: Boolean,
) {
    val active = controller.active
    BackHandler(enabled = active) { controller.clear() }

    LaunchedEffect(focused) {
        if (!focused) controller.clear()
    }

    val chrome = LocalChromeHidden.current
    val was = remember { booleanArrayOf(false) }
    LaunchedEffect(active, chrome) {
        if (chrome == null || was[0] == active) return@LaunchedEffect
        was[0] = active
        chrome.setHidden(active)
    }

    LaunchedEffect(visibleKeys) {
        val current = controller.selectedKeys
        if (current.isEmpty()) return@LaunchedEffect
        val visible = visibleKeys.toHashSet()
        val kept = current.filter { it in visible }
        if (kept.size != current.size) controller.setKeys(kept)
    }
}
