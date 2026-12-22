package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant

private val TOP_ROW_HEIGHT = 64.dp

/**
 * Slim top row of a tab (64.dp): an optional quiet leading element (Home's brand mark) and up to
 * two icon buttons. Tabs carry no headline; the nav bar already says where you are.
 */
@Composable
fun TopRow(
    modifier: Modifier = Modifier,
    leading: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TOP_ROW_HEIGHT)
            .padding(horizontal = StashLayout.gutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.padding(start = StashLayout.textInset - StashLayout.gutter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (leading != null) leading()
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (trailing != null) trailing()
        }
    }
}

/**
 * Status bar backdrop for a scrollable tab: clear at the top (`scrollY == 0`), filling with
 * `surface` (`0.96f` alpha) once content scrolls under the status bar.
 */
@Composable
fun StatusScrim(
    scrollOffsetPx: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = StashTheme.colors
    val thresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .graphicsLayer {
                val p = (scrollOffsetPx() / thresholdPx).coerceIn(0f, 1f)
                alpha = p * 0.96f
            }
            .background(colors.surface),
    )
}

/**
 * Section title row: `"Collections 6 ··· See all"`.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = StashTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 40.dp)
            .padding(
                start = StashLayout.textInset,
                end = StashLayout.gutter,
                top = 28.dp,
                bottom = 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StashText(
                text = title,
                variant = StashTypeVariant.TitleLargeEmphasized,
                modifier = Modifier
                    .alignByBaseline()
                    .semantics { heading() },
            )
            if (count != null) {
                StashText(
                    text = count.toString(),
                    variant = StashTypeVariant.TitleMedium,
                    color = colors.tertiary,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * Group label above a list or tile group (`"Smart views"`, `"Organize"`): `titleSmallEmphasized`
 * in `primary`.
 */
@Composable
fun Overline(
    text: String,
    modifier: Modifier = Modifier,
    inset: Boolean = true,
) {
    val colors = StashTheme.colors
    StashText(
        text = text,
        variant = StashTypeVariant.TitleSmallEmphasized,
        color = colors.primary,
        modifier = modifier.then(
            if (inset) {
                Modifier.padding(
                    horizontal = StashLayout.textInset,
                ).padding(top = 24.dp, bottom = 10.dp)
            } else {
                Modifier
            },
        ),
    )
}
