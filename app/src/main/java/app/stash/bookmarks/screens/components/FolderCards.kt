package app.stash.bookmarks.screens.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.DirNode
import app.stash.bookmarks.data.model.FolderModel
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TransformCard
import app.stash.bookmarks.ui.theme.CollectionTones
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

@Composable
private fun rememberDirTones(d: DirNode): CollectionTones {
    val dark = StashTheme.isDark
    val seed = FolderModel.dirSeed(d.dir)
    return remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
}

/**
 * Folder card in the Home feed: a tonal card with the folder icon tile, its collection, up to
 * three cover thumbnails in a row, then name and counts. Opens the folder with a container
 * transform. Port of `FolderCard` in `src/features/folders/FolderCards.tsx`.
 */
@Composable
fun FolderCard(d: DirNode, modifier: Modifier = Modifier) {
    val tone = rememberDirTones(d)
    val nav = LocalNavigator.current
    val summary = FolderModel.dirSummary(d)
    TransformCard(
        color = tone.container,
        onOpen = { origin -> nav.push(Route.Folder(d.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = 28.dp,
        contentPadding = PaddingValues(16.dp),
        accessibilityLabel = "Folder ${d.name}, $summary${d.collectionName?.let { ", in $it" } ?: ""}",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tone.onContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(FolderModel.dirIcon(d.dir), size = 22.dp, tint = tone.container)
                }
                val collection = d.collectionName
                if (!collection.isNullOrEmpty()) {
                    StashText(
                        text = collection,
                        variant = StashTypeVariant.LabelMedium,
                        color = tone.onContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(1f)
                            .alpha(0.8f),
                    )
                }
            }
            if (d.covers.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    d.covers.take(3).forEach { uri ->
                        RemoteImage(
                            source = uri,
                            maxPx = 256,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .widthIn(max = 52.dp)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    }
                }
            }
            Column {
                StashText(
                    text = d.name,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    color = tone.onContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                StashText(
                    text = summary,
                    variant = StashTypeVariant.BodySmall,
                    color = tone.onContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .alpha(0.8f),
                )
            }
        }
    }
}

/**
 * A folder as a row in an item list (same size as [ItemRow]).
 * Port of `FolderRow` in `src/features/folders/FolderCards.tsx`.
 */
@Composable
fun FolderRow(
    d: DirNode,
    modifier: Modifier = Modifier,
    corners: app.stash.bookmarks.ui.motion.Corners4? = null,
) {
    val colors = StashTheme.colors
    val tone = rememberDirTones(d)
    val nav = LocalNavigator.current
    val summary = FolderModel.dirSummary(d)
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(Route.Folder(d.id), origin) },
        modifier = modifier.fillMaxWidth(),
        corner = 20.dp,
        corners = corners,
        contentPadding = PaddingValues(10.dp),
        accessibilityLabel = "Folder ${d.name}, $summary",
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tone.container),
                contentAlignment = Alignment.Center,
            ) {
                Ico(FolderModel.dirIcon(d.dir), size = 26.dp, tint = tone.onContainer)
            }
            Column(Modifier.weight(1f)) {
                StashText(
                    text = "Folder · $summary",
                    variant = StashTypeVariant.LabelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StashText(
                    text = d.name,
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Ico(IconName.ChevronRight, size = 22.dp, tint = colors.onSurfaceVariant)
        }
    }
}

/**
 * A folder as a grid tile (same size as [ItemTile]).
 * Port of `FolderTile` in `src/features/folders/FolderCards.tsx`.
 */
@Composable
fun FolderTile(d: DirNode, modifier: Modifier = Modifier) {
    val colors = StashTheme.colors
    val tone = rememberDirTones(d)
    val nav = LocalNavigator.current
    val summary = FolderModel.dirSummary(d)
    TransformCard(
        color = colors.surfaceContainer,
        onOpen = { origin -> nav.push(Route.Folder(d.id), origin) },
        modifier = modifier,
        corner = 24.dp,
        accessibilityLabel = "Folder ${d.name}, $summary",
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .background(tone.container),
                contentAlignment = Alignment.Center,
            ) {
                Ico(FolderModel.dirIcon(d.dir), size = 40.dp, tint = tone.onContainer)
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp)) {
                StashText(
                    text = "Folder · $summary",
                    variant = StashTypeVariant.LabelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 11.sp),
                )
                StashText(
                    text = d.name,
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
