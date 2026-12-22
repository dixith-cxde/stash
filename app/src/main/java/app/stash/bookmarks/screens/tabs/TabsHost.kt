package app.stash.bookmarks.screens.tabs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.stash.bookmarks.domain.capture.QuickAdd
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.nav.Tab
import app.stash.bookmarks.screens.feeds.FeedsTab
import app.stash.bookmarks.screens.home.HomeTab
import app.stash.bookmarks.screens.library.LibraryTab
import app.stash.bookmarks.screens.search.SearchTab
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.FabMenuItem
import app.stash.bookmarks.ui.kit.FloatingNavBar
import app.stash.bookmarks.ui.kit.NavItem
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.FadeThroughTabContent
import app.stash.bookmarks.ui.motion.TabSwipeContainer
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val NAV_ITEMS = listOf(
    NavItem(Tab.HOME.key, "Home", IconName.Home, IconName.HomeFill),
    NavItem(Tab.LIBRARY.key, "Library", IconName.CollectionsBookmark, IconName.CollectionsBookmarkFill),
    NavItem(Tab.FEEDS.key, "Feeds", IconName.RssFeed, IconName.RssFeed),
    NavItem(Tab.SEARCH.key, "Search", IconName.Search, IconName.SearchFill),
)

private val TAB_ORDER = Tab.entries.toList()

/**
 * The tab navigator (port of `src/app/(tabs)/_layout.tsx`): fade-through between tabs, swipe
 * between neighbours, the floating nav bar with the + menu. Each tab keeps its scroll and state
 * while another is shown (saveable state holder).
 */
@Composable
fun TabsHost(modifier: Modifier = Modifier) {
    val nav = LocalNavigator.current
    val stash = LocalStash.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val holder = rememberSaveableStateHolder()

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val n = withContext(Dispatchers.IO) {
                val assets = uris.map { QuickAdd.inspectPickedUri(context, it) }
                QuickAdd.savePickedImages(assets, stash.domain.saveEngine)
            }
            if (n > 0) {
                haptics.save()
                showSnackbar(if (n == 1) "Image saved" else "$n images saved")
            }
        }
    }

    val fabItems = listOf(
        FabMenuItem("Link", IconName.AddLink) { nav.push(Route.Capture(mode = "link")) },
        FabMenuItem("Note", IconName.NoteAdd) { nav.push(Route.Capture(mode = "note")) },
        FabMenuItem("File or PDF", IconName.UploadFile) { nav.push(Route.Capture(mode = "file")) },
        FabMenuItem("Images", IconName.AddPhotoAlternate) {
            pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        FabMenuItem("Folder", IconName.Folder) { nav.push(Route.FolderNew()) },
        FabMenuItem("Collection", IconName.CreateNewFolder) { nav.push(Route.CollectionNew()) },
    )

    Box(modifier.background(StashTheme.colors.surface)) {
        TabSwipeContainer(
            order = TAB_ORDER,
            current = nav.tab,
            onSelect = { nav.tab = it },
        ) { swipeTab ->
            if (swipeTab == nav.tab) {
                FadeThroughTabContent(targetState = nav.tab) { tab ->
                    holder.SaveableStateProvider(tab.key) { TabBody(tab) }
                }
            } else {
                // Neighbour shown beside the one being dragged.
                holder.SaveableStateProvider(swipeTab.key) { TabBody(swipeTab) }
            }
        }
        FloatingNavBar(
            items = NAV_ITEMS,
            selectedKey = nav.tab.key,
            onSelect = { key -> Tab.fromKey(key)?.let { nav.tab = it } },
            fabLabel = "Add to Stash",
            fabItems = fabItems,
        )
    }
}

@Composable
private fun TabBody(tab: Tab) {
    when (tab) {
        Tab.HOME -> HomeTab()
        Tab.LIBRARY -> LibraryTab()
        Tab.FEEDS -> FeedsTab()
        Tab.SEARCH -> SearchTab()
    }
}
