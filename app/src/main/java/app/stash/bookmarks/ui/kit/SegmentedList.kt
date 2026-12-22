package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.theme.Corner
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

enum class ListPosition {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST,
}

object SegmentedListDefaults {
    val OuterCorner: Dp = Corner.large
    val InnerCorner: Dp = Corner.extraSmall
    val Gap: Dp = 2.dp
}

fun listPosition(index: Int, count: Int): ListPosition {
    if (count <= 1) return ListPosition.SINGLE
    return when (index) {
        0 -> ListPosition.FIRST
        count - 1 -> ListPosition.LAST
        else -> ListPosition.MIDDLE
    }
}

fun listCorners(
    position: ListPosition,
    outer: Dp = SegmentedListDefaults.OuterCorner,
    inner: Dp = SegmentedListDefaults.InnerCorner,
): Corners4 {
    val top = if (position == ListPosition.SINGLE || position == ListPosition.FIRST) outer else inner
    val bottom = if (position == ListPosition.SINGLE || position == ListPosition.LAST) outer else inner
    return Corners4(top, top, bottom, bottom)
}

fun listShape(
    position: ListPosition,
    outer: Dp = SegmentedListDefaults.OuterCorner,
    inner: Dp = SegmentedListDefaults.InnerCorner,
): Shape {
    val top = if (position == ListPosition.SINGLE || position == ListPosition.FIRST) outer else inner
    val bottom = if (position == ListPosition.SINGLE || position == ListPosition.LAST) outer else inner
    return RoundedCornerShape(
        topStart = top,
        topEnd = top,
        bottomEnd = bottom,
        bottomStart = bottom,
    )
}

/**
 * M3 Expressive segmented list group: children are separate filled cards separated by 2.dp gaps
 * with 16.dp outer corners and 4.dp inner corners so the group reads as one rounded container.
 */
@Composable
fun SegmentedListGroup(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") count: Int = 0,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap),
        content = content,
    )
}

/**
 * One expressive segmented list item backed by native Material 3 `SegmentedListItem` +
 * `ListItemDefaults.segmentedShapes(index, count)`. Supports press corner tightening, selection
 * shape morphing to uniform rounded corners (`primaryContainer` fill), and optional long press.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedListItemRow(
    title: String,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    selected: Boolean? = null,
    containerColor: Color = StashTheme.colors.surfaceContainer,
    titleColor: Color = StashTheme.colors.onSurface,
    minHeight: Dp = 56.dp,
    numberOfLines: Int = 1,
    accessibilityLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = StashTheme.colors
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = count)
    val label = accessibilityLabel ?: if (supporting != null) "$title, $supporting" else title
    val itemColors = ListItemDefaults.segmentedColors(
        containerColor = containerColor,
        contentColor = titleColor,
        supportingContentColor = colors.onSurfaceVariant,
        leadingContentColor = colors.onSurfaceVariant,
        trailingContentColor = colors.onSurfaceVariant,
        selectedContainerColor = colors.primaryContainer,
        selectedContentColor = colors.onPrimaryContainer,
        selectedSupportingContentColor = colors.onPrimaryContainer,
        selectedLeadingContentColor = colors.onPrimaryContainer,
        selectedTrailingContentColor = colors.onPrimaryContainer,
    )
    val contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    val rowModifier = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = minHeight)
        .semantics { contentDescription = label }

    val contentSlot: @Composable () -> Unit = {
        val effectiveTitleColor = if (selected == true) colors.onPrimaryContainer else titleColor
        StashText(
            text = title,
            variant = StashTypeVariant.BodyLargeEmphasized,
            color = effectiveTitleColor,
            maxLines = numberOfLines,
            overflow = TextOverflow.Ellipsis,
        )
    }

    val supportingSlot: (@Composable () -> Unit)? = supporting?.let { text ->
        {
            StashText(
                text = text,
                variant = StashTypeVariant.BodyMedium,
                color = if (selected == true) colors.onPrimaryContainer else colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    when {
        selected != null -> {
            SegmentedListItem(
                selected = selected,
                onClick = { onClick?.invoke() },
                shapes = shapes,
                modifier = rowModifier,
                enabled = onClick != null || onLongClick != null,
                leadingContent = leading,
                trailingContent = trailing,
                supportingContent = supportingSlot,
                onLongClick = onLongClick,
                colors = itemColors,
                contentPadding = contentPadding,
                content = contentSlot,
            )
        }
        onClick != null || onLongClick != null -> {
            SegmentedListItem(
                onClick = { onClick?.invoke() },
                shapes = shapes,
                modifier = rowModifier,
                leadingContent = leading,
                trailingContent = trailing,
                supportingContent = supportingSlot,
                onLongClick = onLongClick,
                colors = itemColors,
                contentPadding = contentPadding,
                content = contentSlot,
            )
        }
        else -> {
            SegmentedListItem(
                shapes = shapes,
                modifier = rowModifier,
                leadingContent = leading,
                trailingContent = trailing,
                supportingContent = supportingSlot,
                colors = itemColors,
                contentPadding = contentPadding,
                content = contentSlot,
            )
        }
    }
}

/**
 * Colored icon tile for the leading slot of a segmented list item (40.dp square, 12.dp corners).
 */
@Composable
fun ListIconTile(
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(Corner.medium))
            .background(backgroundColor),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
