package app.stash.bookmarks.screens.welcome

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import java.text.NumberFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private class WelcomePage(
    val shape: MaterialShapeName,
    val icon: IconName,
    val title: String,
    val body: String,
    val points: List<Pair<IconName, String>>,
)

private val PAGES = listOf(
    WelcomePage(
        shape = MaterialShapeName.COOKIE_9_SIDED,
        icon = IconName.BookmarkAdd,
        title = "Save anything,\nread it later",
        body = "Stash keeps the things you want to come back to.",
        points = listOf(
            IconName.Link to "Links, videos, apps and repos",
            IconName.PictureAsPdf to "PDFs, images and text files",
            IconName.Share to "Share to Stash from any app, or tap +",
        ),
    ),
    WelcomePage(
        shape = MaterialShapeName.CLOVER_4_LEAF,
        icon = IconName.Search,
        title = "Keep what matters,\nfind it again",
        body = "Everything stays on your phone. No account, no cloud.",
        points = listOf(
            IconName.Folder to "Collections and tags to sort things",
            IconName.InkHighlighter to "Highlights from articles and PDFs",
            IconName.RssFeed to "Feeds: follow sites and read them here",
        ),
    ),
)

/** First launch: two short pages on what Stash is, then Home. Port of `src/app/welcome.tsx`. */
@Composable
fun WelcomeScreen(route: Route.Welcome, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(
        kind = TransitionKind.AXIS_Y,
        onDismiss = onDismiss,
        originId = originId,
        background = StashTheme.colors.surface,
    ) {
        Welcome()
    }
}

@Composable
private fun Welcome() {
    val colors = StashTheme.colors
    val services = LocalStash.current
    val store = services.settings
    val vault = services.data.vaultManager
    val lock = services.app.lockManager
    val close = LocalTransitionClose.current
    val springs = rememberStashSprings()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val top = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    val bottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val pager = rememberPagerState { PAGES.size }
    val page = pager.currentPage
    val last = page == PAGES.size - 1

    val done: () -> Unit = {
        store.setOnboarded(true)
        close()
    }
    var restoring by remember { mutableStateOf(false) }
    // Reinstalled: bring the stash back from the backup folder kept outside the app.
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        lock.endPicker()
        if (tree == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (picked, backup) = vault.inspectPickedFolder(tree)
            if (backup == null) {
                showSnackbar("There's no Stash backup in that folder. Pick the folder you backed up to.")
                return@launch
            }
            restoring = true
            try {
                val n = vault.restoreFrom(picked)
                vault.setBackupFolder(picked)
                val count = NumberFormat.getIntegerInstance().format(n)
                showSnackbar("Welcome back: restored $count item${if (n == 1) "" else "s"}")
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showSnackbar(e.message?.takeIf { it.isNotEmpty() } ?: "Couldn't restore that backup")
            } finally {
                restoring = false
            }
        }
    }
    val restore: () -> Unit = {
        if (!restoring) {
            lock.beginPicker()
            try {
                pickFolder.launch(null)
            } catch (_: Exception) {
                lock.endPicker()
            }
        }
    }
    val next: () -> Unit = {
        if (last) done() else scope.launch { pager.animateScrollToPage(page + 1) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(top = top, bottom = bottom + 16.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (!last) {
                StashButton(onClick = done, label = "Skip", variant = StashButtonVariant.TEXT, size = ButtonSizeName.S)
            }
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            key = { PAGES[it].title },
        ) { i ->
            val p = PAGES[i]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            ) {
                Box(
                    modifier = Modifier
                        .padding(bottom = 12.dp)
                        .size(168.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ShapeView(name = p.shape, size = 168.dp, color = colors.primaryContainer)
                    Ico(p.icon, size = 64.dp, tint = colors.onPrimaryContainer)
                }
                StashText(
                    text = p.title,
                    variant = StashTypeVariant.DisplaySmallEmphasized,
                    style = TextStyle(fontWeight = FontWeight.Bold),
                )
                StashText(text = p.body, variant = StashTypeVariant.BodyLarge, color = colors.onSurfaceVariant)
                Column(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.surfaceContainerLow)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for ((icon, text) in p.points) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Ico(icon, size = 20.dp, tint = colors.onSecondaryContainer)
                            }
                            StashText(text = text, variant = StashTypeVariant.BodyMedium, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        // Footer: page dots on their own line, then Restore (text) and Next (filled) side by side,
        // so neither button can cover the dots on narrow screens.
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                PAGES.forEachIndexed { i, _ ->
                    val on = i == page
                    val w by animateDpAsState(if (on) 24.dp else 8.dp, springs.fastSpatialSpec(), label = "dot")
                    val c by animateColorAsState(
                        if (on) colors.primary else colors.outlineVariant,
                        springs.defaultEffectsSpec(),
                        label = "dotColor",
                    )
                    Box(
                        Modifier
                            .width(w)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(c),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StashButton(
                    onClick = restore,
                    label = if (restoring) "Restoring…" else "Restore backup",
                    icon = IconName.History,
                    variant = StashButtonVariant.TEXT,
                    size = ButtonSizeName.S,
                    height = 44.dp,
                )
                StashButton(
                    onClick = next,
                    label = if (last) "Get started" else "Next",
                    icon = IconName.ArrowForward,
                    height = 56.dp,
                )
            }
        }
    }
}
