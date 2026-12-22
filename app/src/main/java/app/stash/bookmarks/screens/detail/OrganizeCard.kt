package app.stash.bookmarks.screens.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import app.stash.bookmarks.data.model.BookmarkWithTags
import app.stash.bookmarks.data.model.Folder
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.model.TagWithCount
import app.stash.bookmarks.domain.capture.ShareNormalizer
import app.stash.bookmarks.domain.suggest.SuggestEngine
import app.stash.bookmarks.domain.suggest.SuggestInput
import app.stash.bookmarks.domain.suggest.TagStat
import app.stash.bookmarks.nav.LocalNavigator
import app.stash.bookmarks.nav.Route
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.data.rememberDbQuery
import app.stash.bookmarks.ui.kit.PressableSurface
import app.stash.bookmarks.ui.kit.StashChip
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.TagPill
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.PressMorphKind
import app.stash.bookmarks.ui.motion.rememberStashSprings
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.launch

/**
 * Live tag suggestions for an item: tag stats plus what was used on the same site
 * (RN `useSuggestions`, tags only).
 */
@Composable
private fun rememberSuggestedTags(b: BookmarkWithTags, exclude: List<String>, limit: Int): List<TagStat> {
    val host = b.url?.let { runCatching { ShareNormalizer.hostOf(it) }.getOrDefault("") }.orEmpty()
    return rememberDbQuery(
        emptyList<TagStat>(),
        b.id, b.title, b.description, b.url, host, exclude.joinToString(","), limit,
    ) {
        val tags: List<TagWithCount> = listTags()
        val siteTags = if (host.isNotEmpty()) siteHistory(host, b.id).tagCounts else emptyMap()
        SuggestEngine.suggestTags(
            input = SuggestInput(title = b.title, description = b.description, url = b.url, content = b.content),
            tags = tags.map { TagStat(it.id, it.name, it.count) },
            siteTagCounts = siteTags,
            exclude = exclude,
            limit = limit,
        )
    }.data
}

/**
 * ORGANIZE card (item detail): the collection as a shaped pill, tag pills, "+ Tag", and
 * one-tap suggested tags. Changes save immediately; pills reflow on springs. With [compact]
 * only the pill rows show (no card, no title).
 * Port of `src/features/detail/OrganizeCard.tsx`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrganizeCard(
    b: BookmarkWithTags,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val nav = LocalNavigator.current
    val repo = LocalStash.current.repo
    val scope = rememberCoroutineScope()
    val springs = rememberStashSprings()
    var picker by remember { mutableStateOf<String?>(null) }
    val folderId = b.folderId
    val folder = rememberDbQuery<Folder?>(null, folderId) { if (folderId != null) getFolder(folderId) else null }.data
    val tagIds = remember(b.tags) { b.tags.map { it.id } }
    val suggestions = rememberSuggestedTags(b, tagIds, 3)
    val tone = folder?.let {
        val seed = StashModel.folderSeed(it)
        remember(seed, dark) { CollectionTonesEngine.collectionTones(seed, dark) }
    }
    val visibleTags = b.tags.filter { it.name != "sample" }

    val body: @Composable () -> Unit = {
        FlowRow(
            modifier = Modifier
                .padding(top = if (compact) 0.dp else 12.dp)
                .animateContentSize(springs.defaultSpatialSpec()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PressableSurface(
                corner = 18.dp,
                pressedScale = 0.96f,
                onPress = { picker = "folder" },
                accessibilityLabel = if (folder != null) "Collection: ${folder.name}. Change" else "Add to a collection",
                containerColor = tone?.container ?: colors.surfaceContainerHighest,
                modifier = Modifier.height(36.dp),
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 14.dp).height(36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (tone != null && folder != null) {
                        ShapeView(
                            name = MaterialShapeName.fromWire(folder.shape) ?: MaterialShapeName.COOKIE_9_SIDED,
                            size = 26.dp,
                            color = tone.onContainer,
                        )
                    } else {
                        Ico(IconName.CreateNewFolder, size = 20.dp, tint = colors.onSurfaceVariant)
                    }
                    StashText(
                        text = folder?.name ?: "Add to collection",
                        variant = StashTypeVariant.LabelLarge,
                        color = tone?.onContainer ?: colors.onSurfaceVariant,
                    )
                }
            }
            visibleTags.forEach { t ->
                androidx.compose.runtime.key(t.id) {
                    PressableSurface(
                        corner = 12.dp,
                        pressedScale = 0.94f,
                        onPress = { nav.push(Route.Collection("tag-${t.id}")) },
                        accessibilityRole = Role.Button,
                        accessibilityLabel = "Everything tagged ${t.name}",
                        containerColor = Color.Transparent,
                    ) {
                        TagPill(label = "#${t.name}")
                    }
                }
            }
            StashChip(
                label = "Tag",
                icon = IconName.Add,
                onClick = { picker = "tags" },
                accessibilityLabel = "Edit tags",
            )
        }
        AnimatedVisibility(
            visible = suggestions.isNotEmpty(),
            enter = LayoutMotion.enterRise(springs = springs),
            exit = LayoutMotion.exitShrink,
        ) {
            FlowRow(
                modifier = Modifier.padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Ico(IconName.AutoAwesome, size = 18.dp, tint = colors.primary)
                StashText(text = "Suggested:", variant = StashTypeVariant.BodySmall, color = colors.onSurfaceVariant)
                suggestions.forEach { t ->
                    androidx.compose.runtime.key(t.id) {
                        PressableSurface(
                            kind = PressMorphKind.BUTTON,
                            corner = 10.dp,
                            onPress = { scope.launch { repo.setBookmarkTags(b.id, tagIds + t.id) } },
                            accessibilityLabel = "Add tag ${t.name}",
                        ) {
                            StashText(
                                text = "#${t.name}",
                                variant = StashTypeVariant.LabelLarge,
                                color = colors.primary,
                                style = TextStyle(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(4.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (compact) {
        Column(modifier) { body() }
    } else {
        Column(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(colors.surfaceContainer)
                .padding(18.dp),
        ) {
            StashText(text = "Organize", variant = StashTypeVariant.TitleSmallEmphasized, color = colors.primary)
            body()
        }
    }

    when (picker) {
        "folder" -> CollectionPicker(
            current = b.folderId,
            onPick = { id -> scope.launch { repo.moveBookmarks(listOf(b.id), id) } },
            onDismiss = { picker = null },
        )
        "tags" -> TagPicker(
            selected = tagIds,
            onChange = { ids -> scope.launch { repo.setBookmarkTags(b.id, ids) } },
            onDismiss = { picker = null },
        )
    }
}
