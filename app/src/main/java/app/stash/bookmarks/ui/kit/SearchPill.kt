package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.rememberContainerSource
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

private val SEARCH_PILL_CORNER = 32.dp

/**
 * The Home search field (64.dp pill). Tapping captures its window rect via [rememberContainerSource]
 * and opens the keyword search route with a container transform.
 */
@Composable
fun SearchPill(
    onOpen: (originId: String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search your stash",
) {
    val colors = StashTheme.colors
    val bg = colors.surfaceContainerHigh
    val source = rememberContainerSource(
        corner = SEARCH_PILL_CORNER,
        color = bg,
        onNavigate = onOpen,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = StashLayout.gutter)
            .padding(top = 16.dp)
            .alpha(if (source.hidden) 0f else 1f),
    ) {
        TourTarget(id = "search", radius = SEARCH_PILL_CORNER) {
            PressableSurface(
                corner = SEARCH_PILL_CORNER,
                pressedCorner = 22.dp,
                pressedScale = 0.98f,
                onPressMeasured = { rect -> source.openAt(rect) },
                onPress = { source.openAt(null) },
                accessibilityLabel = placeholder,
                accessibilityRole = Role.Button,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(SEARCH_PILL_CORNER))
                    .background(bg),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Ico(
                        name = IconName.Search,
                        size = 24.dp,
                        tint = colors.onSurfaceVariant,
                    )
                    StashText(
                        text = placeholder,
                        variant = StashTypeVariant.BodyLarge,
                        color = colors.onSurfaceVariant,
                        style = androidx.compose.ui.text.TextStyle(fontWeight = FontWeight.Medium),
                    )
                }
            }
        }
    }
}
