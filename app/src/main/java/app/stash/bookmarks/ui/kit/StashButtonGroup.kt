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

    Row(
        modifier = modifier.semantics { contentDescription = accessibilityLabel },
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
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
                    .weight(if (selected) 1.4f else 1f)
                    .height(height)
                    .semantics {
                        role = Role.RadioButton
                        contentDescription = item.label
                    },
                shapes = shapes,
                colors = buttonColors,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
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
    }
}
