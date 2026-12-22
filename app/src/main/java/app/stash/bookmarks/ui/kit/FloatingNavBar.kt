package app.stash.bookmarks.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.LocalChromeHidden
import app.stash.bookmarks.ui.motion.rememberSelectionProgress
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Corner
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

private val BAR_PADDING = 8.dp
private val INDICATOR_HEIGHT = 48.dp
private val OUTER_CORNER = StashLayout.navBarHeight / 2
private val INNER_CORNER = Corner.small
private val GROUP_GAP = 4.dp
private const val ACTIVE_GROW = 2.5f
private const val FAB_GROWN_SCALE = 80f / 64f
private val FAB_GROWN_CORNER = 16.dp

/**
 * Floating navigation bar with connected add FAB beside it (`bar`: round left 32.dp, tight right
 * 8.dp; `FAB`: tight left 8.dp, round right 32.dp). Only the active destination displays its label
 * inside the `secondaryContainer` pill indicator; the active slot widens on `defaultSpatial`.
 * Scrolling down hides only the bar while the FAB grows smoothly into a standalone Medium FAB.
 * Tapping the FAB opens the native `FloatingActionButtonMenu` ([StashFabMenu]).
 */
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
    val chromeController = LocalChromeHidden.current
    val density = LocalDensity.current
    val h = chromeController?.hidden?.value ?: 0f
    var menuExpanded by remember { mutableStateOf(false) }

    val awayPx = with(density) { (StashLayout.navBarHeight + StashLayout.navBarBottom + 48.dp).toPx() }
    val barShape = RoundedCornerShape(
        topStart = OUTER_CORNER,
        bottomStart = OUTER_CORNER,
        topEnd = INNER_CORNER,
        bottomEnd = INNER_CORNER,
    )

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    start = StashLayout.gutter,
                    end = StashLayout.gutter,
                    bottom = StashLayout.navBarBottom,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GROUP_GAP),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(StashLayout.navBarHeight)
                    .graphicsLayer {
                        alpha = 1f - h * 0.6f
                        translationY = h * awayPx
                    }
                    .shadow(elevation = 6.dp, shape = barShape, clip = false)
                    .clip(barShape)
                    .background(colors.surfaceContainerHigh)
                    .padding(horizontal = BAR_PADDING),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items.forEach { item ->
                    val isSelected = item.key == selectedKey
                    NavSlot(
                        item = item,
                        selected = isSelected,
                        onClick = { if (!isSelected) onSelect(item.key) },
                    )
                }
            }

            // Reserve exact FAB slot width so the bar terminates cleanly 4.dp before the FAB.
            Spacer(modifier = Modifier.width(StashLayout.navBarHeight))
        }

        StashFabMenu(
            items = fabItems,
            expanded = menuExpanded,
            onExpandedChange = { menuExpanded = it },
            fabLabel = fabLabel,
            fabSize = StashLayout.navBarHeight,
            innerCorner = INNER_CORNER,
            outerCorner = OUTER_CORNER,
            chromeHiddenFraction = h,
            grownScale = FAB_GROWN_SCALE,
            grownCorner = FAB_GROWN_CORNER,
            modifier = Modifier
                .navigationBarsPadding()
                .padding(
                    end = StashLayout.gutter,
                    bottom = StashLayout.navBarBottom,
                ),
        )
    }
}

@Composable
private fun RowScope.NavSlot(
    item: NavItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val sel = rememberSelectionProgress(
        selected = selected,
        shapeSpec = springs.defaultSpatial,
        colorSpec = springs.defaultEffects,
    )
    val shapeProgress = sel.shape.value
    val colorProgress = sel.color.value
    val slotWeight by animateFloatAsState(
        targetValue = 1f + shapeProgress * (ACTIVE_GROW - 1f),
        animationSpec = springs.defaultSpatial,
        label = "navSlotWeight",
    )
    val pillBg = colors.secondaryContainer.copy(alpha = colorProgress.coerceIn(0f, 1f))

    PressableSurface(
        kind = app.stash.bookmarks.ui.motion.PressMorphKind.BUTTON,
        corner = INDICATOR_HEIGHT / 2,
        pressedScale = 0.94f,
        onPress = onClick,
        accessibilityLabel = item.label,
        accessibilityRole = Role.Tab,
        modifier = Modifier
            .weight(slotWeight.coerceAtLeast(1f))
            .height(INDICATOR_HEIGHT)
            .semantics { this.selected = selected },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(pillBg)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (colorProgress < 0.99f) {
                    Ico(
                        name = item.icon,
                        size = 24.dp,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.graphicsLayer { alpha = 1f - colorProgress },
                    )
                }
                if (colorProgress > 0.01f) {
                    Ico(
                        name = item.selectedIcon,
                        size = 24.dp,
                        tint = colors.onSecondaryContainer,
                        modifier = Modifier.graphicsLayer { alpha = colorProgress },
                    )
                }
            }

            if (shapeProgress > 0.02f) {
                Spacer(modifier = Modifier.width((8f * shapeProgress.coerceAtLeast(0f)).dp))
                StashText(
                    text = item.label,
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    color = colors.onSecondaryContainer,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.graphicsLayer {
                        alpha = colorProgress.coerceIn(0f, 1f)
                    },
                )
            }
        }
    }
}
