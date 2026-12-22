package app.stash.bookmarks.state

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray

/** The Search tab's recent searches (last 8), persisted in SharedPreferences. */
class SearchHistoryStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _recent = MutableStateFlow(load())
    val recent: StateFlow<List<String>> = _recent.asStateFlow()

    private fun load(): List<String> {
        val raw = prefs.getString(KEY_RECENT, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length())
                .mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                .take(MAX_RECENT)
        }.getOrDefault(emptyList())
    }

    private fun save(list: List<String>) {
        prefs.edit().putString(KEY_RECENT, JSONArray(list).toString()).apply()
    }

    /** Most recent first, case-insensitively unique, max 8 items. */
    fun remember(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        _recent.update { current ->
            val next = (listOf(q) + current.filterNot { it.equals(q, ignoreCase = true) }).take(MAX_RECENT)
            save(next)
            next
        }
    }

    fun forget(query: String) {
        _recent.update { current ->
            val next = current.filterNot { it == query }
            save(next)
            next
        }
    }

    fun clear() {
        _recent.value = emptyList()
        prefs.edit().remove(KEY_RECENT).apply()
    }

    companion object {
        const val PREFS_NAME = "stash.searchHistory"
        private const val KEY_RECENT = "recent"
        private const val MAX_RECENT = 8
    }
}
