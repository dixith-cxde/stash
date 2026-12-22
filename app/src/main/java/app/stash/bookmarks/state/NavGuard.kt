package app.stash.bookmarks.state

import android.util.Log
import app.stash.bookmarks.BuildConfig

/** Pushes closer together than this are dropped: two quick taps must not stack two screens. */
object NavGuard {
    private const val GUARD_MS = 600L

    @Volatile
    private var lastNavAt: Long = 0L

    fun allowNavigation(): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastNavAt < GUARD_MS) return false
        lastNavAt = now
        return true
    }

    inline fun runGuarded(action: () -> Unit) {
        if (allowNavigation()) action()
    }
}

/**
 * Development-only warning. Release builds stay silent so URLs and file paths never hit logcat.
 */
object StashLog {
    fun devWarn(tag: String, message: String, throwable: Throwable? = null) {
        if (!BuildConfig.DEBUG) return
        if (throwable != null) {
            Log.w(tag, message, throwable)
        } else {
            Log.w(tag, message)
        }
    }
}
