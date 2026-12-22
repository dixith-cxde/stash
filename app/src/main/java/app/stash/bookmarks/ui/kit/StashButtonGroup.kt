@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.StashTypeVariant

@Immutable
data class GroupItem<K>(
    val key: K,
    val label: String,
)

/**
 * M3 Expressive connected button group used as a single-select filter, backed by native
 * `ToggleButton` + `ButtonGroupDefaults` (`src/ui/ButtonGroup.tsx`).
 *
 * - Connected 2dp gap, outer ends pill, inner corners 8dp at rest, 4dp pressed, full pill when selected.
 * - Selected segment widens (`1.4f` weight vs `1.0f`) and uses `selectedContainerColor`/`selectedContentColor`.
 */
@Composable
fun <K> StashButtonGroup(
    items: List<GroupItem<K>>,
    value: K,
    onChange: (K) -> Unit,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    selectedContainerColor: Color = MaterialTheme.colorScheme.primary,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val colors = MaterialTheme.colorScheme
    val outer = height / 2
    val innerRest = 8.dp
    val innerPressed = 4.dp

    // Buttons take their label's width. When they fit, the spare width is shared out so the group
    // spans the row; when they don't (narrow phones, long labels), the group scrolls sideways
    // instead of cutting labels short.
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier.semantics { contentDescription = accessibilityLabel },
    ) {
    val viewport = constraints.maxWidth
    androidx.compose.ui.layout.Layout(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        content = {
        items.forEachIndexed { index, item ->
            val selected = item.key == value
            val first = index == 0
            val last = index == items.lastIndex
            val interactionSource = remember(item.key) { MutableInteractionSource() }

            val shapes = ToggleButtonShapes(
                shape = RoundedCornerShape(
                    topStart = if (first) outer else innerRest,
                    bottomStart = if (first) outer else innerRest,
                    topEnd = if (last) outer else innerRest,
                    bottomEnd = if (last) outer else innerRest,
                ),
                pressedShape = RoundedCornerShape(
                    topStart = if (first) outer else innerPressed,
                    bottomStart = if (first) outer else innerPressed,
                    topEnd = if (last) outer else innerPressed,
                    bottomEnd = if (last) outer else innerPressed,
                ),
                checkedShape = CircleShape,
            )

            val buttonColors = ToggleButtonDefaults.colors(
                containerColor = colors.surfaceContainerHigh,
                contentColor = colors.onSurfaceVariant,
                checkedContainerColor = selectedContainerColor,
                checkedContentColor = selectedContentColor,
            )

            ToggleButton(
                checked = selected,
                onCheckedChange = { if (!selected) onChange(item.key) },
                modifier = Modifier
                    .height(height)
                    .semantics {
                        role = Role.RadioButton
                        contentDescription = item.label
                    },
                shapes = shapes,
                colors = buttonColors,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                interactionSource = interactionSource,
            ) {
                val baseStyle = StashTypeVariant.LabelLarge.resolve()
                Text(
                    text = item.label,
                    style = if (selected) baseStyle.copy(fontWeight = FontWeight.Bold) else baseStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        },
    ) { measurables, c ->
        val gap = ButtonGroupDefaults.ConnectedSpaceBetween.roundToPx()
        val natural = measurables.map { it.maxIntrinsicWidth(c.maxHeight) }
        val total = natural.sum() + gap * (measurables.size - 1).coerceAtLeast(0)
        val extra = if (viewport in 1..Int.MAX_VALUE - 1 && total < viewport) {
            (viewport - total) / measurables.size.coerceAtLeast(1)
        } else {
            0
        }
        val placeables = measurables.mapIndexed { i, m ->
            val w = natural[i] + extra
            m.measure(androidx.compose.ui.unit.Constraints.fixedWidth(w).copy(minHeight = 0, maxHeight = c.maxHeight))
        }
        val width = placeables.sumOf { it.width } + gap * (placeables.size - 1).coerceAtLeast(0)
        val h = placeables.maxOfOrNull { it.height } ?: 0
        layout(width, h) {
            var x = 0
            placeables.forEach {
                it.placeRelative(x, 0)
                x += it.width + gap
            }
        }
    }
    }
}
