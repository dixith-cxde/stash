@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.stash.bookmarks.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.SplitButtonShapes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * M3 Expressive split button backed by native `SplitButtonLayout`, `SplitButtonDefaults.LeadingButton`,
 * and `SplitButtonDefaults.TrailingButton`, matching `src/ui/SplitButton.tsx`.
 */
@Composable
fun StashSplitButton(
    label: String,
    onPress: () -> Unit,
    onMenu: () -> Unit,
    menuLabel: String,
    modifier: Modifier = Modifier,
    icon: IconName? = null,
    menuOpen: Boolean = false,
    height: Dp = 56.dp,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val springs = rememberStashSprings()
    val outer = height / 2
    val inner = 8.dp
    val pressedInner = 12.dp

    val chevronRotation by animateFloatAsState(
        targetValue = if (menuOpen) 180f else 0f,
        animationSpec = springs.fastSpatial,
        label = "SplitChevronRotation",
    )

    val leadingShapes = SplitButtonShapes(
        shape = RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner),
        pressedShape = RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = pressedInner, bottomEnd = pressedInner),
        checkedShape = CircleShape,
    )
    val trailingShapes = SplitButtonShapes(
        shape = RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer),
        pressedShape = RoundedCornerShape(topStart = pressedInner, bottomStart = pressedInner, topEnd = outer, bottomEnd = outer),
        checkedShape = CircleShape,
    )

    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = colors.primary,
        contentColor = colors.onPrimary,
    )

    SplitButtonLayout(
        modifier = modifier,
        spacing = SplitButtonDefaults.Spacing,
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = onPress,
                modifier = Modifier.height(height),
                enabled = enabled,
                shapes = leadingShapes,
                colors = buttonColors,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
            ) {
                if (icon != null) {
                    Ico(name = icon, size = 24.dp, tint = colors.onPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = label,
                    style = StashTypeVariant.LabelLargeEmphasized.resolve().copy(fontSize = 16.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        trailingButton = {
            SplitButtonDefaults.TrailingButton(
                checked = menuOpen,
                onCheckedChange = { onMenu() },
                modifier = Modifier
                    .defaultMinSize(minWidth = height, minHeight = height)
                    .height(height)
                    .semantics { contentDescription = menuLabel },
                enabled = enabled,
                shapes = trailingShapes,
                colors = buttonColors,
                contentPadding = PaddingValues(0.dp),
            ) {
                Ico(
                    name = IconName.ExpandMore,
                    size = 24.dp,
                    tint = colors.onPrimary,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                )
            }
        },
    )
}
