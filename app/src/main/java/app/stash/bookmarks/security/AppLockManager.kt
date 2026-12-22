package app.stash.bookmarks.security

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.stash.bookmarks.state.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * App lock: Android's own biometric prompt (fingerprint or face), falling back to the
 * device's PIN, pattern or password. Stash never sees or stores any of it.
 */
class AppLockManager(
    context: Context,
    private val settingsStore: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _locked = MutableStateFlow(canLock(appContext) && settingsStore.current.appLock)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private val _authenticating = MutableStateFlow(false)
    val authenticating: StateFlow<Boolean> = _authenticating.asStateFlow()

    private var backgroundAt: Long? = null
    private var lastAuthEnd: Long = 0L
    private val pickers = AtomicInteger(0)
    private var watcherInstalled = false

    fun canLock(context: Context = appContext): Boolean {
        return try {
            val manager = BiometricManager.from(context)
            manager.canAuthenticate(ALLOWED_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    suspend fun authenticate(
        activity: FragmentActivity,
        promptMessage: String = "Unlock Stash",
    ): Boolean {
        if (!canLock(activity) || _authenticating.value) return false
        _authenticating.value = true
        return try {
            suspendCancellableCoroutine { cont ->
                val executor = ContextCompat.getMainExecutor(activity)
                val prompt = BiometricPrompt(
                    activity,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (cont.isActive) cont.resume(false)
                        }

                        override fun onAuthenticationFailed() {
                            // Keep prompt open for retry until user cancels or succeeds.
                        }
                    },
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(promptMessage)
                    .setSubtitle("Use your fingerprint, face or screen lock")
                    .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
                    .setConfirmationRequired(false)
                    .build()
                mainHandler.post {
                    runCatching { prompt.authenticate(info) }
                        .onFailure { if (cont.isActive) cont.resume(false) }
                }
                cont.invokeOnCancellation {
                    mainHandler.post { runCatching { prompt.cancelAuthentication() } }
                }
            }
        } finally {
            lastAuthEnd = System.currentTimeMillis()
            _authenticating.value = false
        }
    }

    suspend fun unlock(activity: FragmentActivity) {
        if (authenticate(activity)) {
            _locked.value = false
        }
    }

    /**
     * Runs a system picker (files, photos) without locking when it returns: the picker takes
     * the app to the background, but the person never left Stash.
     */
    suspend fun <T> keepUnlocked(open: suspend () -> T): T {
        beginPicker()
        return try {
            open()
        } finally {
            endPicker()
        }
    }

    fun beginPicker() {
        pickers.incrementAndGet()
    }

    fun endPicker() {
        mainHandler.postDelayed({ pickers.updateAndGet { (it - 1).coerceAtLeast(0) } }, 1000L)
    }

    fun lockNow() {
        if (settingsStore.current.appLock && canLock()) {
            _locked.value = true
        }
    }

    fun installLockWatcher() {
        if (watcherInstalled) return
        watcherInstalled = true
        mainHandler.post {
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                object : DefaultLifecycleObserver {
                    override fun onStop(owner: LifecycleOwner) {
                        val settings = settingsStore.current
                        if (!settings.appLock) return
                        if (_authenticating.value || pickers.get() > 0) return
                        backgroundAt = System.currentTimeMillis()
                        if (settings.lockAfter == 0) {
                            _locked.value = true
                        }
                    }

                    override fun onStart(owner: LifecycleOwner) {
                        val settings = settingsStore.current
                        if (!settings.appLock) return
                        val bg = backgroundAt ?: return
                        val now = System.currentTimeMillis()
                        val away = now - bg
                        backgroundAt = null
                        if (now - lastAuthEnd < 1500L) return
                        if (away >= settings.lockAfter * 1000L) {
                            _locked.value = true
                        }
                    }
                },
            )
        }
    }

    companion object {
        private const val ALLOWED_AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }
}
