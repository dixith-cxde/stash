@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ChipShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * M3 Expressive chip backed by native `FilterChip` (with `ChipShapes`: 12dp rest,
 * 8dp pressed, CircleShape selected) and `AssistChip`, matching `src/ui/Chip.tsx`.
 */
@Composable
fun StashChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    icon: IconName? = null,
    accessibilityLabel: String = label,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val restCorner = 12.dp
    val pressedCorner = 8.dp
    val labelStyle = StashTypeVariant.LabelLarge.resolve()

    if (selected != null) {
        val shapes = ChipShapes(
            shape = RoundedCornerShape(restCorner),
            selectedShape = CircleShape,
            pressedShape = RoundedCornerShape(pressedCorner),
        )
        FilterChip(
            selected = selected,
            onClick = onClick,
            label = {
                Text(
                    text = label,
                    style = labelStyle,
                    maxLines = 1,
                )
            },
            shapes = shapes,
            modifier = modifier
                .height(36.dp)
                .semantics { contentDescription = accessibilityLabel },
            enabled = enabled,
            leadingIcon = if (selected) {
                { Ico(name = IconName.Check, size = 18.dp, tint = colors.onSecondaryContainer) }
            } else null,
            colors = FilterChipDefaults.filterChipColors(
                containerColor = Color.Transparent,
                labelColor = colors.onSurfaceVariant,
                selectedContainerColor = colors.secondaryContainer,
                selectedLabelColor = colors.onSecondaryContainer,
                selectedLeadingIconColor = colors.onSecondaryContainer,
            ),
            border = FilterChipDefaults.filterChipBorder(
                enabled = enabled,
                selected = selected,
                borderColor = colors.outlineVariant,
                selectedBorderColor = colors.secondaryContainer,
                borderWidth = 1.dp,
                selectedBorderWidth = 0.dp,
            ),
        )
    } else {
        AssistChip(
            onClick = onClick,
            label = {
                Text(
                    text = label,
                    style = labelStyle,
                    maxLines = 1,
                )
            },
            modifier = modifier
                .height(36.dp)
                .semantics { contentDescription = accessibilityLabel },
            enabled = enabled,
            shape = RoundedCornerShape(restCorner),
            leadingIcon = if (icon != null) {
                { Ico(name = icon, size = 18.dp, tint = colors.primary) }
            } else null,
            colors = AssistChipDefaults.assistChipColors(
                containerColor = Color.Transparent,
                labelColor = colors.onSurfaceVariant,
                leadingIconContentColor = colors.primary,
            ),
            border = BorderStroke(1.dp, colors.outlineVariant),
        )
    }
}

/**
 * Static tag pill shown on items (`src/ui/Chip.tsx`): `#design` on `secondaryContainer`,
 * 12dp corners (8dp when [small]).
 */
@Composable
fun TagPill(
    label: String,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val h = if (small) 24.dp else 36.dp
    val corner = if (small) 8.dp else 12.dp
    val padH = if (small) 10.dp else 12.dp
    Box(
        modifier = modifier
            .height(h)
            .clip(RoundedCornerShape(corner))
            .background(colors.secondaryContainer)
            .padding(horizontal = padH),
        contentAlignment = Alignment.Center,
    ) {
        StashText(
            text = label,
            variant = if (small) StashTypeVariant.LabelMedium else StashTypeVariant.LabelLarge,
            color = colors.onSecondaryContainer,
            maxLines = 1,
        )
    }
}
