package app.stash.bookmarks.screens.markdown

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.notes.MdFormat
import app.stash.bookmarks.domain.notes.NoteFormat
import app.stash.bookmarks.domain.notes.Selection
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.GoogleSansFlexFontFamily
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashMonoFontFamily
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class Tool(val label: String, val icon: IconName? = null, val glyph: String? = null, val format: MdFormat)

/** Formatting actions: wrap the selection, or start the current line with a marker. */
private val TOOLS = listOf(
    Tool("Heading", glyph = "H", format = MdFormat(line = "## ")),
    Tool("Bold", icon = IconName.FormatBold, format = MdFormat(wrap = "**" to "**")),
    Tool("Italic", icon = IconName.FormatItalic, format = MdFormat(wrap = "_" to "_")),
    Tool("Bulleted list", icon = IconName.FormatListBulleted, format = MdFormat(line = "- ")),
    Tool("Numbered list", icon = IconName.FormatListNumbered, format = MdFormat(line = "1. ")),
    Tool("Checklist", icon = IconName.Checklist, format = MdFormat(line = "- [ ] ")),
    Tool("Quote", icon = IconName.FormatQuote, format = MdFormat(line = "> ")),
    Tool("Code", icon = IconName.Code, format = MdFormat(wrap = "`" to "`")),
    Tool("Web link", icon = IconName.Link, format = MdFormat(wrap = "[" to "](https://)")),
    Tool("Link a saved item", glyph = "[[ ]]", format = MdFormat(wrap = "[[" to "]]")),
)

/** Typing pauses longer than this start a new undo step. */
private const val UNDO_PAUSE = 700L
private const val UNDO_MAX = 100

/** The parent hears about typing at most this often (it may re-render a whole sheet). */
private const val REPORT_DELAY = 250L

private const val PLACEHOLDER = "Start writing…\n\n## Headings, **bold**, _italic_\n- lists and - [ ] tasks continue on Enter"

/**
 * Full-screen Markdown writer, opened from a note's body (capture sheet and note editor).
 * Port of `src/features/notes/MarkdownWriter.tsx`. The text field fills the screen above the
 * keyboard and scrolls itself, so the caret stays in view; the formatting bar sits right on top
 * of the keyboard. Enter continues lists, pasted text is tidied, Undo / Redo walk the edit
 * history, Preview shows the rendered note. Shows in its own full-screen window above
 * everything; Back (gesture or button) returns.
 *
 * @param initial text when the writer opens; afterwards the writer owns it and reports through [onChange].
 * @param backLabel the top-left button's label: says where it goes ("Back to note").
 * @param onBack called with the final text when the writer closes.
 * @param heading shown small above the text, so the page says what is being written.
 * @param status extra top-bar content on the right (a "Saved" status).
 */
@Composable
fun MarkdownWriter(
    initial: String,
    onChange: (md: String) -> Unit,
    backLabel: String,
    onBack: (md: String) -> Unit,
    heading: String? = null,
    status: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = StashTheme.colors
    val scope = rememberCoroutineScope()
    val onChangeLatest by rememberUpdatedState(onChange)
    val onBackLatest by rememberUpdatedState(onBack)

    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    var preview by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    val history = remember { WriterHistory() }
    var report by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose { report?.cancel() } }

    fun scheduleReport() {
        report?.cancel()
        report = scope.launch {
            delay(REPORT_DELAY)
            onChangeLatest(value.text)
        }
    }

    fun commit(next: TextFieldValue, step: Boolean = false) {
        val prev = value.text
        if (next.text == prev) {
            value = next
            return
        }
        val now = System.currentTimeMillis()
        if (step || now - history.lastEdit > UNDO_PAUSE || history.undo.isEmpty()) {
            history.undo.addLast(prev)
            while (history.undo.size > UNDO_MAX) history.undo.removeFirst()
        }
        history.lastEdit = if (step) 0L else now
        history.redo.clear()
        value = next
        scheduleReport()
    }

    fun walk(from: ArrayDeque<String>, to: ArrayDeque<String>) {
        val prev = from.removeLastOrNull() ?: return
        to.addLast(value.text)
        history.lastEdit = 0L
        val caret = value.selection.end.coerceAtMost(prev.length)
        value = TextFieldValue(prev, TextRange(caret))
        scheduleReport()
    }

    // Enter animates the page in; Back fades it out, then hands the text back.
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    var closing by remember { mutableStateOf(false) }
    fun back() {
        if (closing) return
        closing = true
        report?.cancel()
        onChangeLatest(value.text)
        visible.targetState = false
    }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (closing && visible.isIdle && !visible.currentState) onBackLatest(value.text)
    }

    fun onType(next: TextFieldValue) {
        if (next.text == value.text) {
            value = next
            return
        }
        val sel = Selection(value.selection.min, value.selection.max)
        val edit = NoteFormat.smartEdit(value.text, next.text, sel)
        if (edit != null) {
            commit(TextFieldValue(edit.text, TextRange(edit.selection.start, edit.selection.end)), step = true)
        } else {
            commit(next)
        }
    }

    fun apply(tool: Tool) {
        val sel = Selection(value.selection.min, value.selection.max)
        val next = NoteFormat.applyFormat(value.text, sel, tool.format)
        commit(TextFieldValue(next.text, TextRange(next.selection.start, next.selection.end)), step = true)
        runCatching { focus.requestFocus() }
    }

    Dialog(
        onDismissRequest = { back() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        AnimatedVisibility(
            visibleState = visible,
            enter = LayoutMotion.enterRise(),
            exit = LayoutMotion.exitFade,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(colors.surface)
                    .semantics { contentDescription = "Markdown writer" }
                    // Above the keyboard when it is up, above the gesture bar when it is not.
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(WindowInsets.statusBars.asPaddingValues())
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    BackPill(label = backLabel, onClick = { back() })
                    Row(
                        Modifier
                            .weight(1f)
                            .padding(end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    ) {
                        status?.invoke(this)
                    }
                    StashIconButton(icon = IconName.Undo, accessibilityLabel = "Undo", onClick = { walk(history.undo, history.redo) })
                    StashIconButton(icon = IconName.Redo, accessibilityLabel = "Redo", onClick = { walk(history.redo, history.undo) })
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (heading != null && heading.isNotEmpty()) {
                        StashText(
                            text = heading,
                            variant = StashTypeVariant.TitleMediumEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Ico(IconName.Markdown, size = 18.dp, tint = colors.onSurfaceVariant)
                            StashText(text = "Markdown", variant = StashTypeVariant.LabelLarge, color = colors.onSurfaceVariant)
                        }
                    }
                    StashButton(
                        onClick = { preview = !preview },
                        label = if (preview) "Edit" else "Preview",
                        icon = if (preview) IconName.Edit else IconName.Visibility,
                        variant = StashButtonVariant.TONAL,
                        size = ButtonSizeName.S,
                        height = 40.dp,
                    )
                }

                AnimatedContent(
                    targetState = preview,
                    transitionSpec = { LayoutMotion.enterFade togetherWith LayoutMotion.exitFade },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    label = "writer-mode",
                ) { showPreview ->
                    if (showPreview) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(start = 24.dp, end = 24.dp, bottom = 40.dp),
                        ) {
                            if (value.text.isNotBlank()) {
                                MarkdownView(
                                    markdown = value.text,
                                    onToggleTask = { i ->
                                        val t = StashModel.tasksIn(value.text).getOrNull(i)
                                        if (t != null) {
                                            val next = StashModel.toggleTask(value.text, t.line)
                                            commit(TextFieldValue(next, TextRange(value.selection.end.coerceAtMost(next.length))), step = true)
                                        }
                                    },
                                )
                            } else {
                                StashText(
                                    text = "Nothing written yet.",
                                    variant = StashTypeVariant.BodyLarge,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 16.dp),
                                )
                            }
                        }
                    } else {
                        // The field scrolls itself (no outer scroll): the caret stays in view.
                        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                        val style = TextStyle(
                            fontFamily = GoogleSansFlexFontFamily,
                            fontSize = 17.sp,
                            lineHeight = 27.sp,
                            color = colors.onSurface,
                        )
                        BasicTextField(
                            value = value,
                            onValueChange = { onType(it) },
                            textStyle = style,
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier
                                .fillMaxSize()
                                .focusRequester(focus)
                                .semantics { contentDescription = "Note text, Markdown" },
                            decorationBox = { inner ->
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
                                ) {
                                    if (value.text.isEmpty()) {
                                        StashText(text = PLACEHOLDER, color = colors.onSurfaceVariant, style = style)
                                    }
                                    inner()
                                }
                            },
                        )
                    }
                }

                if (!preview) {
                    Column(Modifier.fillMaxWidth()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(0.5.dp)
                                .background(colors.outlineVariant),
                        )
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(colors.surfaceContainer)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .semantics { contentDescription = "Formatting" },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            TOOLS.forEach { t -> ToolButton(t) { apply(t) } }
                        }
                    }
                }
            }
        }
    }
}

/** Undo / redo stacks and the time of the last typed edit (not state: they never draw). */
private class WriterHistory {
    val undo = ArrayDeque<String>()
    val redo = ArrayDeque<String>()
    var lastEdit = 0L
}

@Composable
private fun ToolButton(t: Tool, onPress: () -> Unit) {
    val colors = StashTheme.colors
    val wide = (t.glyph?.length ?: 0) > 1
    PressableSurface(
        kind = PressMorphKind.BUTTON,
        corner = 14.dp,
        pressedCorner = 22.dp,
        onPress = onPress,
        accessibilityLabel = t.label,
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp)
            .height(44.dp),
    ) {
        Box(
            Modifier
                .defaultMinSize(minWidth = 44.dp)
                .height(44.dp)
                .padding(horizontal = if (wide) 12.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (t.icon != null) {
                Ico(t.icon, size = 22.dp, tint = colors.onSurface)
            } else {
                val mono = t.glyph == "[[ ]]"
                StashText(
                    text = t.glyph.orEmpty(),
                    color = if (mono) colors.primary else colors.onSurface,
                    style = TextStyle(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = if (mono) StashMonoFontFamily else GoogleSansFlexFontFamily,
                    ),
                )
            }
        }
    }
}
