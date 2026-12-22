package app.stash.bookmarks.screens.article

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.domain.feeds.formatPublished
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.theme.CollectionTones
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

private val LEADING_THE = Regex("""^the\s+""", RegexOption.IGNORE_CASE)

/** Avatar letter: first letter of the feed's name, ignoring a leading "The ". */
private fun initial(name: String): String =
    (name.replace(LEADING_THE, "").trim().firstOrNull()?.toString() ?: "?").uppercase()

private class MetaRow(val icon: IconName, val label: String, val value: String, val sub: String? = null)

/**
 * The article's facts on one tonal card, apart from the hero and the body: source with its
 * avatar and the site host, then author, published date (absolute and relative) and read time.
 * Port of `src/features/reader/MetaCard.tsx`.
 *
 * @param host site the article lives on ("techpowerup.com").
 * @param author "By Jane Doe" / "Posted by speckx".
 */
@Composable
internal fun MetaCard(
    feedTitle: String,
    host: String?,
    tone: CollectionTones,
    author: String?,
    published: Long?,
    minutes: Int?,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val rows = remember(author, published, minutes) {
        buildList {
            if (author != null) add(MetaRow(IconName.Person, "Author", author))
            if (published != null) {
                add(MetaRow(IconName.CalendarToday, "Published", formatPublished(published), Formatters.relativeTime(published)))
            }
            if (minutes != null && minutes > 0) add(MetaRow(IconName.Schedule, "Reading time", "$minutes min read"))
        }
    }

    Column(
        modifier
            .padding(start = 16.dp, end = 16.dp, top = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.surfaceContainerLow)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tone.container),
                contentAlignment = Alignment.Center,
            ) {
                StashText(
                    text = initial(feedTitle),
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    color = tone.onContainer,
                    style = TextStyle(fontWeight = FontWeight.Bold),
                )
            }
            Column(Modifier.weight(1f)) {
                StashText(text = feedTitle, variant = StashTypeVariant.TitleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (host != null) {
                    Row(
                        Modifier.padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Ico(IconName.Public, size = 14.dp, tint = colors.onSurfaceVariant)
                        StashText(
                            text = host,
                            variant = StashTypeVariant.LabelLarge,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (rows.isNotEmpty()) {
            Box(
                Modifier
                    .padding(vertical = 14.dp)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(colors.outlineVariant),
            )
        }

        rows.forEach { r ->
            Row(
                Modifier
                    .padding(vertical = 5.dp)
                    .clearAndSetSemantics { contentDescription = "${r.label}: ${r.value}${r.sub?.let { ", $it" } ?: ""}" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(r.icon, size = 18.dp, tint = colors.onSurfaceVariant)
                }
                Column(Modifier.weight(1f)) {
                    StashText(text = r.label, variant = StashTypeVariant.LabelMedium, color = colors.onSurfaceVariant)
                    val value = buildAnnotatedString {
                        append(r.value)
                        if (r.sub != null) withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append("  ·  ${r.sub}") }
                    }
                    Text(
                        text = value,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = LocalTextStyle.current.merge(StashTypeVariant.BodyMedium.resolve()),
                    )
                }
            }
        }
    }
}
