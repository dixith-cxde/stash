package app.stash.bookmarks.screens.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.CollectionSummary
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TransformCard
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.CollectionTones
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/** "12 items · 3 PDFs" (RN `collectionSummary`). */
fun collectionSummary(c: CollectionSummary): String {
    val parts = mutableListOf(Formatters.plural(c.node.itemCount, "item"))
    val pdfs = c.byType[BookmarkType.PDF] ?: 0
    val notes = c.byType[BookmarkType.TEXT] ?: 0
    if (pdfs > 0) {
        parts.add(Formatters.plural(pdfs, "PDF"))
    } else if (notes > 0) {
        parts.add(Formatters.plural(notes, "note"))
    }
    return parts.joinToString(" · ")
}

/** The tones of a collection (its seed color in the current theme). */
@Composable
fun rememberCollectionTones(c: CollectionSummary): CollectionTones {
    val dark = StashTheme.isDark
    val seed = StashModel.folderSeed(c.node.folder)
    return remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
}

/** The decoration shape for slot [index] (cookie / clover alternate). */
internal fun decorShape(index: Int): MaterialShapeName =
    MaterialShapeName.fromWire(StashModel.DECOR_SHAPES[index % StashModel.DECOR_SHAPES.size])
        ?: MaterialShapeName.COOKIE_9_SIDED

/**
 * Collection card: tonal container, cookie / clover decoration bleeding off the top right, icon
 * tile, name and counts. Opens the collection with a container transform. Inside a selection
 * scope, a long press selects it (key = the collection id). Size it with [modifier] (RN passed
 * `height` and `width` or `flex: 1`).
 * Port of `CollectionCard` in `src/features/collections/CollectionCards.tsx`.
 */
@Composable
fun CollectionCard(
    c: CollectionSummary,
    index: Int,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val tone = rememberCollectionTones(c)
    val nav = LocalNavigator.current
    val summary = collectionSummary(c)
    TransformCard(
        color = tone.container,
        onOpen = { origin -> nav.push(Route.Collection(c.node.id), origin) },
        modifier = modifier.height(height),
        corner = 28.dp,
        accessibilityLabel = "${c.node.name}, $summary",
        selectKey = c.node.id,
    ) {
        ShapeView(
            name = decorShape(index),
            size = 120.dp,
            color = tone.accent,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 36.dp, y = (-34).dp),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tone.onContainer),
                contentAlignment = Alignment.Center,
            ) {
                Ico(StashModel.folderIcon(c.node.folder), size = 22.dp, tint = tone.container)
            }
            Column {
                StashText(
                    text = c.node.name,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    color = tone.onContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StashText(
                    text = summary,
                    variant = StashTypeVariant.BodySmall,
                    color = tone.onContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/**
 * Compact collection pill for the Home row: tonal container, icon, name and item count.
 * Port of `CollectionPill` in `src/features/collections/CollectionCards.tsx`.
 */
@Composable
fun CollectionPill(c: CollectionSummary, modifier: Modifier = Modifier) {
    val tone = rememberCollectionTones(c)
    val nav = LocalNavigator.current
    TransformCard(
        color = tone.container,
        onOpen = { origin -> nav.push(Route.Collection(c.node.id), origin) },
        modifier = modifier.height(48.dp),
        corner = 20.dp,
        contentPadding = PaddingValues(horizontal = 16.dp),
        accessibilityLabel = "${c.node.name}, ${collectionSummary(c)}",
    ) {
        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Ico(StashModel.folderIcon(c.node.folder), size = 20.dp, tint = tone.onContainer)
            StashText(
                text = c.node.name,
                variant = StashTypeVariant.LabelLargeEmphasized,
                color = tone.onContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
            )
            StashText(
                text = c.node.itemCount.toString(),
                variant = StashTypeVariant.LabelLarge,
                color = tone.onContainer,
                modifier = Modifier.alpha(0.7f),
            )
        }
    }
}

/** Smart views pair up as split pills: full outer ends, 8dp where the two meet. */
private val SMART_H = 72.dp
val PILL_LEFT = Corners4(SMART_H / 2, 8.dp, 8.dp, SMART_H / 2)
val PILL_RIGHT = Corners4(8.dp, SMART_H / 2, SMART_H / 2, 8.dp)

/** Icon-tile colors of a smart view tile. */
@Immutable
data class TileTone(val bg: Color, val fg: Color)

/**
 * Smart view tile on Library: 72dp, icon tile + name + count. Opens [route].
 * Port of `SmartViewTile` in `src/features/collections/CollectionCards.tsx`.
 */
@Composable
fun SmartViewTile(
    route: Route,
    label: String,
    detail: String,
    tile: TileTone,
    modifier: Modifier = Modifier,
    icon: IconName? = null,
    glyph: String? = null,
    corners: Corners4? = null,
) {
    val colors = StashTheme.colors
    val nav = LocalNavigator.current
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(route, origin) },
        modifier = modifier.height(SMART_H),
        corner = 24.dp,
        corners = corners,
        contentPadding = PaddingValues(horizontal = 16.dp),
        accessibilityLabel = "$label, $detail",
    ) {
        Row(
            modifier = Modifier.fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(tile.bg),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) {
                    Ico(icon, size = 20.dp, tint = tile.fg)
                } else {
                    StashText(
                        text = glyph.orEmpty(),
                        variant = StashTypeVariant.LabelMedium,
                        color = tile.fg,
                        style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                StashText(
                    text = label,
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StashText(
                    text = detail,
                    variant = StashTypeVariant.LabelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Every collection with counts, live (RN `useCollections`). */
@Composable
fun rememberCollections(): app.stash.bookmarks.ui.data.DbResult<List<CollectionSummary>> =
    app.stash.bookmarks.ui.data.rememberDbQuery(emptyList<CollectionSummary>()) { loadCollections() }
