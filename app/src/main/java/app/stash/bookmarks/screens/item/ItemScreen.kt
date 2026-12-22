package app.stash.bookmarks.screens.item

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.files.FileKinds
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.StashModel.CardKind
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.HighlightCard
import app.stash.bookmarks.screens.components.copyToClipboard
import app.stash.bookmarks.screens.components.rememberOpenItem
import app.stash.bookmarks.screens.components.shareFile
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.screens.detail.EditItemSheet
import app.stash.bookmarks.screens.detail.OrganizeCard
import app.stash.bookmarks.screens.feeds.SwipeAction
import app.stash.bookmarks.screens.feeds.SwipeRow
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.ListPosition
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashFloatingToolbar
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.screens.voice.VoiceSection
import app.stash.bookmarks.screens.voice.rememberVoicePlayer
import app.stash.bookmarks.ui.kit.StashToolbarDefaults
import app.stash.bookmarks.ui.kit.ToolbarFab
import app.stash.bookmarks.ui.kit.listCorners
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.uniformCorners
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.PaletteEngine
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import app.stash.bookmarks.ui.theme.Corner
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import app.stash.bookmarks.ui.theme.withAlpha
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Section group corners: extraLarge outside, extraSmall where sections meet. */
private val GROUP_OUTER = Corner.extraLarge
private val GROUP_INNER = Corner.extraSmall

/** RN `LIST_GAP`. */
private val LIST_GAP = 2.dp

private fun groupCorners(position: ListPosition): Corners4 = listCorners(position, GROUP_OUTER, GROUP_INNER)

/**
 * The item page: tone hero (or cover art) with parallax, meta, title, the content preview /
 * Organize / Your note group, highlights (swipe to delete), and a floating toolbar with the
 * open action, favorite, share and more.
 * Port of `src/app/item/[id].tsx`.
 */
@Composable
fun ItemScreen(route: Route.Item, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.CONTAINER, onDismiss = onDismiss, originId = originId) {
        val b = rememberDbQuery<BookmarkWithTags?>(null, route.id) { getBookmark(route.id) }.data
        if (b == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(StashTheme.colors.surface),
            )
            return@TransitionScreen
        }
        // The page takes its colors from the item: the hero's hue becomes the scheme's seed, so
        // the star, the Play / Open FAB, the player, chips and sheets all match the hero.
        ItemSeedTheme(seed = StashModel.hostSeed(b.url ?: b.title)) {
            ItemBody(b)
        }
    }
}

/** A full color scheme seeded from one item's hue, for everything inside [content]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ItemSeedTheme(seed: String, content: @Composable () -> Unit) {
    val dark = StashTheme.isDark
    val scheme = remember(seed, dark) {
        runCatching { PaletteEngine.seedPalette(seed, dark).toColorScheme() }.getOrNull()
    }
    if (scheme == null) {
        content()
        return
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MaterialTheme.motionScheme,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
        content = content,
    )
}

@Composable
private fun ItemBody(b: BookmarkWithTags) {
    val id = b.id
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val close = LocalTransitionClose.current
    val openItem = rememberOpenItem()

    val hls = rememberDbQuery(emptyList<HighlightWithTags>(), id) { queryHighlights(bookmarkId = id) }.data
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    val kind = StashModel.cardKind(b)
    val seed = StashModel.hostSeed(b.url ?: b.title)
    val tone = remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark, minChroma = 56.0) }
    val site = b.siteName?.takeIf { it.isNotEmpty() } ?: StashModel.sourceLabel(b.bookmark)
    // Voice notes count transcript words, but "min read" means nothing for audio.
    val minutes = if (kind == CardKind.VOICE) null else StashModel.readingMinutes(b.wordCount)
    val isFile = b.filePath != null
    val metaLine = listOfNotNull(
        StashModel.sourceLabel(b.bookmark),
        if (isFile) FileKinds.formatBytes(b.fileSize?.takeIf { it != 0L }) else null,
        "Saved ${Formatters.relativeTime(b.createdAt)}",
        minutes?.let { "$it min read" },
    ).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
    // Files show themselves in the preview card below; the hero keeps the tone artwork.
    val art = if (isFile) null else (b.imageUrl ?: b.thumbPath)
    // Links: what the URL points at ("App · Play Store", "Repo · owner/name", "Docs · MDN").
    val linkLabel = if (kind == CardKind.LINK) StashModel.kindLabel(b) else null
    val linkIcon = if (kind == CardKind.LINK) StashModel.kindIcon(b.bookmark) else null
    val action = StashModel.openAction(b.bookmark)
    val preview = hasFilePreview(kind, b)
    val isVoice = kind == CardKind.VOICE
    val player = rememberVoicePlayer(if (isVoice) b.filePath else null)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(bottom = StashToolbarDefaults.Clearance + navBottom),
        ) {
            // Hero
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
                    .background(tone.container),
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { translationY = scroll.value * 0.4f },
                ) {
                    if (art != null) {
                        RemoteImage(source = art, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                    } else {
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (-90).dp, y = (-40).dp)
                                .wrapContentSize(align = Alignment.TopStart, unbounded = true),
                        ) {
                            ShapeView(name = MaterialShapeName.SUNNY, size = 360.dp, color = tone.accent)
                        }
                        // A faint tint of the text color: long site names run over it and must stay readable.
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = 20.dp, y = 30.dp)
                                .wrapContentSize(align = Alignment.BottomEnd, unbounded = true),
                        ) {
                            ShapeView(
                                name = MaterialShapeName.COOKIE_9_SIDED,
                                size = 150.dp,
                                color = tone.onContainer.withAlpha(0.14f),
                            )
                        }
                        StashText(
                            text = site.trim().split(Regex("\\s+")).take(2).joinToString("\n"),
                            variant = StashTypeVariant.EditorialLarge,
                            color = tone.onContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontSize = 56.sp, lineHeight = 56.sp, letterSpacing = (-2).sp),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 24.dp, bottom = 28.dp),
                        )
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = statusTop + 12.dp)
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BackPill(label = "Back", onClick = close, onHero = true)
                }
            }

            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(tone.onContainer),
                    ) {
                        val favicon = b.favicon
                        if (favicon != null) RemoteImage(source = favicon, modifier = Modifier.matchParentSize(), maxPx = 96)
                    }
                    StashText(
                        text = metaLine,
                        variant = StashTypeVariant.BodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (linkLabel != null) {
                    Row(
                        Modifier
                            .padding(top = 12.dp)
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.secondaryContainer)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (linkIcon != null) Ico(linkIcon, size = 16.dp, tint = colors.onSecondaryContainer)
                        StashText(
                            text = linkLabel,
                            variant = StashTypeVariant.LabelLarge,
                            color = colors.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                StashText(
                    text = b.title.ifEmpty { "Untitled" },
                    variant = StashTypeVariant.HeadlineMediumEmphasized,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .semantics { heading() },
                )
                val description = b.description
                if (!description.isNullOrEmpty()) {
                    StashText(
                        text = description,
                        variant = StashTypeVariant.BodyMedium,
                        color = colors.onSurfaceVariant,
                        style = TextStyle(fontWeight = FontWeight.Normal),
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }

            // Content, Organize and Your note: one segmented group (big outer corners, small inner
            // ones, 2dp gaps). Links have no preview, so their group is Organize + note.
            Column(
                Modifier
                    .padding(horizontal = 16.dp)
                    .padding(top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(LIST_GAP),
            ) {
                if (isVoice) {
                    VoiceSection(b = b, player = player, corners = groupCorners(ListPosition.FIRST))
                } else if (preview) {
                    FilePreview(b = b, kind = kind, onOpen = { openItem(b) }, corners = groupCorners(ListPosition.FIRST))
                }
                OrganizeSection(b, groupCorners(if (preview || isVoice) ListPosition.MIDDLE else ListPosition.FIRST))
                androidx.compose.runtime.key(b.id) {
                    NoteField(id = b.id, initial = b.note.orEmpty(), corners = groupCorners(ListPosition.LAST), repo = repo)
                }
            }

            if (hls.isNotEmpty()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StashText(
                        text = "Highlights",
                        variant = StashTypeVariant.TitleLargeEmphasized,
                        modifier = Modifier.semantics { heading() },
                    )
                    StashText(
                        text = hls.size.toString(),
                        variant = StashTypeVariant.LabelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    StashIconButton(
                        icon = IconName.Share,
                        accessibilityLabel = "Export highlights as Markdown",
                        variant = StashIconButtonVariant.TONAL,
                        size = 40.dp,
                        onClick = {
                            shareText(context, StashModel.highlightsMarkdown(b.bookmark, hls), "Highlights: ${b.title}")
                        },
                    )
                }
                Column(
                    Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    hls.forEach { h ->
                        androidx.compose.runtime.key(h.id) {
                            val page = h.page
                            SwipeRow(
                                corners = uniformCorners(24.dp),
                                resetKey = h.id,
                                end = SwipeAction(
                                    icon = IconName.Delete,
                                    label = "Delete",
                                    bg = colors.errorContainer,
                                    fg = colors.onErrorContainer,
                                    removes = true,
                                    onCommit = {
                                        scope.launch {
                                            repo.deleteHighlight(h.id)
                                            haptics.remove()
                                            showSnackbar("Highlight deleted")
                                        }
                                    },
                                ),
                            ) {
                                HighlightCard(
                                    h = h,
                                    unit = if (kind == CardKind.PDF) "Page" else "Paragraph",
                                    onPress = if (kind == CardKind.PDF && page != null && page != 0 && b.filePath != null) {
                                        { nav.push(Route.Pdf(b.id, page)) }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        StashFloatingToolbar(
            modifier = Modifier.align(Alignment.BottomCenter),
            fab = if (isVoice) {
                ToolbarFab(
                    label = if (player.playing) "Pause" else "Play",
                    icon = if (player.playing) IconName.Pause else IconName.PlayArrowFill,
                    onPress = { player.toggle() },
                )
            } else {
                ToolbarFab(
                    label = action.label,
                    icon = IconName.fromWire(action.icon) ?: IconName.OpenInNew,
                    onPress = { openItem(b) },
                )
            },
        ) {
            StashIconButton(
                icon = IconName.Star,
                selectedIcon = IconName.StarFill,
                accessibilityLabel = "Favorite",
                selected = b.isFavorite,
                onClick = { scope.launch { repo.setFavorite(listOf(b.id), !b.isFavorite) } },
            )
            StashIconButton(
                icon = IconName.Share,
                accessibilityLabel = "Share",
                onClick = {
                    if (b.filePath != null) {
                        shareFile(context, b.filePath, b.mimeType, b.title)
                    } else {
                        val url = b.url
                        shareText(context, if (url != null) "${b.title}\n$url" else b.title, b.title)
                    }
                },
            )
            StashIconButton(icon = IconName.MoreVert, accessibilityLabel = "More", onClick = { menu = true })
        }
    }

    if (editing) EditItemSheet(b = b, onDismiss = { editing = false })
    if (menu) {
        val wasArchived = b.isArchived
        val url = b.url
        ActionSheet(
            title = b.title,
            onDismiss = { menu = false },
            actions = buildList {
                add(SheetAction("Edit", IconName.Edit) { editing = true })
                if (url != null) {
                    add(
                        SheetAction("Copy link", IconName.ContentCopy) {
                            copyToClipboard(context, url)
                            showSnackbar("Link copied")
                        },
                    )
                }
                add(
                    SheetAction(
                        if (wasArchived) "Unarchive" else "Archive",
                        if (wasArchived) IconName.Unarchive else IconName.Archive,
                    ) {
                        scope.launch { repo.setArchived(listOf(b.id), !wasArchived) }
                        showSnackbar(
                            if (wasArchived) "Moved back to your stash" else "Archived",
                            StashSnackAction("Undo") { scope.launch { repo.setArchived(listOf(b.id), wasArchived) } },
                        )
                    },
                )
                add(
                    SheetAction("Delete", IconName.Delete, destructive = true) {
                        scope.launch {
                            repo.deleteBookmarks(listOf(b.id))
                            haptics.remove()
                            showSnackbar("Deleted")
                            close()
                        }
                    },
                )
            },
        )
    }
}

/**
 * The Organize card as a group section: OrganizeCard draws its own 28dp card, so the item
 * page wraps the compact form in a card with the group's corners instead.
 */
@Composable
private fun OrganizeSection(b: BookmarkWithTags, corners: Corners4) {
    val colors = StashTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(corners.toShape())
            .background(colors.surfaceContainer)
            .padding(18.dp),
    ) {
        StashText(text = "Organize", variant = StashTypeVariant.TitleSmallEmphasized, color = colors.primary)
        Spacer(Modifier.height(12.dp))
        OrganizeCard(b = b, compact = true)
    }
}

/** NOTE_DELAY: Your note saves this long (ms) after the last keystroke. */
private const val NOTE_DELAY_MS = 500L

/** YOUR NOTE: saves as you type (debounced). */
@Composable
private fun NoteField(id: String, initial: String, corners: Corners4, repo: StashRepository) {
    val colors = StashTheme.colors
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(initial) }
    var pending by remember { mutableStateOf<Job?>(null) }
    var dirty by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(text)
    val isDirty by rememberUpdatedState(dirty)
    // Leaving the page with a pending edit still saves it (the page's own scope is cancelled).
    DisposableEffect(id) {
        onDispose {
            if (isDirty) {
                val value = latest
                CoroutineScope(SupervisorJob()).launch {
                    repo.updateBookmark(id, BookmarkPatch(note = Patch.Set(value)))
                }
            }
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(corners.toShape())
            .background(colors.surfaceContainer)
            .padding(vertical = 14.dp, horizontal = 18.dp),
    ) {
        StashText(text = "Your note", variant = StashTypeVariant.TitleSmallEmphasized, color = colors.primary)
        StashInput(
            value = text,
            onValueChange = { t ->
                text = t
                dirty = true
                pending?.cancel()
                pending = scope.launch {
                    delay(NOTE_DELAY_MS)
                    repo.updateBookmark(id, BookmarkPatch(note = Patch.Set(t)))
                    dirty = false
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .heightIn(min = 66.dp)
                .semantics { contentDescription = "Your note" },
            textStyle = StashTypeVariant.BodyMedium.resolve().merge(TextStyle(color = colors.onSurface)),
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { inner ->
                Box {
                    if (text.isEmpty()) {
                        StashText(
                            text = "Why did you save this?",
                            variant = StashTypeVariant.BodyMedium,
                            color = colors.onSurfaceVariant.withAlpha(0.7f),
                        )
                    }
                    inner()
                }
            },
        )
    }
}
