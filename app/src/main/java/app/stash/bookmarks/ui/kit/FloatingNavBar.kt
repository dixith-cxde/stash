package app.stash.bookmarks.ui.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.LocalChromeHidden
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

data class NavItem(
    val key: String,
    val label: String,
    val icon: IconName,
    val selectedIcon: IconName,
)

/**
 * Tab bar: the native M3 Expressive [HorizontalFloatingToolbar] with the add FAB attached at its
 * end. Destinations are toggle buttons; only the active one shows its label. Scrolling content
 * down collapses the toolbar to just the FAB (the toolbar's own expand/collapse motion). The FAB
 * opens the add menu, whose pills rise above it with a light scrim; Back or a scrim tap closes it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingNavBar(
    items: List<NavItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    fabLabel: String,
    fabItems: List<FabMenuItem>,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val chromeHidden = LocalChromeHidden.current?.hidden?.value ?: 0f
    val away = LocalChromeHidden.current?.away?.value ?: 0f
    var menuOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = menuOpen) { menuOpen = false }

    val scrimAlpha by animateFloatAsState(
        targetValue = if (menuOpen) 0.32f else 0f,
        animationSpec = springs.fastEffects,
        label = "fabScrim",
    )
    val fabTurn by animateFloatAsState(
        targetValue = if (menuOpen) 45f else 0f,
        animationSpec = springs.fastSpatial,
        label = "fabTurn",
    )

    Box(modifier.fillMaxSize()) {
        if (scrimAlpha > 0.01f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colors.scrim.copy(alpha = scrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { menuOpen = false },
                    ),
            )
        }

        // Add menu: right-aligned with the screen's edge (like the native FAB menu), stacked
        // above the toolbar with tight 4dp gaps.
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = StashLayout.navBarBottom + 64.dp + 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            fabItems.forEachIndexed { i, item ->
                val fromEnd = fabItems.size - 1 - i
                AnimatedVisibility(
                    visible = menuOpen,
                    enter = fadeIn(springs.fastEffects) +
                        slideInVertically(springs.fastSpatialSpec()) { it / 2 * (fromEnd + 1) } +
                        scaleIn(springs.fastSpatial, initialScale = 0.8f),
                    exit = fadeOut(springs.fastEffects) + scaleOut(springs.fastSpatial, targetScale = 0.8f) +
                        slideOutVertically(springs.fastSpatialSpec()) { it / 2 * (fromEnd + 1) },
                ) {
                    FabMenuItemPill(
                        item = item,
                        onClick = {
                            menuOpen = false
                            item.onPress()
                        },
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = StashLayout.navBarBottom)
                .graphicsLayer {
                    translationY = away * 160.dp.toPx()
                    alpha = 1f - away
                },
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HorizontalFloatingToolbar(
                expanded = chromeHidden < 0.5f || menuOpen,
                floatingActionButton = {
                    FloatingToolbarDefaults.VibrantFloatingActionButton(
                        onClick = { menuOpen = !menuOpen },
                        // Bright primary: the one thing on Home that should pop.
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                        modifier = Modifier.semantics {
                            contentDescription = if (menuOpen) "Close" else fabLabel
                        },
                    ) {
                        Ico(
                            name = IconName.Add,
                            size = 28.dp,
                            tint = androidx.compose.material3.LocalContentColor.current,
                            modifier = Modifier.graphicsLayer { rotationZ = fabTurn },
                        )
                    }
                },
                colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
            ) {
                items.forEach { item ->
                    NavToggle(
                        item = item,
                        selected = item.key == selectedKey,
                        onClick = {
                            menuOpen = false
                            if (item.key != selectedKey) onSelect(item.key)
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NavToggle(item: NavItem, selected: Boolean, onClick: () -> Unit) {
    val colors = StashTheme.colors
    if (selected) {
        ToggleButton(
            checked = true,
            onCheckedChange = { onClick() },
            // Fully round, matching the toolbar's own pill ends.
            shapes = androidx.compose.material3.ToggleButtonShapes(
                shape = androidx.compose.foundation.shape.CircleShape,
                pressedShape = androidx.compose.foundation.shape.CircleShape,
                checkedShape = androidx.compose.foundation.shape.CircleShape,
            ),
            colors = ToggleButtonDefaults.colors(
                checkedContainerColor = colors.secondaryContainer,
                checkedContentColor = colors.onSecondaryContainer,
            ),
            modifier = Modifier
                .height(48.dp)
                .semantics {
                    this.selected = true
                    role = Role.Tab
                },
        ) {
            Ico(name = item.selectedIcon, size = 24.dp, tint = colors.onSecondaryContainer)
            Row(Modifier.padding(start = 8.dp)) {
                StashText(
                    text = item.label,
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    color = colors.onSecondaryContainer,
                    maxLines = 1,
                )
            }
        }
    } else {
        IconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.semantics {
                contentDescription = item.label
                this.selected = false
                role = Role.Tab
            },
        ) {
            Ico(name = item.icon, size = 24.dp, tint = colors.onSurfaceVariant)
        }
    }
}
