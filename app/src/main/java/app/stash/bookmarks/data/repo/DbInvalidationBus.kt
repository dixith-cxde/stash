package app.stash.bookmarks.data.repo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import java.util.concurrent.atomic.AtomicLong

/**
 * Reactive database invalidation bus mirroring `src/db/hooks.ts`.
 *
 * - [version] increments on every write or manual [invalidateQueries] call; collectors
 *   (e.g. Compose screens using `collectAsStateWithLifecycle`) automatically pause when off-screen
 *   and refresh once when returning to foreground if [version] changed.
 * - [tableChanges] emits changed table names (used by `VaultScheduler` to debounce backups on
 *   user-table writes).
 */
class DbInvalidationBus {
    private val counter = AtomicLong(0L)
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    private val _tableChanges = MutableSharedFlow<Set<String>>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val tableChanges: SharedFlow<Set<String>> = _tableChanges.asSharedFlow()

    fun notifyTablesChanged(tables: Collection<String>) {
        if (tables.isNotEmpty()) {
            _tableChanges.tryEmit(tables.toSet())
        }
        _version.value = counter.incrementAndGet()
    }

    fun notifyTableChanged(vararg tables: String) {
        notifyTablesChanged(tables.toList())
    }

    /** Notify subscribers after writes that bypass normal table hooks (e.g. restore / FTS-only). */
    fun invalidateQueries() {
        _version.value = counter.incrementAndGet()
    }

    /**
     * Runs [query] initially and re-runs it whenever the database changes, coalescing rapid bursts
     * (16 ms frame window) and skipping downstream emissions when the result equals the previous one.
     */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    fun <T> observe(query: suspend () -> T): Flow<T> =
        version
            .debounce(16L)
            .mapLatest { query() }
            .flowOn(Dispatchers.IO)
            .distinctUntilChanged()
}
