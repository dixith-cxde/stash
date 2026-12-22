package app.stash.bookmarks.screens.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.ui.kit.LocalSelectionController
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.SelectOverlay
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TransformCard
import app.stash.bookmarks.ui.kit.WavyProgressBar
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/** "PDF · page 4 of 12", "YouTube · 3:12", "github.com · 2d"… (RN `meta`). */
internal fun itemMeta(b: BookmarkWithTags): String {
    val k = StashModel.cardKind(b)
    val pageCount = b.pageCount
    val lastPage = b.lastPage
    if (k == StashModel.CardKind.PDF) {
        if (pageCount != null && pageCount > 0 && lastPage != null && lastPage > 1) return "PDF · page $lastPage of $pageCount"
        return if (pageCount != null && pageCount > 0) "PDF · $pageCount pp${if (b.readAt != null) "" else " · unread"}" else "PDF"
    }
    if (k == StashModel.CardKind.VIDEO) {
        val d = StashModel.formatDuration(b.durationSec)
        return "YouTube${if (b.durationSec != null && b.durationSec != 0 && d != null) " · $d" else ""}"
    }
    if (k == StashModel.CardKind.NOTE) return "Note · edited ${Formatters.relativeTime(b.updatedAt)}"
    val whenText = Formatters.relativeTime(b.createdAt).replace(" ago", "")
    val label = StashModel.kindLabel(b)
    if (label != null && k == StashModel.CardKind.LINK) return "$label · $whenText"
    return "${StashModel.sourceLabel(b.bookmark)} · $whenText"
}

private data class TileColors(val bg: Color, val fg: Color)

@Composable
private fun rememberTile(b: BookmarkWithTags): TileColors {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val k = StashModel.cardKind(b)
    return when (k) {
        StashModel.CardKind.PDF -> TileColors(colors.tertiaryContainer, colors.onTertiaryContainer)
        StashModel.CardKind.NOTE -> TileColors(colors.secondaryContainer, colors.onSecondaryContainer)
        else -> {
            val seed = StashModel.hostSeed(b.url ?: b.title)
            val t = remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
            TileColors(t.container, t.onContainer)
        }
    }
}

/** The art square of a row / tile: cover image, play glyph, kind icon or extension glyph. */
@Composable
private fun BoxScope.Art(b: BookmarkWithTags, size: Dp) {
    val tile = rememberTile(b)
    val img = b.imageUrl ?: b.thumbPath
    val k = StashModel.cardKind(b)
    // Generic files keep their extension glyph ("ZIP"); apps, repos, docs and text files get icons.
    val icon = if (k == StashModel.CardKind.FILE) null else StashModel.kindIcon(b.bookmark)
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(tile.bg),
        contentAlignment = Alignment.Center,
    ) {
        when {
            img != null -> RemoteImage(source = img, modifier = Modifier.fillMaxSize())
            k == StashModel.CardKind.VIDEO -> Ico(IconName.PlayArrowFill, size = size * 0.4f, tint = tile.fg)
            icon != null -> Ico(icon, size = size * 0.42f, tint = tile.fg)
            else -> {
                val glyph = StashModel.glyphFor(b.bookmark)
                val fontSize = with(LocalDensity.current) { (if (glyph.length > 1) size * 0.23f else size * 0.43f).toSp() }
                StashText(
                    text = glyph,
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    color = tile.fg,
                    maxLines = 1,
                    style = TextStyle(fontWeight = FontWeight.Bold, fontSize = fontSize, lineHeight = fontSize * 1.15f),
                )
            }
        }
    }
}

/**
 * Collection list row: 56dp art tile, meta, title, optional PDF progress.
 * Port of `ItemRow` in `src/features/collections/ItemViews.tsx`.
 */
@Composable
fun ItemRow(
    b: BookmarkWithTags,
    modifier: Modifier = Modifier,
    corners: Corners4? = null,
) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    val pageCount = b.pageCount ?: 0
    val lastPage = b.lastPage ?: 0
    val progress = if (pageCount > 0 && lastPage > 1) lastPage.toFloat() / pageCount else 0f
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(itemRoute(b), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = 20.dp,
        corners = corners,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
        accessibilityLabel = b.title,
        selectKey = "b:${b.id}",
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp)),
            ) {
                Art(b, 56.dp)
            }
            Column(Modifier.weight(1f)) {
                StashText(
                    text = itemMeta(b),
                    variant = StashTypeVariant.LabelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StashText(
                    text = b.title.ifEmpty { "Untitled" },
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (progress > 0f) {
                    WavyProgressBar(value = progress, wavy = true, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

/**
 * Collection grid tile: 96dp cover, meta, two-line title.
 * Port of `ItemTile` in `src/features/collections/ItemViews.tsx`.
 */
@Composable
fun ItemTile(
    b: BookmarkWithTags,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(itemRoute(b), origin) },
        modifier = modifier,
        corner = 24.dp,
        accessibilityLabel = b.title,
        selectKey = "b:${b.id}",
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(96.dp),
            ) {
                Art(b, 96.dp)
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp)) {
                StashText(
                    text = itemMeta(b),
                    variant = StashTypeVariant.LabelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 11.sp),
                )
                StashText(
                    text = b.title.ifEmpty { "Untitled" },
                    variant = StashTypeVariant.LabelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .heightIn(min = 36.dp),
                )
            }
        }
    }
}

/** Where a highlight is ("Page 4 · your note: … · Title"). */
private fun highlightWhere(h: HighlightWithTags, showSource: Boolean, unit: String): String =
    listOfNotNull(
        h.page?.takeIf { it != 0 }?.let { "$unit $it" },
        h.note?.takeIf { it.isNotEmpty() }?.let { "your note: $it" },
        if (showSource) (h.bookmarkTitle ?: h.sourceTitle)?.takeIf { it.isNotEmpty() } else null,
    ).joinToString(" · ")

/**
 * A highlight as a tinted quote card. [unit] names its position ("Page 4" in a PDF). With
 * [onPress] it is tappable (jump to where it was taken). Inside a selection scope a long press
 * selects it (key "h:<id>") and taps toggle it while selecting.
 * Port of `HighlightCard` in `src/features/collections/ItemViews.tsx`.
 */
@Composable
fun HighlightCard(
    h: HighlightWithTags,
    modifier: Modifier = Modifier,
    showSource: Boolean = false,
    unit: String = "Paragraph",
    onPress: (() -> Unit)? = null,
) {
    val dark = StashTheme.isDark
    val tone = remember(h.color, dark) { CollectionTonesEngine.highlightTone(h.color.wire, dark) }
    val where = highlightWhere(h, showSource, unit)
    val body: @Composable () -> Unit = {
        Column {
            StashText(
                text = "\u201C${h.text}\u201D",
                variant = StashTypeVariant.BodyLarge,
                color = tone.fg,
                style = TextStyle(fontWeight = FontWeight.SemiBold, lineHeight = 23.sp),
            )
            if (where.isNotEmpty()) {
                StashText(
                    text = if (onPress != null) "$where · Go to page" else where,
                    variant = StashTypeVariant.LabelMedium,
                    color = tone.fg,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .alpha(0.8f),
                )
            }
        }
    }
    val selection = LocalSelectionController.current
    if (selection != null) {
        val key = "h:${h.id}"
        val selecting = selection.active
        val selected = selection.isSelected(key)
        val springs = rememberStashSprings()
        val sink by animateFloatAsState(
            targetValue = if (selecting && selected) 0.94f else 1f,
            animationSpec = springs.fastSpatial,
            label = "highlightSink",
        )
        Box(
            modifier = modifier.graphicsLayer {
                scaleX = sink
                scaleY = sink
            },
        ) {
            PressableSurface(
                kind = PressMorphKind.CARD,
                corner = 24.dp,
                onPress = if (selecting) ({ selection.toggle(key) }) else onPress,
                onLongPress = { selection.toggle(key) },
                accessibilityRole = if (selecting) Role.Checkbox else Role.Button,
                isSelected = if (selecting) selected else null,
                accessibilityLabel = "Highlight: ${h.text}${if (where.isNotEmpty()) ". $where" else ""}",
                containerColor = tone.bg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(Modifier.padding(16.dp)) { body() }
            }
            if (selecting) {
                SelectOverlay(selected = selected, corner = 24.dp, modifier = Modifier.matchParentSize())
            }
        }
        return
    }
    if (onPress != null) {
        PressableSurface(
            kind = PressMorphKind.CARD,
            corner = 24.dp,
            onPress = onPress,
            accessibilityLabel = "Highlight: ${h.text}. $where. Go to page",
            containerColor = tone.bg,
            modifier = modifier.fillMaxWidth(),
        ) {
            Box(Modifier.padding(16.dp)) { body() }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(tone.bg)
                .clearAndSetSemantics { contentDescription = "Highlight: ${h.text}" }
                .padding(16.dp),
        ) {
            body()
        }
    }
}
