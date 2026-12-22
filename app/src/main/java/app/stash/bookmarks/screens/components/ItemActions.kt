package app.stash.bookmarks.screens.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import app.stash.bookmarks.data.files.FileStorage
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.nav.StashNavigator
import app.stash.bookmarks.native.FileOpener
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.showSnackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Route for a bookmark: notes open the note reader, everything else the item page.
 * Port of `itemHref` in `src/features/collections/ItemViews.tsx`.
 */
fun itemRoute(b: BookmarkWithTags): Route =
    if (StashModel.cardKind(b) == StashModel.CardKind.NOTE) Route.Note(b.id) else Route.Item(b.id)

/** Copies [value] to the clipboard (port of `Clipboard.setStringAsync`). */
fun copyToClipboard(context: Context, value: String, label: String = "Stash") {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, value))
}

/** The system share sheet with plain text (port of RN `Share.share({ message, title })`). */
fun shareText(context: Context, message: String, title: String? = null) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, message)
    if (!title.isNullOrEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, title)
    val chooser = Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        // No share targets: nothing to do.
    }
}

/**
 * The share sheet with the file itself (port of `shareFile` in `src/lib/nav.ts`). Only files in
 * Stash's own storage are shared.
 */
fun shareFile(context: Context, filePath: String?, mimeType: String?, title: String) {
    if (filePath == null) return
    if (!FileStorage(context).isOwnFile(filePath)) return
    val path = Uri.parse(filePath).path ?: return
    val file = File(path)
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(mimeType?.takeIf { it.isNotBlank() } ?: "*/*")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val chooser = Intent.createChooser(send, title)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        // No share targets.
    }
}

/**
 * Opens a saved file in the phone's default app for its type. When no app can open the type,
 * says so and offers the share sheet instead. Port of `openFileExternally` in `src/lib/nav.ts`.
 */
fun openFileExternally(context: Context, filePath: String?, mimeType: String?, title: String) {
    if (filePath == null) return
    if (FileOpener.openFile(context, filePath, mimeType)) return
    showSnackbar(
        "No app on this phone opens this file",
        StashSnackAction("Share") { shareFile(context, filePath, mimeType, title) },
    )
}

/** Opens a web link in the browser (RN opened a Custom Tab; androidx.browser is not a dependency). */
fun openWebLink(context: Context, url: String) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(view)
    } catch (_: ActivityNotFoundException) {
        showSnackbar("No app on this phone opens this link")
    }
}

/**
 * Opens an item's content: articles saved from Feeds in the reader, other links in the browser,
 * PDFs in the reader, images in the image viewer, Markdown / text files in the file viewer, other
 * files in the phone's default app for their type. Port of `openItem` in `src/lib/nav.ts`.
 */
suspend fun openItem(
    context: Context,
    nav: StashNavigator,
    repo: StashRepository,
    item: BookmarkWithTags,
) {
    val markRead: suspend () -> Unit = {
        if (item.readAt == null) {
            repo.updateBookmark(item.id, BookmarkPatch(readAt = Patch.Set(System.currentTimeMillis())))
        }
    }
    if (item.type == BookmarkType.PDF && item.filePath != null) {
        // The reader marks it read and remembers the page itself.
        nav.push(Route.Pdf(item.id))
        return
    }
    if (item.type == BookmarkType.IMAGE && (item.filePath != null || item.thumbPath != null || item.imageUrl != null)) {
        nav.push(Route.Image(item.id))
        return
    }
    if (StashModel.cardKind(item) == StashModel.CardKind.VOICE) {
        // Voice notes play on their item page, beside the transcript.
        nav.push(Route.Item(item.id))
        return
    }
    if (item.filePath != null && StashModel.isTextFileKind(StashModel.cardKind(item))) {
        nav.push(Route.File(item.id))
        return
    }
    val url = item.url
    if (item.type == BookmarkType.LINK && url != null) {
        // Saved from Feeds: open it in the reader, like in the Feeds tab.
        val feedItemId = repo.feedItemIdForBookmark(item.id, url)
        if (feedItemId != null) {
            nav.push(Route.Article(feedItemId))
            markRead()
            return
        }
        withContext(Dispatchers.Main) { openWebLink(context, url) }
    } else if (item.filePath != null) {
        withContext(Dispatchers.Main) { openFileExternally(context, item.filePath, item.mimeType, item.title) }
    }
    markRead()
}

/** `openItem` bound to the current context, navigator and repository. */
@Composable
fun rememberOpenItem(): (BookmarkWithTags) -> Unit {
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    return remember<(BookmarkWithTags) -> Unit>(context, nav, repo, scope) {
        { item -> scope.launch { openItem(context, nav, repo, item) } }
    }
}
