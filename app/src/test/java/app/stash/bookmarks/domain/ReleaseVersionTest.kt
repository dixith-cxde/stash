package app.stash.bookmarks.domain.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    @Test
    fun `latestTag picks highest vX Y Z numerically`() {
        assertEquals(
            "v1.10.0",
            ReleaseVersion.latestTag(listOf("v1.0.9", "v1.0.10", "v1.2.1", "v1.10.0", "v1.9.3")),
        )
        assertEquals(
            "v1.2.0",
            ReleaseVersion.latestTag(listOf("nightly", "v2", "v1.2.3-beta", "1.5.0", "v1.2.0")),
        )
        assertNull(ReleaseVersion.latestTag(emptyList()))
    }

    @Test
    fun `nextVersion bumps minor major and honors skip release`() {
        assertEquals(
            NextVersionResult(version = "1.4.0", code = 1_004_000, skip = false),
            ReleaseVersion.nextVersion(latest = "v1.3.0", appVersion = "1.3.0"),
        )
        assertEquals("2.2.0", ReleaseVersion.nextVersion(latest = "v2.1.4", appVersion = "2.1.4").version)
        assertEquals(
            "2.0.0",
            ReleaseVersion.nextVersion(latest = "v1.5.0", appVersion = "1.5.0", messages = listOf("Redesign [major]")).version,
        )
        assertEquals(
            "2.0.0",
            ReleaseVersion.nextVersion(latest = "v1.5.0", appVersion = "1.5.0", bump = "major").version,
        )
        assertEquals("1.3.0", ReleaseVersion.nextVersion(latest = "v1.2.1", appVersion = "1.3.0").version)
        assertEquals("3.0.0", ReleaseVersion.nextVersion(latest = "v1.5.0", appVersion = "3.0.0").version)
        assertEquals("1.6.0", ReleaseVersion.nextVersion(latest = "v1.5.0", appVersion = "1.3.0").version)
        assertEquals("1.0.0", ReleaseVersion.nextVersion(latest = null, appVersion = "1.0.0").version)
        assertTrue(
            ReleaseVersion.nextVersion(
                latest = "v1.3.0",
                appVersion = "1.3.0",
                messages = listOf("Docs", "typo [skip release]"),
            ).skip,
        )
    }

    @Test
    fun `versionCode grows monotonically and beats legacy codes`() {
        val order = listOf(
            SemVer(1, 3, 0),
            SemVer(1, 4, 0),
            SemVer(1, 999, 0),
            SemVer(2, 0, 0),
            SemVer(2, 0, 1),
        )
        val codes = order.map { ReleaseVersion.versionCode(it) }
        assertEquals(codes.sorted(), codes)
        assertTrue(codes[0] > 17)
    }
}
