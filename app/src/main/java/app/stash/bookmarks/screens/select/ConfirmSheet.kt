package app.stash.bookmarks.screens.select

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashSheet
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * A yes/no question in a sheet (bulk delete). The sheet starts animating away before
 * [onConfirm] runs. Port of `src/features/select/ConfirmSheet.tsx`.
 */
@Composable
fun ConfirmSheet(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = StashTheme.colors
    StashSheet(onDismiss = onDismiss, accessibilityLabel = title) { close ->
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StashText(
                text = title,
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            StashText(
                text = body,
                variant = StashTypeVariant.BodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StashButton(
                    onClick = close,
                    label = "Cancel",
                    variant = StashButtonVariant.TONAL,
                    modifier = Modifier.weight(1f),
                )
                StashButton(
                    onClick = {
                        close()
                        onConfirm()
                    },
                    label = confirmLabel,
                    icon = IconName.Delete,
                    containerColor = colors.error,
                    contentColor = colors.onError,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
