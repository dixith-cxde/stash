package app.stash.bookmarks.screens.feeds

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.FeedWithCounts
import app.stash.bookmarks.domain.feeds.FeedError
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashSheet
import app.stash.bookmarks.ui.kit.StashSheetScrollView
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.shapes.StashLoadingIndicator
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Subscribe by site or feed address (the feed is discovered from a site's page).
 * Port of `src/features/feeds/AddFeedSheet.tsx`.
 */
@Composable
internal fun AddFeedSheet(onDismiss: () -> Unit, onAdded: ((id: String) -> Unit)? = null) {
    val colors = StashTheme.colors
    val engine = LocalStash.current.domain.feedSyncEngine
    val haptics = rememberStashHaptics()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val feeds = rememberDbQuery(emptyList<FeedWithCounts>()) { listFeeds() }.data
    val follow = rememberFollow(remember(feeds) { feeds.map { it.feed.url } })
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun add(address: String, close: () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                val r = engine.addFeed(address)
                haptics.save()
                showSnackbar(if (r.existed) "You already follow that feed" else "Feed added")
                onAdded?.invoke(r.id)
                close()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = if (e is FeedError) e.message else "Couldn't read a feed there."
            } finally {
                busy = false
            }
        }
    }

    StashSheet(onDismiss = onDismiss, accessibilityLabel = "Add feed") { close ->
        StashText(
            text = "Add a feed",
            variant = StashTypeVariant.HeadlineSmallEmphasized,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(colors.surfaceContainerHighest)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Ico(IconName.RssFeed, size = 22.dp, tint = colors.onSurfaceVariant)
            AddressInput(
                value = url,
                onValueChange = {
                    url = it
                    error = null
                },
                color = colors.onSurface,
                placeholderColor = colors.onSurfaceVariant,
                onGo = { add(url, close) },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus),
            )
            if (busy) StashLoadingIndicator(size = 28.dp)
        }
        error?.let {
            Spacer(Modifier.height(16.dp))
            StashText(
                text = it,
                variant = StashTypeVariant.BodyMedium,
                color = colors.error,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        StashText(
            text = "Popular to start",
            variant = StashTypeVariant.TitleSmallEmphasized,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(16.dp))
        StashSheetScrollView(Modifier.weight(1f, fill = false)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                STARTER_FEEDS.forEach { f ->
                    PopularRow(f, follow.stateOf(f.url)) { follow.toggle(f.url, f.name) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        StashButton(
            onClick = { add(url, close) },
            label = if (busy) "Looking for the feed…" else "Add feed",
            enabled = !busy && url.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
