package app.stash.bookmarks.screens.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.StashModel.StashFeedItem
import app.stash.bookmarks.domain.feed.CopyPrimary
import app.stash.bookmarks.domain.feed.CopyTargets
import app.stash.bookmarks.domain.feed.FeedCopy
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.LocalSelectionController
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TagPill
import app.stash.bookmarks.ui.kit.TransformCard
import app.stash.bookmarks.ui.kit.WavyProgressBar
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.PaletteEngine
import app.stash.bookmarks.ui.theme.StashMonoFontFamily
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

private val R = 28.dp

/**
 * One card of the Home / Collection masonry, by content type. A long press opens the copy /
 * share sheet (mounted only while open). Port of `src/features/feed/FeedCard.tsx`.
 */
@Composable
fun FeedCard(f: StashFeedItem, modifier: Modifier = Modifier) {
    if (f is StashFeedItem.FolderEntry) {
        FolderCard(f.dir, modifier)
        return
    }
    var menu by rememberSaveable(f.key) { mutableStateOf(false) }
    val copy = remember(f) { FeedCopy.copyTargets(f) }
    val onLongPress = remember { { menu = true } }
    val starred = (f as? StashFeedItem.BookmarkEntry)?.item
    if (starred?.isFavorite == true) {
        Box(modifier) {
            CardFor(f, copy, onLongPress, Modifier)
            StarBadge(Modifier.align(androidx.compose.ui.Alignment.TopEnd))
        }
    } else {
        CardFor(f, copy, onLongPress, modifier)
    }
    if (menu) CardMenu(copy, starred) { menu = false }
}

/** Small filled star sitting on a starred card's top-end corner. */
@Composable
private fun StarBadge(modifier: Modifier = Modifier) {
    val colors = app.stash.bookmarks.ui.theme.StashTheme.colors
    Box(
        modifier
            .offset(x = 6.dp, y = (-6).dp)
            .size(26.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(colors.tertiaryContainer)
            .semantics { contentDescription = "Starred" },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Ico(name = IconName.StarFill, size = 16.dp, tint = colors.onTertiaryContainer)
    }
}

@Composable
private fun CardFor(f: StashFeedItem, copy: CopyTargets, onLongPress: () -> Unit, modifier: Modifier) {
    when (f) {
        is StashFeedItem.HighlightEntry -> QuoteCard(f.highlight, copy, onLongPress, modifier)
        is StashFeedItem.BookmarkEntry -> {
            val b = f.item
            when (StashModel.cardKind(b)) {
                StashModel.CardKind.PDF -> PdfCard(b, f.highlightCount, onLongPress, modifier)
                StashModel.CardKind.NOTE -> NoteCard(b, copy, onLongPress, modifier)
                StashModel.CardKind.VIDEO -> VideoCard(b, copy, onLongPress, modifier)
                StashModel.CardKind.IMAGE -> ImageCard(b, onLongPress, modifier)
                StashModel.CardKind.FILE -> FileCard(b, onLongPress, modifier)
                StashModel.CardKind.MARKDOWN, StashModel.CardKind.TEXTFILE -> TextFileCard(b, copy, onLongPress, modifier)
                StashModel.CardKind.LINK -> LinkCard(b, copy, onLongPress, modifier)
                StashModel.CardKind.VOICE -> VoiceCard(b, onLongPress, modifier)
            }
        }
        is StashFeedItem.FolderEntry -> FolderCard(f.dir, modifier)
    }
}

/** Copies, then confirms with a snackbar ("Link copied", "Note copied"…). No haptic. */
private fun copyOut(context: android.content.Context, c: CopyTargets, what: CopyPrimary) {
    val value = (if (what == CopyPrimary.LINK) c.link else c.text) ?: return
    copyToClipboard(context, value)
    showSnackbar(FeedCopy.copiedMessage(c, what))
}

private fun copyLabel(c: CopyTargets): String = "Copy ${(c.noun?.label ?: "Text").lowercase()}"

/** Long-press menu: copy the link and/or the text, share. */
@Composable
private fun CardMenu(c: CopyTargets, item: BookmarkWithTags?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repo = app.stash.bookmarks.ui.data.LocalStash.current.repo
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val actions = remember(c, item?.isFavorite) {
        buildList {
            if (item != null) {
                val fav = item.isFavorite
                add(
                    SheetAction(if (fav) "Remove star" else "Star", if (fav) IconName.StarFill else IconName.Star) {
                        scope.launch { repo.setFavorite(listOf(item.id), !fav) }
                    },
                )
            }
            if (c.link != null) add(SheetAction("Copy link", IconName.Link) { copyOut(context, c, CopyPrimary.LINK) })
            if (c.text != null) add(SheetAction(copyLabel(c), IconName.ContentCopy) { copyOut(context, c, CopyPrimary.TEXT) })
            val message = if (c.text != null) {
                listOfNotNull(c.text, c.link).joinToString("\n\n")
            } else {
                listOfNotNull(c.title.takeIf { it.isNotEmpty() }, c.link).joinToString("\n")
            }
            add(SheetAction("Share", IconName.Share) { shareText(context, message, c.title) })
        }
    }
    ActionSheet(actions = actions, onDismiss = onDismiss, title = c.title)
}

/**
 * Quiet copy button for a card's top or meta row: 32dp target, no fill, 18dp glyph. It takes
 * the tap, so a tap copies without opening the card. Reports a smaller size so the row's height
 * and the card's edge padding stay as they were (RN negative margins).
 */
@Composable
private fun CopyButton(c: CopyTargets, color: Color, edge: Boolean = true) {
    val what = c.primary ?: return
    // While selecting, the whole card is one toggle target.
    if (LocalSelectionController.current?.active == true) return
    val context = LocalContext.current
    PressableSurface(
        kind = PressMorphKind.BUTTON,
        corner = 16.dp,
        onPress = { copyOut(context, c, what) },
        accessibilityLabel = if (what == CopyPrimary.LINK) "Copy link" else copyLabel(c),
        modifier = Modifier
            .layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                val v = 8.dp.roundToPx()
                val end = if (edge) v else 0
                layout(p.width - end, (p.height - 2 * v).coerceAtLeast(0)) { p.place(0, -v) }
            }
            .size(32.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Ico(IconName.ContentCopy, size = 18.dp, tint = color)
        }
    }
}

private fun ago(ms: Long): String = Formatters.relativeTime(ms).replace(" ago", "")

@Composable
private fun Meta(text: String, modifier: Modifier = Modifier, color: Color = StashTheme.colors.onSurfaceVariant) {
    StashText(
        text = text,
        variant = StashTypeVariant.LabelMedium,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

private val BodyPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 16.dp)

@Composable
private fun LinkCard(b: BookmarkWithTags, copy: CopyTargets, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val nav = LocalNavigator.current
    val seed = StashModel.hostSeed(b.url)
    val tone = remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
    val source = StashModel.sourceLabel(b.bookmark)
    val site = b.siteName?.takeIf { it.isNotEmpty() } ?: source
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(Route.Item(b.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        accessibilityLabel = b.title,
        onLongClick = onLongPress,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .clipToBounds()
                    .background(tone.container),
            ) {
                if (b.imageUrl != null) {
                    RemoteImage(source = b.imageUrl, modifier = Modifier.fillMaxSize(), maxPx = 720)
                } else {
                    ShapeView(
                        name = MaterialShapeName.fromWire(StashModel.DECOR_SHAPES[0]) ?: MaterialShapeName.COOKIE_9_SIDED,
                        size = 150.dp,
                        color = tone.accent,
                        modifier = Modifier.offset(x = (-40).dp, y = (-50).dp),
                    )
                    StashText(
                        text = site,
                        variant = StashTypeVariant.HeadlineSmallEmphasized,
                        color = tone.onContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        style = TextStyle(fontSize = 30.sp, lineHeight = 34.sp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    )
                }
            }
            Column(Modifier.padding(BodyPadding)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(tone.onContainer),
                    ) {
                        if (b.favicon != null) RemoteImage(source = b.favicon, modifier = Modifier.fillMaxSize(), maxPx = 64)
                    }
                    Meta("$source · ${ago(b.createdAt)}", Modifier.weight(1f))
                    CopyButton(copy, colors.onSurfaceVariant)
                }
                StashText(
                    text = b.title,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
                LinkKindRow(b)
                val tag = b.tags.firstOrNull()
                if (tag != null) {
                    TagPill(label = "#${tag.name}", small = true, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
    }
}

/** "App · Play Store", "Repo · owner/name", "Docs · MDN" under a link's title (plain links: nothing). */
@Composable
private fun LinkKindRow(b: BookmarkWithTags) {
    val colors = StashTheme.colors
    val label = StashModel.kindLabel(b) ?: return
    val icon = StashModel.kindIcon(b.bookmark)
    Row(
        modifier = Modifier.padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Ico(icon, size = 16.dp, tint = colors.primary)
        Meta(label, color = colors.primary)
    }
}

@Composable
private fun VideoCard(b: BookmarkWithTags, copy: CopyTargets, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    val duration = StashModel.formatDuration(b.durationSec)
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(Route.Item(b.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        accessibilityLabel = b.title,
        onLongClick = onLongPress,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(colors.tertiaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (b.imageUrl != null) RemoteImage(source = b.imageUrl, modifier = Modifier.fillMaxSize(), maxPx = 720)
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.tertiary),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(IconName.PlayArrowFill, size = 28.dp, tint = colors.onTertiary)
                }
                if (!duration.isNullOrEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surface)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        StashText(
                            text = duration,
                            variant = StashTypeVariant.LabelMedium,
                            style = TextStyle(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
            Column(Modifier.padding(BodyPadding)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Meta("YouTube · ${ago(b.createdAt)}", Modifier.weight(1f))
                    CopyButton(copy, colors.onSurfaceVariant)
                }
                StashText(
                    text = b.title,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PdfCard(b: BookmarkWithTags, highlights: Int, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    val pageCount = b.pageCount ?: 0
    val lastPage = b.lastPage ?: 0
    val progress = if (pageCount > 0 && lastPage > 0) lastPage.toFloat() / pageCount else 0f
    val pages = if (pageCount > 0) "$pageCount pp" else "PDF"
    val where = when {
        pageCount > 0 && lastPage > 1 -> "Page $lastPage of $pageCount"
        b.readAt != null -> "Opened"
        else -> "Unread"
    }
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(Route.Item(b.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        accessibilityLabel = b.title,
        onLongClick = onLongPress,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .background(colors.surfaceContainerHighest),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .size(width = 118.dp, height = 154.dp)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                        .background(Paper.surfaceContainerLow),
                ) {
                    if (b.thumbPath != null) {
                        RemoteImage(source = b.thumbPath, modifier = Modifier.fillMaxSize(), maxPx = 480)
                    } else {
                        PageSketch()
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.tertiaryContainer)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    StashText(
                        text = "PDF · $pages",
                        variant = StashTypeVariant.LabelMedium,
                        color = colors.onTertiaryContainer,
                        style = TextStyle(fontWeight = FontWeight.Bold),
                    )
                }
            }
            Column(Modifier.padding(BodyPadding)) {
                StashText(
                    text = b.title,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Meta(
                    if (highlights > 0) "$where · $highlights highlight${if (highlights == 1) "" else "s"}" else where,
                    Modifier.padding(top = 6.dp),
                )
                if (progress > 0f) {
                    WavyProgressBar(value = progress, wavy = true, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
    }
}

/** Paper and ink stay light in both themes: it is a page. */
private val Paper get() = PaletteEngine.STASH_LIGHT_SCHEME

/** Placeholder page lines until the PDF thumbnail exists. */
@Composable
private fun PageSketch() {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .fillMaxWidth(0.8f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Paper.onSurface),
        )
        Box(
            Modifier
                .fillMaxWidth(0.6f)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Paper.outline),
        )
        for (w in listOf(1f, 0.96f, 0.9f, 0.94f)) {
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .fillMaxWidth(w)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Paper.outlineVariant),
            )
        }
    }
}

private val MD_STRIP_RE = Regex("""[#>*_`]""")

@Composable
private fun NoteCard(b: BookmarkWithTags, copy: CopyTargets, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    val content = b.content.orEmpty()
    val tasks = remember(content) { StashModel.tasksIn(content) }
    val done = tasks.count { it.done }
    val preview = remember(content, tasks.isEmpty()) {
        if (tasks.isNotEmpty()) null else content.replace(MD_STRIP_RE, "").trim().split('\n').take(3).joinToString(" ")
    }
    TransformCard(
        color = colors.secondaryContainer,
        onOpen = { origin -> nav.push(Route.Note(b.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        contentPadding = PaddingValues(16.dp),
        accessibilityLabel = "Note: ${b.title}",
        onLongClick = onLongPress,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StashText(
                    text = "Note",
                    variant = StashTypeVariant.TitleSmallEmphasized,
                    color = colors.onSecondaryContainer,
                    style = TextStyle(letterSpacing = 0.6.sp),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    CopyButton(copy, colors.onSecondaryContainer, edge = false)
                    Ico(IconName.Markdown, size = 20.dp, tint = colors.onSecondaryContainer)
                }
            }
            StashText(
                text = b.title.ifEmpty { "Untitled note" },
                variant = StashTypeVariant.TitleMediumEmphasized,
                color = colors.onSecondaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (tasks.isNotEmpty()) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tasks.take(3).forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val boxShape = RoundedCornerShape(5.dp)
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(boxShape)
                                    .then(
                                        if (t.done) {
                                            Modifier.background(colors.primary)
                                        } else {
                                            Modifier.border(2.dp, colors.onSurfaceVariant, boxShape)
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (t.done) Ico(IconName.Check, size = 12.dp, tint = colors.onPrimary)
                            }
                            StashText(
                                text = t.text,
                                variant = StashTypeVariant.BodySmall,
                                color = colors.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textDecoration = if (t.done) TextDecoration.LineThrough else null,
                                style = TextStyle(fontSize = 14.sp),
                                modifier = Modifier
                                    .weight(1f)
                                    .alpha(if (t.done) 0.75f else 1f),
                            )
                        }
                    }
                }
            } else if (!preview.isNullOrEmpty()) {
                StashText(
                    text = preview,
                    variant = StashTypeVariant.BodySmall,
                    color = colors.onSecondaryContainer,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .alpha(0.85f),
                )
            }
            StashText(
                text = if (tasks.isNotEmpty()) {
                    "$done of ${tasks.size} done · ${Formatters.relativeTime(b.updatedAt)}"
                } else {
                    "Edited ${Formatters.relativeTime(b.updatedAt)}"
                },
                variant = StashTypeVariant.LabelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun QuoteCard(h: HighlightWithTags, copy: CopyTargets, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    val source = h.sourceTitle?.takeIf { it.isNotEmpty() }
        ?: h.bookmarkTitle?.takeIf { it.isNotEmpty() }
        ?: h.sourceApp?.takeIf { it.isNotEmpty() }
        ?: "Highlight"
    val bookmarkId = h.bookmarkId
    TransformCard(
        color = colors.tertiaryContainer,
        onOpen = { origin ->
            nav.push(if (bookmarkId != null) Route.Item(bookmarkId) else Route.Highlight(h.id), origin)
        },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 16.dp),
        accessibilityLabel = "Highlight: ${h.text}",
        onLongClick = onLongPress,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Ico(IconName.FormatQuote, size = 28.dp, tint = colors.onTertiaryContainer)
                CopyButton(copy, colors.onTertiaryContainer)
            }
            StashText(
                text = h.text,
                variant = StashTypeVariant.Quote,
                color = colors.onTertiaryContainer,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            StashText(
                text = "Highlight · $source",
                variant = StashTypeVariant.LabelMedium,
                color = colors.onTertiaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .alpha(0.8f),
            )
        }
    }
}

/** Voice note: tertiary tone, a static waveform, the length, and the transcript's first lines. */
@Composable
private fun VoiceCard(b: BookmarkWithTags, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    val peaks = app.stash.bookmarks.screens.voice.rememberPeaks(b.filePath, bars = 24)
    val transcript = b.content.orEmpty()
    val status = when {
        transcript.isNotEmpty() -> null
        b.fetchStatus == app.stash.bookmarks.data.model.FetchStatus.PENDING -> "Transcribing…"
        b.fetchStatus == app.stash.bookmarks.data.model.FetchStatus.DONE -> "No speech found"
        else -> null
    }
    TransformCard(
        color = colors.tertiaryContainer,
        onOpen = { origin -> nav.push(Route.Item(b.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        contentPadding = PaddingValues(16.dp),
        accessibilityLabel = "Voice note: ${b.title.ifEmpty { "untitled" }}",
        onLongClick = onLongPress,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StashText(
                    text = "Voice \u00B7 ${app.stash.bookmarks.screens.voice.formatClock((b.durationSec ?: 0) * 1000L)}",
                    variant = StashTypeVariant.TitleSmallEmphasized,
                    color = colors.onTertiaryContainer,
                    style = TextStyle(letterSpacing = 0.6.sp),
                )
                Ico(IconName.Mic, size = 20.dp, tint = colors.onTertiaryContainer)
            }
            if (b.title.isNotEmpty()) {
                StashText(
                    text = b.title,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    color = colors.onTertiaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            app.stash.bookmarks.screens.voice.Waveform(
                peaks = peaks,
                progress = 0f,
                rest = colors.onTertiaryContainer.copy(alpha = 0.45f),
                modifier = Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .height(28.dp),
            )
            val line = transcript.ifEmpty { status.orEmpty() }
            if (line.isNotEmpty()) {
                StashText(
                    text = line,
                    variant = StashTypeVariant.BodyMedium,
                    color = colors.onTertiaryContainer,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .alpha(if (transcript.isEmpty()) 0.7f else 0.9f),
                )
            }
        }
    }
}

@Composable
private fun ImageCard(b: BookmarkWithTags, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(Route.Item(b.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        accessibilityLabel = b.title,
        onLongClick = onLongPress,
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .background(colors.surfaceContainerHighest),
            ) {
                val src = b.thumbPath ?: b.filePath
                if (src != null) RemoteImage(source = src, modifier = Modifier.fillMaxSize(), maxPx = 720)
            }
            Column(Modifier.padding(BodyPadding)) {
                StashText(
                    text = b.title,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FileCard(b: BookmarkWithTags, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val nav = LocalNavigator.current
    val seed = StashModel.hostSeed(b.title)
    val tone = remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(Route.Item(b.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        contentPadding = PaddingValues(14.dp),
        accessibilityLabel = b.title,
        onLongClick = onLongPress,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tone.container),
                contentAlignment = Alignment.Center,
            ) {
                StashText(
                    text = StashModel.glyphFor(b.bookmark),
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    color = tone.onContainer,
                    style = TextStyle(fontWeight = FontWeight.Bold),
                )
            }
            StashText(
                text = b.title,
                variant = StashTypeVariant.TitleMediumEmphasized,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Meta("${StashModel.sourceLabel(b.bookmark)} · ${ago(b.createdAt)}")
        }
    }
}

/** Saved Markdown / text file: type label, title, and the first lines of the file. */
@Composable
private fun TextFileCard(b: BookmarkWithTags, copy: CopyTargets, onLongPress: () -> Unit, modifier: Modifier) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    val markdown = StashModel.cardKind(b) == StashModel.CardKind.MARKDOWN
    val preview = remember(b.content, b.description) { StashModel.filePreview(b.bookmark, 4) }
    val label = StashModel.kindLabel(b) ?: "File"
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(Route.Item(b.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = R,
        contentPadding = PaddingValues(16.dp),
        accessibilityLabel = "$label: ${b.title}",
        onLongClick = onLongPress,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StashText(
                    text = label,
                    variant = StashTypeVariant.TitleSmallEmphasized,
                    color = colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(letterSpacing = 0.6.sp),
                    modifier = Modifier.weight(1f, fill = false),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    CopyButton(copy, colors.onSurfaceVariant, edge = false)
                    Ico(StashModel.kindIcon(b.bookmark) ?: "description", size = 20.dp, tint = colors.primary)
                }
            }
            StashText(
                text = b.title.ifEmpty { "Untitled file" },
                variant = StashTypeVariant.TitleMediumEmphasized,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (preview.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    StashText(
                        text = preview,
                        variant = StashTypeVariant.BodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        style = if (markdown) {
                            TextStyle.Default
                        } else {
                            TextStyle(fontFamily = StashMonoFontFamily, fontSize = 12.sp, lineHeight = 16.sp)
                        },
                    )
                }
            }
            Meta("${if (b.readAt != null) "Opened" else "Unread"} · ${ago(b.createdAt)}", Modifier.padding(top = 10.dp))
        }
    }
}
