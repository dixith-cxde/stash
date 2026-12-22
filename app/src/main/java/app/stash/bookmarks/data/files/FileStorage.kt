package app.stash.bookmarks.data.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI

/**
 * Local file storage layout (`files/` and `thumbs/` under app filesDir), security path guard,
 * file import, size lookup, PDF page-0 thumbnailing, and text excerpting.
 * Port of `src/features/files/storage.ts` + `src/features/pdf/render.ts#clearPdfCache`.
 */
class FileStorage(
    private val documentRoot: File,
    private val cacheRoot: File,
    private val contentResolverOpener: ((String) -> java.io.InputStream?)? = null,
    private val pdfThumbRenderer: (suspend (sourceUri: String, outputFile: File) -> PdfThumbResult?)? = null,
) {
    constructor(context: Context) : this(
        documentRoot = context.filesDir,
        cacheRoot = context.cacheDir,
        contentResolverOpener = { uri ->
            context.contentResolver.openInputStream(Uri.parse(uri))
        },
        pdfThumbRenderer = { sourceUri, outputFile ->
            renderAndroidPdfThumb(context, sourceUri, outputFile)
        },
    )

    data class ImportedFile(
        val uri: String,
        val size: Long?,
    )

    data class PdfThumbResult(
        val uri: String,
        val width: Int,
        val height: Int,
        val pageCount: Int,
    )

    fun filesDir(): File {
        val dir = File(documentRoot, "files")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun thumbsDir(): File {
        val dir = File(documentRoot, "thumbs")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * True for a `file://` URI inside Stash's own `files/` or `thumbs/` folders. Paths come from
     * the database, which a backup import can fill; deleting or sharing must never reach anything
     * else in app storage (the SQLite database, settings).
     */
    fun isOwnFile(uri: String?): Boolean {
        if (uri == null || !uri.startsWith("file://")) return false
        val path = try {
            URI(uri).path ?: return false
        } catch (_: Exception) {
            return false
        }
        val segments = path.split('/')
        if (segments.any { it == ".." || it == "." }) return false
        val filesRoot = filesDir().canonicalPath.trimEnd('/') + "/"
        val thumbsRoot = thumbsDir().canonicalPath.trimEnd('/') + "/"
        val targetCanonical = try {
            File(path).canonicalPath
        } catch (_: Exception) {
            return false
        }
        return targetCanonical.startsWith(filesRoot) || targetCanonical.startsWith(thumbsRoot)
    }

    private fun extensionFor(name: String?, mime: String?): String {
        val fromName = name?.let { EXT_SUFFIX_RE.find(it)?.groupValues?.get(1) }
        if (!fromName.isNullOrEmpty()) return fromName.lowercase()
        return FileKinds.extForMime(mime) ?: "bin"
    }

    /**
     * Copies a shared/picked file into app storage. Must run right away: read grants on
     * `content://` URIs from other apps are temporary.
     */
    fun importFile(
        source: String,
        id: String,
        name: String? = null,
        mime: String? = null,
    ): ImportedFile {
        val dest = File(filesDir(), "$id.${extensionFor(name, mime)}")
        val inputStream = when {
            source.startsWith("content://") -> {
                contentResolverOpener?.invoke(source)
                    ?: throw IllegalStateException("ContentResolver not available for $source")
            }
            source.startsWith("file://") -> {
                val srcPath = URI(source).path
                    ?: throw IllegalArgumentException("Invalid file URI: $source")
                FileInputStream(File(srcPath))
            }
            else -> FileInputStream(File(source))
        }
        inputStream.use { input ->
            FileOutputStream(dest).use { output ->
                input.copyTo(output)
            }
        }
        val uri = toFileUri(dest)
        return ImportedFile(uri = uri, size = fileSizeOf(uri))
    }

    /** Bytes on disk, or null if missing or 0 bytes. */
    fun fileSizeOf(uri: String?): Long? {
        if (uri == null || !uri.startsWith("file://")) return null
        return try {
            val path = URI(uri).path ?: return null
            val f = File(path)
            if (f.exists() && f.isFile && f.length() > 0L) f.length() else null
        } catch (_: Exception) {
            null
        }
    }

    /** First-page thumbnail for a PDF; null when the native renderer is unavailable or fails. */
    suspend fun makePdfThumbnail(fileUri: String, id: String): PdfThumbResult? {
        val renderer = pdfThumbRenderer ?: return null
        return try {
            val out = File(thumbsDir(), "$id.jpg")
            renderer(fileUri, out)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * The start of a saved text file (16 KB) for the bookmark's `content`: cards, the item page
     * preview and search use it. Null for binary or unreadable files.
     */
    suspend fun readTextExcerpt(fileUri: String): String? {
        return try {
            val head = FileReader.readTextHead(fileUri, FileReader.EXCERPT_MAX_BYTES)
            if (head.binary) null else head.text
        } catch (_: Exception) {
            null
        }
    }

    fun deleteLocalFiles(vararg uris: String?) {
        for (uri in uris) {
            if (!isOwnFile(uri)) continue
            try {
                val path = URI(uri!!).path ?: continue
                val f = File(path)
                if (f.exists()) f.delete()
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    fun clearPdfCache(id: String) {
        try {
            val dir = File(File(cacheRoot, "pdf"), id)
            if (dir.exists()) dir.deleteRecursively()
        } catch (_: Exception) {
            // ignore
        }
    }

    companion object {
        private val EXT_SUFFIX_RE = Regex("""\.([a-z0-9]{1,8})$""", RegexOption.IGNORE_CASE)
        private const val THUMB_WIDTH_PX = 480
        private const val JPEG_QUALITY = 85

        fun toFileUri(file: File): String = "file://${file.toURI().rawPath}"

        private suspend fun renderAndroidPdfThumb(
            context: Context,
            sourceUri: String,
            outputFile: File,
        ): PdfThumbResult? = withContext(Dispatchers.IO) {
            val parsed = Uri.parse(sourceUri)
            val descriptor = if (parsed.scheme == "content") {
                context.contentResolver.openFileDescriptor(parsed, "r")
            } else {
                val path = parsed.path ?: sourceUri
                ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
            } ?: return@withContext null

            descriptor.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    if (renderer.pageCount <= 0) return@withContext null
                    renderer.openPage(0).use { page ->
                        val height = (THUMB_WIDTH_PX.toFloat() * page.height / page.width)
                            .toInt()
                            .coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(THUMB_WIDTH_PX, height, Bitmap.Config.ARGB_8888)
                        try {
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            outputFile.parentFile?.mkdirs()
                            FileOutputStream(outputFile).use { out ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                            }
                        } finally {
                            bitmap.recycle()
                        }
                        PdfThumbResult(
                            uri = toFileUri(outputFile),
                            width = THUMB_WIDTH_PX,
                            height = height,
                            pageCount = renderer.pageCount,
                        )
                    }
                }
            }
        }
    }
}
