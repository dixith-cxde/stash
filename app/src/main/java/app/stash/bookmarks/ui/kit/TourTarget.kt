package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TourRect(
    val xPx: Float,
    val yPx: Float,
    val widthPx: Float,
    val heightPx: Float,
    val radiusDp: Dp = 0.dp,
)

/**
 * Window coordinates of Home tour spotlight targets, updated via [TourTarget].
 */
object TourTargetsRegistry {
    private val _rects = MutableStateFlow<Map<String, TourRect>>(emptyMap())
    val rects: StateFlow<Map<String, TourRect>> = _rects.asStateFlow()

    fun set(id: String, rect: TourRect) {
        _rects.value = _rects.value + (id to rect)
    }

    fun clear(id: String) {
        _rects.value = _rects.value - id
    }
}

/**
 * Marks a composable as a Home tour spotlight target, recording its window bounds whenever laid out.
 */
@Composable
fun TourTarget(
    id: String,
    radius: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            val bounds = coords.boundsInWindow()
            if (bounds.width > 0f && bounds.height > 0f) {
                TourTargetsRegistry.set(
                    id = id,
                    rect = TourRect(
                        xPx = bounds.left,
                        yPx = bounds.top,
                        widthPx = bounds.width,
                        heightPx = bounds.height,
                        radiusDp = radius,
                    ),
                )
            }
        },
    ) {
        content()
    }
}
