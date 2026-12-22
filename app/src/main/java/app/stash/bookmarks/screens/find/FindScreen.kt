package app.stash.bookmarks.screens.find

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.stash.bookmarks.data.model.SearchResults
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.ItemRow
import app.stash.bookmarks.screens.search.HighlightResult
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.EmptyState
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.delay

/** Typing pauses this long (ms) before the query runs, so each keystroke doesn't hit SQLite. */
private const val DEBOUNCE_MS = 120L
private val EMPTY = SearchResults(emptyList(), emptyList())

/**
 * Keyword search (Home pill): instant FTS5 over titles, text, notes, sites and highlights,
 * ranked by bm25. The pill grows into it.
 * Port of `src/app/find.tsx`.
 */
@Composable
fun FindScreen(route: Route.Find, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.CONTAINER, onDismiss = onDismiss, originId = originId) {
        FindBody(route.query.orEmpty())
    }
}

@Composable
private fun FindBody(initial: String) {
    val colors = StashTheme.colors
    val close = LocalTransitionClose.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var text by rememberSaveable { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf(initial.trim()) }

    LaunchedEffect(text) {
        delay(DEBOUNCE_MS)
        query = text.trim()
    }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val result = rememberDbQuery(EMPTY, query) { if (query.isNotEmpty()) search(query) else EMPTY }
    val data = result.data
    val count = data.bookmarks.size + data.highlights.size

    // RN keyboardDismissMode="on-drag".
    val dismissOnDrag = remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) focusManager.clearFocus()
                return Offset.Zero
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.surface)
            .padding(top = statusTop + 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(64.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(colors.surfaceContainerHigh)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StashIconButton(icon = IconName.ArrowBack, accessibilityLabel = "Back", onClick = close, size = 48.dp)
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
                StashIconButton(icon = IconName.Close, accessibilityLabel = "Clear", onClick = { text = "" }, size = 48.dp)
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(dismissOnDrag),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = navBottom + 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                query.isEmpty() -> item(key = "idle", contentType = "empty") {
                    EmptyState(title = "Find it again", body = "Search titles, notes, sites, tags and highlights.")
                }
                !result.loading && count == 0 -> item(key = "none", contentType = "empty") {
                    EmptyState(
                        title = "Nothing found",
                        body = "No matches for \u201C$query\u201D. Try fewer words, or the Search tab for looser matches.",
                    )
                }
                else -> {
                    if (data.bookmarks.isNotEmpty()) {
                        item(key = "items-title", contentType = "section") {
                            Section("Items \u00B7 ${data.bookmarks.size}")
                        }
                    }
                    items(count = data.bookmarks.size, key = { "b:${data.bookmarks[it].id}" }, contentType = { "bookmark" }) { i ->
                        ItemRow(b = data.bookmarks[i])
                    }
                    if (data.highlights.isNotEmpty()) {
                        item(key = "highlights-title", contentType = "section") {
                            Section("Highlights \u00B7 ${data.highlights.size}")
                        }
                    }
                    items(count = data.highlights.size, key = { "h:${data.highlights[it].id}" }, contentType = { "highlight" }) { i ->
                        HighlightResult(h = data.highlights[i])
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    StashText(
        text = title,
        variant = StashTypeVariant.TitleSmallEmphasized,
        color = StashTheme.colors.primary,
        modifier = Modifier
            .padding(top = 12.dp, bottom = 4.dp)
            .padding(horizontal = 8.dp),
    )
}
