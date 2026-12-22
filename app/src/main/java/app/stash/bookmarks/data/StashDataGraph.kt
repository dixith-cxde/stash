package app.stash.bookmarks.data

import android.content.Context
import app.stash.bookmarks.StashApplication
import app.stash.bookmarks.data.backup.BackupManager
import app.stash.bookmarks.data.db.StashDatabase
import app.stash.bookmarks.data.files.FileStorage
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.data.vault.SettingsStoreVaultBridge
import app.stash.bookmarks.data.vault.VaultManager
import app.stash.bookmarks.data.vault.VaultScheduler
import app.stash.bookmarks.state.SettingsStore

/**
 * Process-wide singleton holder for Stash's data, storage, backup, and vault layers.
 */
class StashDataGraph private constructor(
    context: Context,
    settingsStore: SettingsStore,
    onHtmlBookmarksImported: (suspend () -> Unit)? = null,
) {
    val database: StashDatabase = run {
        StashDatabase.adoptLegacyDatabase(context.applicationContext)
        StashDatabase(context.applicationContext)
    }
    val fileStorage: FileStorage = FileStorage(context.applicationContext)
    val repository: StashRepository = StashRepository(database, fileStorage)
    val backupManager: BackupManager = BackupManager(repository, fileStorage, onHtmlBookmarksImported)
    val settingsBridge: SettingsStoreVaultBridge = SettingsStoreVaultBridge(settingsStore)
    val vaultManager: VaultManager = VaultManager(
        context = context.applicationContext,
        repo = repository,
        fileStorage = fileStorage,
        backupManager = backupManager,
        settings = settingsBridge,
    )
    val vaultScheduler: VaultScheduler = VaultScheduler(
        invalidationBus = repository.invalidationBus,
        vaultManager = vaultManager,
        settings = settingsBridge,
    )

    companion object {
        @Volatile
        private var instance: StashDataGraph? = null

        fun get(
            context: Context,
            onHtmlBookmarksImported: (suspend () -> Unit)? = null,
        ): StashDataGraph = instance ?: synchronized(this) {
            instance ?: StashDataGraph(
                context = context.applicationContext,
                settingsStore = StashApplication.from(context).settingsStore,
                onHtmlBookmarksImported = onHtmlBookmarksImported,
            ).also { instance = it }
        }
    }
}
