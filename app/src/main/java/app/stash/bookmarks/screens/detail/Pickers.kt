package app.stash.bookmarks.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.TagWithCount
import app.stash.bookmarks.screens.components.rememberCollections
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
 * Pick (or clear) the collection an item belongs to. The sheet closes itself after a pick.
 * Port of `CollectionPicker` in `src/features/detail/Pickers.tsx`.
 */
@Composable
fun CollectionPicker(
    current: String?,
    onPick: (folderId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val collections = rememberCollections().data
    StashSheet(onDismiss = onDismiss, accessibilityLabel = "Move to collection") { close ->
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StashText(
                text = "Move to",
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
            )
            StashSheetScrollView(Modifier.weight(1f, fill = false)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PickerRow(
                        name = "No collection",
                        selected = current == null,
                        tileBg = colors.surfaceContainerHighest,
                        tileFg = colors.onSurfaceVariant,
                        icon = null,
                        iconName = IconName.FolderOpen,
                        onPress = {
                            onPick(null)
                            close()
                        },
                    )
                    collections.forEach { c ->
                        androidx.compose.runtime.key(c.node.id) {
                            val seed = StashModel.folderSeed(c.node.folder)
                            val tone = remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
                            PickerRow(
                                name = c.node.name,
                                selected = c.node.id == current,
                                tileBg = tone.container,
                                tileFg = tone.onContainer,
                                icon = StashModel.folderIcon(c.node.folder),
                                iconName = null,
                                onPress = {
                                    onPick(c.node.id)
                                    close()
                                },
                            )
                        }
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
    tileBg: Color,
    tileFg: Color,
    icon: String?,
    iconName: IconName?,
    onPress: () -> Unit,
) {
    val colors = StashTheme.colors
    PressableSurface(
        corner = 20.dp,
        pressedScale = 0.98f,
        onPress = onPress,
        isSelected = selected,
        accessibilityLabel = name,
        containerColor = if (selected) colors.secondaryContainer else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tileBg),
                contentAlignment = Alignment.Center,
            ) {
                if (iconName != null) {
                    Ico(iconName, size = 20.dp, tint = tileFg)
                } else if (icon != null) {
                    Ico(icon, size = 20.dp, tint = tileFg)
                }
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
 * Toggle existing tags or create a new one. [onChange] gets the new tag id list on every tap;
 * "Done" (or dismissing) closes the sheet. Port of `TagPicker` in `src/features/detail/Pickers.tsx`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagPicker(
    selected: List<String>,
    onChange: (tagIds: List<String>) -> Unit,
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
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "New tag name" },
                    textStyle = StashTypeVariant.BodyLarge.resolve().merge(TextStyle(color = colors.onSurface)),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                    cursorBrush = SolidColor(colors.primary),
                    decorationBox = { inner ->
                        if (draft.isEmpty()) {
                            StashText(text = "New tag", variant = StashTypeVariant.BodyLarge, color = colors.onSurfaceVariant)
                        }
                        inner()
                    },
                )
                if (draft.isNotBlank()) {
                    StashButton(onClick = add, label = "Add", size = ButtonSizeName.S)
                }
            }
            StashSheetScrollView(Modifier.weight(1f, fill = false)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    visible.forEach { t ->
                        androidx.compose.runtime.key(t.id) {
                            val on = t.id in selected
                            StashChip(
                                label = "#${t.name}",
                                selected = on,
                                onClick = { onChange(if (on) selected.filter { it != t.id } else selected + t.id) },
                            )
                        }
                    }
                }
            }
            StashButton(onClick = close, label = "Done", modifier = Modifier.fillMaxWidth())
        }
    }
}
