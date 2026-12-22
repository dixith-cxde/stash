package app.stash.bookmarks.screens.settings

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.MotionSpec
import app.stash.bookmarks.ui.motion.lerpCorners
import app.stash.bookmarks.ui.motion.pressMorphGesture
import app.stash.bookmarks.ui.motion.rememberPressMorphState
import app.stash.bookmarks.ui.motion.rememberSelectionProgress
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.PaletteEngine
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import java.text.NumberFormat

/** "1,234 items" (port of `plural` in `src/features/settings/parts.tsx`: locale grouping). */
internal fun plural(n: Int, one: String, many: String = "${one}s"): String =
    "${NumberFormat.getIntegerInstance().format(n)} ${if (n == 1) one else many}"

/** The FragmentActivity behind a Compose context (the system unlock prompt needs one). */
internal fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c != null) {
        if (c is FragmentActivity) return c
        c = (c as? ContextWrapper)?.baseContext
    }
    return null
}

/** Connected list corners: 24 at the group's ends, 6 where rows meet. */
private val OUTER = 24.dp
private val INNER = 6.dp

private fun rowCorners(index: Int, count: Int): Corners4 {
    val t = if (index == 0) OUTER else INNER
    val b = if (index == count - 1) OUTER else INNER
    return Corners4(topStart = t, topEnd = t, bottomEnd = b, bottomStart = b)
}

/**
 * Scrolling page shell shared by the Settings index and its sub-pages: back pill, large title,
 * optional intro. Port of `SettingsPage` in `src/features/settings/parts.tsx`.
 */
@Composable
internal fun SettingsPage(
    title: String,
    back: String,
    intro: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val close = LocalTransitionClose.current
    val density = LocalDensity.current
    val top = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    val bottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = top + 12.dp, bottom = bottom + 48.dp),
    ) {
        Box(Modifier.padding(horizontal = 12.dp)) {
            BackPill(label = back, onClick = close)
        }
        StashText(
            text = title,
            variant = StashTypeVariant.DisplaySmallEmphasized,
            modifier = Modifier
                .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp)
                .semantics { heading() },
        )
        if (!intro.isNullOrEmpty()) {
            StashText(
                text = intro,
                variant = StashTypeVariant.BodyLarge,
                color = StashTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 4.dp),
            )
        }
        content()
    }
}

/** A labelled group of connected rows; `hint` is a line of explanation under the group. */
@Composable
internal fun SettingsSection(
    title: String,
    hint: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = StashTheme.colors
    Column(modifier = Modifier.padding(start = StashLayout.gutter, end = StashLayout.gutter, top = 20.dp)) {
        StashText(
            text = title,
            variant = StashTypeVariant.TitleSmallEmphasized,
            color = colors.primary,
            modifier = Modifier
                .padding(start = 8.dp, end = 8.dp, bottom = 10.dp)
                .semantics { heading() },
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
        if (!hint.isNullOrEmpty()) {
            StashText(
                text = hint,
                variant = StashTypeVariant.BodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
            )
        }
    }
}

/** How a pressable row reads to accessibility services. */
internal enum class RowRole { BUTTON, SWITCH }

/**
 * A connected-group list row: tonal icon tile, title + supporting text, trailing control, and
 * optional content under the title row (button groups, swatches). Port of `Row` in
 * `src/features/settings/parts.tsx`.
 */
@Composable
internal fun SettingsRow(
    icon: IconName,
    title: String,
    index: Int,
    count: Int,
    supporting: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onPress: (() -> Unit)? = null,
    role: RowRole = RowRole.BUTTON,
    checked: Boolean? = null,
    /** Larger primary-tinted icon tile, for the category rows on the Settings index. */
    prominent: Boolean = false,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = StashTheme.colors
    val corners = remember(index, count) { rowCorners(index, count) }
    val body: @Composable ColumnScope.() -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (prominent) 48.dp else 40.dp)
                    .clip(RoundedCornerShape(if (prominent) 16.dp else 12.dp))
                    .background(if (prominent) colors.primaryContainer else colors.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Ico(
                    icon,
                    size = if (prominent) 24.dp else 22.dp,
                    tint = if (prominent) colors.onPrimaryContainer else colors.onSecondaryContainer,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                StashText(text = title, variant = StashTypeVariant.TitleMediumEmphasized)
                if (!supporting.isNullOrEmpty()) {
                    StashText(text = supporting, variant = StashTypeVariant.BodyMedium, color = colors.onSurfaceVariant)
                }
            }
            trailing?.invoke()
        }
        if (below != null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = below)
        }
    }

    if (onPress == null) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(corners.toShape())
                .background(colors.surfaceContainer)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = body,
        )
        return
    }
    PressRow(corners = corners, onPress = onPress, label = title, role = role, checked = checked, content = body)
}

@Composable
private fun PressRow(
    corners: Corners4,
    onPress: () -> Unit,
    label: String,
    role: RowRole,
    checked: Boolean?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val morph = rememberPressMorphState()
    val p = morph.value
    val shape = lerpCorners(corners, MotionSpec.cardPressCorner, p).toShape()
    val scale = 1f + (0.98f - 1f) * p
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(colors.surfaceContainer)
            .pressMorphGesture(state = morph, springs = springs, onPress = onPress)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                this.role = if (role == RowRole.SWITCH) Role.Switch else Role.Button
                if (role == RowRole.SWITCH && checked != null) {
                    toggleableState = ToggleableState(checked)
                    stateDescription = if (checked) "On" else "Off"
                }
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Trailing chevron for rows that open something (`external`: leaves the app). */
@Composable
internal fun Chevron(external: Boolean = false) {
    Ico(
        if (external) IconName.OpenInNew else IconName.ChevronRight,
        size = 24.dp,
        tint = StashTheme.colors.onSurfaceVariant,
    )
}

private val SWATCH: Dp = 36.dp

/** Seed swatches, each previewing the primary it produces in the current theme. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Swatches(value: String, onChange: (String) -> Unit) {
    val dark = StashTheme.isDark
    val tones = remember(dark) {
        PaletteEngine.SEED_COLORS.map { seed ->
            val p = PaletteEngine.seedPalette(seed, dark)
            Triple(seed, Color(p.primary), Color(p.onPrimary))
        }
    }
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Seed color" },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tones.forEachIndexed { i, (seed, color, mark) ->
            Swatch(
                label = "Seed color ${i + 1}",
                color = color,
                mark = mark,
                selected = seed.equals(value, ignoreCase = true),
                onPress = { onChange(seed) },
            )
        }
    }
}

@Composable
private fun Swatch(label: String, color: Color, mark: Color, selected: Boolean, onPress: () -> Unit) {
    val sel = rememberSelectionProgress(selected)
    PressableSurface(
        corner = SWATCH / 2,
        onPress = onPress,
        accessibilityLabel = label,
        accessibilityRole = Role.RadioButton,
        isSelected = selected,
        modifier = Modifier.size(SWATCH + 4.dp),
    ) {
        // Selected swatch morphs from a circle to a rounded square and shows a check.
        val radius = SWATCH / 2 - 6.dp * sel.shape.value
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(SWATCH)
                .clip(RoundedCornerShape(radius))
                .background(color)
                .clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.graphicsLayer {
                    alpha = sel.color.value
                    val s = 0.4f + 0.6f * sel.shape.value
                    scaleX = s
                    scaleY = s
                },
            ) {
                Ico(IconName.Check, size = 20.dp, tint = mark)
            }
        }
    }
}
