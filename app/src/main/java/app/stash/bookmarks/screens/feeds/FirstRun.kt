package app.stash.bookmarks.screens.feeds

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stash.bookmarks.data.model.StashModel
import app.stash.bookmarks.data.repo.StashRepository
import app.stash.bookmarks.domain.feeds.FeedError
import app.stash.bookmarks.domain.feeds.FeedSyncEngine
import app.stash.bookmarks.ui.data.LocalStash
import app.stash.bookmarks.ui.kit.StashButton
import app.stash.bookmarks.ui.kit.StashButtonShape
import app.stash.bookmarks.ui.kit.StashButtonVariant
import app.stash.bookmarks.ui.kit.StashInput
import app.stash.bookmarks.ui.kit.StashText
import app.stash.bookmarks.ui.kit.showSnackbar
import app.stash.bookmarks.ui.motion.Corners4
import app.stash.bookmarks.ui.motion.LayoutMotion
import app.stash.bookmarks.ui.motion.StashHaptics
import app.stash.bookmarks.ui.motion.rememberStashHaptics
import app.stash.bookmarks.ui.shapes.MaterialShapeName
import app.stash.bookmarks.ui.shapes.ShapeView
import app.stash.bookmarks.ui.shapes.StashLoadingIndicator
import app.stash.bookmarks.ui.theme.ButtonSizeName
import app.stash.bookmarks.ui.theme.CollectionTonesEngine
import app.stash.bookmarks.ui.theme.GoogleSansFlexFontFamily
import app.stash.bookmarks.ui.theme.Ico
import app.stash.bookmarks.ui.theme.IconName
import app.stash.bookmarks.ui.theme.StashLayout
import app.stash.bookmarks.ui.theme.StashTheme
import app.stash.bookmarks.ui.theme.StashTypeVariant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A well-known feed to start from. */
internal data class StarterFeed(val name: String, val about: String, val url: String)

/** Well-known feeds to start from (design: Feeds, empty state). */
internal val STARTER_FEEDS = listOf(
    StarterFeed("The Verge", "Tech and culture · many a day", "https://www.theverge.com/rss/index.xml"),
    StarterFeed("Android Developers", "Platform news · weekly", "https://android-developers.googleblog.com/atom.xml"),
    StarterFeed("Smashing Magazine", "Design and front end · daily", "https://www.smashingmagazine.com/feed/"),
    StarterFeed("Ars Technica", "Science and tech · many a day", "https://feeds.arstechnica.com/arstechnica/index"),
    StarterFeed("Hacker News", "Front page links · hourly", "https://hnrss.org/frontpage"),
)

internal enum class FollowState { IDLE, BUSY, ON }

/**
 * Follow / Following toggle per starter feed; following one really subscribes.
 * Port of `useFollow` in `src/features/feeds/FirstRun.tsx`.
 */
@Stable
internal class FollowController(
    private val repo: StashRepository,
    private val engine: FeedSyncEngine,
    private val haptics: StashHaptics,
    private val scope: CoroutineScope,
) {
    private val state = mutableStateMapOf<String, FollowState>()
    private val ids = HashMap<String, String>()

    /** Feed URLs already subscribed, shown as Following. */
    var followed: List<String> by mutableStateOf(emptyList())

    fun stateOf(url: String): FollowState = state[url] ?: if (url in followed) FollowState.ON else FollowState.IDLE

    val following: Int get() = STARTER_FEEDS.count { stateOf(it.url) == FollowState.ON }

    fun toggle(url: String, name: String) {
        val now = stateOf(url)
        if (now == FollowState.BUSY) return
        state[url] = FollowState.BUSY
        scope.launch {
            try {
                if (now == FollowState.ON) {
                    val id = ids[url] ?: repo.findFeedByUrl(url)?.id
                    if (id != null) engine.deleteFeed(id)
                    haptics.remove()
                    state[url] = FollowState.IDLE
                } else {
                    val r = engine.addFeed(url)
                    haptics.save()
                    ids[url] = r.id
                    state[url] = FollowState.ON
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showSnackbar("Couldn't reach $name. Check your connection.")
                state[url] = now
            }
        }
    }
}

@Composable
internal fun rememberFollow(followed: List<String> = emptyList()): FollowController {
    val stash = LocalStash.current
    val haptics = rememberStashHaptics()
    // Follows finish even if the screen goes away mid-request.
    val c = remember(stash, haptics) { FollowController(stash.repo, stash.domain.feedSyncEngine, haptics, feedActionScope) }
    c.followed = followed
    return c
}

/** A suggested source: tone tile, name, what it covers, Follow toggle. */
@Composable
internal fun PopularRow(f: StarterFeed, state: FollowState, onToggle: () -> Unit) {
    val colors = StashTheme.colors
    val dark = StashTheme.isDark
    val tone = remember(f.url, dark) { CollectionTonesEngine.collectionTones(StashModel.hostSeed(f.url), dark) }
    val on = state == FollowState.ON
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surfaceContainer)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(tone.container),
            contentAlignment = Alignment.Center,
        ) {
            StashText(
                text = sourceGlyph(f.name),
                variant = StashTypeVariant.TitleLargeEmphasized,
                color = tone.onContainer,
                style = TextStyle(fontWeight = FontWeight.Bold),
            )
        }
        Column(Modifier.weight(1f)) {
            StashText(
                text = f.name,
                variant = StashTypeVariant.TitleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold),
            )
            StashText(
                text = f.about,
                variant = StashTypeVariant.BodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (state == FollowState.BUSY) {
            Box(Modifier.size(width = 96.dp, height = 40.dp), contentAlignment = Alignment.Center) {
                StashLoadingIndicator(size = 36.dp)
            }
        } else {
            StashButton(
                onClick = onToggle,
                label = if (on) "Following" else "Follow",
                icon = if (on) IconName.Check else null,
                size = ButtonSizeName.S,
                variant = if (on) StashButtonVariant.TONAL else StashButtonVariant.FILLED,
                shape = if (on) StashButtonShape.SQUARE else StashButtonShape.ROUND,
                accessibilityLabel = if (on) "Unfollow ${f.name}" else "Follow ${f.name}",
            )
        }
    }
}

private val SCHEME_RE = Regex("^https?://")

/** Follow by site or feed address: the hero card's field and split Follow button. */
@Composable
private fun AddressForm(onAdded: () -> Unit) {
    val colors = StashTheme.colors
    val engine = LocalStash.current.domain.feedSyncEngine
    val haptics = rememberStashHaptics()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    // Keep the last message while it fades out.
    var shownMsg by remember { mutableStateOf("") }
    if (msg != null) shownMsg = msg!!

    fun submit() {
        if (busy) return
        if (url.isBlank()) {
            msg = "Paste a site like theverge.com or a feed link."
            return
        }
        busy = true
        msg = "Looking for a feed on ${url.trim().replace(SCHEME_RE, "")}…"
        scope.launch {
            try {
                val r = engine.addFeed(url)
                haptics.save()
                showSnackbar(if (r.existed) "You already follow that feed" else "Feed added")
                url = ""
                msg = null
                onAdded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                msg = if (e is FeedError) e.message else "Couldn't read a feed there."
            } finally {
                busy = false
            }
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val fieldShape = RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp, topEnd = 10.dp, bottomEnd = 10.dp)
        Row(
            Modifier
                .weight(1f)
                .height(52.dp)
                .border(1.5.dp, colors.onPrimaryContainer, fieldShape)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Ico(IconName.Link, size = 20.dp, tint = colors.onPrimaryContainer)
            AddressInput(
                value = url,
                onValueChange = {
                    url = it
                    msg = null
                },
                color = colors.onPrimaryContainer,
                placeholderColor = colors.onPrimaryContainer,
                fontSize = 15f,
                onGo = { submit() },
                modifier = Modifier.weight(1f),
            )
            if (busy) StashLoadingIndicator(size = 28.dp, color = colors.onPrimaryContainer)
        }
        StashButton(
            onClick = { submit() },
            label = "Follow",
            height = 52.dp,
            corners = Corners4(10.dp, 26.dp, 26.dp, 10.dp),
            enabled = !busy,
        )
    }
    AnimatedVisibility(visible = msg != null, enter = LayoutMotion.enterFade, exit = LayoutMotion.exitFade) {
        StashText(
            text = shownMsg,
            variant = StashTypeVariant.LabelLargeEmphasized,
            color = colors.onPrimaryContainer,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** The one-line "Site or feed address" field (URL keyboard, Go submits). */
@Composable
internal fun AddressInput(
    value: String,
    onValueChange: (String) -> Unit,
    color: Color,
    placeholderColor: Color,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    fontSize: Float? = null,
) {
    val base = StashTypeVariant.BodyLarge.resolve()
    val style = base.merge(
        TextStyle(
            fontFamily = GoogleSansFlexFontFamily,
            color = color,
            fontSize = fontSize?.sp ?: base.fontSize,
        ),
    )
    StashInput(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = style,
        cursorBrush = SolidColor(StashTheme.colors.primary),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        modifier = modifier.semantics { contentDescription = "Site or feed address" },
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) StashText(text = "Site or feed address", color = placeholderColor, style = style.copy(color = placeholderColor), maxLines = 1)
                inner()
            }
        },
    )
}

/**
 * Feeds with no subscriptions yet (design: Feeds, empty state): a welcome card with a
 * follow-by-address field, popular sources to follow in one tap, and a note on battery use.
 * [onDone] leaves for the article list once something is followed.
 * Port of `src/features/feeds/FirstRun.tsx`.
 */
@Composable
internal fun FirstRun(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val colors = StashTheme.colors
    val follow = rememberFollow()
    val following = follow.following
    Column(modifier) {
        Box(
            Modifier
                .padding(start = StashLayout.gutter, end = StashLayout.gutter, top = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(colors.primaryContainer),
        ) {
            ShapeView(
                name = MaterialShapeName.COOKIE_12_SIDED,
                size = 230.dp,
                color = colors.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 70.dp, y = (-80).dp)
                    .alpha(0.35f),
            )
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp, top = 24.dp)) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.onPrimaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Ico(IconName.RssFeed, size = 26.dp, tint = colors.primaryContainer)
                }
                StashText(
                    text = "Your reading, delivered",
                    variant = StashTypeVariant.HeadlineMediumEmphasized,
                    color = colors.onPrimaryContainer,
                    style = TextStyle(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(top = 16.dp),
                )
                StashText(
                    text = "New articles from sites you follow land here, newest first. Save the ones worth keeping.",
                    variant = StashTypeVariant.BodyMedium,
                    color = colors.onPrimaryContainer,
                    style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .alpha(0.85f),
                )
                AddressForm(onAdded = onDone)
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = StashLayout.gutter + 8.dp, end = StashLayout.gutter + 8.dp, top = 28.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StashText(
                text = "Popular to start",
                variant = StashTypeVariant.TitleLargeEmphasized,
                style = TextStyle(fontWeight = FontWeight.Bold),
                modifier = Modifier.alignByBaseline(),
            )
            if (following > 0) {
                StashText(
                    text = "$following following",
                    variant = StashTypeVariant.LabelLargeEmphasized,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        Column(
            Modifier.padding(horizontal = StashLayout.gutter),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            STARTER_FEEDS.forEach { f ->
                PopularRow(f, follow.stateOf(f.url)) { follow.toggle(f.url, f.name) }
            }
        }

        AnimatedVisibility(visible = following > 0, enter = LayoutMotion.enterFade, exit = LayoutMotion.exitFade) {
            Box(Modifier.padding(start = StashLayout.gutter, end = StashLayout.gutter, top = 20.dp)) {
                StashButton(
                    onClick = onDone,
                    label = "Show my feed",
                    icon = IconName.ArrowForward,
                    height = 56.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Row(
            Modifier.padding(start = StashLayout.gutter + 8.dp, end = StashLayout.gutter + 8.dp, top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Ico(IconName.Smartphone, size = 18.dp, tint = colors.onSurfaceVariant)
            StashText(
                text = "Feeds check for new articles when you open this tab, a few times a day at most. Nothing runs in the background.",
                variant = StashTypeVariant.BodySmall,
                color = colors.onSurfaceVariant,
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                modifier = Modifier.weight(1f),
            )
        }
    }
}
