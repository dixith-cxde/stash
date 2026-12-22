package app.stash.bookmarks.nav

import androidx.compose.runtime.Composable
import app.stash.bookmarks.screens.article.ArticleScreen
import app.stash.bookmarks.screens.capture.CaptureScreen
import app.stash.bookmarks.screens.collection.CollectionNewScreen
import app.stash.bookmarks.screens.collection.CollectionScreen
import app.stash.bookmarks.screens.file.FileScreen
import app.stash.bookmarks.screens.find.FindScreen
import app.stash.bookmarks.screens.folder.FolderNewScreen
import app.stash.bookmarks.screens.folder.FolderScreen
import app.stash.bookmarks.screens.highlight.HighlightScreen
import app.stash.bookmarks.screens.image.ImageScreen
import app.stash.bookmarks.screens.item.ItemScreen
import app.stash.bookmarks.screens.links.LinksCheckScreen
import app.stash.bookmarks.screens.note.NoteEditScreen
import app.stash.bookmarks.screens.note.NoteScreen
import app.stash.bookmarks.screens.pdf.PdfScreen
import app.stash.bookmarks.screens.settings.SettingsScreen
import app.stash.bookmarks.screens.settings.SettingsSectionScreen
import app.stash.bookmarks.screens.voice.VoiceRecordScreen
import app.stash.bookmarks.screens.welcome.WelcomeScreen

/**
 * Draws the page for one stack entry. Every page has the same shape:
 * `(route, originId, onDismiss)`; it wraps itself in TransitionScreen and passes [onDismiss] to it,
 * so TransitionScreen pops the page after its exit animation.
 */
@Composable
fun RouteContent(entry: StackEntry, onDismiss: () -> Unit) {
    val o = entry.originId
    when (val r = entry.route) {
        is Route.Capture -> CaptureScreen(r, o, onDismiss)
        is Route.Item -> ItemScreen(r, o, onDismiss)
        is Route.VoiceRecord -> VoiceRecordScreen(r, o, onDismiss)
        is Route.Note -> NoteScreen(r, o, onDismiss)
        is Route.NoteEdit -> NoteEditScreen(r, o, onDismiss)
        is Route.Highlight -> HighlightScreen(r, o, onDismiss)
        is Route.Find -> FindScreen(r, o, onDismiss)
        is Route.Article -> ArticleScreen(r, o, onDismiss)
        is Route.Pdf -> PdfScreen(r, o, onDismiss)
        is Route.File -> FileScreen(r, o, onDismiss)
        is Route.Image -> ImageScreen(r, o, onDismiss)
        Route.Welcome -> WelcomeScreen(r as Route.Welcome, o, onDismiss)
        Route.LinksCheck -> LinksCheckScreen(r as Route.LinksCheck, o, onDismiss)
        is Route.Collection -> CollectionScreen(r, o, onDismiss)
        is Route.CollectionNew -> CollectionNewScreen(r, o, onDismiss)
        is Route.Folder -> FolderScreen(r, o, onDismiss)
        is Route.FolderNew -> FolderNewScreen(r, o, onDismiss)
        Route.Settings -> SettingsScreen(r as Route.Settings, o, onDismiss)
        is Route.SettingsSection -> SettingsSectionScreen(r, o, onDismiss)
    }
}
