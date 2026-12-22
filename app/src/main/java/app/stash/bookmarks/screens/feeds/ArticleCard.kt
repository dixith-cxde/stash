package app.stash.bookmarks.screens.feeds

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.StashDataGraph
import app.stash.bookmarks.data.model.FeedItemWithFeed
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.StashDomainGraph
import app.stash.bookmarks.domain.feeds.cleanTeaser
import app.stash.bookmarks.domain.feeds.readMinutes
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.ListPosition
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TransformCard
import app.stash.bookmarks.ui.kit.listCorners
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.StashHaptics
import app.stash.bookmarks.ui.motion.rememberSelectionProgress
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.CollectionTones
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Corner
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Article rows are a touch rounder and roomier than plain list rows (design: bubbly cards). */
private val ROW_OUTER = Corner.extraLarge
private val ROW_INNER = Corner.medium

/** Space between article rows in a day group. */
internal val ROW_GAP = 4.dp

private val BOLD = TextStyle(fontWeight = FontWeight.Bold)

/**
 * Fire-and-forget feed actions (hide, save, mark read). They outlive the row that started
 * them: a hidden row leaves the list (and its composition) before the write and its Undo finish.
 */
internal val feedActionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Hides an article from the list, with Undo. */
internal fun hideArticle(context: Context, haptics: StashHaptics, id: String) {
    val repo = StashDataGraph.get(context).repository
    feedActionScope.launch {
        repo.setFeedItemHidden(id, true)
        haptics.remove()
        showSnackbar("Article hidden", StashSnackAction("Undo") { feedActionScope.launch { repo.setFeedItemHidden(id, false) } })
    }
}

/** Saves an article to the stash (a link bookmark), once. */
internal fun saveArticle(context: Context, haptics: StashHaptics, id: String) {
    val engine = StashDomainGraph.get(context).feedSyncEngine
    feedActionScope.launch {
        try {
            val r = engine.saveFeedItem(id)
            haptics.save()
            showSnackbar(if (r.existed) "Already in your stash" else "Saved to your stash")
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            showSnackbar("Couldn't save the article")
        }
    }
}

/** The tone a source is drawn in, stable per site. */
@Composable
internal fun rememberSourceTone(feedSiteUrl: String?, url: String?, feedTitle: String): CollectionTones {
    val dark = StashTheme.isDark
    return remember(feedSiteUrl, url, feedTitle, dark) {
        CollectionTonesEngine.collectionTones(StashModel.hostSeed(feedSiteUrl ?: url ?: feedTitle), dark)
    }
}

private val LEADING_THE = Regex("""^the\s+""", RegexOption.IGNORE_CASE)

/** First letter of a site's name, without a leading "The". */
internal fun sourceGlyph(title: String): String =
    (title.replace(LEADING_THE, "").trim().firstOrNull()?.toString() ?: "•").uppercase()

/** "6h · 4 min": age and read time, kept whole while the source name truncates beside it. */
private fun whenLabel(a: FeedItemWithFeed): String {
    val mins = readMinutes(a.chars)
    val age = Formatters.relativeTime(a.item.publishedAt ?: a.item.createdAt).replace(" ago", "")
    return listOfNotNull(age, mins?.let { "$it min" }).joinToString(" · ")
}

/**
 * Save toggle (design: Feeds): a round tonal button that becomes a filled square once saved.
 * Saving is one-way here; the saved state links to the stash item.
 */
@Composable
private fun SaveButton(a: FeedItemWithFeed, onSave: () -> Unit) {
    val colors = StashTheme.colors
    val saved = a.item.bookmarkId != null
    val sel = rememberSelectionProgress(saved)
    PressableSurface(
        kind = PressMorphKind.BUTTON,
        corner = 24.dp,
        onPress = if (saved) null else onSave,
        accessibilityLabel = if (saved) "Saved to your stash" else "Save to your stash",
        isSelected = saved,
        modifier = Modifier.size(52.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.Center)
                .size(48.dp)
                .clip(RoundedCornerShape((24f - 8f * sel.shape.value).dp))
                .background(lerp(colors.surfaceContainerHighest, colors.primary, sel.color.value.coerceIn(0f, 1f))),
            contentAlignment = Alignment.Center,
        ) {
            Ico(
                if (saved) IconName.BookmarkFill else IconName.BookmarkAdd,
                size = 22.dp,
                tint = if (saved) colors.onPrimary else colors.onSurface,
            )
        }
    }
}

/** A row's meta line: unread dot, source name (truncates) and "6h · 4 min" (kept whole). */
@Composable
private fun MetaLine(
    a: FeedItemWithFeed,
    dot: Color?,
    nameColor: Color,
    whenColor: Color,
    alpha: Float = 1f,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (dot != null) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dot),
            )
        }
        StashText(
            text = a.feedTitle,
            variant = StashTypeVariant.LabelMedium,
            color = nameColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = BOLD,
            modifier = Modifier
                .weight(1f, fill = false)
                .alpha(alpha),
        )
        StashText(
            text = "· ${whenLabel(a)}",
            variant = StashTypeVariant.LabelMedium,
            color = whenColor,
            maxLines = 1,
            modifier = Modifier.alpha(alpha),
        )
    }
}

/**
 * An article row: source tile or thumbnail, unread dot and meta, two-line title, save. Swipe
 * right saves, swipe left hides (with Undo); long press opens the row's menu.
 * Port of `ArticleRow` in `src/features/feeds/ArticleCard.tsx`.
 */
@Composable
internal fun ArticleRow(a: FeedItemWithFeed, modifier: Modifier = Modifier, position: ListPosition = ListPosition.SINGLE) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val haptics = rememberStashHaptics()
    val nav = LocalNavigator.current
    val item = a.item
    val tone = rememberSourceTone(a.feedSiteUrl, item.url, a.feedTitle)
    val unread = item.readAt == null
    val saved = item.bookmarkId != null
    // Keyed by the article: per-row state resets when the slot shows another article.
    var menu by rememberSaveable(item.id) { mutableStateOf(false) }
    val corners = remember(position) { listCorners(position, ROW_OUTER, ROW_INNER) }
    val rowColor = if (unread) colors.surfaceContainer else colors.surfaceContainerLow

    SwipeRow(
        corners = corners,
        resetKey = item.id,
        modifier = modifier,
        start = if (saved) {
            null
        } else {
            SwipeAction(IconName.BookmarkAdd, "Save", colors.primary, colors.onPrimary) { saveArticle(context, haptics, item.id) }
        },
        end = SwipeAction(
            icon = IconName.VisibilityOff,
            label = "Hide",
            bg = colors.secondaryContainer,
            fg = colors.onSecondaryContainer,
            removes = true,
        ) { hideArticle(context, haptics, item.id) },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(corners.toShape())
                .background(rowColor)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TransformCard(
                color = rowColor,
                onOpen = { origin -> nav.push(Route.Article(item.id), origin) },
                corner = ROW_INNER,
                accessibilityLabel = item.title,
                onLongClick = { menu = true },
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .graphicsLayer { alpha = if (unread) 1f else 0.7f }
                            .clip(RoundedCornerShape(20.dp))
                            .background(tone.container),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item.imageUrl != null) {
                            RemoteImage(source = item.imageUrl, modifier = Modifier.fillMaxSize(), maxPx = 256)
                        } else {
                            StashText(
                                text = sourceGlyph(a.feedTitle),
                                variant = StashTypeVariant.TitleLargeEmphasized,
                                color = tone.onContainer,
                                style = BOLD,
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        MetaLine(
                            a = a,
                            dot = if (unread) colors.primary else null,
                            nameColor = if (unread) colors.primary else colors.onSurfaceVariant,
                            whenColor = colors.onSurfaceVariant,
                        )
                        StashText(
                            text = item.title,
                            variant = StashTypeVariant.TitleMediumEmphasized,
                            color = if (unread) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium,
                            ),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            SaveButton(a) { saveArticle(context, haptics, item.id) }
        }
    }

    if (menu) {
        val url = item.url
        val bookmarkId = item.bookmarkId
        ActionSheet(
            title = item.title,
            onDismiss = { menu = false },
            actions = buildList {
                val repo = StashDataGraph.get(context).repository
                add(
                    if (unread) {
                        SheetAction("Mark as read", IconName.DoneAll) { feedActionScope.launch { repo.markFeedItemRead(item.id, true) } }
                    } else {
                        SheetAction("Mark as unread", IconName.MarkEmailUnread) { feedActionScope.launch { repo.markFeedItemRead(item.id, false) } }
                    },
                )
                add(
                    if (bookmarkId != null) {
                        SheetAction("Open in your stash", IconName.BookmarkFill) { nav.push(Route.Item(bookmarkId)) }
                    } else {
                        SheetAction("Save to Stash", IconName.BookmarkAdd) { saveArticle(context, haptics, item.id) }
                    },
                )
                if (url != null) add(SheetAction("Share", IconName.Share) { shareText(context, "${item.title}\n$url") })
                add(SheetAction("Hide", IconName.VisibilityOff) { hideArticle(context, haptics, item.id) })
            },
        )
    }
}

/**
 * The newest unread article as a large tonal card in its source's color (design: Top story).
 * Port of `LeadCard` in `src/features/feeds/ArticleCard.tsx`.
 */
@Composable
internal fun LeadCard(a: FeedItemWithFeed, modifier: Modifier = Modifier) {
    val nav = LocalNavigator.current
    val item = a.item
    val tone = rememberSourceTone(a.feedSiteUrl, item.url, a.feedTitle)
    val teaser = remember(item.summary) { cleanTeaser(item.summary) }
    TransformCard(
        color = tone.container,
        onOpen = { origin -> nav.push(Route.Article(item.id), origin) },
        corner = 28.dp,
        accessibilityLabel = "Top story: ${item.title}",
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clipToBounds()
                    .background(tone.accent),
            ) {
                if (item.imageUrl != null) {
                    RemoteImage(source = item.imageUrl, modifier = Modifier.fillMaxSize())
                } else {
                    ShapeView(
                        name = MaterialShapeName.COOKIE_12_SIDED,
                        size = 220.dp,
                        color = tone.container,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 50.dp, y = (-60).dp),
                    )
                }
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 20.dp, bottom = 16.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tone.container)
                        .padding(start = 8.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Ico(IconName.RssFeed, size = 16.dp, tint = tone.onContainer)
                    StashText(text = "Top story", variant = StashTypeVariant.LabelMedium, color = tone.onContainer, style = BOLD)
                }
            }
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 18.dp)) {
                MetaLine(a, dot = tone.onContainer, nameColor = tone.onContainer, whenColor = tone.onContainer, alpha = 0.85f)
                StashText(
                    text = item.title,
                    variant = StashTypeVariant.HeadlineSmallEmphasized,
                    color = tone.onContainer,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = BOLD,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (!teaser.isNullOrEmpty()) {
                    StashText(
                        text = teaser,
                        variant = StashTypeVariant.BodyMedium,
                        color = tone.onContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .alpha(0.8f),
                    )
                }
            }
        }
    }
}
