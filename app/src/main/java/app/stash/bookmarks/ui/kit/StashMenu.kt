package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.Corner
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

data class MenuOption<K>(
    val key: K,
    val label: String,
    val icon: IconName? = null,
)

/**
 * M3 Expressive vertical menu backed by native `DropdownMenu` + `DropdownMenuItem`:
 * a `surfaceContainer` card (16.dp corners, 200.dp min width) where the selected option sits
 * inside a `secondaryContainer` pill (12.dp corners) with a leading check icon.
 */
@Composable
fun <K> StashMenu(
    expanded: Boolean,
    options: List<MenuOption<K>>,
    selected: K?,
    onSelect: (K) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 4.dp),
) {
    val colors = StashTheme.colors

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier
            .widthIn(min = 200.dp)
            .padding(horizontal = 4.dp),
        offset = offset,
        shape = RoundedCornerShape(Corner.large),
        containerColor = colors.surfaceContainer,
        tonalElevation = 0.dp,
        shadowElevation = 3.dp,
    ) {
        options.forEach { option ->
            val isSelected = option.key == selected
            val itemShape = RoundedCornerShape(Corner.medium)
            DropdownMenuItem(
                text = {
                    StashText(
                        text = option.label,
                        variant = StashTypeVariant.LabelLarge,
                        color = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
                    )
                },
                onClick = {
                    onSelect(option.key)
                    onDismiss()
                },
                modifier = Modifier
                    .padding(vertical = 1.dp)
                    .height(48.dp)
                    .clip(itemShape)
                    .background(if (isSelected) colors.secondaryContainer else Color.Transparent),
                leadingIcon = {
                    when {
                        isSelected -> Ico(
                            name = IconName.Check,
                            size = 20.dp,
                            tint = colors.onSecondaryContainer,
                        )
                        option.icon != null -> Ico(
                            name = option.icon,
                            size = 20.dp,
                            tint = colors.onSurfaceVariant,
                        )
                        else -> Spacer(modifier = Modifier.width(20.dp))
                    }
                },
                colors = MenuDefaults.itemColors(
                    textColor = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
                    leadingIconColor = if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                ),
            )
        }
    }
}
