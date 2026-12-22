package app.stash.bookmarks.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.SmartHit
import app.stash.bookmarks.data.model.SmartResults
import app.stash.bookmarks.data.model.SmartScope
import app.stash.bookmarks.nav.Tab
import app.stash.bookmarks.screens.components.ItemRow
import app.stash.bookmarks.screens.select.rememberTabFocused
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.EmptyState
import app.stash.bookmarks.ui.kit.GroupItem
import app.stash.bookmarks.ui.kit.ListPosition
import app.stash.bookmarks.ui.kit.SegmentedListGroup
import app.stash.bookmarks.ui.kit.SegmentedListItemRow
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonGroup
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.StatusScrim
import app.stash.bookmarks.ui.kit.listCorners
import app.stash.bookmarks.ui.kit.listPosition
import app.stash.bookmarks.ui.motion.rememberChromeNestedScroll
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.delay

/** Typing pauses this long (ms) before the query runs. */
private const val DEBOUNCE_MS = 150L
private val EMPTY = SmartResults(emptyList(), null)

/** RN `LIST_GAP`. */
private val LIST_GAP = 2.dp

private val SCOPES = listOf(
    GroupItem(SmartScope.ALL, "All"),
    GroupItem(SmartScope.LINKS, "Links"),
    GroupItem(SmartScope.PDFS, "PDFs"),
    GroupItem(SmartScope.NOTES, "Notes"),
    GroupItem(SmartScope.HIGHLIGHTS, "Highlights"),
)

/**
 * Smart local search (Search tab): FTS5 plus stems, prefixes, synonyms and typo correction,
 * re-ranked by tags, collections and sites. No model and no network.
 * Port of `src/app/(tabs)/search.tsx`.
 */
@Composable
fun SearchTab() {
    val colors = StashTheme.colors
    val listState = rememberLazyListState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scrollPx = { if (listState.firstVisibleItemIndex > 0) 10_000f else listState.firstVisibleItemScrollOffset.toFloat() }
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        SearchContent(
            focused = rememberTabFocused(Tab.SEARCH),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = statusTop + 8.dp, bottom = StashLayout.navBarClearance + navBottom),
            listState = listState,
            nestedScrollConnection = rememberChromeNestedScroll(),
        )
        StatusScrim(scrollOffsetPx = scrollPx)
    }
}

/**
 * The smart search body: the search field, scope buttons, result count, "Showing results for…"
 * correction, the ranked results (items and highlights, each with why it matched), recent
 * searches when idle and the empty states. Draws no background and no status scrim, so it can
 * sit in the Search tab or in a pushed search page.
 *
 * @param focused false while the host is hidden (another tab, a page pushed over it); the
 *   current query is kept in recent searches when this turns false or the content leaves, if it
 *   found something (so half-typed queries never land there).
 * @param contentPadding padding of the scrolling list (status bar on top, nav bar clearance below).
 * @param listState the list's state, for a host-drawn [StatusScrim].
 * @param nestedScrollConnection optional host connection (e.g. the nav bar hide-on-scroll).
 * @param initialQuery text the field starts with (runs at once).
 * @param autoFocus focus the field (opens the keyboard) when shown.
 * @param leading replaces the search glyph at the start of the field (e.g. a Back button).
 */
@Composable
fun SearchContent(
    focused: Boolean,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    nestedScrollConnection: NestedScrollConnection? = null,
    initialQuery: String = "",
    autoFocus: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = StashTheme.colors
    val history = LocalStash.current.app.searchHistoryStore
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    var text by rememberSaveable { mutableStateOf(initialQuery) }
    var query by rememberSaveable { mutableStateOf(initialQuery.trim()) }
    var scope by rememberSaveable { mutableStateOf(SmartScope.ALL) }
    /** Search exactly what was typed (the "search for … instead" link); reset on a new query. */
    var exact by rememberSaveable { mutableStateOf(false) }
    val recent by history.recent.collectAsState()

    LaunchedEffect(text) {
        delay(DEBOUNCE_MS)
        query = text.trim()
        exact = false
    }

    val result = rememberDbQuery(EMPTY, query, scope, exact) {
        if (query.isNotEmpty()) smartSearch(query, scope, correct = !exact) else EMPTY
    }
    val data = result.data
    val loading = result.loading

    // A search that found something is kept in history when the user leaves (usually by
    // opening a result), so half-typed queries never land there.
    val latestQuery by rememberUpdatedState(query)
    val latestFound by rememberUpdatedState(data.hits.size)
    val keep = {
        if (latestQuery.isNotEmpty() && latestFound > 0) history.remember(latestQuery)
    }
    LaunchedEffect(focused) {
        if (!focused) keep()
    }
    DisposableEffect(Unit) {
        onDispose { keep() }
    }

    LaunchedEffect(autoFocus) {
        if (autoFocus) runCatching { focusRequester.requestFocus() }
    }

    val run: (String) -> Unit = { q ->
        text = q
        query = q
        exact = false
        history.remember(q)
        focusManager.clearFocus()
    }

    // RN keyboardDismissMode="on-drag".
    val dismissOnDrag = remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) focusManager.clearFocus()
                return Offset.Zero
            }
        }
    }

    val hits = if (query.isNotEmpty()) data.hits else emptyList()
    val count = data.hits.size
    var listModifier = modifier.nestedScroll(dismissOnDrag)
    if (nestedScrollConnection != null) listModifier = listModifier.nestedScroll(nestedScrollConnection)

    LazyColumn(
        state = listState,
        modifier = listModifier,
        contentPadding = contentPadding,
    ) {
        item(key = "field", contentType = "field") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = StashLayout.gutter)
                    .padding(top = 16.dp)
                    .height(64.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(colors.surfaceContainerHigh)
                    .padding(start = if (leading != null) 4.dp else 22.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (leading != null) leading() else Ico(IconName.Search, size = 24.dp, tint = colors.onSurfaceVariant)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    StashInput(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .semantics { contentDescription = "Search your stash" },
                        textStyle = StashTypeVariant.BodyLarge.resolve().merge(TextStyle(color = colors.onSurface)),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { text.trim().takeIf { it.isNotEmpty() }?.let(run) }),
                        cursorBrush = SolidColor(colors.primary),
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (text.isEmpty()) {
                                    StashText(
                                        text = "Search names or #tags",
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
                if (text.isNotEmpty()) {
                    StashIconButton(
                        icon = IconName.Close,
                        accessibilityLabel = "Clear search",
                        onClick = { text = "" },
                        size = 48.dp,
                    )
                }
            }
        }
        item(key = "scopes", contentType = "scopes") {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = StashLayout.gutter)
                    .padding(top = 16.dp, bottom = 8.dp),
            ) {
                StashButtonGroup(
                    items = SCOPES,
                    value = scope,
                    onChange = { scope = it },
                    accessibilityLabel = "Search in",
                )
            }
        }
        if (query.isNotEmpty() && !loading && count > 0) {
            item(key = "count", contentType = "count") {
                StashText(
                    text = "${if (count == 100) "100+" else count.toString()} result${if (count == 1) "" else "s"}",
                    variant = StashTypeVariant.LabelLarge,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = StashLayout.textInset, vertical = 4.dp),
                )
            }
        }
        val corrected = data.corrected
        if (query.isNotEmpty() && corrected != null) {
            item(key = "corrected", contentType = "corrected") {
                Column(Modifier.padding(start = StashLayout.textInset, end = StashLayout.textInset, top = 4.dp)) {
                    Text(
                        text = buildAnnotatedString {
                            append("Showing results for ")
                            withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) { append(corrected) }
                        },
                        style = StashTypeVariant.BodyMedium.resolve(),
                        color = colors.onSurfaceVariant,
                    )
                    StashButton(
                        onClick = { exact = true },
                        label = "Search for \u201C$query\u201D instead",
                        variant = StashButtonVariant.TEXT,
                        size = ButtonSizeName.XS,
                        modifier = Modifier.offset(x = (-12).dp),
                    )
                }
            }
        }
        when {
            query.isEmpty() -> item(key = "idle", contentType = "idle") {
                Column(Modifier.padding(start = StashLayout.gutter, end = StashLayout.gutter, top = 8.dp)) {
                    if (recent.isNotEmpty()) {
                        StashText(
                            text = "Recent",
                            variant = StashTypeVariant.TitleSmallEmphasized,
                            color = colors.primary,
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .padding(horizontal = 8.dp),
                        )
                        SegmentedListGroup(count = recent.size) {
                            recent.forEachIndexed { i, r ->
                                androidx.compose.runtime.key(r) {
                                    SegmentedListItemRow(
                                        title = r,
                                        index = i,
                                        count = recent.size,
                                        accessibilityLabel = "Search for $r",
                                        leading = { Ico(IconName.History, size = 22.dp, tint = colors.onSurfaceVariant) },
                                        trailing = {
                                            StashIconButton(
                                                icon = IconName.Close,
                                                accessibilityLabel = "Remove $r from recent searches",
                                                onClick = { history.forget(r) },
                                                size = 40.dp,
                                            )
                                        },
                                        onClick = { run(r) },
                                    )
                                }
                            }
                        }
                    } else {
                        EmptyState(
                            title = "Search smarter",
                            body = "Type a name, or #tag to find things you tagged. Close spellings work too.",
                        )
                    }
                }
            }
            hits.isEmpty() -> if (!loading) {
                item(key = "empty", contentType = "empty") {
                    val all = scope == SmartScope.ALL
                    EmptyState(
                        title = "Nothing found",
                        body = "No matches for \u201C$query\u201D${if (all) "" else " here"}. Try another word${if (all) "" else ", or search All"}.",
                    )
                }
            }
            else -> items(
                count = hits.size,
                key = { hits[it].key },
                contentType = { if (hits[it] is SmartHit.BookmarkHit) "bookmark" else "highlight" },
            ) { i ->
                ResultRow(hit = hits[i], position = listPosition(i, hits.size))
            }
        }
    }
}

@Composable
private fun ResultRow(hit: SmartHit, position: ListPosition) {
    val colors = StashTheme.colors
    val why = hit.why
    val spaced = !why.isNullOrEmpty() && position != ListPosition.LAST && position != ListPosition.SINGLE
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = StashLayout.gutter)
            .padding(bottom = if (spaced) 6.dp else LIST_GAP),
    ) {
        when (hit) {
            is SmartHit.BookmarkHit -> ItemRow(b = hit.bookmark, corners = listCorners(position))
            is SmartHit.HighlightHit -> HighlightResult(h = hit.highlight)
        }
        if (!why.isNullOrEmpty()) {
            StashText(
                text = why,
                variant = StashTypeVariant.LabelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp),
            )
        }
    }
}
