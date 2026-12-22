package app.stash.bookmarks.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.security.UpdateManager
import app.stash.bookmarks.ui.data.rememberSettings
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen

/**
 * Settings home: the categories, grouped, each with a one-line summary of its current state.
 * Port of `src/app/settings/index.tsx`.
 */
@Composable
fun SettingsScreen(route: Route.Settings, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.AXIS_X, onDismiss = onDismiss, originId = originId) {
        SettingsIndex()
    }
}

@Composable
private fun SettingsIndex() {
    val nav = LocalNavigator.current
    val s by rememberSettings()
    val source = effectiveColorSource(s.colorSource)

    fun summary(key: SettingsSectionKey): String = when (key) {
        SettingsSectionKey.APPEARANCE -> "${themeHint(s.themeMode)} · ${colorHint(source)}"
        SettingsSectionKey.READING ->
            "Reader mode ${if (s.readerMode) "on" else "off"} · Notifications ${if (s.feedNotify) "on" else "off"}"
        SettingsSectionKey.PRIVACY -> if (s.appLock) "App lock on" else "App lock off"
        SettingsSectionKey.DATA ->
            "${if (s.vaultOn && s.vaultUri != null) "Automatic backup on" else "Automatic backup off"} · Export, import, storage"
        SettingsSectionKey.ABOUT -> "Version ${UpdateManager.appVersion} · Updates, licenses"
    }

    @Composable
    fun group(title: String, keys: List<SettingsSectionKey>) {
        SettingsSection(title = title) {
            keys.forEachIndexed { i, key ->
                SettingsRow(
                    prominent = true,
                    icon = key.icon,
                    title = key.title,
                    supporting = summary(key),
                    index = i,
                    count = keys.size,
                    onPress = { nav.push(Route.SettingsSection(key.key)) },
                    trailing = { Chevron() },
                )
            }
        }
    }

    SettingsPage(title = "Settings", back = "Back") {
        group("Personalize", listOf(SettingsSectionKey.APPEARANCE, SettingsSectionKey.READING))
        group("Security & data", listOf(SettingsSectionKey.PRIVACY, SettingsSectionKey.DATA))
        group("Stash", listOf(SettingsSectionKey.ABOUT))
    }
}

/**
 * One Settings category (Appearance, Privacy, …), its options split into labelled groups.
 * Port of `src/app/settings/[section].tsx`.
 */
@Composable
fun SettingsSectionScreen(route: Route.SettingsSection, originId: String?, onDismiss: () -> Unit) {
    val key = SettingsSectionKey.fromKey(route.section)
    TransitionScreen(kind = TransitionKind.AXIS_X, onDismiss = onDismiss, originId = originId) {
        SettingsPage(title = key.title, back = "Settings", intro = key.intro) {
            key.Page()
        }
    }
}
