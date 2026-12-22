package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.rememberChromeNestedScroll
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * Simple tab placeholder showing the screen's `EditorialLarge` title over a scrollable `surface`.
 */
@Composable
fun ScreenPlaceholder(
    title: String,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val chromeNestedScroll = rememberChromeNestedScroll()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surface)
            .then(
                if (chromeNestedScroll != null) {
                    Modifier.nestedScroll(chromeNestedScroll)
                } else {
                    Modifier
                },
            )
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(
                start = StashLayout.textInset,
                end = 20.dp,
                top = 20.dp,
                bottom = StashLayout.navBarClearance,
            ),
    ) {
        StashText(
            text = title,
            variant = StashTypeVariant.EditorialLarge,
        )
    }
}
