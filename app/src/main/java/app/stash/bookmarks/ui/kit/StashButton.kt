@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.theme.ButtonSize
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTypeVariant

enum class StashButtonVariant {
    FILLED,
    TONAL,
    OUTLINED,
    TEXT,
}

enum class StashButtonShape {
    ROUND,
    SQUARE,
}

/**
 * M3 Expressive button backed by native `androidx.compose.material3.Button` / `FilledTonalButton` /
 * `OutlinedButton` / `TextButton` with `ButtonShapes`, matching `src/ui/Button.tsx`.
 */
@Composable
fun StashButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    icon: IconName? = null,
    variant: StashButtonVariant = StashButtonVariant.FILLED,
    size: ButtonSizeName = ButtonSizeName.M,
    height: Dp? = null,
    shape: StashButtonShape = StashButtonShape.ROUND,
    corners: Corners4? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
    enabled: Boolean = true,
    accessibilityLabel: String? = label,
) {
    val spec = ButtonSize.of(size)
    val h = height ?: spec.height
    val restShape = when {
        corners != null -> corners.toShape()
        shape == StashButtonShape.ROUND -> RoundedCornerShape(h / 2)
        else -> RoundedCornerShape(spec.square)
    }
    val pressedShape = RoundedCornerShape(spec.pressed)
    val buttonShapes = ButtonShapes(shape = restShape, pressedShape = pressedShape)

    val hPad = if (!label.isNullOrEmpty()) spec.horizontalPadding else 0.dp
    val contentPadding = PaddingValues(horizontal = hPad, vertical = 0.dp)
    val sizedModifier = modifier
        .height(h)
        .defaultMinSize(minWidth = h, minHeight = h)
        .then(
            if (accessibilityLabel != null) {
                Modifier.semantics { contentDescription = accessibilityLabel }
            } else {
                Modifier
            },
        )

    val labelStyle = StashTypeVariant.LabelLargeEmphasized.resolve().let {
        if (size == ButtonSizeName.M) it.copy(fontSize = 16.sp) else it
    }

    val colors = MaterialTheme.colorScheme
    val buttonColors = when (variant) {
        StashButtonVariant.FILLED -> ButtonDefaults.buttonColors(
            containerColor = containerColor ?: colors.primary,
            contentColor = contentColor ?: colors.onPrimary,
            disabledContainerColor = (containerColor ?: colors.primary).copy(alpha = 0.38f),
            disabledContentColor = (contentColor ?: colors.onPrimary).copy(alpha = 0.38f),
        )
        StashButtonVariant.TONAL -> ButtonDefaults.filledTonalButtonColors(
            containerColor = containerColor ?: colors.secondaryContainer,
            contentColor = contentColor ?: colors.onSecondaryContainer,
            disabledContainerColor = (containerColor ?: colors.secondaryContainer).copy(alpha = 0.38f),
            disabledContentColor = (contentColor ?: colors.onSecondaryContainer).copy(alpha = 0.38f),
        )
        StashButtonVariant.OUTLINED -> ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor ?: Color.Transparent,
            contentColor = contentColor ?: colors.onSurface,
        )
        StashButtonVariant.TEXT -> ButtonDefaults.textButtonColors(
            containerColor = containerColor ?: Color.Transparent,
            contentColor = contentColor ?: colors.primary,
        )
    }

    val fg = when (variant) {
        StashButtonVariant.FILLED -> contentColor ?: colors.onPrimary
        StashButtonVariant.TONAL -> contentColor ?: colors.onSecondaryContainer
        StashButtonVariant.OUTLINED -> contentColor ?: colors.onSurface
        StashButtonVariant.TEXT -> contentColor ?: colors.primary
    }.let { if (enabled) it else it.copy(alpha = 0.38f) }

    val rowContent: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (icon != null) {
            Ico(name = icon, size = spec.icon, tint = fg)
            if (!label.isNullOrEmpty()) {
                Spacer(Modifier.width(8.dp))
            }
        }
        if (!label.isNullOrEmpty()) {
            androidx.compose.material3.Text(
                text = label,
                style = labelStyle,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    when (variant) {
        StashButtonVariant.FILLED -> Button(
            onClick = onClick,
            shapes = buttonShapes,
            modifier = sizedModifier,
            enabled = enabled,
            colors = buttonColors,
            contentPadding = contentPadding,
            content = rowContent,
        )
        StashButtonVariant.TONAL -> FilledTonalButton(
            onClick = onClick,
            shapes = buttonShapes,
            modifier = sizedModifier,
            enabled = enabled,
            colors = buttonColors,
            contentPadding = contentPadding,
            content = rowContent,
        )
        StashButtonVariant.OUTLINED -> OutlinedButton(
            onClick = onClick,
            shapes = buttonShapes,
            modifier = sizedModifier,
            enabled = enabled,
            colors = buttonColors,
            border = BorderStroke(1.dp, colors.outline),
            contentPadding = contentPadding,
            content = rowContent,
        )
        StashButtonVariant.TEXT -> TextButton(
            onClick = onClick,
            shapes = buttonShapes,
            modifier = sizedModifier,
            enabled = enabled,
            colors = buttonColors,
            contentPadding = contentPadding,
            content = rowContent,
        )
    }
}
