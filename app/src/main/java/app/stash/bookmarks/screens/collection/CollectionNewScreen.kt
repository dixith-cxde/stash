package app.stash.bookmarks.screens.collection

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.Folder
import app.stash.bookmarks.data.model.FolderPatch
import app.stash.bookmarks.data.model.NewFolderInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashSheet
import app.stash.bookmarks.ui.kit.StashSheetScrollView
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.CollectionTones
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

private const val NAME_MAX = 60

/**
 * New collection (or edit one, with [Route.CollectionNew.id]): a live preview card in the chosen
 * tone, then name, color and icon. Created collections open right away. The page is only a
 * sheet over whatever is underneath.
 * Port of `src/app/collection/new.tsx`.
 */
@Composable
fun CollectionNewScreen(route: Route.CollectionNew, originId: String?, onDismiss: () -> Unit) {
    val id = route.id
    val q = rememberDbQuery<Folder?>(null, id) { if (id != null) getFolder(id) else null }
    if (id != null && q.loading) return
    val folder = q.data
    androidx.compose.runtime.key(folder?.id ?: "new") {
        CollectionEditor(folder = folder, onDismiss = onDismiss)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CollectionEditor(folder: Folder?, onDismiss: () -> Unit) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var name by rememberSaveable { mutableStateOf(folder?.name.orEmpty()) }
    // A new collection starts on a random palette color.
    var seed by rememberSaveable { mutableStateOf(folder?.color ?: StashModel.COLLECTION_SEEDS.random()) }
    var icon by rememberSaveable { mutableStateOf(if (folder != null) StashModel.folderIcon(folder) else "folder") }
    val tone = remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
    val editing = folder != null
    // Set once a new collection is created; the page opens it after the sheet has fully closed.
    var created by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!editing) runCatching { focus.requestFocus() } }

    // Runs once the sheet has animated away. Pop this route first, then open the new
    // collection, so the page never stacks on top of a sheet that is still up.
    val dismiss: () -> Unit = {
        keyboard?.hide()
        onDismiss()
        created?.let { nav.push(Route.Collection(it)) }
    }

    StashSheet(
        onDismiss = dismiss,
        accessibilityLabel = if (editing) "Edit collection" else "New collection",
    ) { close ->
        val save: () -> Unit = save@{
            val n = name.trim()
            if (n.isEmpty() || saving) return@save
            saving = true
            // Put the keyboard away first, so the sheet slides fully off screen.
            focusManager.clearFocus()
            keyboard?.hide()
            scope.launch {
                if (folder != null) {
                    repo.updateFolder(folder.id, FolderPatch(name = n, color = Patch.Set(seed), icon = Patch.Set(icon)))
                    haptics.save()
                    showSnackbar("Collection updated")
                    close()
                } else {
                    created = repo.createFolder(NewFolderInput(name = n, color = seed, icon = icon))
                    haptics.save()
                    close()
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.weight(1f, fill = false)) {
            StashText(
                text = if (editing) "Edit collection" else "New collection",
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.surfaceContainerHighest)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                val style = StashTypeVariant.BodyLarge.resolve().merge(TextStyle(color = colors.onSurface))
                StashInput(
                    value = name,
                    onValueChange = { name = it.take(NAME_MAX) },
                    singleLine = true,
                    textStyle = style,
                    // Enter only puts the keyboard away; the collection is made with the button.
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .semantics { contentDescription = "Collection name" },
                    decorationBox = { inner ->
                        Box {
                            if (name.isEmpty()) {
                                StashText(text = "Name", variant = StashTypeVariant.BodyLarge, color = colors.onSurfaceVariant)
                            }
                            inner()
                        }
                    },
                )
            }

            StashSheetScrollView(Modifier.weight(1f, fill = false)) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Preview(tone = tone, icon = icon, title = name.trim().ifEmpty { "Untitled" })

                    StashText(
                        text = "Color",
                        variant = StashTypeVariant.TitleSmallEmphasized,
                        color = colors.primary,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        items(StashModel.COLLECTION_SEEDS, key = { it }) { s ->
                            val c = remember(s, dark) { CollectionTonesEngine.collectionTones(s, dark).container }
                            Swatch(color = c, selected = s == seed, onPress = { seed = s })
                        }
                    }

                    StashText(
                        text = "Icon",
                        variant = StashTypeVariant.TitleSmallEmphasized,
                        color = colors.primary,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StashModel.COLLECTION_ICONS.forEach { i ->
                            androidx.compose.runtime.key(i) {
                                IconChoice(icon = i, selected = i == icon, tone = tone, onPress = { icon = i })
                            }
                        }
                    }
                }
            }

            StashButton(
                label = if (editing) "Save" else "Create collection",
                icon = if (editing) IconName.Check else IconName.Add,
                enabled = name.isNotBlank(),
                onClick = save,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Preview(tone: CollectionTones, icon: String, title: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(tone.container),
    ) {
        Box(Modifier.matchParentSize()) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 50.dp, y = (-60).dp)
                    .wrapContentSize(align = Alignment.TopEnd, unbounded = true),
            ) {
                ShapeView(name = MaterialShapeName.COOKIE_9_SIDED, size = 180.dp, color = tone.accent)
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(18.dp),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(tone.onContainer),
                contentAlignment = Alignment.Center,
            ) {
                Ico(icon, size = 24.dp, tint = tone.container)
            }
            StashText(
                text = title,
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                color = tone.onContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** A color choice: circle at rest, rounded square with a check when chosen (fastSpatial). */
@Composable
private fun Swatch(color: Color, selected: Boolean, onPress: () -> Unit) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val corner by animateDpAsState(if (selected) 14.dp else 22.dp, springs.fastSpatialSpec(), label = "swatch")
    PressableSurface(
        corner = 0.dp,
        pressedScale = 0.9f,
        onPress = onPress,
        accessibilityRole = Role.RadioButton,
        isSelected = selected,
        accessibilityLabel = "Color",
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(corner))
                .background(color)
                .border(2.dp, if (selected) colors.onSurface else Color.Transparent, RoundedCornerShape(corner)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Ico(IconName.Check, size = 20.dp, tint = colors.onSurface)
        }
    }
}

@Composable
private fun IconChoice(icon: String, selected: Boolean, tone: CollectionTones, onPress: () -> Unit) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val corner by animateDpAsState(if (selected) 14.dp else 26.dp, springs.fastSpatialSpec(), label = "iconCorner")
    val bg by animateColorAsState(
        if (selected) tone.container else colors.surfaceContainerHigh,
        springs.defaultEffectsSpec(),
        label = "iconBg",
    )
    PressableSurface(
        corner = 0.dp,
        pressedScale = 0.9f,
        onPress = onPress,
        accessibilityRole = Role.RadioButton,
        isSelected = selected,
        accessibilityLabel = icon,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(corner))
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Ico(icon, size = 22.dp, tint = if (selected) tone.onContainer else colors.onSurfaceVariant)
        }
    }
}
