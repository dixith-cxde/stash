package app.stash.bookmarks.native

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class PdfRenderException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

data class PdfRenderResult(
    val uri: String,
    val width: Int,
    val height: Int,
    val pageCount: Int,
)

object PdfPageRenderer {
    /**
     * Renders one PDF page to a JPEG using the platform PdfRenderer.
     * `source` is a file:// or content:// URI (or raw path), `output` a file:// URI (or raw path).
     */
    suspend fun renderPage(
        context: Context,
        source: String,
        output: String,
        width: Int,
        page: Int,
    ): PdfRenderResult = withContext(Dispatchers.IO) {
        val descriptor = openDescriptor(context, source)
        descriptor.use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (page !in 0 until renderer.pageCount) {
                    throw PdfRenderException("Page $page out of range (0..${renderer.pageCount - 1})")
                }
                renderer.openPage(page).use { pdfPage ->
                    val targetWidth = width.coerceAtLeast(1)
                    val height = (targetWidth.toFloat() * pdfPage.height / pdfPage.width).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888)
                    try {
                        bitmap.eraseColor(Color.WHITE)
                        pdfPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val outFile = File(Uri.parse(output).path ?: output)
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                        PdfRenderResult(
                            uri = Uri.fromFile(outFile).toString(),
                            width = targetWidth,
                            height = height,
                            pageCount = renderer.pageCount,
                        )
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
    }

    suspend fun getPageCount(context: Context, source: String): Int = withContext(Dispatchers.IO) {
        openDescriptor(context, source).use { fd ->
            PdfRenderer(fd).use { renderer -> renderer.pageCount }
        }
    }

    private fun openDescriptor(context: Context, source: String): ParcelFileDescriptor {
        val uri = Uri.parse(source)
        return try {
            if (uri.scheme == "content") {
                context.contentResolver.openFileDescriptor(uri, "r")
            } else {
                ParcelFileDescriptor.open(File(uri.path ?: source), ParcelFileDescriptor.MODE_READ_ONLY)
            }
        } catch (e: Exception) {
            throw PdfRenderException("Cannot open $source", e)
        } ?: throw PdfRenderException("Cannot open $source")
    }
}
