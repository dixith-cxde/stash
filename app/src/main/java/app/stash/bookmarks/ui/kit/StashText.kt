package app.stash.bookmarks.ui.kit

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import app.stash.bookmarks.ui.theme.StashTypeVariant
import app.stash.bookmarks.ui.theme.StashTypography

/**
 * Text in the Stash M3 Expressive type scale (`src/ui/Text.tsx`).
 * Defaults to `BodyMedium` on `MaterialTheme.colorScheme.onSurface`.
 */
@Composable
fun StashText(
    text: String,
    modifier: Modifier = Modifier,
    variant: StashTypeVariant = StashTypeVariant.BodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    textAlign: TextAlign? = null,
    textDecoration: TextDecoration? = null,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
    style: TextStyle = TextStyle.Default,
) {
    val resolvedStyle = variant.resolve(StashTypography).merge(style)
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = LocalTextStyle.current.merge(resolvedStyle),
        textAlign = textAlign,
        textDecoration = textDecoration,
        maxLines = maxLines,
        softWrap = softWrap,
        overflow = overflow,
    )
}
