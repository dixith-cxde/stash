package app.stash.bookmarks.screens.capture

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.Dir
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.capture.QuickAdd.toCaptureDraft
import app.stash.bookmarks.domain.capture.ShareNormalizer
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.SegmentedTabItem
import app.stash.bookmarks.ui.kit.SegmentedTabs
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashSheet
import app.stash.bookmarks.ui.kit.StashSheetScrollView
import app.stash.bookmarks.ui.kit.StashSplitButton
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.MorphingShapeView
import app.stash.bookmarks.ui.shapes.ShapeFit
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class CapturePicker { TAGS, FOLDER }

/**
 * Quick-save sheet (port of `src/app/capture.tsx`). Opened by the + button, a share from another
 * app, or "Save to Stash" on selected text. Link / Note / Quote / File tabs, suggested tags, a
 * collection picker and a split Save button; then a success state with "View item" and Undo.
 */
@Composable
fun CaptureScreen(route: Route.Capture, originId: String?, onDismiss: () -> Unit) {
    val services = LocalStash.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val haptics = rememberStashHaptics()
    val scope = rememberCoroutineScope()
    val draftStore = services.app.captureDraftStore

    // Drafts are read once: the form owns its values from here on.
    val drafts = remember { draftStore.state.value.drafts.map { it.toCaptureDraft() } }
    val form = remember { CaptureFormState.from(route, drafts) }
    var picker by remember { mutableStateOf<CapturePicker?>(null) }
    var saved by remember { mutableStateOf<CaptureSaved?>(null) }
    var busy by remember { mutableStateOf(false) }
    // "View item": the sheet closes first, then the item opens in its place.
    var viewAfterClose by remember { mutableStateOf<Route?>(null) }

    // Home-screen widget "Paste link" (stash://capture?paste=1): fill the link from the
    // clipboard. Android only lets a focused window read it, so wait for the screen to settle.
    val pasteOnOpen = route.paste == "1" && drafts.isEmpty()
    LaunchedEffect(pasteOnOpen) {
        if (!pasteOnOpen) return@LaunchedEffect
        delay(350)
        val link = ShareNormalizer.extractUrl(readClipboardText(context))
        if (link != null && form.url.isEmpty()) form.url = link
    }

    val dismiss: () -> Unit = {
        draftStore.clear()
        val next = viewAfterClose
        // Replace this screen with the item (pushing after a pop could race the pop).
        if (next != null) nav.replace(next) else onDismiss()
    }

    val current = saved
    // A note gets the whole screen: the sheet doesn't shrink when the keyboard opens.
    StashSheet(
        onDismiss = dismiss,
        accessibilityLabel = "Save to Stash",
        persistent = true,
        fill = form.mode == CaptureMode.NOTE && current == null && form.highlightDraft == null,
    ) { close ->
        if (current != null) {
            SavedView(
                saved = current,
                onUndo = {
                    haptics.cancel()
                    scope.launch {
                        val repo = services.repo
                        repo.deleteBookmarks(current.bookmarkIds)
                        for (id in current.highlightIds) repo.deleteHighlight(id)
                        current.createdDirId?.let { repo.deleteDir(it) }
                        saved = null
                    }
                },
                onView = {
                    viewAfterClose = when {
                        current.createdDirId != null -> Route.Folder(current.createdDirId)
                        current.viewId != null -> when (current.mode) {
                            CaptureMode.NOTE -> Route.Note(current.viewId)
                            CaptureMode.QUOTE -> Route.Highlight(current.viewId)
                            else -> Route.Item(current.viewId)
                        }
                        else -> null
                    }
                    close()
                },
            )
        } else {
            CaptureForm(
                form = form,
                busy = busy,
                onPicker = { picker = it },
                onCancel = {
                    haptics.cancel()
                    close()
                },
                onVoice = {
                    // Voice records on its own page, into the same collection / folder.
                    viewAfterClose = Route.VoiceRecord(folderId = form.folderId, dirId = form.dirId)
                    close()
                },
                onOpenDuplicate = { id ->
                    // RN: router.replace(`/item/${id}`) from inside the sheet.
                    viewAfterClose = Route.Item(id)
                    close()
                },
                onSave = {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            try {
                                val result = saveCapture(form, services.repo, services.domain.saveEngine)
                                haptics.save()
                                draftStore.clear()
                                saved = result
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
            )
        }
    }

    when (picker) {
        CapturePicker.FOLDER -> CaptureCollectionPicker(
            current = form.folderId,
            onPick = { form.folderId = it },
            onDismiss = { picker = null },
        )
        CapturePicker.TAGS -> CaptureTagPicker(
            selected = form.tagIds,
            onChange = { form.tagIds = it },
            onDismiss = { picker = null },
        )
        null -> Unit
    }
}

@Composable
private fun ColumnScope.CaptureForm(
    form: CaptureFormState,
    busy: Boolean,
    onPicker: (CapturePicker) -> Unit,
    onCancel: () -> Unit,
    onOpenDuplicate: (String) -> Unit,
    onSave: () -> Unit,
    onVoice: () -> Unit,
) {
    val colors = StashTheme.colors
    val springs = rememberStashSprings()
    val reason = form.missing()
    // The hint shows once Save was tried, and goes away as soon as the form is complete.
    var tried by remember { mutableStateOf(false) }
    val showReason = tried && reason != null
    val hl = form.highlightDraft
    val fill = form.mode == CaptureMode.NOTE && hl == null

    // Header and Save stay put; everything between scrolls, so with the keyboard up the
    // tags, collection and Save stay reachable.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (fill) Modifier.weight(1f) else Modifier.weight(1f, fill = false)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StashText(
                text = if (hl != null) "Save highlight" else "Save to Stash",
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            StashButton(
                onClick = onCancel,
                label = "Cancel",
                variant = StashButtonVariant.OUTLINED,
                size = ButtonSizeName.S,
                height = 44.dp,
            )
        }

        StashSheetScrollView(
            modifier = if (fill) Modifier.weight(1f) else Modifier.weight(1f, fill = false),
        ) {
            if (hl != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.tertiaryContainer)
                        .padding(16.dp),
                ) {
                    Ico(IconName.FormatQuote, size = 24.dp, tint = colors.onTertiaryContainer)
                    StashText(
                        text = hl.text,
                        variant = StashTypeVariant.Quote,
                        color = colors.onTertiaryContainer,
                        maxLines = 6,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            } else {
                SegmentedTabs<CaptureMode?>(
                    items = MODE_TABS,
                    value = form.mode,
                    onChange = { mode ->
                        tried = false
                        if (mode == null) {
                            onVoice()
                        } else {
                            form.mode = mode
                        }
                    },
                    accessibilityLabel = "What to save",
                    trackColor = colors.surface,
                )
                AnimatedContent(
                    targetState = form.mode,
                    transitionSpec = { LayoutMotion.enterFade togetherWith LayoutMotion.exitFade },
                    label = "CaptureMode",
                ) { mode ->
                    when (mode) {
                        CaptureMode.LINK -> LinkFields(form, onOpenDuplicate)
                        CaptureMode.NOTE -> NoteFields(form)
                        CaptureMode.QUOTE -> QuoteFields(form)
                        CaptureMode.FILE -> FileFields(form)
                    }
                }
            }

            if (form.mode == CaptureMode.LINK || form.mode == CaptureMode.QUOTE || hl != null) {
                TagRow(form, onAddTags = { onPicker(CapturePicker.TAGS) })
            }
            // Quotes live with highlights, which have tags but no collection.
            if (form.mode != CaptureMode.QUOTE && hl == null) {
                CollectionRow(
                    folderId = form.folderId,
                    setFolderId = { form.folderId = it },
                    onMore = { onPicker(CapturePicker.FOLDER) },
                )
            }

            AnimatedVisibility(
                visible = showReason,
                enter = LayoutMotion.enterFade,
                exit = LayoutMotion.exitFade,
            ) {
                Row(
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Ico(IconName.Info, size = 20.dp, tint = colors.onErrorContainer)
                    StashText(
                        text = reason.orEmpty(),
                        variant = StashTypeVariant.BodyMedium,
                        color = colors.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    val press: () -> Unit = {
        if (!busy) {
            if (reason != null) {
                tried = true
            } else {
                onSave()
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(springs.defaultSpatialSpec())
            .padding(top = if (showReason) 12.dp else 22.dp),
    ) {
        if (form.mode == CaptureMode.QUOTE && hl == null) {
            StashButton(
                onClick = press,
                label = if (busy) "Saving…" else CaptureMode.QUOTE.saveLabel,
                icon = IconName.BookmarkAdd,
                height = 56.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            StashSplitButton(
                label = when {
                    busy -> "Saving…"
                    hl != null -> "Save highlight"
                    else -> form.mode.saveLabel
                },
                icon = IconName.BookmarkAdd,
                onPress = press,
                onMenu = { onPicker(CapturePicker.FOLDER) },
                menuLabel = "Choose another collection",
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The four capture modes, then Voice (null), which opens the recorder. */
private val MODE_TABS: List<SegmentedTabItem<CaptureMode?>> =
    CaptureMode.entries.map { SegmentedTabItem<CaptureMode?>(it, it.label) } + SegmentedTabItem<CaptureMode?>(null, "Voice")

@Composable
private fun SavedView(
    saved: CaptureSaved,
    onUndo: () -> Unit,
    onView: () -> Unit,
) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val collections = rememberCollections()
    var shape by remember { mutableStateOf(MaterialShapeName.CIRCLE) }
    LaunchedEffect(Unit) {
        delay(60)
        shape = MaterialShapeName.COOKIE_9_SIDED
    }
    val folder = collections.firstOrNull { it.id == saved.folderId }
    val tone = folder?.let { CollectionTonesEngine.collectionTones(StashModel.folderSeed(it.folder), dark) }
    val dir = rememberDbQuery<Dir?>(null, saved.createdDirId) {
        saved.createdDirId?.let { getDir(it) }
    }.data
    val where = when {
        dir != null -> "new folder ${dir.name}"
        folder != null -> folder.name
        saved.mode == CaptureMode.QUOTE -> "Quotes"
        saved.highlightIds.isNotEmpty() -> "Highlights"
        else -> "Inbox"
    }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(visible = shown, enter = LayoutMotion.enterRise()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                MorphingShapeView(
                    shape = shape,
                    size = 96.dp,
                    color = tone?.container ?: colors.primaryContainer,
                    rotation = if (shape == MaterialShapeName.CIRCLE) 0f else 20f,
                    fit = ShapeFit.BOX,
                )
                Ico(IconName.Check, size = 44.dp, tint = tone?.onContainer ?: colors.onPrimaryContainer)
            }
            StashText(
                text = if (saved.alreadySavedAt != null) "Already in your stash" else "Saved to $where",
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp),
            )
            StashText(
                text = saved.alreadySavedAt?.let { "You saved this link ${Formatters.savedOn(it)}." }
                    ?: saved.mode.savedHint,
                variant = StashTypeVariant.BodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (saved.viewId != null) {
                    StashButton(
                        onClick = onView,
                        label = if (saved.createdDirId != null) "Open folder" else "View item",
                        icon = IconName.ArrowForward,
                        variant = StashButtonVariant.FILLED,
                        height = 56.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (saved.bookmarkIds.size + saved.highlightIds.size > 0) {
                    StashButton(
                        onClick = onUndo,
                        label = "Undo save",
                        variant = StashButtonVariant.TEXT,
                        size = ButtonSizeName.S,
                        height = 48.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
