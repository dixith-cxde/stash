package app.stash.bookmarks.security

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.stash.bookmarks.BuildConfig
import app.stash.bookmarks.native.UpdateInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class Release(
    val version: String,
    val notes: String,
    val apkUrl: String?,
    val pageUrl: String,
    val date: String?,
)

enum class UpdatePhase {
    IDLE,
    DOWNLOADING,
    PERMISSION,
    READY,
    INSTALLING,
    FAILED,
}

data class UpdateState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val progress: Float? = null,
    val version: String? = null,
    val path: String? = null,
    val error: String? = null,
    val cancelled: Boolean = false,
)

@Serializable
private data class GhAsset(
    val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
)

@Serializable
private data class GhRelease(
    @SerialName("tag_name") val tagName: String,
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    @SerialName("published_at") val publishedAt: String? = null,
    val assets: List<GhAsset> = emptyList(),
)

/**
 * App updates from GitHub Releases. Compares the newest tag with its own version and,
 * on request, downloads the signed APK (with progress) and installs it via PackageInstaller.
 */
class UpdateManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val json = Json { ignoreUnknownKeys = true }

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    @Volatile
    private var starting = false

    private var permissionObserver: DefaultLifecycleObserver? = null

    private val installListener = UpdateInstaller.Listener { status, message, confirm ->
        when {
            status == "confirm" && confirm != null -> {
                val inForeground = ProcessLifecycleOwner.get().lifecycle.currentState
                    .isAtLeast(Lifecycle.State.RESUMED)
                if (inForeground) {
                    val started = runCatching {
                        appContext.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.isSuccess
                    if (started) {
                        _state.update { it.copy(phase = UpdatePhase.INSTALLING, error = null) }
                    } else {
                        _state.update {
                            it.copy(phase = UpdatePhase.FAILED, error = "Couldn't show the install prompt")
                        }
                    }
                } else {
                    UpdateInstaller.pendingConfirm = confirm
                    _state.update { it.copy(phase = UpdatePhase.INSTALLING, error = null) }
                }
            }
            status == "success" -> _state.update {
                it.copy(phase = UpdatePhase.IDLE, path = null, cancelled = false, error = null)
            }
            status == "cancelled" -> _state.update {
                it.copy(phase = UpdatePhase.READY, cancelled = true)
            }
            else -> _state.update {
                it.copy(phase = UpdatePhase.FAILED, error = message ?: "Install failed")
            }
        }
    }

    init {
        UpdateInstaller.listener = installListener
    }

    suspend fun latestRelease(): Release = withContext(Dispatchers.IO) {
        val conn = (URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            connectTimeout = 15_000
            readTimeout = 15_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("GitHub answered $code")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val r = json.decodeFromString(GhRelease.serializer(), body)
            // The release APK, never the debug one published beside it for phone tests.
            val apk = r.assets.firstOrNull { a ->
                val n = a.name.lowercase()
                n.endsWith(".apk") && !n.endsWith("-debug.apk")
            }
            Release(
                version = r.tagName.replace(Regex("^v", RegexOption.IGNORE_CASE), ""),
                notes = r.body.orEmpty(),
                apkUrl = apk?.browserDownloadUrl,
                pageUrl = r.htmlUrl,
                date = r.publishedAt,
            )
        } finally {
            conn.disconnect()
        }
    }

    suspend fun findUpdate(): Release? {
        val release = latestRelease()
        return if (isNewer(release.version, appVersion)) release else null
    }

    /** Daily quiet check at startup. Errors are swallowed: being offline is normal. */
    suspend fun dailyUpdateCheck(): Release? {
        if (BuildConfig.DEBUG) return null
        return try {
            val last = prefs.getLong(KEY_LAST_CHECK, 0L)
            val now = System.currentTimeMillis()
            if (now - last < DAY_MS) return null
            prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
            findUpdate()
        } catch (_: Exception) {
            null
        }
    }

    suspend fun installRelease(release: Release) {
        val current = _state.value
        if (current.phase == UpdatePhase.DOWNLOADING) return
        val apkUrl = release.apkUrl
        if (apkUrl == null) {
            _state.value = UpdateState(
                phase = UpdatePhase.FAILED,
                version = release.version,
                error = "This release has no APK to install",
            )
            return
        }
        if (current.path != null && current.version == release.version && File(current.path).exists()) {
            installDownloaded()
            return
        }
        _state.value = UpdateState(
            phase = UpdatePhase.DOWNLOADING,
            progress = 0f,
            version = release.version,
            path = null,
            error = null,
            cancelled = false,
        )
        try {
            val path = downloadApk(apkUrl, "stash-${release.version}.apk")
            _state.update { it.copy(phase = UpdatePhase.READY, progress = 1f, path = path) }
        } catch (e: Exception) {
            _state.update {
                it.copy(phase = UpdatePhase.FAILED, progress = null, error = e.message ?: "Download failed")
            }
            return
        }
        installDownloaded()
    }

    suspend fun installDownloaded() {
        val current = _state.value
        val path = current.path ?: return
        if (starting || current.phase == UpdatePhase.DOWNLOADING) return

        val pm = appContext.packageManager
        if (!pm.canRequestPackageInstalls()) {
            _state.update { it.copy(phase = UpdatePhase.PERMISSION) }
            watchForPermissionReturn()
            appContext.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }

        val file = File(path)
        if (!file.exists()) {
            _state.update { it.copy(phase = UpdatePhase.FAILED, error = "The update file is gone; download it again") }
            return
        }

        val archiveInfo = pm.getPackageArchiveInfo(file.absolutePath, 0)
        if (archiveInfo?.packageName != appContext.packageName) {
            file.delete()
            _state.update { it.copy(phase = UpdatePhase.FAILED, error = "This file is not a Stash update") }
            return
        }

        UpdateInstaller.listener = installListener
        _state.update { it.copy(phase = UpdatePhase.INSTALLING, cancelled = false, error = null) }
        starting = true
        try {
            withContext(Dispatchers.IO) {
                try {
                    UpdateInstaller.install(appContext, file)
                } catch (_: Exception) {
                    val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.updates", file)
                    appContext.startActivity(
                        Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    _state.update { it.copy(phase = UpdatePhase.READY) }
                }
            }
        } catch (e: Exception) {
            _state.update { it.copy(phase = UpdatePhase.FAILED, error = e.message ?: "Couldn't start the install") }
        } finally {
            starting = false
        }
    }

    fun onConfirmLaunched(succeeded: Boolean) {
        if (succeeded) {
            _state.update { it.copy(phase = UpdatePhase.INSTALLING, error = null) }
        } else {
            _state.update {
                it.copy(phase = UpdatePhase.FAILED, error = "Couldn't show the install prompt")
            }
        }
    }

    private fun watchForPermissionReturn() {
        mainHandler.post {
            val lifecycle = ProcessLifecycleOwner.get().lifecycle
            permissionObserver?.let { lifecycle.removeObserver(it) }
            val observer = object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    lifecycle.removeObserver(this)
                    permissionObserver = null
                    val allowed = runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
                    if (allowed) {
                        scope.launch { installDownloaded() }
                    } else {
                        _state.update { it.copy(phase = UpdatePhase.READY) }
                    }
                }
            }
            permissionObserver = observer
            lifecycle.addObserver(observer)
        }
    }

    private suspend fun downloadApk(urlString: String, name: String): String = withContext(Dispatchers.IO) {
        val dir = File(appContext.cacheDir, "updates")
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        val part = File(dir, "${out.name}.part")
        try {
            var currentUrl = URL(urlString)
            checkUpdateUrl(currentUrl)
            var conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            var hops = 0
            while (conn.responseCode in 300..399 && hops++ < 5) {
                val next = conn.getHeaderField("Location") ?: break
                conn.disconnect()
                currentUrl = URL(currentUrl, next)
                checkUpdateUrl(currentUrl)
                conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                }
            }
            if (conn.responseCode != 200) {
                conn.disconnect()
                throw IllegalStateException("Download failed (${conn.responseCode})")
            }
            val total = conn.contentLengthLong
            var received = 0L
            var lastSent = -1L
            conn.inputStream.use { input ->
                FileOutputStream(part).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        received += n
                        val step = if (total > 0) received * 100 / total else received / (256 * 1024)
                        if (step != lastSent) {
                            lastSent = step
                            val p = if (total > 0) (received.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                            _state.update { it.copy(progress = p) }
                        }
                    }
                }
            }
            conn.disconnect()
            if (total > 0 && received != total) throw IllegalStateException("Download was cut off")
            if (!part.renameTo(out)) throw IllegalStateException("Could not save the update")
            out.absolutePath
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }

    private fun checkUpdateUrl(url: URL) {
        if (url.protocol != "https" || url.host !in UPDATE_HOSTS) {
            throw IllegalStateException("Updates only download from GitHub")
        }
    }

    companion object {
        const val REPO = "dixith-cxde/stash"
        const val RELEASES_URL = "https://github.com/$REPO/releases"
        const val SOURCE_URL = "https://github.com/$REPO"
        val appVersion: String = BuildConfig.VERSION_NAME
        val buildNumber: Int = BuildConfig.VERSION_CODE

        private const val PREFS_NAME = "stash.updates"
        private const val KEY_LAST_CHECK = "updates.lastCheck"
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private val UPDATE_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
        )

        /** True when version `a` is newer than `b` (dotted numbers, missing parts count as 0). */
        fun isNewer(a: String, b: String): Boolean {
            val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(pa.size, pb.size)
            for (i in 0 until maxLen) {
                val d = (pa.getOrElse(i) { 0 }) - (pb.getOrElse(i) { 0 })
                if (d != 0) return d > 0
            }
            return false
        }
    }
}
