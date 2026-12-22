package app.stash.bookmarks.ui.shapes

import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.toPath

/**
 * A static MaterialShape rendered with native `androidx.compose.material3.MaterialShapes`
 * and `androidx.graphics.shapes.RoundedPolygon`, matching `src/shapes/Shape.tsx`.
 * Decorative: hidden from accessibility. Never renders `puffy` or `heart`.
 */
@Composable
fun ShapeView(
    name: MaterialShapeName,
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    rotation: Float = 0f,
) {
    val polygon = remember(name) { StashShapes.usablePolygon(name) }
    val androidPath = remember(polygon) { polygon.toPath(AndroidPath()) }
    val drawPath = remember { AndroidPath() }
    val matrix = remember { Matrix() }

    Canvas(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics { },
    ) {
        val px = this.size.minDimension
        matrix.reset()
        matrix.postTranslate(-0.5f, -0.5f)
        if (rotation != 0f) {
            matrix.postRotate(rotation)
        }
        matrix.postScale(px, px)
        matrix.postTranslate(px * 0.5f, px * 0.5f)
        drawPath.reset()
        androidPath.transform(matrix, drawPath)
        drawPath(path = drawPath.asComposePath(), color = color)
    }
}
