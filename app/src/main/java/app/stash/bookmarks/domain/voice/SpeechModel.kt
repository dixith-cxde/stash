package app.stash.bookmarks.domain.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * The on-device speech model (Moonshine base, English, int8): downloaded once on first use,
 * checked against a pinned SHA-256, unpacked into no-backup storage (~135 MB), then used offline.
 * Base, not tiny: on real phone recordings tiny got short phrases wrong ("What is" → "Waters").
 */
class SpeechModel(context: Context) {
    sealed interface State {
        data object Missing : State
        data class Downloading(val progress: Float) : State
        data object Ready : State
        data class Failed(val message: String) : State
    }

    val dir: File = File(context.noBackupFilesDir, "models/$NAME")

    init {
        // The earlier, less accurate model.
        File(context.noBackupFilesDir, "models/moonshine-tiny-en").deleteRecursively()
    }
    private val cacheDir: File = context.cacheDir

    private val _state = MutableStateFlow<State>(if (isReady()) State.Ready else State.Missing)
    val state: StateFlow<State> = _state

    val encoder: File get() = File(dir, "encoder_model.ort")
    val decoder: File get() = File(dir, "decoder_model_merged.ort")
    val tokens: File get() = File(dir, "tokens.txt")

    fun isReady(): Boolean = listOf(encoder, decoder, tokens).all { it.length() > 0 }

    /** Downloads and unpacks the model. Safe to call again; returns at once when it's there. */
    suspend fun download() {
        if (isReady()) {
            _state.value = State.Ready
            return
        }
        if (_state.value is State.Downloading) return
        _state.value = State.Downloading(0f)
        try {
            withContext(Dispatchers.IO) { fetchAndUnpack() }
            _state.value = if (isReady()) State.Ready else State.Failed("The model files are incomplete.")
        } catch (e: kotlinx.coroutines.CancellationException) {
            _state.value = State.Missing
            throw e
        } catch (e: java.io.IOException) {
            _state.value = State.Failed(
                if (e is java.net.UnknownHostException || e is java.net.ConnectException) {
                    "No internet connection."
                } else {
                    e.message ?: "Download failed."
                },
            )
        } catch (e: Exception) {
            _state.value = State.Failed(e.message ?: "Download failed.")
        }
    }

    fun delete() {
        dir.deleteRecursively()
        _state.value = State.Missing
    }

    private suspend fun fetchAndUnpack() {
        val archive = File(cacheDir, "$NAME.tar.bz2.part")
        val client = OkHttpClient.Builder().followRedirects(true).build()
        val response = client.newCall(Request.Builder().url(URL).build()).execute()
        response.use { res ->
            check(res.isSuccessful) { "Download failed (HTTP ${res.code})." }
            val body = checkNotNull(res.body) { "Empty download." }
            val total = body.contentLength().takeIf { it > 0 } ?: APPROX_BYTES
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var lastReport = 0L
            body.byteStream().use { input ->
                archive.outputStream().buffered().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (done - lastReport > 256 * 1024) {
                            lastReport = done
                            _state.value = State.Downloading((done.toFloat() / total).coerceIn(0f, 0.99f))
                        }
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (sha != SHA256) {
                archive.delete()
                error("The download didn't match the expected file.")
            }
        }
        val tmp = File(dir.parentFile, "$NAME.tmp").apply { deleteRecursively(); mkdirs() }
        TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
            while (true) {
                val entry = tar.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                if (entry.isDirectory || name !in FILES) continue
                File(tmp, name).outputStream().use { tar.copyTo(it) }
            }
        }
        archive.delete()
        dir.deleteRecursively()
        check(tmp.renameTo(dir)) { "Couldn't move the model into place." }
    }

    companion object {
        const val NAME = "moonshine-base-en"
        private const val URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/" +
                "sherpa-onnx-moonshine-base-en-quantized-2026-02-27.tar.bz2"
        private const val SHA256 = "43232c1d13013d37317163baec3135bd771a186a4356f28c889bab453bb0e891"
        private const val APPROX_BYTES = 111_266_225L
        private val FILES = setOf("encoder_model.ort", "decoder_model_merged.ort", "tokens.txt")

        /** Shown before the download, so people know what they're agreeing to. */
        const val SIZE_LABEL = "110 MB"
    }
}
