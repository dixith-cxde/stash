package app.stash.bookmarks

import android.app.Application
import android.content.Context
import app.stash.bookmarks.security.AppLockManager
import app.stash.bookmarks.security.UpdateManager
import app.stash.bookmarks.state.CaptureDraftStore
import app.stash.bookmarks.state.IntentEventBus
import app.stash.bookmarks.state.SearchHistoryStore
import app.stash.bookmarks.state.SettingsStore

class StashApplication : Application() {
    lateinit var settingsStore: SettingsStore
        private set
    lateinit var searchHistoryStore: SearchHistoryStore
        private set
    lateinit var captureDraftStore: CaptureDraftStore
        private set
    lateinit var intentEventBus: IntentEventBus
        private set
    lateinit var lockManager: AppLockManager
        private set
    lateinit var updateManager: UpdateManager
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = SettingsStore(this)
        searchHistoryStore = SearchHistoryStore(this)
        captureDraftStore = CaptureDraftStore()
        intentEventBus = IntentEventBus()
        lockManager = AppLockManager(this, settingsStore).apply {
            installLockWatcher()
        }
        updateManager = UpdateManager(this)
    }

    companion object {
        fun from(context: Context): StashApplication =
            context.applicationContext as StashApplication
    }
}
