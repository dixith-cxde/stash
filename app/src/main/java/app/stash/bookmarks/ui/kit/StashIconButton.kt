@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName

enum class StashIconButtonVariant {
    STANDARD,
    FILLED,
    TONAL,
    OUTLINED,
}

/**
 * M3 Expressive icon button backed by native `IconButton` / `IconToggleButton` variants
 * (`IconButtonShapes` and `IconToggleButtonShapes`), matching `src/ui/IconButton.tsx`.
 */
@Composable
fun StashIconButton(
    icon: IconName,
    accessibilityLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedIcon: IconName? = null,
    variant: StashIconButtonVariant = StashIconButtonVariant.STANDARD,
    size: Dp = 48.dp,
    width: Dp? = null,
    selected: Boolean? = null,
    selectedContainerColor: Color? = null,
    selectedContentColor: Color? = null,
    corners: Corners4? = null,
    squareCorner: Dp = if (size >= 56.dp) 16.dp else 12.dp,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val w = width ?: size
    val round = size / 2
    val pressedCorner = if (size >= 56.dp) 12.dp else 8.dp
    val iconSize = if (size >= 56.dp) 24.dp else 22.dp

    val restShape = corners?.toShape() ?: RoundedCornerShape(round)
    val pressedShape = RoundedCornerShape(pressedCorner)
    val sizedModifier = modifier.size(width = w, height = size)

    if (selected == null) {
        val shapes = IconButtonShapes(shape = restShape, pressedShape = pressedShape)
        val iconColor = when (variant) {
            StashIconButtonVariant.STANDARD -> colors.onSurfaceVariant
            StashIconButtonVariant.FILLED -> colors.onPrimary
            StashIconButtonVariant.TONAL -> colors.onSecondaryContainer
            StashIconButtonVariant.OUTLINED -> colors.onSurfaceVariant
        }
        val glyph: @Composable () -> Unit = {
            Ico(name = icon, size = iconSize, tint = iconColor, contentDescription = accessibilityLabel)
        }
        when (variant) {
            StashIconButtonVariant.STANDARD -> IconButton(
                onClick = onClick,
                shapes = shapes,
                modifier = sizedModifier,
                enabled = enabled,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = colors.onSurfaceVariant,
                ),
                content = glyph,
            )
            StashIconButtonVariant.FILLED -> FilledIconButton(
                onClick = onClick,
                shapes = shapes,
                modifier = sizedModifier,
                enabled = enabled,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                ),
                content = glyph,
            )
            StashIconButtonVariant.TONAL -> FilledTonalIconButton(
                onClick = onClick,
                shapes = shapes,
                modifier = sizedModifier,
                enabled = enabled,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                ),
                content = glyph,
            )
            StashIconButtonVariant.OUTLINED -> OutlinedIconButton(
                onClick = onClick,
                shapes = shapes,
                modifier = sizedModifier,
                enabled = enabled,
                colors = IconButtonDefaults.outlinedIconButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = colors.onSurfaceVariant,
                ),
                border = BorderStroke(1.dp, colors.outlineVariant),
                content = glyph,
            )
        }
        return
    }

    val uncheckedShape = corners?.toShape() ?: RoundedCornerShape(squareCorner)
    val checkedShape = RoundedCornerShape(round)
    val toggleShapes = IconToggleButtonShapes(
        shape = uncheckedShape,
        pressedShape = pressedShape,
        checkedShape = checkedShape,
    )
    val offBg = when (variant) {
        StashIconButtonVariant.STANDARD -> Color.Transparent
        StashIconButtonVariant.FILLED -> colors.primary
        StashIconButtonVariant.TONAL -> colors.secondaryContainer
        StashIconButtonVariant.OUTLINED -> Color.Transparent
    }
    val offFg = when (variant) {
        StashIconButtonVariant.STANDARD -> colors.onSurfaceVariant
        StashIconButtonVariant.FILLED -> colors.onPrimary
        StashIconButtonVariant.TONAL -> colors.onSecondaryContainer
        StashIconButtonVariant.OUTLINED -> colors.onSurfaceVariant
    }
    val onBg = selectedContainerColor ?: colors.tertiary
    val onFg = selectedContentColor ?: colors.onTertiary

    val toggleColors = when (variant) {
        StashIconButtonVariant.STANDARD -> IconButtonDefaults.iconToggleButtonColors(
            containerColor = offBg,
            contentColor = offFg,
            checkedContainerColor = onBg,
            checkedContentColor = onFg,
        )
        StashIconButtonVariant.FILLED -> IconButtonDefaults.filledIconToggleButtonColors(
            containerColor = offBg,
            contentColor = offFg,
            checkedContainerColor = onBg,
            checkedContentColor = onFg,
        )
        StashIconButtonVariant.TONAL -> IconButtonDefaults.filledTonalIconToggleButtonColors(
            containerColor = offBg,
            contentColor = offFg,
            checkedContainerColor = onBg,
            checkedContentColor = onFg,
        )
        StashIconButtonVariant.OUTLINED -> IconButtonDefaults.outlinedIconToggleButtonColors(
            containerColor = offBg,
            contentColor = offFg,
            checkedContainerColor = onBg,
            checkedContentColor = onFg,
        )
    }

    val activeIcon = if (selected) (selectedIcon ?: icon) else icon
    val activeTint = if (selected) onFg else offFg
    val glyph: @Composable () -> Unit = {
        Ico(name = activeIcon, size = iconSize, tint = activeTint, contentDescription = accessibilityLabel)
    }

    when (variant) {
        StashIconButtonVariant.STANDARD -> IconToggleButton(
            checked = selected,
            onCheckedChange = { onClick() },
            shapes = toggleShapes,
            modifier = sizedModifier,
            enabled = enabled,
            colors = toggleColors,
            content = glyph,
        )
        StashIconButtonVariant.FILLED -> FilledIconToggleButton(
            checked = selected,
            onCheckedChange = { onClick() },
            shapes = toggleShapes,
            modifier = sizedModifier,
            enabled = enabled,
            colors = toggleColors,
            content = glyph,
        )
        StashIconButtonVariant.TONAL -> FilledTonalIconToggleButton(
            checked = selected,
            onCheckedChange = { onClick() },
            shapes = toggleShapes,
            modifier = sizedModifier,
            enabled = enabled,
            colors = toggleColors,
            content = glyph,
        )
        StashIconButtonVariant.OUTLINED -> OutlinedIconToggleButton(
            checked = selected,
            onCheckedChange = { onClick() },
            shapes = toggleShapes,
            modifier = sizedModifier,
            enabled = enabled,
            colors = toggleColors,
            border = BorderStroke(1.dp, colors.outlineVariant),
            content = glyph,
        )
    }
}
