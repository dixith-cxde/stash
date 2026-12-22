package app.stash.bookmarks.data.vault

import app.stash.bookmarks.BuildConfig
import app.stash.bookmarks.state.ColorSource
import app.stash.bookmarks.state.HomeLayout
import app.stash.bookmarks.state.SettingsStore
import app.stash.bookmarks.state.ThemeMode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * [VaultSettingsBridge] implementation backed by [SettingsStore].
 */
class SettingsStoreVaultBridge(
    private val store: SettingsStore,
    override val appVersion: String = BuildConfig.VERSION_NAME,
) : VaultSettingsBridge {
    override val vaultOn: Boolean get() = store.current.vaultOn
    override val vaultUri: String? get() = store.current.vaultUri
    override val vaultSavedAt: Long? get() = store.current.vaultSavedAt

    override fun setVaultOn(on: Boolean) = store.setVaultOn(on)
    override fun setVaultUri(uri: String?) = store.setVaultUri(uri)
    override fun setVaultSavedAt(at: Long?) = store.setVaultSavedAt(at)

    override fun exportRestorableSettings(): Map<String, JsonElement> {
        val s = store.current
        return linkedMapOf(
            "colorSource" to JsonPrimitive(s.colorSource.key),
            "seedColor" to (s.seedColor?.let { JsonPrimitive(it) } ?: JsonNull),
            "themeMode" to JsonPrimitive(s.themeMode.key),
            "homeLayout" to JsonPrimitive(s.homeLayout.key),
            "readerMode" to JsonPrimitive(s.readerMode),
        )
    }

    override fun applyRestorableSettings(settings: Map<String, JsonElement>) {
        (settings["colorSource"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.let { raw ->
            ColorSource.entries.firstOrNull { it.key == raw }?.let(store::setColorSource)
        }
        if ("seedColor" in settings) {
            when (val seed = settings["seedColor"]) {
                is JsonNull -> store.setSeedColor(null)
                is JsonPrimitive -> if (seed.isString) store.setSeedColor(seed.content)
                else -> Unit
            }
        }
        (settings["themeMode"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.let { raw ->
            ThemeMode.entries.firstOrNull { it.key == raw }?.let(store::setThemeMode)
        }
        (settings["homeLayout"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.let { raw ->
            HomeLayout.entries.firstOrNull { it.key == raw }?.let(store::setHomeLayout)
        }
        (settings["readerMode"] as? JsonPrimitive)?.booleanOrNull?.let(store::setReaderMode)
    }
}
