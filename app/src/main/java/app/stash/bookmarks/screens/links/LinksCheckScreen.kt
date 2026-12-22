package app.stash.bookmarks.screens.links

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.SavedLinkInfo
import app.stash.bookmarks.domain.capture.ShareNormalizer
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.domain.links.LinkChecker
import app.stash.bookmarks.domain.links.LinkHealth
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.openWebLink
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.EmptyState
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.WavyProgressBar
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.shapes.StashLoadingIndicator
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Requests in flight at once: quick enough, gentle on the phone and the sites. */
private const val PARALLEL = 4

/** Writes that must finish (and Undo that must work) after the page closes. */
private val linkWrites = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private data class Found(val link: SavedLinkInfo, val health: LinkHealth)

private enum class CheckState { IDLE, RUNNING, FINISHED }

/** A list row: a section header or a link that didn't load. */
private sealed interface CheckRow {
    val key: String

    data class Header(val text: String) : CheckRow {
        override val key: String get() = "h:$text"
    }

    data class Item(val found: Found) : CheckRow {
        override val key: String get() = found.link.id
    }
}

/**
 * Settings → Check saved links: opens each saved link once (only when you start it) and lists the
 * ones that no longer load, plus ones that could not be checked (login walls, timeouts). Each can
 * be opened, archived or deleted. Port of `src/app/links-check.tsx`.
 */
@Composable
fun LinksCheckScreen(route: Route.LinksCheck, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.AXIS_X, onDismiss = onDismiss, originId = originId) {
        LinksCheck()
    }
}

@Composable
private fun LinksCheck() {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val repo = LocalStash.current.repo
    val haptics = rememberStashHaptics()
    val close = LocalTransitionClose.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val top = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    val bottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }

    var total by remember { mutableStateOf<Int?>(null) }
    var done by remember { mutableIntStateOf(0) }
    val found = remember { mutableStateListOf<Found>() }
    var state by remember { mutableStateOf(CheckState.IDLE) }
    // Plain holder (not state): read from the pool's lanes to stop early.
    val stopped = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) { onDispose { stopped[0] = true } }

    val start: () -> Unit = {
        stopped[0] = false
        state = CheckState.RUNNING
        found.clear()
        done = 0
        scope.launch {
            val links = repo.savedLinks()
            total = links.size
            LinkChecker.runPool(
                items = links,
                limit = PARALLEL,
                work = { l -> LinkChecker.checkLink(l.url) },
                onResult = { l, health ->
                    if (!stopped[0]) {
                        done += 1
                        if (health != LinkHealth.OK) found.add(Found(l, health))
                    }
                },
                shouldStop = { stopped[0] },
            )
            if (!stopped[0]) state = CheckState.FINISHED
        }
    }
    val drop: (String) -> Unit = { id -> found.removeAll { it.link.id == id } }

    val rows by remember {
        derivedStateOf {
        val broken = found.filter { it.health == LinkHealth.BROKEN }
        val unsure = found.filter { it.health == LinkHealth.UNSURE }
        buildList {
            if (broken.isNotEmpty()) {
                add(CheckRow.Header("Not loading · ${broken.size}"))
                broken.forEach { add(CheckRow.Item(it)) }
            }
            if (unsure.isNotEmpty()) {
                add(CheckRow.Header("Couldn’t check · ${unsure.size}"))
                unsure.forEach { add(CheckRow.Item(it)) }
            }
        }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(top = top + 8.dp),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
            BackPill(label = "Settings", onClick = close)
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom + 32.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "head", contentType = "head") {
                Column(
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StashText(
                        text = "Check saved links",
                        variant = StashTypeVariant.HeadlineMediumEmphasized,
                        modifier = Modifier.semantics { heading() },
                    )
                    StashText(
                        text = "Opens each saved link once to see if it still loads. Uses mobile data if you are not on Wi‑Fi.",
                        variant = StashTypeVariant.BodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    val t = total
                    if (state == CheckState.RUNNING && t != null) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                StashLoadingIndicator(size = 28.dp)
                                StashText(
                                    text = "Checked $done of $t",
                                    variant = StashTypeVariant.LabelLargeEmphasized,
                                    modifier = Modifier.weight(1f),
                                )
                                StashButton(
                                    onClick = {
                                        stopped[0] = true
                                        state = CheckState.FINISHED
                                    },
                                    label = "Stop",
                                    variant = StashButtonVariant.TEXT,
                                    size = ButtonSizeName.S,
                                )
                            }
                            WavyProgressBar(
                                value = if (t > 0) done.toFloat() / t else 0f,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        StashButton(
                            onClick = start,
                            label = if (state == CheckState.FINISHED) "Check again" else "Start check",
                            icon = IconName.Link,
                            height = 56.dp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            if (rows.isEmpty() && state == CheckState.FINISHED) {
                item(key = "empty", contentType = "empty") {
                    val t = total
                    EmptyState(
                        title = "All links load",
                        body = if (t != null && t > 0) "Checked $t saved links." else "You have no saved links yet.",
                    )
                }
            }
            items(rows, key = { it.key }, contentType = { if (it is CheckRow.Header) "header" else "row" }) { r ->
                when (r) {
                    is CheckRow.Header -> StashText(
                        text = r.text,
                        variant = StashTypeVariant.TitleMediumEmphasized,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                    )
                    is CheckRow.Item -> {
                        val l = r.found.link
                        val host = remember(l.url) { ShareNormalizer.hostOf(l.url) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surfaceContainer)
                                .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                StashText(
                                    text = l.title.ifEmpty { host },
                                    variant = StashTypeVariant.LabelLargeEmphasized,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                StashText(
                                    text = "$host · saved ${Formatters.savedOn(l.createdAt)}",
                                    variant = StashTypeVariant.LabelMedium,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            StashIconButton(
                                icon = IconName.OpenInNew,
                                accessibilityLabel = "Open ${l.title}",
                                size = 40.dp,
                                onClick = { openWebLink(context, l.url) },
                            )
                            StashIconButton(
                                icon = IconName.Archive,
                                accessibilityLabel = "Archive ${l.title}",
                                size = 40.dp,
                                onClick = {
                                    linkWrites.launch { repo.setArchived(listOf(l.id), true) }
                                    drop(l.id)
                                    showSnackbar(
                                        "Archived",
                                        StashSnackAction("Undo") { linkWrites.launch { repo.setArchived(listOf(l.id), false) } },
                                    )
                                },
                            )
                            StashIconButton(
                                icon = IconName.Delete,
                                accessibilityLabel = "Delete ${l.title}",
                                size = 40.dp,
                                onClick = {
                                    scope.launch {
                                        repo.deleteBookmarks(listOf(l.id))
                                        haptics.remove()
                                        drop(l.id)
                                        showSnackbar("Deleted")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
