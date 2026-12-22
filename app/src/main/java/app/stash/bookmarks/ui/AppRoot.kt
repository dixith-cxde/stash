package app.stash.bookmarks.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.stash.bookmarks.StashApplication
import app.stash.bookmarks.domain.feeds.FeedNotifier
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.LocalStackEntry
import app.stash.bookmarks.nav.RouteContent
import app.stash.bookmarks.nav.StashNavigator
import app.stash.bookmarks.screens.capture.CaptureListener
import app.stash.bookmarks.screens.tabs.TabsHost
import app.stash.bookmarks.security.LockScreenOverlay
import app.stash.bookmarks.state.IntentEvent
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberStashServices
import app.stash.bookmarks.ui.kit.StashSnackbarHost
import app.stash.bookmarks.ui.motion.ChromeProvider
import app.stash.bookmarks.ui.theme.StashTheme
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The whole app (port of `src/app/_layout.tsx`): theme, tabs, the page stack drawn over them,
 * snackbar, lock screen, and the share / deep-link listener.
 */
@Composable
fun StashAppRoot(app: StashApplication) {
    val services = rememberStashServices()
    val settings by app.settingsStore.state.collectAsState()
    val nav = remember { StashNavigator() }
    val context = LocalContext.current

    // Start-up work, once the database is migrated (RN: RootLayout effect).
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { services.repo.ensureMigrated() }
            services.domain.previewEngine.enqueuePreviewQueue(true)
            runCatching { services.repo.repairFileSizes() }
            runCatching { FeedNotifier.syncFeedTask(context, app.settingsStore) }
            runCatching { services.data.vaultScheduler.start() }
        }
    }

    // Deep links (stash://…, notification taps) open over Home.
    LaunchedEffect(Unit) {
        app.intentEventBus.events.collect { e ->
            if (e is IntentEvent.DeepLink) nav.openLink(e.uri)
        }
    }

    StashTheme(
        themeMode = settings.themeMode,
        colorSource = settings.colorSource,
        seedColor = settings.seedColor,
    ) {
        CompositionLocalProvider(
            LocalStash provides services,
            LocalNavigator provides nav,
        ) {
            ChromeProvider {
                Box(Modifier.fillMaxSize()) {
                    TabsHost(Modifier.fillMaxSize())
                    for (entry in nav.stack) {
                        key(entry.key) {
                            CompositionLocalProvider(LocalStackEntry provides entry) {
                                RouteContent(entry, onDismiss = { nav.pop(entry) })
                            }
                        }
                    }
                    StashSnackbarHost(Modifier.align(androidx.compose.ui.Alignment.BottomCenter))
                    LockScreenOverlay(lockManager = app.lockManager, settingsStore = app.settingsStore)
                }
                CaptureListener()
            }
        }
    }
}
