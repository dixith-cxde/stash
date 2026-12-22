package app.stash.bookmarks.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTypeVariant

enum class TextFieldLook {
    OUTLINED,
    FILLED,
}

/**
 * M3 text field (`src/ui/TextField.tsx`):
 * 56dp pill (28dp radius single-line, 24dp multiline), optional leading icon and trailing
 * action. Focus shows a 2dp primary outline.
 */
@Composable
fun StashTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    icon: IconName? = null,
    trailing: (@Composable () -> Unit)? = null,
    textVariant: StashTypeVariant = StashTypeVariant.BodyLarge,
    look: TextFieldLook = TextFieldLook.OUTLINED,
    multiline: Boolean = false,
    minLines: Int = if (multiline) 3 else 1,
    maxLines: Int = if (multiline) 8 else 1,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    val radius = if (multiline) 24.dp else 28.dp
    val shape = RoundedCornerShape(radius)
    val bg = if (look == TextFieldLook.FILLED) colors.surfaceContainerHighest else Color.Transparent
    val borderColor = when {
        focused -> colors.primary
        look == TextFieldLook.FILLED -> Color.Transparent
        else -> colors.outline
    }
    val borderWidth = if (focused) 2.dp else 1.dp
    // 2dp focus outline takes 1dp from padding so text never shifts.
    val padStart = if (focused) 15.dp else 16.dp
    val padEnd = if (focused) 3.dp else 4.dp

    val textStyle = textVariant.resolve().merge(TextStyle(color = colors.onSurface))

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .background(bg)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(borderWidth, borderColor, shape)
                } else {
                    Modifier
                },
            )
            .padding(
                start = padStart,
                end = padEnd,
                top = if (multiline) 4.dp else 0.dp,
                bottom = if (multiline) 4.dp else 0.dp,
            ),
        verticalAlignment = if (multiline) Alignment.Top else Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(modifier = if (multiline) Modifier.padding(top = 14.dp) else Modifier) {
                Ico(
                    name = icon,
                    size = 22.dp,
                    tint = if (focused) colors.primary else colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
        } else {
            Spacer(Modifier.width(4.dp))
        }

        StashInput(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 14.dp)
                .padding(end = 12.dp),
            textStyle = textStyle,
            singleLine = !multiline,
            minLines = minLines,
            maxLines = maxLines,
            enabled = enabled,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            cursorBrush = SolidColor(colors.primary),
            interactionSource = interactionSource,
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (value.isEmpty() && placeholder != null) {
                        StashText(
                            text = placeholder,
                            variant = textVariant,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    inner()
                }
            },
        )

        if (trailing != null) {
            trailing()
        }
    }
}
