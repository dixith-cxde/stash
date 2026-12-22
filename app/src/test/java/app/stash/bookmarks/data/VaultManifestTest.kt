package app.stash.bookmarks.data.vault

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Port of `src/__tests__/vault-manifest.test.ts`.
 */
class VaultManifestTest {
    private fun manifestJson(
        format: Int = 1,
        savedAt: String = "2026-12-05T10:00:00.000Z",
        dbName: String = "stash-data.json",
        filesJson: String = """{"files/a.pdf":{"size":10,"mtime":5}}""",
    ): String = """{
        "app": "stash",
        "format": $format,
        "savedAt": "$savedAt",
        "appVersion": "1.4.0",
        "schema": 6,
        "counts": {"items": 3, "highlights": 1, "feeds": 0},
        "db": {"name": "$dbName", "size": 1000},
        "files": $filesJson
    }"""

    @Test
    fun `reads a valid manifest`() {
        val m = VaultManifest.parseManifest(manifestJson())
        assertNotNull(m)
        assertEquals(VaultManifest.ManifestDb("stash-data.json", 1000L), m!!.db)
        assertEquals(VaultManifest.FileEntry(10L, 5L), m.files["files/a.pdf"])
        assertEquals(6, m.schema)
    }

    @Test
    fun `rejects other JSON, newer formats and bad database names`() {
        assertNull(VaultManifest.parseManifest("nope"))
        assertNull(VaultManifest.parseManifest("""{"app":"other"}"""))
        assertNull(VaultManifest.parseManifest(manifestJson(format = 2)))
        assertNull(VaultManifest.parseManifest(manifestJson(dbName = "../x.db")))
        assertNull(VaultManifest.parseManifest(manifestJson(savedAt = "yesterday")))
    }

    @Test
    fun `drops unsafe file keys and malformed entries`() {
        val m = VaultManifest.parseManifest(
            manifestJson(
                filesJson = """{
                    "files/ok.jpg": {"size": 1, "mtime": 1},
                    "files/../stash.db": {"size": 1, "mtime": 1},
                    "SQLite/stash.db": {"size": 1, "mtime": 1},
                    "thumbs/x.jpg": {"size": -1, "mtime": 1}
                }""",
            ),
        )
        assertEquals(listOf("files/ok.jpg"), m!!.files.keys.toList())
    }

    @Test
    fun `isSafeEntryKey validates path safety`() {
        val cases = listOf(
            "files/0b6c-1.pdf" to true,
            "thumbs/abc.jpg" to true,
            "files/.hidden" to false,
            "files/a/b.pdf" to false,
            "files/.." to false,
            "other/a.pdf" to false,
            "a.pdf" to false,
        )
        for ((key, expected) in cases) {
            assertEquals("Expected $key -> $expected", expected, VaultManifest.isSafeEntryKey(key))
        }
    }

    @Test
    fun `diffFiles copies everything on first backup`() {
        val local = mapOf(
            "files/a.pdf" to VaultManifest.FileEntry(10, 5),
            "files/b.png" to VaultManifest.FileEntry(20, 9),
            "thumbs/a.jpg" to VaultManifest.FileEntry(3, 5),
        )
        val d = VaultManifest.diffFiles(local, emptyMap(), emptySet())
        assertEquals(listOf("files/a.pdf", "files/b.png", "thumbs/a.jpg"), d.copy)
        assertEquals(emptyList<String>(), d.remove)
        assertEquals(local, d.next)
    }

    @Test
    fun `diffFiles copies only new or changed files and removes deleted ones`() {
        val local = mapOf(
            "files/a.pdf" to VaultManifest.FileEntry(10, 5),
            "files/b.png" to VaultManifest.FileEntry(20, 9),
            "thumbs/a.jpg" to VaultManifest.FileEntry(3, 5),
        )
        val recorded = mapOf(
            "files/a.pdf" to VaultManifest.FileEntry(10, 5),
            "files/b.png" to VaultManifest.FileEntry(20, 4),
            "files/gone.pdf" to VaultManifest.FileEntry(1, 1),
        )
        val present = setOf("files/a.pdf", "files/b.png", "files/gone.pdf")
        val d = VaultManifest.diffFiles(local, recorded, present)
        assertEquals(listOf("files/b.png", "thumbs/a.jpg"), d.copy)
        assertEquals(listOf("files/gone.pdf"), d.remove)
    }

    @Test
    fun `diffFiles copies again a file deleted from the backup folder`() {
        val d = VaultManifest.diffFiles(
            mapOf("files/a.pdf" to VaultManifest.FileEntry(10, 5)),
            mapOf("files/a.pdf" to VaultManifest.FileEntry(10, 5)),
            emptySet(),
        )
        assertEquals(listOf("files/a.pdf"), d.copy)
    }

    @Test
    fun `diffFiles never removes things that are not Stash files`() {
        val d = VaultManifest.diffFiles(emptyMap(), emptyMap(), setOf("files/a.pdf", "files/.nomedia"))
        assertEquals(listOf("files/a.pdf"), d.remove)
    }

    @Test
    fun `restoreList brings back missing or different-sized files`() {
        val backup = mapOf(
            "files/a.pdf" to VaultManifest.FileEntry(10, 1),
            "files/b.pdf" to VaultManifest.FileEntry(5, 1),
            "thumbs/c.jpg" to VaultManifest.FileEntry(2, 1),
            "files/lost.pdf" to VaultManifest.FileEntry(1, 1),
        )
        val present = setOf("files/a.pdf", "files/b.pdf", "thumbs/c.jpg")
        val local = mapOf("files/a.pdf" to 10L, "files/b.pdf" to 4L)
        assertEquals(listOf("files/b.pdf", "thumbs/c.jpg"), VaultManifest.restoreList(backup, present, local))
    }

    @Test
    fun `rebasePath moves own files under current folders and ignores others`() {
        val roots = mapOf(
            VaultManifest.FileFolder.FILES to "file:///data/user/0/app/files/files/",
            VaultManifest.FileFolder.THUMBS to "file:///data/user/0/app/files/thumbs",
        )
        assertEquals(
            "file:///data/user/0/app/files/files/a.pdf",
            VaultManifest.rebasePath("file:///data/user/10/app/files/files/a.pdf", roots),
        )
        assertEquals(
            "file:///data/user/0/app/files/thumbs/a.jpg",
            VaultManifest.rebasePath("file:///old/thumbs/a.jpg", roots),
        )
        assertNull(VaultManifest.rebasePath(null, roots))
        assertNull(VaultManifest.rebasePath("https://x.test/files/a.pdf", roots))
        assertNull(VaultManifest.rebasePath("file:///data/SQLite/stash.db", roots))
        assertNull(VaultManifest.rebasePath("file:///x/files/..", roots))
    }

    @Test
    fun `pickSettings keeps only appearance and reading preferences`() {
        val persisted = """{"state":{"themeMode":"dark","readerMode":false,"seedColor":null,"appLock":true,"onboarded":true,"setThemeMode":1},"version":0}"""
        assertEquals(
            mapOf(
                "themeMode" to JsonPrimitive("dark"),
                "readerMode" to JsonPrimitive(false),
                "seedColor" to JsonNull,
            ),
            VaultManifest.pickSettings(persisted),
        )
        assertNull(VaultManifest.pickSettings(null))
        assertNull(VaultManifest.pickSettings("{"))
        assertNull(VaultManifest.pickSettings("""{"state":{"appLock":true}}"""))
    }

    @Test
    fun `nextBackupDelay respects quiet, maxWait, and minGap`() {
        assertEquals(30_000L, VaultManifest.nextBackupDelay(0L, 0L, 30_000L, 120_000L, null, 60_000L))
        assertEquals(10_000L, VaultManifest.nextBackupDelay(0L, 110_000L, 30_000L, 120_000L, null, 60_000L))
        assertEquals(50_000L, VaultManifest.nextBackupDelay(0L, 0L, 30_000L, 120_000L, -10_000L, 60_000L))
    }

    @Test
    fun `describeCounts and backupSize summarise a backup`() {
        val m = VaultManifest.parseManifest(manifestJson())!!
        assertEquals("3 items · 1 highlight", VaultManifest.describeCounts(m.counts))
        assertEquals(1010L, VaultManifest.backupSize(m))
    }

    @Test
    fun `folderLabel formats SAF tree URIs`() {
        assertEquals(
            "Documents/Stash",
            VaultManifest.folderLabel("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FStash"),
        )
        assertEquals(
            "Phone storage",
            VaultManifest.folderLabel("content://com.android.externalstorage.documents/tree/primary%3A"),
        )
        assertEquals("", VaultManifest.folderLabel(null))
    }
}
