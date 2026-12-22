package app.stash.bookmarks.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * `"⇅ Recent ▾"` pill: opens a [StashMenu] of sort options; the trailing caret rotates 180° on
 * `fastSpatial` while open.
 */
@Composable
fun <K> SortButton(
    options: List<MenuOption<K>>,
    value: K,
    onChange: (K) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    var expanded by remember { mutableStateOf(false) }

    val caretRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = springs.fastSpatial,
        label = "sortCaretRotation",
    )
    val label = options.firstOrNull { it.key == value }?.label ?: ""

    Box(modifier = modifier) {
        PressableSurface(
            kind = PressMorphKind.BUTTON,
            corner = 20.dp,
            onPress = { expanded = true },
            accessibilityLabel = "Sort by $label. Change",
            accessibilityRole = Role.Button,
            modifier = Modifier
                .height(40.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainerHigh),
        ) {
            Row(
                modifier = Modifier
                    .height(40.dp)
                    .padding(start = 14.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Ico(name = IconName.SwapVert, size = 18.dp, tint = colors.onSurfaceVariant)
                StashText(
                    text = label,
                    variant = StashTypeVariant.LabelLarge,
                    color = colors.onSurfaceVariant,
                )
                Ico(
                    name = IconName.ExpandMore,
                    size = 18.dp,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = caretRotation },
                )
            }
        }

        StashMenu(
            expanded = expanded,
            options = options,
            selected = value,
            onSelect = onChange,
            onDismiss = { expanded = false },
        )
    }
}
