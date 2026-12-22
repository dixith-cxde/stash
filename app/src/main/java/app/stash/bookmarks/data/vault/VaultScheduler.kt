package app.stash.bookmarks.data.vault

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.stash.bookmarks.data.repo.DbInvalidationBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Automatic debounced backup scheduler + one-time onboarding prompt helper.
 *
 * Watches user tables on [DbInvalidationBus.tableChanges]: a write to a user table schedules
 * a backup (20 s of quiet, at most 2 min after the first change, at least 1 min apart);
 * leaving the app saves pending changes at once.
 *
 * Port of the scheduler section of `src/features/vault/vault.ts` and `src/features/vault/VaultStarter.tsx`.
 */
class VaultScheduler(
    private val invalidationBus: DbInvalidationBus,
    private val vaultManager: VaultManager,
    private val settings: VaultSettingsBridge,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private var started = false
    private var firstChangeAt: Long? = null
    private var timerJob: Job? = null

    fun start(observeProcessLifecycle: Boolean = true) {
        if (started) return
        started = true

        scope.launch {
            invalidationBus.tableChanges.collect { tables ->
                if (tables.any { it in USER_TABLES }) {
                    onUserTableChanged()
                }
            }
        }

        if (observeProcessLifecycle) {
            scope.launch(Dispatchers.Main.immediate) {
                ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                    override fun onStop(owner: LifecycleOwner) {
                        flush()
                    }
                })
            }
        }
    }

    private fun isActive(): Boolean = settings.vaultOn && !settings.vaultUri.isNullOrBlank()

    fun onUserTableChanged(nowMs: Long = System.currentTimeMillis()) {
        if (!isActive()) return
        if (firstChangeAt == null) firstChangeAt = nowMs
        timerJob?.cancel()
        val delayMs = VaultManifest.nextBackupDelay(
            firstChangeAt = firstChangeAt!!,
            now = nowMs,
            quiet = QUIET_MS,
            maxWait = MAX_WAIT_MS,
            lastSavedAt = settings.vaultSavedAt,
            minGap = MIN_GAP_MS,
        )
        timerJob = scope.launch {
            delay(delayMs)
            flush()
        }
    }

    fun flush() {
        timerJob?.cancel()
        timerJob = null
        if (firstChangeAt == null) return
        firstChangeAt = null
        scope.launch {
            vaultManager.backupNow()
        }
    }

    companion object {
        val USER_TABLES: Set<String> = setOf(
            "folders",
            "dirs",
            "bookmarks",
            "tags",
            "bookmark_tags",
            "lists",
            "list_items",
            "highlights",
            "highlight_tags",
            "feeds",
        )
        const val QUIET_MS = 20_000L
        const val MAX_WAIT_MS = 120_000L
        const val MIN_GAP_MS = 60_000L
        const val STARTER_PROMPT_DELAY_MS = 2_500L
        const val STARTER_PROMPT_MESSAGE = "Keep your stash if you uninstall Stash"
        const val STARTER_PROMPT_ACTION = "Set up"
    }
}
