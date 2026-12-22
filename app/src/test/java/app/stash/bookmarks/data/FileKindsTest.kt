package app.stash.bookmarks.data.files

import app.stash.bookmarks.data.model.BookmarkType
import app.stash.bookmarks.data.model.StashModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Port of `src/__tests__/file-kinds.test.ts`.
 */
class FileKindsTest {
    private fun utf8(s: String): ByteArray = s.toByteArray(Charsets.UTF_8)

    @Test
    fun `detects Markdown by extension even when shared as text plain`() {
        assertEquals(TextFileKind.MARKDOWN, FileKinds.textFileKind(FileLike(fileName = "README.md", mimeType = "text/plain")))
        assertEquals(TextFileKind.MARKDOWN, FileKinds.textFileKind(FileLike(fileName = "notes.markdown")))
        assertEquals(TextFileKind.MARKDOWN, FileKinds.textFileKind(FileLike(fileName = "x", mimeType = "text/markdown")))
    }

    @Test
    fun `detects plain text by mime or extension`() {
        assertEquals(TextFileKind.TEXT, FileKinds.textFileKind(FileLike(fileName = "a.txt")))
        assertEquals(TextFileKind.TEXT, FileKinds.textFileKind(FileLike(fileName = "server.log", mimeType = "application/octet-stream")))
        assertEquals(TextFileKind.TEXT, FileKinds.textFileKind(FileLike(fileName = "data.csv", mimeType = "text/csv")))
        assertEquals(TextFileKind.TEXT, FileKinds.textFileKind(FileLike(fileName = "package.json", mimeType = "application/json")))
        assertEquals(TextFileKind.TEXT, FileKinds.textFileKind(FileLike(fileName = "Dockerfile")))
        assertEquals(TextFileKind.TEXT, FileKinds.textFileKind(FileLike(mimeType = "text/x-python")))
    }

    @Test
    fun `leaves PDFs, images, HTML and binaries alone`() {
        assertNull(FileKinds.textFileKind(FileLike(fileName = "a.pdf", mimeType = "application/pdf")))
        assertNull(FileKinds.textFileKind(FileLike(fileName = "a.png", mimeType = "image/png")))
        assertNull(FileKinds.textFileKind(FileLike(fileName = "page.html", mimeType = "text/html")))
        assertNull(FileKinds.textFileKind(FileLike(fileName = "a.zip", mimeType = "application/zip")))
    }

    @Test
    fun `prefers the stored copy extension, then the title`() {
        assertEquals(
            TextFileKind.MARKDOWN,
            FileKinds.textFileKind(FileLike(filePath = "file:///docs/files/abc.md", title = "My notes")),
        )
        assertEquals(
            TextFileKind.TEXT,
            FileKinds.textFileKind(FileLike(filePath = "file:///docs/files/abc.bin", title = "log.txt")),
        )
    }

    @Test
    fun `labels and glyphs`() {
        assertEquals("Markdown", FileKinds.fileLabel(FileLike(fileName = "a.md")))
        assertEquals("Text", FileKinds.fileLabel(FileLike(fileName = "a.txt")))
        assertEquals(".csv", FileKinds.fileLabel(FileLike(fileName = "a.csv")))
        assertEquals(".zip", FileKinds.fileLabel(FileLike(fileName = "a.zip")))
        assertEquals("File", FileKinds.fileLabel(FileLike(filePath = "file:///x/abc.bin")))
        assertEquals("MD", FileKinds.fileGlyph(FileLike(fileName = "a.md")))
        assertEquals("JSON", FileKinds.fileGlyph(FileLike(fileName = "a.json")))
        assertEquals("txt", FileKinds.fileExt("/a/b/C.TXT"))
        assertEquals("md", FileKinds.extForMime("text/markdown; charset=utf-8"))
        assertEquals("jpg", FileKinds.extForMime("image/jpeg"))
        assertNull(FileKinds.extForMime("application/zip"))
    }

    @Test
    fun `maps text files to markdown and textfile cards`() {
        assertEquals(StashModel.CardKind.MARKDOWN, StashModel.cardKind(BookmarkType.FILE, filePath = "file:///f/1.md", title = "t"))
        assertEquals(StashModel.CardKind.TEXTFILE, StashModel.cardKind(BookmarkType.FILE, filePath = "file:///f/1.csv", title = "t"))
        assertEquals(StashModel.CardKind.FILE, StashModel.cardKind(BookmarkType.FILE, filePath = "file:///f/1.zip", title = "t"))
        assertEquals(StashModel.CardKind.TEXTFILE, StashModel.cardKind(BookmarkType.TEXT, filePath = "file:///f/1.txt", title = "t"))
        assertEquals(StashModel.CardKind.NOTE, StashModel.cardKind(BookmarkType.TEXT))
    }

    @Test
    fun `card labels and icons`() {
        assertEquals("Markdown", StashModel.kindLabel(BookmarkType.FILE, filePath = "file:///f/1.md", title = "t"))
        assertEquals("tableChart", StashModel.kindIcon(BookmarkType.FILE, filePath = "file:///f/1.csv", title = "t"))
        assertEquals("dataObject", StashModel.kindIcon(BookmarkType.FILE, filePath = "file:///f/1.json", title = "t"))
        assertEquals("textSnippet", StashModel.kindIcon(BookmarkType.FILE, filePath = "file:///f/1.txt", title = "t"))
        assertEquals("Repo · a/b", StashModel.kindLabel(BookmarkType.LINK, url = "https://github.com/a/b"))
        assertEquals("apps", StashModel.kindIcon(BookmarkType.LINK, url = "https://play.google.com/store/apps/details?id=x"))
        assertNull(StashModel.kindLabel(BookmarkType.LINK, url = "https://example.com/post"))
    }

    @Test
    fun `decodes UTF-8, drops a cut-off trailing sequence and the BOM`() {
        assertEquals("héllo — 世界 😀", FileKinds.decodeUtf8(utf8("héllo — 世界 😀")))
        val bytes = utf8("ab世")
        assertEquals("ab", FileKinds.decodeUtf8(bytes.copyOf(bytes.size - 1)))
        assertEquals("hi", FileKinds.decodeUtf8(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 0x68, 0x69)))
    }

    @Test
    fun `spots binary data`() {
        assertTrue(FileKinds.looksBinary(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00)))
        assertFalse(FileKinds.looksBinary(utf8("plain text")))
    }

    @Test
    fun `chunks text by lines and Markdown at blank lines outside code fences`() {
        val text = (0 until 130).joinToString("\n") { "line $it" }
        val parts = FileKinds.chunkText(text, 60)
        assertEquals(3, parts.size)
        assertEquals(text, parts.joinToString("\n"))

        val fence = "```\ncode\n\nmore code\n```"
        val md = listOf("# A", "para one", "", fence, "", "para two", "", "para three").joinToString("\n")
        val chunks = FileKinds.chunkMarkdown(md, 5)
        assertTrue(chunks.any { it.contains("code\n\nmore code") })
        assertTrue(chunks.all { Regex("```").findAll(it).count() % 2 == 0 })
        assertEquals(listOf(""), FileKinds.chunkMarkdown(""))
    }

    @Test
    fun `makes short previews`() {
        assertEquals("a\nb", FileKinds.headLines("a\r\nb\nc\nd", 2))
        assertEquals(
            "Title Some bold link text",
            FileKinds.markdownPlain("# Title\n\nSome **bold** [link](http://x) text\n\n```\ncode\n```"),
        )
    }
}
