package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.StashTheme
import kotlinx.coroutines.launch

/**
 * Modal bottom sheet backed by native Material 3 `ModalBottomSheet` matching Stash's exact
 * sheet styling: 32.dp top corners, `surfaceContainerLow` fill, 36x4.dp `outline` drag handle,
 * 16.dp horizontal padding, IME/navigation bar safe insets, and 85% max height (or full screen
 * below status bar when [fill] is true).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StashSheet(
    onDismiss: () -> Unit,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    persistent: Boolean = false,
    fill: Boolean = false,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val colors = StashTheme.colors
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp

    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) {
                onDismiss()
            }
        }
    }

    // The height cap goes on the content, never on the sheet's own modifier: M3 places the
    // sheet at the bottom of the constraints it is given, so capping the sheet itself left a
    // gap under it (bigger the shorter the sheet).
    val heightModifier = if (fill) {
        Modifier.fillMaxHeight(0.95f)
    } else {
        Modifier.heightIn(max = screenHeightDp * 0.85f)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Keep the sheet's top clear of the status bar in the edge-to-edge window.
        modifier = modifier.semantics { contentDescription = accessibilityLabel },
        sheetState = sheetState,
        sheetGesturesEnabled = true,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        scrimColor = colors.scrim.copy(alpha = 0.45f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 14.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.outline),
            )
        },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        properties = if (persistent) {
            ModalBottomSheetProperties(
                shouldDismissOnBackPress = true,
                shouldDismissOnClickOutside = false,
            )
        } else {
            ModalBottomSheetDefaults.properties
        },
    ) {
        Column(
            modifier = Modifier
                .then(heightModifier)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 20.dp),
        ) {
            content(close)
        }
    }
}

/**
 * Scrollable body region inside a [StashSheet]. Shrinks cleanly within the sheet bounds
 * while keeping header/footer controls outside fixed.
 */
@Composable
fun StashSheetScrollView(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState),
        content = content,
    )
}
