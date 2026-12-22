package app.stash.bookmarks.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

/**
 * Colors for one collection, derived from its seed so they work in both themes.
 * Mirrors `CollectionTones` in `src/theme/palette.ts`.
 */
data class CollectionTones(
    val container: Color,
    val onContainer: Color,
    val accent: Color,
    val containerArgb: Int,
    val onContainerArgb: Int,
    val accentArgb: Int,
)

enum class ThemeRole {
    PRIMARY,
    SECONDARY,
    TERTIARY,
}

data class RoleColorPair(
    val container: Color,
    val content: Color,
)

data class HighlightTone(
    val bg: Color,
    val fg: Color,
    val bgArgb: Int,
    val fgArgb: Int,
)

data class TypeMeta(
    val label: String,
    val plural: String,
    val icon: IconName,
    val shape: MaterialShapeName,
    val role: ThemeRole,
)

object CollectionTonesEngine {
    private val toneCache = ConcurrentHashMap<String, CollectionTones>()

    /**
     * Collection colors are one hue at fixed tones: dark theme container tone 30,
     * content tone 90, decoration tone 40; light theme container tone 90, content 10, accent 80.
     */
    fun collectionTones(seed: String, dark: Boolean, minChroma: Double = 48.0): CollectionTones {
        val key = "$seed:$dark:$minChroma"
        return toneCache.getOrPut(key) {
            collectionTones(ColorUtils.argbFromHex(seed), dark, minChroma)
        }
    }

    fun collectionTones(seedArgb: Int, dark: Boolean, minChroma: Double = 48.0): CollectionTones {
        val hct = Hct.fromInt(seedArgb)
        val palette = TonalPalette.fromHueAndChroma(hct.hue, max(hct.chroma, minChroma))
        val containerTone = if (dark) 30 else 90
        val onContainerTone = if (dark) 90 else 10
        val accentTone = if (dark) 40 else 80
        val cArgb = palette.tone(containerTone)
        val ocArgb = palette.tone(onContainerTone)
        val aArgb = palette.tone(accentTone)
        return CollectionTones(
            container = Color(cArgb),
            onContainer = Color(ocArgb),
            accent = Color(aArgb),
            containerArgb = cArgb,
            onContainerArgb = ocArgb,
            accentArgb = aArgb,
        )
    }

    /**
     * Collection-style tones taken from the current theme instead of a fixed seed (smart views).
     */
    fun roleTones(colors: ColorRoles, role: ThemeRole, dark: Boolean): CollectionTones {
        val (containerArgb, onContainerArgb, roleArgb) = when (role) {
            ThemeRole.PRIMARY -> Triple(colors.primaryContainer, colors.onPrimaryContainer, colors.primary)
            ThemeRole.SECONDARY -> Triple(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary)
            ThemeRole.TERTIARY -> Triple(colors.tertiaryContainer, colors.onTertiaryContainer, colors.tertiary)
        }
        val accent = collectionTones(roleArgb, dark, minChroma = 0.0)
        return CollectionTones(
            container = Color(containerArgb),
            onContainer = Color(onContainerArgb),
            accent = accent.accent,
            containerArgb = containerArgb,
            onContainerArgb = onContainerArgb,
            accentArgb = accent.accentArgb,
        )
    }

    fun roleTones(colors: ColorScheme, role: ThemeRole, dark: Boolean): CollectionTones {
        val (container, onContainer, baseRole) = when (role) {
            ThemeRole.PRIMARY -> Triple(colors.primaryContainer, colors.onPrimaryContainer, colors.primary)
            ThemeRole.SECONDARY -> Triple(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary)
            ThemeRole.TERTIARY -> Triple(colors.tertiaryContainer, colors.onTertiaryContainer, colors.tertiary)
        }
        val accent = collectionTones(baseRole.toArgb(), dark, minChroma = 0.0)
        return CollectionTones(
            container = container,
            onContainer = onContainer,
            accent = accent.accent,
            containerArgb = container.toArgb(),
            onContainerArgb = onContainer.toArgb(),
            accentArgb = accent.accentArgb,
        )
    }

    fun roleColors(colors: ColorScheme, role: ThemeRole): RoleColorPair = when (role) {
        ThemeRole.PRIMARY -> RoleColorPair(colors.primaryContainer, colors.onPrimaryContainer)
        ThemeRole.SECONDARY -> RoleColorPair(colors.secondaryContainer, colors.onSecondaryContainer)
        ThemeRole.TERTIARY -> RoleColorPair(colors.tertiaryContainer, colors.onTertiaryContainer)
    }

    private val HIGHLIGHT_SEEDS = mapOf(
        "yellow" to "#776500",
        "green" to "#386A20",
        "blue" to "#2E5E8C",
        "pink" to "#984061",
        "purple" to "#6750A4",
    )

    val HIGHLIGHT_TONES: Map<String, Pair<HighlightTone, HighlightTone>> by lazy {
        HIGHLIGHT_SEEDS.mapValues { (_, seed) ->
            val d = collectionTones(seed, dark = true)
            val l = collectionTones(seed, dark = false)
            Pair(
                HighlightTone(d.container, d.onContainer, d.containerArgb, d.onContainerArgb),
                HighlightTone(l.container, l.onContainer, l.containerArgb, l.onContainerArgb),
            )
        }
    }

    fun highlightTone(name: String, dark: Boolean): HighlightTone {
        val pair = HIGHLIGHT_TONES[name] ?: HIGHLIGHT_TONES.getValue("yellow")
        return if (dark) pair.first else pair.second
    }

    /** Each content type gets its own Expressive shape + tonal role, matching `src/theme/types.ts`. */
    val TYPE_META: Map<BookmarkType, TypeMeta> = mapOf(
        BookmarkType.LINK to TypeMeta("Link", "Links", IconName.Link, MaterialShapeName.CLOVER_4_LEAF, ThemeRole.PRIMARY),
        BookmarkType.PDF to TypeMeta("PDF", "PDFs", IconName.PictureAsPdf, MaterialShapeName.COOKIE_9_SIDED, ThemeRole.TERTIARY),
        BookmarkType.TEXT to TypeMeta("Note", "Notes", IconName.Notes, MaterialShapeName.COOKIE_6_SIDED, ThemeRole.SECONDARY),
        BookmarkType.IMAGE to TypeMeta("Image", "Images", IconName.Image, MaterialShapeName.SUNNY, ThemeRole.TERTIARY),
        BookmarkType.FILE to TypeMeta("File", "Files", IconName.AttachFile, MaterialShapeName.PILL, ThemeRole.SECONDARY),
    )

    val HIGHLIGHT_META = TypeMeta(
        label = "Highlight",
        plural = "Highlights",
        icon = IconName.InkHighlighter,
        shape = MaterialShapeName.SOFT_BURST,
        role = ThemeRole.PRIMARY,
    )

    /** Shapes users can pick for folders and lists (`src/theme/types.ts`). */
    val PICKABLE_SHAPES: List<MaterialShapeName> = listOf(
        MaterialShapeName.COOKIE_9_SIDED,
        MaterialShapeName.CLOVER_4_LEAF,
        MaterialShapeName.SUNNY,
        MaterialShapeName.SOFT_BURST,
        MaterialShapeName.COOKIE_4_SIDED,
        MaterialShapeName.PENTAGON,
        MaterialShapeName.COOKIE_7_SIDED,
        MaterialShapeName.GHOSTISH,
        MaterialShapeName.GEM,
        MaterialShapeName.ARCH,
        MaterialShapeName.BOOM,
        MaterialShapeName.CLOVER_8_LEAF,
    )
}
