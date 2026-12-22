package app.stash.bookmarks.domain.links

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

enum class LinkHealth {
    OK,
    BROKEN,
    UNSURE,
}

object LinkChecker {
    const val DEFAULT_CONCURRENCY = 4

    /** Gone for good: not found, removed, or the site no longer exists. */
    private val BROKEN_STATUS = setOf(404, 410, 451)

    private val defaultClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun healthFromStatus(status: Int): LinkHealth {
        if (status in 200 until 400) return LinkHealth.OK
        if (status in BROKEN_STATUS) return LinkHealth.BROKEN
        // 401/403/429/5xx: logins, bot walls and outages. Not proof the page is gone.
        return LinkHealth.UNSURE
    }

    suspend fun checkLink(
        url: String,
        timeoutMs: Long = 10_000L,
        fetchStatus: suspend (String) -> Int = { targetUrl ->
            val req = Request.Builder()
                .url(targetUrl)
                .get()
                .header("Accept", "text/html,*/*")
                .build()
            defaultClient.newCall(req).execute().use { it.code }
        },
    ): LinkHealth {
        return try {
            val status = withTimeoutOrNull(timeoutMs) {
                fetchStatus(url)
            }
            if (status == null) LinkHealth.UNSURE else healthFromStatus(status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            LinkHealth.UNSURE
        } catch (e: java.io.InterruptedIOException) {
            LinkHealth.UNSURE
        } catch (_: Throwable) {
            LinkHealth.BROKEN
        }
    }

    /** Runs `work` over `items`, `limit` at a time, reporting each result as it lands. */
    suspend fun <T, R> runPool(
        items: List<T>,
        limit: Int = DEFAULT_CONCURRENCY,
        work: suspend (T) -> R,
        onResult: (T, R) -> Unit,
        shouldStop: () -> Boolean = { false },
    ) {
        if (items.isEmpty() || limit <= 0) return
        val next = AtomicInteger(0)
        val lanes = minOf(limit, items.size)
        coroutineScope {
            repeat(lanes) {
                launch {
                    while (!shouldStop()) {
                        val idx = next.getAndIncrement()
                        if (idx >= items.size) break
                        val item = items[idx]
                        val res = work(item)
                        onResult(item, res)
                    }
                }
            }
        }
    }
}
