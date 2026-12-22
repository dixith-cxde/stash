package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * Fallback error view matching Stash's RN CrashScreen: 96.dp `cookie9Sided` shape in
 * `errorContainer`, friendly reassurance copy, scrollable selectable error text, and
 * "Try again" + "Go home" action buttons.
 */
@Composable
fun CrashScreen(
    errorMessage: String,
    onRetry: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 48.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ShapeView(
            name = MaterialShapeName.COOKIE_9_SIDED,
            size = 96.dp,
            color = colors.errorContainer,
        )
        StashText(
            text = "Something went wrong",
            variant = StashTypeVariant.HeadlineSmallEmphasized,
            textAlign = TextAlign.Center,
        )
        StashText(
            text = "Stash hit an error on this screen. Your saved items are safe.",
            variant = StashTypeVariant.BodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 160.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceContainerLow)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            SelectionContainer {
                StashText(
                    text = errorMessage,
                    variant = StashTypeVariant.BodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StashButton(
                label = "Try again",
                icon = IconName.Redo,
                onClick = onRetry,
                modifier = Modifier.weight(1f),
            )
            StashButton(
                label = "Go home",
                icon = IconName.Home,
                variant = StashButtonVariant.TONAL,
                onClick = onGoHome,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
