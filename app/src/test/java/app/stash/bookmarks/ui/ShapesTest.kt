package app.stash.bookmarks.ui

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.graphics.shapes.Morph
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.StashShapes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class ShapesTest {

    @Test
    fun `every MaterialShape is a closed contiguous outline inside unit bounds`() {
        for (name in MaterialShapeName.entries) {
            val poly = StashShapes.polygon(name)
            val cubics = poly.cubics
            assertTrue("Shape $name should have > 2 cubics", cubics.size > 2)
            for (i in cubics.indices) {
                val prev = cubics[(i + cubics.size - 1) % cubics.size]
                val cur = cubics[i]
                assertTrue("Disjoint cubic on $name at $i", abs(prev.anchor1X - cur.anchor0X) < 1e-2f)
                assertTrue("Disjoint cubic on $name at $i", abs(prev.anchor1Y - cur.anchor0Y) < 1e-2f)
                val coords = floatArrayOf(
                    cur.anchor0X, cur.anchor0Y,
                    cur.control0X, cur.control0Y,
                    cur.control1X, cur.control1Y,
                    cur.anchor1X, cur.anchor1Y,
                )
                for (v in coords) {
                    assertTrue("Non-finite value on $name", v.isFinite())
                    assertTrue("Out of unit range (< -0.15) on $name: $v", v > -0.15f)
                    assertTrue("Out of unit range (> 1.15) on $name: $v", v < 1.15f)
                }
            }
        }
    }

    @Test
    fun `every MaterialShape spans most of the unit square on its longer axis`() {
        for (name in MaterialShapeName.entries) {
            val poly = StashShapes.polygon(name)
            val bounds = poly.calculateBounds(approximate = false)
            val w = bounds[2] - bounds[0]
            val h = bounds[3] - bounds[1]
            assertTrue("Shape $name span too small: w=$w h=$h", maxOf(w, h) > 0.75f)
        }
    }

    @Test
    fun `excluded shapes never appear in USABLE_SHAPES or polygon fallback`() {
        assertFalse(MaterialShapeName.PUFFY in StashShapes.USABLE_SHAPES)
        assertFalse(MaterialShapeName.HEART in StashShapes.USABLE_SHAPES)
        assertTrue(StashShapes.usablePolygon(MaterialShapeName.PUFFY) != StashShapes.polygon(MaterialShapeName.PUFFY))
        assertTrue(StashShapes.usablePolygon(MaterialShapeName.HEART) != StashShapes.polygon(MaterialShapeName.HEART))
    }

    @Test
    fun `native androidx Morph matches every shape pair cleanly`() {
        val shapes = StashShapes.USABLE_SHAPES
        for (i in shapes.indices) {
            val a = StashShapes.polygon(shapes[i])
            val b = StashShapes.polygon(shapes[(i + 7) % shapes.size])
            val morph = Morph(a, b)
            val midCubics = morph.asCubics(0.5f)
            assertTrue("Morph mid-cubics empty for ${shapes[i]}", midCubics.isNotEmpty())
            for (c in midCubics) {
                assertTrue(c.anchor0X.isFinite() && c.anchor0Y.isFinite())
                assertTrue(c.anchor1X.isFinite() && c.anchor1Y.isFinite())
            }
        }
    }
}
