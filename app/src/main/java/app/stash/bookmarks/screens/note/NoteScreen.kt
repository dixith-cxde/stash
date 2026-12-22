package app.stash.bookmarks.screens.note

import app.stash.bookmarks.screens.item.ItemSeedTheme
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.stash.bookmarks.data.model.Bookmark
import app.stash.bookmarks.data.model.BookmarkPatch
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.Patch
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.format.Formatters
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.screens.detail.OrganizeCard
import app.stash.bookmarks.screens.markdown.MarkdownView
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.HeroIconButton
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TransformCard
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.motion.uniformCorners
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val UNSAFE_NAME_RE = Regex("""[^\w\- ]+""")
private val LEADING_THE_RE = Regex("""^the\s+""", RegexOption.IGNORE_CASE)

/**
 * Writes the note as `<title>.md` in the shareable cache folder and opens the share sheet with
 * the file (RN `exportMarkdown`: expo-file-system + expo-sharing).
 */
internal suspend fun exportMarkdown(context: Context, title: String, md: String) {
    val name = "${title.ifEmpty { "note" }.replace(UNSAFE_NAME_RE, "").trim().ifEmpty { "note" }}.md"
    val file = withContext(Dispatchers.IO) {
        // cache/updates is the folder the app's FileProvider shares (xml/stash_update_paths).
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        File(dir, name).apply {
            if (exists()) delete()
            writeText("# $title\n\n$md")
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/markdown")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val chooser = Intent.createChooser(send, name)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        // No share targets.
    }
}

/**
 * The note reader: badge, edit time and word count, title, tags / collection, the rendered
 * Markdown (tap checkboxes to toggle, `[[wiki links]]` open items), the first linked item, and
 * an Edit / Export / Share dock.
 * Port of `src/app/note/[id]/index.tsx`.
 */
@Composable
fun NoteScreen(route: Route.Note, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.CONTAINER, onDismiss = onDismiss, originId = originId) {
        // Each note gets its own colors, seeded from its id so they don't change with the title.
        ItemSeedTheme(seed = StashModel.seedFor(route.id)) {
            NoteBody(route.id)
        }
    }
}

@Composable
private fun NoteBody(id: String) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val context = LocalContext.current
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val haptics = rememberStashHaptics()
    val close = LocalTransitionClose.current
    val b = rememberDbQuery<BookmarkWithTags?>(null, id) { getBookmark(id) }.data
    val md = b?.content.orEmpty()
    val links = remember(md) { StashModel.wikiLinks(md) }
    val linksKey = links.joinToString("\n")
    val linked = rememberDbQuery(emptyMap<String, Bookmark>(), linksKey) { bookmarksByTitles(links) }.data
    var menu by remember { mutableStateOf(false) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    if (b == null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.surface),
        )
        return
    }
    val first = links.firstNotNullOfOrNull { linked[it.lowercase()] }
    val firstSeed = first?.let { StashModel.hostSeed(it.url ?: it.title) }
    val firstTone = firstSeed?.let { remember(it, dark) { CollectionTonesEngine.collectionTones(it, dark) } }
    val export: () -> Unit = { scope.launch { exportMarkdown(context, b.title, md) } }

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

            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(colors.secondaryContainer)
                            .padding(start = 6.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Ico(IconName.Notes, size = 16.dp, tint = colors.onSecondaryContainer)
                        StashText(
                            text = "Note",
                            variant = StashTypeVariant.LabelMedium,
                            color = colors.onSecondaryContainer,
                            style = TextStyle(fontWeight = FontWeight.Bold),
                        )
                    }
                    StashText(
                        text = "Edited ${Formatters.relativeTime(b.updatedAt)} \u00B7 ${StashModel.wordCount(md)} words",
                        variant = StashTypeVariant.BodySmall,
                        color = colors.onSurfaceVariant,
                        style = TextStyle(fontWeight = FontWeight.SemiBold),
                    )
                }
                StashText(
                    text = b.title.ifEmpty { "Untitled note" },
                    variant = StashTypeVariant.HeadlineLargeEmphasized,
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .semantics { heading() },
                )
                OrganizeCard(b = b, compact = true, modifier = Modifier.padding(top = 12.dp))

                MarkdownView(
                    markdown = md,
                    modifier = Modifier.padding(top = 8.dp),
                    resolveLink = { t -> linked[t.lowercase()]?.id },
                    onToggleTask = { index ->
                        val task = StashModel.tasksIn(md).getOrNull(index)
                        if (task != null) {
                            scope.launch {
                                repo.updateBookmark(b.id, BookmarkPatch(content = Patch.Set(StashModel.toggleTask(md, task.line))))
                            }
                        }
                    },
                )

                if (first != null && firstTone != null) {
                    StashText(
                        text = "Linked item",
                        variant = StashTypeVariant.TitleSmallEmphasized,
                        color = colors.primary,
                        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
                    )
                    TransformCard(
                        color = colors.surfaceContainer,
                        onOpen = { origin -> nav.push(Route.Item(first.id), origin) },
                        modifier = Modifier.fillMaxWidth(),
                        corner = 24.dp,
                        contentPadding = PaddingValues(10.dp),
                        accessibilityLabel = first.title,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(firstTone.container),
                                contentAlignment = Alignment.Center,
                            ) {
                                val mark = (first.siteName?.takeIf { it.isNotEmpty() } ?: StashModel.sourceLabel(first))
                                    .replace(LEADING_THE_RE, "")
                                    .take(1)
                                    .uppercase()
                                StashText(
                                    text = mark,
                                    variant = StashTypeVariant.HeadlineSmallEmphasized,
                                    color = firstTone.onContainer,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                StashText(
                                    text = StashModel.sourceLabel(first),
                                    variant = StashTypeVariant.LabelMedium,
                                    color = colors.onSurfaceVariant,
                                )
                                StashText(
                                    text = first.title,
                                    variant = StashTypeVariant.LabelLargeEmphasized,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Ico(IconName.ChevronRight, size = 24.dp, tint = colors.onSurfaceVariant)
                        }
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
            val editCorners = Corners4(32.dp, 12.dp, 12.dp, 32.dp)
            val midCorners = uniformCorners(12.dp)
            val shareCorners = Corners4(12.dp, 32.dp, 32.dp, 12.dp)
            StashButton(
                onClick = { nav.push(Route.NoteEdit(b.id)) },
                label = "Edit",
                icon = IconName.Edit,
                height = 64.dp,
                corners = editCorners,
                modifier = Modifier
                    .weight(1f)
                    .shadow(12.dp, editCorners.toShape(), clip = false),
            )
            StashIconButton(
                icon = IconName.Download,
                accessibilityLabel = "Export as Markdown",
                variant = StashIconButtonVariant.TONAL,
                size = 64.dp,
                corners = midCorners,
                onClick = export,
                modifier = Modifier.shadow(12.dp, midCorners.toShape(), clip = false),
            )
            StashIconButton(
                icon = IconName.Share,
                accessibilityLabel = "Share",
                variant = StashIconButtonVariant.TONAL,
                size = 64.dp,
                corners = shareCorners,
                onClick = { shareText(context, "${b.title}\n\n$md", b.title) },
                modifier = Modifier.shadow(12.dp, shareCorners.toShape(), clip = false),
            )
        }
    }

    if (menu) {
        ActionSheet(
            title = b.title,
            onDismiss = { menu = false },
            actions = listOf(
                SheetAction("Export as Markdown", IconName.Download, onClick = export),
                SheetAction("Delete note", IconName.Delete, destructive = true) {
                    scope.launch {
                        repo.deleteBookmarks(listOf(b.id))
                        haptics.remove()
                        showSnackbar("Note deleted")
                        close()
                    }
                },
            ),
        )
    }
}
