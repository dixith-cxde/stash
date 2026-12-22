package app.stash.bookmarks.domain.voice

import android.content.Context
import android.net.Uri
import android.util.Log
import app.stash.bookmarks.data.files.FileStorage
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.data.model.NewBookmarkInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.repo.StashRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Voice notes: saved as `file` bookmarks with an `audio/wav` file, the transcript in `content`
 * (so search finds it) and its progress in `fetch_status`: idle (no model yet), pending, done,
 * failed. Transcription runs one note at a time in the background, as soon as the model is here.
 */
class VoiceNotes(
    context: Context,
    private val repo: StashRepository,
    private val files: FileStorage,
) {
    val model = SpeechModel(context)
    private val transcriber = Transcriber(model)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Channel<String>(Channel.UNLIMITED)
    private val queued = mutableSetOf<String>()

    private val _working = MutableStateFlow<String?>(null)

    /** Id of the note being transcribed right now, if any. */
    val working: StateFlow<String?> = _working

    init {
        scope.launch {
            for (id in queue) {
                _working.value = id
                runCatching { transcribe(id) }.onFailure { e ->
                    Log.w(TAG, "transcribe $id failed", e)
                    runCatching { repo.updateBookmark(id, BookmarkPatch(fetchStatus = FetchStatus.FAILED)) }
                }
                synchronized(queued) { queued.remove(id) }
                _working.value = null
            }
        }
        scope.launch {
            cleanOrphans()
            resumePending()
        }
    }

    /**
     * Recordings with no bookmark: the app was killed mid-recording. Only files older than a
     * minute, so one being recorded right now is left alone.
     */
    private suspend fun cleanOrphans() {
        val dir = files.filesDir()
        val candidates = dir.listFiles { f -> f.name.startsWith("voice-") && f.name.endsWith(".wav") }
            ?.filter { System.currentTimeMillis() - it.lastModified() > 60_000 }
            .orEmpty()
        if (candidates.isEmpty()) return
        val known = repo.voiceNoteFilePaths().mapNotNull { Uri.parse(it).path }.toSet()
        for (f in candidates) if (f.absolutePath !in known) f.delete()
    }

    /** A new, empty file to record into (inside the app's files, where it will stay). */
    fun newRecordingFile(): File = File(files.filesDir(), "voice-${UUID.randomUUID()}.wav")

    /** Saves a finished recording and queues its transcript. Returns the bookmark id. */
    suspend fun save(file: File, durationMs: Long, title: String, folderId: String? = null, dirId: String? = null): String {
        runCatching { Wav.normalize(file) }
        val ready = model.isReady()
        val id = repo.createBookmark(
            NewBookmarkInput(
                type = BookmarkType.FILE,
                title = title.trim(),
                filePath = FileStorage.toFileUri(file),
                mimeType = MIME,
                fileSize = file.length(),
                durationSec = ((durationMs + 500) / 1000).toInt(),
                folderId = folderId,
                dirId = dirId,
                fetchStatus = if (ready) FetchStatus.PENDING else FetchStatus.IDLE,
            ),
        )
        if (ready) enqueue(id)
        return id
    }

    /** Fetches the model if needed, then transcribes every note still waiting. */
    fun downloadModel() {
        scope.launch {
            model.download()
            if (model.isReady()) resumePending()
        }
    }

    /**
     * Transcribe (again) one note, e.g. after a failure or a better model. Without the model the
     * note goes back to waiting (idle), which shows the download prompt; it runs once it's here.
     */
    fun retranscribe(id: String) {
        scope.launch {
            if (!model.isReady()) {
                repo.updateBookmark(id, BookmarkPatch(fetchStatus = FetchStatus.IDLE))
                return@launch
            }
            repo.updateBookmark(id, BookmarkPatch(fetchStatus = FetchStatus.PENDING))
            enqueue(id)
        }
    }

    private suspend fun resumePending() {
        if (!model.isReady()) return
        for (id in repo.voiceNotesWithoutTranscript()) enqueue(id)
    }

    private fun enqueue(id: String) {
        val fresh = synchronized(queued) { queued.add(id) }
        if (fresh) queue.trySend(id)
    }

    private suspend fun transcribe(id: String) {
        val b = repo.getBookmark(id)?.bookmark ?: return
        val path = b.filePath?.let { Uri.parse(it).path } ?: return
        val file = File(path)
        if (!file.exists()) {
            repo.updateBookmark(id, BookmarkPatch(fetchStatus = FetchStatus.FAILED))
            return
        }
        if (b.fetchStatus != FetchStatus.PENDING) {
            repo.updateBookmark(id, BookmarkPatch(fetchStatus = FetchStatus.PENDING))
        }
        val (samples, rate) = Wav.read(file)
        val started = System.currentTimeMillis()
        val text = transcriber.transcribe(samples, rate)
        Log.i(TAG, "transcribed ${samples.size / rate}s in ${System.currentTimeMillis() - started}ms")
        val words = text.split(' ').count { it.isNotBlank() }
        repo.updateBookmark(
            id,
            BookmarkPatch(
                // An untitled note takes its first words as a title; a title that came from the
                // old transcript follows the new one.
                title = if (text.isNotEmpty() && (b.title.isBlank() || b.title == titleFrom(b.content.orEmpty()))) {
                    titleFrom(text)
                } else {
                    null
                },
                content = Patch.Set(text),
                wordCount = Patch.Set(words),
                fetchStatus = FetchStatus.DONE,
            ),
        )
    }

    companion object {
        const val MIME = "audio/wav"
        private const val TAG = "StashVoice"

        internal fun titleFrom(text: String): String {
            val words = text.split(' ').filter { it.isNotBlank() }
            val head = words.take(7).joinToString(" ").trimEnd('.', ',', '?', '!', ';', ':')
            return if (words.size > 7) "$head…" else head
        }
    }
}
