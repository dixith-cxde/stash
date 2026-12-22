package app.stash.bookmarks.screens.feeds

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.screens.components.rememberOpenItem
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.WavyProgressBar
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

private val CARD_W = 248.dp

/**
 * Home's "Continue reading" row: part-read PDFs with their progress, then unread articles
 * and documents. A tap opens the content directly (reader, PDF, file viewer).
 * Port of `src/features/feed/ReadingQueue.tsx`. Draws nothing when [entries] is empty.
 */
@Composable
fun ReadingQueue(entries: List<StashModel.QueueEntry>, modifier: Modifier = Modifier) {
    if (entries.isEmpty()) return
    val open = rememberOpenItem()
    Column(modifier.padding(top = 20.dp)) {
        StashText(
            text = "Continue reading",
            variant = StashTypeVariant.TitleMediumEmphasized,
            style = TextStyle(fontWeight = FontWeight.Bold),
            modifier = Modifier
                .padding(start = StashLayout.gutter + 4.dp, end = StashLayout.gutter + 4.dp, bottom = 10.dp)
                .semantics { heading() },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = StashLayout.gutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.semantics { contentDescription = "Continue reading" },
        ) {
            items(entries, key = { it.item.id }, contentType = { "queue" }) { e ->
                QueueCard(e.item, e.progress, onOpen = { open(e.item) })
            }
        }
    }
}

@Composable
private fun QueueCard(item: BookmarkWithTags, progress: Double?, onOpen: () -> Unit) {
    val colors = StashTheme.colors
    val tone = CollectionTonesEngine.collectionTones(StashModel.hostSeed(item.url ?: item.title), StashTheme.isDark)
    val pdf = StashModel.cardKind(item) == StashModel.CardKind.PDF
    val art = item.thumbPath ?: item.imageUrl
    val lastPage = item.lastPage
    val pageCount = item.pageCount
    val detail = when {
        progress != null && lastPage != null && lastPage != 0 && pageCount != null && pageCount != 0 -> "Page $lastPage of $pageCount"
        pdf -> "PDF · not started"
        else -> "${StashModel.sourceLabel(item.bookmark)} · unread"
    }
    PressableSurface(
        kind = PressMorphKind.CARD,
        corner = 20.dp,
        containerColor = colors.surfaceContainer,
        onPress = onOpen,
        accessibilityLabel = "${item.title}. $detail",
        modifier = Modifier.width(CARD_W),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(width = 52.dp, height = 64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tone.container),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null) {
                    RemoteImage(
                        source = art,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Ico(if (pdf) IconName.PictureAsPdf else IconName.MenuBook, size = 22.dp, tint = tone.onContainer)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StashText(
                    text = item.title.ifEmpty { "Untitled" },
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                StashText(
                    text = detail,
                    variant = StashTypeVariant.LabelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (progress != null) WavyProgressBar(value = progress.toFloat(), wavy = true)
            }
        }
    }
}
