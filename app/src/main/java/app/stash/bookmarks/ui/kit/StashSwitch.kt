package app.stash.bookmarks.ui.kit

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName

/**
 * M3 Expressive switch backed by native `androidx.compose.material3.Switch`,
 * matching `src/ui/Switch.tsx` (52x32 track, 16->24->28 handle, check icon when checked).
 */
@Composable
fun StashSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    accessibilityLabel: String? = null,
    decorative: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val switchModifier = modifier.then(
        when {
            decorative -> Modifier.clearAndSetSemantics { }
            accessibilityLabel != null -> Modifier.semantics { contentDescription = accessibilityLabel }
            else -> Modifier
        },
    )

    Switch(
        checked = checked,
        onCheckedChange = if (decorative) null else onCheckedChange,
        modifier = switchModifier,
        enabled = enabled,
        thumbContent = if (checked) {
            {
                Ico(
                    name = IconName.Check,
                    size = 16.dp,
                    tint = colors.onPrimaryContainer,
                )
            }
        } else {
            null
        },
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPrimary,
            checkedTrackColor = colors.primary,
            checkedIconColor = colors.onPrimaryContainer,
            uncheckedThumbColor = colors.outline,
            uncheckedTrackColor = colors.surfaceContainerHighest,
            uncheckedBorderColor = colors.outline,
        ),
    )
}
