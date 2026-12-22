package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

data class SheetAction(
    val label: String,
    val icon: IconName,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Actions presented in a modal sheet: a segmented group of items, with destructive actions
 * split off into their own segmented group separated by a 12.dp gap.
 */
@Composable
fun ActionSheet(
    actions: List<SheetAction>,
    onDismiss: () -> Unit,
    title: String? = null,
) {
    val colors = StashTheme.colors
    val groups = listOf(
        actions.filter { !it.destructive },
        actions.filter { it.destructive },
    ).filter { it.isNotEmpty() }

    StashSheet(
        onDismiss = onDismiss,
        accessibilityLabel = title ?: "Actions",
    ) { close ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (title != null) {
                StashText(
                    text = title,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            groups.forEach { group ->
                SegmentedListGroup(count = group.size) {
                    group.forEachIndexed { index, action ->
                        val bg = if (action.destructive) colors.errorContainer else colors.surfaceContainerHigh
                        val fg = if (action.destructive) colors.onErrorContainer else colors.onSurface
                        val iconTint = if (action.destructive) colors.onErrorContainer else colors.onSurfaceVariant
                        SegmentedListItemRow(
                            title = action.label,
                            index = index,
                            count = group.size,
                            containerColor = bg,
                            titleColor = fg,
                            leading = {
                                Ico(
                                    name = action.icon,
                                    size = 24.dp,
                                    tint = iconTint,
                                )
                            },
                            onClick = {
                                close()
                                action.onClick()
                            },
                        )
                    }
                }
            }
        }
    }
}
