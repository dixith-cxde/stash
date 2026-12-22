package app.stash.bookmarks.data.db

import android.content.Context
import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import app.stash.bookmarks.data.repo.DbInvalidationBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable

/**
 * Lightweight SQL row cursor abstraction so repositories and migrations work identically against
 * Android's [SupportSQLiteDatabase] (with either framework or bundled factory) and test backends.
 */
interface SqlRow {
    fun getStringOrNull(index: Int): String?
    fun getLongOrNull(index: Int): Long?
    fun getIntOrNull(index: Int): Int?
    fun getDoubleOrNull(index: Int): Double?

    fun getString(index: Int): String = getStringOrNull(index) ?: ""
    fun getLong(index: Int): Long = getLongOrNull(index) ?: 0L
    fun getInt(index: Int): Int = getIntOrNull(index) ?: 0
    fun getDouble(index: Int): Double = getDoubleOrNull(index) ?: 0.0
    fun getBoolean(index: Int): Boolean = (getLongOrNull(index) ?: 0L) != 0L
}

data class SqlCapabilities(
    val sqliteVersion: String,
    val hasFts5: Boolean,
    val supportsUnixepochSubsec: Boolean,
    val supportsWindowFunctions: Boolean,
)

/**
 * Native SQLite database wrapper for Stash (`stash.db`).
 *
 * Uses [SupportSQLiteOpenHelper] / [SupportSQLiteDatabase] directly rather than Room entity DAOs
 * so the exact Drizzle SQL migrations (`0000_init`..`0006_folders`), FTS5 virtual tables +
 * triggers (`bookmarks_fts`, `highlights_fts`), `fts5vocab` tables (`bookmarks_vocab`,
 * `highlights_vocab`), `bm25(...)` ranking, and recursive CTEs work 1:1.
 *
 * Port of `src/db/client.ts` + `src/db/migrate.ts`.
 */
class StashDatabase(
    private val openHelper: SupportSQLiteOpenHelper,
    val invalidationBus: DbInvalidationBus = DbInvalidationBus(),
) : Closeable {

    constructor(
        context: Context,
        dbName: String? = Migrations.DB_FILE_NAME,
        // Bundled SQLite (FTS5 included): the platform build has no FTS5, and the RN database has FTS5 triggers.
        factory: SupportSQLiteOpenHelper.Factory = io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory(),
        invalidationBus: DbInvalidationBus = DbInvalidationBus(),
    ) : this(
        openHelper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(Callback())
                .build(),
        ),
        invalidationBus = invalidationBus,
    )

    private val migrateMutex = Mutex()
    @Volatile
    private var migrated = false
    @Volatile
    private var cachedCapabilities: SqlCapabilities? = null

    val capabilities: SqlCapabilities
        get() = cachedCapabilities ?: probeCapabilities(openHelper.writableDatabase).also {
            cachedCapabilities = it
        }

    /**
     * Brings the database schema up to date once per app process. Safe for concurrent calls from
     * app startup and background WorkManager workers (`src/db/migrate.ts#ensureMigrated`).
     */
    suspend fun ensureMigrated() {
        if (migrated) return
        migrateMutex.withLock {
            if (migrated) return
            withContext(Dispatchers.IO) {
                val db = openHelper.writableDatabase
                applyMigrationsIfNeeded(db)
                migrated = true
            }
        }
    }

    fun ensureMigratedSync() {
        if (migrated) return
        synchronized(this) {
            if (migrated) return
            val db = openHelper.writableDatabase
            applyMigrationsIfNeeded(db)
            migrated = true
        }
    }

    private fun applyMigrationsIfNeeded(db: SupportSQLiteDatabase) {
        val caps = probeCapabilities(db)
        cachedCapabilities = caps

        // Ensure kv table exists regardless of migration state.
        db.execSQL(Migrations.KV_TABLE_SQL)

        // The schema version lives in `kv`, not in PRAGMA user_version: the open helper stamps
        // user_version itself on first open (before this runs), which hid fresh installs and
        // RN databases from the checks below.
        var currentVersion = storedSchemaVersion(db) ?: when {
            // Database created by Drizzle in the RN build: one row per applied migration.
            tableExists(db, "__drizzle_migrations") ->
                queryScalarInt(db, "SELECT count(*) FROM `__drizzle_migrations`")
                    .coerceIn(0, Migrations.SCHEMA_VERSION)
            // Fresh install.
            !tableExists(db, "bookmarks") -> 0
            else -> queryUserVersion(db).coerceIn(0, Migrations.SCHEMA_VERSION)
        }
        android.util.Log.i("StashDatabase", "schema $currentVersion -> ${Migrations.SCHEMA_VERSION}, sqlite ${caps.sqliteVersion}, fts5=${caps.hasFts5}")

        if (currentVersion < Migrations.SCHEMA_VERSION) {
            db.beginTransaction()
            try {
                for (index in currentVersion until Migrations.SCHEMA_VERSION) {
                    val isFtsStep = index == 1 || index == 5
                    if (isFtsStep && !caps.hasFts5) {
                        continue
                    }
                    val statements = Migrations.ALL_MIGRATIONS[index]
                    for (stmt in statements) {
                        val sql = Migrations.adaptTimestampDefaults(stmt, caps.supportsUnixepochSubsec)
                        db.execSQL(sql)
                    }
                }
                db.execSQL(
                    "INSERT OR REPLACE INTO `kv` (`key`, `value`) VALUES (?, ?)",
                    arrayOf<Any?>(SCHEMA_KEY, Migrations.SCHEMA_VERSION.toString()),
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

        // A database made while FTS5 was unavailable has no search index: build it now, and fill
        // it from the rows already there.
        if (caps.hasFts5 && !tableExists(db, "bookmarks_fts")) {
            db.beginTransaction()
            try {
                for (stmt in Migrations.MIGRATION_0001_FTS + Migrations.MIGRATION_0005_SEARCH_VOCAB) {
                    db.execSQL(Migrations.adaptTimestampDefaults(stmt, caps.supportsUnixepochSubsec))
                }
                db.execSQL("INSERT INTO `bookmarks_fts`(`bookmarks_fts`) VALUES ('rebuild')")
                db.execSQL("INSERT INTO `highlights_fts`(`highlights_fts`) VALUES ('rebuild')")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    suspend fun <T> read(block: (SupportSQLiteDatabase) -> T): T =
        withContext(Dispatchers.IO) {
            ensureMigrated()
            block(openHelper.readableDatabase)
        }

    suspend fun <T> write(
        vararg changedTables: String,
        block: (SupportSQLiteDatabase) -> T,
    ): T = withContext(Dispatchers.IO) {
        ensureMigrated()
        val db = openHelper.writableDatabase
        val result = block(db)
        if (changedTables.isNotEmpty()) {
            invalidationBus.notifyTablesChanged(changedTables.toList())
        }
        result
    }

    suspend fun <T> writeTransaction(
        vararg changedTables: String,
        block: (SupportSQLiteDatabase) -> T,
    ): T = withContext(Dispatchers.IO) {
        ensureMigrated()
        val db = openHelper.writableDatabase
        db.beginTransaction()
        val result = try {
            val res = block(db)
            db.setTransactionSuccessful()
            res
        } finally {
            db.endTransaction()
        }
        if (changedTables.isNotEmpty()) {
            invalidationBus.notifyTablesChanged(changedTables.toList())
        }
        result
    }

    fun <T> queryList(
        db: SupportSQLiteDatabase,
        sql: String,
        args: List<Any?> = emptyList(),
        mapper: (SqlRow) -> T,
    ): List<T> {
        val bindArgs = args.toTypedArray()
        return db.query(sql, bindArgs).use { cursor ->
            val row = CursorSqlRow(cursor)
            val out = ArrayList<T>(cursor.count.coerceAtLeast(0))
            while (cursor.moveToNext()) {
                out.add(mapper(row))
            }
            out
        }
    }

    fun <T> queryFirstOrNull(
        db: SupportSQLiteDatabase,
        sql: String,
        args: List<Any?> = emptyList(),
        mapper: (SqlRow) -> T,
    ): T? {
        val bindArgs = args.toTypedArray()
        return db.query(sql, bindArgs).use { cursor ->
            if (cursor.moveToFirst()) mapper(CursorSqlRow(cursor)) else null
        }
    }

    fun exec(db: SupportSQLiteDatabase, sql: String, args: List<Any?> = emptyList()) {
        if (args.isEmpty()) {
            db.execSQL(sql)
        } else {
            db.execSQL(sql, args.toTypedArray())
        }
    }

    override fun close() {
        openHelper.close()
    }

    private class Callback : SupportSQLiteOpenHelper.Callback(1) {
        override fun onConfigure(db: SupportSQLiteDatabase) {
            db.enableWriteAheadLogging()
            db.setForeignKeyConstraintsEnabled(true)
        }

        override fun onCreate(db: SupportSQLiteDatabase) {
            // Actual schema creation is driven by ensureMigrated() so capabilities and
            // Drizzle upgrade detection run uniformly in a single place.
        }

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private class CursorSqlRow(private val cursor: Cursor) : SqlRow {
        override fun getStringOrNull(index: Int): String? =
            if (cursor.isNull(index)) null else cursor.getString(index)

        override fun getLongOrNull(index: Int): Long? =
            if (cursor.isNull(index)) null else cursor.getLong(index)

        override fun getIntOrNull(index: Int): Int? =
            if (cursor.isNull(index)) null else cursor.getInt(index)

        override fun getDoubleOrNull(index: Int): Double? =
            if (cursor.isNull(index)) null else cursor.getDouble(index)
    }

    companion object {
        fun newId(): String = java.util.UUID.randomUUID().toString()

        /**
         * The React Native app (expo-sqlite) kept its database in `files/SQLite/`; this app opens
         * it from `databases/`. Same package and signing key, so an update from the RN release
         * lands here with the old data on disk: move it (with its WAL and SHM files) before the
         * first open, so the update keeps the user's stash instead of starting empty.
         * Does nothing once `databases/stash.db` exists. Files and thumbs already share a layout.
         */
        fun adoptLegacyDatabase(context: Context, name: String = Migrations.DB_FILE_NAME) {
            val target = context.getDatabasePath(name)
            if (target.exists()) return
            val legacy = java.io.File(context.filesDir, "SQLite/$name")
            if (!legacy.exists()) return
            val suffixes = listOf("", "-wal", "-shm")
            runCatching {
                target.parentFile?.mkdirs()
                for (suffix in suffixes) {
                    val src = java.io.File(legacy.path + suffix)
                    if (src.exists()) src.copyTo(java.io.File(target.path + suffix), overwrite = true)
                }
                // Copy first, delete after: a crash mid-way leaves the old copy to retry from.
                for (suffix in suffixes) java.io.File(legacy.path + suffix).delete()
            }.onFailure {
                for (suffix in suffixes) java.io.File(target.path + suffix).delete()
            }
        }

        private const val SCHEMA_KEY = "kt_schema_version"

        private fun storedSchemaVersion(db: SupportSQLiteDatabase): Int? =
            db.query("SELECT `value` FROM `kv` WHERE `key` = ?", arrayOf(SCHEMA_KEY)).use { c ->
                if (c.moveToFirst()) c.getString(0)?.toIntOrNull() else null
            }

        private fun queryUserVersion(db: SupportSQLiteDatabase): Int =
            queryScalarInt(db, "PRAGMA user_version")

        private fun queryScalarInt(db: SupportSQLiteDatabase, sql: String): Int =
            db.query(sql).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

        private fun tableExists(db: SupportSQLiteDatabase, name: String): Boolean =
            db.query(
                "SELECT 1 FROM sqlite_master WHERE type='table' AND name = ? LIMIT 1",
                arrayOf(name),
            ).use { it.moveToFirst() }

        private fun probeCapabilities(db: SupportSQLiteDatabase): SqlCapabilities {
            val version = db.query("SELECT sqlite_version()").use { c ->
                if (c.moveToFirst()) c.getString(0) else "3.18.0"
            }
            // Ask SQLite directly: compile_options doesn't always list FTS5 even when it's built in.
            val hasFts5 = try {
                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS temp.`__fts5_probe` USING fts5(x)")
                db.execSQL("DROP TABLE IF EXISTS temp.`__fts5_probe`")
                true
            } catch (_: Exception) {
                false
            }
            return SqlCapabilities(
                sqliteVersion = version,
                hasFts5 = hasFts5,
                supportsUnixepochSubsec = Migrations.isVersionAtLeast(version, 3, 42, 0),
                supportsWindowFunctions = Migrations.isVersionAtLeast(version, 3, 25, 0),
            )
        }
    }
}
