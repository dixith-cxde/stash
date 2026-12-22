package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.Corner
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

object StashToolbarDefaults {
    val Height = 64.dp
    val Clearance = Height + 16.dp + 24.dp
}

data class ToolbarFab(
    val label: String,
    val icon: IconName,
    val onPress: () -> Unit,
)

/**
 * M3 Expressive floating toolbar backed by native `HorizontalFloatingToolbar` pinned 16.dp above
 * the navigation bar inset, with an optional extended pill FAB (`primaryContainer` when standard,
 * `tertiaryContainer` when vibrant).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StashFloatingToolbar(
    modifier: Modifier = Modifier,
    vibrant: Boolean = false,
    fab: ToolbarFab? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = StashTheme.colors
    val toolbarColors = if (vibrant) {
        FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    } else {
        FloatingToolbarDefaults.standardFloatingToolbarColors()
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = StashLayout.gutter, end = StashLayout.gutter, bottom = 16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HorizontalFloatingToolbar(
                expanded = true,
                modifier = Modifier.height(StashToolbarDefaults.Height),
                colors = toolbarColors,
                contentPadding = PaddingValues(horizontal = 8.dp),
                shape = CircleShape,
                expandedShadowElevation = 6.dp,
                collapsedShadowElevation = 6.dp,
                content = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        content = content,
                    )
                },
            )

            if (fab != null) {
                val fabBg = if (vibrant) colors.tertiaryContainer else colors.primaryContainer
                val fabFg = if (vibrant) colors.onTertiaryContainer else colors.onPrimaryContainer
                PressableSurface(
                    corner = Corner.large,
                    pressedCorner = Corner.medium,
                    onPress = fab.onPress,
                    accessibilityLabel = fab.label,
                    accessibilityRole = Role.Button,
                    modifier = Modifier
                        .height(StashToolbarDefaults.Height)
                        .shadow(elevation = 6.dp, shape = androidx.compose.foundation.shape.RoundedCornerShape(Corner.large))
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(Corner.large))
                        .background(fabBg),
                ) {
                    Row(
                        modifier = Modifier
                            .height(StashToolbarDefaults.Height)
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Ico(name = fab.icon, size = 24.dp, tint = fabFg)
                        StashText(
                            text = fab.label,
                            variant = StashTypeVariant.TitleMediumEmphasized,
                            color = fabFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
