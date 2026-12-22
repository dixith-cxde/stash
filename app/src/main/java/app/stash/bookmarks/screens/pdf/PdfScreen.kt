package app.stash.bookmarks.screens.pdf

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.data.model.NewHighlightInput
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.copyToClipboard
import app.stash.bookmarks.screens.components.openFileExternally
import app.stash.bookmarks.screens.components.shareFile
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashSheet
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.WavyProgressBar
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.shapes.StashLoadingIndicator
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Writes that must outlive the screen (the page, saved once more on close). */
private val pdfWrites = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private fun squash(x: String) = x.replace(Regex("""\s+"""), "")

/**
 * In-app PDF reader (port of `src/app/pdf/[id].tsx`): pdf.js in a WebView (bundled, offline;
 * `assets/pdf/viewer.html`). Pages are drawn as vectors, so text stays sharp at any zoom. Pinch to
 * zoom, scroll freely, and select text to Copy, Share or Highlight (saved as a highlight with its
 * page). Opens where you left off and remembers the page. Tap to show or hide the chrome;
 * scrolling down hides it.
 */
@Composable
fun PdfScreen(route: Route.Pdf, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(
        kind = TransitionKind.AXIS_Y,
        onDismiss = onDismiss,
        originId = originId,
        background = StashTheme.colors.surfaceContainerLowest,
    ) {
        PdfBody(route)
    }
}

@Composable
private fun PdfBody(route: Route.Pdf) {
    val result = rememberDbQuery<BookmarkWithTags?>(null, route.id) { getBookmark(route.id) }
    val b = result.data
    val colors = StashTheme.colors
    when {
        b == null -> Box(
            Modifier
                .fillMaxSize()
                .background(colors.surfaceContainerLowest),
        ) {
            if (!result.loading) Problem(text = "This PDF is gone.")
        }
        b.filePath == null -> Problem(text = "This item has no file.")
        // Keyed by id: a different PDF is a new reader.
        else -> androidx.compose.runtime.key(b.id) {
            Reader(b = b, source = b.filePath!!, startPage = route.page)
        }
    }
}

/** Where the viewer starts and what it shows, read once (the row changes as we save). */
private data class Initial(val lastPage: Int?, val pageCount: Int?, val readAt: Long?)

/** `startPage` (1-based) opens at that page instead of where you left off (a highlight's page). */
@Composable
private fun Reader(b: BookmarkWithTags, source: String, startPage: Int?) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val repo = LocalStash.current.repo
    val close = LocalTransitionClose.current
    val springs = rememberStashSprings()
    val haptics = rememberStashHaptics()
    val scope = rememberCoroutineScope()

    var pageCount by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var current by remember { mutableIntStateOf(maxOf((startPage ?: b.lastPage ?: 1) - 1, 0)) }
    var menu by remember { mutableStateOf(false) }
    var goTo by remember { mutableStateOf(false) }
    /** A tapped highlight, waiting for Remove. */
    var tapped by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var hidden by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<PdfWebView?>(null) }

    val initial = remember { Initial(startPage ?: b.lastPage, b.pageCount, b.readAt) }
    val saved = rememberDbQuery(emptyList<HighlightWithTags>(), b.id) { queryHighlights(bookmarkId = b.id) }

    val topInset = WindowInsets.statusBars.getTop(density)
    val bottomInset = WindowInsets.navigationBars.getBottom(density)
    val topDp = with(density) { topInset.toDp() }
    val bottomDp = with(density) { bottomInset.toDp() }
    val bg = colors.surfaceContainerLowest

    // The boot config, built once the highlights are in.
    var boot by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(saved.loading) {
        if (boot != null || saved.loading) return@LaunchedEffect
        val hl = JSONArray()
        saved.data.filter { it.page != null }.forEach { h ->
            hl.put(JSONObject().put("page", h.page).put("text", h.text))
        }
        val argb = bg.toArgb()
        val config = JSONObject()
            .put("src", PDF_DOC_URL)
            .put("page", initial.lastPage ?: 1)
            .put("bg", String.format("#%06X", argb and 0xFFFFFF))
            .put("top", topDp.value + 72)
            .put("bottom", bottomDp.value + 120)
            .put("highlights", hl)
        boot = "window.STASH = $config;"
    }

    // Remember the page (debounced, and once more on close).
    val currentNow by rememberUpdatedState(current)
    LaunchedEffect(current, pageCount) {
        if (pageCount == null) return@LaunchedEffect
        delay(600)
        repo.updateBookmark(b.id, BookmarkPatch(lastPage = Patch.Set(current + 1)))
    }
    DisposableEffect(b.id) {
        onDispose {
            val page = currentNow + 1
            pdfWrites.launch { repo.updateBookmark(b.id, BookmarkPatch(lastPage = Patch.Set(page))) }
        }
    }

    // Chrome: fades on defaultEffects, slides on defaultSpatial.
    val fade by animateFloatAsState(if (hidden) 0f else 1f, springs.defaultEffects, label = "chromeFade")
    val slide by animateFloatAsState(if (hidden) 1f else 0f, springs.defaultSpatial, label = "chromeSlide")

    val onMessage: (String) -> Unit = handler@{ raw ->
        val m = runCatching { JSONObject(raw) }.getOrNull() ?: return@handler
        when (m.optString("type")) {
            "open" -> {
                val n = m.optInt("pageCount")
                pageCount = n
                var patch = BookmarkPatch()
                if (initial.pageCount != n) patch = patch.copy(pageCount = Patch.Set(n))
                if (initial.readAt == null) patch = patch.copy(readAt = Patch.Set(System.currentTimeMillis()))
                if (patch != BookmarkPatch()) scope.launch { repo.updateBookmark(b.id, patch) }
            }
            "page" -> current = m.optInt("page")
            "tap" -> hidden = !hidden
            "scrollDown" -> hidden = true
            "highlight" -> {
                val page = m.optInt("page")
                val text = m.optString("text")
                scope.launch {
                    // Second safety check against the database (the page may hold stale state).
                    val want = squash(text)
                    val existing = repo.queryHighlights(bookmarkId = b.id)
                    if (existing.any { h -> h.page == page && (squash(h.text).contains(want) || want.contains(squash(h.text))) }) {
                        showSnackbar("Already highlighted")
                        return@launch
                    }
                    repo.createHighlight(
                        NewHighlightInput(text = text, bookmarkId = b.id, page = page, sourceTitle = b.title, sourceApp = "Stash"),
                    )
                    haptics.save()
                    showSnackbar("Highlight saved")
                }
            }
            "hldup" -> showSnackbar("Already highlighted")
            "hltap" -> tapped = m.optInt("page") to m.optString("text")
            "error" -> error = "Couldn’t open this PDF."
        }
    }
    val onMessageNow by rememberUpdatedState(onMessage)

    val onMenu: (PdfMenuKey, String) -> Unit = { key, text ->
        when (key) {
            PdfMenuKey.HIGHLIGHT -> Unit // the page already ran window.stashHighlight()
            PdfMenuKey.COPY -> if (text.isNotEmpty()) {
                copyToClipboard(context, text)
                showSnackbar("Copied")
            }
            PdfMenuKey.SHARE -> if (text.isNotEmpty()) shareText(context, text)
        }
    }
    val onMenuNow by rememberUpdatedState(onMenu)

    val jump: (Int) -> Unit = { page ->
        val n = pageCount
        if (n != null) {
            val index = page.coerceIn(0, n - 1)
            web?.inject("window.stashGoTo && window.stashGoTo($index); true;")
            current = index
        }
    }
    val mime = b.mimeType ?: "application/pdf"
    val openElsewhere = { openFileExternally(context, source, mime, b.title) }

    val removeHighlight: (Pair<Int, String>) -> Unit = { (page, text) ->
        scope.launch {
            val all = repo.queryHighlights(bookmarkId = b.id)
            all.filter { it.page == page && squash(it.text) == squash(text) }.forEach { repo.deleteHighlight(it.id) }
            web?.inject("window.stashUnhighlight && window.stashUnhighlight($page, ${JSONObject.quote(text)}); true;")
            haptics.remove()
            showSnackbar("Highlight removed")
        }
    }

    val err = error
    if (err != null) {
        Problem(text = err, onOpen = openElsewhere, onBack = close)
        return
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(bg),
    ) {
        val bootScript = boot
        if (bootScript != null) {
            AndroidView(
                factory = { ctx ->
                    PdfWebView(ctx, source, bootScript, bg.toArgb()).also { v ->
                        v.onMessage = { onMessageNow(it) }
                        v.onMenu = { k, t -> onMenuNow(k, t) }
                        web = v
                    }
                },
                onRelease = { v ->
                    v.stopLoading()
                    v.destroy()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (pageCount == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StashLoadingIndicator(size = 48.dp)
                StashText(text = "Opening…", variant = StashTypeVariant.BodyMedium, color = colors.onSurfaceVariant)
            }
        }

        // Top bar: hidden chrome takes no touches.
        if (fade > 0.01f || !hidden) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = fade
                        translationY = -24.dp.toPx() * slide
                    }
                    .background(bg.copy(alpha = 0.92f))
                    .padding(start = 12.dp, end = 12.dp, top = topDp + 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BackPill(label = "Back", onClick = { if (!hidden) close() })
                StashText(
                    text = b.title,
                    variant = StashTypeVariant.TitleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StashIconButton(
                    icon = IconName.MoreVert,
                    accessibilityLabel = "PDF options",
                    variant = StashIconButtonVariant.TONAL,
                    enabled = !hidden,
                    onClick = { menu = true },
                )
            }
        }

        val n = pageCount
        if (n != null && (fade > 0.01f || !hidden)) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomDp + 20.dp)
                    .graphicsLayer {
                        alpha = fade
                        translationY = 24.dp.toPx() * slide
                    },
            ) {
                PressableSurface(
                    corner = 28.dp,
                    pressedCorner = 16.dp,
                    kind = PressMorphKind.BUTTON,
                    enabled = !hidden,
                    onPress = { goTo = true },
                    accessibilityLabel = "Page ${current + 1} of $n. Go to page",
                    containerColor = colors.surfaceContainerHigh,
                    elevation = 6.dp,
                    modifier = Modifier.height(56.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        StashText(text = "Page ${current + 1} of $n", variant = StashTypeVariant.LabelLargeEmphasized)
                        WavyProgressBar(
                            value = (current + 1).toFloat() / n,
                            wavy = true,
                            modifier = Modifier.width(96.dp),
                        )
                    }
                }
            }
        }
    }

    if (menu) {
        val actions = buildList {
            if (pageCount != null) add(SheetAction("Go to page…", IconName.SwapVert) { goTo = true })
            if (pageCount != null && current > 0) add(SheetAction("Back to the first page", IconName.ArrowBackIosNew) { jump(0) })
            add(SheetAction("Open in another app", IconName.OpenInNew) { openElsewhere() })
            add(SheetAction("Share", IconName.Share) { shareFile(context, source, mime, b.title) })
        }
        ActionSheet(actions = actions, onDismiss = { menu = false }, title = b.title)
    }

    tapped?.let { t ->
        ActionSheet(
            title = "Highlight on page ${t.first}",
            onDismiss = { tapped = null },
            actions = listOf(SheetAction("Remove highlight", IconName.Delete, destructive = true) { removeHighlight(t) }),
        )
    }

    val count = pageCount
    if (goTo && count != null) {
        GoToSheet(pageCount = count, current = current, onGo = { jump(it - 1) }, onDismiss = { goTo = false })
    }
}

@Composable
private fun GoToSheet(pageCount: Int, current: Int, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    val colors = StashTheme.colors
    var value by remember { mutableStateOf("") }
    val n = value.toIntOrNull()
    val valid = n != null && n in 1..pageCount
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    StashSheet(onDismiss = onDismiss, accessibilityLabel = "Go to page") { close ->
        val go = {
            if (valid && n != null) {
                onGo(n)
                close()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            StashText(
                text = "Go to page",
                variant = StashTypeVariant.HeadlineSmallEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.surfaceContainerHighest)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StashInput(
                    value = value,
                    onValueChange = { t -> value = t.filter { it.isDigit() }.take(5) },
                    singleLine = true,
                    textStyle = StashTypeVariant.BodyLarge.resolve().copy(color = colors.onSurface),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go() }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus)
                        .semantics { contentDescription = "Page number, 1 to $pageCount" },
                    decorationBox = { inner ->
                        Box {
                            if (value.isEmpty()) {
                                StashText(
                                    text = "${current + 1}  (1–$pageCount)",
                                    variant = StashTypeVariant.BodyLarge,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            inner()
                        }
                    },
                )
            }
            StashButton(
                onClick = { go() },
                label = "Go",
                icon = IconName.ArrowForward,
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Problem(text: String, onOpen: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    val colors = StashTheme.colors
    val density = LocalDensity.current
    val top = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(start = 12.dp, end = 12.dp, top = top + 8.dp),
    ) {
        if (onBack != null) BackPill(label = "Back", onClick = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            StashText(text = text, variant = StashTypeVariant.TitleMediumEmphasized, textAlign = TextAlign.Center)
            if (onOpen != null) {
                StashButton(
                    onClick = onOpen,
                    label = "Open in another app",
                    icon = IconName.OpenInNew,
                    variant = StashButtonVariant.TONAL,
                )
            }
        }
    }
}
