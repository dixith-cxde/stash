package app.stash.bookmarks.screens.feeds

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.FeedWithCounts
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberSelectionProgress
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.MorphingShapeView
import app.stash.bookmarks.ui.shapes.ShapeFit
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

private val SIZE = 56.dp
private val BLEED = 8.dp

/** Lays the content out [d] larger on every side than the space it reports (an overhang). */
private fun Modifier.bleed(d: Dp): Modifier = layout { m, c ->
    val px = d.roundToPx()
    val p = m.measure(c.offset(horizontal = 2 * px, vertical = 2 * px))
    layout((p.width - 2 * px).coerceAtLeast(0), (p.height - 2 * px).coerceAtLeast(0)) { p.place(-px, -px) }
}

@Composable
private fun Avatar(
    label: String,
    bg: Color,
    fg: Color,
    glyph: String?,
    count: Int,
    selected: Boolean,
    onPress: () -> Unit,
    icon: IconName = IconName.RssFeed,
    shape: MaterialShapeName = MaterialShapeName.COOKIE_9_SIDED,
    a11y: String? = null,
) {
    val colors = StashTheme.colors
    val sel = rememberSelectionProgress(selected)
    PressableSurface(
        corner = 0.dp,
        kind = PressMorphKind.CARD,
        pressedCorner = 0.dp,
        pressedScale = 0.92f,
        onPress = onPress,
        accessibilityLabel = a11y ?: if (count > 0) "$label, $count new" else label,
        isSelected = if (a11y != null) null else selected,
        // The surface clips; it bleeds past the 64dp item so the ring and badge can overhang.
        modifier = Modifier.bleed(BLEED),
    ) {
        Column(
            Modifier
                .padding(BLEED)
                .width(64.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(SIZE)) {
                // Selected: the 9-sided cookie morphs into a circle and a ring fades in.
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .requiredSize(SIZE + 10.dp)
                        .graphicsLayer {
                            alpha = sel.color.value
                            val s = 0.9f + 0.1f * sel.shape.value
                            scaleX = s
                            scaleY = s
                        }
                        .border(2.dp, colors.primary, CircleShape),
                )
                Box(Modifier.size(SIZE), contentAlignment = Alignment.Center) {
                    MorphingShapeView(
                        shape = if (selected) MaterialShapeName.CIRCLE else shape,
                        size = SIZE,
                        color = bg,
                        fit = ShapeFit.BOX,
                    )
                    if (glyph != null) {
                        StashText(
                            text = glyph,
                            variant = StashTypeVariant.TitleLargeEmphasized,
                            color = fg,
                            style = TextStyle(fontWeight = FontWeight.Bold),
                        )
                    } else {
                        Ico(icon, size = if (icon == IconName.Add) 28.dp else 24.dp, tint = fg)
                    }
                }
                if (count > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 6.dp, y = (-4).dp)
                            .defaultMinSize(minWidth = 22.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(colors.surface)
                            .padding(2.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(colors.primary)
                            .padding(horizontal = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        StashText(
                            text = if (count > 99) "99+" else count.toString(),
                            variant = StashTypeVariant.LabelMedium,
                            color = colors.onPrimary,
                            style = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
            StashText(
                text = label,
                variant = StashTypeVariant.LabelMedium,
                color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold),
                modifier = Modifier.widthIn(max = 64.dp),
            )
        }
    }
}

/**
 * Source avatars with unread counts (design: Feeds); tapping one filters the list.
 * Port of `src/features/feeds/SourceRail.tsx`.
 *
 * @param onAdd leading "+" (follow a site), at the far left of the rail.
 */
@Composable
internal fun SourceRail(
    feeds: List<FeedWithCounts>,
    value: String?,
    onChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
    onAdd: (() -> Unit)? = null,
) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    LazyRow(
        modifier = modifier.semantics { contentDescription = "Sources" },
        contentPadding = PaddingValues(start = StashLayout.gutter + 4.dp, end = StashLayout.gutter + 4.dp, top = 20.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onAdd != null) {
            item(key = "follow", contentType = "avatar") {
                Avatar(
                    label = "Follow",
                    a11y = "Follow a site",
                    bg = colors.secondaryContainer,
                    fg = colors.onSecondaryContainer,
                    glyph = null,
                    icon = IconName.Add,
                    shape = MaterialShapeName.SQUARE,
                    count = 0,
                    selected = false,
                    onPress = onAdd,
                )
            }
        }
        item(key = "all", contentType = "avatar") {
            Avatar(
                label = "All",
                bg = colors.primaryContainer,
                fg = colors.onPrimaryContainer,
                glyph = null,
                count = 0,
                selected = value == null,
                onPress = { onChange(null) },
            )
        }
        items(feeds, key = { it.feed.id }, contentType = { "avatar" }) { f ->
            val tone = CollectionTonesEngine.collectionTones(StashModel.hostSeed(f.feed.siteUrl ?: f.feed.url), dark)
            Avatar(
                label = f.feed.title,
                bg = tone.container,
                fg = tone.onContainer,
                glyph = sourceGlyph(f.feed.title),
                count = f.unread,
                selected = value == f.feed.id,
                onPress = { onChange(if (value == f.feed.id) null else f.feed.id) },
            )
        }
    }
}
