package app.stash.bookmarks.ui.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Corner
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

data class FabMenuItem(
    val label: String,
    val icon: IconName,
    val onPress: () -> Unit,
)

/**
 * M3 Expressive FAB menu backed by native `FloatingActionButtonMenu` + `FloatingActionButtonMenuItem`.
 * Opens upward from the FAB, which morphs into the menu's close button; 2–6 fully rounded pill items
 * in `primaryContainer` / `onPrimaryContainer` (56.dp tall, `TitleMediumEmphasized`), with a light
 * scrim (`0.32f` alpha) and Back dismissal.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun StashFabMenu(
    items: List<FabMenuItem>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    fabLabel: String,
    modifier: Modifier = Modifier,
    fabSize: Dp = StashLayout.navBarHeight,
    innerCorner: Dp = Corner.small,
    outerCorner: Dp = StashLayout.navBarHeight / 2,
    chromeHiddenFraction: Float = 0f,
    grownScale: Float = 80f / 64f,
    grownCorner: Dp = 16.dp,
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()

    BackHandler(enabled = expanded) {
        onExpandedChange(false)
    }

    val scrimAlpha by animateFloatAsState(
        targetValue = if (expanded) 0.32f else 0f,
        animationSpec = springs.fastEffects,
        label = "fabScrimAlpha",
    )

    val h = chromeHiddenFraction.coerceIn(0f, 1f)
    val scale = 1f + h * (grownScale - 1f)
    val currentInner by animateDpAsState(
        targetValue = innerCorner + (grownCorner - innerCorner) * h,
        animationSpec = springs.defaultSpatialSpec(),
        label = "fabInnerCorner",
    )
    val currentOuter by animateDpAsState(
        targetValue = outerCorner + (grownCorner - outerCorner) * h,
        animationSpec = springs.defaultSpatialSpec(),
        label = "fabOuterCorner",
    )

    val closeRotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -45f,
        animationSpec = springs.fastSpatial,
        label = "fabIconRot",
    )

    val containerColor by animateColorAsState(
        targetValue = colors.primary,
        animationSpec = springs.fastEffectsSpec(),
        label = "fabContainerColor",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        if (expanded || scrimAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.scrim.copy(alpha = scrimAlpha))
                    .then(
                        if (expanded) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onExpandedChange(false) },
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
        }

        FloatingActionButtonMenu(
            expanded = expanded,
            modifier = modifier.align(Alignment.BottomEnd),
            horizontalAlignment = Alignment.End,
            button = {
                val shape = RoundedCornerShape(
                    topStart = currentInner,
                    bottomStart = currentInner,
                    topEnd = currentOuter,
                    bottomEnd = currentOuter,
                )
                PressableSurface(
                    corner = currentOuter,
                    pressedCorner = Corner.large,
                    onPress = { onExpandedChange(!expanded) },
                    accessibilityLabel = if (expanded) "Close" else fabLabel,
                    accessibilityRole = Role.Button,
                    shapeOverride = shape,
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(1f, 1f)
                        }
                        .size(fabSize)
                        .shadow(elevation = 6.dp, shape = shape, clip = false)
                        .clip(shape)
                        .background(containerColor),
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Ico(
                            name = if (expanded) IconName.Close else IconName.Add,
                            size = 28.dp,
                            tint = colors.onPrimary,
                            modifier = Modifier.graphicsLayer {
                                rotationZ = if (expanded) closeRotation else 0f
                            },
                        )
                    }
                }
            },
        ) {
            items.forEach { item ->
                FloatingActionButtonMenuItem(
                    onClick = {
                        onExpandedChange(false)
                        item.onPress()
                    },
                    text = {
                        StashText(
                            text = item.label,
                            variant = StashTypeVariant.TitleMediumEmphasized,
                            color = colors.onPrimaryContainer,
                        )
                    },
                    icon = {
                        Ico(
                            name = item.icon,
                            size = 24.dp,
                            tint = colors.onPrimaryContainer,
                        )
                    },
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    modifier = Modifier.height(56.dp),
                )
            }
        }
    }
}

/**
 * Standalone pill item matching `FloatingActionButtonMenuItem`'s 56.dp pill dimensions
 * (`primaryContainer`, `onPrimaryContainer`) when rendered outside [FloatingActionButtonMenu].
 */
@Composable
fun FabMenuItemPill(
    item: FabMenuItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    PressableSurface(
        corner = 28.dp,
        pressedCorner = Corner.large,
        onPress = onClick,
        accessibilityLabel = item.label,
        accessibilityRole = Role.Button,
        modifier = modifier
            .height(56.dp)
            .clip(CircleShape)
            .background(colors.primaryContainer)
            .semantics { contentDescription = item.label },
    ) {
        Row(
            modifier = Modifier
                .height(56.dp)
                .padding(start = 20.dp, end = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Ico(name = item.icon, size = 24.dp, tint = colors.onPrimaryContainer)
            StashText(
                text = item.label,
                variant = StashTypeVariant.TitleMediumEmphasized,
                color = colors.onPrimaryContainer,
            )
            Spacer(modifier = Modifier.width(0.dp))
        }
    }
}
