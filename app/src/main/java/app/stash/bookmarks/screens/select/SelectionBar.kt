package app.stash.bookmarks.screens.select

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashFloatingToolbar
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.delay

/** One bulk action. [quick] ones show on the toolbar; the rest go in its More menu. */
@Immutable
data class SelectionAction(
    val label: String,
    val icon: IconName,
    val destructive: Boolean = false,
    val quick: Boolean = false,
    val onPress: () -> Unit,
)

/**
 * Contextual bars while selecting (M3 contextual top app bar + floating toolbar): the top bar
 * has Close, the count and Select all; the toolbar has the quick actions and a More menu for the
 * rest. Draw it last inside the screen's root Box (it fills the screen and slides its bars in
 * and out). Port of `src/features/select/SelectionBar.tsx`.
 */
@Composable
fun BoxScope.SelectionBar(
    count: Int,
    total: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    actions: List<SelectionAction>,
    noun: String = "selected",
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    var more by remember { mutableStateOf(false) }
    // Keep showing the last count / actions while the bars slide out.
    val last = remember { LastShown(count, actions) }
    if (count > 0) {
        last.count = count
        last.actions = actions
    }
    val shownCount = last.count
    val shownActions = last.actions
    val visible = count > 0
    val quick = shownActions.filter { it.quick }
    val rest = shownActions.filter { !it.quick }

    Box(Modifier.matchParentSize()) {
        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = slideInVertically(springs.defaultSpatialSpec()) { -it },
            exit = slideOutVertically(springs.fastEffectsSpec()) { -it },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceContainer)
                    .statusBarsPadding()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StashIconButton(icon = IconName.Close, accessibilityLabel = "Cancel selection", onClick = onClose)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clipToBounds()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The count rolls: the new number rises in, the old one leaves upward.
                    AnimatedContent(
                        targetState = shownCount,
                        transitionSpec = {
                            (fadeIn(springs.defaultEffects) + slideInVertically(springs.defaultEffectsSpec()) { it / 2 }) togetherWith
                                (fadeOut(springs.fastEffects) + slideOutVertically(springs.fastEffectsSpec()) { -it / 2 })
                        },
                        label = "selectionCount",
                    ) { n ->
                        StashText(text = n.toString(), variant = StashTypeVariant.TitleLargeEmphasized)
                    }
                    StashText(
                        text = " $noun",
                        variant = StashTypeVariant.TitleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (shownCount < total) {
                    StashIconButton(icon = IconName.SelectAll, accessibilityLabel = "Select all", onClick = onSelectAll)
                }
            }
        }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(springs.defaultSpatialSpec()) { it },
            exit = slideOutVertically(springs.fastEffectsSpec()) { it },
        ) {
            StashFloatingToolbar(modifier = Modifier.widthIn(max = 640.dp)) {
                quick.forEachIndexed { i, a ->
                    androidx.compose.runtime.key(a.label) {
                        PopIn(i) { ToolbarAction(a) }
                    }
                }
                if (rest.isNotEmpty()) {
                    PopIn(quick.size) {
                        StashIconButton(icon = IconName.MoreVert, accessibilityLabel = "More actions", onClick = { more = true })
                    }
                }
            }
        }
    }

    if (more) {
        ActionSheet(
            title = "$shownCount $noun",
            actions = rest.map { SheetAction(it.label, it.icon, it.destructive, it.onPress) },
            onDismiss = { more = false },
        )
    }
}

/** Plain holder (not state): the bars re-render with the caller anyway. */
private class LastShown(var count: Int, var actions: List<SelectionAction>)

/** Toolbar buttons pop in one after another (fastSpatial, 40 ms apart). */
@Composable
private fun PopIn(index: Int, content: @Composable () -> Unit) {
    val springs = rememberStashSprings()
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(60L + index * 40L)
        p.animateTo(1f, springs.fastSpatial)
    }
    Box(
        Modifier.graphicsLayer {
            val v = p.value
            scaleX = v
            scaleY = v
            alpha = v.coerceIn(0f, 1f)
        },
    ) {
        content()
    }
}

/** Toolbar button with a small label under the icon, so bulk actions read at a glance. */
@Composable
private fun ToolbarAction(a: SelectionAction) {
    val colors = StashTheme.colors
    val fg = if (a.destructive) colors.error else colors.onSurfaceVariant
    PressableSurface(
        kind = PressMorphKind.BUTTON,
        corner = 20.dp,
        onPress = a.onPress,
        accessibilityLabel = a.label,
        modifier = Modifier
            .widthIn(min = 64.dp)
            .height(56.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 64.dp)
                .fillMaxHeight()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Ico(a.icon, size = 24.dp, tint = fg)
            StashText(
                text = a.label,
                variant = StashTypeVariant.LabelSmall,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
