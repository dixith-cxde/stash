package app.stash.bookmarks.domain.links

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkKindTest {
    private fun label(url: String) = LinkKindDetector.linkKindLabel(LinkKindDetector.linkKind(url))

    @Test
    fun `recognises app store listings`() {
        assertEquals(
            LinkKind.App(store = "Play Store", appId = "org.mozilla.firefox"),
            LinkKindDetector.linkKind("https://play.google.com/store/apps/details?id=org.mozilla.firefox&hl=en"),
        )
        assertEquals(
            LinkKind.App(store = "App Store", appId = "id904237743"),
            LinkKindDetector.linkKind("https://apps.apple.com/us/app/things-3/id904237743"),
        )
        assertEquals(
            LinkKind.App(store = "F-Droid", appId = "org.fdroid.fdroid"),
            LinkKindDetector.linkKind("https://f-droid.org/en/packages/org.fdroid.fdroid/"),
        )
        assertEquals("App · Play Store", label("https://play.google.com/store/apps/details?id=x"))
        assertEquals("link", LinkKindDetector.linkKind("https://play.google.com/store/books/details?id=1").kind)
    }

    @Test
    fun `recognises repositories on code forges`() {
        assertEquals(
            LinkKind.Repo(forge = "GitHub", owner = "facebook", name = "react"),
            LinkKindDetector.linkKind("https://github.com/facebook/react"),
        )
        assertEquals("Repo · expo/expo", label("https://www.github.com/expo/expo/tree/main/packages"))
        assertEquals("Repo · a/b", label("https://github.com/a/b.git"))
        assertEquals("Repo · group/sub/project", label("https://gitlab.com/group/sub/project/-/issues/3"))
        assertEquals("Repo · forgejo/forgejo", label("https://codeberg.org/forgejo/forgejo"))
        assertEquals("Repo · sircmpwn/aerc", label("https://git.sr.ht/~sircmpwn/aerc"))
    }

    @Test
    fun `does not mistake GitHub site pages or profiles for repos`() {
        assertEquals("link", LinkKindDetector.linkKind("https://github.com/topics/react").kind)
        assertEquals("link", LinkKindDetector.linkKind("https://github.com/features/actions").kind)
        assertEquals("link", LinkKindDetector.linkKind("https://github.com/torvalds").kind)
        assertEquals("link", LinkKindDetector.linkKind("https://gist.github.com/a/123").kind)
    }

    @Test
    fun `recognises packages`() {
        assertEquals("Package · @expo/vector-icons", label("https://www.npmjs.com/package/@expo/vector-icons"))
        assertEquals("Package · requests", label("https://pypi.org/project/requests/"))
        assertEquals("Package · serde", label("https://crates.io/crates/serde"))
    }

    @Test
    fun `recognises documentation by host and path`() {
        assertEquals("Docs · MDN", label("https://developer.mozilla.org/en-US/docs/Web/CSS/grid"))
        assertEquals("Docs · expo.dev", label("https://docs.expo.dev/versions/latest/"))
        assertEquals("Docs · android.com", label("https://developer.android.com/guide"))
        assertEquals("Docs · requests", label("https://requests.readthedocs.io/en/latest/"))
        assertEquals("Docs · nextjs.org", label("https://nextjs.org/docs/app"))
        assertEquals("Docs · react.dev", label("https://react.dev/reference/react/useState"))
        assertEquals("link", LinkKindDetector.linkKind("https://dev.to/someone/post").kind)
    }

    @Test
    fun `keeps YouTube as video and everything else as plain link`() {
        assertEquals("video", LinkKindDetector.linkKind("https://www.youtube.com/watch?v=dQw4w9WgXcQ").kind)
        assertEquals("video", LinkKindDetector.linkKind("https://youtu.be/dQw4w9WgXcQ").kind)
        assertEquals("link", LinkKindDetector.linkKind("https://www.theverge.com/2026/1/1/story").kind)
        assertNull(label("https://www.theverge.com/x"))
        assertEquals("link", LinkKindDetector.linkKind("not a url").kind)
        assertEquals("link", LinkKindDetector.linkKind(null).kind)
        assertEquals("link", LinkKindDetector.linkKind("ftp://github.com/a/b").kind)
    }
}
