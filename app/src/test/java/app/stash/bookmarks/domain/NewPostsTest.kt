package app.stash.bookmarks.domain.feeds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewPostsTest {
    private fun post(
        feedId: String,
        feedTitle: String,
        title: String,
        createdAt: Long,
        publishedAt: Long? = null,
        readAt: Long? = null,
        hiddenAt: Long? = null,
    ) = NewPost(
        feedId = feedId,
        feedTitle = feedTitle,
        title = title,
        createdAt = createdAt,
        publishedAt = publishedAt,
        readAt = readAt,
        hiddenAt = hiddenAt,
    )

    @Test
    fun `unseenPosts keeps only unread unhidden posts stored after last visit`() {
        val list = listOf(
            post("m", "Meta", "old", 100),
            post("m", "Meta", "new", 300),
            post("m", "Meta", "read", 300, readAt = 350),
            post("m", "Meta", "hidden", 300, hiddenAt = 350),
            post("v", "The Verge", "muted", 300),
        )
        assertEquals(listOf("new", "muted"), NewPosts.unseenPosts(list, 200).map { it.title })
        assertEquals(listOf("new"), NewPosts.unseenPosts(list, 200, listOf("v")).map { it.title })
        assertEquals(emptyList<NewPost>(), NewPosts.unseenPosts(listOf(post("m", "Meta", "edge", 200)), 200))
    }

    @Test
    fun `groupByFeed counts per feed biggest first ties by name`() {
        val groups = NewPosts.groupByFeed(
            listOf(
                post("v", "The Verge", "v1", 1),
                post("m", "Meta", "m1", 1),
                post("m", "Meta", "m2", 2),
                post("a", "Ars", "a1", 1),
            ),
        )
        assertEquals(
            listOf("Meta" to 2, "Ars" to 1, "The Verge" to 1),
            groups.map { it.feedTitle to it.count },
        )
    }

    @Test
    fun `groupByFeed top title is newest by published date falling back to stored date`() {
        val groups = NewPosts.groupByFeed(
            listOf(
                post("m", "Meta", "older", 50, publishedAt = 10),
                post("m", "Meta", "newest", 40, publishedAt = 30),
                post("m", "Meta", "undated", 20),
            ),
        )
        assertEquals("newest", groups[0].topTitle)
        assertEquals(emptyList<FeedGroup>(), NewPosts.groupByFeed(emptyList()))
    }

    @Test
    fun `notificationText formats zero one and multiple feeds`() {
        assertNull(NewPosts.notificationText(emptyList()))
        assertNull(NewPosts.notificationText(listOf(FeedGroup("m", "Meta", 0, "x"))))

        assertEquals(
            NotificationCopy(title = "3 new posts from Meta", body = "Llama 5"),
            NewPosts.notificationText(listOf(FeedGroup("m", "Meta", 3, "Llama 5"))),
        )
        assertEquals(
            "1 new post from Meta",
            NewPosts.notificationText(listOf(FeedGroup("m", "Meta", 1, "Hi")))?.title,
        )
        assertEquals(
            NotificationCopy(title = "7 new posts", body = "Meta 4, The Verge 3"),
            NewPosts.notificationText(
                listOf(
                    FeedGroup("m", "Meta", 4, "a"),
                    FeedGroup("v", "The Verge", 3, "b"),
                ),
            ),
        )
        val five = listOf("A", "B", "C", "D", "E").map { FeedGroup(it, it, 1, it) }
        assertEquals(
            NotificationCopy(title = "5 new posts", body = "A 1, B 1, C 1, +2 more"),
            NewPosts.notificationText(five),
        )
    }
}
