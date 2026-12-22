package app.stash.bookmarks.ui.theme

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material Symbols Rounded icon composable, matching `src/ui/Ico.tsx`.
 * Omit [contentDescription] for decorative icons next to text.
 */
@Composable
fun Ico(
    name: IconName,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null,
) {
    Icon(
        imageVector = IconPaths.vector(name),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}

@Composable
fun Ico(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null,
) {
    val resolved = IconName.fromWire(name) ?: IconName.Link
    Ico(
        name = resolved,
        modifier = modifier,
        size = size,
        tint = tint,
        contentDescription = contentDescription,
    )
}
