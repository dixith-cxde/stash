package app.stash.bookmarks.domain.feeds

import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.Feed
import app.stash.bookmarks.data.model.FeedItem
import app.stash.bookmarks.data.model.FeedItemWithFeed
import app.stash.bookmarks.data.model.FeedPatch
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.data.model.NewBookmarkInput
import app.stash.bookmarks.data.model.NewFeedInput
import app.stash.bookmarks.data.model.NewFeedItemInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.domain.preview.PreviewEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

class FeedError(message: String) : Exception(message)

data class FeedHttpResponse(
    val code: Int,
    val finalUrl: String,
    val etag: String?,
    val lastModified: String?,
    val contentType: String,
    val body: String,
) {
    val isSuccessful: Boolean get() = code in 200..299
}

data class AddFeedResult(val id: String, val existed: Boolean)

data class SaveFeedItemResult(val bookmarkId: String, val existed: Boolean)

data class FeedArticleLoadTarget(
    val id: String,
    val url: String?,
    val title: String,
    val article: String?,
    val content: String?,
)

class FeedSyncEngine(
    private val repo: StashRepository,
    private val previewEngine: PreviewEngine,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val httpGet: suspend (url: String, headers: Map<String, String>) -> FeedHttpResponse = ::defaultHttpGet,
) {
    private val refreshMutex = Mutex()
    private var inFlight: Deferred<Int>? = null

    private val articleMutex = Mutex()
    private val articleLoads = HashMap<String, Deferred<Unit>>()

    private suspend fun get(url: String, extra: Map<String, String> = emptyMap()): FeedHttpResponse {
        return try {
            httpGet(url, HEADERS + extra)
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            throw FeedError("The site took too long to answer.")
        } catch (e: java.io.InterruptedIOException) {
            throw FeedError("The site took too long to answer.")
        } catch (_: Throwable) {
            throw FeedError("Couldn't reach the site.")
        }
    }

    private fun normalizeUrl(input: String): String {
        val t = input.trim()
        if (t.isEmpty()) throw FeedError("Enter a site or feed address.")
        val withScheme = if (SCHEME_RE.containsMatchIn(t)) t else "https://$t"
        return try {
            val u = URI(withScheme)
            val scheme = u.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") throw FeedError("That doesn't look like a web address.")
            if (u.host.isNullOrBlank()) throw FeedError("That doesn't look like a web address.")
            u.toString()
        } catch (e: FeedError) {
            throw e
        } catch (_: Exception) {
            throw FeedError("That doesn't look like a web address.")
        }
    }

    private data class ResolvedFeed(
        val url: String,
        val parsed: ParsedFeed,
        val etag: String?,
        val lastModified: String?,
    )

    private suspend fun resolveFeed(input: String): ResolvedFeed {
        val url = normalizeUrl(input)
        val res = get(url)
        if (!res.isSuccessful) throw FeedError("The site answered with an error (${res.code}).")
        val finalUrl = res.finalUrl.ifEmpty { url }
        if (looksLikeFeed(res.body)) {
            return ResolvedFeed(
                url = finalUrl,
                parsed = parseFeed(res.body, finalUrl),
                etag = res.etag,
                lastModified = res.lastModified,
            )
        }
        val found = discoverFeeds(res.body, finalUrl)
        for (candidate in found.take(3)) {
            val r = get(candidate)
            if (!r.isSuccessful) continue
            if (!looksLikeFeed(r.body)) continue
            val u = r.finalUrl.ifEmpty { candidate }
            return ResolvedFeed(
                url = u,
                parsed = parseFeed(r.body, u),
                etag = r.etag,
                lastModified = r.lastModified,
            )
        }
        throw FeedError("Couldn't find a feed on that page.")
    }

    private fun toRows(parsed: ParsedFeed): List<NewFeedItemInput> = parsed.items.map { i ->
        val full = i.bodyHtml?.let { feedHtmlToMarkdown(it, i.base) }
        NewFeedItemInput(
            guid = i.guid,
            url = i.url,
            title = i.title.ifEmpty { "Untitled" },
            summary = cleanTeaser(i.summary),
            content = cleanTeaser(i.content),
            author = i.author,
            imageUrl = i.imageUrl,
            publishedAt = i.publishedAt,
            article = full?.let { dropTitleHeading(it.markdown, i.title) },
            articleChars = full?.chars,
        )
    }

    /** Subscribe to a site or feed URL (autodiscovers the feed on a web page). Returns the feed id. */
    suspend fun addFeed(input: String): AddFeedResult {
        val (url, parsed, etag, lastModified) = resolveFeed(input)
        val existing = repo.findFeedByUrl(url)
        if (existing != null) return AddFeedResult(id = existing.id, existed = true)
        val fallbackTitle = runCatching { URI(url).host?.removePrefix("www.") }.getOrNull().orEmpty()
        val id = repo.createFeed(
            NewFeedInput(
                url = url,
                title = parsed.title.ifEmpty { fallbackTitle },
                siteUrl = parsed.siteUrl,
                description = parsed.description,
                iconUrl = parsed.iconUrl,
                etag = etag,
                lastModified = lastModified,
                lastFetchedAt = System.currentTimeMillis(),
            ),
        )
        repo.upsertFeedItems(id, toRows(parsed))
        return AddFeedResult(id = id, existed = false)
    }

    /** Fetches one feed (conditionally). Returns the number of new articles. */
    suspend fun refreshFeed(feed: Feed): Int {
        return try {
            val cond = HashMap<String, String>()
            feed.etag?.let { cond["If-None-Match"] = it }
            feed.lastModified?.let { cond["If-Modified-Since"] = it }
            val res = get(feed.url, cond)
            if (res.code == 304) {
                repo.updateFeed(
                    feed.id,
                    FeedPatch(
                        lastFetchedAt = Patch.Set(System.currentTimeMillis()),
                        lastError = Patch.Set(null),
                    ),
                )
                return 0
            }
            if (!res.isSuccessful) throw FeedError("HTTP ${res.code}")
            val parsed = parseFeed(res.body, feed.url)
            val added = repo.upsertFeedItems(feed.id, toRows(parsed))
            repo.updateFeed(
                feed.id,
                FeedPatch(
                    etag = Patch.Set(res.etag),
                    lastModified = Patch.Set(res.lastModified),
                    lastFetchedAt = Patch.Set(System.currentTimeMillis()),
                    lastError = Patch.Set(null),
                    iconUrl = if (parsed.iconUrl != null && feed.iconUrl == null) {
                        Patch.Set(parsed.iconUrl)
                    } else {
                        Patch.Keep
                    },
                ),
            )
            added
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            repo.updateFeed(
                feed.id,
                FeedPatch(
                    lastFetchedAt = Patch.Set(System.currentTimeMillis()),
                    lastError = Patch.Set(e.message ?: "Refresh failed"),
                ),
            )
            0
        }
    }

    /**
     * Refreshes feeds older than `olderThan` (default REFRESH_INTERVAL; all of them when `force`),
     * except the ids in `skip`. One run at a time.
     */
    suspend fun refreshFeeds(
        force: Boolean = false,
        olderThan: Long = REFRESH_INTERVAL,
        skip: Collection<String> = emptyList(),
    ): Int {
        val job = refreshMutex.withLock {
            inFlight ?: scope.async {
                try {
                    val now = System.currentTimeMillis()
                    val skipSet = if (skip is Set<String>) skip else skip.toHashSet()
                    val due = repo.listFeeds()
                        .map { it.feed }
                        .filter { f ->
                            f.id !in skipSet &&
                                (force || f.lastFetchedAt == null || now - f.lastFetchedAt > olderThan)
                        }
                    var added = 0
                    for (chunk in due.chunked(CONCURRENCY)) {
                        val counts = coroutineScope {
                            chunk.map { f -> async { refreshFeed(f) } }.awaitAll()
                        }
                        added += counts.sum()
                    }
                    added
                } finally {
                    refreshMutex.withLock {
                        inFlight = null
                    }
                }
            }.also { inFlight = it }
        }
        return job.await()
    }

    /** Save an article to the stash as a link (or link it to an existing one). Returns the bookmark id. */
    suspend fun saveFeedItem(itemId: String): SaveFeedItemResult {
        val withFeed = repo.getFeedItem(itemId) ?: throw FeedError("Article not found.")
        val item = withFeed.item
        if (item.bookmarkId != null) {
            return SaveFeedItemResult(bookmarkId = item.bookmarkId, existed = true)
        }
        val dup = item.url?.let { repo.findDuplicate(it) }
        var bookmarkId = dup?.id
        if (bookmarkId == null) {
            bookmarkId = repo.createBookmark(
                NewBookmarkInput(
                    type = BookmarkType.LINK,
                    title = item.title,
                    url = item.url,
                    description = item.summary,
                    content = item.content,
                    imageUrl = item.imageUrl,
                    siteName = withFeed.feedTitle,
                    sourceApp = "Feeds",
                    fetchStatus = if (!item.url.isNullOrEmpty()) FetchStatus.PENDING else FetchStatus.DONE,
                ),
            )
            if (!item.url.isNullOrEmpty()) previewEngine.enqueuePreviewQueue()
        }
        repo.linkFeedItemBookmark(item.id, bookmarkId)
        repo.markFeedItemRead(item.id, read = true)
        return SaveFeedItemResult(bookmarkId = bookmarkId, existed = dup != null)
    }

    suspend fun loadArticle(item: FeedItem, force: Boolean = false) =
        loadArticle(FeedArticleLoadTarget(item.id, item.url, item.title, item.article, item.content), force)

    suspend fun loadArticle(item: FeedItemWithFeed, force: Boolean = false) =
        loadArticle(item.item, force)

    /**
     * Reader mode for one article: the first time it is opened (and only then), fetch its page
     * and extract the readable body as Markdown, cached on the row.
     */
    suspend fun loadArticle(item: FeedArticleLoadTarget, force: Boolean = false) {
        val url = item.url
        if ((item.article != null && !force) || url.isNullOrEmpty() || !SCHEME_RE.containsMatchIn(url)) {
            return
        }
        val job = articleMutex.withLock {
            articleLoads[item.id] ?: scope.async {
                try {
                    val res = get(
                        url,
                        mapOf("Accept" to "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5"),
                    )
                    if (!res.isSuccessful || !HTML_XML_RE.containsMatchIn(res.contentType)) {
                        if (!force) repo.setFeedItemArticle(item.id, "", 0)
                        return@async
                    }
                    val found = extractArticle(res.body, res.finalUrl.ifEmpty { url })
                    if (found == null && force) return@async
                    repo.setFeedItemArticle(
                        item.id,
                        if (found != null) dropTitleHeading(found.markdown, item.title) else "",
                        found?.chars ?: 0,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Offline or blocked: leave it untried so the next open can retry.
                } finally {
                    articleMutex.withLock {
                        articleLoads.remove(item.id)
                    }
                }
            }.also { articleLoads[item.id] = it }
        }
        job.await()
    }

    suspend fun deleteFeed(id: String) = repo.deleteFeed(id)

    companion object {
        /**
         * Battery: feeds are fetched when the Feeds tab is opened and they are older than this, on
         * pull-to-refresh, and by the opt-in background check.
         */
        const val REFRESH_INTERVAL = 3L * 60L * 60L * 1000L
        const val TIMEOUT = 15_000L
        /** Feeds fetched at once on a refresh. */
        const val CONCURRENCY = 2

        private val HEADERS = mapOf(
            "Accept" to "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/xml;q=0.9, text/html;q=0.5, */*;q=0.1",
            "User-Agent" to "Stash/1.0 (RSS reader)",
        )
        private val SCHEME_RE = Regex("""^https?://""", RegexOption.IGNORE_CASE)
        private val HTML_XML_RE = Regex("""html|xml""", RegexOption.IGNORE_CASE)

        private val client by lazy {
            OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(true)
                .connectTimeout(TIMEOUT, TimeUnit.MILLISECONDS)
                .readTimeout(TIMEOUT, TimeUnit.MILLISECONDS)
                .callTimeout(TIMEOUT, TimeUnit.MILLISECONDS)
                .build()
        }

        private suspend fun defaultHttpGet(url: String, headers: Map<String, String>): FeedHttpResponse =
            withContext(Dispatchers.IO) {
                val req = Request.Builder().url(url).get().apply {
                    for ((k, v) in headers) header(k, v)
                }.build()
                client.newCall(req).execute().use { res ->
                    FeedHttpResponse(
                        code = res.code,
                        finalUrl = res.request.url.toString(),
                        etag = res.header("ETag"),
                        lastModified = res.header("Last-Modified"),
                        contentType = res.header("Content-Type").orEmpty(),
                        body = res.body?.string().orEmpty(),
                    )
                }
            }
    }
}
