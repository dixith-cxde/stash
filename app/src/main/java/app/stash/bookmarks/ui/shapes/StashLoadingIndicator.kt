@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.shapes

import android.graphics.Matrix
import android.graphics.Path as AndroidPath
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.toPath
import app.stash.bookmarks.ui.motion.MotionSpec
import app.stash.bookmarks.ui.theme.StashTheme

/**
 * M3 Expressive loading indicator backed by native `androidx.compose.material3.LoadingIndicator`
 * and `ContainedLoadingIndicator`, matching `src/shapes/LoadingIndicator.tsx`.
 *
 * - Indeterminate: SoftBurst -> Cookie9Sided -> Pentagon -> Pill -> Sunny -> Cookie4Sided -> Oval
 *   every 650 ms on spring(0.6, 200) + 90deg per morph + 360deg / 4666 ms linear spin.
 * - Reduced motion indeterminate: slow linear rotation of SoftBurst without morphing.
 * - Determinate: Circle -> SoftBurst driven by [progress] (0f..1f).
 */
@Composable
fun StashLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    contained: Boolean = false,
    color: Color? = null,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentDescription: String = "Loading",
    progress: (() -> Float)? = null,
) {
    val resolvedColor = color ?: if (contained) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.primary
    }
    val reducedMotion = StashTheme.isReducedMotion

    if (progress == null && reducedMotion) {
        val transition = rememberInfiniteTransition(label = "ReducedLoaderSpin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = MotionSpec.loaderRotationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ReducedLoaderAngle",
        )
        val polygon = remember { MaterialShapes.SoftBurst }
        val androidPath = remember(polygon) { polygon.toPath(AndroidPath()) }
        val drawPath = remember { AndroidPath() }
        val matrix = remember { Matrix() }

        Box(
            modifier = modifier
                .size(size)
                .then(
                    if (contained) {
                        Modifier
                            .clip(CircleShape)
                            .background(containerColor)
                    } else {
                        Modifier
                    },
                )
                .semantics {
                    this.contentDescription = contentDescription
                },
            contentAlignment = Alignment.Center,
        ) {
            val shapeSize = size * (38f / 48f)
            Canvas(modifier = Modifier.size(shapeSize)) {
                val px = this.size.minDimension
                matrix.reset()
                matrix.postTranslate(-0.5f, -0.5f)
                matrix.postRotate(angle)
                matrix.postScale(px, px)
                matrix.postTranslate(px * 0.5f, px * 0.5f)
                drawPath.reset()
                androidPath.transform(matrix, drawPath)
                drawPath(path = drawPath.asComposePath(), color = resolvedColor)
            }
        }
        return
    }

    val semModifier = modifier
        .size(size)
        .semantics {
            this.contentDescription = contentDescription
            if (progress != null) {
                progressBarRangeInfo = ProgressBarRangeInfo(progress().coerceIn(0f, 1f), 0f..1f)
            }
        }

    if (contained) {
        if (progress != null) {
            ContainedLoadingIndicator(
                progress = progress,
                modifier = semModifier,
                containerColor = containerColor,
                indicatorColor = resolvedColor,
                containerShape = CircleShape,
                polygons = LoadingIndicatorDefaults.DeterminateIndicatorPolygons,
            )
        } else {
            ContainedLoadingIndicator(
                modifier = semModifier,
                containerColor = containerColor,
                indicatorColor = resolvedColor,
                containerShape = CircleShape,
                polygons = LoadingIndicatorDefaults.IndeterminateIndicatorPolygons,
            )
        }
    } else {
        if (progress != null) {
            LoadingIndicator(
                progress = progress,
                modifier = semModifier,
                color = resolvedColor,
                polygons = LoadingIndicatorDefaults.DeterminateIndicatorPolygons,
            )
        } else {
            LoadingIndicator(
                modifier = semModifier,
                color = resolvedColor,
                polygons = LoadingIndicatorDefaults.IndeterminateIndicatorPolygons,
            )
        }
    }
}
