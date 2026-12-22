package app.stash.bookmarks.native

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Own subclass so the manifest entry never clashes with another library's FileProvider. */
class UpdateFileProvider : FileProvider()

object FileOpener {
    /**
     * Opens a saved file (file:// URI under files/) in the app the user picked as default for
     * its type. Returns false when no installed app can open the type or the file is missing.
     */
    fun openFile(context: Context, uri: String, mimeType: String? = null): Boolean {
        val path = Uri.parse(uri).path ?: return false
        val file = File(path)
        if (!file.exists()) return false
        val content = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val type = mimeType?.takeIf { it.isNotBlank() } ?: context.contentResolver.getType(content) ?: "*/*"
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(content, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(view)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
