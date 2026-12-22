package app.stash.bookmarks.screens.find

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.search.SearchContent
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme

/**
 * Search (opened from the Home search pill, which grows into it): the full smart search, with
 * type scopes, typo correction, ranked reasons and recent searches when idle. It replaced the
 * separate Search tab.
 */
@Composable
fun FindScreen(route: Route.Find, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.CONTAINER, onDismiss = onDismiss, originId = originId) {
        val colors = StashTheme.colors
        val close = LocalTransitionClose.current
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.surface),
        ) {
            SearchContent(
                focused = true,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = statusTop + 8.dp, bottom = navBottom + 32.dp),
                initialQuery = route.query.orEmpty(),
                autoFocus = true,
                leading = {
                    StashIconButton(icon = IconName.ArrowBack, accessibilityLabel = "Back", onClick = close, size = 48.dp)
                },
            )
        }
    }
}
