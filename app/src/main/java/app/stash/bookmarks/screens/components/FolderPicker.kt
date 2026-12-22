package app.stash.bookmarks.screens.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.DirOption
import app.stash.bookmarks.data.model.FolderModel
import app.stash.bookmarks.data.model.NewDirInput
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashSheet
import app.stash.bookmarks.ui.kit.StashSheetScrollView
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

/** Every folder as an indented tree, live (RN `useDirTree`). */
@Composable
fun rememberDirTree(): List<DirOption> = rememberDbQuery(emptyList<DirOption>()) { dirTree() }.data

/**
 * Pick the folder for items (or for another folder): every folder as an indented tree, "No
 * folder" first, and a field to make a new folder right here and pick it. [options] narrows
 * the list (e.g. a folder can't move into its own subfolders). [onPick] gets the folder id and
 * name (both null for "No folder"); the sheet closes itself after a pick.
 * Port of `src/features/folders/FolderPicker.tsx`.
 */
@Composable
fun FolderPicker(
    current: String?,
    onPick: (dirId: String?, name: String?) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Move to folder",
    options: List<DirOption>? = null,
    noneLabel: String = "No folder",
) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val tree = rememberDirTree()
    val list = options ?: tree
    var draft by remember { mutableStateOf("") }
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()

    StashSheet(onDismiss = onDismiss, accessibilityLabel = title) { close ->
        val pick: (String?, String?) -> Unit = { id, name ->
            onPick(id, name)
            close()
        }
        val create: () -> Unit = {
            val name = draft.trim()
            if (name.isNotEmpty()) {
                scope.launch {
                    val id = repo.createDir(NewDirInput(name = name))
                    draft = ""
                    pick(id, name)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f, fill = false)) {
            StashText(
                text = title,
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.surfaceContainerHighest)
                    .padding(start = 20.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico(IconName.CreateNewFolder, size = 22.dp, tint = colors.onSurfaceVariant)
                Box(
                    Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                ) {
                    StashInput(
                        value = draft,
                        onValueChange = { draft = it.take(60) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "New folder name" },
                        textStyle = StashTypeVariant.BodyLarge.resolve().merge(TextStyle(color = colors.onSurface)),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { create() }),
                        cursorBrush = SolidColor(colors.primary),
                        decorationBox = { inner ->
                            if (draft.isEmpty()) {
                                StashText(
                                    text = "New folder",
                                    variant = StashTypeVariant.BodyLarge,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            inner()
                        },
                    )
                }
                if (draft.isNotBlank()) {
                    StashIconButton(
                        icon = IconName.Check,
                        accessibilityLabel = "Create folder",
                        onClick = create,
                        variant = StashIconButtonVariant.FILLED,
                        size = 44.dp,
                    )
                }
            }
            StashSheetScrollView(Modifier.weight(1f, fill = false)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    (listOf<DirOption?>(null) + list).forEach { d ->
                        androidx.compose.runtime.key(d?.id ?: "none") {
                            val selected = (d?.id) == current
                            val tone = d?.let {
                                val seed = FolderModel.dirSeed(it.dir)
                                remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
                            }
                            PressableSurface(
                                corner = 20.dp,
                                pressedScale = 0.98f,
                                onPress = { pick(d?.id, d?.name) },
                                isSelected = selected,
                                accessibilityLabel = d?.path ?: noneLabel,
                                containerColor = if (selected) colors.secondaryContainer else Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .padding(start = 10.dp + 20.dp * (d?.depth ?: 0), end = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(tone?.container ?: colors.surfaceContainerHighest),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (d != null) {
                                            Ico(FolderModel.dirIcon(d.dir), size = 20.dp, tint = tone?.onContainer ?: colors.onSurfaceVariant)
                                        } else {
                                            Ico(IconName.FolderOpen, size = 20.dp, tint = colors.onSurfaceVariant)
                                        }
                                    }
                                    StashText(
                                        text = d?.name ?: noneLabel,
                                        variant = StashTypeVariant.LabelLargeEmphasized,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (selected) Ico(IconName.Check, size = 22.dp, tint = colors.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
