package app.stash.bookmarks.screens.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.TagWithCount
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashChip
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashSheet
import app.stash.bookmarks.ui.kit.StashSheetScrollView
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

/**
 * Pick (or clear) the collection the capture saves into. Port of `CollectionPicker` in
 * `src/features/detail/Pickers.tsx`, kept private to the capture screen.
 */
@Composable
internal fun CaptureCollectionPicker(
    current: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val collections = rememberCollections()
    StashSheet(onDismiss = onDismiss, accessibilityLabel = "Move to collection") { close ->
        StashText(
            text = "Move to",
            variant = StashTypeVariant.HeadlineSmallEmphasized,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
        )
        StashSheetScrollView {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PickerRow(
                    name = "No collection",
                    selected = current == null,
                    tile = colors.surfaceContainerHighest,
                    onTile = colors.onSurfaceVariant,
                    icon = IconName.FolderOpen,
                    onPick = {
                        onPick(null)
                        close()
                    },
                )
                for (c in collections) {
                    key(c.id) {
                        val tone = remember(c.id, c.folder.color, dark) {
                            CollectionTonesEngine.collectionTones(StashModel.folderSeed(c.folder), dark)
                        }
                        PickerRow(
                            name = c.name,
                            selected = c.id == current,
                            tile = tone.container,
                            onTile = tone.onContainer,
                            icon = IconName.fromWire(StashModel.folderIcon(c.folder)) ?: IconName.Folder,
                            onPick = {
                                onPick(c.id)
                                close()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    name: String,
    selected: Boolean,
    tile: Color,
    onTile: Color,
    icon: IconName,
    onPick: () -> Unit,
) {
    val colors = StashTheme.colors
    PressableSurface(
        corner = 20.dp,
        pressedScale = 0.98f,
        onPress = onPick,
        isSelected = selected,
        accessibilityLabel = name,
        containerColor = if (selected) colors.secondaryContainer else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tile),
                contentAlignment = Alignment.Center,
            ) {
                Ico(icon, size = 20.dp, tint = onTile)
            }
            StashText(
                text = name,
                variant = StashTypeVariant.LabelLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) Ico(IconName.Check, size = 22.dp, tint = colors.primary)
        }
    }
}

/**
 * Toggle existing tags or create a new one. Port of `TagPicker` in
 * `src/features/detail/Pickers.tsx`, kept private to the capture screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CaptureTagPicker(
    selected: List<String>,
    onChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = StashTheme.colors
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val tags = rememberDbQuery(emptyList<TagWithCount>()) { listTags() }.data
    var draft by remember { mutableStateOf("") }
    val visible = tags.filter { it.name != "sample" || it.id in selected }
    val add: () -> Unit = {
        val name = repo.normalizeTagName(draft)
        if (name.isNotEmpty()) {
            scope.launch {
                val id = repo.ensureTag(name)
                draft = ""
                if (id !in selected) onChange(selected + id)
            }
        }
    }
    StashSheet(onDismiss = onDismiss, accessibilityLabel = "Tags") { close ->
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            StashText(
                text = "Tags",
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.surfaceContainerHigh)
                    .padding(start = 20.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StashText(text = "#", variant = StashTypeVariant.BodyLarge, color = colors.onSurfaceVariant)
                StashInput(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = StashTypeVariant.BodyLarge.resolve().copy(color = colors.onSurface),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "New tag name" },
                    decorationBox = { inner ->
                        Box {
                            if (draft.isEmpty()) {
                                StashText(text = "New tag", variant = StashTypeVariant.BodyLarge, color = colors.onSurfaceVariant)
                            }
                            inner()
                        }
                    },
                )
                if (draft.isNotBlank()) {
                    StashButton(onClick = add, label = "Add", size = ButtonSizeName.S)
                }
            }
        }
        StashSheetScrollView(modifier = Modifier.weight(1f, fill = false).padding(top = 16.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (t in visible) {
                    key(t.id) {
                        val on = t.id in selected
                        StashChip(
                            label = "#${t.name}",
                            selected = on,
                            onClick = { onChange(if (on) selected - t.id else selected + t.id) },
                        )
                    }
                }
            }
        }
        StashButton(
            onClick = close,
            label = "Done",
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
        )
    }
}
