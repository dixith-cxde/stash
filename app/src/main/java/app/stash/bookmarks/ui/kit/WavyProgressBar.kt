package app.stash.bookmarks.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.StashTheme

/**
 * M3 Expressive linear progress indicator backed by native `LinearWavyProgressIndicator` (when
 * [wavy] is true) and `LinearProgressIndicator` (when flat). Uses `primary` active stroke,
 * `secondaryContainer` track, 4.dp gap, 4.dp stop indicator, and `defaultSpatial` progress motion.
 * Wave is kept still (`waveSpeed = 0.dp`) to match RN's zero-idle-cost progress bar.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WavyProgressBar(
    value: Float,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    color: Color = StashTheme.colors.primary,
    trackColor: Color = StashTheme.colors.secondaryContainer,
    wavy: Boolean = false,
    accessibilityLabel: String? = null,
) {
    val springs = rememberStashSprings()
    val clamped = value.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = springs.defaultSpatial,
        label = "progressValue",
    )

    val semanticsMod = Modifier.semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(clamped, 0f..1f)
        if (accessibilityLabel != null) contentDescription = accessibilityLabel
    }

    if (wavy) {
        val density = LocalDensity.current
        val strokeWidthPx = with(density) { height.toPx() }
        val stroke = Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        val trackStroke = Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Round,
        )
        val boxHeight = height + 8.dp
        LinearWavyProgressIndicator(
            progress = { animatedProgress },
            modifier = modifier
                .fillMaxWidth()
                .height(boxHeight)
                .then(semanticsMod),
            color = color,
            trackColor = trackColor,
            stroke = stroke,
            trackStroke = trackStroke,
            gapSize = 4.dp,
            stopSize = 4.dp,
            amplitude = WavyProgressIndicatorDefaults.indicatorAmplitude,
            wavelength = 40.dp,
            waveSpeed = 0.dp,
        )
    } else {
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .then(semanticsMod),
            color = color,
            trackColor = trackColor,
            strokeCap = StrokeCap.Round,
            gapSize = 4.dp,
            drawStopIndicator = {
                drawStopIndicator(
                    drawScope = this,
                    stopSize = 4.dp,
                    color = color,
                    strokeCap = StrokeCap.Round,
                )
            },
        )
    }
}

private fun drawStopIndicator(
    drawScope: androidx.compose.ui.graphics.drawscope.DrawScope,
    stopSize: Dp,
    color: Color,
    strokeCap: StrokeCap,
) {
    with(drawScope) {
        val adjustedStopSize = minOf(stopSize.toPx(), size.height)
        val offset = (size.height - adjustedStopSize) / 2f
        if (strokeCap == StrokeCap.Round) {
            drawCircle(
                color = color,
                radius = adjustedStopSize / 2f,
                center = androidx.compose.ui.geometry.Offset(
                    x = size.width - adjustedStopSize / 2f - offset,
                    y = size.height / 2f,
                ),
            )
        } else {
            drawRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(
                    x = size.width - adjustedStopSize - offset,
                    y = offset,
                ),
                size = androidx.compose.ui.geometry.Size(adjustedStopSize, adjustedStopSize),
            )
        }
    }
}
