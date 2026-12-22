package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

/**
 * `"← Library"` back button (48.dp pill, 24.dp resting -> 16.dp pressed corners).
 * When [onHero] is true, uses a near-opaque `surfaceContainerHigh` pill with a hairline
 * `outlineVariant` border so it reads clearly over any hero image or tone artwork.
 */
@Composable
fun BackPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHero: Boolean = false,
) {
    val colors = StashTheme.colors
    val fg = colors.onSurface
    val bg = if (onHero) colors.surfaceContainerHigh.copy(alpha = 0.92f) else colors.surfaceContainerHigh
    val borderMod = if (onHero) {
        Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), CircleShape)
    } else {
        Modifier
    }

    PressableSurface(
        kind = PressMorphKind.BUTTON,
        corner = 24.dp,
        pressedCorner = 16.dp,
        onPress = onClick,
        accessibilityLabel = "Back to $label",
        accessibilityRole = Role.Button,
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
            .then(borderMod)
            .background(bg),
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(start = 12.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Ico(name = IconName.ArrowBack, size = 24.dp, tint = fg)
            StashText(
                text = label,
                variant = StashTypeVariant.LabelLargeEmphasized,
                color = fg,
            )
        }
    }
}

/**
 * Round icon button for hero toolbars (48.dp pill, `moreVert` or `share` over hero artwork).
 */
@Composable
fun HeroIconButton(
    icon: IconName,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHero: Boolean = false,
) {
    val colors = StashTheme.colors
    val bg = if (onHero) colors.surfaceContainerHigh.copy(alpha = 0.92f) else colors.surfaceContainerHigh
    val borderMod = if (onHero) {
        Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), CircleShape)
    } else {
        Modifier
    }

    PressableSurface(
        kind = PressMorphKind.BUTTON,
        corner = 24.dp,
        pressedCorner = 16.dp,
        onPress = onClick,
        accessibilityLabel = label,
        accessibilityRole = Role.Button,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(borderMod)
            .background(bg),
    ) {
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Ico(name = icon, size = 24.dp, tint = colors.onSurface)
        }
    }
}
