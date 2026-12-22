package app.stash.bookmarks.screens.article

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.feeds.formatCommentTime
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.domain.reader.AggregatorInfo
import app.stash.bookmarks.domain.reader.Discussion
import app.stash.bookmarks.domain.reader.ReaderComment
import app.stash.bookmarks.screens.markdown.MarkdownView
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import java.text.NumberFormat

/** Comments shown before "Show all": keeps the first composition light on slow phones. */
private const val FIRST_PAGE = 6
private const val MAX_INDENT = 4

/**
 * Discussion under an article, on its own tonal band: a header with the total count, a card
 * that opens the link-aggregator thread, and the page's comments as cards (replies indented).
 * Port of `src/features/reader/DiscussionSection.tsx`. Draws nothing without a thread.
 *
 * @param discussion the page's own comment thread (extracted with the article).
 * @param aggregator a link-aggregator thread (Hacker News "Comments URL").
 * @param host host of the article page, for "Comments on techpowerup.com".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiscussionSection(
    discussion: Discussion?,
    aggregator: AggregatorInfo?,
    host: String?,
    baseUrl: String?,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (discussion == null && aggregator == null) return
    val colors = StashTheme.colors
    var all by rememberSaveable { mutableStateOf(false) }
    val comments = discussion?.comments.orEmpty()
    val shown = if (all) comments else comments.take(FIRST_PAGE)
    val pageCount = if (discussion != null) maxOf(discussion.count ?: 0, comments.size) else 0
    val total = pageCount + (aggregator?.comments ?: 0)
    val threadUrl = discussion?.url

    Column(
        modifier
            .padding(top = 32.dp, start = 8.dp, end = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(colors.surfaceContainerLow)
            .padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 16.dp),
    ) {
        Row(
            Modifier
                .padding(horizontal = 8.dp)
                .padding(bottom = 16.dp)
                .semantics { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Ico(IconName.Forum, size = 22.dp, tint = colors.onSecondaryContainer)
            }
            StashText(text = "Discussion", variant = StashTypeVariant.TitleLargeEmphasized, modifier = Modifier.weight(1f))
            if (total > 0) {
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 32.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.secondaryContainer)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    StashText(
                        text = NumberFormat.getIntegerInstance().format(total),
                        variant = StashTypeVariant.LabelLargeEmphasized,
                        color = colors.onSecondaryContainer,
                    )
                }
            }
        }

        if (aggregator != null) {
            val countLabel = aggregator.comments?.let { ", ${Formatters.plural(it, "comment")}" }.orEmpty()
            PressableSurface(
                kind = PressMorphKind.CARD,
                corner = 24.dp,
                containerColor = colors.secondaryContainer,
                onPress = { onOpen(aggregator.commentsUrl) },
                accessibilityLabel = "Open the ${aggregator.site} discussion$countLabel",
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        StashText(
                            text = "Discuss on ${aggregator.site}",
                            variant = StashTypeVariant.TitleMediumEmphasized,
                            color = colors.onSecondaryContainer,
                        )
                        FlowRow(
                            Modifier.padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            aggregator.comments?.let { Stat(IconName.Forum, Formatters.plural(it, "comment")) }
                            aggregator.points?.let { Stat(IconName.ArrowUpward, Formatters.plural(it, "point")) }
                        }
                    }
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.onSecondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Ico(IconName.OpenInNew, size = 20.dp, tint = colors.secondaryContainer)
                    }
                }
            }
        }

        if (comments.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .padding(top = 20.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StashText(
                    text = if (host != null) "Comments on $host" else discussion?.title ?: "Comments",
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StashText(
                    text = if (pageCount > comments.size) "${comments.size} of $pageCount" else Formatters.plural(comments.size, "comment"),
                    variant = StashTypeVariant.LabelLarge,
                    color = colors.onSurfaceVariant,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEachIndexed { i, c -> CommentCard(c, i, baseUrl, onOpen) }
            }
            FlowRow(
                Modifier
                    .padding(top = 12.dp)
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (comments.size > shown.size) {
                    StashButton(
                        onClick = { all = true },
                        label = "Show all ${comments.size} comments",
                        icon = IconName.ExpandMore,
                        variant = StashButtonVariant.TONAL,
                        height = 44.dp,
                    )
                }
                if (threadUrl != null) {
                    StashButton(
                        onClick = { onOpen(threadUrl) },
                        label = "Open the thread",
                        icon = IconName.OpenInNew,
                        variant = StashButtonVariant.TEXT,
                        height = 44.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun Stat(icon: IconName, label: String) {
    val colors = StashTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Ico(icon, size = 16.dp, tint = colors.onSecondaryContainer)
        StashText(text = label, variant = StashTypeVariant.LabelLarge, color = colors.onSecondaryContainer)
    }
}

@Composable
private fun CommentCard(c: ReaderComment, index: Int, baseUrl: String?, onOpen: (String) -> Unit) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val author = c.author
    val tone = remember(author, dark) { author?.let { CollectionTonesEngine.collectionTones(StashModel.seedFor(it), dark) } }
    val time = remember(c.time) { formatCommentTime(c.time) }
    val depth = minOf(c.depth, MAX_INDENT)
    val rail = colors.outlineVariant
    // Reply rails: one 2dp line per level in a 14dp column (drawn, so no intrinsic measuring).
    Row(
        Modifier.drawBehind {
            val w = 2.dp.toPx()
            val step = 14.dp.toPx()
            for (k in 0 until depth) {
                drawRoundRect(
                    color = rail,
                    topLeft = Offset(step * k + (step - w) / 2f, 0f),
                    size = Size(w, size.height),
                    cornerRadius = CornerRadius(w / 2f),
                )
            }
        }.padding(start = 14.dp * depth),
    ) {
        Column(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface)
                .padding(14.dp),
        ) {
            Row(
                Modifier.padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(tone?.container ?: colors.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    if (author != null && tone != null) {
                        StashText(
                            text = author.trim().firstOrNull()?.uppercase() ?: "?",
                            variant = StashTypeVariant.LabelLargeEmphasized,
                            color = tone.onContainer,
                        )
                    } else {
                        Ico(IconName.Person, size = 16.dp, tint = colors.onSurfaceVariant)
                    }
                }
                Column(Modifier.weight(1f)) {
                    StashText(
                        text = author ?: "Comment ${index + 1}",
                        variant = StashTypeVariant.LabelLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (time != null) {
                        StashText(
                            text = if (c.depth > 0) "Reply · $time" else time,
                            variant = StashTypeVariant.LabelMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (c.depth > 0) {
                        StashText(text = "Reply", variant = StashTypeVariant.LabelMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
            MarkdownView(markdown = c.markdown, compact = true, baseUrl = baseUrl, onOpenLink = onOpen)
            val permalink = c.permalink
            if (permalink != null) {
                StashText(
                    text = "View on site",
                    variant = StashTypeVariant.LabelLarge,
                    color = colors.primary,
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .clickable(role = Role.Button) { onOpen(permalink) },
                )
            }
        }
    }
}
