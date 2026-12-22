package app.stash.bookmarks.domain.preview

import app.stash.bookmarks.data.model.Bookmark
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.domain.capture.ShareNormalizer
import app.stash.bookmarks.state.StashLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class PreviewHttpResponse(
    val code: Int,
    val finalUrl: String,
    val contentType: String,
    val body: String,
) {
    val isSuccessful: Boolean get() = code in 200..299
}

@Serializable
private data class YoutubeOEmbed(
    val title: String? = null,
    @SerialName("author_name")
    val authorName: String? = null,
)

class PreviewEngine(
    private val repo: StashRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val httpGet: suspend (url: String, timeoutMs: Long, headers: Map<String, String>) -> PreviewHttpResponse = ::defaultHttpGet,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val queueMutex = Mutex()
    private var running: Deferred<Unit>? = null

    private suspend fun youtubeMeta(url: String, id: String): PageMeta {
        val oembedUrl = "https://www.youtube.com/oembed?format=json&url=${URLEncoder.encode(url, "UTF-8")}"
        val res = httpGet(oembedUrl, 8_000L, emptyMap())
        val parsed = if (res.isSuccessful) {
            runCatching { json.decodeFromString<YoutubeOEmbed>(res.body) }.getOrNull()
        } else {
            null
        }
        return PageMeta(
            title = parsed?.title,
            description = parsed?.authorName?.let { "by $it" },
            image = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
            siteName = "YouTube",
            favicon = "https://www.youtube.com/favicon.ico",
        )
    }

    suspend fun fetchPageMeta(url: String): PageMeta {
        val yt = ParseMeta.youtubeId(url)
        if (yt != null) return youtubeMeta(url, yt)

        val res = httpGet(
            url,
            12_000L,
            mapOf(
                "User-Agent" to UA,
                "Accept" to "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8",
            ),
        )
        if (!res.contentType.contains("html", ignoreCase = true)) {
            val resolved = res.finalUrl.ifEmpty { url }
            val lastSeg = runCatching {
                val path = URI(resolved).rawPath.orEmpty()
                val seg = path.substringAfterLast('/')
                if (seg.isNotEmpty()) URLDecoder.decode(seg, "UTF-8") else null
            }.getOrNull()
            return PageMeta(title = lastSeg ?: ShareNormalizer.hostOf(url))
        }
        return ParseMeta.parseMeta(res.body, res.finalUrl.ifEmpty { url })
    }

    /** Fetch and store metadata for one link bookmark. Never throws. */
    suspend fun refreshPreview(bookmark: Bookmark) {
        val url = bookmark.url ?: return
        try {
            val meta = fetchPageMeta(url)
            val host = ShareNormalizer.hostOf(url)
            // Keep a user-provided title (anything other than the placeholder host) over page title.
            val keepTitle = bookmark.title.isNotEmpty() && bookmark.title != host
            repo.updateBookmark(
                bookmark.id,
                BookmarkPatch(
                    title = if (keepTitle) bookmark.title else (meta.title ?: host),
                    description = Patch.Set(meta.description),
                    imageUrl = Patch.Set(meta.image),
                    siteName = Patch.Set(meta.siteName ?: host),
                    favicon = Patch.Set(meta.favicon ?: googleFavicon(url)),
                    fetchStatus = FetchStatus.DONE,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            StashLog.devWarn(TAG, "failed $url", e)
            repo.updateBookmark(
                bookmark.id,
                BookmarkPatch(
                    favicon = Patch.Set(googleFavicon(url)),
                    fetchStatus = FetchStatus.FAILED,
                ),
            )
        }
    }

    fun enqueuePreviewQueue(retryFailed: Boolean = false) {
        scope.launch {
            processPreviewQueue(retryFailed)
        }
    }

    /** Drains the queue of links whose preview is pending (optionally retrying failures). */
    suspend fun processPreviewQueue(retryFailed: Boolean = false) {
        val job = queueMutex.withLock {
            running ?: scope.async {
                try {
                    while (true) {
                        val batch = repo.bookmarksNeedingPreview(retryFailed)
                        val links = batch.filter { it.type == BookmarkType.LINK && !it.url.isNullOrEmpty() }
                        val linkIds = links.map { it.id }.toHashSet()
                        val nonLinks = batch.filter { it.id !in linkIds }
                        coroutineScope {
                            nonLinks.map { b ->
                                async {
                                    repo.updateBookmark(b.id, BookmarkPatch(fetchStatus = FetchStatus.DONE))
                                }
                            }.awaitAll()
                        }
                        if (links.isEmpty()) break
                        coroutineScope {
                            links.map { b -> async { refreshPreview(b) } }.awaitAll()
                        }
                        if (retryFailed) break
                    }
                } finally {
                    queueMutex.withLock {
                        running = null
                    }
                }
            }.also { running = it }
        }
        job.await()
    }

    companion object {
        private const val TAG = "PreviewEngine"
        private const val UA =
            "Mozilla/5.0 (Linux; Android 16; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0 Mobile Safari/537.36"

        private val client by lazy {
            OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        fun googleFavicon(url: String): String =
            "https://www.google.com/s2/favicons?domain=${URLEncoder.encode(ShareNormalizer.hostOf(url), "UTF-8")}&sz=128"

        private suspend fun defaultHttpGet(
            url: String,
            timeoutMs: Long,
            headers: Map<String, String>,
        ): PreviewHttpResponse = withContext(Dispatchers.IO) {
            val timedClient = client.newBuilder()
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()
            val req = Request.Builder().url(url).get().apply {
                for ((k, v) in headers) header(k, v)
            }.build()
            timedClient.newCall(req).execute().use { res ->
                PreviewHttpResponse(
                    code = res.code,
                    finalUrl = res.request.url.toString(),
                    contentType = res.header("Content-Type").orEmpty(),
                    body = res.body?.string().orEmpty(),
                )
            }
        }
    }
}
