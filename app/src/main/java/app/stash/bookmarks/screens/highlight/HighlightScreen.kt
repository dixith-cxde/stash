package app.stash.bookmarks.screens.highlight

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.HighlightWithTags
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.copyToClipboard
import app.stash.bookmarks.screens.components.openWebLink
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.HeroIconButton
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TagPill
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

private val WEB_URL_RE = Regex("^https?://", RegexOption.IGNORE_CASE)

/**
 * A standalone highlight (shared in from another app): the quote, where it came from, its note
 * and tags, with Copy / Share docked at the bottom.
 * Port of `src/app/highlight/[id].tsx`.
 */
@Composable
fun HighlightScreen(route: Route.Highlight, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.CONTAINER, onDismiss = onDismiss, originId = originId) {
        HighlightBody(route.id)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HighlightBody(id: String) {
    val colors = StashTheme.colors
    val context = LocalContext.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val close = LocalTransitionClose.current
    val h = rememberDbQuery<HighlightWithTags?>(null, id) { getHighlight(id) }.data
    var menu by remember { mutableStateOf(false) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    if (h == null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.surface),
        )
        return
    }
    val source = h.sourceTitle?.takeIf { it.isNotEmpty() }
        ?: h.bookmarkTitle?.takeIf { it.isNotEmpty() }
        ?: h.sourceApp?.takeIf { it.isNotEmpty() }
    val shareBody = if (source != null) "\u201C${h.text}\u201D\n\u2014 $source" else "\u201C${h.text}\u201D"

    val remove: () -> Unit = {
        scope.launch {
            repo.deleteHighlight(h.id)
            haptics.remove()
            showSnackbar("Highlight deleted")
            close()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = statusTop + 12.dp, bottom = 120.dp + navBottom),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BackPill(label = "Back", onClick = close)
                HeroIconButton(icon = IconName.MoreVert, label = "More", onClick = { menu = true })
            }

            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp)) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(colors.tertiaryContainer)
                        .padding(24.dp),
                ) {
                    Ico(IconName.FormatQuote, size = 36.dp, tint = colors.onTertiaryContainer)
                    SelectionContainer {
                        StashText(
                            text = h.text,
                            variant = StashTypeVariant.Quote,
                            color = colors.onTertiaryContainer,
                            style = TextStyle(fontSize = 24.sp, lineHeight = 32.sp),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    StashText(
                        text = listOfNotNull(
                            source,
                            h.page?.takeIf { it != 0 }?.let { "p. $it" },
                            "Saved ${Formatters.relativeTime(h.createdAt)}",
                        ).joinToString(" \u00B7 "),
                        variant = StashTypeVariant.LabelLarge,
                        color = colors.onTertiaryContainer,
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .alpha(0.8f),
                    )
                }

                val note = h.note
                if (!note.isNullOrEmpty()) {
                    SectionTitle("Your note")
                    SelectionContainer {
                        StashText(text = note, variant = StashTypeVariant.BodyLarge)
                    }
                }

                if (h.tags.isNotEmpty()) {
                    SectionTitle("Tags")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        h.tags.forEach { t ->
                            androidx.compose.runtime.key(t.id) { TagPill(label = t.name) }
                        }
                    }
                }

                val sourceUrl = h.sourceUrl
                // Only web links: the URL came from another app's share and could be any scheme.
                if (sourceUrl != null && WEB_URL_RE.containsMatchIn(sourceUrl)) {
                    Box(Modifier.padding(top = 24.dp)) {
                        StashButton(
                            onClick = { openWebLink(context, sourceUrl) },
                            label = "Open source",
                            icon = IconName.OpenInNew,
                            variant = StashButtonVariant.TONAL,
                        )
                    }
                }
            }
        }

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = navBottom + 20.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val copyCorners = Corners4(32.dp, 12.dp, 12.dp, 32.dp)
            val shareCorners = Corners4(12.dp, 32.dp, 32.dp, 12.dp)
            StashButton(
                onClick = {
                    copyToClipboard(context, h.text)
                    showSnackbar("Copied")
                },
                label = "Copy",
                icon = IconName.ContentCopy,
                height = 64.dp,
                corners = copyCorners,
                modifier = Modifier
                    .weight(1f)
                    .shadow(12.dp, copyCorners.toShape(), clip = false),
            )
            StashIconButton(
                icon = IconName.Share,
                accessibilityLabel = "Share",
                variant = StashIconButtonVariant.TONAL,
                size = 64.dp,
                corners = shareCorners,
                onClick = { shareText(context, shareBody) },
                modifier = Modifier.shadow(12.dp, shareCorners.toShape(), clip = false),
            )
        }
    }

    if (menu) {
        ActionSheet(
            title = "Highlight",
            onDismiss = { menu = false },
            actions = listOf(SheetAction("Delete highlight", IconName.Delete, destructive = true, onClick = remove)),
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    StashText(
        text = text,
        variant = StashTypeVariant.TitleSmallEmphasized,
        color = StashTheme.colors.primary,
        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
    )
}
