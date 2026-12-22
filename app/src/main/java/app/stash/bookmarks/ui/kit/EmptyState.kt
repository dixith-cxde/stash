package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.MorphingShapeView
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/** Rounded, friendly shapes for empty states (no spiky, pixel, or excluded shapes). */
private val EMPTY_SHAPES: List<MaterialShapeName> = listOf(
    MaterialShapeName.COOKIE_4_SIDED,
    MaterialShapeName.COOKIE_6_SIDED,
    MaterialShapeName.COOKIE_7_SIDED,
    MaterialShapeName.COOKIE_9_SIDED,
    MaterialShapeName.COOKIE_12_SIDED,
    MaterialShapeName.CLOVER_4_LEAF,
    MaterialShapeName.CLOVER_8_LEAF,
    MaterialShapeName.SOFT_BURST,
    MaterialShapeName.SOFT_BOOM,
    MaterialShapeName.SUNNY,
    MaterialShapeName.VERY_SUNNY,
    MaterialShapeName.FLOWER,
    MaterialShapeName.GEM,
    MaterialShapeName.PENTAGON,
    MaterialShapeName.ARCH,
    MaterialShapeName.BUN,
    MaterialShapeName.GHOSTISH,
    MaterialShapeName.PUFFY_DIAMOND,
    MaterialShapeName.CLAM_SHELL,
    MaterialShapeName.FAN,
    MaterialShapeName.OVAL,
    MaterialShapeName.DIAMOND,
)

private var lastEmptyShape: MaterialShapeName? = null

private fun nextEmptyShape(): MaterialShapeName {
    val pool = EMPTY_SHAPES.filter { it != lastEmptyShape }
    val picked = pool.random()
    lastEmptyShape = picked
    return picked
}

/**
 * Friendly empty state: a 120.dp expressive shape in `secondaryContainer` that morphs to a new
 * shape whenever the message changes.
 */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    var lastTitle by remember { mutableStateOf(title) }
    var shape by remember { mutableStateOf(nextEmptyShape()) }

    if (lastTitle != title) {
        lastTitle = title
        shape = nextEmptyShape()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 40.dp, end = 40.dp, top = 32.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MorphingShapeView(
            shape = shape,
            size = 120.dp,
            color = colors.secondaryContainer,
        )
        StashText(
            text = title,
            variant = StashTypeVariant.TitleLargeEmphasized,
            textAlign = TextAlign.Center,
        )
        StashText(
            text = body,
            variant = StashTypeVariant.BodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
