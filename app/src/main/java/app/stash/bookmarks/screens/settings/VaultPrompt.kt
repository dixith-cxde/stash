package app.stash.bookmarks.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberSettings
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.showSnackbar
import kotlinx.coroutines.delay

/**
 * Once (for people who finished the welcome pages before backups existed) points at Settings to
 * choose a backup folder, since nothing is kept until one is set. Port of the prompt half of
 * `src/features/vault/VaultStarter.tsx` (starting the backup scheduler lives in AppRoot).
 */
@Composable
fun VaultPrompt() {
    val store = LocalStash.current.settings
    val nav = LocalNavigator.current
    val s by rememberSettings()
    val needsFolder = s.onboarded && s.vaultOn && s.vaultUri == null && !s.vaultPrompted
    LaunchedEffect(needsFolder) {
        if (!needsFolder) return@LaunchedEffect
        delay(2500)
        store.setVaultPrompted(true)
        showSnackbar(
            "Keep your stash if you uninstall Stash",
            StashSnackAction("Set up") { nav.push(Route.Settings) },
        )
    }
}
