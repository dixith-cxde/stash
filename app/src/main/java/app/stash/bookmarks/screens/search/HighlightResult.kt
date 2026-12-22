package app.stash.bookmarks.screens.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TransformCard
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * A highlight as a search result: the quote on its highlight tone, then its source. Opens the
 * item it was taken from, or the standalone highlight page.
 * Port of `src/features/search/HighlightResult.tsx`.
 */
@Composable
fun HighlightResult(h: HighlightWithTags, modifier: Modifier = Modifier) {
    val nav = LocalNavigator.current
    val dark = StashTheme.isDark
    val tone = remember(h.color, dark) { CollectionTonesEngine.highlightTone(h.color.wire, dark) }
    val source = h.bookmarkTitle ?: h.sourceTitle ?: h.sourceApp
    val bookmarkId = h.bookmarkId
    TransformCard(
        color = tone.bg,
        onOpen = { origin -> nav.push(if (bookmarkId != null) Route.Item(bookmarkId) else Route.Highlight(h.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = 24.dp,
        contentPadding = PaddingValues(16.dp),
        accessibilityLabel = "Highlight: ${h.text}",
    ) {
        Column {
            StashText(
                text = "\u201C${h.text}\u201D",
                variant = StashTypeVariant.BodyLarge,
                color = tone.fg,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontWeight = FontWeight.SemiBold, lineHeight = 23.sp),
            )
            if (!source.isNullOrEmpty()) {
                StashText(
                    text = source,
                    variant = StashTypeVariant.LabelMedium,
                    color = tone.fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .alpha(0.8f),
                )
            }
        }
    }
}
