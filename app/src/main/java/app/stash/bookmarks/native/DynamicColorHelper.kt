package app.stash.bookmarks.native

import android.content.Context
import android.os.Build

data class DynamicColorsResult(
    val seedHex: String?,
    val roles: Map<String, String>,
)

object DynamicColorHelper {
    private val DYNAMIC_ROLES = listOf(
        "primary", "onPrimary", "primaryContainer", "onPrimaryContainer",
        "secondary", "onSecondary", "secondaryContainer", "onSecondaryContainer",
        "tertiary", "onTertiary", "tertiaryContainer", "onTertiaryContainer",
        "error", "onError", "errorContainer", "onErrorContainer",
        "background", "onBackground", "surface", "onSurface", "surfaceVariant", "onSurfaceVariant",
        "surfaceBright", "surfaceDim", "surfaceContainerLowest", "surfaceContainerLow",
        "surfaceContainer", "surfaceContainerHigh", "surfaceContainerHighest",
        "outline", "outlineVariant",
        "primaryFixed", "primaryFixedDim", "onPrimaryFixed", "onPrimaryFixedVariant",
        "secondaryFixed", "secondaryFixedDim", "onSecondaryFixed", "onSecondaryFixedVariant",
        "tertiaryFixed", "tertiaryFixedDim", "onTertiaryFixed", "onTertiaryFixedVariant",
    )

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /**
     * Wallpaper-based dynamic color (Android 12+). Returns `seedHex` (the system accent) and, on
     * Android 14+, every color role the platform exposes as `system_<role>_<light|dark>`,
     * keyed by camelCase role name. Null below API 31.
     */
    fun getDynamicColors(context: Context, dark: Boolean): DynamicColorsResult? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val res = context.resources

        fun colorHex(name: String): String? {
            @Suppress("DiscouragedApi")
            val id = res.getIdentifier(name, "color", "android")
            if (id == 0) return null
            return String.format("#%06X", 0xFFFFFF and context.getColor(id))
        }

        val seedHex = colorHex("system_accent1_500")
        val roles = mutableMapOf<String, String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val suffix = if (dark) "_dark" else "_light"
            for (role in DYNAMIC_ROLES) {
                val snake = role.replace(Regex("([A-Z])"), "_$1").lowercase()
                (colorHex("system_$snake$suffix") ?: colorHex("system_$snake"))?.let { roles[role] = it }
            }
        }
        return DynamicColorsResult(seedHex = seedHex, roles = roles)
    }
}
