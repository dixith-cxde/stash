package app.stash.bookmarks.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberGlideBounds
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlin.math.roundToInt

data class SegmentedTabItem<K>(
    val key: K,
    val label: String,
)

private val TAB_PAD = 4.dp
private val TAB_HEIGHT = 40.dp

/**
 * Single-choice tabs as the native M3 Expressive connected button group: one [ToggleButton] per
 * option, joined with the connected leading / middle / trailing shapes; the checked one turns
 * fully round and fills with `secondaryContainer`. [trackColor] is the unchecked fill.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <K> SegmentedTabs(
    items: List<SegmentedTabItem<K>>,
    value: K,
    onChange: (K) -> Unit,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    trackColor: Color = StashTheme.colors.surface,
) {
    if (items.isEmpty()) return
    val colors = StashTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = accessibilityLabel },
        horizontalArrangement = Arrangement.spacedBy(androidx.compose.material3.ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        items.forEachIndexed { index, item ->
            val checked = item.key == value
            androidx.compose.material3.ToggleButton(
                checked = checked,
                onCheckedChange = { if (!checked) onChange(item.key) },
                shapes = when (index) {
                    0 -> androidx.compose.material3.ButtonGroupDefaults.connectedLeadingButtonShapes()
                    items.lastIndex -> androidx.compose.material3.ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> androidx.compose.material3.ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = androidx.compose.material3.ToggleButtonDefaults.colors(
                    containerColor = trackColor,
                    contentColor = colors.onSurfaceVariant,
                    checkedContainerColor = colors.secondaryContainer,
                    checkedContentColor = colors.onSecondaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(TAB_HEIGHT)
                    .semantics {
                        this.selected = checked
                        role = Role.Tab
                    },
            ) {
                StashText(
                    text = item.label,
                    variant = StashTypeVariant.LabelLarge,
                    color = if (checked) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = androidx.compose.ui.text.TextStyle(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}
