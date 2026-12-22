package app.stash.bookmarks.screens.markdown

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.domain.feeds.resolveUrl
import app.stash.bookmarks.domain.notes.ColumnOptions
import app.stash.bookmarks.domain.notes.NoteTable
import app.stash.bookmarks.domain.reader.readerImageUrl
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.article.ReaderImage
import app.stash.bookmarks.ui.kit.CheckboxRow
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.RemoteImage
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.WavyProgressBar
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashMonoFontFamily
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.delay

/**
 * Renders Markdown with Stash components (design: Note artboard). Port of
 * `src/features/notes/MarkdownView.tsx`: headings (with a checklist progress bar when a task list
 * follows), quote cards, checklists, code blocks with Copy, GFM tables, raw HTML text, inline
 * bold / italic / strike / code / links and `[[saved item]]` links.
 *
 * @param markdown the Markdown source.
 * @param onToggleTask toggles the n-th task (document order); omit for read-only boxes.
 * @param resolveLink resolves a `[[wiki link]]` title to a bookmark id; a resolved link opens
 *   the item page on tap.
 * @param onOpenLink makes web `[links](url)` tappable (articles open them in the browser).
 * @param reading long-form reading: larger justified text, figures with captions (feed articles).
 * @param compact small text and tight spacing, for comments under an article.
 * @param baseUrl page URL that relative links and images resolve against (reading / compact).
 */
@Composable
fun MarkdownView(
    markdown: String,
    modifier: Modifier = Modifier,
    onToggleTask: ((index: Int) -> Unit)? = null,
    resolveLink: ((title: String) -> String?)? = null,
    onOpenLink: ((url: String) -> Unit)? = null,
    reading: Boolean = false,
    compact: Boolean = false,
    baseUrl: String? = null,
) {
    val nav = LocalNavigator.current
    val figures = reading || compact
    val items = remember(markdown, figures) { layoutBlocks(MdParser.parse(markdown), figures) }
    val ctx = remember(reading, compact, baseUrl, onOpenLink, resolveLink, onToggleTask, nav) {
        MdCtx(
            reading = reading,
            compact = compact,
            baseUrl = baseUrl,
            onOpenLink = onOpenLink,
            resolveLink = resolveLink,
            onToggleTask = onToggleTask,
            openItem = { id -> nav.push(Route.Item(id)) },
        )
    }
    val body = @Composable {
        Column(modifier.then(if (compact) Modifier.pullTop(8.dp) else Modifier)) {
            items.forEachIndexed { i, it ->
                if (figures) ReaderBlock(it, ctx) else NoteBlock(it, ctx, first = i == 0)
            }
        }
    }
    if (figures) SelectionContainer { body() } else body()
}

/* ------------------------------------------------------------------------------------------ */

@Stable
private class MdCtx(
    val reading: Boolean,
    val compact: Boolean,
    val baseUrl: String?,
    val onOpenLink: ((String) -> Unit)?,
    val resolveLink: ((String) -> String?)?,
    val onToggleTask: ((Int) -> Unit)?,
    val openItem: (String) -> Unit,
)

/** One rendered block: the token, the next block, and a figure caption it absorbed. */
private class Item(val t: MdBlock, val next: MdBlock?, val caption: String?)

private fun isImageOnly(inline: List<MdInline>): Boolean =
    inline.any { it is MdImage } &&
        inline.all { it is MdImage || it == MdBr || (it is MdText && it.text.isBlank()) }

/** A paragraph that is only an italic run: a figure caption (the extractor writes figcaptions so). */
private fun isCaption(t: MdBlock?): Boolean =
    t is MdParagraph && t.inline.size == 1 && t.inline[0] is MdEm

/**
 * Pairs each block with the next one and, for articles, folds figure captions into the image
 * before them. Note tasks get their document-order index (preorder through nested lists).
 */
private fun layoutBlocks(blocks: List<MdBlock>, figures: Boolean): List<Item> {
    val items = blocks.mapIndexed { i, t -> Item(t, blocks.getOrNull(i + 1), null) }
    if (!figures) {
        var n = 0
        fun count(list: MdList) {
            for (it in list.items) {
                if (it.task) it.taskIndex = n++
                it.blocks.filterIsInstance<MdList>().forEach { nested -> count(nested) }
            }
        }
        blocks.filterIsInstance<MdList>().forEach { count(it) }
        return items
    }
    val out = ArrayList<Item>(items.size)
    var i = 0
    while (i < items.size) {
        val it = items[i]
        val inline = (it.t as? MdParagraph)?.inline.orEmpty()
        val nextItem = items.getOrNull(i + 1)
        if (inline.isNotEmpty() && isImageOnly(inline) && nextItem != null && isCaption(nextItem.t)) {
            val cap = plainOf((nextItem.t as MdParagraph).inline).trim()
            out.add(Item(it.t, nextItem.next, cap))
            i += 2
        } else {
            out.add(it)
            i++
        }
    }
    return out
}

/** Draws the layout [d] higher and reports [d] less height (a negative top margin). */
private fun Modifier.pullTop(d: Dp): Modifier = layout { m, c ->
    val p = m.measure(c)
    val cut = d.roundToPx()
    layout(p.width, (p.height - cut).coerceAtLeast(0)) { p.place(0, -cut) }
}

/** Reports [d] less height than measured (a negative bottom margin). */
private fun Modifier.pullBottom(d: Dp): Modifier = layout { m, c ->
    val p = m.measure(c)
    layout(p.width, (p.height - d.roundToPx()).coerceAtLeast(0)) { p.place(0, 0) }
}

/* ------------------------------------------------------------------------------------------ */
/* Text                                                                                       */

private val WEB_RE = Regex("^https?://", RegexOption.IGNORE_CASE)
private val WIKI_SPLIT_RE = Regex("""\[\[([^\]]+)]]""")
private val BR_HTML_RE = Regex("""^<br\s*/?>$""", RegexOption.IGNORE_CASE)

/** Inline tokens as styled text with tappable links (port of `Inline` and `WikiText`). */
private fun AnnotatedString.Builder.appendInline(tokens: List<MdInline>, ctx: MdCtx, colors: ColorScheme) {
    for (t in tokens) {
        when (t) {
            is MdStrong -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(t.children, ctx, colors) }
            is MdEm -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(t.children, ctx, colors) }
            is MdDel -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendInline(t.children, ctx, colors) }
            // A tonal chip behind the run (thin spaces pad it).
            is MdCodeSpan -> withStyle(
                SpanStyle(
                    fontFamily = StashMonoFontFamily,
                    fontSize = if (ctx.reading) 15.sp else 14.sp,
                    color = colors.onSecondaryContainer,
                    background = colors.secondaryContainer,
                ),
            ) { append("\u2009${t.text}\u2009") }
            is MdInlineHtml -> if (BR_HTML_RE.matches(t.html.trim())) append('\n')
            is MdLink -> {
                val href = if (ctx.baseUrl != null) resolveUrl(t.href, ctx.baseUrl) ?: t.href else t.href
                val web = WEB_RE.containsMatchIn(href)
                val style = SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
                val open = ctx.onOpenLink
                val content: AnnotatedString.Builder.() -> Unit = {
                    withStyle(style) {
                        if (t.children.isNotEmpty()) appendInline(t.children, ctx, colors) else append(t.text)
                    }
                }
                if (web && open != null) {
                    withLink(LinkAnnotation.Clickable(tag = href, linkInteractionListener = LinkInteractionListener { open(href) })) {
                        content()
                    }
                } else {
                    content()
                }
            }
            is MdImage -> Unit
            MdBr -> append('\n')
            is MdText -> appendWiki(t.text, ctx, colors)
        }
    }
}

/** Plain text with `[[Saved item]]` links made tappable. */
private fun AnnotatedString.Builder.appendWiki(text: String, ctx: MdCtx, colors: ColorScheme) {
    if (!text.contains("[[")) {
        append(text)
        return
    }
    var last = 0
    for (m in WIKI_SPLIT_RE.findAll(text)) {
        append(text, last, m.range.first)
        val title = m.groupValues[1]
        val id = ctx.resolveLink?.invoke(title.trim())
        val style = SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)
        if (id != null) {
            withLink(LinkAnnotation.Clickable(tag = "item:$id", linkInteractionListener = LinkInteractionListener { ctx.openItem(id) })) {
                withStyle(style) { append(title) }
            }
        } else {
            withStyle(style) { append(title) }
        }
        last = m.range.last + 1
    }
    append(text, last, text.length)
}

/** Lines of inline tokens joined with line breaks (list items with several paragraphs). */
private fun inlineText(lines: List<List<MdInline>>, ctx: MdCtx, colors: ColorScheme): AnnotatedString =
    buildAnnotatedString {
        lines.forEachIndexed { k, tokens ->
            if (k > 0) append('\n')
            appendInline(tokens, ctx, colors)
        }
    }

@Composable
private fun rememberInline(tokens: List<MdInline>, ctx: MdCtx): AnnotatedString {
    val colors = StashTheme.colors
    return remember(tokens, ctx, colors) { buildAnnotatedString { appendInline(tokens, ctx, colors) } }
}

/** Material 3 text for styled runs, in the Stash type scale (StashText takes plain strings). */
@Composable
private fun RichText(
    text: AnnotatedString,
    variant: StashTypeVariant,
    modifier: Modifier = Modifier,
    color: Color = StashTheme.colors.onSurface,
    style: TextStyle = TextStyle.Default,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = LocalTextStyle.current.merge(variant.resolve().merge(style)),
    )
}

/** Justified long-form paragraphs: high-quality line breaks and hyphenation keep lines even. */
private val JUSTIFIED = TextStyle(textAlign = TextAlign.Justify, lineBreak = LineBreak.Paragraph, hyphens = Hyphens.Auto)

private val BOLD = TextStyle(fontWeight = FontWeight.Bold)

/* ------------------------------------------------------------------------------------------ */
/* Notes                                                                                      */

/** The top margin a note block gets (none for the note's first block). */
private fun noteTopMargin(t: MdBlock): Dp = when (t) {
    is MdHeading -> if (t.depth == 1) 28.dp else 24.dp
    is MdList -> 14.dp
    is MdQuote -> if (isShortQuote(t, nested = false, compact = false)) 8.dp else 12.dp
    is MdTable -> 12.dp
    MdHr -> 24.dp
    else -> 16.dp
}

private fun isShortQuote(q: MdQuote, nested: Boolean, compact: Boolean): Boolean =
    !nested && !compact && q.blocks.size == 1 && q.blocks[0] is MdParagraph && q.text.length <= 240

@Composable
private fun NoteBlock(it: Item, ctx: MdCtx, first: Boolean) {
    val colors = StashTheme.colors
    val top = if (first) 0.dp else noteTopMargin(it.t)
    when (val t = it.t) {
        is MdHeading -> NoteHeading(t, it.next, ctx, top)
        is MdParagraph -> {
            val images = t.inline.filterIsInstance<MdImage>()
            val onlyImages = t.inline.all { x -> x is MdImage || x == MdBr || (x is MdText && x.text.isBlank()) }
            if (images.isNotEmpty() && onlyImages) {
                // A paragraph that is only images (articles) renders them as blocks.
                images.forEachIndexed { i, img -> MdImageBlock(img.href, img.alt, if (i == 0) top else 16.dp) }
            } else {
                Paragraph(t.inline, ctx, top)
            }
        }
        is MdQuote -> QuoteBlock(t, ctx, nested = false, top = top)
        is MdTable -> TableBlock(t, ctx, top)
        is MdHtml -> HtmlBlock(t.html, ctx, top)
        is MdList -> NoteList(t, ctx, level = 0, top = top)
        is MdCode -> CodeBlock(t.text, t.lang, Modifier.padding(top = top))
        MdHr -> Box(
            Modifier
                .padding(top = top, bottom = 8.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.outlineVariant),
        )
    }
}

@Composable
private fun NoteHeading(h: MdHeading, next: MdBlock?, ctx: MdCtx, top: Dp) {
    val colors = StashTheme.colors
    val tasks = (next as? MdList)?.items?.filter { it.task }.orEmpty()
    val done = tasks.count { it.checked }
    val text = rememberInline(h.inline, ctx)
    Column(
        Modifier
            .padding(top = top)
            .then(if (tasks.isEmpty()) Modifier.pullBottom(6.dp) else Modifier),
    ) {
        Row(Modifier.fillMaxWidth()) {
            RichText(
                text = text,
                variant = when (h.depth) {
                    1 -> StashTypeVariant.HeadlineSmallEmphasized
                    2 -> StashTypeVariant.TitleLargeEmphasized
                    else -> StashTypeVariant.TitleMediumEmphasized
                },
                modifier = Modifier
                    .weight(1f)
                    .alignByBaseline()
                    .semantics { heading() },
            )
            if (tasks.isNotEmpty()) {
                StashText(
                    text = "$done of ${tasks.size} done",
                    variant = StashTypeVariant.LabelLarge,
                    color = colors.onSurfaceVariant,
                    style = BOLD,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        if (tasks.isNotEmpty()) {
            WavyProgressBar(
                value = done.toFloat() / tasks.size,
                height = 6.dp,
                trackColor = colors.surfaceContainerHighest,
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 12.dp)
                    .fillMaxWidth(),
            )
        }
    }
}

/** An image block that keeps its own aspect ratio once loaded (notes). */
@Composable
private fun MdImageBlock(src: String, alt: String, top: Dp) {
    val colors = StashTheme.colors
    var ratio by remember(src) { mutableFloatStateOf(16f / 9f) }
    Box(
        Modifier
            .padding(top = top)
            .fillMaxWidth()
            .aspectRatio(ratio.coerceIn(0.5f, 3f))
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainerHigh),
    ) {
        RemoteImage(
            source = src,
            contentDescription = alt.ifEmpty { null },
            modifier = Modifier.fillMaxSize(),
            onLoaded = { w, h -> if (w > 0 && h > 0) ratio = w.toFloat() / h },
        )
    }
}

/** Inline content of a list item (its text, not nested lists), paragraphs on their own lines. */
private fun itemInline(it: MdListItem): List<List<MdInline>> = it.blocks.mapNotNull { b ->
    when (b) {
        is MdList -> null
        is MdParagraph -> b.inline
        is MdHeading -> b.inline
        is MdCode -> listOf(MdText(b.text))
        is MdQuote -> listOf(MdText(b.text))
        is MdHtml -> listOf(MdInlineHtml(b.html))
        is MdTable, MdHr -> emptyList()
    }
}

private val TASK_PREFIX_RE = Regex("""^\[[ xX]]\s*""")

/**
 * Note lists: bullets, numbers and checklists (tasks toggle in document order), formatting
 * inside items, and nested lists indented under their item.
 */
@Composable
private fun NoteList(list: MdList, ctx: MdCtx, level: Int, top: Dp) {
    val colors = StashTheme.colors
    Column(
        Modifier.padding(top = top, start = if (level > 0) 20.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        list.items.forEachIndexed { i, it ->
            val nested = it.blocks.filterIsInstance<MdList>()
            val lines = itemInline(it)
            val content = remember(it, ctx, colors) { inlineText(lines, ctx, colors) }
            Column {
                if (it.task) {
                    val index = it.taskIndex
                    val label = remember(it) {
                        plainOf(lines.flatten()).replace(TASK_PREFIX_RE, "").replace(WIKI_SPLIT_RE) { m -> m.groupValues[1] }
                    }
                    CheckboxRow(
                        checked = it.checked,
                        onCheckedChange = { ctx.onToggleTask?.invoke(index) },
                        label = label,
                    ) {
                        RichText(
                            text = content,
                            variant = StashTypeVariant.BodyLarge,
                            color = if (it.checked) colors.onSurfaceVariant else colors.onSurface,
                            style = if (it.checked) TextStyle(textDecoration = TextDecoration.LineThrough) else TextStyle.Default,
                        )
                    }
                } else {
                    Row(Modifier.padding(start = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StashText(
                            text = if (list.ordered) "${list.start + i}." else if (level % 2 == 1) "◦" else "•",
                            variant = StashTypeVariant.BodyLarge,
                            color = colors.primary,
                            style = BOLD,
                            modifier = Modifier.widthIn(min = if (list.ordered) 22.dp else 10.dp),
                        )
                        RichText(text = content, variant = StashTypeVariant.BodyLarge, modifier = Modifier.weight(1f))
                    }
                }
                nested.forEach { n -> NoteList(n, ctx, level = level + 1, top = 6.dp) }
            }
        }
    }
}

/* ------------------------------------------------------------------------------------------ */
/* Articles and comments                                                                      */

/** Article and comment blocks: justified reading text, figures with captions, compact comments. */
@Composable
private fun ReaderBlock(it: Item, ctx: MdCtx) {
    val colors = StashTheme.colors
    val compact = ctx.compact
    when (val t = it.t) {
        is MdHeading -> {
            val text = rememberInline(t.inline, ctx)
            if (compact) {
                RichText(text, StashTypeVariant.BodyMedium, Modifier.padding(top = 8.dp), style = BOLD)
            } else {
                RichText(
                    text = text,
                    variant = if (t.depth <= 2) StashTypeVariant.TitleLargeEmphasized else StashTypeVariant.TitleMediumEmphasized,
                    modifier = Modifier
                        .padding(top = if (t.depth <= 2) 32.dp else 26.dp, bottom = 2.dp)
                        .semantics { heading() },
                )
            }
        }
        is MdParagraph -> {
            val images = remember(t, ctx.baseUrl) {
                t.inline.filterIsInstance<MdImage>().mapNotNull { img ->
                    readerImageUrl(img.href, ctx.baseUrl)?.let { uri ->
                        Triple(uri, img.alt.trim().ifEmpty { null }, img.title?.trim()?.ifEmpty { null })
                    }
                }
            }
            if (!isImageOnly(t.inline)) {
                Paragraph(t.inline, ctx, if (compact) 8.dp else if (ctx.reading) 18.dp else 16.dp)
            }
            images.forEachIndexed { i, (uri, alt, title) ->
                ReaderImage(
                    uri = uri,
                    alt = alt,
                    caption = if (i == images.lastIndex) it.caption ?: title ?: alt else title ?: alt,
                    corner = if (compact) 16.dp else 24.dp,
                    top = if (compact) 10.dp else 20.dp,
                )
            }
        }
        is MdQuote -> QuoteBlock(
            t,
            ctx,
            nested = false,
            top = if (isShortQuote(t, false, compact)) 20.dp else if (compact) 8.dp else if (ctx.reading) 20.dp else 12.dp,
        )
        is MdTable -> TableBlock(t, ctx, if (compact) 8.dp else if (ctx.reading) 20.dp else 12.dp)
        is MdHtml -> HtmlBlock(t.html, ctx, if (compact) 8.dp else if (ctx.reading) 18.dp else 16.dp)
        is MdList -> ReaderList(t, ctx, level = 0)
        is MdCode -> CodeBlock(t.text, t.lang, Modifier.padding(top = if (compact) 8.dp else 16.dp))
        MdHr -> Box(
            Modifier
                .padding(vertical = if (compact) 12.dp else 28.dp, horizontal = if (compact) 0.dp else 48.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.outlineVariant),
        )
    }
}

/** Bulleted / numbered list for articles, left-aligned, with nested lists indented. */
@Composable
private fun ReaderList(list: MdList, ctx: MdCtx, level: Int) {
    val colors = StashTheme.colors
    val compact = ctx.compact
    val textStyle = if (compact) TextStyle.Default else TextStyle(fontSize = 17.sp, lineHeight = 27.sp)
    val variant = if (compact) StashTypeVariant.BodyMedium else StashTypeVariant.BodyLarge
    Column(
        Modifier.padding(
            top = if (level > 0) 6.dp else if (compact) 8.dp else 18.dp,
            start = if (level > 0) 18.dp else 2.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
    ) {
        list.items.forEachIndexed { i, it ->
            val nested = it.blocks.filterIsInstance<MdList>()
            val content = remember(it, ctx, colors) { inlineText(itemInline(it), ctx, colors) }
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StashText(
                        text = when {
                            it.task -> if (it.checked) "☑" else "☐"
                            list.ordered -> "${list.start + i}."
                            else -> "•"
                        },
                        variant = variant,
                        color = colors.primary,
                        style = textStyle.merge(BOLD),
                        modifier = Modifier.widthIn(min = if (list.ordered) 22.dp else 10.dp),
                    )
                    RichText(content, variant, Modifier.weight(1f), style = textStyle)
                }
                nested.forEach { n -> ReaderList(n, ctx, level + 1) }
            }
        }
    }
}

@Composable
private fun Paragraph(tokens: List<MdInline>, ctx: MdCtx, top: Dp) {
    val text = rememberInline(tokens, ctx)
    when {
        ctx.compact -> RichText(text, StashTypeVariant.BodyMedium, Modifier.padding(top = top), style = TextStyle(lineHeight = 21.sp))
        ctx.reading -> RichText(
            text,
            StashTypeVariant.BodyLarge,
            Modifier.padding(top = top),
            style = JUSTIFIED.merge(TextStyle(fontSize = 17.sp, lineHeight = 28.sp)),
        )
        else -> RichText(text, StashTypeVariant.BodyLarge, Modifier.padding(top = top))
    }
}

/* ------------------------------------------------------------------------------------------ */
/* Code, HTML, quotes, tables                                                                 */

@Composable
private fun CodeBlock(code: String, lang: String?, modifier: Modifier = Modifier) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }
    Column(
        modifier
            .padding(top = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainer),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StashText(
                text = lang?.ifEmpty { null } ?: "code",
                color = colors.onSurfaceVariant,
                style = TextStyle(fontFamily = StashMonoFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
            )
            PressableSurface(
                kind = PressMorphKind.BUTTON,
                corner = 18.dp,
                containerColor = colors.surfaceContainerHighest,
                accessibilityLabel = "Copy code",
                onPress = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("code", code))
                    copied = true
                },
                modifier = Modifier.height(36.dp),
            ) {
                Row(
                    Modifier
                        .height(36.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Ico(if (copied) IconName.Check else IconName.ContentCopy, size = 16.dp, tint = colors.onSecondaryContainer)
                    StashText(
                        text = if (copied) "Copied" else "Copy",
                        variant = StashTypeVariant.LabelLarge,
                        color = colors.onSecondaryContainer,
                        style = BOLD,
                    )
                }
            }
        }
        // Code keeps its lines: long ones scroll sideways instead of wrapping.
        Box(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 10.dp),
        ) {
            StashText(
                text = code,
                color = colors.onSurface,
                softWrap = false,
                style = TextStyle(fontFamily = StashMonoFontFamily, fontSize = 13.5.sp, lineHeight = 21.sp),
            )
        }
    }
}

private val HTML_BR_RE = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val HTML_COMMENT_RE = Regex("""<!--[\s\S]*?-->""")
private val HTML_BLOCK_RE = Regex("""</?(p|div|li|tr|h[1-6])\b[^>]*>""", RegexOption.IGNORE_CASE)
private val HTML_TAG_RE = Regex("""<[^>]+>""")
private val HSPACE_RE = Regex("""[ \t]+""")
private val MULTI_NL_RE = Regex("""\n{2,}""")

/** Raw HTML the parser passed through: its text only (tags dropped, <br> kept as breaks). */
private fun htmlText(html: String): String =
    html.replace(HTML_BR_RE, "\n")
        .replace(HTML_COMMENT_RE, "")
        .replace(HTML_BLOCK_RE, "\n")
        .replace(HTML_TAG_RE, "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(HSPACE_RE, " ")
        .replace(MULTI_NL_RE, "\n")
        .trim()

@Composable
private fun HtmlBlock(html: String, ctx: MdCtx, top: Dp) {
    val text = remember(html) { htmlText(html) }
    if (text.isEmpty()) return
    StashText(
        text = text,
        variant = if (ctx.compact) StashTypeVariant.BodyMedium else StashTypeVariant.BodyLarge,
        modifier = Modifier.padding(top = top),
    )
}

/**
 * Block quotes. A short single-paragraph quote is a pull-quote card; longer quoted passages sit
 * beside an accent bar and keep their own paragraphs, lists, code and nested quotes.
 */
@Composable
private fun QuoteBlock(q: MdQuote, ctx: MdCtx, nested: Boolean, top: Dp) {
    val colors = StashTheme.colors
    val compact = ctx.compact
    if (isShortQuote(q, nested, compact)) {
        val text = rememberInline((q.blocks[0] as MdParagraph).inline, ctx)
        Column(
            Modifier
                .padding(top = top)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.tertiaryContainer)
                .padding(vertical = 16.dp, horizontal = 18.dp),
        ) {
            Ico(IconName.FormatQuote, size = 24.dp, tint = colors.onTertiaryContainer)
            RichText(
                text = text,
                variant = StashTypeVariant.Quote,
                color = colors.onTertiaryContainer,
                modifier = Modifier.padding(top = 4.dp),
                style = if (ctx.reading) TextStyle(fontSize = 18.sp, lineHeight = 27.sp) else TextStyle.Default,
            )
        }
        return
    }
    val bar = if (compact) colors.outline else colors.tertiary
    val barWidth = if (compact) 3.dp else 4.dp
    val gap = if (compact) 10.dp else 14.dp
    // The accent bar is drawn (no intrinsic measuring: quotes can hold tables).
    Column(
        Modifier
            .padding(top = top)
            .fillMaxWidth()
            .drawBehind {
                val w = barWidth.toPx()
                drawRoundRect(color = bar, size = Size(w, size.height), cornerRadius = CornerRadius(2.dp.toPx()))
            }
            .padding(start = barWidth + gap, top = 2.dp, bottom = 2.dp),
    ) {
        QuoteBody(q.blocks, ctx)
    }
}

@Composable
private fun QuoteBody(blocks: List<MdBlock>, ctx: MdCtx) {
    val colors = StashTheme.colors
    val textStyle = when {
        ctx.compact -> TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
        ctx.reading -> TextStyle(fontSize = 17.sp, lineHeight = 28.sp)
        else -> TextStyle(fontSize = 16.sp, lineHeight = 25.sp)
    }
    blocks.forEachIndexed { i, b ->
        val gap = if (i > 0) (if (ctx.compact) 6.dp else 12.dp) else 0.dp
        when (b) {
            is MdParagraph -> RichText(
                text = rememberInline(b.inline, ctx),
                variant = StashTypeVariant.BodyLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = gap),
                style = textStyle.merge(TextStyle(fontStyle = FontStyle.Italic)),
            )
            is MdHeading -> RichText(
                text = rememberInline(b.inline, ctx),
                variant = StashTypeVariant.TitleMediumEmphasized,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = gap),
            )
            is MdList -> ReaderList(b, ctx, level = 1)
            is MdCode -> CodeBlock(b.text, b.lang, Modifier.padding(top = if (gap > 0.dp) gap else 4.dp))
            is MdQuote -> QuoteBlock(b, ctx, nested = true, top = 10.dp)
            is MdTable -> TableBlock(b, ctx, if (ctx.compact) 8.dp else if (ctx.reading) 20.dp else 12.dp)
            is MdHtml -> HtmlBlock(b.html, ctx, if (ctx.compact) 8.dp else if (ctx.reading) 18.dp else 16.dp)
            MdHr -> Unit
        }
    }
}

/** A GFM table: tonal header row, divided rows, column alignment, sideways scroll when wide. */
@Composable
private fun TableBlock(t: MdTable, ctx: MdCtx, top: Dp) {
    if (t.rows.isEmpty()) return
    val colors = StashTheme.colors
    val compact = ctx.compact
    val base = remember(t, compact) {
        NoteTable.tableColumnWidths(
            (listOf(t.header) + t.rows).map { r -> r.map { c -> plainOf(c.inline).ifEmpty { c.text } } },
            if (compact) ColumnOptions(charWidth = 7.6, max = 200) else ColumnOptions(),
        )
    }
    BoxWithConstraints(
        Modifier
            .padding(top = top)
            .fillMaxWidth(),
    ) {
        val available = maxWidth.value.toInt()
        val widths = remember(base, available) { NoteTable.fitColumns(base, maxOf(0, available - 2)) }
        val total = widths.sum()
        val shape = RoundedCornerShape(16.dp)
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Column(
                Modifier
                    .width((total + 2).dp)
                    .clip(shape)
                    .border(1.dp, colors.outlineVariant, shape),
            ) {
                TableRow(t.header, widths, t.align, ctx, header = true, bg = colors.surfaceContainerHigh)
                t.rows.forEachIndexed { i, r ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(colors.outlineVariant),
                    )
                    TableRow(r, widths, t.align, ctx, header = false, bg = if (i % 2 == 1) colors.surfaceContainerLow else colors.surface)
                }
            }
        }
    }
}

@Composable
private fun TableRow(
    cells: List<MdCell>,
    widths: List<Int>,
    align: List<TextAlign?>,
    ctx: MdCtx,
    header: Boolean,
    bg: Color,
) {
    Row(
        Modifier
            .background(bg)
            .height(IntrinsicSize.Min),
    ) {
        cells.forEachIndexed { k, c ->
            Box(
                Modifier
                    .width((widths.getOrNull(k) ?: 64).dp)
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp, vertical = if (ctx.compact) 6.dp else 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                RichText(
                    text = rememberInline(c.inline, ctx),
                    variant = when {
                        header -> StashTypeVariant.LabelLargeEmphasized
                        ctx.compact -> StashTypeVariant.BodySmall
                        else -> StashTypeVariant.BodyMedium
                    },
                    modifier = Modifier.fillMaxWidth(),
                    style = TextStyle(
                        textAlign = align.getOrNull(k) ?: TextAlign.Start,
                        fontWeight = if (header) FontWeight.ExtraBold else null,
                    ),
                )
            }
        }
    }
}
