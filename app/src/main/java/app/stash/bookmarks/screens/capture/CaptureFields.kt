package app.stash.bookmarks.screens.capture

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.files.FileKinds
import app.stash.bookmarks.data.files.FileLike
import app.stash.bookmarks.data.model.Bookmark
import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.Dir
import app.stash.bookmarks.data.model.FolderModel
import app.stash.bookmarks.data.model.FolderNode
import app.stash.bookmarks.data.model.NewFolderInput
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.capture.CaptureDraft
import app.stash.bookmarks.domain.capture.IncomingFile
import app.stash.bookmarks.domain.capture.QuickAdd
import app.stash.bookmarks.domain.capture.ShareNormalizer
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.domain.suggest.SuggestEngine
import app.stash.bookmarks.domain.suggest.SuggestInput
import app.stash.bookmarks.domain.suggest.TagStat
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.GroupItem
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonGroup
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashChip
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashSwitch
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.StashTextField
import app.stash.bookmarks.ui.kit.TextFieldLook
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* ------------------------------ Shared queries ------------------------------ */

/** Top-level collections, live (port of `useCollections` in `src/features/stash/queries.ts`). */
@Composable
internal fun rememberCollections(): List<FolderNode> =
    rememberDbQuery(emptyList<FolderNode>()) { loadCollections().map { it.node } }.data

private val NO_SUGGESTIONS = Pair(emptyList<TagStat>(), null as String?)

/** Suggested tags and collection (port of `src/features/suggest/useSuggestions.ts`). */
@Composable
private fun rememberSuggestions(title: String?, url: String?, limit: Int = 5): Pair<List<TagStat>, String?> {
    val host = if (!url.isNullOrEmpty()) ShareNormalizer.hostOf(url) else ""
    return rememberDbQuery(NO_SUGGESTIONS, title, url, host, limit) {
        val tags = listTags().map { TagStat(it.id, it.name, it.count) }
        val history = if (host.isNotEmpty()) siteHistory(host) else null
        val input = SuggestInput(title = title, url = url)
        Pair(
            SuggestEngine.suggestTags(input, tags, history?.tagCounts.orEmpty(), emptyList(), limit),
            history?.let { SuggestEngine.suggestFolder(it.folderCounts) },
        )
    }.data
}

/* ---------------------------------- Link ----------------------------------- */

private val HTTP_LINK_RE = Regex("""^https?://\S+\.\S+""", RegexOption.IGNORE_CASE)

/** The item this link was already saved as (looked up as you type, debounced). */
@Composable
private fun rememberAlreadySaved(link: String): Bookmark? {
    val repo = LocalStash.current.repo
    var dup by remember { mutableStateOf<Bookmark?>(null) }
    LaunchedEffect(link) {
        delay(300)
        dup = if (!HTTP_LINK_RE.containsMatchIn(link)) null else repo.findDuplicate(link)
    }
    return dup
}

/**
 * The link is the main thing: one card with the site tile, the link itself in large type
 * (wrapping, so the whole address shows) and a Paste button; the title is the secondary line
 * underneath, marked with a ↳ arrow. Port of `LinkFields` in `src/app/capture.tsx`.
 */
@Composable
internal fun LinkFields(form: CaptureFormState, onOpenDuplicate: (String) -> Unit) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val context = LocalContext.current
    val link = ShareNormalizer.extractUrl(form.url) ?: form.url.trim()
    val dup = rememberAlreadySaved(link)
    val host = if (link.isNotEmpty()) ShareNormalizer.hostOf(link) else ""
    val tone = remember(link, dark) {
        CollectionTonesEngine.collectionTones(StashModel.hostSeed(link.ifEmpty { "link" }), dark)
    }
    val urlInteraction = remember { MutableInteractionSource() }
    val titleInteraction = remember { MutableInteractionSource() }
    val urlFocused by urlInteraction.collectIsFocusedAsState()
    val titleFocused by titleInteraction.collectIsFocusedAsState()
    val titleFocus = remember { FocusRequester() }
    val glyph = remember(link, host) {
        if (host.isEmpty()) {
            ""
        } else {
            StashModel.glyphFor(
                Bookmark(id = "", type = BookmarkType.LINK, title = host, url = link, createdAt = 0L, updatedAt = 0L),
            )
        }
    }

    Column(
        modifier = Modifier.padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(colors.surfaceContainerHigh)
                .border(2.dp, if (urlFocused) colors.primary else Color.Transparent, RoundedCornerShape(28.dp)),
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (host.isNotEmpty()) tone.container else colors.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    if (host.isNotEmpty()) {
                        StashText(text = glyph, variant = StashTypeVariant.TitleLargeEmphasized, color = tone.onContainer)
                    } else {
                        Ico(IconName.Link, size = 24.dp, tint = colors.onPrimaryContainer)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    StashText(
                        text = host.ifEmpty { "Link" },
                        variant = StashTypeVariant.LabelMedium,
                        color = if (urlFocused) colors.primary else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    StashInput(
                        value = form.url,
                        onValueChange = { form.url = it },
                        textStyle = StashTypeVariant.TitleMedium.resolve().copy(
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(onNext = { titleFocus.requestFocus() }),
                        interactionSource = urlInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 96.dp)
                            .padding(vertical = 2.dp)
                            .semantics { contentDescription = "Link" },
                        decorationBox = { inner ->
                            Box {
                                if (form.url.isEmpty()) {
                                    StashText(
                                        text = "Paste or type a link",
                                        variant = StashTypeVariant.TitleMedium,
                                        color = colors.onSurfaceVariant,
                                        style = TextStyle(fontWeight = FontWeight.SemiBold),
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
                if (form.url.isNotEmpty()) {
                    StashIconButton(
                        icon = IconName.Close,
                        accessibilityLabel = "Clear link",
                        size = 44.dp,
                        onClick = { form.url = "" },
                    )
                } else {
                    StashButton(
                        onClick = {
                            val t = readClipboardText(context).trim()
                            if (t.isNotEmpty()) form.url = ShareNormalizer.extractUrl(t) ?: t
                        },
                        label = "Paste",
                        icon = IconName.ContentPaste,
                        variant = StashButtonVariant.FILLED,
                        size = ButtonSizeName.S,
                        height = 44.dp,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .padding(start = 72.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.outlineVariant),
            )
            Row(
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .padding(start = 26.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Ico(
                    IconName.SubdirectoryArrowRight,
                    size = 20.dp,
                    tint = if (titleFocused) colors.primary else colors.onSurfaceVariant,
                )
                StashInput(
                    value = form.title,
                    onValueChange = { form.title = it },
                    singleLine = true,
                    textStyle = StashTypeVariant.BodyLarge.resolve().copy(color = colors.onSurface),
                    interactionSource = titleInteraction,
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(titleFocus)
                        .padding(vertical = 14.dp)
                        .semantics { contentDescription = "Title, optional" },
                    decorationBox = { inner ->
                        Box {
                            if (form.title.isEmpty()) {
                                StashText(
                                    text = if (host.isNotEmpty()) "Title (optional, else $host)" else "Title (optional)",
                                    variant = StashTypeVariant.BodyLarge,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
        }
        AnimatedVisibility(visible = dup != null, enter = LayoutMotion.enterFade, exit = LayoutMotion.exitFade) {
            val d = dup ?: return@AnimatedVisibility
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.tertiaryContainer)
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Ico(IconName.Info, size = 20.dp, tint = colors.onTertiaryContainer)
                StashText(
                    text = "You saved this ${Formatters.savedOn(d.createdAt)}.",
                    variant = StashTypeVariant.BodyMedium,
                    color = colors.onTertiaryContainer,
                    modifier = Modifier.weight(1f),
                )
                StashButton(
                    onClick = { onOpenDuplicate(d.id) },
                    label = "Open",
                    variant = StashButtonVariant.TEXT,
                    size = ButtonSizeName.S,
                )
            }
        }
    }
}

/* ---------------------------------- Quote ---------------------------------- */

/** Quote text on a tertiary card, then who said it. Port of `QuoteFields` in `src/app/capture.tsx`. */
@Composable
internal fun QuoteFields(form: CaptureFormState) {
    val colors = StashTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        modifier = Modifier.padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.tertiaryContainer)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
        ) {
            Ico(IconName.FormatQuote, size = 24.dp, tint = colors.onTertiaryContainer)
            StashInput(
                value = form.quoteText,
                onValueChange = { form.quoteText = it },
                textStyle = StashTypeVariant.TitleLarge.resolve().copy(color = colors.onTertiaryContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .heightIn(min = 96.dp, max = 200.dp)
                    .focusRequester(focus)
                    .semantics { contentDescription = "Quote" },
                decorationBox = { inner ->
                    Box {
                        if (form.quoteText.isEmpty()) {
                            StashText(
                                text = "Type or paste the quote",
                                variant = StashTypeVariant.TitleLarge,
                                color = colors.onTertiaryContainer.copy(alpha = 0.6f),
                            )
                        }
                        inner()
                    }
                },
            )
        }
        StashTextField(
            value = form.quoteSource,
            onValueChange = { form.quoteSource = it },
            icon = IconName.Person,
            placeholder = "Who said it, or a link (optional)",
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.semantics { contentDescription = "Quote source" },
        )
    }
}

/* ---------------------------------- Note ----------------------------------- */

/**
 * Title, then the note text as a card showing the rendered Markdown. Tapping the card opens the
 * full-screen writer; "Back to note" returns here. Port of `NoteFields` in `src/app/capture.tsx`.
 */
@Composable
internal fun NoteFields(form: CaptureFormState) {
    val colors = StashTheme.colors
    var writing by remember { mutableStateOf(false) }
    val has = form.noteBody.isNotBlank()
    Column(
        modifier = Modifier.padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StashTextField(
            value = form.noteTitle,
            onValueChange = { form.noteTitle = it },
            look = TextFieldLook.FILLED,
            textVariant = StashTypeVariant.TitleLargeEmphasized,
            placeholder = "Title",
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { writing = true }),
            modifier = Modifier.semantics { contentDescription = "Note title" },
        )
        PressableSurface(
            corner = 24.dp,
            pressedCorner = 18.dp,
            onPress = { writing = true },
            accessibilityLabel = if (has) "Edit note text" else "Write the note",
            containerColor = colors.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 200.dp, max = 360.dp),
        ) {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Ico(IconName.Markdown, size = 18.dp, tint = colors.primary)
                    StashText(
                        text = "Note text",
                        variant = StashTypeVariant.LabelLargeEmphasized,
                        color = colors.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.secondaryContainer)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Ico(IconName.Edit, size = 16.dp, tint = colors.onSecondaryContainer)
                        StashText(
                            text = if (has) "Edit" else "Write",
                            variant = StashTypeVariant.LabelLarge,
                            color = colors.onSecondaryContainer,
                            style = TextStyle(fontWeight = FontWeight.Bold),
                        )
                    }
                }
                if (has) {
                    CaptureMarkdownPreview(markdown = form.noteBody, modifier = Modifier.padding(top = 8.dp))
                } else {
                    StashText(
                        text = "Tap to write. Opens full screen, with Markdown tools above the keyboard.",
                        variant = StashTypeVariant.BodyLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
    }
    if (writing) {
        CaptureMarkdownWriter(
            initial = form.noteBody,
            heading = form.noteTitle.trim().ifEmpty { null },
            backLabel = "Back to note",
            onChange = { form.noteBody = it },
            onBack = { md ->
                form.noteBody = md
                writing = false
            },
        )
    }
}

/* ---------------------------------- Files ---------------------------------- */

private val EXT_RE = Regex("""\.[a-z0-9]+$""", RegexOption.IGNORE_CASE)

/** Kinds Stash shows itself; anything else is kept and opened in another app. */
private fun opensInStash(f: IncomingFile, type: BookmarkType): Boolean =
    type == BookmarkType.PDF || type == BookmarkType.IMAGE ||
        FileKinds.textFileKind(FileLike(mimeType = f.mimeType, fileName = f.fileName ?: f.path)) != null

/** Dashed drop zone, the picked files, and the "new folder" toggle. Port of `FileFields`. */
@Composable
internal fun FileFields(form: CaptureFormState) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val lock = LocalStash.current.app.lockManager
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        lock.endPicker()
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val picked = uris.map { uri ->
            val a = QuickAdd.inspectPickedUri(context, uri)
            val name = a.fileName ?: uri.lastPathSegment ?: "File"
            val file = IncomingFile(path = a.uri, mimeType = a.mimeType, fileName = name, size = a.size)
            CaptureDraft.BookmarkDraft(
                type = ShareNormalizer.typeForFile(file),
                title = name.replace(EXT_RE, ""),
                file = file,
            )
        }
        form.files = form.files + picked
    }
    val outline = colors.outline
    Column(
        modifier = Modifier.padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PressableSurface(
            corner = 24.dp,
            onPress = {
                lock.beginPicker()
                try {
                    pick.launch(arrayOf("*/*"))
                } catch (_: Exception) {
                    lock.endPicker()
                }
            },
            accessibilityLabel = "Choose files",
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 132.dp)
                .drawBehind {
                    val stroke = 2.dp.toPx()
                    drawRoundRect(
                        color = outline,
                        topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
                        size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(24.dp.toPx()),
                        style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                    )
                },
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(IconName.UploadFile, size = 24.dp, tint = colors.onSecondaryContainer)
                }
                StashText(
                    text = if (form.files.isNotEmpty()) "Add more files" else "Choose files",
                    variant = StashTypeVariant.LabelLargeEmphasized,
                )
                StashText(
                    text = "Any type. PDFs, images and text open in Stash; the rest opens in the right app.",
                    variant = StashTypeVariant.LabelMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        AnimatedVisibility(visible = form.files.size > 1, enter = LayoutMotion.enterRise(), exit = LayoutMotion.exitFade) {
            GroupToggle(form)
        }
        form.files.forEachIndexed { i, f ->
            val file = f.file ?: return@forEachIndexed
            // Keyed by the file, not its title: typing a title must not swap the row (and its focus).
            androidx.compose.runtime.key("${file.path}-$i") {
                FileRow(
                    draft = f,
                    file = file,
                    title = form.fileTitles[file.path].orEmpty(),
                    onTitle = { form.fileTitles[file.path] = it.take(120) },
                    onRemove = {
                        form.files = form.files.filterIndexed { j, _ -> j != i }
                        if (form.files.none { it.file?.path == file.path }) form.fileTitles.remove(file.path)
                    },
                )
            }
        }
    }
}

@Composable
private fun FileRow(
    draft: CaptureDraft.BookmarkDraft,
    file: IncomingFile,
    title: String,
    onTitle: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = StashTheme.colors
    val glyph = when (draft.type) {
        BookmarkType.PDF -> "PDF"
        BookmarkType.IMAGE -> "IMG"
        else -> FileKinds.fileGlyph(FileLike(fileName = file.fileName, mimeType = file.mimeType))
    }
    val meta = listOfNotNull(
        FileKinds.formatBytes(file.size),
        if (opensInStash(file, draft.type)) "Opens in Stash" else "Opens in another app",
    ).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainerHighest)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.tertiaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            StashText(
                text = glyph,
                variant = StashTypeVariant.LabelMedium,
                color = colors.onTertiaryContainer,
                style = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 11.sp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            // Optional title: the file's own name shows until one is typed, and is used if none is.
            StashInput(
                value = title,
                onValueChange = onTitle,
                singleLine = true,
                textStyle = StashTypeVariant.LabelLargeEmphasized.resolve().copy(color = colors.onSurface),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Title for ${draft.title} (optional)" },
                decorationBox = { inner ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (title.isEmpty()) {
                                StashText(
                                    text = draft.title,
                                    variant = StashTypeVariant.LabelLargeEmphasized,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                        if (title.isEmpty()) Ico(IconName.Edit, size = 16.dp, tint = colors.onSurfaceVariant)
                    }
                },
            )
            StashText(
                text = if (title.isBlank()) meta else "${draft.title} · $meta",
                variant = StashTypeVariant.BodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StashIconButton(
            icon = IconName.Close,
            accessibilityLabel = "Remove ${draft.title}",
            size = 40.dp,
            onClick = onRemove,
        )
    }
}

/** Several files picked: a switch to put them all in one new folder, with its name. */
@Composable
private fun GroupToggle(form: CaptureFormState) {
    val colors = StashTheme.colors
    val inside = rememberDbQuery<Dir?>(null, form.dirId) { form.dirId?.let { getDir(it) } }.data
    val names = fileNames(form.files)
    val suggested = remember(names) { FolderModel.batchFolderName(names) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Ico(IconName.CreateNewFolder, size = 22.dp, tint = colors.onSurfaceVariant)
            Column(modifier = Modifier.weight(1f)) {
                StashText(
                    text = "Put all ${form.files.size} in a new folder",
                    variant = StashTypeVariant.LabelLargeEmphasized,
                )
                StashText(
                    text = when {
                        !form.groupFiles -> "Saved as separate items"
                        inside != null -> "Inside ${inside.name}"
                        else -> "Shows up on Home"
                    },
                    variant = StashTypeVariant.BodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StashSwitch(
                checked = form.groupFiles,
                onCheckedChange = { form.groupFiles = it },
                accessibilityLabel = "Put the files in a new folder",
            )
        }
        AnimatedVisibility(visible = form.groupFiles, enter = LayoutMotion.enterFade, exit = LayoutMotion.exitFade) {
            StashInput(
                value = form.groupName,
                onValueChange = { form.groupName = it.take(60) },
                singleLine = true,
                textStyle = StashTypeVariant.BodyLarge.resolve().copy(color = colors.onSurface),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainerHighest)
                    .padding(horizontal = 14.dp)
                    .semantics { contentDescription = "New folder name" },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (form.groupName.isEmpty()) {
                            StashText(
                                text = suggested,
                                variant = StashTypeVariant.BodyLarge,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        inner()
                    }
                },
            )
        }
    }
}

/* ------------------------------- Tags / folder ------------------------------ */

/** Suggested tags as chips, plus "Tag" to open the full picker. Port of `TagRow`. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagRow(form: CaptureFormState, onAddTags: () -> Unit) {
    val colors = StashTheme.colors
    val link = ShareNormalizer.extractUrl(form.url).orEmpty()
    val hl = form.highlightDraft
    val (suggested, suggestedFolder) = rememberSuggestions(
        title = form.title.ifEmpty { null } ?: hl?.text,
        url = link.ifEmpty { null } ?: hl?.sourceUrl,
    )
    val shown = remember(suggested, form.tagIds) {
        LinkedHashSet<String>().apply {
            suggested.forEach { add(it.id) }
            addAll(form.tagIds)
        }.toList()
    }
    // Selected tags can come from the full picker (or be created there), so resolve labels
    // against every tag. Live, so new tags show at once.
    val allTags = rememberDbQuery(emptyList<TagStat>()) { listTags().map { TagStat(it.id, it.name, it.count) } }.data
    val names = remember(allTags, suggested) {
        HashMap<String, String>().apply { (allTags + suggested).forEach { put(it.id, it.name) } }
    }
    // Only adopt the suggested collection once, when nothing was chosen.
    LaunchedEffect(suggestedFolder) {
        if (form.folderId == null && suggestedFolder != null) form.folderId = suggestedFolder
    }
    Column {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Ico(IconName.AutoAwesome, size = 16.dp, tint = colors.primary)
            StashText(
                text = if (shown.isNotEmpty()) "Suggested tags" else "Tags",
                variant = StashTypeVariant.TitleSmallEmphasized,
                color = colors.primary,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (id in shown) {
                val on = id in form.tagIds
                androidx.compose.runtime.key(id) {
                    StashChip(
                        label = "#${names[id].orEmpty()}",
                        selected = on,
                        onClick = {
                            form.tagIds = if (on) form.tagIds - id else form.tagIds + id
                        },
                    )
                }
            }
            StashChip(
                label = "Tag",
                icon = IconName.Add,
                onClick = onAddTags,
                accessibilityLabel = "Add tags",
            )
        }
    }
}

private const val INBOX = "inbox"

/** Inbox + the two most relevant collections as a connected group; "More" opens the full list. */
@Composable
internal fun CollectionRow(folderId: String?, setFolderId: (String?) -> Unit, onMore: () -> Unit) {
    val colors = StashTheme.colors
    val collections = rememberCollections()
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val items = remember(collections, folderId) {
        val recent = collections.sortedByDescending { it.folder.updatedAt }
        val chosen = collections.firstOrNull { it.id == folderId }
        val top = (listOfNotNull(chosen) + recent.filter { it.id != folderId }).take(2)
        listOf(GroupItem(INBOX, "Inbox")) + top.map { GroupItem(it.id, it.name) }
    }
    // Naming a new collection right here, without leaving the sheet.
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val create: () -> Unit = {
        val n = name.trim()
        if (n.isNotEmpty()) {
            scope.launch {
                val id = repo.createFolder(NewFolderInput(name = n))
                setFolderId(id)
                name = ""
                naming = false
            }
        }
    }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StashText(text = "Collection", variant = StashTypeVariant.TitleSmallEmphasized, color = colors.primary)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // A real button (tonal, with +), so it doesn't read as a second heading.
                StashButton(
                    onClick = { naming = !naming },
                    label = if (naming) "Cancel" else "New",
                    icon = if (naming) null else IconName.Add,
                    variant = if (naming) StashButtonVariant.TEXT else StashButtonVariant.TONAL,
                    size = ButtonSizeName.XS,
                )
                if (collections.size > 2 && !naming) {
                    StashButton(
                        onClick = onMore,
                        label = "More",
                        variant = StashButtonVariant.TEXT,
                        size = ButtonSizeName.XS,
                    )
                }
            }
        }
        AnimatedVisibility(visible = naming, enter = LayoutMotion.enterFade, exit = LayoutMotion.exitFade) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Row(
                modifier = Modifier.padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StashTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "Collection name",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { create() }),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .focusRequester(focus)
                        .semantics { contentDescription = "New collection name" },
                )
                StashButton(onClick = create, label = "Create", size = ButtonSizeName.S)
            }
        }
        StashButtonGroup(
            items = items,
            value = folderId ?: INBOX,
            onChange = { k -> setFolderId(if (k == INBOX) null else k) },
            accessibilityLabel = "Collection",
            height = 44.dp,
            selectedContainerColor = colors.primaryContainer,
            selectedContentColor = colors.onPrimaryContainer,
        )
    }
}
