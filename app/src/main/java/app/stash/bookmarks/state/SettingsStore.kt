package app.stash.bookmarks.state

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class HomeLayout(val key: String) {
    CARDS("cards"),
    COMPACT("compact");

    companion object {
        fun fromKey(key: String?): HomeLayout = entries.firstOrNull { it.key == key } ?: CARDS
    }
}

enum class ColorSource(val key: String) {
    STASH("stash"),
    WALLPAPER("wallpaper"),
    SEED("seed");

    companion object {
        fun fromKey(key: String?): ColorSource = entries.firstOrNull { it.key == key } ?: STASH
    }
}

data class SettingsState(
    val colorSource: ColorSource = ColorSource.STASH,
    val seedColor: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val homeLayout: HomeLayout = HomeLayout.CARDS,
    val readerMode: Boolean = true,
    val onboarded: Boolean = false,
    val tourDone: Boolean = false,
    val appLock: Boolean = false,
    /** Seconds away from the app before it locks again (0, 60, or 300). */
    val lockAfter: Int = 0,
    /** Check feeds in the background and notify about new posts (opt-in). */
    val feedNotify: Boolean = false,
    /** Hours between background checks for new feed posts (2, 4, 8, or 12). */
    val feedNotifyHours: Int = 4,
    val mutedFeeds: List<String> = emptyList(),
    val vaultOn: Boolean = true,
    val vaultUri: String? = null,
    val vaultSavedAt: Long? = null,
    val vaultPrompted: Boolean = false,
)

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    val current: SettingsState get() = _state.value

    private fun load(): SettingsState {
        val mutedJson = prefs.getString(KEY_MUTED_FEEDS, null)
        val muted = if (mutedJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching {
                val arr = JSONArray(mutedJson)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            }.getOrDefault(emptyList())
        }
        val vaultSavedAt = if (prefs.contains(KEY_VAULT_SAVED_AT)) prefs.getLong(KEY_VAULT_SAVED_AT, 0L) else null
        return SettingsState(
            colorSource = ColorSource.fromKey(prefs.getString(KEY_COLOR_SOURCE, null)),
            seedColor = prefs.getString(KEY_SEED_COLOR, null),
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null)),
            homeLayout = HomeLayout.fromKey(prefs.getString(KEY_HOME_LAYOUT, null)),
            readerMode = prefs.getBoolean(KEY_READER_MODE, true),
            onboarded = prefs.getBoolean(KEY_ONBOARDED, false),
            tourDone = prefs.getBoolean(KEY_TOUR_DONE, false),
            appLock = prefs.getBoolean(KEY_APP_LOCK, false),
            lockAfter = prefs.getInt(KEY_LOCK_AFTER, 0).takeIf { it in VALID_LOCK_AFTER } ?: 0,
            feedNotify = prefs.getBoolean(KEY_FEED_NOTIFY, false),
            feedNotifyHours = prefs.getInt(KEY_FEED_NOTIFY_HOURS, 4).takeIf { it in VALID_FEED_HOURS } ?: 4,
            mutedFeeds = muted,
            vaultOn = prefs.getBoolean(KEY_VAULT_ON, true),
            vaultUri = prefs.getString(KEY_VAULT_URI, null),
            vaultSavedAt = vaultSavedAt,
            vaultPrompted = prefs.getBoolean(KEY_VAULT_PROMPTED, false),
        )
    }

    fun setColorSource(source: ColorSource) {
        prefs.edit().putString(KEY_COLOR_SOURCE, source.key).apply()
        _state.update { it.copy(colorSource = source) }
    }

    fun setSeedColor(hex: String?) {
        prefs.edit().apply {
            if (hex == null) remove(KEY_SEED_COLOR) else putString(KEY_SEED_COLOR, hex)
        }.apply()
        _state.update { it.copy(seedColor = hex) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
        _state.update { it.copy(themeMode = mode) }
    }

    fun setHomeLayout(layout: HomeLayout) {
        prefs.edit().putString(KEY_HOME_LAYOUT, layout.key).apply()
        _state.update { it.copy(homeLayout = layout) }
    }

    fun setReaderMode(on: Boolean) {
        prefs.edit().putBoolean(KEY_READER_MODE, on).apply()
        _state.update { it.copy(readerMode = on) }
    }

    fun setOnboarded(on: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDED, on).apply()
        _state.update { it.copy(onboarded = on) }
    }

    fun setTourDone(on: Boolean) {
        prefs.edit().putBoolean(KEY_TOUR_DONE, on).apply()
        _state.update { it.copy(tourDone = on) }
    }

    fun setAppLock(on: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LOCK, on).apply()
        _state.update { it.copy(appLock = on) }
    }

    fun setLockAfter(seconds: Int) {
        val clamped = if (seconds in VALID_LOCK_AFTER) seconds else 0
        prefs.edit().putInt(KEY_LOCK_AFTER, clamped).apply()
        _state.update { it.copy(lockAfter = clamped) }
    }

    fun setFeedNotify(on: Boolean) {
        prefs.edit().putBoolean(KEY_FEED_NOTIFY, on).apply()
        _state.update { it.copy(feedNotify = on) }
    }

    fun setFeedNotifyHours(hours: Int) {
        val clamped = if (hours in VALID_FEED_HOURS) hours else 4
        prefs.edit().putInt(KEY_FEED_NOTIFY_HOURS, clamped).apply()
        _state.update { it.copy(feedNotifyHours = clamped) }
    }

    fun toggleMutedFeed(feedId: String) {
        _state.update { current ->
            val next = if (feedId in current.mutedFeeds) {
                current.mutedFeeds.filterNot { it == feedId }
            } else {
                current.mutedFeeds + feedId
            }
            prefs.edit().putString(KEY_MUTED_FEEDS, JSONArray(next).toString()).apply()
            current.copy(mutedFeeds = next)
        }
    }

    fun setVaultOn(on: Boolean) {
        prefs.edit().putBoolean(KEY_VAULT_ON, on).apply()
        _state.update { it.copy(vaultOn = on) }
    }

    fun setVaultUri(uri: String?) {
        prefs.edit().apply {
            if (uri == null) remove(KEY_VAULT_URI) else putString(KEY_VAULT_URI, uri)
        }.apply()
        _state.update { it.copy(vaultUri = uri) }
    }

    fun setVaultSavedAt(at: Long?) {
        prefs.edit().apply {
            if (at == null) remove(KEY_VAULT_SAVED_AT) else putLong(KEY_VAULT_SAVED_AT, at)
        }.apply()
        _state.update { it.copy(vaultSavedAt = at) }
    }

    fun setVaultPrompted(on: Boolean) {
        prefs.edit().putBoolean(KEY_VAULT_PROMPTED, on).apply()
        _state.update { it.copy(vaultPrompted = on) }
    }

    companion object {
        const val PREFS_NAME = "stash.settings"
        private val VALID_LOCK_AFTER = setOf(0, 60, 300)
        private val VALID_FEED_HOURS = setOf(2, 4, 8, 12)

        private const val KEY_COLOR_SOURCE = "colorSource"
        private const val KEY_SEED_COLOR = "seedColor"
        private const val KEY_THEME_MODE = "themeMode"
        private const val KEY_HOME_LAYOUT = "homeLayout"
        private const val KEY_READER_MODE = "readerMode"
        private const val KEY_ONBOARDED = "onboarded"
        private const val KEY_TOUR_DONE = "tourDone"
        private const val KEY_APP_LOCK = "appLock"
        private const val KEY_LOCK_AFTER = "lockAfter"
        private const val KEY_FEED_NOTIFY = "feedNotify"
        private const val KEY_FEED_NOTIFY_HOURS = "feedNotifyHours"
        private const val KEY_MUTED_FEEDS = "mutedFeeds"
        private const val KEY_VAULT_ON = "vaultOn"
        private const val KEY_VAULT_URI = "vaultUri"
        private const val KEY_VAULT_SAVED_AT = "vaultSavedAt"
        private const val KEY_VAULT_PROMPTED = "vaultPrompted"
    }
}
