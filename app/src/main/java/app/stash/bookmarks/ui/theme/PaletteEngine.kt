package app.stash.bookmarks.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.util.concurrent.ConcurrentHashMap

/**
 * Full 49 Material color roles as ARGB ints + Compose Colors.
 * Mirrors `ColorRoles` in `src/theme/palette.ts`.
 */
data class ColorRoles(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val inversePrimary: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val onTertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val background: Int,
    val onBackground: Int,
    val surface: Int,
    val onSurface: Int,
    val surfaceVariant: Int,
    val onSurfaceVariant: Int,
    val surfaceTint: Int,
    val inverseSurface: Int,
    val inverseOnSurface: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val outline: Int,
    val outlineVariant: Int,
    val scrim: Int,
    val shadow: Int,
    val surfaceBright: Int,
    val surfaceDim: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
    val surfaceContainerLow: Int,
    val surfaceContainerLowest: Int,
    val primaryFixed: Int,
    val primaryFixedDim: Int,
    val onPrimaryFixed: Int,
    val onPrimaryFixedVariant: Int,
    val secondaryFixed: Int,
    val secondaryFixedDim: Int,
    val onSecondaryFixed: Int,
    val onSecondaryFixedVariant: Int,
    val tertiaryFixed: Int,
    val tertiaryFixedDim: Int,
    val onTertiaryFixed: Int,
    val onTertiaryFixedVariant: Int,
) {
    fun toColorScheme(): ColorScheme = ColorScheme(
        primary = Color(primary),
        onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer),
        onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(inversePrimary),
        secondary = Color(secondary),
        onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer),
        onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary),
        onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer),
        onTertiaryContainer = Color(onTertiaryContainer),
        background = Color(background),
        onBackground = Color(onBackground),
        surface = Color(surface),
        onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant),
        onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(surfaceTint),
        inverseSurface = Color(inverseSurface),
        inverseOnSurface = Color(inverseOnSurface),
        error = Color(error),
        onError = Color(onError),
        errorContainer = Color(errorContainer),
        onErrorContainer = Color(onErrorContainer),
        outline = Color(outline),
        outlineVariant = Color(outlineVariant),
        scrim = Color(scrim),
        surfaceBright = Color(surfaceBright),
        surfaceDim = Color(surfaceDim),
        surfaceContainer = Color(surfaceContainer),
        surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest),
        surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainerLowest = Color(surfaceContainerLowest),
        primaryFixed = Color(primaryFixed),
        primaryFixedDim = Color(primaryFixedDim),
        onPrimaryFixed = Color(onPrimaryFixed),
        onPrimaryFixedVariant = Color(onPrimaryFixedVariant),
        secondaryFixed = Color(secondaryFixed),
        secondaryFixedDim = Color(secondaryFixedDim),
        onSecondaryFixed = Color(onSecondaryFixed),
        onSecondaryFixedVariant = Color(onSecondaryFixedVariant),
        tertiaryFixed = Color(tertiaryFixed),
        tertiaryFixedDim = Color(tertiaryFixedDim),
        onTertiaryFixed = Color(onTertiaryFixed),
        onTertiaryFixedVariant = Color(onTertiaryFixedVariant),
    )

    fun roleHex(role: String): String = ColorUtils.hexFromArgb(roleArgb(role))

    fun roleArgb(role: String): Int = when (role) {
        "primary" -> primary
        "onPrimary" -> onPrimary
        "primaryContainer" -> primaryContainer
        "onPrimaryContainer" -> onPrimaryContainer
        "inversePrimary" -> inversePrimary
        "secondary" -> secondary
        "onSecondary" -> onSecondary
        "secondaryContainer" -> secondaryContainer
        "onSecondaryContainer" -> onSecondaryContainer
        "tertiary" -> tertiary
        "onTertiary" -> onTertiary
        "tertiaryContainer" -> tertiaryContainer
        "onTertiaryContainer" -> onTertiaryContainer
        "background" -> background
        "onBackground" -> onBackground
        "surface" -> surface
        "onSurface" -> onSurface
        "surfaceVariant" -> surfaceVariant
        "onSurfaceVariant" -> onSurfaceVariant
        "surfaceTint" -> surfaceTint
        "inverseSurface" -> inverseSurface
        "inverseOnSurface" -> inverseOnSurface
        "error" -> error
        "onError" -> onError
        "errorContainer" -> errorContainer
        "onErrorContainer" -> onErrorContainer
        "outline" -> outline
        "outlineVariant" -> outlineVariant
        "scrim" -> scrim
        "shadow" -> shadow
        "surfaceBright" -> surfaceBright
        "surfaceDim" -> surfaceDim
        "surfaceContainer" -> surfaceContainer
        "surfaceContainerHigh" -> surfaceContainerHigh
        "surfaceContainerHighest" -> surfaceContainerHighest
        "surfaceContainerLow" -> surfaceContainerLow
        "surfaceContainerLowest" -> surfaceContainerLowest
        "primaryFixed" -> primaryFixed
        "primaryFixedDim" -> primaryFixedDim
        "onPrimaryFixed" -> onPrimaryFixed
        "onPrimaryFixedVariant" -> onPrimaryFixedVariant
        "secondaryFixed" -> secondaryFixed
        "secondaryFixedDim" -> secondaryFixedDim
        "onSecondaryFixed" -> onSecondaryFixed
        "onSecondaryFixedVariant" -> onSecondaryFixedVariant
        "tertiaryFixed" -> tertiaryFixed
        "tertiaryFixedDim" -> tertiaryFixedDim
        "onTertiaryFixed" -> onTertiaryFixed
        "onTertiaryFixedVariant" -> onTertiaryFixedVariant
        else -> throw IllegalArgumentException("Unknown color role: $role")
    }
}

object PaletteEngine {
    /**
     * Stash's seed: a sky blue. Run through the calm TonalSpot (2021) scheme it gives blue-gray
     * neutral surfaces (#0F1417 -> #313539), a light blue primary, a blue-gray secondary for
     * selection and a muted violet tertiary.
     */
    const val STASH_SEED = "#79D0FD"
    const val DEFAULT_SEED = STASH_SEED

    /** Seeds users can pick for a collection (purple, rose, blue, olive, green, terracotta...). */
    val COLLECTION_SEEDS = listOf(
        "#6750A4", "#7D5260", "#2E5E8C", "#776500", "#2F6A51", "#8B4A33", "#006A6A", "#984061",
    )

    /** Seed colors offered for Settings -> Color -> Custom (besides the Stash palette and wallpaper). */
    val SEED_COLORS = listOf(
        STASH_SEED, "#6750A4", "#B3261E", "#7D5260", "#006A6A", "#386A20", "#8B5000", "#0061A4", "#984061",
    )

    private val paletteCache = ConcurrentHashMap<String, ColorRoles>()

    /**
     * Full Material palette from a seed: TonalSpot with the 2021 spec (`contrastLevel = 0`),
     * matching `seedPalette()` in `src/theme/palette.ts`.
     * Primary carries the seed (chroma at least 56), secondary is a softer version (28), tertiary sits
     * +60deg around the wheel (40), and surfaces carry a hint of the hue (10 / 14).
     */
    fun seedPalette(seed: String, dark: Boolean): ColorRoles {
        val key = "${seed.uppercase()}:$dark"
        return paletteCache.getOrPut(key) {
            val hct = Hct.fromInt(ColorUtils.argbFromHex(seed))
            // Vibrant-style chroma (M3 Expressive): a saturated primary, secondary and tertiary
            // that read as colors rather than grays, and surfaces tinted with the seed's hue so
            // sheets, cards and the toolbar belong to the same family as the buttons.
            val p = TonalPalette.fromHueAndChroma(hct.hue, maxOf(hct.chroma, 56.0))
            val s = TonalPalette.fromHueAndChroma(hct.hue, 28.0)
            val t = TonalPalette.fromHueAndChroma(ColorMath.sanitizeDegreesDouble(hct.hue + 60.0), 40.0)
            val n = TonalPalette.fromHueAndChroma(hct.hue, 10.0)
            val nv = TonalPalette.fromHueAndChroma(hct.hue, 14.0)
            val e = TonalPalette.fromHueAndChroma(25.0, 84.0)

            if (dark) {
                ColorRoles(
                    primary = p.tone(80),
                    onPrimary = p.tone(20),
                    primaryContainer = p.tone(30),
                    onPrimaryContainer = p.tone(90),
                    inversePrimary = p.tone(40),
                    secondary = s.tone(80),
                    onSecondary = s.tone(20),
                    secondaryContainer = s.tone(30),
                    onSecondaryContainer = s.tone(90),
                    tertiary = t.tone(80),
                    onTertiary = t.tone(20),
                    tertiaryContainer = t.tone(30),
                    onTertiaryContainer = t.tone(90),
                    background = n.tone(6),
                    onBackground = n.tone(90),
                    surface = n.tone(6),
                    onSurface = n.tone(90),
                    surfaceVariant = nv.tone(30),
                    onSurfaceVariant = nv.tone(80),
                    surfaceTint = p.tone(80),
                    inverseSurface = n.tone(90),
                    inverseOnSurface = n.tone(20),
                    error = e.tone(80),
                    onError = e.tone(20),
                    errorContainer = e.tone(30),
                    onErrorContainer = e.tone(90),
                    outline = nv.tone(60),
                    outlineVariant = nv.tone(30),
                    scrim = n.tone(0),
                    shadow = n.tone(0),
                    surfaceBright = n.tone(24),
                    surfaceDim = n.tone(6),
                    surfaceContainer = n.tone(12),
                    surfaceContainerHigh = n.tone(17),
                    surfaceContainerHighest = n.tone(22),
                    surfaceContainerLow = n.tone(10),
                    surfaceContainerLowest = n.tone(4),
                    primaryFixed = p.tone(90),
                    primaryFixedDim = p.tone(80),
                    onPrimaryFixed = p.tone(10),
                    onPrimaryFixedVariant = p.tone(30),
                    secondaryFixed = s.tone(90),
                    secondaryFixedDim = s.tone(80),
                    onSecondaryFixed = s.tone(10),
                    onSecondaryFixedVariant = s.tone(30),
                    tertiaryFixed = t.tone(90),
                    tertiaryFixedDim = t.tone(80),
                    onTertiaryFixed = t.tone(10),
                    onTertiaryFixedVariant = t.tone(30),
                )
            } else {
                ColorRoles(
                    primary = p.tone(40),
                    onPrimary = p.tone(100),
                    primaryContainer = p.tone(90),
                    onPrimaryContainer = p.tone(30),
                    inversePrimary = p.tone(80),
                    secondary = s.tone(40),
                    onSecondary = s.tone(100),
                    secondaryContainer = s.tone(90),
                    onSecondaryContainer = s.tone(30),
                    tertiary = t.tone(40),
                    onTertiary = t.tone(100),
                    tertiaryContainer = t.tone(90),
                    onTertiaryContainer = t.tone(30),
                    background = n.tone(98),
                    onBackground = n.tone(10),
                    surface = n.tone(98),
                    onSurface = n.tone(10),
                    surfaceVariant = nv.tone(90),
                    onSurfaceVariant = nv.tone(30),
                    surfaceTint = p.tone(40),
                    inverseSurface = n.tone(20),
                    inverseOnSurface = n.tone(95),
                    error = e.tone(40),
                    onError = e.tone(100),
                    errorContainer = e.tone(90),
                    onErrorContainer = e.tone(30),
                    outline = nv.tone(50),
                    outlineVariant = nv.tone(80),
                    scrim = n.tone(0),
                    shadow = n.tone(0),
                    surfaceBright = n.tone(98),
                    surfaceDim = n.tone(87),
                    surfaceContainer = n.tone(94),
                    surfaceContainerHigh = n.tone(92),
                    surfaceContainerHighest = n.tone(90),
                    surfaceContainerLow = n.tone(96),
                    surfaceContainerLowest = n.tone(100),
                    primaryFixed = p.tone(90),
                    primaryFixedDim = p.tone(80),
                    onPrimaryFixed = p.tone(10),
                    onPrimaryFixedVariant = p.tone(30),
                    secondaryFixed = s.tone(90),
                    secondaryFixedDim = s.tone(80),
                    onSecondaryFixed = s.tone(10),
                    onSecondaryFixedVariant = s.tone(30),
                    tertiaryFixed = t.tone(90),
                    tertiaryFixedDim = t.tone(80),
                    onTertiaryFixed = t.tone(10),
                    onTertiaryFixedVariant = t.tone(30),
                )
            }
        }
    }

    val STASH_LIGHT_ROLES: ColorRoles by lazy { seedPalette(STASH_SEED, dark = false) }
    val STASH_DARK_ROLES: ColorRoles by lazy { seedPalette(STASH_SEED, dark = true) }

    val STASH_LIGHT_SCHEME: ColorScheme by lazy { STASH_LIGHT_ROLES.toColorScheme() }
    val STASH_DARK_SCHEME: ColorScheme by lazy { STASH_DARK_ROLES.toColorScheme() }

    fun parseHexColor(hex: String): Color = Color(ColorUtils.argbFromHex(hex))
}

fun Color.withAlpha(alpha: Float): Color = copy(alpha = alpha.coerceIn(0f, 1f))

fun ColorScheme.toColorRoles(): ColorRoles = ColorRoles(
    primary = primary.toArgb(),
    onPrimary = onPrimary.toArgb(),
    primaryContainer = primaryContainer.toArgb(),
    onPrimaryContainer = onPrimaryContainer.toArgb(),
    inversePrimary = inversePrimary.toArgb(),
    secondary = secondary.toArgb(),
    onSecondary = onSecondary.toArgb(),
    secondaryContainer = secondaryContainer.toArgb(),
    onSecondaryContainer = onSecondaryContainer.toArgb(),
    tertiary = tertiary.toArgb(),
    onTertiary = onTertiary.toArgb(),
    tertiaryContainer = tertiaryContainer.toArgb(),
    onTertiaryContainer = onTertiaryContainer.toArgb(),
    background = background.toArgb(),
    onBackground = onBackground.toArgb(),
    surface = surface.toArgb(),
    onSurface = onSurface.toArgb(),
    surfaceVariant = surfaceVariant.toArgb(),
    onSurfaceVariant = onSurfaceVariant.toArgb(),
    surfaceTint = surfaceTint.toArgb(),
    inverseSurface = inverseSurface.toArgb(),
    inverseOnSurface = inverseOnSurface.toArgb(),
    error = error.toArgb(),
    onError = onError.toArgb(),
    errorContainer = errorContainer.toArgb(),
    onErrorContainer = onErrorContainer.toArgb(),
    outline = outline.toArgb(),
    outlineVariant = outlineVariant.toArgb(),
    scrim = scrim.toArgb(),
    shadow = 0xFF000000.toInt(),
    surfaceBright = surfaceBright.toArgb(),
    surfaceDim = surfaceDim.toArgb(),
    surfaceContainer = surfaceContainer.toArgb(),
    surfaceContainerHigh = surfaceContainerHigh.toArgb(),
    surfaceContainerHighest = surfaceContainerHighest.toArgb(),
    surfaceContainerLow = surfaceContainerLow.toArgb(),
    surfaceContainerLowest = surfaceContainerLowest.toArgb(),
    primaryFixed = primaryFixed.toArgb(),
    primaryFixedDim = primaryFixedDim.toArgb(),
    onPrimaryFixed = onPrimaryFixed.toArgb(),
    onPrimaryFixedVariant = onPrimaryFixedVariant.toArgb(),
    secondaryFixed = secondaryFixed.toArgb(),
    secondaryFixedDim = secondaryFixedDim.toArgb(),
    onSecondaryFixed = onSecondaryFixed.toArgb(),
    onSecondaryFixedVariant = onSecondaryFixedVariant.toArgb(),
    tertiaryFixed = tertiaryFixed.toArgb(),
    tertiaryFixedDim = tertiaryFixedDim.toArgb(),
    onTertiaryFixed = onTertiaryFixed.toArgb(),
    onTertiaryFixedVariant = onTertiaryFixedVariant.toArgb(),
)
