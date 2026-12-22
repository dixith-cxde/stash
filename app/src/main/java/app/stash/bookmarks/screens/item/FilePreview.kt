package app.stash.bookmarks.screens.item

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.files.FileKinds
import app.stash.bookmarks.data.files.FileLike
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.StashModel.CardKind
import app.stash.bookmarks.screens.markdown.MarkdownView
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.PaletteEngine
import app.stash.bookmarks.ui.theme.StashMonoFontFamily
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/** Kinds that get an inline preview on the item page. */
fun hasFilePreview(k: CardKind, b: BookmarkWithTags): Boolean =
    (k == CardKind.PDF && b.thumbPath != null) ||
        (k == CardKind.IMAGE && (b.thumbPath ?: b.filePath) != null) ||
        ((k == CardKind.MARKDOWN || k == CardKind.TEXTFILE) && !b.content.isNullOrEmpty())

/** A PDF page stays paper-light in both themes (RN `STASH_PALETTE.light.surfaceContainerLow`). */
private val PAPER: Color by lazy {
    Color(PaletteEngine.seedPalette(PaletteEngine.STASH_SEED, dark = false).surfaceContainerLow)
}

/**
 * Item page preview (no file reads: everything comes from the row): the PDF's first-page
 * thumbnail with its page position, the image itself, or the first lines of a Markdown / text
 * file from the excerpt saved with it. Tapping it goes to the right viewer. [corners] places it
 * in the item page's section group.
 * Port of `src/features/files/FilePreview.tsx`.
 */
@Composable
fun FilePreview(
    b: BookmarkWithTags,
    kind: CardKind,
    onOpen: () -> Unit,
    corners: Corners4,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val label = when (kind) {
        CardKind.PDF -> "PDF"
        CardKind.IMAGE -> "Image"
        else -> StashModel.kindLabel(b) ?: "File"
    }
    val icon = when (kind) {
        CardKind.PDF -> "pictureAsPdf"
        CardKind.IMAGE -> "image"
        else -> StashModel.kindIcon(b.bookmark) ?: "description"
    }
    val pageCount = b.pageCount ?: 0
    val lastPage = b.lastPage ?: 0
    val where = if (kind == CardKind.PDF && pageCount > 0) {
        if (lastPage > 1) "Page $lastPage of $pageCount" else "$pageCount page${if (pageCount == 1) "" else "s"}"
    } else {
        null
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(corners.toShape())
            .background(colors.surfaceContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Ico(icon, size = 20.dp, tint = colors.primary)
            StashText(
                text = "Preview \u00B7 $label",
                variant = StashTypeVariant.TitleSmallEmphasized,
                color = colors.primary,
                modifier = Modifier.weight(1f),
            )
            if (where != null) {
                StashText(text = where, variant = StashTypeVariant.LabelLarge, color = colors.onSurfaceVariant)
            }
        }

        PressableSurface(
            corner = 20.dp,
            pressedCorner = 28.dp,
            onPress = onOpen,
            accessibilityLabel = "Open ${b.title}",
            modifier = Modifier.fillMaxWidth(),
        ) {
            val thumb = b.thumbPath
            when {
                kind == CardKind.PDF && thumb != null -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(colors.surfaceContainerHighest)
                        .padding(top = 20.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier
                            .size(width = 180.dp, height = 240.dp)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(PAPER),
                    ) {
                        RemoteImage(
                            source = thumb,
                            modifier = Modifier.matchParentSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                kind == CardKind.IMAGE -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .background(colors.surfaceContainerHighest),
                ) {
                    RemoteImage(
                        source = b.thumbPath ?: b.filePath,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
                kind == CardKind.MARKDOWN -> Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .clipToBounds()
                        .background(colors.surfaceContainerLow)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        // RN pointerEvents="none": the whole card opens the file.
                        .clearAndSetSemantics { },
                ) {
                    val md = remember(b.content) { FileKinds.headLines(b.content.orEmpty(), 18, 400) }
                    MarkdownView(markdown = md)
                }
                else -> {
                    val mono = remember(b.mimeType, b.filePath, b.title) {
                        FileKinds.prefersMonospace(FileLike(mimeType = b.mimeType, filePath = b.filePath, title = b.title))
                    }
                    val text = remember(b.content) { FileKinds.headLines(b.content.orEmpty(), 14) }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .clipToBounds()
                            .background(colors.surfaceContainerLow)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        StashText(
                            text = text,
                            variant = if (mono) StashTypeVariant.BodySmall else StashTypeVariant.BodyMedium,
                            maxLines = 14,
                            overflow = TextOverflow.Ellipsis,
                            style = if (mono) {
                                TextStyle(fontFamily = StashMonoFontFamily, lineHeight = 18.sp)
                            } else {
                                TextStyle(fontWeight = FontWeight.Normal)
                            },
                        )
                    }
                }
            }
        }
    }
}
