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
        factory: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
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

        var currentVersion = queryUserVersion(db)

        // Upgrade path if opening an existing database created by Drizzle in the RN build:
        // Drizzle tracks applied migrations in `__drizzle_migrations` and leaves user_version = 0.
        if (currentVersion == 0 && tableExists(db, "__drizzle_migrations")) {
            currentVersion = queryScalarInt(db, "SELECT count(*) FROM `__drizzle_migrations`")
                .coerceIn(0, Migrations.SCHEMA_VERSION)
            if (currentVersion > 0) {
                db.execSQL("PRAGMA user_version = $currentVersion")
            }
        }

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
                db.execSQL("PRAGMA user_version = ${Migrations.SCHEMA_VERSION}")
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
            var hasFts5 = false
            db.query("PRAGMA compile_options").use { c ->
                while (c.moveToNext()) {
                    val opt = c.getString(0)
                    if (opt.equals("ENABLE_FTS5", ignoreCase = true)) {
                        hasFts5 = true
                        break
                    }
                }
            }
            // Also verify fts5vocab is usable if ENABLE_FTS5 is reported.
            if (hasFts5) {
                hasFts5 = try {
                    db.query("SELECT sqlite_compileoption_used('ENABLE_FTS5')").use { c ->
                        c.moveToFirst() && c.getInt(0) == 1
                    }
                } catch (_: Exception) {
                    hasFts5
                }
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
