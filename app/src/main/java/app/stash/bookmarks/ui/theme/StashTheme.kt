@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.stash.bookmarks.state.ColorSource
import app.stash.bookmarks.state.ThemeMode

val LocalIsDark = staticCompositionLocalOf { false }
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * Root Material 3 Expressive theme for Stash, mirroring `src/theme/AppTheme.tsx`.
 *
 * Uses native `MaterialExpressiveTheme`:
 * - Default seed `#79D0FD` via TonalSpot (2021 spec), NOT SchemeExpressive.
 * - Android 12+ wallpaper dynamic colors via `dynamicDarkColorScheme` / `dynamicLightColorScheme`
 *   when [colorSource] is [ColorSource.WALLPAPER].
 * - Custom seed colors via TonalSpot (2021) when [colorSource] is [ColorSource.SEED].
 * - `MotionScheme.expressive()` by default, swapping to `MotionScheme.standard()` when reduced
 *   motion is enabled (respects system ANIMATOR_DURATION_SCALE == 0).
 */
@Composable
fun StashTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    colorSource: ColorSource = ColorSource.STASH,
    seedColor: String? = null,
    reducedMotionOverride: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var foregroundTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                foregroundTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val colorScheme = remember(colorSource, seedColor, dark, foregroundTick) {
        when (colorSource) {
            ColorSource.WALLPAPER -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                } else {
                    if (dark) PaletteEngine.STASH_DARK_SCHEME else PaletteEngine.STASH_LIGHT_SCHEME
                }
            }
            ColorSource.SEED -> {
                val seed = seedColor?.takeIf { it.isNotBlank() } ?: PaletteEngine.DEFAULT_SEED
                runCatching { PaletteEngine.seedPalette(seed, dark).toColorScheme() }
                    .getOrElse { if (dark) PaletteEngine.STASH_DARK_SCHEME else PaletteEngine.STASH_LIGHT_SCHEME }
            }
            ColorSource.STASH -> {
                if (dark) PaletteEngine.STASH_DARK_SCHEME else PaletteEngine.STASH_LIGHT_SCHEME
            }
        }
    }

    val reducedMotion = reducedMotionOverride ?: remember(context, foregroundTick) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    val motionScheme = if (reducedMotion) MotionScheme.standard() else MotionScheme.expressive()

    CompositionLocalProvider(
        LocalIsDark provides dark,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            shapes = StashShapes,
            typography = StashTypography,
            content = content,
        )
    }
}

object StashTheme {
    val colors: ColorScheme
        @Composable
        @ReadOnlyComposable
        get() = MaterialTheme.colorScheme

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalIsDark.current

    val isReducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReducedMotion.current
}
