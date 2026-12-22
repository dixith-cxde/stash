package app.stash.bookmarks.screens.article

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.reader.ArticleAuthor
import app.stash.bookmarks.domain.reader.ArticleTag
import app.stash.bookmarks.domain.reader.RelatedLink
import app.stash.bookmarks.domain.reader.RelatedSection
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

private val WS_RE = Regex("""\s+""")

/** Initials for the author avatar: "Jane Doe" → "JD". */
private fun initials(name: String): String =
    name.split(WS_RE).filter { it.isNotEmpty() }.take(2).joinToString("") { it.first().uppercase() }

/**
 * The end of an article: who wrote it (author card, with a bio when the page had one), its tags
 * as chips, and the "Continue reading" links as a grouped list of wide article cards.
 * Port of `src/features/reader/EndMatter.tsx`. Draws nothing when there is none.
 */
@Composable
internal fun EndMatter(
    author: ArticleAuthor?,
    tags: List<ArticleTag>,
    related: RelatedSection?,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (author == null && tags.isEmpty() && related?.links.isNullOrEmpty()) return
    Column(
        modifier.padding(start = 22.dp, end = 22.dp, top = 28.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        if (author != null) AuthorBlock(author, onOpen)
        if (tags.isNotEmpty()) TagBlock(tags, onOpen)
        if (related != null && related.links.isNotEmpty()) RelatedBlock(related.title, related.links, onOpen)
    }
}

@Composable
private fun Label(text: String) {
    StashText(
        text = text,
        variant = StashTypeVariant.LabelLargeEmphasized,
        color = StashTheme.colors.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

/** Who wrote it: one quiet card with an initials avatar, the name and the bio. */
@Composable
private fun AuthorBlock(author: ArticleAuthor, onOpen: (String) -> Unit) {
    val colors = StashTheme.colors
    val tone = CollectionTonesEngine.collectionTones(StashModel.hostSeed(author.name), StashTheme.isDark)
    val url = author.url
    val body = @Composable {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(tone.container),
                    contentAlignment = Alignment.Center,
                ) {
                    StashText(
                        text = initials(author.name),
                        variant = StashTypeVariant.LabelLargeEmphasized,
                        color = tone.onContainer,
                        style = TextStyle(fontWeight = FontWeight.Bold),
                    )
                }
                Column(Modifier.weight(1f)) {
                    StashText(text = "Written by", variant = StashTypeVariant.LabelLarge, color = colors.onSurfaceVariant)
                    StashText(
                        text = author.name,
                        variant = StashTypeVariant.TitleMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (url != null) Ico(IconName.OpenInNew, size = 18.dp, tint = colors.onSurfaceVariant)
            }
            if (!author.bio.isNullOrEmpty()) {
                StashText(
                    text = author.bio,
                    variant = StashTypeVariant.BodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
    if (url != null) {
        PressableSurface(
            kind = PressMorphKind.CARD,
            corner = 24.dp,
            containerColor = colors.surfaceContainer,
            onPress = { onOpen(url) },
            accessibilityLabel = "Written by ${author.name}. Open profile",
            modifier = Modifier.fillMaxWidth(),
        ) { body() }
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surfaceContainer)
                .semantics(mergeDescendants = true) { contentDescription = "Written by ${author.name}" },
        ) { body() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagBlock(tags: List<ArticleTag>, onOpen: (String) -> Unit) {
    val colors = StashTheme.colors
    Column {
        Label("Tags")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tags.forEach { t ->
                val shape = RoundedCornerShape(10.dp)
                val body = @Composable {
                    Row(
                        Modifier
                            .height(36.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Ico(IconName.Sell, size = 16.dp, tint = colors.onSurfaceVariant)
                        StashText(
                            text = t.label,
                            variant = StashTypeVariant.LabelLargeEmphasized,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val url = t.url
                if (url != null) {
                    PressableSurface(
                        kind = PressMorphKind.BUTTON,
                        corner = 10.dp,
                        onPress = { onOpen(url) },
                        accessibilityLabel = "Tag ${t.label}",
                        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
                    ) { body() }
                } else {
                    Box(
                        Modifier
                            .border(1.dp, colors.outlineVariant, shape)
                            .semantics(mergeDescendants = true) { contentDescription = "Tag ${t.label}" },
                    ) { body() }
                }
            }
        }
    }
}

/** Related articles: a grouped list of wide cards, top to bottom (M3 Expressive list group). */
@Composable
private fun RelatedBlock(title: String, links: List<RelatedLink>, onOpen: (String) -> Unit) {
    Column {
        Label(title)
        Column(
            Modifier.clip(RoundedCornerShape(24.dp)),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            links.forEach { l -> RelatedRow(l, onOpen) }
        }
    }
}

@Composable
private fun RelatedRow(link: RelatedLink, onOpen: (String) -> Unit) {
    val colors = StashTheme.colors
    val tone = CollectionTonesEngine.collectionTones(StashModel.hostSeed(link.url ?: link.title), StashTheme.isDark)
    val url = link.url
    val sub = listOfNotNull(link.blurb?.ifEmpty { null }, link.host?.ifEmpty { null }).joinToString(" · ")
    val body = @Composable {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp)
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tone.container),
                contentAlignment = Alignment.Center,
            ) {
                if (link.image != null) {
                    RemoteImage(source = link.image, modifier = Modifier.fillMaxSize(), maxPx = 256)
                } else {
                    Ico(IconName.Article, size = 24.dp, tint = tone.onContainer)
                }
            }
            Column(Modifier.weight(1f)) {
                StashText(
                    text = link.title,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sub.isNotEmpty()) {
                    StashText(
                        text = sub,
                        variant = StashTypeVariant.BodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (url != null) Ico(IconName.ChevronRight, size = 20.dp, tint = colors.onSurfaceVariant)
        }
    }
    if (url != null) {
        PressableSurface(
            kind = PressMorphKind.CARD,
            corner = 6.dp,
            pressedCorner = 20.dp,
            containerColor = colors.surfaceContainer,
            onPress = { onOpen(url) },
            accessibilityLabel = if (link.host != null) "${link.title}, ${link.host}" else link.title,
            modifier = Modifier.fillMaxWidth(),
        ) { body() }
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(colors.surfaceContainer)
                .semantics(mergeDescendants = true) { contentDescription = link.title },
        ) { body() }
    }
}
