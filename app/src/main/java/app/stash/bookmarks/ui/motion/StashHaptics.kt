package app.stash.bookmarks.ui.motion

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Haptics for the main actions only (project rule): saving, cancelling/discarding, and deleting.
 * Never on navigation, tab or filter changes, toggles, checkboxes, chips, or drags.
 * Mirrors `src/motion/haptics.ts`.
 */
@Immutable
class StashHaptics(private val view: View) {
    /** Something was saved (capture, note, edit). */
    fun save() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }

    /** A pending action was cancelled or discarded (Cancel, Discard, Undo). */
    fun cancel() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Something was deleted. */
    fun remove() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(code)
    }
}

@Composable
fun rememberStashHaptics(): StashHaptics {
    val view = LocalView.current
    return remember(view) { StashHaptics(view) }
}
