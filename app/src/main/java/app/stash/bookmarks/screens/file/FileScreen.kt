package app.stash.bookmarks.screens.file

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.files.FileKinds
import app.stash.bookmarks.data.files.FileLike
import app.stash.bookmarks.data.files.FileReader
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.copyToClipboard
import app.stash.bookmarks.screens.components.openFileExternally
import app.stash.bookmarks.screens.components.openWebLink
import app.stash.bookmarks.screens.components.shareFile
import app.stash.bookmarks.screens.markdown.MarkdownView
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.shapes.StashLoadingIndicator
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashMonoFontFamily
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import app.stash.bookmarks.ui.theme.withAlpha
import kotlinx.coroutines.CancellationException

/**
 * In-app viewer for saved Markdown and plain-text files. Reads at most the first 200 KB
 * (off the main thread), renders it as a lazy list of chunks, and offers the rest in another
 * app. Markdown goes through the note renderer; text is selectable and wraps.
 * Port of `src/app/file/[id].tsx`.
 */
@Composable
fun FileScreen(route: Route.File, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.AXIS_Y, onDismiss = onDismiss, originId = originId) {
        FileBody(route.id)
    }
}

@Composable
private fun FileBody(id: String) {
    val colors = StashTheme.colors
    val close = LocalTransitionClose.current
    val result = rememberDbQuery<BookmarkWithTags?>(null, id) { getBookmark(id) }
    val b = result.data
    if (b == null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.surface),
        ) {
            if (!result.loading) Problem(text = "This file is gone.", onBack = close)
        }
        return
    }
    val source = b.filePath
    if (source == null) {
        Problem(text = "This item has no file.", onBack = close)
        return
    }
    Viewer(b, source)
}

private fun fileLike(b: BookmarkWithTags) = FileLike(mimeType = b.mimeType, filePath = b.filePath, title = b.title)

@Composable
private fun Viewer(b: BookmarkWithTags, source: String) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val repo = LocalStash.current.repo
    val close = LocalTransitionClose.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val markdown = StashModel.cardKind(b) == StashModel.CardKind.MARKDOWN
    var head by remember { mutableStateOf<FileReader.TextHead?>(null) }
    var error by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var mono by remember { mutableStateOf(FileKinds.prefersMonospace(fileLike(b))) }
    // Read the start state once: the row changes when we mark it read.
    val initialReadAt = remember { b.readAt }
    val initialContent = remember { b.content }

    LaunchedEffect(source, b.id) {
        try {
            val h = FileReader.readTextHead(source, FileReader.VIEWER_MAX_BYTES)
            head = h
            val readAt: Patch<Long?> = if (initialReadAt == null) Patch.Set(System.currentTimeMillis()) else Patch.Keep
            // Rows saved before excerpts existed: fill one in for cards and search.
            val content: Patch<String?> = if (initialContent.isNullOrEmpty() && h.text.isNotEmpty()) {
                Patch.Set(h.text.take(FileReader.EXCERPT_MAX_BYTES))
            } else {
                Patch.Keep
            }
            if (readAt != Patch.Keep || content != Patch.Keep) {
                repo.updateBookmark(b.id, BookmarkPatch(readAt = readAt, content = content))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Stash", "[file open]", e)
            error = true
        }
    }

    val current = head
    val chunks = remember(current, markdown) {
        when {
            current == null -> emptyList()
            markdown -> FileKinds.chunkMarkdown(current.text)
            else -> FileKinds.chunkText(current.text)
        }
    }
    val mime = b.mimeType ?: "text/plain"
    val openElsewhere: () -> Unit = { openFileExternally(context, source, mime, b.title) }

    if (error) {
        Problem(text = "Couldn\u2019t open this file.", onOpen = openElsewhere, onBack = close)
        return
    }
    if (current?.binary == true) {
        Problem(text = "This file isn\u2019t text, so it can\u2019t be shown here.", onOpen = openElsewhere, onBack = close)
        return
    }

    val meta = listOfNotNull(
        FileKinds.fileLabel(fileLike(b)),
        FileKinds.formatBytes(current?.size ?: b.fileSize),
    ).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        if (current != null) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = statusTop + 72.dp, bottom = navBottom + 40.dp),
            ) {
                item(key = "header", contentType = "header") {
                    Column(Modifier.padding(bottom = 16.dp)) {
                        StashText(text = meta, variant = StashTypeVariant.LabelLarge, color = colors.onSurfaceVariant)
                        StashText(
                            text = b.title.ifEmpty { "Untitled" },
                            variant = StashTypeVariant.HeadlineSmallEmphasized,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .semantics { heading() },
                        )
                    }
                }
                items(count = chunks.size, key = { it }, contentType = { if (markdown) "md" else "text" }) { i ->
                    val chunk = chunks[i]
                    if (markdown) {
                        MarkdownView(markdown = chunk, onOpenLink = { url -> openWebLink(context, url) })
                    } else {
                        SelectionContainer {
                            StashText(
                                text = chunk,
                                variant = if (mono) StashTypeVariant.BodySmall else StashTypeVariant.BodyLarge,
                                style = if (mono) TextStyle(fontFamily = StashMonoFontFamily, lineHeight = 19.sp) else TextStyle.Default,
                            )
                        }
                    }
                }
                item(key = "footer", contentType = "footer") {
                    when {
                        current.truncated -> Column(
                            Modifier
                                .padding(top = 24.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(colors.surfaceContainerHigh)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StashText(text = "File truncated", variant = StashTypeVariant.TitleMediumEmphasized)
                            StashText(
                                text = "Showing the first 200 KB of ${FileKinds.formatBytes(current.size)}. Open it in another app to see the rest.",
                                variant = StashTypeVariant.BodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            StashButton(
                                onClick = openElsewhere,
                                label = "Open in another app",
                                icon = IconName.OpenInNew,
                                variant = StashButtonVariant.TONAL,
                            )
                        }
                        current.text.isBlank() -> StashText(
                            text = "This file is empty.",
                            variant = StashTypeVariant.BodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StashLoadingIndicator(size = 48.dp)
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.surface.withAlpha(0.94f))
                .padding(top = statusTop + 8.dp, start = 12.dp, end = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BackPill(label = "Back", onClick = close)
            StashText(
                text = b.title,
                variant = StashTypeVariant.TitleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            StashIconButton(
                icon = IconName.MoreVert,
                accessibilityLabel = "File options",
                variant = StashIconButtonVariant.TONAL,
                onClick = { menu = true },
            )
        }
    }

    if (menu) {
        ActionSheet(
            title = b.title,
            onDismiss = { menu = false },
            actions = buildList {
                add(SheetAction("Open in another app", IconName.OpenInNew, onClick = openElsewhere))
                add(SheetAction("Share", IconName.Share) { shareFile(context, source, mime, b.title) })
                if (current != null) {
                    add(
                        SheetAction("Copy text", IconName.ContentCopy) {
                            copyToClipboard(context, current.text)
                            showSnackbar(if (current.truncated) "Copied the first 200 KB" else "Text copied")
                        },
                    )
                }
                if (!markdown) {
                    add(SheetAction(if (mono) "Use the body font" else "Use monospace", IconName.Code) { mono = !mono })
                }
            },
        )
    }
}

@Composable
private fun Problem(text: String, onOpen: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    val colors = StashTheme.colors
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(top = statusTop + 8.dp, start = 12.dp, end = 12.dp),
    ) {
        if (onBack != null) BackPill(label = "Back", onClick = onBack)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            StashText(text = text, variant = StashTypeVariant.TitleMediumEmphasized, textAlign = TextAlign.Center)
            if (onOpen != null) {
                StashButton(onClick = onOpen, label = "Open in another app", icon = IconName.OpenInNew, variant = StashButtonVariant.TONAL)
            }
        }
    }
}
