package app.stash.bookmarks.data.vault

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLDecoder
import java.text.NumberFormat
import java.time.Instant
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Pure parts of the backup folder ("vault"): the manifest format, which files to copy or
 * remove, path rebasing after a reinstall, and the settings that travel with a backup.
 * Port of `src/features/vault/manifest.ts`.
 */
object VaultManifest {
    const val VAULT_APP = "stash"
    const val VAULT_FORMAT = 1
    const val MANIFEST_NAME = "stash-backup.json"
    const val VAULT_DIR_NAME = "Stash backup"
    const val DB_NAME = "stash-data.json"

    enum class FileFolder(val dirName: String) {
        FILES("files"),
        THUMBS("thumbs"),
    }

    val FILE_FOLDERS: List<FileFolder> = FileFolder.entries

    @Serializable
    data class FileEntry(
        val size: Long,
        val mtime: Long,
    )

    @Serializable
    data class ManifestCounts(
        val items: Int = 0,
        val highlights: Int = 0,
        val feeds: Int = 0,
    )

    @Serializable
    data class ManifestDb(
        val name: String,
        val size: Long,
    )

    @Serializable
    data class Manifest(
        val app: String = VAULT_APP,
        val format: Int = VAULT_FORMAT,
        val savedAt: String,
        val appVersion: String = "",
        val schema: Int = 0,
        val counts: ManifestCounts = ManifestCounts(),
        val db: ManifestDb,
        val files: Map<String, FileEntry> = emptyMap(),
        val settings: Map<String, JsonElement>? = null,
    )

    data class FileDiff(
        val copy: List<String>,
        val remove: List<String>,
        val next: Map<String, FileEntry>,
    )

    val RESTORABLE_SETTINGS: List<String> = listOf(
        "colorSource",
        "seedColor",
        "themeMode",
        "homeLayout",
        "readerMode",
    )

    private val SAFE_NAME_RE = Regex("""^[A-Za-z0-9][A-Za-z0-9._ -]{0,199}$""")
    private val REBASE_RE = Regex("""/(files|thumbs)/([^/]+)$""")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun isSafeEntryKey(key: String): Boolean {
        val slash = key.indexOf('/')
        if (slash < 0) return false
        val folder = key.substring(0, slash)
        val name = key.substring(slash + 1)
        if (folder != FileFolder.FILES.dirName && folder != FileFolder.THUMBS.dirName) return false
        return SAFE_NAME_RE.matches(name) && !name.contains("..")
    }

    fun entryKey(folder: FileFolder, name: String): String = "${folder.dirName}/$name"

    fun splitKey(key: String): Pair<FileFolder, String> {
        val i = key.indexOf('/')
        val folderName = key.substring(0, i)
        val folder = FileFolder.entries.first { it.dirName == folderName }
        return folder to key.substring(i + 1)
    }

    fun parseManifest(text: String): Manifest? {
        val raw = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return null

        val app = (raw["app"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        val format = raw["format"].nonNegInt()
        if (app != VAULT_APP || format == null || format > VAULT_FORMAT) return null

        val savedAt = (raw["savedAt"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
        try {
            Instant.parse(savedAt)
        } catch (_: Exception) {
            return null
        }

        val dbObj = raw["db"] as? JsonObject ?: return null
        val dbName = (dbObj["name"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
        if (dbName != DB_NAME) return null
        val dbSize = dbObj["size"].nonNegLong() ?: 0L

        val files = LinkedHashMap<String, FileEntry>()
        val filesObj = raw["files"] as? JsonObject
        if (filesObj != null) {
            for ((k, v) in filesObj) {
                if (!isSafeEntryKey(k)) continue
                val entryObj = v as? JsonObject ?: continue
                val size = entryObj["size"].nonNegLong() ?: continue
                val mtime = entryObj["mtime"].nonNegLong() ?: continue
                files[k] = FileEntry(size = size, mtime = mtime)
            }
        }

        val countsObj = raw["counts"] as? JsonObject
        val counts = ManifestCounts(
            items = countsObj?.get("items").nonNegInt() ?: 0,
            highlights = countsObj?.get("highlights").nonNegInt() ?: 0,
            feeds = countsObj?.get("feeds").nonNegInt() ?: 0,
        )

        val settingsObj = raw["settings"] as? JsonObject
        val settings = settingsObj?.toMap()

        return Manifest(
            app = VAULT_APP,
            format = format,
            savedAt = savedAt,
            appVersion = (raw["appVersion"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: "",
            schema = raw["schema"].nonNegInt() ?: 0,
            counts = counts,
            db = ManifestDb(name = dbName, size = dbSize),
            files = files,
            settings = settings,
        )
    }

    fun encodeManifest(manifest: Manifest): String =
        json.encodeToString(Manifest.serializer(), manifest)

    fun diffFiles(
        local: Map<String, FileEntry>,
        recorded: Map<String, FileEntry>,
        present: Set<String>,
    ): FileDiff {
        val copy = mutableListOf<String>()
        val next = LinkedHashMap<String, FileEntry>()
        for ((key, cur) in local) {
            if (!isSafeEntryKey(key)) continue
            val was = recorded[key]
            val same = was != null && key in present && was.size == cur.size && was.mtime >= cur.mtime
            if (!same) copy.add(key)
            next[key] = cur
        }
        val remove = present.filter { it !in local && isSafeEntryKey(it) }.sorted()
        return FileDiff(copy = copy.sorted(), remove = remove, next = next)
    }

    fun restoreList(
        backup: Map<String, FileEntry>,
        present: Set<String>,
        localSizes: Map<String, Long>,
    ): List<String> =
        backup.keys
            .filter { key -> isSafeEntryKey(key) && key in present && localSizes[key] != backup[key]?.size }
            .sorted()

    fun rebasePath(uri: String?, roots: Map<FileFolder, String>): String? {
        if (uri == null || !uri.startsWith("file://")) return null
        val m = REBASE_RE.find(uri) ?: return null
        val folderName = m.groupValues[1]
        val rawName = m.groupValues[2]
        val decodedName = try {
            URLDecoder.decode(rawName.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            return null
        }
        val key = "$folderName/$decodedName"
        if (!isSafeEntryKey(key)) return null
        val folder = FileFolder.entries.first { it.dirName == folderName }
        val root = (roots[folder] ?: return null).trimEnd('/') + "/"
        return root + rawName
    }

    fun pickSettings(persisted: String?): Map<String, JsonElement>? {
        if (persisted.isNullOrEmpty()) return null
        val parsed = try {
            json.parseToJsonElement(persisted) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return null
        val state = parsed["state"] as? JsonObject ?: return null
        val out = LinkedHashMap<String, JsonElement>()
        for (k in RESTORABLE_SETTINGS) {
            val v = state[k] ?: continue
            when (v) {
                is JsonNull -> out[k] = JsonNull
                is JsonPrimitive -> {
                    if (v.isString || v.booleanOrNull != null) {
                        out[k] = v
                    }
                }
                is JsonArray, is JsonObject -> Unit
            }
        }
        return out.ifEmpty { null }
    }

    fun nextBackupDelay(
        firstChangeAt: Long,
        now: Long,
        quiet: Long,
        maxWait: Long,
        lastSavedAt: Long?,
        minGap: Long,
    ): Long {
        val byQuiet = quiet
        val byMax = max(0L, firstChangeAt + maxWait - now)
        val byGap = if (lastSavedAt == null) 0L else max(0L, lastSavedAt + minGap - now)
        return max(min(byQuiet, byMax), byGap)
    }

    fun describeCounts(c: ManifestCounts): String {
        val nf = NumberFormat.getNumberInstance(Locale.US)
        fun p(n: Int, one: String): String = "${nf.format(n)} ${if (n == 1) one else "${one}s"}"
        val parts = mutableListOf(p(c.items, "item"))
        if (c.highlights > 0) parts.add(p(c.highlights, "highlight"))
        if (c.feeds > 0) parts.add(p(c.feeds, "feed"))
        return parts.joinToString(" · ")
    }

    fun backupSize(m: Manifest): Long = m.db.size + m.files.values.sumOf { it.size }

    fun folderLabel(uri: String?): String {
        if (uri.isNullOrEmpty()) return ""
        val afterTree = uri.split("/tree/").getOrNull(1)
        val tree = afterTree?.split("/document/")?.getOrNull(0)
        if (tree == null) {
            val tail = uri.substringAfterLast('/')
            return decodeUrl(tail)
        }
        val id = decodeUrl(tree)
        val path = if (':' in id) id.substringAfter(':') else id
        return path.ifEmpty { "Phone storage" }
    }

    private fun decodeUrl(s: String): String = try {
        URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        s
    }

    private fun JsonElement?.nonNegLong(): Long? {
        val p = this as? JsonPrimitive ?: return null
        if (p.isString) return null
        val l = p.longOrNull
        if (l != null) return if (l >= 0L) l else null
        val d = p.doubleOrNull ?: return null
        return if (d.isFinite() && d >= 0.0) d.toLong() else null
    }

    private fun JsonElement?.nonNegInt(): Int? {
        val p = this as? JsonPrimitive ?: return null
        if (p.isString) return null
        val i = p.intOrNull
        if (i != null) return if (i >= 0) i else null
        val d = p.doubleOrNull ?: return null
        return if (d.isFinite() && d >= 0.0) d.toInt() else null
    }
}
