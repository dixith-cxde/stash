package app.stash.bookmarks.nav

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.concurrent.atomic.AtomicLong

/** One page on the stack; [originId] is the container-transform source it grew out of. */
data class StackEntry(
    val key: Long,
    val route: Route,
    val originId: String? = null,
)

/**
 * The app's navigation state: the selected tab plus a stack of pages drawn over the tabs.
 * Replaces expo-router's Stack + Tabs. Pages close by calling [pop] (TransitionScreen runs its exit
 * animation first, then calls its onDismiss, which pops).
 */
@Stable
class StashNavigator {
    private val seq = AtomicLong(0)

    var tab by mutableStateOf(Tab.HOME)

    val stack = mutableStateListOf<StackEntry>()

    val top: StackEntry? get() = stack.lastOrNull()

    fun push(route: Route, originId: String? = null) {
        // A repeated tap on the same target while it is still on top does nothing.
        if (stack.lastOrNull()?.route == route) return
        stack.add(StackEntry(seq.incrementAndGet(), route, originId))
    }

    /** Replaces the top page (router.replace). */
    fun replace(route: Route, originId: String? = null) {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        push(route, originId)
    }

    /** Removes the given page (or the top one); used by TransitionScreen's onDismiss. */
    fun pop(entry: StackEntry? = null) {
        if (entry == null) {
            if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        } else {
            stack.remove(entry)
        }
    }

    /** Back to the tabs (router.replace('/')). */
    fun popToRoot(selectTab: Tab? = null) {
        stack.clear()
        if (selectTab != null) tab = selectTab
    }

    fun selectTab(t: Tab) {
        stack.clear()
        tab = t
    }

    fun open(target: DeepLinkTarget) {
        when (target) {
            is DeepLinkTarget.Push -> push(target.route)
            is DeepLinkTarget.TabTarget -> selectTab(target.tab)
        }
    }

    fun openLink(link: String): Boolean {
        val target = Route.parse(link) ?: return false
        open(target)
        return true
    }
}

val LocalNavigator = staticCompositionLocalOf<StashNavigator> { error("No StashNavigator") }

/** The stack entry of the page being composed (so a page can pop itself). */
val LocalStackEntry = staticCompositionLocalOf<StackEntry?> { null }
