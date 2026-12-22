package app.stash.bookmarks.data.files

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.URI
import kotlin.math.min

/**
 * Reads capped UTF-8 heads of local files off the main thread.
 * Port of `src/features/files/read.ts`.
 */
object FileReader {
    /** The viewer shows at most this much of a file; more stays a tap away in another app. */
    const val VIEWER_MAX_BYTES: Int = 200 * 1024

    /** Saved with the bookmark so cards, the item page and search have something to show. */
    const val EXCERPT_MAX_BYTES: Int = 16 * 1024

    data class TextHead(
        val text: String,
        val truncated: Boolean,
        val size: Long,
        val binary: Boolean,
    )

    suspend fun readTextHead(uri: String, maxBytes: Int = VIEWER_MAX_BYTES): TextHead =
        withContext(Dispatchers.IO) {
            val file = resolveFile(uri)
                ?: throw IllegalArgumentException("Unsupported file URI: $uri")
            if (!file.exists() || !file.isFile) {
                throw IllegalStateException("File does not exist: $uri")
            }
            val size = file.length()
            val toRead = min(maxBytes.toLong(), size).toInt().coerceAtLeast(0)
            val bytes = if (toRead == 0) {
                ByteArray(0)
            } else {
                RandomAccessFile(file, "r").use { raf ->
                    val buf = ByteArray(toRead)
                    var offset = 0
                    while (offset < toRead) {
                        val read = raf.read(buf, offset, toRead - offset)
                        if (read < 0) break
                        offset += read
                    }
                    if (offset == toRead) buf else buf.copyOf(offset)
                }
            }
            if (FileKinds.looksBinary(bytes)) {
                TextHead(
                    text = "",
                    truncated = size > bytes.size,
                    size = size,
                    binary = true,
                )
            } else {
                TextHead(
                    text = FileKinds.decodeUtf8(bytes),
                    truncated = size > bytes.size,
                    size = size,
                    binary = false,
                )
            }
        }

    internal fun resolveFile(uri: String): File? {
        if (uri.startsWith("file://")) {
            return try {
                File(URI(uri).path ?: return null)
            } catch (_: Exception) {
                null
            }
        }
        if (uri.startsWith("/")) return File(uri)
        return null
    }
}
