package app.stash.bookmarks.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.StashShapes
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.ColorRoles
import app.stash.bookmarks.ui.theme.Hct
import app.stash.bookmarks.ui.theme.PaletteEngine
import app.stash.bookmarks.ui.theme.ThemeRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PaletteTest {

    private fun hct(color: Color): Hct = Hct.fromInt(color.toArgb())
    private fun hct(argb: Int): Hct = Hct.fromInt(argb)

    private fun hueGap(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }

    private val testSeeds: List<String> = PaletteEngine.SEED_COLORS + listOf(
        "#FF0000", "#00FF00", "#0000FF", "#FF00FF", "#FFFF00", "#8000FF",
    )

    private fun surfaceColors(roles: ColorRoles): List<Pair<String, Int>> = listOf(
        "background" to roles.background,
        "surface" to roles.surface,
        "surfaceDim" to roles.surfaceDim,
        "surfaceBright" to roles.surfaceBright,
        "surfaceContainerLowest" to roles.surfaceContainerLowest,
        "surfaceContainerLow" to roles.surfaceContainerLow,
        "surfaceContainer" to roles.surfaceContainer,
        "surfaceContainerHigh" to roles.surfaceContainerHigh,
        "surfaceContainerHighest" to roles.surfaceContainerHighest,
        "inverseSurface" to roles.inverseSurface,
    )

    @Test
    fun `the Stash seed gives exactly the default Stash palette`() {
        assertEquals(PaletteEngine.STASH_DARK_ROLES, PaletteEngine.seedPalette(PaletteEngine.STASH_SEED, dark = true))
        assertEquals(PaletteEngine.STASH_LIGHT_ROLES, PaletteEngine.seedPalette(PaletteEngine.STASH_SEED, dark = false))
        assertEquals(PaletteEngine.STASH_DARK_ROLES, PaletteEngine.seedPalette(PaletteEngine.STASH_SEED.lowercase(), dark = true))
    }

    @Test
    fun `surfaces carry only a hint of the seed's hue`() {
        for (seed in testSeeds) {
            for (dark in listOf(true, false)) {
                val p = PaletteEngine.seedPalette(seed, dark)
                // Vibrant-style: neutrals at chroma 10, neutral variants at 14 (tinted, not colored).
                val highChromaSurfaces = surfaceColors(p).filter { (_, argb) -> hct(argb).chroma > 12.0 }
                assertTrue("Expected near-neutral surfaces for $seed dark=$dark, got $highChromaSurfaces", highChromaSurfaces.isEmpty())
                assertTrue(hct(p.surfaceVariant).chroma <= 16.0)
                assertTrue(hct(p.outlineVariant).chroma <= 16.0)
                assertTrue(hct(p.onSurface).chroma <= 12.0)
            }
        }
    }

    @Test
    fun `primary carries the seed, secondary is muted, tertiary is its own hue`() {
        for (seed in testSeeds) {
            for (dark in listOf(true, false)) {
                val p = PaletteEngine.seedPalette(seed, dark)
                val s = hct(PaletteEngine.parseHexColor(seed))
                val primary = hct(p.primary)
                val secondary = hct(p.secondary)
                val tertiary = hct(p.tertiary)

                assertTrue("Primary hue drift for $seed dark=$dark", hueGap(primary.hue, s.hue) < 15.0)
                assertTrue(secondary.chroma < primary.chroma)
                assertTrue(secondary.chroma <= 30.0)
                assertTrue(hueGap(secondary.hue, primary.hue) < 15.0)

                val tertiaryGap = hueGap(tertiary.hue, primary.hue)
                assertTrue("Tertiary too close for $seed dark=$dark: $tertiaryGap", tertiaryGap > 40.0)
                assertTrue("Tertiary too far for $seed dark=$dark: $tertiaryGap", tertiaryGap < 80.0)
                assertTrue("Tertiary chroma above its target for $seed dark=$dark", tertiary.chroma <= 41.0)

                assertEquals(3, setOf(p.primary, p.secondary, p.tertiary).size)
                assertNotEquals(p.primaryContainer, p.tertiaryContainer)
                assertNotEquals(p.secondaryContainer, p.tertiaryContainer)
            }
        }
    }

    @Test
    fun `containers are tonal fills, not bright seed copies`() {
        for (seed in testSeeds) {
            for (dark in listOf(true, false)) {
                val p = PaletteEngine.seedPalette(seed, dark)
                for (container in listOf(p.primaryContainer, p.secondaryContainer, p.tertiaryContainer)) {
                    val tone = hct(container).tone
                    if (dark) {
                        assertTrue("Expected dark tone < 45 for $seed, got $tone", tone < 45.0)
                    } else {
                        assertTrue("Expected light tone > 80 for $seed, got $tone", tone > 80.0)
                    }
                }
            }
        }
    }

    @Test
    fun `a sky-blue seed gets no pink or violet roles`() {
        for (dark in listOf(true, false)) {
            val p = PaletteEngine.seedPalette(PaletteEngine.STASH_SEED, dark)
            for (roleColor in listOf(p.primary, p.secondary, p.secondaryContainer, p.surface, p.surfaceContainer)) {
                assertTrue(hueGap(hct(roleColor).hue, 232.0) < 20.0)
            }
        }
    }

    @Test
    fun `roleTones uses the theme role pair for smart view pages`() {
        val p = PaletteEngine.seedPalette("#B3261E", dark = true)
        val t = CollectionTonesEngine.roleTones(p, ThemeRole.TERTIARY, dark = true)
        assertEquals(p.tertiaryContainer, t.containerArgb)
        assertEquals(p.onTertiaryContainer, t.onContainerArgb)
        assertTrue(hueGap(hct(t.accent).hue, hct(p.tertiary).hue) < 10.0)
        assertNotEquals(t.container, t.accent)
    }

    @Test
    fun `collectionTones derives readable container pairs`() {
        for (seed in PaletteEngine.COLLECTION_SEEDS) {
            for (dark in listOf(true, false)) {
                val t = CollectionTonesEngine.collectionTones(seed, dark)
                assertNotEquals(t.container, t.onContainer)
                assertNotEquals(t.container, t.accent)
                assertTrue("Collection tones too dull for $seed", hct(t.container).chroma > 12.0)
            }
        }
    }

    @Test
    fun `pickable shapes exclude puffy and heart`() {
        assertFalse(MaterialShapeName.PUFFY in StashShapes.USABLE_SHAPES)
        assertFalse(MaterialShapeName.HEART in StashShapes.USABLE_SHAPES)
        assertFalse(MaterialShapeName.PUFFY in CollectionTonesEngine.PICKABLE_SHAPES)
        assertFalse(MaterialShapeName.HEART in CollectionTonesEngine.PICKABLE_SHAPES)
        for (type in BookmarkType.entries) {
            val meta = CollectionTonesEngine.TYPE_META.getValue(type)
            assertFalse(meta.shape in StashShapes.EXCLUDED_SHAPES)
        }
    }
}
