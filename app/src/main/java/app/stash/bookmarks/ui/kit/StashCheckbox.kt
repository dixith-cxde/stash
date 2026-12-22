package app.stash.bookmarks.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberSelectionProgress
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * Animated checkbox box (22dp, 7dp corners -> 11dp round when checked), matching `src/ui/Checkbox.tsx`.
 */
@Composable
fun CheckboxBox(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val springs = rememberStashSprings()
    val sel = rememberSelectionProgress(
        selected = checked,
        shapeSpec = springs.defaultSpatial,
        colorSpec = springs.fastEffects,
    )

    val corner = (7f + 4f * sel.shape.value).dp
    val bg by animateColorAsState(
        targetValue = if (checked) colors.primary else Color.Transparent,
        animationSpec = springs.fastEffectsSpec(),
        label = "CheckboxBg",
    )
    val border by animateColorAsState(
        targetValue = if (checked) colors.primary else colors.onSurfaceVariant,
        animationSpec = springs.fastEffectsSpec(),
        label = "CheckboxBorder",
    )
    val checkAlpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = springs.fastEffects,
        label = "CheckboxMarkAlpha",
    )
    val checkScale = 0.4f + 0.6f * sel.shape.value

    Box(
        modifier = modifier
            .size(22.dp)
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .border(2.dp, border, RoundedCornerShape(corner)),
        contentAlignment = Alignment.Center,
    ) {
        if (checkAlpha > 0.01f) {
            Ico(
                name = IconName.Check,
                size = 16.dp,
                tint = colors.onPrimary,
                modifier = Modifier.graphicsLayer {
                    alpha = checkAlpha
                    scaleX = checkScale
                    scaleY = checkScale
                },
            )
        }
    }
}

/**
 * Checklist row (design: Note "Points to cover"): box morph + strikethrough label (`src/ui/Checkbox.tsx`).
 */
@Composable
fun CheckboxRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    PressableSurface(
        corner = 16.dp,
        pressedScale = 0.98f,
        kind = PressMorphKind.CARD,
        containerColor = colors.surfaceContainer,
        onPress = { onCheckedChange(!checked) },
        accessibilityLabel = label,
        accessibilityRole = Role.Checkbox,
        isSelected = checked,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CheckboxBox(checked = checked)
            Box(modifier = Modifier.weight(1f)) {
                if (content != null) {
                    content()
                } else {
                    StashText(
                        text = label,
                        variant = StashTypeVariant.BodyLarge,
                        color = if (checked) colors.onSurfaceVariant else colors.onSurface,
                        textDecoration = if (checked) TextDecoration.LineThrough else null,
                    )
                }
            }
        }
    }
}
