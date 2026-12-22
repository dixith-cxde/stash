package app.stash.bookmarks.screens.folder

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.Dir
import app.stash.bookmarks.data.model.DirPatch
import app.stash.bookmarks.data.model.FolderModel
import app.stash.bookmarks.data.model.NewDirInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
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
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

private const val NAME_MAX = 60

/**
 * New folder (or edit one, with [Route.FolderNew.id]). [Route.FolderNew.parentId] makes it a
 * subfolder; [Route.FolderNew.collectionId] starts it in that collection. A folder can sit in a
 * collection or in none; its items can come from any collection. The page is only a sheet.
 * Port of `src/app/folder/new.tsx`.
 */
@Composable
fun FolderNewScreen(route: Route.FolderNew, originId: String?, onDismiss: () -> Unit) {
    val id = route.id
    val parentId = route.parentId
    val dirQ = rememberDbQuery<Dir?>(null, id) { if (id != null) getDir(id) else null }
    val parentQ = rememberDbQuery<Dir?>(null, parentId) { if (parentId != null) getDir(parentId) else null }
    val parent = parentQ.data
    if (id != null && dirQ.loading) return
    // Wait for the parent too, so the initial collection comes from it.
    if (parentId != null && parentQ.loading) return
    val dir = dirQ.data
    androidx.compose.runtime.key(dir?.id ?: "new") {
        FolderEditor(
            dir = dir,
            parent = parent,
            initialCollection = if (dir != null) dir.collectionId else (route.collectionId ?: parent?.collectionId),
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderEditor(dir: Dir?, parent: Dir?, initialCollection: String?, onDismiss: () -> Unit) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val collections = rememberCollections().data
    var name by rememberSaveable { mutableStateOf(dir?.name.orEmpty()) }
    var seed by rememberSaveable { mutableStateOf(dir?.color) }
    var collectionId by rememberSaveable { mutableStateOf(initialCollection) }
    val toneSeed = seed ?: StashModel.seedFor("dir:${dir?.id ?: "new"}")
    val tone = remember(toneSeed, dark) { CollectionTonesEngine.collectionTones(toneSeed, dark) }
    val editing = dir != null
    var created by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!editing) runCatching { focus.requestFocus() } }

    // Pop this sheet first, then open the new folder (see CollectionNewScreen for why).
    val dismiss: () -> Unit = {
        keyboard?.hide()
        onDismiss()
        created?.let { nav.push(Route.Folder(it)) }
    }

    StashSheet(onDismiss = dismiss, accessibilityLabel = if (editing) "Edit folder" else "New folder") { close ->
        val save: () -> Unit = save@{
            val n = name.trim()
            if (n.isEmpty() || saving) return@save
            saving = true
            focusManager.clearFocus()
            keyboard?.hide()
            scope.launch {
                if (dir != null) {
                    repo.updateDir(
                        dir.id,
                        DirPatch(name = n, color = Patch.Set(seed), collectionId = Patch.Set(collectionId)),
                    )
                    haptics.save()
                    showSnackbar("Folder updated")
                } else {
                    created = repo.createDir(
                        NewDirInput(name = n, parentId = parent?.id, collectionId = Patch.Set(collectionId), color = seed),
                    )
                    haptics.save()
                }
                close()
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.weight(1f, fill = false)) {
            Column(Modifier.padding(horizontal = 8.dp)) {
                StashText(
                    text = when {
                        editing -> "Edit folder"
                        parent != null -> "New subfolder"
                        else -> "New folder"
                    },
                    variant = StashTypeVariant.HeadlineSmallEmphasized,
                )
                if (parent != null && !editing) {
                    StashText(
                        text = "Inside ${parent.name}",
                        variant = StashTypeVariant.BodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.surfaceContainerHighest)
                    .padding(start = 8.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(tone.container),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(if (dir != null) FolderModel.dirIcon(dir) else "folder", size = 20.dp, tint = tone.onContainer)
                }
                StashInput(
                    value = name,
                    onValueChange = { name = it.take(NAME_MAX) },
                    singleLine = true,
                    textStyle = StashTypeVariant.BodyLarge.resolve().merge(TextStyle(color = colors.onSurface)),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus)
                        .semantics { contentDescription = "Folder name" },
                    decorationBox = { inner ->
                        Box {
                            if (name.isEmpty()) {
                                StashText(text = "Folder name", variant = StashTypeVariant.BodyLarge, color = colors.onSurfaceVariant)
                            }
                            inner()
                        }
                    },
                )
            }

            StashSheetScrollView(Modifier.weight(1f, fill = false)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StashText(
                        text = "Collection",
                        variant = StashTypeVariant.TitleSmallEmphasized,
                        color = colors.primary,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StashChip(label = "None", selected = collectionId == null, onClick = { collectionId = null })
                        collections.forEach { c ->
                            androidx.compose.runtime.key(c.node.id) {
                                StashChip(
                                    label = c.node.name,
                                    selected = collectionId == c.node.id,
                                    onClick = { collectionId = c.node.id },
                                )
                            }
                        }
                    }
                    StashText(
                        text = "The folder shows up in that collection. Items inside can still come from any collection.",
                        variant = StashTypeVariant.BodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )

                    StashText(
                        text = "Color",
                        variant = StashTypeVariant.TitleSmallEmphasized,
                        color = colors.primary,
                        modifier = Modifier.padding(horizontal = 8.dp).padding(top = 4.dp),
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        items(StashModel.COLLECTION_SEEDS, key = { it }) { s ->
                            val selected = s == seed
                            val c = remember(s, dark) { CollectionTonesEngine.collectionTones(s, dark).container }
                            // Tapping the chosen color again goes back to the folder's own hue.
                            FolderSwatch(color = c, selected = selected, onPress = { seed = if (selected) null else s })
                        }
                    }
                }
            }

            StashButton(
                label = if (editing) "Save" else "Create folder",
                icon = if (editing) IconName.Check else IconName.CreateNewFolder,
                enabled = name.isNotBlank(),
                onClick = save,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun FolderSwatch(color: Color, selected: Boolean, onPress: () -> Unit) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val corner by animateDpAsState(if (selected) 14.dp else 22.dp, springs.fastSpatialSpec(), label = "swatch")
    PressableSurface(
        corner = corner,
        pressedScale = 0.9f,
        onPress = onPress,
        accessibilityRole = Role.RadioButton,
        isSelected = selected,
        accessibilityLabel = "Color",
        containerColor = color,
        border = androidx.compose.foundation.BorderStroke(2.dp, if (selected) colors.onSurface else Color.Transparent),
    ) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            if (selected) Ico(IconName.Check, size = 20.dp, tint = colors.onSurface)
        }
    }
}
