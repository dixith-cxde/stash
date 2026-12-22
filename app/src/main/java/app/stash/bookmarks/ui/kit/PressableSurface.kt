package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import app.stash.bookmarks.ui.motion.MotionSpec
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.pressMorphGesture
import app.stash.bookmarks.ui.motion.rememberPressMorphState
import app.stash.bookmarks.ui.motion.rememberStashSprings
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp

/**
 * A surface that morphs its corner radius and scale when pressed (`src/ui/PressableSurface.tsx`).
 * Uses UI-thread spring physics (`fastSpatial` for cards, `fastEffects` for buttons),
 * 40 ms hold delay, 10 dp touch slop, and 350 ms repeat-tap guard.
 */
@Composable
fun PressableSurface(
    corner: Dp,
    modifier: Modifier = Modifier,
    kind: PressMorphKind = PressMorphKind.CARD,
    pressedCorner: Dp = if (kind == PressMorphKind.CARD) MotionSpec.cardPressCorner else corner,
    pressedScale: Float = if (kind == PressMorphKind.CARD) MotionSpec.cardPressScale else MotionSpec.buttonPressScale,
    shapeOverride: Shape? = null,
    containerColor: Color = Color.Transparent,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    border: BorderStroke? = null,
    elevation: Dp = 0.dp,
    enabled: Boolean = true,
    onPress: (() -> Unit)? = null,
    onPressIn: (() -> Unit)? = null,
    onPressMeasured: ((Rect?) -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    accessibilityLabel: String? = null,
    accessibilityRole: Role = Role.Button,
    isSelected: Boolean? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val springs = rememberStashSprings()
    val morph = rememberPressMorphState()
    val p = morph.value
    val curCorner = corner + (pressedCorner - corner) * p
    val curScale = 1f + (pressedScale - 1f) * p
    val shape = shapeOverride ?: RoundedCornerShape(curCorner)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = curScale
                scaleY = curScale
            }
            .then(if (elevation > 0.dp) Modifier.shadow(elevation, shape, clip = false) else Modifier)
            .clip(shape)
            .background(containerColor)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .pressMorphGesture(
                state = morph,
                kind = kind,
                springs = springs,
                enabled = enabled && (onPress != null || onPressMeasured != null || onLongPress != null),
                onPressIn = onPressIn,
                onPress = onPress,
                onPressMeasured = onPressMeasured,
                onLongPress = onLongPress,
            )
            .semantics {
                role = accessibilityRole
                if (accessibilityLabel != null) contentDescription = accessibilityLabel
                if (isSelected != null) selected = isSelected
            },
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}
