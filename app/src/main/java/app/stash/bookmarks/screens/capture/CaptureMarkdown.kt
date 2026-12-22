package app.stash.bookmarks.screens.capture

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

private class WriterTool(val label: String, val icon: IconName?, val glyph: String?, val format: MdFormat)

/** Formatting actions: wrap the selection, or start the current line with a marker. */
private val TOOLS = listOf(
    WriterTool("Heading", null, "H", MdFormat(line = "## ")),
    WriterTool("Bold", IconName.FormatBold, null, MdFormat(wrap = "**" to "**")),
    WriterTool("Italic", IconName.FormatItalic, null, MdFormat(wrap = "_" to "_")),
    WriterTool("Bulleted list", IconName.FormatListBulleted, null, MdFormat(line = "- ")),
    WriterTool("Numbered list", IconName.FormatListNumbered, null, MdFormat(line = "1. ")),
    WriterTool("Checklist", IconName.Checklist, null, MdFormat(line = "- [ ] ")),
    WriterTool("Quote", IconName.FormatQuote, null, MdFormat(line = "> ")),
    WriterTool("Code", IconName.Code, null, MdFormat(wrap = "`" to "`")),
    WriterTool("Web link", IconName.Link, null, MdFormat(wrap = "[" to "](https://)")),
    WriterTool("Link a saved item", null, "[[ ]]", MdFormat(wrap = "[[" to "]]")),
)

/** Typing pauses longer than this start a new undo step. */
private const val UNDO_PAUSE = 700L
private const val UNDO_MAX = 100

/** The parent hears about typing at most this often (it may re-render a whole sheet). */
private const val REPORT_DELAY = 250L

private const val WRITER_PLACEHOLDER =
    "Start writing…\n\n## Headings, **bold**, _italic_\n- lists and - [ ] tasks continue on Enter"

/**
 * Full-screen Markdown writer opened from the capture sheet's note card (port of
 * `src/features/notes/MarkdownWriter.tsx` as used by `src/app/capture.tsx`). Enter continues
 * lists, Undo / Redo walk the edit history, Preview shows the rendered note. Shown in a
 * full-screen dialog above the sheet; Back (gesture or button) returns with the final text.
 */
@Composable
internal fun CaptureMarkdownWriter(
    initial: String,
    heading: String?,
    backLabel: String,
    onChange: (String) -> Unit,
    onBack: (String) -> Unit,
) {
    val colors = StashTheme.colors
    val scope = rememberCoroutineScope()
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    var preview by remember { mutableStateOf(false) }
    val undo = remember { ArrayDeque<String>() }
    val redo = remember { ArrayDeque<String>() }
    var lastEdit by remember { mutableStateOf(0L) }
    var report by remember { mutableStateOf<Job?>(null) }
    val onChangeNow by rememberUpdatedState(onChange)
    val focus = remember { FocusRequester() }

    fun scheduleReport(text: String) {
        report?.cancel()
        report = scope.launch {
            delay(REPORT_DELAY)
            onChangeNow(text)
        }
    }

    fun commit(next: TextFieldValue, step: Boolean) {
        val prev = value.text
        if (next.text == prev) {
            value = next
            return
        }
        val now = System.currentTimeMillis()
        if (step || now - lastEdit > UNDO_PAUSE || undo.isEmpty()) {
            undo.addLast(prev)
            while (undo.size > UNDO_MAX) undo.removeFirst()
        }
        lastEdit = if (step) 0L else now
        redo.clear()
        value = next
        scheduleReport(next.text)
    }

    fun walk(from: ArrayDeque<String>, to: ArrayDeque<String>) {
        val prev = from.removeLastOrNull() ?: return
        to.addLast(value.text)
        lastEdit = 0L
        value = TextFieldValue(prev, TextRange(prev.length))
        scheduleReport(prev)
    }

    val back = {
        report?.cancel()
        onChangeNow(value.text)
        onBack(value.text)
    }

    DisposableEffect(Unit) { onDispose { report?.cancel() } }

    Dialog(
        onDismissRequest = back,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler(onBack = back)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.surface)
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BackPill(label = backLabel, onClick = back)
                Box(Modifier.weight(1f))
                StashIconButton(
                    icon = IconName.Undo,
                    accessibilityLabel = "Undo",
                    onClick = { walk(undo, redo) },
                )
                StashIconButton(
                    icon = IconName.Redo,
                    accessibilityLabel = "Redo",
                    onClick = { walk(redo, undo) },
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (heading != null) {
                    StashText(
                        text = heading,
                        variant = StashTypeVariant.TitleMediumEmphasized,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Row(
                        modifier = Modifier.weight(1f),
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
                modifier = Modifier.weight(1f),
                label = "WriterMode",
            ) { showPreview ->
                if (showPreview) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 24.dp, end = 24.dp, bottom = 40.dp),
                    ) {
                        if (value.text.isNotBlank()) {
                            CaptureMarkdownPreview(markdown = value.text)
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
                    // The field scrolls itself, so the caret always stays in view.
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    val style = TextStyle(
                        fontFamily = GoogleSansFlexFontFamily,
                        fontSize = 17.sp,
                        lineHeight = 27.sp,
                        color = colors.onSurface,
                    )
                    BasicTextField(
                        value = value,
                        onValueChange = { next ->
                            val sel = value.selection
                            val edit = if (next.text != value.text) {
                                NoteFormat.smartEdit(value.text, next.text, Selection(sel.min, sel.max))
                            } else {
                                null
                            }
                            if (edit != null) {
                                commit(
                                    TextFieldValue(edit.text, TextRange(edit.selection.start, edit.selection.end)),
                                    step = true,
                                )
                            } else {
                                commit(next, step = false)
                            }
                        },
                        textStyle = style,
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(focus)
                            .semantics { contentDescription = "Note text, Markdown" }
                            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
                        decorationBox = { inner ->
                            Box {
                                if (value.text.isEmpty()) {
                                    StashText(
                                        text = WRITER_PLACEHOLDER,
                                        style = style.copy(color = colors.onSurfaceVariant),
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
            }
            if (!preview) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.outlineVariant),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceContainer)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .semantics { contentDescription = "Formatting" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (t in TOOLS) {
                        PressableSurface(
                            corner = 14.dp,
                            pressedCorner = 22.dp,
                            kind = PressMorphKind.BUTTON,
                            onPress = {
                                val sel = value.selection
                                val next = NoteFormat.applyFormat(value.text, Selection(sel.min, sel.max), t.format)
                                commit(
                                    TextFieldValue(next.text, TextRange(next.selection.start, next.selection.end)),
                                    step = true,
                                )
                                runCatching { focus.requestFocus() }
                            },
                            accessibilityLabel = t.label,
                            modifier = Modifier
                                .height(44.dp)
                                .widthIn(min = 44.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = if ((t.glyph?.length ?: 0) > 1) 12.dp else 0.dp),
                            ) {
                                if (t.icon != null) {
                                    Ico(t.icon, size = 22.dp, tint = colors.onSurface)
                                } else {
                                    val mono = t.glyph == "[[ ]]"
                                    StashText(
                                        text = t.glyph.orEmpty(),
                                        style = TextStyle(
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = if (mono) StashMonoFontFamily else GoogleSansFlexFontFamily,
                                            color = if (mono) colors.primary else colors.onSurface,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val HEADING_RE = Regex("""^(#{1,6})\s+(.*)$""")
private val TASK_RE = Regex("""^\s*[-*+] \[([ xX])]\s+(.*)$""")
private val BULLET_RE = Regex("""^\s*[-*+]\s+(.*)$""")
private val NUMBER_RE = Regex("""^\s*(\d{1,9})[.)]\s+(.*)$""")
private val QUOTE_RE = Regex("""^\s*>\s?(.*)$""")
private val INLINE_RE = Regex("""\*\*(.+?)\*\*|__(.+?)__|(?<![\w*])[_*](.+?)[_*](?![\w*])|`([^`]+)`|\[\[(.+?)]]|\[([^\]]+)]\([^)]*\)""")

/**
 * Read-only Markdown preview for the capture note card and the writer's Preview. A compact
 * renderer for headings, lists, tasks, quotes, code fences and inline bold / italic / code /
 * links; the shared reader-grade MarkdownView lives with the note screens.
 */
@Composable
internal fun CaptureMarkdownPreview(markdown: String, modifier: Modifier = Modifier) {
    val colors = StashTheme.colors
    val blocks = remember(markdown) { previewBlocks(markdown) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (b in blocks) {
            when (b) {
                is PreviewBlock.Heading -> RichText(
                    text = inline(b.text, colors.primary),
                    variant = when (b.depth) {
                        1 -> StashTypeVariant.TitleLargeEmphasized
                        2 -> StashTypeVariant.TitleMediumEmphasized
                        else -> StashTypeVariant.TitleSmallEmphasized
                    },
                    modifier = Modifier.padding(top = 6.dp),
                )
                is PreviewBlock.Item -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (b.task != null) {
                        Ico(
                            if (b.task) IconName.CheckCircleFill else IconName.CheckCircle,
                            size = 20.dp,
                            tint = if (b.task) colors.primary else colors.onSurfaceVariant,
                        )
                    } else {
                        StashText(text = b.marker, variant = StashTypeVariant.BodyLarge, color = colors.primary)
                    }
                    RichText(text = inline(b.text, colors.primary), variant = StashTypeVariant.BodyLarge)
                }
                is PreviewBlock.Quote -> Row(
                    modifier = Modifier.heightIn(min = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .padding(vertical = 2.dp)
                            .height(24.dp)
                            .widthIn(min = 3.dp, max = 3.dp)
                            .background(colors.primary),
                    )
                    RichText(
                        text = inline(b.text, colors.primary),
                        variant = StashTypeVariant.BodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                is PreviewBlock.Code -> StashText(
                    text = b.text,
                    variant = StashTypeVariant.BodyMedium,
                    style = TextStyle(fontFamily = FontFamily.Monospace),
                    color = colors.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceContainerHighest, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .padding(12.dp),
                )
                is PreviewBlock.Para -> RichText(text = inline(b.text, colors.primary), variant = StashTypeVariant.BodyLarge)
            }
        }
    }
}

/** Annotated (inline-styled) text in a Stash type variant; StashText takes plain strings only. */
@Composable
private fun RichText(
    text: AnnotatedString,
    variant: StashTypeVariant,
    modifier: Modifier = Modifier,
    color: Color = StashTheme.colors.onSurface,
) {
    Text(text = text, style = variant.resolve(), color = color, modifier = modifier)
}

private sealed interface PreviewBlock {
    data class Heading(val depth: Int, val text: String) : PreviewBlock
    data class Item(val marker: String, val task: Boolean?, val text: String) : PreviewBlock
    data class Quote(val text: String) : PreviewBlock
    data class Code(val text: String) : PreviewBlock
    data class Para(val text: String) : PreviewBlock
}

private fun previewBlocks(md: String): List<PreviewBlock> {
    val out = ArrayList<PreviewBlock>()
    val para = StringBuilder()
    fun flush() {
        if (para.isNotBlank()) out += PreviewBlock.Para(para.toString().trim())
        para.clear()
    }
    val lines = md.replace("\r\n", "\n").split('\n')
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        if (line.trimStart().startsWith("```")) {
            flush()
            val code = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            out += PreviewBlock.Code(code.toString())
            i++
            continue
        }
        val h = HEADING_RE.find(line)
        val t = TASK_RE.find(line)
        val b = BULLET_RE.find(line)
        val n = NUMBER_RE.find(line)
        val q = QUOTE_RE.find(line)
        when {
            line.isBlank() -> flush()
            h != null -> { flush(); out += PreviewBlock.Heading(h.groupValues[1].length, h.groupValues[2]) }
            t != null -> { flush(); out += PreviewBlock.Item("", t.groupValues[1] != " ", t.groupValues[2]) }
            b != null -> { flush(); out += PreviewBlock.Item("•", null, b.groupValues[1]) }
            n != null -> { flush(); out += PreviewBlock.Item("${n.groupValues[1]}.", null, n.groupValues[2]) }
            q != null -> { flush(); out += PreviewBlock.Quote(q.groupValues[1]) }
            else -> {
                if (para.isNotEmpty()) para.append(' ')
                para.append(line.trim())
            }
        }
        i++
    }
    flush()
    return out
}

private fun inline(text: String, accent: Color): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in INLINE_RE.findAll(text)) {
        append(text.substring(at, m.range.first))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[1]) }
            g[2].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[2]) }
            g[3].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[3]) }
            g[4].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(g[4]) }
            g[5].isNotEmpty() -> withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append(g[5]) }
            else -> withStyle(SpanStyle(color = accent)) { append(g[6]) }
        }
        at = m.range.last + 1
    }
    append(text.substring(at))
}
