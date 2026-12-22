package app.stash.bookmarks.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashSheet
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

private val LINK_RE = Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE)

/**
 * Edit an item's name (title, image or file name) and, for links, its address. Only Save,
 * Cancel or Back close it, so a stray tap never loses the typing.
 * Port of `src/features/detail/EditItemSheet.tsx`.
 */
@Composable
fun EditItemSheet(b: BookmarkWithTags, onDismiss: () -> Unit) {
    val colors = StashTheme.colors
    val repo = LocalStash.current.repo
    val haptics = rememberStashHaptics()
    val scope = rememberCoroutineScope()
    val kind = StashModel.cardKind(b)
    var title by remember { mutableStateOf(TextFieldValue(b.title, TextRange(0, b.title.length))) }
    var url by remember { mutableStateOf(TextFieldValue(b.url.orEmpty(), TextRange(b.url.orEmpty().length))) }
    val nameLabel = when (kind) {
        StashModel.CardKind.IMAGE -> "Image name"
        StashModel.CardKind.PDF, StashModel.CardKind.FILE, StashModel.CardKind.TEXTFILE, StashModel.CardKind.MARKDOWN -> "File name"
        else -> "Title"
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    StashSheet(onDismiss = onDismiss, accessibilityLabel = "Edit item", persistent = true) { close ->
        val save: () -> Unit = save@{
            val t = title.text.trim()
            val u = url.text.trim()
            if (b.url != null && !LINK_RE.matches(u)) {
                showSnackbar("That doesn\u2019t look like a link")
                return@save
            }
            scope.launch {
                repo.updateBookmark(
                    b.id,
                    BookmarkPatch(
                        title = t.ifEmpty { b.title },
                        url = if (b.url != null) Patch.Set(u) else Patch.Keep,
                    ),
                )
                haptics.save()
                showSnackbar("Saved")
                close()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StashText(
                text = "Edit",
                variant = StashTypeVariant.TitleLargeEmphasized,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            FieldLabel(nameLabel)
            EditField(
                value = title,
                onValueChange = { title = it },
                label = nameLabel,
                modifier = Modifier.focusRequester(focus),
            )
            if (b.url != null) {
                FieldLabel("Link")
                EditField(
                    value = url,
                    onValueChange = { url = it },
                    label = "Link",
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri,
                    ),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                StashButton(
                    onClick = {
                        haptics.cancel()
                        close()
                    },
                    label = "Cancel",
                    variant = StashButtonVariant.TEXT,
                )
                StashButton(onClick = save, label = "Save")
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    StashText(
        text = text,
        variant = StashTypeVariant.LabelLarge,
        color = StashTheme.colors.primary,
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .padding(bottom = 0.dp),
    )
}

@Composable
private fun EditField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val colors = StashTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier
                .fillMaxWidth()
                .semantics { contentDescription = label },
            textStyle = StashTypeVariant.BodyLarge.resolve().merge(TextStyle(color = colors.onSurface)),
            singleLine = true,
            keyboardOptions = keyboardOptions,
            cursorBrush = SolidColor(colors.primary),
        )
    }
}
