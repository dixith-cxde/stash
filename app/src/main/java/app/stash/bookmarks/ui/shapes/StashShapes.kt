@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.shapes

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.graphics.shapes.RoundedPolygon

/**
 * The 35 MaterialShapes (`androidx.compose.material3.MaterialShapes`), matching `src/shapes/names.ts`.
 * Note: `PUFFY` and `HEART` are in [EXCLUDED_SHAPES] and must never be used in UI.
 */
enum class MaterialShapeName(val wire: String) {
    CIRCLE("circle"),
    SQUARE("square"),
    SLANTED("slanted"),
    ARCH("arch"),
    FAN("fan"),
    ARROW("arrow"),
    SEMI_CIRCLE("semiCircle"),
    OVAL("oval"),
    PILL("pill"),
    TRIANGLE("triangle"),
    DIAMOND("diamond"),
    CLAM_SHELL("clamShell"),
    PENTAGON("pentagon"),
    GEM("gem"),
    SUNNY("sunny"),
    VERY_SUNNY("verySunny"),
    COOKIE_4_SIDED("cookie4Sided"),
    COOKIE_6_SIDED("cookie6Sided"),
    COOKIE_7_SIDED("cookie7Sided"),
    COOKIE_9_SIDED("cookie9Sided"),
    COOKIE_12_SIDED("cookie12Sided"),
    GHOSTISH("ghostish"),
    CLOVER_4_LEAF("clover4Leaf"),
    CLOVER_8_LEAF("clover8Leaf"),
    BURST("burst"),
    SOFT_BURST("softBurst"),
    BOOM("boom"),
    SOFT_BOOM("softBoom"),
    FLOWER("flower"),
    PUFFY("puffy"),
    PUFFY_DIAMOND("puffyDiamond"),
    PIXEL_CIRCLE("pixelCircle"),
    PIXEL_TRIANGLE("pixelTriangle"),
    BUN("bun"),
    HEART("heart");

    companion object {
        private val byWire = entries.associateBy { it.wire }

        fun fromWire(wire: String?): MaterialShapeName? = byWire[wire]
    }
}

object StashShapes {
    /** Shapes Stash never uses: they read as odd next to the rest of the design. */
    val EXCLUDED_SHAPES: Set<MaterialShapeName> = setOf(
        MaterialShapeName.PUFFY,
        MaterialShapeName.HEART,
    )

    /** Every MaterialShape the app may use (pickers, decorations, galleries). */
    val USABLE_SHAPES: List<MaterialShapeName> =
        MaterialShapeName.entries.filter { it !in EXCLUDED_SHAPES }

    /** Resolves the native `androidx.compose.material3.MaterialShapes` RoundedPolygon. */
    fun polygon(name: MaterialShapeName): RoundedPolygon = when (name) {
        MaterialShapeName.CIRCLE -> MaterialShapes.Circle
        MaterialShapeName.SQUARE -> MaterialShapes.Square
        MaterialShapeName.SLANTED -> MaterialShapes.Slanted
        MaterialShapeName.ARCH -> MaterialShapes.Arch
        MaterialShapeName.FAN -> MaterialShapes.Fan
        MaterialShapeName.ARROW -> MaterialShapes.Arrow
        MaterialShapeName.SEMI_CIRCLE -> MaterialShapes.SemiCircle
        MaterialShapeName.OVAL -> MaterialShapes.Oval
        MaterialShapeName.PILL -> MaterialShapes.Pill
        MaterialShapeName.TRIANGLE -> MaterialShapes.Triangle
        MaterialShapeName.DIAMOND -> MaterialShapes.Diamond
        MaterialShapeName.CLAM_SHELL -> MaterialShapes.ClamShell
        MaterialShapeName.PENTAGON -> MaterialShapes.Pentagon
        MaterialShapeName.GEM -> MaterialShapes.Gem
        MaterialShapeName.SUNNY -> MaterialShapes.Sunny
        MaterialShapeName.VERY_SUNNY -> MaterialShapes.VerySunny
        MaterialShapeName.COOKIE_4_SIDED -> MaterialShapes.Cookie4Sided
        MaterialShapeName.COOKIE_6_SIDED -> MaterialShapes.Cookie6Sided
        MaterialShapeName.COOKIE_7_SIDED -> MaterialShapes.Cookie7Sided
        MaterialShapeName.COOKIE_9_SIDED -> MaterialShapes.Cookie9Sided
        MaterialShapeName.COOKIE_12_SIDED -> MaterialShapes.Cookie12Sided
        MaterialShapeName.GHOSTISH -> MaterialShapes.Ghostish
        MaterialShapeName.CLOVER_4_LEAF -> MaterialShapes.Clover4Leaf
        MaterialShapeName.CLOVER_8_LEAF -> MaterialShapes.Clover8Leaf
        MaterialShapeName.BURST -> MaterialShapes.Burst
        MaterialShapeName.SOFT_BURST -> MaterialShapes.SoftBurst
        MaterialShapeName.BOOM -> MaterialShapes.Boom
        MaterialShapeName.SOFT_BOOM -> MaterialShapes.SoftBoom
        MaterialShapeName.FLOWER -> MaterialShapes.Flower
        MaterialShapeName.PUFFY -> MaterialShapes.Puffy
        MaterialShapeName.PUFFY_DIAMOND -> MaterialShapes.PuffyDiamond
        MaterialShapeName.PIXEL_CIRCLE -> MaterialShapes.PixelCircle
        MaterialShapeName.PIXEL_TRIANGLE -> MaterialShapes.PixelTriangle
        MaterialShapeName.BUN -> MaterialShapes.Bun
        MaterialShapeName.HEART -> MaterialShapes.Heart
    }

    /** Safe resolver for UI pickers/decorations that guards against excluded shapes. */
    fun usablePolygon(name: MaterialShapeName): RoundedPolygon =
        if (name in EXCLUDED_SHAPES) MaterialShapes.Cookie9Sided else polygon(name)
}
