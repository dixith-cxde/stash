package app.stash.bookmarks.screens.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.stash.bookmarks.data.model.FeedWithCounts
import app.stash.bookmarks.data.model.Totals
import app.stash.bookmarks.data.vault.VaultManager
import app.stash.bookmarks.data.vault.VaultManifest
import app.stash.bookmarks.domain.feeds.FeedNotifier
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.capture.CaptureMarkdownPreview
import app.stash.bookmarks.screens.components.openWebLink
import app.stash.bookmarks.security.Release
import app.stash.bookmarks.security.UpdateManager
import app.stash.bookmarks.security.UpdatePhase
import app.stash.bookmarks.state.ColorSource
import app.stash.bookmarks.state.ThemeMode
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.data.rememberSettings
import app.stash.bookmarks.ui.kit.GroupItem
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonGroup
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashSnackAction
import app.stash.bookmarks.ui.kit.StashSwitch
import app.stash.bookmarks.ui.kit.WavyProgressBar
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.shapes.StashLoadingIndicator
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.PaletteEngine
import app.stash.bookmarks.ui.theme.StashTheme
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* ───────────────────────── Appearance ───────────────────────── */

private val THEME_ITEMS = listOf(
    GroupItem(ThemeMode.SYSTEM, "System"),
    GroupItem(ThemeMode.LIGHT, "Light"),
    GroupItem(ThemeMode.DARK, "Dark"),
)

/** Dynamic color needs Android 12 (API 31). */
internal val HAS_WALLPAPER_COLOR = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private val COLOR_ITEMS = buildList {
    add(GroupItem(ColorSource.STASH, "Stash"))
    if (HAS_WALLPAPER_COLOR) add(GroupItem(ColorSource.WALLPAPER, "Wallpaper"))
    add(GroupItem(ColorSource.SEED, "Custom"))
}

internal fun colorHint(source: ColorSource): String = when (source) {
    ColorSource.STASH -> "Stash palette"
    ColorSource.WALLPAPER -> "From your wallpaper"
    ColorSource.SEED -> "Custom seed color"
}

internal fun themeHint(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> "Follows your device"
    ThemeMode.LIGHT -> "Always light"
    ThemeMode.DARK -> "Always dark"
}

internal fun effectiveColorSource(source: ColorSource): ColorSource =
    if (source == ColorSource.WALLPAPER && !HAS_WALLPAPER_COLOR) ColorSource.STASH else source

/** Light / dark and the color source. Port of `AppearancePage` in `src/features/settings/pages.tsx`. */
@Composable
internal fun AppearancePage() {
    val store = LocalStash.current.settings
    val s by rememberSettings()
    val source = effectiveColorSource(s.colorSource)
    SettingsSection(title = "Theme") {
        SettingsRow(
            icon = IconName.Contrast,
            title = "Light or dark",
            supporting = themeHint(s.themeMode),
            index = 0,
            count = 1,
            below = {
                StashButtonGroup(
                    items = THEME_ITEMS,
                    value = s.themeMode,
                    onChange = { store.setThemeMode(it) },
                    accessibilityLabel = "Theme",
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
    }
    SettingsSection(title = "Color") {
        SettingsRow(
            icon = if (source == ColorSource.WALLPAPER) IconName.Wallpaper else IconName.Palette,
            title = "Color source",
            supporting = colorHint(source),
            index = 0,
            count = 1,
            below = {
                StashButtonGroup(
                    items = COLOR_ITEMS,
                    value = source,
                    onChange = { store.setColorSource(it) },
                    accessibilityLabel = "Color source",
                    modifier = Modifier.fillMaxWidth(),
                )
                if (source == ColorSource.SEED) {
                    Swatches(value = s.seedColor ?: PaletteEngine.DEFAULT_SEED, onChange = { store.setSeedColor(it) })
                }
            },
        )
    }
}

/* ───────────────────────── Reading & feeds ───────────────────────── */

/** Reader mode, feed checks and new-post notifications. Port of `ReadingPage`. */
@Composable
internal fun ReadingPage() {
    val store = LocalStash.current.settings
    val s by rememberSettings()
    SettingsSection(title = "Reading") {
        SettingsRow(
            icon = IconName.MenuBook,
            title = "Open articles in reader mode",
            supporting = "Clean text view instead of the web page",
            index = 0,
            count = 1,
            onPress = { store.setReaderMode(!s.readerMode) },
            role = RowRole.SWITCH,
            checked = s.readerMode,
            trailing = { StashSwitch(checked = s.readerMode, onCheckedChange = { store.setReaderMode(it) }, decorative = true) },
        )
    }
    SettingsSection(title = "Feeds") {
        SettingsRow(
            icon = IconName.RssFeed,
            title = "Check feeds",
            supporting = "When you open Feeds, at most every 3 hours",
            index = 0,
            count = 1,
        )
    }
    FeedNotifySections()
}

private val NOTIFY_HOURS_ITEMS = listOf(
    GroupItem(2, "2 h"),
    GroupItem(4, "4 h"),
    GroupItem(8, "8 h"),
    GroupItem(12, "12 h"),
)

/** Opens Android's notification settings for Stash (RN: `Linking.openSettings()`). */
private fun openNotificationSettings(context: android.content.Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    }
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/**
 * "New post notifications" (opt-in, off by default): a background check every few hours that says
 * "x new posts". Turning it on asks for notification permission (Android 13+). Split into the
 * switch + timing group and, when on, a per-feed group. Port of `FeedNotifySections`.
 */
@Composable
private fun FeedNotifySections() {
    val context = LocalContext.current
    val store = LocalStash.current.settings
    val s by rememberSettings()
    val on = s.feedNotify
    val feeds = rememberDbQuery(emptyList<FeedWithCounts>()) { listFeeds() }.data
    var busy by remember { mutableStateOf(false) }
    // On in Stash but blocked in Android settings (checked again on return from there).
    var blocked by remember { mutableStateOf(false) }
    LifecycleResumeEffect(on) {
        if (on) blocked = FeedNotifier.notificationsBlocked(context)
        onPauseOrDispose { }
    }

    val enable: () -> Unit = {
        store.setFeedNotify(true)
        runCatching { FeedNotifier.syncFeedTask(context, store) }
            .onFailure { showSnackbar("Couldn't change notifications") }
        busy = false
    }
    val blockedSnack: () -> Unit = {
        showSnackbar("Notifications are off for Stash", StashSnackAction("Settings") { openNotificationSettings(context) })
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && FeedNotifier.hasNotificationPermission(context)) {
            enable()
        } else {
            val activity = context.findFragmentActivity()
            val canAskAgain = Build.VERSION.SDK_INT >= 33 && activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
            // Denied for good (or the system said no without asking): point at Settings.
            if (!canAskAgain) blockedSnack()
            busy = false
        }
    }

    val toggle: () -> Unit = toggle@{
        if (busy) return@toggle
        busy = true
        if (on) {
            store.setFeedNotify(false)
            runCatching { FeedNotifier.syncFeedTask(context, store) }
                .onFailure { showSnackbar("Couldn't change notifications") }
            busy = false
            return@toggle
        }
        when {
            FeedNotifier.hasNotificationPermission(context) -> enable()
            Build.VERSION.SDK_INT >= 33 -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> {
                // Before Android 13 there is no prompt: notifications were turned off in Settings.
                blockedSnack()
                busy = false
            }
        }
    }

    val changeHours: (Int) -> Unit = { h ->
        store.setFeedNotifyHours(h)
        runCatching { FeedNotifier.syncFeedTask(context, store, reschedule = true) }
    }

    val warn = on && blocked
    val count = if (on) (if (warn) 3 else 2) else 1
    SettingsSection(
        title = "New post notifications",
        hint = if (on) "Each check uses a little battery and data." else null,
    ) {
        SettingsRow(
            icon = if (on) IconName.Notifications else IconName.NotificationsOff,
            title = "Notify me about new posts",
            supporting = "Checks your feeds in the background and tells you when there are new posts",
            index = 0,
            count = count,
            onPress = toggle,
            role = RowRole.SWITCH,
            checked = on,
            trailing = { StashSwitch(checked = on, onCheckedChange = { toggle() }, decorative = true) },
        )
        if (warn) {
            SettingsRow(
                icon = IconName.NotificationsOff,
                title = "Blocked in Android settings",
                supporting = "Stash can't show notifications, so it doesn't check. Tap to allow them.",
                index = 1,
                count = count,
                onPress = { openNotificationSettings(context) },
            )
        }
        if (on) {
            SettingsRow(
                icon = IconName.Schedule,
                title = "Check about every",
                supporting = "Timing is approximate: Android picks the moment and waits for a network. Phones that close background apps (vivo, Xiaomi, Oppo…) may check late or skip; allowing Stash to run in the background in battery settings helps.",
                index = count - 1,
                count = count,
                below = {
                    StashButtonGroup(
                        items = NOTIFY_HOURS_ITEMS,
                        value = s.feedNotifyHours,
                        onChange = changeHours,
                        accessibilityLabel = "Check about every",
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            )
        }
    }
    if (on && feeds.isNotEmpty()) {
        SettingsSection(
            title = "Notify for these feeds",
            hint = "Muted feeds still update in Feeds; they just don't notify.",
        ) {
            feeds.forEachIndexed { i, f ->
                val notify = f.feed.id !in s.mutedFeeds
                androidx.compose.runtime.key(f.feed.id) {
                    SettingsRow(
                        icon = IconName.RssFeed,
                        title = f.feed.title,
                        supporting = if (notify) "Included" else "Muted",
                        index = i,
                        count = feeds.size,
                        onPress = { store.toggleMutedFeed(f.feed.id) },
                        role = RowRole.SWITCH,
                        checked = notify,
                        trailing = {
                            StashSwitch(checked = notify, onCheckedChange = { store.toggleMutedFeed(f.feed.id) }, decorative = true)
                        },
                    )
                }
            }
        }
    }
}

/* ───────────────────────── Privacy ───────────────────────── */

private val LOCK_AFTER_ITEMS = listOf(
    GroupItem(0, "Right away"),
    GroupItem(60, "1 min"),
    GroupItem(300, "5 min"),
)

/**
 * "Lock app": the system prompt (fingerprint, face, or the screen lock) guards opening Stash.
 * Turning it on or off asks once, so nobody else can change it. Port of `PrivacyPage`.
 */
@Composable
internal fun PrivacyPage() {
    val context = LocalContext.current
    val app = LocalStash.current.app
    val store = LocalStash.current.settings
    val s by rememberSettings()
    val scope = rememberCoroutineScope()
    val toggle: () -> Unit = {
        val appLock = s.appLock
        if (!appLock && !app.lockManager.canLock(context)) {
            showSnackbar("Set a screen lock in Android settings first")
        } else {
            val activity = context.findFragmentActivity()
            if (activity != null) {
                scope.launch {
                    val ok = app.lockManager.authenticate(activity, if (appLock) "Turn off app lock" else "Turn on app lock")
                    if (ok) store.setAppLock(!appLock)
                }
            }
        }
    }
    SettingsSection(title = "App lock") {
        SettingsRow(
            icon = IconName.Lock,
            title = "Lock app",
            supporting = "Unlock with your fingerprint, face or screen lock",
            index = 0,
            count = 1,
            onPress = toggle,
            role = RowRole.SWITCH,
            checked = s.appLock,
            trailing = { StashSwitch(checked = s.appLock, onCheckedChange = { toggle() }, decorative = true) },
        )
    }
    if (s.appLock) {
        SettingsSection(title = "Timing") {
            SettingsRow(
                icon = IconName.Fingerprint,
                title = "Lock after leaving",
                supporting = "How long Stash can be in the background before it locks",
                index = 0,
                count = 1,
                below = {
                    StashButtonGroup(
                        items = LOCK_AFTER_ITEMS,
                        value = s.lockAfter,
                        onChange = { store.setLockAfter(it) },
                        accessibilityLabel = "Lock after leaving",
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            )
        }
    }
}

/* ───────────────────────── Backup & data ───────────────────────── */

/** Backups, export, import and the library tools. Port of `DataPage`. */
@Composable
internal fun DataPage() {
    val context = LocalContext.current
    val services = LocalStash.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val totals = rememberDbQuery(Totals()) { loadTotals() }.data
    val feedCount = rememberDbQuery(0) { listFeeds().size }.data
    var busy by remember { mutableStateOf(false) }
    val backup = services.data.backupManager

    val runTask: (suspend () -> Unit, String, String) -> Unit = { task, ok, fail ->
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    task()
                    showSnackbar(ok)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    showSnackbar(fail)
                } finally {
                    busy = false
                }
            }
        }
    }

    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        services.app.lockManager.endPicker()
        if (uri == null) {
            busy = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } ?: throw IllegalStateException("unreadable")
                val added = backup.importText(text)
                showSnackbar(if (added > 0) "Imported ${plural(added, "item")}" else "Nothing new to import")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showSnackbar("Couldn't import that file")
            } finally {
                busy = false
            }
        }
    }
    val onImport: () -> Unit = {
        if (!busy) {
            busy = true
            services.app.lockManager.beginPicker()
            try {
                pickBackup.launch(arrayOf("application/json", "text/html", "text/plain", "*/*"))
            } catch (_: Exception) {
                services.app.lockManager.endPicker()
                busy = false
            }
        }
    }

    VaultSection()

    SettingsSection(title = "Export") {
        SettingsRow(
            icon = IconName.Upload,
            title = "Export backup",
            supporting = "Everything as a Stash JSON file",
            index = 0,
            count = 2,
            onPress = { runTask({ backup.exportJson(context) }, "Backup exported", "Couldn't export the backup") },
            trailing = { Chevron() },
        )
        SettingsRow(
            icon = IconName.Bookmarks,
            title = "Export bookmarks",
            supporting = "Links as browser bookmarks HTML",
            index = 1,
            count = 2,
            onPress = { runTask({ backup.exportHtml(context) }, "Bookmarks exported", "Couldn't export bookmarks") },
            trailing = { Chevron() },
        )
    }

    SettingsSection(title = "Import") {
        SettingsRow(
            icon = IconName.Download,
            title = "Import backup",
            supporting = "Stash JSON or browser bookmarks HTML",
            index = 0,
            count = 1,
            onPress = onImport,
            trailing = { Chevron() },
        )
    }

    SettingsSection(title = "Library") {
        SettingsRow(
            icon = IconName.Link,
            title = "Check saved links",
            supporting = "Find links that no longer load",
            index = 0,
            count = 2,
            onPress = { nav.push(Route.LinksCheck) },
            trailing = { Chevron() },
        )
        SettingsRow(
            icon = IconName.Database,
            title = "Storage",
            supporting = "${plural(totals.all, "item")} · ${plural(totals.highlights, "highlight")} · ${plural(feedCount, "feed")}",
            index = 1,
            count = 2,
        )
    }
}

/** A manifest's ISO `savedAt` as epoch millis (null when unreadable). */
internal fun manifestSavedAt(m: VaultManifest.Manifest): Long? =
    runCatching { Instant.parse(m.savedAt).toEpochMilli() }.getOrNull()

/**
 * Backups that survive uninstalling (on by default). Android deletes the app's data on uninstall;
 * with this on, Stash keeps a copy in a folder the user picks and can restore it. Port of
 * `VaultSection` in `src/features/settings/pages.tsx`.
 */
@Composable
private fun VaultSection() {
    val services = LocalStash.current
    val store = services.settings
    val vault = services.data.vaultManager
    val lock = services.app.lockManager
    val s by rememberSettings()
    val vaultState by vault.state.collectAsState()
    val scope = rememberCoroutineScope()
    val on = s.vaultOn
    val uri = s.vaultUri
    // Re-render "Saved 3 min ago" once a minute while the page is open.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            tick++
        }
    }

    val restore: suspend (String) -> Unit = { from ->
        try {
            val n = vault.restoreFrom(from)
            showSnackbar(if (n > 0) "Restored ${plural(n, "item")}" else "Restored your stash")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            showSnackbar(e.message?.takeIf { it.isNotEmpty() } ?: "Couldn't restore that backup")
        }
    }

    // What to do with the next picked folder: choose it, or restore from it.
    var restoreMode by remember { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        lock.endPicker()
        if (tree == null) return@rememberLauncherForActivityResult
        val restoring = restoreMode
        scope.launch {
            val (picked, backup) = vault.inspectPickedFolder(tree)
            if (restoring) {
                if (backup == null) showSnackbar("There's no Stash backup in that folder") else restore(picked)
                return@launch
            }
            // A backup from before a reinstall: restore it first; the folder is only used after that.
            if (backup != null && uri == null) {
                val at = manifestSavedAt(backup)
                showSnackbar(
                    "Found a backup from ${at?.let { Formatters.relativeTime(it) } ?: "earlier"}",
                    StashSnackAction("Restore") {
                        scope.launch {
                            restore(picked)
                            vault.setBackupFolder(picked)
                        }
                    },
                )
                return@launch
            }
            vault.setBackupFolder(picked)
            showSnackbar("Backing up to this folder")
        }
    }
    val choose: (Boolean) -> Unit = { forRestore ->
        restoreMode = forRestore
        lock.beginPicker()
        try {
            pickFolder.launch(null)
        } catch (_: Exception) {
            lock.endPicker()
        }
    }

    val toggle: () -> Unit = {
        store.setVaultOn(!on)
        if (on) {
            showSnackbar("Backups paused. The copy already in the folder stays there.")
        } else if (uri != null) {
            scope.launch { vault.backupNow() }
        }
    }

    val count = if (on) (if (uri != null) 4 else 2) else 1
    // Read the minute tick so the relative time below refreshes.
    val now = tick.let { System.currentTimeMillis() }
    val status = when (vaultState.busy) {
        VaultManager.BusyMode.SAVING -> "Saving…"
        VaultManager.BusyMode.RESTORING -> "Restoring…"
        null -> vaultState.error ?: (s.vaultSavedAt?.let { "Saved ${Formatters.relativeTime(it, now)}" } ?: "Not saved yet")
    }

    SettingsSection(title = "Keep after uninstall") {
        SettingsRow(
            icon = IconName.Database,
            title = "Keep a copy outside the app",
            supporting = if (on) {
                "Items, notes and files are copied to a folder you choose, so reinstalling Stash can bring them back"
            } else {
                "Off: uninstalling Stash deletes everything in it"
            },
            index = 0,
            count = count,
            onPress = toggle,
            role = RowRole.SWITCH,
            checked = on,
            trailing = { StashSwitch(checked = on, onCheckedChange = { toggle() }, decorative = true) },
        )
        if (on) {
            SettingsRow(
                icon = IconName.FolderOpen,
                title = "Backup folder",
                supporting = if (uri != null) {
                    VaultManifest.folderLabel(uri)
                } else {
                    "Not chosen yet. Nothing is kept until you choose one (for example Documents)."
                },
                index = 1,
                count = count,
                trailing = {
                    StashButton(
                        onClick = { choose(false) },
                        label = if (uri != null) "Change" else "Choose",
                        variant = if (uri != null) StashButtonVariant.TEXT else StashButtonVariant.FILLED,
                        size = ButtonSizeName.S,
                        height = 40.dp,
                    )
                },
            )
        }
        if (on && uri != null) {
            SettingsRow(
                icon = IconName.CloudDone,
                title = "Last backup",
                supporting = status,
                index = 2,
                count = count,
                trailing = {
                    StashButton(
                        onClick = { scope.launch { vault.backupNow() } },
                        label = "Back up now",
                        variant = StashButtonVariant.TEXT,
                        size = ButtonSizeName.S,
                        height = 40.dp,
                    )
                },
            )
            SettingsRow(
                icon = IconName.History,
                title = "Restore from a backup",
                supporting = "Brings back items from a Stash backup folder. Nothing here is deleted.",
                index = 3,
                count = count,
                onPress = { choose(true) },
                trailing = { Chevron() },
            )
        }
    }
}

/* ───────────────────────── About ───────────────────────── */

private data class Credit(val icon: IconName, val title: String, val detail: String, val url: String)

/** Third-party work Stash ships or relies on, with the license each is used under. */
private val CREDITS = listOf(
    Credit(IconName.Title, "Google Sans Flex", "Typeface by the Google Sans Flex Authors · SIL Open Font License 1.1", "https://github.com/googlefonts/googlesans-flex"),
    Credit(IconName.Apps, "Material Symbols", "Icons by Google · Apache License 2.0", "https://github.com/google/material-design-icons"),
    Credit(IconName.Palette, "Material 3 Expressive", "Shapes (ported from AndroidX) and Material Color Utilities by Google · Apache License 2.0", "https://github.com/material-foundation/material-color-utilities"),
    Credit(IconName.PictureAsPdf, "PDF.js", "PDF viewer by Mozilla · Apache License 2.0", "https://github.com/mozilla/pdf.js"),
    Credit(IconName.Public, "Site icons", "Website icons come from Google's favicon service", "https://www.google.com/s2/favicons?domain=github.com"),
    Credit(
        IconName.Code,
        "Open-source libraries",
        "Jetpack Compose, Material 3, AndroidX, Kotlin coroutines and serialization, OkHttp, WebKit · Apache 2.0, by their authors",
        "https://github.com/dixith-cxde/stash/blob/main/app/build.gradle.kts",
    ),
    Credit(IconName.Description, "Stash", "Source code · CC BY-NC-SA 4.0", UpdateManager.SOURCE_URL),
)

/** Version, updates and credits. Port of `AboutPage`. */
@Composable
internal fun AboutPage() {
    val context = LocalContext.current
    val appName = remember {
        context.applicationInfo.loadLabel(context.packageManager).toString().ifEmpty { "Stash" }
    }
    val build = UpdateManager.buildNumber
    SettingsSection(title = "App") {
        SettingsRow(
            icon = IconName.Info,
            title = appName,
            supporting = "Version ${UpdateManager.appVersion}${if (build != 0) " (build $build)" else ""}",
            index = 0,
            count = 2,
        )
        SettingsRow(
            icon = IconName.Bookmark,
            title = "Made to read & remember",
            supporting = "Local-only: your stash never leaves this phone",
            index = 1,
            count = 2,
        )
    }
    SettingsSection(title = "Updates") {
        UpdateRow(index = 0, count = 2)
        SettingsRow(
            icon = IconName.History,
            title = "Release history",
            supporting = "Every version and what changed",
            index = 1,
            count = 2,
            onPress = { openWebLink(context, UpdateManager.RELEASES_URL) },
            trailing = { Chevron(external = true) },
        )
    }
    SettingsSection(title = "Credits & licenses") {
        CREDITS.forEachIndexed { i, c ->
            SettingsRow(
                icon = c.icon,
                title = c.title,
                supporting = c.detail,
                index = i,
                count = CREDITS.size,
                onPress = { openWebLink(context, c.url) },
                trailing = { Chevron(external = true) },
            )
        }
    }
}

private enum class CheckState { IDLE, CHECKING, LATEST, FAILED }

/** Just the "What's new" part of a release body (the install notes are for the web page). */
private fun releaseNotes(body: String): String =
    body.split(Regex("""\n## Install""", RegexOption.IGNORE_CASE))[0].trim()

/** Check GitHub Releases for a newer version; when there is one, tap to download and install it in-app. */
@Composable
private fun UpdateRow(index: Int, count: Int) {
    val colors = StashTheme.colors
    val updates = LocalStash.current.app.updateManager
    val scope = rememberCoroutineScope()
    // Opening About looks once, so an update shows without an extra tap.
    var state by remember { mutableStateOf(CheckState.CHECKING) }
    var update by remember { mutableStateOf<Release?>(null) }

    suspend fun look() {
        try {
            val r = updates.findUpdate()
            update = r
            state = if (r != null) CheckState.IDLE else CheckState.LATEST
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            state = CheckState.FAILED
        }
    }
    LaunchedEffect(Unit) { look() }
    val check: () -> Unit = {
        if (state != CheckState.CHECKING) {
            state = CheckState.CHECKING
            scope.launch { look() }
        }
    }

    val dl by updates.state.collectAsState()
    val up = update
    val busy = up != null && dl.version == up.version && dl.phase != UpdatePhase.IDLE
    val pct = dl.progress?.let { Math.round(it * 100) }

    val supporting = when {
        busy -> when (dl.phase) {
            UpdatePhase.DOWNLOADING -> if (pct == null) "Downloading…" else "Downloading · $pct%"
            UpdatePhase.PERMISSION -> "Allow \"Install unknown apps\" for Stash, then come back"
            UpdatePhase.INSTALLING -> "Installing… confirm in the Android prompt"
            UpdatePhase.FAILED ->
                "${if (dl.path != null) "Install" else "Download"} failed${dl.error?.let { " ($it)" } ?: ""} · tap to try again"
            else -> if (dl.cancelled) "Install cancelled · tap to install" else "Downloaded · tap to install"
        }
        up != null -> "Version ${up.version} is ready · tap to download and install"
        state == CheckState.CHECKING -> "Checking…"
        state == CheckState.LATEST -> "You have the latest version"
        state == CheckState.FAILED -> "Couldn't reach GitHub · tap to try again"
        else -> "Tap to check for a newer version"
    }
    val spinning = state == CheckState.CHECKING ||
        (busy && (dl.phase == UpdatePhase.DOWNLOADING || dl.phase == UpdatePhase.INSTALLING))
    val notes = up?.notes?.trim().orEmpty()

    SettingsRow(
        icon = if (up != null) IconName.Download else IconName.CloudDone,
        title = if (up != null) "Update available" else "Check for updates",
        supporting = supporting,
        index = index,
        count = count,
        onPress = {
            if (up != null) scope.launch { updates.installRelease(up) } else check()
        },
        trailing = {
            if (spinning) {
                StashLoadingIndicator(
                    size = 28.dp,
                    contentDescription = if (busy) {
                        if (dl.phase == UpdatePhase.INSTALLING) "Installing" else "Downloading"
                    } else {
                        "Checking"
                    },
                )
            } else {
                Chevron()
            }
        },
        below = if ((busy && dl.phase == UpdatePhase.DOWNLOADING) || notes.isNotEmpty()) {
            {
                if (busy && dl.phase == UpdatePhase.DOWNLOADING) {
                    WavyProgressBar(
                        value = dl.progress ?: 0f,
                        wavy = true,
                        accessibilityLabel = "Update download",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (notes.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceContainerHigh)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        CaptureMarkdownPreview(markdown = releaseNotes(notes))
                    }
                }
            }
        } else {
            null
        },
    )
}

/* ───────────────────────── Registry ───────────────────────── */

/** One Settings category (port of `SETTINGS_SECTIONS` in `src/features/settings/pages.tsx`). */
internal enum class SettingsSectionKey(
    val key: String,
    val title: String,
    val icon: IconName,
    val intro: String,
) {
    APPEARANCE("appearance", "Appearance", IconName.Palette, "How Stash looks: light or dark, and its colors."),
    READING("reading", "Reading & feeds", IconName.MenuBook, "How articles open, and when feeds tell you about new posts."),
    PRIVACY("privacy", "Privacy", IconName.Lock, "Keep Stash locked behind your fingerprint, face or screen lock."),
    DATA("data", "Backup & data", IconName.Database, "Keep your stash safe, move it in or out, and tidy it up."),
    ABOUT("about", "About", IconName.Info, "Version, updates, and the work Stash is built on."),
    ;

    companion object {
        fun fromKey(key: String?): SettingsSectionKey = entries.firstOrNull { it.key == key } ?: APPEARANCE
    }
}

/** The page for a section. */
@Composable
internal fun SettingsSectionKey.Page() {
    when (this) {
        SettingsSectionKey.APPEARANCE -> AppearancePage()
        SettingsSectionKey.READING -> ReadingPage()
        SettingsSectionKey.PRIVACY -> PrivacyPage()
        SettingsSectionKey.DATA -> DataPage()
        SettingsSectionKey.ABOUT -> AboutPage()
    }
}
