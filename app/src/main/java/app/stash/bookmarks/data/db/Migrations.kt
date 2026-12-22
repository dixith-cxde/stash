package app.stash.bookmarks.data.db

/**
 * Exact SQL migrations ported 1:1 from `drizzle/0000_init.sql` .. `0006_folders.sql`,
 * plus the `kv` table used by local key-value state (`stash.feedsSeenAt`, etc.).
 *
 * SQLite compatibility notes for Android API 26+ (minSdk = 26):
 * - Android's framework SQLite on API 26..33 ships SQLite 3.18..3.32 without `unixepoch('subsec')`
 *   (added in SQLite 3.42.0) and commonly without `SQLITE_ENABLE_FTS5` (enabled in bundled
 *   SQLite drivers such as `androidx.sqlite:sqlite-bundled` or `expo-sqlite`).
 * - [adaptTimestampDefaults] preserves `(unixepoch('subsec') * 1000)` when SQLite >= 3.42.0 and
 *   translates it to `(CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER))` on older
 *   system SQLite builds.
 * - FTS5 migrations (0001 and 0005) run verbatim when `ENABLE_FTS5` is available; otherwise
 *   [StashDatabase] records `hasFts5 = false` and [app.stash.bookmarks.data.repo.StashRepository]
 *   uses SQL `LIKE` fallback so API 26+ devices without bundled SQLite never crash.
 */
object Migrations {
    /** Matches `drizzle/meta/_journal.json` entries count (0000..0006). */
    const val SCHEMA_VERSION: Int = 7

    const val DB_FILE_NAME: String = "stash.db"

    private const val UNIXEPOCH_SUBSEC_EXPR = "(unixepoch('subsec') * 1000)"
    private const val JULIANDAY_EPOCH_MS_EXPR = "(CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER))"

    val KV_TABLE_SQL: String = """
        CREATE TABLE IF NOT EXISTS `kv` (
            `key` text PRIMARY KEY NOT NULL,
            `value` text
        )
    """.trimIndent()

    /** 0000_init.sql */
    val MIGRATION_0000_INIT: List<String> = listOf(
        """
        CREATE TABLE `bookmark_tags` (
            `bookmark_id` text NOT NULL,
            `tag_id` text NOT NULL,
            PRIMARY KEY(`bookmark_id`, `tag_id`),
            FOREIGN KEY (`bookmark_id`) REFERENCES `bookmarks`(`id`) ON UPDATE no action ON DELETE cascade,
            FOREIGN KEY (`tag_id`) REFERENCES `tags`(`id`) ON UPDATE no action ON DELETE cascade
        )
        """.trimIndent(),
        "CREATE INDEX `bookmark_tags_tag_idx` ON `bookmark_tags` (`tag_id`)",
        """
        CREATE TABLE `bookmarks` (
            `id` text PRIMARY KEY NOT NULL,
            `type` text NOT NULL,
            `title` text DEFAULT '' NOT NULL,
            `description` text,
            `url` text,
            `content` text,
            `note` text,
            `file_path` text,
            `mime_type` text,
            `file_size` integer,
            `thumb_path` text,
            `image_url` text,
            `favicon` text,
            `site_name` text,
            `source_app` text,
            `folder_id` text,
            `is_favorite` integer DEFAULT false NOT NULL,
            `is_archived` integer DEFAULT false NOT NULL,
            `read_at` integer,
            `fetch_status` text DEFAULT 'idle' NOT NULL,
            `created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            `updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            FOREIGN KEY (`folder_id`) REFERENCES `folders`(`id`) ON UPDATE no action ON DELETE set null
        )
        """.trimIndent(),
        "CREATE INDEX `bookmarks_folder_idx` ON `bookmarks` (`folder_id`)",
        "CREATE INDEX `bookmarks_type_idx` ON `bookmarks` (`type`)",
        "CREATE INDEX `bookmarks_created_idx` ON `bookmarks` (`created_at`)",
        """
        CREATE TABLE `folders` (
            `id` text PRIMARY KEY NOT NULL,
            `parent_id` text,
            `name` text NOT NULL,
            `shape` text DEFAULT 'cookie9Sided' NOT NULL,
            `color` text,
            `sort` integer DEFAULT 0 NOT NULL,
            `pinned` integer DEFAULT false NOT NULL,
            `created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            `updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            FOREIGN KEY (`parent_id`) REFERENCES `folders`(`id`) ON UPDATE no action ON DELETE cascade
        )
        """.trimIndent(),
        "CREATE INDEX `folders_parent_idx` ON `folders` (`parent_id`)",
        """
        CREATE TABLE `highlight_tags` (
            `highlight_id` text NOT NULL,
            `tag_id` text NOT NULL,
            PRIMARY KEY(`highlight_id`, `tag_id`),
            FOREIGN KEY (`highlight_id`) REFERENCES `highlights`(`id`) ON UPDATE no action ON DELETE cascade,
            FOREIGN KEY (`tag_id`) REFERENCES `tags`(`id`) ON UPDATE no action ON DELETE cascade
        )
        """.trimIndent(),
        """
        CREATE TABLE `highlights` (
            `id` text PRIMARY KEY NOT NULL,
            `bookmark_id` text,
            `text` text NOT NULL,
            `note` text,
            `color` text DEFAULT 'yellow' NOT NULL,
            `source_app` text,
            `source_url` text,
            `source_title` text,
            `page` integer,
            `created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            `updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            FOREIGN KEY (`bookmark_id`) REFERENCES `bookmarks`(`id`) ON UPDATE no action ON DELETE cascade
        )
        """.trimIndent(),
        "CREATE INDEX `highlights_bookmark_idx` ON `highlights` (`bookmark_id`)",
        """
        CREATE TABLE `list_items` (
            `list_id` text NOT NULL,
            `bookmark_id` text NOT NULL,
            `position` integer DEFAULT 0 NOT NULL,
            `added_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            PRIMARY KEY(`list_id`, `bookmark_id`),
            FOREIGN KEY (`list_id`) REFERENCES `lists`(`id`) ON UPDATE no action ON DELETE cascade,
            FOREIGN KEY (`bookmark_id`) REFERENCES `bookmarks`(`id`) ON UPDATE no action ON DELETE cascade
        )
        """.trimIndent(),
        """
        CREATE TABLE `lists` (
            `id` text PRIMARY KEY NOT NULL,
            `name` text NOT NULL,
            `description` text,
            `kind` text DEFAULT 'manual' NOT NULL,
            `filter` text,
            `shape` text DEFAULT 'clover4Leaf' NOT NULL,
            `color` text,
            `pinned` integer DEFAULT false NOT NULL,
            `sort` integer DEFAULT 0 NOT NULL,
            `created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            `updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE `tags` (
            `id` text PRIMARY KEY NOT NULL,
            `name` text NOT NULL,
            `color` text,
            `created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            `updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL
        )
        """.trimIndent(),
        "CREATE UNIQUE INDEX `tags_name_unique` ON `tags` (`name`)",
    )

    /** 0001_fts.sql */
    val MIGRATION_0001_FTS: List<String> = listOf(
        """
        CREATE VIRTUAL TABLE `bookmarks_fts` USING fts5(
            `title`, `description`, `content`, `note`, `url`, `site_name`,
            content='bookmarks', content_rowid='rowid', tokenize='unicode61 remove_diacritics 2'
        )
        """.trimIndent(),
        """
        CREATE TRIGGER `bookmarks_ai` AFTER INSERT ON `bookmarks` BEGIN
            INSERT INTO `bookmarks_fts`(rowid, title, description, content, note, url, site_name)
            VALUES (new.rowid, new.title, new.description, new.content, new.note, new.url, new.site_name);
        END
        """.trimIndent(),
        """
        CREATE TRIGGER `bookmarks_ad` AFTER DELETE ON `bookmarks` BEGIN
            INSERT INTO `bookmarks_fts`(`bookmarks_fts`, rowid, title, description, content, note, url, site_name)
            VALUES ('delete', old.rowid, old.title, old.description, old.content, old.note, old.url, old.site_name);
        END
        """.trimIndent(),
        """
        CREATE TRIGGER `bookmarks_au` AFTER UPDATE ON `bookmarks` BEGIN
            INSERT INTO `bookmarks_fts`(`bookmarks_fts`, rowid, title, description, content, note, url, site_name)
            VALUES ('delete', old.rowid, old.title, old.description, old.content, old.note, old.url, old.site_name);
            INSERT INTO `bookmarks_fts`(rowid, title, description, content, note, url, site_name)
            VALUES (new.rowid, new.title, new.description, new.content, new.note, new.url, new.site_name);
        END
        """.trimIndent(),
        """
        CREATE VIRTUAL TABLE `highlights_fts` USING fts5(
            `text`, `note`, `source_title`,
            content='highlights', content_rowid='rowid', tokenize='unicode61 remove_diacritics 2'
        )
        """.trimIndent(),
        """
        CREATE TRIGGER `highlights_ai` AFTER INSERT ON `highlights` BEGIN
            INSERT INTO `highlights_fts`(rowid, text, note, source_title)
            VALUES (new.rowid, new.text, new.note, new.source_title);
        END
        """.trimIndent(),
        """
        CREATE TRIGGER `highlights_ad` AFTER DELETE ON `highlights` BEGIN
            INSERT INTO `highlights_fts`(`highlights_fts`, rowid, text, note, source_title)
            VALUES ('delete', old.rowid, old.text, old.note, old.source_title);
        END
        """.trimIndent(),
        """
        CREATE TRIGGER `highlights_au` AFTER UPDATE ON `highlights` BEGIN
            INSERT INTO `highlights_fts`(`highlights_fts`, rowid, text, note, source_title)
            VALUES ('delete', old.rowid, old.text, old.note, old.source_title);
            INSERT INTO `highlights_fts`(rowid, text, note, source_title)
            VALUES (new.rowid, new.text, new.note, new.source_title);
        END
        """.trimIndent(),
    )

    /** 0002_ambiguous_thunderbolt.sql */
    val MIGRATION_0002_COLUMNS: List<String> = listOf(
        "ALTER TABLE `bookmarks` ADD `page_count` integer",
        "ALTER TABLE `bookmarks` ADD `last_page` integer",
        "ALTER TABLE `bookmarks` ADD `word_count` integer",
        "ALTER TABLE `bookmarks` ADD `duration_sec` integer",
        "ALTER TABLE `folders` ADD `icon` text",
    )

    /** 0003_feeds.sql */
    val MIGRATION_0003_FEEDS: List<String> = listOf(
        """
        CREATE TABLE `feed_items` (
            `id` text PRIMARY KEY NOT NULL,
            `feed_id` text NOT NULL,
            `guid` text NOT NULL,
            `url` text,
            `title` text NOT NULL,
            `summary` text,
            `content` text,
            `author` text,
            `image_url` text,
            `published_at` integer,
            `read_at` integer,
            `bookmark_id` text,
            `created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            `updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            FOREIGN KEY (`feed_id`) REFERENCES `feeds`(`id`) ON UPDATE no action ON DELETE cascade,
            FOREIGN KEY (`bookmark_id`) REFERENCES `bookmarks`(`id`) ON UPDATE no action ON DELETE set null
        )
        """.trimIndent(),
        "CREATE INDEX `feed_items_feed_idx` ON `feed_items` (`feed_id`,`published_at`)",
        "CREATE INDEX `feed_items_published_idx` ON `feed_items` (`published_at`)",
        "CREATE UNIQUE INDEX `feed_items_guid_idx` ON `feed_items` (`feed_id`,`guid`)",
        """
        CREATE TABLE `feeds` (
            `id` text PRIMARY KEY NOT NULL,
            `url` text NOT NULL,
            `title` text NOT NULL,
            `site_url` text,
            `description` text,
            `icon_url` text,
            `etag` text,
            `last_modified` text,
            `last_fetched_at` integer,
            `last_error` text,
            `created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            `updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL
        )
        """.trimIndent(),
        "CREATE UNIQUE INDEX `feeds_url_unique` ON `feeds` (`url`)",
    )

    /** 0004_feed_article.sql */
    val MIGRATION_0004_FEED_ARTICLE: List<String> = listOf(
        "ALTER TABLE `feed_items` ADD `hidden_at` integer",
        "ALTER TABLE `feed_items` ADD `article` text",
        "ALTER TABLE `feed_items` ADD `article_chars` integer",
    )

    /** 0005_search_vocab.sql */
    val MIGRATION_0005_SEARCH_VOCAB: List<String> = listOf(
        "CREATE VIRTUAL TABLE `bookmarks_vocab` USING fts5vocab(`bookmarks_fts`, 'row')",
        "CREATE VIRTUAL TABLE `highlights_vocab` USING fts5vocab(`highlights_fts`, 'row')",
    )

    /** 0006_folders.sql */
    val MIGRATION_0006_FOLDERS: List<String> = listOf(
        """
        CREATE TABLE `dirs` (
            `id` text PRIMARY KEY NOT NULL,
            `parent_id` text,
            `collection_id` text,
            `name` text NOT NULL,
            `color` text,
            `icon` text,
            `sort` integer DEFAULT 0 NOT NULL,
            `pinned` integer DEFAULT false NOT NULL,
            `created_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            `updated_at` integer DEFAULT (unixepoch('subsec') * 1000) NOT NULL,
            FOREIGN KEY (`parent_id`) REFERENCES `dirs`(`id`) ON UPDATE no action ON DELETE cascade,
            FOREIGN KEY (`collection_id`) REFERENCES `folders`(`id`) ON UPDATE no action ON DELETE set null
        )
        """.trimIndent(),
        "CREATE INDEX `dirs_parent_idx` ON `dirs` (`parent_id`)",
        "CREATE INDEX `dirs_collection_idx` ON `dirs` (`collection_id`)",
        "ALTER TABLE `bookmarks` ADD `dir_id` text REFERENCES dirs(id) ON DELETE set null",
        "CREATE INDEX `bookmarks_dir_idx` ON `bookmarks` (`dir_id`)",
    )

    val ALL_MIGRATIONS: List<List<String>> = listOf(
        MIGRATION_0000_INIT,
        MIGRATION_0001_FTS,
        MIGRATION_0002_COLUMNS,
        MIGRATION_0003_FEEDS,
        MIGRATION_0004_FEED_ARTICLE,
        MIGRATION_0005_SEARCH_VOCAB,
        MIGRATION_0006_FOLDERS,
    )

    fun adaptTimestampDefaults(sql: String, supportsUnixepochSubsec: Boolean): String =
        if (supportsUnixepochSubsec) sql else sql.replace(UNIXEPOCH_SUBSEC_EXPR, JULIANDAY_EPOCH_MS_EXPR)

    fun parseVersion(versionString: String): Triple<Int, Int, Int> {
        val parts = versionString.trim().split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: 3
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    fun isVersionAtLeast(versionString: String, reqMajor: Int, reqMinor: Int, reqPatch: Int = 0): Boolean {
        val (maj, min, pat) = parseVersion(versionString)
        if (maj != reqMajor) return maj > reqMajor
        if (min != reqMinor) return min > reqMinor
        return pat >= reqPatch
    }
}
