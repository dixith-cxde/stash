package app.stash.bookmarks.screens.image

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.openFileExternally
import app.stash.bookmarks.screens.components.shareFile
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.ZoomableImage
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import app.stash.bookmarks.ui.theme.withAlpha

/**
 * In-app viewer for a saved image: fitted to the screen, pinch / double tap to zoom, pan and
 * fling. Tap to show or hide the top bar. Open it in another app or share it from the menu.
 * Port of `src/app/image/[id].tsx`.
 */
@Composable
fun ImageScreen(route: Route.Image, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(
        kind = TransitionKind.AXIS_Y,
        onDismiss = onDismiss,
        originId = originId,
        background = StashTheme.colors.surfaceContainerLowest,
    ) {
        ImageBody(route.id)
    }
}

@Composable
private fun ImageBody(id: String) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val repo = LocalStash.current.repo
    val springs = rememberStashSprings()
    val close = LocalTransitionClose.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val result = rememberDbQuery<BookmarkWithTags?>(null, id) { getBookmark(id) }
    val b = result.data
    var menu by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(false) }
    val fade by animateFloatAsState(
        targetValue = if (hidden) 0f else 1f,
        animationSpec = springs.defaultEffects,
        label = "imageBar",
    )

    val uri = b?.let { it.filePath ?: it.thumbPath ?: it.imageUrl }
    val unread = b != null && b.readAt == null
    LaunchedEffect(unread, id) {
        if (unread) repo.updateBookmark(id, BookmarkPatch(readAt = Patch.Set(System.currentTimeMillis())))
    }
    val filePath = b?.filePath

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surfaceContainerLowest),
    ) {
        if (uri != null) {
            ZoomableImage(
                uri = uri,
                modifier = Modifier.fillMaxSize(),
                onTap = { hidden = !hidden },
                accessibilityLabel = b?.title?.takeIf { it.isNotEmpty() } ?: "Image",
            )
        } else if (!result.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StashText(text = "This image is gone.", variant = StashTypeVariant.TitleMediumEmphasized)
            }
        }

        // Hidden bar: not drawn (so taps reach the image) once it has faded out.
        if (!hidden || fade > 0f) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = fade }
                    .background(colors.surfaceContainerLowest.withAlpha(0.85f))
                    .padding(top = statusTop + 8.dp, start = 12.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BackPill(label = "Back", onClick = { if (!hidden) close() })
                StashText(
                    text = b?.title.orEmpty(),
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (filePath != null) {
                    StashIconButton(
                        icon = IconName.MoreVert,
                        accessibilityLabel = "Image options",
                        variant = StashIconButtonVariant.TONAL,
                        onClick = { if (!hidden) menu = true },
                    )
                }
            }
        }
    }

    if (menu && b != null) {
        val mime = b.mimeType ?: "image/*"
        ActionSheet(
            title = b.title,
            onDismiss = { menu = false },
            actions = if (filePath != null) {
                listOf(
                    SheetAction("Open in another app", IconName.OpenInNew) { openFileExternally(context, filePath, mime, b.title) },
                    SheetAction("Share", IconName.Share) { shareFile(context, filePath, mime, b.title) },
                )
            } else {
                emptyList()
            },
        )
    }
}
