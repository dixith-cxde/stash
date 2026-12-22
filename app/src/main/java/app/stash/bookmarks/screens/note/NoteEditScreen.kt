package app.stash.bookmarks.screens.note

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.FetchStatus
import app.stash.bookmarks.data.model.NewBookmarkInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.detail.OrganizeCard
import app.stash.bookmarks.screens.markdown.MarkdownView
import app.stash.bookmarks.screens.markdown.MarkdownWriter
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.shapes.StashLoadingIndicator
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Changes save this long (ms) after the last edit. */
private const val SAVE_DELAY_MS = 600L

private enum class SaveState { SAVING, SAVED }

/**
 * Saves the note: updates it, or creates it on the first non-empty save (a second save while
 * the first create is still running waits for its id).
 */
@Stable
private class NoteSaver(
    private val repo: StashRepository,
    private val folderId: String?,
    initialId: String?,
) {
    var noteId by mutableStateOf(initialId)
        private set
    private var creating: CompletableDeferred<String>? = null

    suspend fun persist(title: String, md: String) {
        if (title.isBlank() && md.isBlank() && noteId == null && creating == null) return
        val t = title.trim().ifEmpty { "Untitled note" }
        val id = noteId
        val pending = creating
        when {
            id != null -> repo.updateBookmark(id, BookmarkPatch(title = t, content = Patch.Set(md)))
            pending != null -> repo.updateBookmark(pending.await(), BookmarkPatch(title = t, content = Patch.Set(md)))
            else -> {
                val d = CompletableDeferred<String>()
                creating = d
                val newId = repo.createBookmark(
                    NewBookmarkInput(
                        type = BookmarkType.TEXT,
                        title = t,
                        content = md,
                        folderId = folderId?.takeIf { it.isNotEmpty() },
                        fetchStatus = FetchStatus.DONE,
                    ),
                )
                d.complete(newId)
                noteId = newId
            }
        }
    }
}

/**
 * Note editor (design: Editor artboard). The page holds the title, tags / collection and the
 * rendered body; tapping the body opens the full-screen Markdown writer (keyboard, toolbar,
 * Undo / Redo, Preview) with a "Back to note" button. Changes save automatically (debounced)
 * with a "Saving… / Saved" status. Id "new" creates a note (in [Route.NoteEdit.folderId]).
 * Port of `src/app/note/[id]/edit.tsx`.
 */
@Composable
fun NoteEditScreen(route: Route.NoteEdit, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.AXIS_Y, onDismiss = onDismiss, originId = originId) {
        Editor(route.id, route.folderId)
    }
}

@Composable
private fun SaveStatus(status: SaveState, modifier: Modifier = Modifier) {
    val colors = StashTheme.colors
    Row(
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (status == SaveState.SAVING) {
            StashLoadingIndicator(size = 22.dp, contentDescription = "Saving")
        } else {
            val shown = remember { MutableTransitionState(false) }.apply { targetState = true }
            AnimatedVisibility(visibleState = shown, enter = LayoutMotion.enterFade, exit = LayoutMotion.exitFade) {
                Ico(IconName.CloudDone, size = 18.dp, tint = colors.onSurfaceVariant)
            }
        }
        StashText(
            text = if (status == SaveState.SAVING) "Saving\u2026" else "Saved",
            variant = StashTypeVariant.BodySmall,
            color = colors.onSurfaceVariant,
            style = TextStyle(fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
private fun Editor(id: String, folderId: String?) {
    val colors = StashTheme.colors
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val close = LocalTransitionClose.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isNew = id == "new"
    val saver = remember(repo) { NoteSaver(repo, folderId, if (isNew) null else id) }
    val noteId = saver.noteId
    val result = rememberDbQuery<BookmarkWithTags?>(null, noteId) { if (noteId != null) getBookmark(noteId) else null }
    val b = result.data

    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var writing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(SaveState.SAVED) }
    var ready by remember { mutableStateOf(isNew) }
    var timer by remember { mutableStateOf<Job?>(null) }
    val titleFocus = remember { FocusRequester() }

    // Load the note once.
    LaunchedEffect(b, result.loading) {
        if (ready || result.loading || b == null) return@LaunchedEffect
        ready = true
        title = b.title
        body = b.content.orEmpty()
    }
    LaunchedEffect(Unit) {
        if (isNew) runCatching { titleFocus.requestFocus() }
    }

    suspend fun persist(t: String, md: String) {
        saver.persist(t, md)
        status = SaveState.SAVED
    }

    fun schedule(t: String, md: String) {
        status = SaveState.SAVING
        timer?.cancel()
        timer = scope.launch {
            delay(SAVE_DELAY_MS)
            persist(t, md)
        }
    }

    suspend fun flush() {
        timer?.cancel()
        timer = null
        persist(title, body)
    }

    // Leaving with an edit still waiting for its timer (system back, predictive back) saves it;
    // the page's own scope is cancelled by then.
    val pendingState = rememberUpdatedState(Triple(timer, title, body))
    DisposableEffect(saver) {
        onDispose {
            val (job, t, md) = pendingState.value
            if (job != null && job.isActive) {
                job.cancel()
                CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch { saver.persist(t, md) }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = statusTop + 12.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BackPill(label = "Back", onClick = {
                    scope.launch {
                        flush()
                        close()
                    }
                })
                SaveStatus(status, Modifier.weight(1f))
                StashButton(
                    onClick = {
                        scope.launch {
                            flush()
                            haptics.save()
                            close()
                        }
                    },
                    label = "Done",
                    size = ButtonSizeName.S,
                    height = 48.dp,
                )
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = navBottom + 40.dp),
            ) {
                StashInput(
                    value = title,
                    onValueChange = { t ->
                        // Return moves on to the body (RN submitBehavior="blurAndSubmit").
                        if (t.contains('\n')) {
                            val clean = t.replace("\n", "")
                            if (clean != title) {
                                title = clean
                                schedule(clean, body)
                            }
                            writing = true
                        } else {
                            title = t
                            schedule(t, body)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(titleFocus)
                        .semantics { contentDescription = "Title" },
                    textStyle = StashTypeVariant.HeadlineMediumEmphasized.resolve().merge(TextStyle(color = colors.onSurface)),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { writing = true }),
                    cursorBrush = SolidColor(colors.primary),
                    decorationBox = { inner ->
                        Box {
                            if (title.isEmpty()) {
                                StashText(
                                    text = "Title",
                                    variant = StashTypeVariant.HeadlineMediumEmphasized,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            inner()
                        }
                    },
                )
                if (b != null) {
                    OrganizeCard(b = b, compact = true, modifier = Modifier.padding(top = 10.dp))
                }

                val hasBody = body.isNotBlank()
                PressableSurface(
                    corner = 28.dp,
                    pressedCorner = 20.dp,
                    onPress = { writing = true },
                    accessibilityLabel = if (hasBody) "Edit note text" else "Start writing",
                    containerColor = colors.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, colors.outlineVariant),
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .fillMaxWidth()
                        .heightIn(min = 220.dp),
                ) {
                    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 20.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Ico(IconName.Markdown, size = 18.dp, tint = colors.primary)
                            StashText(
                                text = "Note text",
                                variant = StashTypeVariant.LabelLargeEmphasized,
                                color = colors.primary,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                Modifier
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(colors.secondaryContainer)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Ico(IconName.Edit, size = 16.dp, tint = colors.onSecondaryContainer)
                                StashText(
                                    text = if (hasBody) "Edit" else "Write",
                                    variant = StashTypeVariant.LabelLarge,
                                    color = colors.onSecondaryContainer,
                                    style = TextStyle(fontWeight = FontWeight.Bold),
                                )
                            }
                        }
                        if (hasBody) {
                            MarkdownView(
                                markdown = body,
                                onToggleTask = { i ->
                                    val t = StashModel.tasksIn(body).getOrNull(i)
                                    if (t != null) {
                                        val md = StashModel.toggleTask(body, t.line)
                                        body = md
                                        schedule(title, md)
                                    }
                                },
                            )
                        } else {
                            StashText(
                                text = "Tap to start writing. Markdown works: headings, lists, checklists, links.",
                                variant = StashTypeVariant.BodyLarge,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (writing) {
        MarkdownWriter(
            initial = body,
            heading = title.trim().ifEmpty { null },
            backLabel = "Back to note",
            status = { SaveStatus(status) },
            onChange = { md ->
                body = md
                schedule(title, md)
            },
            onBack = { md ->
                body = md
                writing = false
                timer?.cancel()
                timer = null
                val t = title
                scope.launch { persist(t, md) }
            },
        )
    }
}
