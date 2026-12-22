package app.stash.bookmarks.domain

import android.content.Context
import app.stash.bookmarks.data.StashDataGraph
import app.stash.bookmarks.domain.capture.SaveEngine
import app.stash.bookmarks.domain.feeds.FeedSyncEngine
import app.stash.bookmarks.domain.preview.PreviewEngine
import app.stash.bookmarks.domain.voice.VoiceNotes

/**
 * Process-wide singleton holder for Stash's domain engines (preview queue, capture save, feed sync).
 * Sharing one instance per process preserves single-flight queue/refresh/article-load coalescing
 * across UI screens and background workers.
 */
class StashDomainGraph private constructor(context: Context) {
    private val data = StashDataGraph.get(context)

    val previewEngine: PreviewEngine = PreviewEngine(repo = data.repository)
    val saveEngine: SaveEngine = SaveEngine(
        repo = data.repository,
        fileStorage = data.fileStorage,
        previewEngine = previewEngine,
    )
    val feedSyncEngine: FeedSyncEngine = FeedSyncEngine(
        repo = data.repository,
        previewEngine = previewEngine,
    )
    val voiceNotes: VoiceNotes = VoiceNotes(
        context = context,
        repo = data.repository,
        files = data.fileStorage,
    )

    companion object {
        @Volatile
        private var instance: StashDomainGraph? = null

        fun get(context: Context): StashDomainGraph = instance ?: synchronized(this) {
            instance ?: StashDomainGraph(context.applicationContext).also { instance = it }
        }
    }
}
