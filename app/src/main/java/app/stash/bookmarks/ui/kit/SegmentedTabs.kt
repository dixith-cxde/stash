package app.stash.bookmarks.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberGlideBounds
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlin.math.roundToInt

data class SegmentedTabItem<K>(
    val key: K,
    val label: String,
)

private val TAB_PAD = 4.dp
private val TAB_HEIGHT = 40.dp

/**
 * Pill tabs with a gliding `secondaryContainer` indicator (`rememberGlideBounds` stretching
 * between tabs on `defaultSpatial`) and cross-fading `LabelLarge` bold labels.
 */
@Composable
fun <K> SegmentedTabs(
    items: List<SegmentedTabItem<K>>,
    value: K,
    onChange: (K) -> Unit,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    trackColor: Color = StashTheme.colors.surface,
) {
    if (items.isEmpty()) return
    val colors = StashTheme.colors
    val density = LocalDensity.current
    val activeIndex = items.indexOfFirst { it.key == value }.coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(trackColor)
            .padding(TAB_PAD)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val trackWidthPx = with(density) { maxWidth.toPx() }
        val slotPx = trackWidthPx / items.size
        val minWidthPx = with(density) { TAB_HEIGHT.toPx() }
        val glide = rememberGlideBounds(
            index = activeIndex,
            slotWidthPx = slotPx,
            startPx = 0f,
            minWidthPx = minWidthPx,
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(glide.leftPx.roundToInt(), 0) }
                .width(with(density) { glide.widthPx.toDp() })
                .height(TAB_HEIGHT)
                .clip(CircleShape)
                .background(colors.secondaryContainer),
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            items.forEachIndexed { index, item ->
                val isSelected = index == activeIndex
                SegmentedTabSlot(
                    label = item.label,
                    selected = isSelected,
                    onClick = { if (!isSelected) onChange(item.key) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SegmentedTabSlot(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        animationSpec = springs.defaultEffectsSpec(),
        label = "tabTextColor",
    )

    PressableSurface(
        kind = PressMorphKind.BUTTON,
        corner = TAB_HEIGHT / 2,
        pressedScale = 0.96f,
        onPress = onClick,
        accessibilityLabel = label,
        accessibilityRole = Role.Tab,
        modifier = modifier
            .height(TAB_HEIGHT)
            .semantics { this.selected = selected },
    ) {
        Box(
            modifier = Modifier.height(TAB_HEIGHT),
            contentAlignment = Alignment.Center,
        ) {
            StashText(
                text = label,
                variant = StashTypeVariant.LabelLarge,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = androidx.compose.ui.text.TextStyle(fontWeight = FontWeight.Bold),
            )
        }
    }
}
