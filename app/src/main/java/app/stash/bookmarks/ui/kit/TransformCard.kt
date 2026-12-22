package app.stash.bookmarks.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberContainerSource
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme

@Stable
class SelectionController {
    var selectedKeys by mutableStateOf<Set<String>>(emptySet())
        private set

    val active: Boolean get() = selectedKeys.isNotEmpty()
    val count: Int get() = selectedKeys.size

    fun isSelected(key: String): Boolean = key in selectedKeys

    fun toggle(key: String) {
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
    }

    fun selectAll(keys: Collection<String>) {
        selectedKeys = selectedKeys + keys
    }

    fun clear() {
        selectedKeys = emptySet()
    }
}

val LocalSelectionController = compositionLocalOf<SelectionController?> { null }
val LocalSelectKey = compositionLocalOf<String?> { null }

@Composable
fun rememberSelectionController(): SelectionController = remember { SelectionController() }

@Composable
fun SelectionScope(
    controller: SelectionController,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalSelectionController provides controller, content = content)
}

@Composable
fun SelectKey(
    id: String,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalSelectKey provides id, content = content)
}

/**
 * Multi-select overlay rendered atop a selectable card: `3.dp` `primary` border and `0.12f`
 * `primary` wash when selected, plus a `26.dp` top-right circular badge (checkmark on `primary`,
 * translucent `outline` ring when unselected in selection mode).
 */
@Composable
fun SelectOverlay(
    selected: Boolean,
    corner: Dp = 28.dp,
    corners: Corners4? = null,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val shape: Shape = corners?.let {
        RoundedCornerShape(it.topStart, it.topEnd, it.bottomEnd, it.bottomStart)
    } ?: RoundedCornerShape(corner)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .then(
                if (selected) {
                    Modifier
                        .background(colors.primary.copy(alpha = 0.12f))
                        .border(3.dp, colors.primary, shape)
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(if (selected) colors.primary else colors.surface.copy(alpha = 0.72f))
                .then(
                    if (!selected) {
                        Modifier.border(2.dp, colors.outline, CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Ico(
                    name = IconName.Check,
                    size = 16.dp,
                    tint = colors.onPrimary,
                )
            }
        }
    }
}

/**
 * Pressable card that captures its window bounds via [rememberContainerSource] for container
 * transform navigation. When inside an active [SelectionScope], long press enters selection mode
 * and taps toggle selection (sinking slightly to `0.94f` scale with [SelectOverlay]).
 */
@Composable
fun TransformCard(
    color: Color,
    onOpen: (originId: String) -> Unit,
    modifier: Modifier = Modifier,
    corner: Dp = 28.dp,
    corners: Corners4? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    accessibilityLabel: String? = null,
    selectKey: String? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val springs = rememberStashSprings()
    val effectiveCorner = corners?.let {
        maxOf(it.topStart, it.topEnd, it.bottomEnd, it.bottomStart)
    } ?: corner
    val clipShape: Shape? = corners?.let {
        RoundedCornerShape(it.topStart, it.topEnd, it.bottomEnd, it.bottomStart)
    }

    val source = rememberContainerSource(
        corner = effectiveCorner,
        color = color,
        onNavigate = onOpen,
    )

    val selection = LocalSelectionController.current
    val resolvedKey = selectKey ?: LocalSelectKey.current
    val selecting = selection?.active == true
    val isSelected = resolvedKey != null && selection?.isSelected(resolvedKey) == true

    val sinkScale by animateFloatAsState(
        targetValue = if (selecting && isSelected) 0.94f else 1f,
        animationSpec = springs.fastSpatial,
        label = "selectSinkScale",
    )

    Box(
        modifier = modifier
            .then(clipShape?.let { Modifier.clip(it) } ?: Modifier)
            .graphicsLayer {
                scaleX = sinkScale
                scaleY = sinkScale
            }
            .alpha(if (source.hidden) 0f else 1f)
            .then(
                if (selecting) {
                    Modifier.semantics { this.selected = isSelected }
                } else {
                    Modifier
                },
            ),
    ) {
        PressableSurface(
            kind = PressMorphKind.CARD,
            corner = effectiveCorner,
            shapeOverride = clipShape,
            onPressMeasured = { rect ->
                if (selecting && resolvedKey != null && selection != null) {
                    selection.toggle(resolvedKey)
                } else {
                    source.openAt(rect)
                }
            },
            onLongPress = when {
                resolvedKey != null && selection != null -> ({ selection.toggle(resolvedKey) })
                else -> onLongClick
            },
            accessibilityLabel = accessibilityLabel,
            accessibilityRole = if (selecting) Role.Checkbox else Role.Button,
            containerColor = color,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                content = content,
            )
        }

        if (selecting) {
            // matchParentSize: in a lazy grid the height is unbounded, so fillMaxSize would
            // shrink the ring to the badge's height.
            SelectOverlay(
                selected = isSelected,
                corner = effectiveCorner,
                corners = corners,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
