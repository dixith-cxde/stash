package app.stash.bookmarks.data.vault

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.stash.bookmarks.data.backup.BackupManager
import app.stash.bookmarks.data.db.Migrations
import app.stash.bookmarks.data.files.FileStorage
import app.stash.bookmarks.data.repo.StashRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.Instant

/**
 * Bridge between [VaultManager] and persisted app settings (`SettingsStore`).
 */
interface VaultSettingsBridge {
    val vaultOn: Boolean
    val vaultUri: String?
    val vaultSavedAt: Long?
    val appVersion: String

    fun setVaultOn(on: Boolean)
    fun setVaultUri(uri: String?)
    fun setVaultSavedAt(at: Long?)
    fun exportRestorableSettings(): Map<String, JsonElement>?
    fun applyRestorableSettings(settings: Map<String, JsonElement>)
}

/**
 * Incremental SAF backup/restore into `<picked-folder>/Stash backup`.
 * Port of `src/features/vault/vault.ts`.
 */
class VaultManager(
    private val context: Context,
    private val repo: StashRepository,
    private val fileStorage: FileStorage,
    private val backupManager: BackupManager,
    private val settings: VaultSettingsBridge,
) {
    enum class BusyMode {
        SAVING,
        RESTORING,
    }

    data class VaultState(
        val busy: BusyMode? = null,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(VaultState())
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val backupMutex = Mutex()
    @Volatile
    private var runAgain = false
    private val json = Json { ignoreUnknownKeys = true }

    /** Saves a backup now (incremental). Safe to call concurrently: coalesces into one trailing run. */
    suspend fun backupNow() {
        if (backupMutex.isLocked) {
            runAgain = true
            backupMutex.withLock { }
            return
        }
        backupMutex.withLock {
            do {
                runAgain = false
                saveOnce()
            } while (runAgain)
        }
    }

    private suspend fun saveOnce() {
        val uri = settings.vaultUri
        if (!settings.vaultOn || uri.isNullOrBlank()) return
        _state.value = _state.value.copy(busy = BusyMode.SAVING)
        try {
            val root = withContext(Dispatchers.IO) { vaultRoot(uri, create = true) }
                ?: throw IllegalStateException("Cannot access backup folder")
            val prev = withContext(Dispatchers.IO) { readManifest(root) }
            val data = backupManager.dumpTables()

            // Never replace a backup that has items with an empty stash.
            if (prev != null && prev.counts.items > 0 && data.bookmarks.isEmpty() && data.highlights.isEmpty()) {
                _state.value = VaultState(
                    busy = null,
                    error = "This folder has a backup with ${prev.counts.items} items. Restore it first, or choose another folder.",
                )
                return
            }

            withContext(Dispatchers.IO) {
                val local = localIndex()
                val plan = VaultManifest.diffFiles(local, prev?.files.orEmpty(), presentKeys(root))
                val next = plan.next.toMutableMap()
                val remoteDirs = mapOf(
                    VaultManifest.FileFolder.FILES to ensureSubdir(root, VaultManifest.FileFolder.FILES.dirName),
                    VaultManifest.FileFolder.THUMBS to ensureSubdir(root, VaultManifest.FileFolder.THUMBS.dirName),
                )

                for (key in plan.copy) {
                    val (folder, name) = VaultManifest.splitKey(key)
                    val src = File(localDir(folder), name)
                    if (!src.exists()) {
                        next.remove(key)
                        continue
                    }
                    try {
                        copyLocalIntoSaf(src, remoteDirs.getValue(folder))
                    } catch (_: Exception) {
                        next.remove(key)
                    }
                }

                for (key in plan.remove) {
                    val (folder, name) = VaultManifest.splitKey(key)
                    remoteDirs.getValue(folder).findFile(name)?.delete()
                }

                val dataJson = json.encodeToString(BackupManager.BackupDump.serializer(), data)
                writeTextAtomic(root, VaultManifest.DB_NAME, dataJson)

                val manifest = VaultManifest.Manifest(
                    app = VaultManifest.VAULT_APP,
                    format = VaultManifest.VAULT_FORMAT,
                    savedAt = Instant.now().toString(),
                    appVersion = settings.appVersion,
                    schema = Migrations.SCHEMA_VERSION,
                    counts = VaultManifest.ManifestCounts(
                        items = data.bookmarks.size,
                        highlights = data.highlights.size,
                        feeds = data.feeds.size,
                    ),
                    db = VaultManifest.ManifestDb(
                        name = VaultManifest.DB_NAME,
                        size = dataJson.toByteArray(Charsets.UTF_8).size.toLong(),
                    ),
                    files = next,
                    settings = settings.exportRestorableSettings(),
                )
                // Written last so an interrupted backup keeps the previous complete manifest.
                writeTextAtomic(root, VaultManifest.MANIFEST_NAME, VaultManifest.encodeManifest(manifest))
            }

            settings.setVaultSavedAt(System.currentTimeMillis())
            _state.value = VaultState(busy = null, error = null)
        } catch (e: Exception) {
            _state.value = VaultState(busy = null, error = errorText(e))
        }
    }

    /** Inspects a user-picked SAF tree URI (taking persistable R/W permissions) for an existing backup. */
    suspend fun inspectPickedFolder(treeUri: Uri): Pair<String, VaultManifest.Manifest?> =
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: Exception) {
                // Provider may not support persistable grants or already granted.
            }
            val uriString = treeUri.toString()
            val root = vaultRoot(uriString, create = false)
            val manifest = root?.let { readManifest(it) }
            uriString to manifest
        }

    /** Saves the folder as the backup place and starts an immediate backup. */
    suspend fun setBackupFolder(uri: String) {
        settings.setVaultUri(uri)
        settings.setVaultOn(true)
        _state.value = _state.value.copy(error = null)
        backupNow()
    }

    /**
     * Restores the backup in [uri] into this stash: files first (so items find them), then
     * rows (existing items stay as they are), then appearance settings. Returns the number
     * of bookmark items in the backup.
     */
    suspend fun restoreFrom(uri: String): Int {
        val (root, manifest) = withContext(Dispatchers.IO) {
            val r = vaultRoot(uri, create = false)
            val m = r?.let { readManifest(it) }
            r to m
        }
        if (root == null || manifest == null) {
            throw IllegalStateException("There's no Stash backup in that folder.")
        }
        if (manifest.schema > Migrations.SCHEMA_VERSION) {
            throw IllegalStateException("This backup is from a newer Stash. Update the app first.")
        }

        _state.value = _state.value.copy(busy = BusyMode.RESTORING)
        return try {
            val dataJsonObj = withContext(Dispatchers.IO) {
                val localSizes = localIndex().mapValues { it.value.size }
                val toRestore = VaultManifest.restoreList(manifest.files, presentKeys(root), localSizes)
                for (key in toRestore) {
                    val (folder, name) = VaultManifest.splitKey(key)
                    val remoteDir = root.findFile(folder.dirName)?.takeIf { it.isDirectory } ?: continue
                    val src = remoteDir.findFile(name)?.takeIf { it.isFile } ?: continue
                    try {
                        copySafIntoLocal(src, localDir(folder), name)
                    } catch (_: Exception) {
                        // Best effort per file.
                    }
                }

                val dataFile = readable(root, VaultManifest.DB_NAME)
                    ?: throw IllegalStateException("The backup is missing its data file.")
                val text = readDocumentText(dataFile)
                json.parseToJsonElement(text) as? JsonObject
                    ?: throw IllegalStateException("The backup data file is malformed.")
            }

            val roots = mapOf(
                VaultManifest.FileFolder.FILES to FileStorage.toFileUri(fileStorage.filesDir()),
                VaultManifest.FileFolder.THUMBS to FileStorage.toFileUri(fileStorage.thumbsDir()),
            )
            val rebased = rebaseBackupBookmarks(dataJsonObj, roots)
            val count = backupManager.importData(rebased)
            manifest.settings?.let { settings.applyRestorableSettings(it) }
            repo.invalidationBus.invalidateQueries()
            count
        } finally {
            _state.value = _state.value.copy(busy = null)
        }
    }

    private fun rebaseBackupBookmarks(root: JsonObject, roots: Map<VaultManifest.FileFolder, String>): JsonObject {
        val rawBookmarks = root["bookmarks"] as? JsonArray ?: return root
        val mapped = JsonArray(
            rawBookmarks.map { el ->
                val obj = el as? JsonObject ?: return@map el
                buildJsonObject {
                    for ((k, v) in obj) {
                        when (k) {
                            "filePath", "thumbPath" -> {
                                val rawPath = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                                val rebased = VaultManifest.rebasePath(rawPath, roots)
                                if (rebased != null) put(k, JsonPrimitive(rebased))
                            }
                            else -> put(k, v)
                        }
                    }
                }
            },
        )
        return buildJsonObject {
            for ((k, v) in root) {
                if (k == "bookmarks") put("bookmarks", mapped) else put(k, v)
            }
        }
    }

    /* ---------------------------- SAF Helpers ---------------------------- */

    private fun localDir(folder: VaultManifest.FileFolder): File = when (folder) {
        VaultManifest.FileFolder.FILES -> fileStorage.filesDir()
        VaultManifest.FileFolder.THUMBS -> fileStorage.thumbsDir()
    }

    private fun localIndex(): Map<String, VaultManifest.FileEntry> {
        val out = LinkedHashMap<String, VaultManifest.FileEntry>()
        for (folder in VaultManifest.FILE_FOLDERS) {
            val dir = localDir(folder)
            val children = dir.listFiles() ?: continue
            for (f in children) {
                if (!f.isFile) continue
                out[VaultManifest.entryKey(folder, f.name)] = VaultManifest.FileEntry(
                    size = f.length(),
                    mtime = f.lastModified(),
                )
            }
        }
        return out
    }

    private fun vaultRoot(uriString: String, create: Boolean): DocumentFile? {
        val picked = DocumentFile.fromTreeUri(context, Uri.parse(uriString)) ?: return null
        if (picked.name == VaultManifest.VAULT_DIR_NAME || readable(picked, VaultManifest.MANIFEST_NAME) != null) {
            return picked
        }
        val existing = picked.findFile(VaultManifest.VAULT_DIR_NAME)
        if (existing != null && existing.isDirectory) return existing
        return if (create) picked.createDirectory(VaultManifest.VAULT_DIR_NAME) else null
    }

    private fun ensureSubdir(dir: DocumentFile, name: String): DocumentFile {
        val existing = dir.findFile(name)
        if (existing != null && existing.isDirectory) return existing
        return dir.createDirectory(name)
            ?: throw IllegalStateException("Couldn't create folder $name in backup directory")
    }

    private fun presentKeys(root: DocumentFile): Set<String> {
        val keys = HashSet<String>()
        for (folder in VaultManifest.FILE_FOLDERS) {
            val sub = root.findFile(folder.dirName)?.takeIf { it.isDirectory } ?: continue
            for (child in sub.listFiles()) {
                if (child.isFile) {
                    val name = child.name ?: continue
                    keys.add(VaultManifest.entryKey(folder, name))
                }
            }
        }
        return keys
    }

    private fun pendingName(name: String): String = "next-$name"

    private fun readable(dir: DocumentFile, name: String): DocumentFile? {
        val direct = dir.findFile(name)?.takeIf { it.isFile }
        if (direct != null) return direct
        return dir.findFile(pendingName(name))?.takeIf { it.isFile }
    }

    private fun readManifest(root: DocumentFile): VaultManifest.Manifest? {
        val f = readable(root, VaultManifest.MANIFEST_NAME) ?: return null
        return try {
            VaultManifest.parseManifest(readDocumentText(f))
        } catch (_: Exception) {
            null
        }
    }

    private fun readDocumentText(doc: DocumentFile): String =
        context.contentResolver.openInputStream(doc.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: throw IllegalStateException("Unable to read ${doc.name}")

    private fun writeDocumentText(doc: DocumentFile, text: String) {
        context.contentResolver.openOutputStream(doc.uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
            it.write(text)
        } ?: throw IllegalStateException("Unable to write ${doc.name}")
    }

    private fun writeTextAtomic(dir: DocumentFile, name: String, text: String) {
        val tmpName = pendingName(name)
        dir.findFile(tmpName)?.delete()
        val tmp = dir.createFile("application/json", tmpName)
            ?: throw IllegalStateException("Unable to create $tmpName")
        writeDocumentText(tmp, text)
        dir.findFile(name)?.delete()
        val renamed = try {
            tmp.renameTo(name)
        } catch (_: Exception) {
            false
        }
        if (!renamed) {
            val direct = dir.createFile("application/json", name)
                ?: throw IllegalStateException("Unable to create $name")
            writeDocumentText(direct, text)
            tmp.delete()
        }
    }

    private fun copyLocalIntoSaf(src: File, dir: DocumentFile) {
        val old = dir.findFile(src.name)?.takeIf { it.isFile }
        val asideName = "${src.name}.replaced"
        var aside: DocumentFile? = null
        if (old != null) {
            dir.findFile(asideName)?.delete()
            val renamed = try {
                old.renameTo(asideName)
            } catch (_: Exception) {
                false
            }
            if (renamed) aside = old else old.delete()
        }
        try {
            dir.findFile(src.name)?.delete()
            val dest = dir.createFile("application/octet-stream", src.name)
                ?: throw IllegalStateException("Couldn't create ${src.name} in backup")
            FileInputStream(src).use { input ->
                context.contentResolver.openOutputStream(dest.uri, "w")?.use { output ->
                    input.copyTo(output)
                } ?: throw IllegalStateException("Couldn't open ${src.name} for writing")
            }
            aside?.delete()
        } catch (e: Exception) {
            if (aside != null && dir.findFile(src.name) == null) {
                try {
                    aside.renameTo(src.name)
                } catch (_: Exception) {
                    // ignore
                }
            }
            throw e
        }
    }

    private fun copySafIntoLocal(src: DocumentFile, destDir: File, name: String) {
        val target = File(destDir, name)
        val tmp = File(destDir, pendingName(name))
        if (tmp.exists()) tmp.delete()
        try {
            context.contentResolver.openInputStream(src.uri)?.use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("Couldn't open ${src.name}")
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: Exception) {
            if (tmp.exists()) tmp.delete()
            throw e
        }
    }

    private fun errorText(e: Throwable): String {
        val msg = e.toString() + " " + (e.message ?: "")
        return if (PERMISSION_ERR_RE.containsMatchIn(msg)) {
            "Stash can't write to the backup folder any more. Choose it again."
        } else {
            "Couldn't save the backup. Stash will try again after the next change."
        }
    }

    companion object {
        private val PERMISSION_ERR_RE = Regex("permission|security|denied", RegexOption.IGNORE_CASE)
    }
}
