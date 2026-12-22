package app.stash.bookmarks.ui.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stash.bookmarks.StashApplication
import app.stash.bookmarks.data.StashDataGraph
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.domain.StashDomainGraph
import app.stash.bookmarks.state.SettingsState

/**
 * Process-wide graphs, handed to screens through [LocalStash]. Screens read data with
 * [rememberDbQuery] (port of `useDbQuery`) and write through [StashServices.repo].
 */
class StashServices(
    val app: StashApplication,
    val data: StashDataGraph,
    val domain: StashDomainGraph,
) {
    val repo: StashRepository get() = data.repository
    val settings get() = app.settingsStore
}

val LocalStash = staticCompositionLocalOf<StashServices> { error("No StashServices") }

@Composable
fun rememberStashServices(): StashServices {
    val context = LocalContext.current
    return remember {
        val app = StashApplication.from(context)
        StashServices(app, StashDataGraph.get(context), StashDomainGraph.get(context))
    }
}

/** The repository of the running app. */
val repo: StashRepository
    @Composable get() = LocalStash.current.repo

/** Live settings (port of `useSettings`). */
@Composable
fun rememberSettings(): State<SettingsState> = LocalStash.current.settings.state.collectAsState()

/** Result of a live database query: the latest value and whether the first load is still running. */
data class DbResult<T>(val data: T, val loading: Boolean)

/**
 * Runs [query] now and again after every database write (port of `useDbQuery`). Re-subscribes when
 * any of [keys] change. Collection pauses while the screen is off (lifecycle-aware), and repeated
 * equal results do not recompose.
 */
@Composable
fun <T> rememberDbQuery(
    initial: T,
    vararg keys: Any?,
    query: suspend StashRepository.() -> T,
): DbResult<T> {
    val r = repo
    val latest by rememberUpdatedState(query)
    val flow = remember(r, *keys) {
        r.invalidationBus.observe { r.latest() }
    }
    val loadedFlow = remember(flow) {
        kotlinx.coroutines.flow.flow<DbResult<T>> {
            flow.collect { emit(DbResult(it, false)) }
        }
    }
    val state by loadedFlow.collectAsStateWithLifecycle(initialValue = DbResult(initial, true))
    return state
}

/** One-shot async load keyed on [keys] (no live refresh). */
@Composable
fun <T> rememberLoad(initial: T, vararg keys: Any?, load: suspend () -> T): State<T> =
    produceState(initial, *keys) { value = load() }
