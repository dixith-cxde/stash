package app.stash.bookmarks.ui.shapes

import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import app.stash.bookmarks.ui.motion.rememberStashSprings
import kotlin.math.max

enum class ShapeFit {
    ROTATION,
    BOX,
}

/**
 * A MaterialShape that springs into the next [shape] using native `androidx.graphics.shapes.Morph`
 * corner-to-corner matching, matching `src/shapes/MorphingShape.tsx`.
 */
@Composable
fun MorphingShapeView(
    shape: MaterialShapeName,
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    rotation: Float = 0f,
    fit: ShapeFit = ShapeFit.ROTATION,
    springSpec: SpringSpec<Float>? = null,
) {
    val springs = rememberStashSprings()
    val token = springSpec ?: springs.fastSpatial

    val safeShape = if (shape in StashShapes.EXCLUDED_SHAPES) MaterialShapeName.COOKIE_9_SIDED else shape
    var currentShape by remember { mutableStateOf(safeShape) }
    var activeMorph by remember {
        val p = StashShapes.usablePolygon(safeShape)
        mutableStateOf(Morph(p, p))
    }
    var fitRadius by remember {
        mutableStateOf(
            if (fit == ShapeFit.ROTATION) maxRadius(StashShapes.usablePolygon(safeShape)) else 0f,
        )
    }

    val progress = remember { Animatable(1f) }
    val angle = remember { Animatable(rotation) }

    LaunchedEffect(safeShape, fit) {
        if (currentShape == safeShape) return@LaunchedEffect
        val fromPoly = StashShapes.usablePolygon(currentShape)
        val toPoly = StashShapes.usablePolygon(safeShape)
        currentShape = safeShape
        activeMorph = Morph(fromPoly, toPoly)
        fitRadius = if (fit == ShapeFit.ROTATION) max(maxRadius(fromPoly), maxRadius(toPoly)) else 0f
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = token)
    }

    LaunchedEffect(rotation) {
        angle.animateTo(rotation, animationSpec = token)
    }

    val androidPath = remember { AndroidPath() }
    val drawPath = remember { AndroidPath() }
    val matrix = remember { Matrix() }

    Canvas(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics { },
    ) {
        val px = this.size.minDimension
        val t = progress.value.coerceIn(0f, 1f)
        val deg = angle.value
        val scaleFactor = if (fit == ShapeFit.ROTATION && fitRadius > 0f) 0.5f / fitRadius else 1f

        androidPath.reset()
        activeMorph.toPath(t, androidPath)

        matrix.reset()
        matrix.postTranslate(-0.5f, -0.5f)
        if (deg != 0f) {
            matrix.postRotate(deg)
        }
        matrix.postScale(px * scaleFactor, px * scaleFactor)
        matrix.postTranslate(px * 0.5f, px * 0.5f)
        drawPath.reset()
        androidPath.transform(matrix, drawPath)
        drawPath(path = drawPath.asComposePath(), color = color)
    }
}

private fun maxRadius(polygon: RoundedPolygon): Float {
    val bounds = FloatArray(4)
    polygon.calculateMaxBounds(bounds)
    val dx = max(0.5f - bounds[0], bounds[2] - 0.5f)
    val dy = max(0.5f - bounds[1], bounds[3] - 0.5f)
    return max(dx, dy).coerceAtLeast(0.5f)
}
