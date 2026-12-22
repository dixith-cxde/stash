package app.stash.bookmarks.screens.article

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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.FeedItemWithFeed
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.domain.StashDomainGraph
import app.stash.bookmarks.domain.feeds.FULL_TEXT_CHARS
import app.stash.bookmarks.domain.feeds.cleanTeaser
import app.stash.bookmarks.domain.feeds.hostOf
import app.stash.bookmarks.domain.feeds.markdownTextLength
import app.stash.bookmarks.domain.feeds.readMinutes
import app.stash.bookmarks.domain.reader.ArticleAuthor
import app.stash.bookmarks.domain.reader.READER_FORMAT
import app.stash.bookmarks.domain.reader.aggregatorInfo
import app.stash.bookmarks.domain.reader.asMarkdown
import app.stash.bookmarks.domain.reader.cleanArticleWithByline
import app.stash.bookmarks.domain.reader.parseReaderMarkdown
import app.stash.bookmarks.domain.reader.readerImageUrl
import app.stash.bookmarks.domain.reader.sameImage
import app.stash.bookmarks.domain.reader.splitEndMatter
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.screens.components.openWebLink
import app.stash.bookmarks.screens.components.shareText
import app.stash.bookmarks.screens.feeds.feedActionScope
import app.stash.bookmarks.screens.feeds.hideArticle
import app.stash.bookmarks.screens.feeds.saveArticle
import app.stash.bookmarks.screens.markdown.MarkdownView
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.data.rememberSettings
import app.stash.bookmarks.ui.kit.ActionSheet
import app.stash.bookmarks.ui.kit.BackPill
import app.stash.bookmarks.ui.kit.HeroIconButton
import app.stash.bookmarks.ui.kit.SheetAction
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashIconButton
import app.stash.bookmarks.ui.kit.StashIconButtonVariant
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.LocalTransitionClose
import app.stash.bookmarks.ui.motion.TransitionKind
import app.stash.bookmarks.ui.motion.TransitionScreen
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.shapes.StashLoadingIndicator
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

private val WEB_RE = Regex("""^https?://""", RegexOption.IGNORE_CASE)
private val PULL_QUOTE_RE = Regex("""^[“"]""")
private val PARA_SPLIT_RE = Regex("""\n{2,}""")
private val FIRST_IMAGE_RE = Regex("""!\[[^\]]*]\(([^)\s]+)""")

private fun isWeb(u: String?): Boolean = !u.isNullOrEmpty() && WEB_RE.containsMatchIn(u)

/** A short paragraph that opens with a quote mark reads as a pull quote. */
private fun isPullQuote(p: String): Boolean = PULL_QUOTE_RE.containsMatchIn(p) && p.length < 220

/** The first image in the body, so a lead image that repeats it is not shown twice. */
private fun firstImage(md: String): String? = FIRST_IMAGE_RE.find(md)?.groupValues?.get(1)

/** Justified reading text; lines break and hyphenate so justified lines stay even. */
private val PARAGRAPH_STYLE = TextStyle(
    fontSize = 17.sp,
    lineHeight = 28.sp,
    textAlign = TextAlign.Justify,
    lineBreak = LineBreak.Paragraph,
    hyphens = Hyphens.Auto,
)

private val QUOTE_STYLE = TextStyle(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)

private val TITLE_STYLE = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)

/** Dock height plus its gap above the bottom inset, so the last line clears it. */
private val DOCK_CLEARANCE: Dp = (64 + 20 + 32).dp

private val DOCK_SHADOW: Dp = 12.dp

/**
 * Feed article reader (design: Feed article). Shows the feed's own text when it carries the
 * whole article; otherwise fetches the page once and shows its readable body (reader mode).
 * Sections, top to bottom: tonal hero with the title, metadata card, lead image, body,
 * discussion band, "Read on site" footer.
 * Port of `src/app/article/[id].tsx`.
 */
@Composable
fun ArticleScreen(route: Route.Article, originId: String?, onDismiss: () -> Unit) {
    TransitionScreen(kind = TransitionKind.CONTAINER, onDismiss = onDismiss, originId = originId) {
        ArticleBody(route.id)
    }
}

/** The parsed reader copy and its end matter, computed once per article body. */
private class ReaderParts(
    val body: String,
    val endBody: String,
    val metaByline: String?,
    val cleanByline: String?,
    val author: ArticleAuthor?,
    val tags: List<app.stash.bookmarks.domain.reader.ArticleTag>,
    val related: app.stash.bookmarks.domain.reader.RelatedSection?,
    val discussion: app.stash.bookmarks.domain.reader.Discussion?,
    val version: Int,
)

@Composable
private fun ArticleBody(id: String) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val context = LocalContext.current
    val stash = LocalStash.current
    val nav = LocalNavigator.current
    val close = LocalTransitionClose.current
    val haptics = rememberStashHaptics()
    val scope = rememberCoroutineScope()
    val a: FeedItemWithFeed? = rememberDbQuery<FeedItemWithFeed?>(null, id) { getFeedItem(id) }.data
    var menu by rememberSaveable { mutableStateOf(false) }

    // Opening marks it read, once: "Mark as unread" must not be undone while the page closes.
    LaunchedEffect(id) { stash.repo.markFeedItemRead(id) }

    // Reader mode: fetch the full article the first time it is opened (once, then cached).
    val readerMode = rememberSettings().value.readerMode
    var tried by remember(id) { mutableStateOf(false) }
    val needsFetch = readerMode && a != null && a.item.article == null
    val engine = remember(context) { StashDomainGraph.get(context).feedSyncEngine }
    LaunchedEffect(a?.item?.id, needsFetch) {
        val item = a ?: return@LaunchedEffect
        if (!needsFetch) return@LaunchedEffect
        try {
            engine.loadArticle(item)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        } finally {
            tried = true
        }
    }

    val scroll = rememberScrollState()

    // Parsed once per article: the body without its comment thread, the page byline, the thread.
    // HTML becomes Markdown; byline/date scraps the meta card shows, share bars and empty
    // headings go; related links, author and tags at the end become cards and chips.
    val full = if (readerMode) a?.item?.article else null
    val pageUrl = a?.item?.url
    val feedAuthor = a?.item?.author
    val parts = remember(full, pageUrl, feedAuthor) {
        if (full == null) {
            null
        } else {
            val parsed = parseReaderMarkdown(full)
            val clean = cleanArticleWithByline(asMarkdown(parsed.body, pageUrl), listOf(parsed.meta?.byline, feedAuthor))
            val end = splitEndMatter(clean.body)
            ReaderParts(
                body = parsed.body,
                endBody = end.body,
                metaByline = parsed.meta?.byline,
                cleanByline = clean.byline,
                author = end.author,
                tags = end.tags,
                related = end.related,
                discussion = parsed.discussion,
                version = parsed.meta?.v ?: 0,
            )
        }
    }

    // An article cached in an older reader format (before tables) is extracted again, once; the
    // old copy stays on screen until the new one is saved.
    val stale = readerMode && parts != null && parts.version < READER_FORMAT
    var retried by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(stale, a?.item?.id) {
        val item = a ?: return@LaunchedEffect
        if (!stale || retried == item.item.id) return@LaunchedEffect
        retried = item.item.id
        feedActionScope.launch {
            try {
                engine.loadArticle(item, force = true)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
    }

    val content = a?.item?.content
    val summary = a?.item?.summary
    val aggregator = remember(content, summary) { aggregatorInfo(content, summary) }
    val openUrl: (String) -> Unit = remember(context) { { u: String -> openWebLink(context, u) } }

    if (a == null) {
        Box(Modifier.fillMaxSize().background(colors.surface))
        return
    }
    val item = a.item

    val tone = remember(a.feedSiteUrl, item.url, a.feedTitle, dark) {
        CollectionTonesEngine.collectionTones(StashModel.hostSeed(a.feedSiteUrl ?: item.url ?: a.feedTitle), dark)
    }
    val quote = CollectionTonesEngine.highlightTone("yellow", dark)
    val teaser = remember(item.content, item.summary) { cleanTeaser(item.content) ?: cleanTeaser(item.summary) ?: "" }
    // A full-text feed item cached before formatting was kept shows its text while the page loads.
    // Link aggregators (Hacker News) only carry "Article URL / Comments URL" lines: never show
    // those as the article, only the loader and then the fetched page.
    val fetching = needsFetch && !tried && isWeb(item.url) && (aggregator != null || teaser.length < FULL_TEXT_CHARS)
    val paragraphs = remember(teaser, aggregator) {
        (if (aggregator != null) "" else teaser).split(PARA_SPLIT_RE).map { it.trim() }.filter { it.isNotEmpty() }
    }
    val web = if (isWeb(item.url)) item.url else null
    val host = hostOf(web)
    val minutes = readMinutes(if (parts != null) minOf(a.chars, markdownTextLength(parts.body)) else a.chars)
    // On link aggregators the feed's author is whoever posted the link; the page byline is the writer.
    val byline = parts?.metaByline ?: parts?.cleanByline
    val writer = parts?.author
        ?: when {
            byline != null -> ArticleAuthor(byline, null, null)
            item.author != null && aggregator == null -> ArticleAuthor(item.author, null, null)
            else -> null
        }
    val author = when {
        byline != null -> "By $byline"
        item.author != null -> if (aggregator != null) "Posted by ${item.author}" else "By ${item.author}"
        else -> null
    }
    val leadImage = readerImageUrl(item.imageUrl, web)
    val showLead = leadImage != null &&
        !(parts != null && sameImage(leadImage, readerImageUrl(firstImage(parts.body), web)))
    val openWeb = { if (web != null) openUrl(web) }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(bottom = bottom + DOCK_CLEARANCE),
        ) {
            // Hero: tonal block with a drifting cookie shape and the title.
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
                    .background(tone.container),
            ) {
                // Drifts at half the scroll speed (parallax) and turns slowly, as on the collection page.
                ShapeView(
                    name = MaterialShapeName.COOKIE_12_SIDED,
                    size = 260.dp,
                    color = tone.accent,
                    modifier = Modifier
                        .matchParentSize()
                        .wrapContentSize(Alignment.TopEnd, unbounded = true)
                        .offset(x = 80.dp, y = (-70).dp)
                        .graphicsLayer {
                            val y = scroll.value.toFloat()
                            translationY = y * 0.5f
                            rotationZ = y * 0.08f
                        },
                )
                Column(Modifier.padding(top = top + 12.dp, bottom = 28.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BackPill(label = "Feeds", onClick = close, onHero = true)
                        HeroIconButton(icon = IconName.MoreVert, label = "Article options", onClick = { menu = true }, onHero = true)
                    }
                    SelectionContainer(
                        Modifier
                            .padding(horizontal = 24.dp)
                            .padding(top = 28.dp)
                            .semantics { heading() },
                    ) {
                        StashText(
                            text = item.title,
                            variant = StashTypeVariant.HeadlineLargeEmphasized,
                            color = tone.onContainer,
                            style = TITLE_STYLE,
                        )
                    }
                }
            }

            MetaCard(
                feedTitle = a.feedTitle,
                host = host,
                tone = tone,
                author = author,
                published = item.publishedAt ?: item.createdAt,
                minutes = minutes,
            )

            if (showLead && leadImage != null) {
                ReaderImage(
                    uri = leadImage,
                    corner = 28.dp,
                    top = 16.dp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }

            Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 8.dp)) {
                when {
                    parts != null && parts.endBody.isNotBlank() ->
                        MarkdownView(markdown = parts.endBody, reading = true, baseUrl = web, onOpenLink = openUrl)

                    fetching -> Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StashLoadingIndicator(size = 48.dp)
                        StashText(
                            text = "Getting the full article…",
                            variant = StashTypeVariant.BodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }

                    paragraphs.isNotEmpty() -> paragraphs.forEach { p ->
                        if (isPullQuote(p)) {
                            Box(
                                Modifier
                                    .padding(top = 20.dp)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(quote.bg)
                                    .padding(vertical = 18.dp, horizontal = 20.dp),
                            ) {
                                SelectionContainer {
                                    StashText(text = p, variant = StashTypeVariant.BodyLarge, color = quote.fg, style = QUOTE_STYLE)
                                }
                            }
                        } else {
                            SelectionContainer(Modifier.padding(top = 18.dp)) {
                                StashText(text = p, variant = StashTypeVariant.BodyLarge, style = PARAGRAPH_STYLE)
                            }
                        }
                    }

                    else -> Row(
                        Modifier
                            .padding(top = 16.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surfaceContainerLow)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Ico(IconName.Info, size = 20.dp, tint = colors.onSurfaceVariant)
                        StashText(
                            text = when {
                                web == null -> "This feed only shares headlines."
                                readerMode -> "Couldn’t load the full article. Check your connection, or read it on the site."
                                else -> "This feed only shares headlines. Turn on reader mode in Settings to fetch full articles."
                            },
                            variant = StashTypeVariant.BodyMedium,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (parts != null) {
                EndMatter(author = writer, tags = parts.tags, related = parts.related, onOpen = openUrl)
            }

            DiscussionSection(
                discussion = parts?.discussion,
                aggregator = aggregator,
                host = host,
                baseUrl = web,
                onOpen = openUrl,
            )

            if (web != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier
                            .padding(bottom = 8.dp)
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(colors.outlineVariant),
                    )
                    StashText(text = "Original article", variant = StashTypeVariant.LabelLargeEmphasized, color = colors.onSurfaceVariant)
                    StashButton(
                        onClick = openWeb,
                        label = "Read on ${host ?: "the site"}",
                        icon = IconName.OpenInNew,
                        variant = StashButtonVariant.TONAL,
                        height = 48.dp,
                    )
                }
            }
        }

        // Floating dock: save (or open the saved item), open in the browser, share.
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = bottom + 20.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val saveCorners = Corners4(32.dp, 12.dp, 12.dp, 32.dp)
            val bookmarkId = item.bookmarkId
            if (bookmarkId != null) {
                StashButton(
                    onClick = { nav.push(Route.Item(bookmarkId)) },
                    label = "Saved to Stash",
                    icon = IconName.BookmarkFill,
                    height = 64.dp,
                    corners = saveCorners,
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    accessibilityLabel = "Saved to Stash. Open the saved item",
                    modifier = Modifier
                        .weight(1f)
                        .dockShadow(saveCorners),
                )
            } else {
                StashButton(
                    onClick = { saveArticle(context, haptics, item.id) },
                    label = "Save to Stash",
                    icon = IconName.BookmarkAdd,
                    height = 64.dp,
                    corners = saveCorners,
                    modifier = Modifier
                        .weight(1f)
                        .dockShadow(saveCorners),
                )
            }
            if (web != null) {
                val c = Corners4(12.dp, 12.dp, 12.dp, 12.dp)
                StashIconButton(
                    icon = IconName.OpenInNew,
                    accessibilityLabel = "Open in browser",
                    onClick = openWeb,
                    variant = StashIconButtonVariant.TONAL,
                    size = 64.dp,
                    corners = c,
                    modifier = Modifier.dockShadow(c),
                )
            }
            val shareCorners = Corners4(12.dp, 32.dp, 32.dp, 12.dp)
            StashIconButton(
                icon = IconName.Share,
                accessibilityLabel = "Share",
                onClick = { shareText(context, if (item.url != null) "${item.title}\n${item.url}" else item.title) },
                variant = StashIconButtonVariant.TONAL,
                size = 64.dp,
                corners = shareCorners,
                modifier = Modifier.dockShadow(shareCorners),
            )
        }

        if (menu) {
            ActionSheet(
                title = item.title,
                onDismiss = { menu = false },
                actions = listOf(
                    SheetAction("Mark as unread", IconName.MarkEmailUnread) {
                        scope.launch {
                            stash.repo.markFeedItemRead(item.id, false)
                            close()
                        }
                    },
                    SheetAction("Hide from Feeds", IconName.VisibilityOff) {
                        hideArticle(context, haptics, item.id)
                        close()
                    },
                ),
            )
        }
    }
}

/** The dock's drop shadow (RN: `0 6 20 rgba(0,0,0,.45)`), drawn in the control's rest shape. */
private fun Modifier.dockShadow(corners: Corners4): Modifier =
    shadow(
        elevation = DOCK_SHADOW,
        shape = corners.toShape(),
        clip = false,
        ambientColor = Color.Black.copy(alpha = 0.45f),
        spotColor = Color.Black.copy(alpha = 0.45f),
    )
