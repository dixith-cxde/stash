package app.stash.bookmarks.domain.feeds

/** A new article as the background check sees it. */
data class NewPost(
    val feedId: String,
    val feedTitle: String,
    val title: String,
    /** When Stash stored it (ms). */
    val createdAt: Long,
    val publishedAt: Long? = null,
    val readAt: Long? = null,
    val hiddenAt: Long? = null,
)

data class FeedGroup(
    val feedId: String,
    val feedTitle: String,
    val count: Int,
    /** Title of the newest article in the group. */
    val topTitle: String,
)

data class NotificationCopy(
    val title: String,
    val body: String,
)

object NewPosts {
    /** Feeds named in a multi-feed notification body before "+N more". */
    private const val MAX_NAMED = 3

    /**
     * Articles worth telling about: stored after `since` (the last time Feeds was open, so nothing
     * already shown in the app), not read or hidden, and not from a muted feed.
     */
    fun unseenPosts(
        posts: List<NewPost>,
        since: Long,
        muted: Collection<String> = emptyList(),
    ): List<NewPost> {
        val mute = if (muted is Set<String>) muted else muted.toHashSet()
        return posts.filter { p ->
            p.createdAt > since && p.readAt == null && p.hiddenAt == null && p.feedId !in mute
        }
    }

    /** Groups articles by feed: biggest group first, ties by feed name. */
    fun groupByFeed(posts: List<NewPost>): List<FeedGroup> {
        data class Acc(var count: Int, var newest: Long, var topTitle: String, val feedTitle: String)
        val by = LinkedHashMap<String, Acc>()
        for (p in posts) {
            val at = p.publishedAt ?: p.createdAt
            val cur = by[p.feedId]
            if (cur == null) {
                by[p.feedId] = Acc(count = 1, newest = at, topTitle = p.title, feedTitle = p.feedTitle)
            } else {
                cur.count += 1
                if (at > cur.newest) {
                    cur.newest = at
                    cur.topTitle = p.title
                }
            }
        }
        return by.entries
            .map { (feedId, acc) ->
                FeedGroup(
                    feedId = feedId,
                    feedTitle = acc.feedTitle,
                    count = acc.count,
                    topTitle = acc.topTitle,
                )
            }
            .sortedWith(compareByDescending<FeedGroup> { it.count }.thenBy { it.feedTitle })
    }

    private fun postsLabel(n: Int): String = "$n new post${if (n == 1) "" else "s"}"

    /**
     * The notification's words, or null when there is nothing to say (never an empty notification).
     * One feed: "3 new posts from Meta" + the newest title. Several: "7 new posts" +
     * "Meta 4, The Verge 3, +2 more".
     */
    fun notificationText(groups: List<FeedGroup>): NotificationCopy? {
        val live = groups.filter { it.count > 0 }
        if (live.isEmpty()) return null
        if (live.size == 1) {
            val g = live[0]
            return NotificationCopy(
                title = "${postsLabel(g.count)} from ${g.feedTitle}",
                body = g.topTitle,
            )
        }
        val total = live.sumOf { it.count }
        val named = live.take(MAX_NAMED).joinToString(", ") { "${it.feedTitle} ${it.count}" }
        val rest = live.size - MAX_NAMED
        return NotificationCopy(
            title = postsLabel(total),
            body = if (rest > 0) "$named, +$rest more" else named,
        )
    }
}
