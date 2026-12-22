package app.stash.bookmarks

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import app.stash.bookmarks.native.ACTION_SAVE_TEXT
import app.stash.bookmarks.native.EXTRA_SAVE_TEXT
import app.stash.bookmarks.native.QuickSaveQueue
import app.stash.bookmarks.native.UpdateInstaller
import app.stash.bookmarks.security.LockScreenOverlay
import app.stash.bookmarks.state.IncomingFile
import app.stash.bookmarks.state.IncomingSharePayload
import app.stash.bookmarks.state.IntentEvent
import app.stash.bookmarks.state.StashLog
import app.stash.bookmarks.state.ThemeMode
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val stashApp: StashApplication
        get() = application as StashApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycleScope.launch {
            QuickSaveQueue.events.collect {
                stashApp.intentEventBus.emit(IntentEvent.QuickSavePending)
            }
        }

        handleIntent(intent)

        setContent {
            StashAppRoot(app = stashApp)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        UpdateInstaller.pendingConfirm?.let { confirm ->
            UpdateInstaller.pendingConfirm = null
            val ok = runCatching { startActivity(confirm) }
                .onFailure { StashLog.devWarn(TAG, "Failed to launch pending update confirm", it) }
                .isSuccess
            stashApp.updateManager.onConfirmLaunched(ok)
        }
        val prefs = getSharedPreferences(QuickSaveQueue.PREFS, MODE_PRIVATE)
        if (prefs.contains(QuickSaveQueue.KEY)) {
            stashApp.intentEventBus.emit(IntentEvent.QuickSavePending)
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            ACTION_SAVE_TEXT -> {
                val text = intent.getStringExtra(EXTRA_SAVE_TEXT)?.trim()
                intent.removeExtra(EXTRA_SAVE_TEXT)
                intent.action = Intent.ACTION_MAIN
                if (!text.isNullOrEmpty()) {
                    stashApp.intentEventBus.emit(IntentEvent.ProcessText(text))
                }
            }
            Intent.ACTION_PROCESS_TEXT -> {
                val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim()
                intent.removeExtra(Intent.EXTRA_PROCESS_TEXT)
                intent.action = Intent.ACTION_MAIN
                if (!text.isNullOrEmpty()) {
                    stashApp.intentEventBus.emit(IntentEvent.ProcessText(text))
                }
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data
                intent.data = null
                intent.action = Intent.ACTION_MAIN
                if (data != null && data.scheme == "stash") {
                    stashApp.intentEventBus.emit(IntentEvent.DeepLink(data.toString()))
                }
            }
            Intent.ACTION_SEND -> {
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
                val streamUri = parcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                val files = listOfNotNull(streamUri?.let { resolveIncomingFile(it) })
                intent.removeExtra(Intent.EXTRA_TEXT)
                intent.removeExtra(Intent.EXTRA_SUBJECT)
                intent.removeExtra(Intent.EXTRA_STREAM)
                intent.action = Intent.ACTION_MAIN
                if (!text.isNullOrBlank() || files.isNotEmpty()) {
                    stashApp.intentEventBus.emit(
                        IntentEvent.Share(
                            IncomingSharePayload(
                                text = text,
                                files = files,
                                sourceApp = subject,
                            ),
                        ),
                    )
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
                val uris = parcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                val files = uris.mapNotNull { resolveIncomingFile(it) }
                intent.removeExtra(Intent.EXTRA_TEXT)
                intent.removeExtra(Intent.EXTRA_SUBJECT)
                intent.removeExtra(Intent.EXTRA_STREAM)
                intent.action = Intent.ACTION_MAIN
                if (!text.isNullOrBlank() || files.isNotEmpty()) {
                    stashApp.intentEventBus.emit(
                        IntentEvent.Share(
                            IncomingSharePayload(
                                text = text,
                                files = files,
                                sourceApp = subject,
                            ),
                        ),
                    )
                }
            }
        }
    }

    private fun resolveIncomingFile(uri: Uri): IncomingFile? {
        return try {
            val mimeType = contentResolver.getType(uri)
            var fileName: String? = null
            var size: Long? = null
            if (uri.scheme == "content") {
                contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) fileName = cursor.getString(nameIdx)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                    }
                }
            } else if (uri.scheme == "file") {
                fileName = uri.lastPathSegment
            }
            IncomingFile(
                path = uri.toString(),
                mimeType = mimeType,
                fileName = fileName,
                size = size,
            )
        } catch (e: Exception) {
            StashLog.devWarn(TAG, "Failed to inspect shared URI", e)
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun <T : android.os.Parcelable> parcelableExtra(intent: Intent, name: String, clazz: Class<T>): T? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(name, clazz)
        } else {
            intent.getParcelableExtra(name)
        }
    }

    @Suppress("DEPRECATION")
    private fun <T : android.os.Parcelable> parcelableArrayListExtra(
        intent: Intent,
        name: String,
        clazz: Class<T>,
    ): ArrayList<T>? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(name, clazz)
        } else {
            intent.getParcelableArrayListExtra(name)
        }
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}

@Composable
private fun StashAppRoot(app: StashApplication) {
    val settings by app.settingsStore.state.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NavRoot(modifier = Modifier.fillMaxSize())
            LockScreenOverlay(
                lockManager = app.lockManager,
                settingsStore = app.settingsStore,
            )
        }
    }
}

/**
 * Placeholder navigation root for Wave 1; Wave 2 wires StashTheme, tabs, and detail routes here.
 */
@Composable
fun NavRoot(modifier: Modifier = Modifier) {
    Surface(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Stash",
                style = MaterialTheme.typography.headlineMedium,
            )
        }
    }
}
