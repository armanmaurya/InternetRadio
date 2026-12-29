package com.armanmaurya.internetradio.data.local.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.armanmaurya.internetradio.data.backup.OrientationLayout
import com.armanmaurya.internetradio.data.backup.OrientationLayoutJoiner
import com.armanmaurya.internetradio.domain.library.model.Positions

object DatabaseMigrations {

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE IF NOT EXISTS `library_stations` (`stationUuid` TEXT NOT NULL, `name` TEXT NOT NULL, `url` TEXT NOT NULL, `urlResolved` TEXT NOT NULL, `favicon` TEXT NOT NULL, `tags` TEXT NOT NULL, `country` TEXT NOT NULL, `countryCode` TEXT NOT NULL, `language` TEXT NOT NULL, `codec` TEXT NOT NULL, `bitrate` INTEGER NOT NULL, `isCustom` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`stationUuid`))"
            )
            database.execSQL(
                "INSERT OR IGNORE INTO `library_stations` (`stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`, `country`, `countryCode`, `language`, `codec`, `bitrate`, `isCustom`, `addedAt`) SELECT `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`, `country`, `countryCode`, `language`, `codec`, `bitrate`, 0, `addedAt` FROM `favorite_stations`"
            )
            database.execSQL(
                "INSERT OR IGNORE INTO `library_stations` (`stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`, `country`, `countryCode`, `language`, `codec`, `bitrate`, `isCustom`, `addedAt`) SELECT `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`, `country`, `countryCode`, `language`, `codec`, `bitrate`, 1, `addedAt` FROM `user_stations`"
            )
            database.execSQL("DROP TABLE IF EXISTS `favorite_stations`")
            database.execSQL("DROP TABLE IF EXISTS `user_stations`")
        }
    }

    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("PRAGMA foreign_keys=OFF;")

            // 1. Create the new unified stations table
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `stations` (
                    `stationUuid` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `url` TEXT NOT NULL,
                    `urlResolved` TEXT NOT NULL,
                    `favicon` TEXT NOT NULL,
                    `tags` TEXT NOT NULL,
                    `countryCode` TEXT NOT NULL,
                    `languageCodes` TEXT NOT NULL DEFAULT '',
                    `codec` TEXT NOT NULL,
                    `bitrate` INTEGER NOT NULL,
                    `homepage` TEXT NOT NULL DEFAULT '',
                    `iso3166_2` TEXT,
                    `geoLat` REAL,
                    `geoLong` REAL,
                    `isCustom` INTEGER NOT NULL DEFAULT 0,
                    `isFavorite` INTEGER NOT NULL DEFAULT 0,
                    `addedAt` INTEGER,
                    `orderIndex` INTEGER NOT NULL DEFAULT 0,
                    `lastPlayedAt` INTEGER,
                    PRIMARY KEY(`stationUuid`)
                )
            """.trimIndent())

            // 2. Copy favorites from library_stations (marking isFavorite = 1)
            database.execSQL("""
                INSERT OR REPLACE INTO `stations` (
                    `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`,
                    `countryCode`, `languageCodes`, `codec`, `bitrate`, `homepage`,
                    `iso3166_2`, `geoLat`, `geoLong`, `isCustom`, `isFavorite`,
                    `addedAt`, `orderIndex`
                )
                SELECT 
                    `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`,
                    `countryCode`, `languageCodes`, `codec`, `bitrate`, `homepage`,
                    `iso3166_2`, `geoLat`, `geoLong`, `isCustom`, 1,
                    `addedAt`, `orderIndex`
                FROM `library_stations`
            """.trimIndent())

            // 3. Merge lastPlayedAt timestamps for stations that were in both tables
            database.execSQL("""
                UPDATE `stations` 
                SET `lastPlayedAt` = (
                    SELECT `recent_stations`.`lastPlayedAt` 
                    FROM `recent_stations` 
                    WHERE `recent_stations`.`stationUuid` = `stations`.`stationUuid`
                )
                WHERE EXISTS (
                    SELECT 1 FROM `recent_stations` 
                    WHERE `recent_stations`.`stationUuid` = `stations`.`stationUuid`
                )
            """.trimIndent())

            // 4. Insert recent stations that were NOT favorites (isFavorite = 0)
            database.execSQL("""
                INSERT OR IGNORE INTO `stations` (
                    `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`,
                    `countryCode`, `languageCodes`, `codec`, `bitrate`, `homepage`,
                    `iso3166_2`, `geoLat`, `geoLong`, `isCustom`, `isFavorite`,
                    `lastPlayedAt`
                )
                SELECT 
                    `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`,
                    `countryCode`, `languageCodes`, `codec`, `bitrate`, `homepage`,
                    `iso3166_2`, `geoLat`, `geoLong`, `isCustom`, 0,
                    `lastPlayedAt`
                FROM `recent_stations`
            """.trimIndent())

            // 5. Drop deprecated tables
            database.execSQL("DROP TABLE IF EXISTS `library_stations`")
            database.execSQL("DROP TABLE IF EXISTS `recent_stations`")

            database.execSQL("PRAGMA foreign_keys=ON;")
        }
    }

    val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(database: SupportSQLiteDatabase) {
            // Track history gains starring, artist and timing details
            database.execSQL("ALTER TABLE `track_history` ADD COLUMN `isStarred` INTEGER NOT NULL DEFAULT 0")
            database.execSQL("ALTER TABLE `track_history` ADD COLUMN `artist` TEXT DEFAULT NULL")
            database.execSQL("ALTER TABLE `track_history` ADD COLUMN `endTimestamp` INTEGER NOT NULL DEFAULT 0")
            database.execSQL("ALTER TABLE `track_history` ADD COLUMN `durationMs` INTEGER NOT NULL DEFAULT 0")

            // 1. Recents get their own table, so playing a station never overwrites a library edit
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `recent_stations` (
                    `stationUuid` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `url` TEXT NOT NULL,
                    `urlResolved` TEXT NOT NULL,
                    `favicon` TEXT NOT NULL,
                    `tags` TEXT NOT NULL,
                    `countryCode` TEXT NOT NULL,
                    `languageCodes` TEXT NOT NULL,
                    `codec` TEXT NOT NULL,
                    `bitrate` INTEGER NOT NULL,
                    `homepage` TEXT NOT NULL,
                    `iso3166_2` TEXT,
                    `geoLat` REAL,
                    `geoLong` REAL,
                    `isCustom` INTEGER NOT NULL,
                    `lastPlayedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`stationUuid`)
                )
            """.trimIndent())

            // 2. Copy every played station into recents
            database.execSQL("""
                INSERT OR REPLACE INTO `recent_stations` (
                    `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`,
                    `countryCode`, `languageCodes`, `codec`, `bitrate`, `homepage`,
                    `iso3166_2`, `geoLat`, `geoLong`, `isCustom`, `lastPlayedAt`
                )
                SELECT
                    `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`,
                    `countryCode`, `languageCodes`, `codec`, `bitrate`, `homepage`,
                    `iso3166_2`, `geoLat`, `geoLong`, `isCustom`, `lastPlayedAt`
                FROM `stations`
                WHERE `lastPlayedAt` IS NOT NULL
            """.trimIndent())

            // 3. Stations only kept for recents leave the library table; library rows keep lastPlayedAt for sorting
            database.execSQL("DELETE FROM `stations` WHERE `isFavorite` = 0")

            // 4. Schedules only use library stations, so ones left pointing at a removed station go too
            database.execSQL("DELETE FROM `schedules` WHERE `stationUuid` NOT IN (SELECT `stationUuid` FROM `stations`)")
        }
    }

    val MIGRATION_12_13 = object : Migration(12, 13) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `starred_tracks` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `stationUuid` TEXT NOT NULL,
                    `trackTitle` TEXT NOT NULL,
                    `rawTrackTitle` TEXT NOT NULL DEFAULT '',
                    `artist` TEXT DEFAULT NULL,
                    `coverArtUrl` TEXT DEFAULT NULL,
                    `starredAt` INTEGER NOT NULL DEFAULT 0,
                    `lyricsLocator` TEXT DEFAULT NULL
                )
            """.trimIndent())
            database.execSQL("""
                CREATE UNIQUE INDEX IF NOT EXISTS `index_starred_tracks_stationUuid_trackTitle` 
                ON `starred_tracks` (`stationUuid`, `trackTitle`)
            """.trimIndent())
            database.execSQL("""
                CREATE INDEX IF NOT EXISTS `index_starred_tracks_stationUuid_starredAt` 
                ON `starred_tracks` (`stationUuid`, `starredAt`)
            """.trimIndent())

            database.execSQL("""
                INSERT OR IGNORE INTO `starred_tracks` (
                    `stationUuid`, `trackTitle`, `rawTrackTitle`, `artist`, `coverArtUrl`, `starredAt`
                )
                SELECT
                    `stationUuid`, `trackTitle`, `rawTrackTitle`, `artist`, `coverArtUrl`, `timestamp`
                FROM `track_history`
                WHERE `isStarred` = 1
                GROUP BY `stationUuid`, LOWER(TRIM(`trackTitle`))
            """.trimIndent())

            // Starred state now lives only in starred_tracks; rebuild track_history without isStarred
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `track_history_new` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `stationUuid` TEXT NOT NULL,
                    `trackTitle` TEXT NOT NULL,
                    `timestamp` INTEGER NOT NULL,
                    `coverArtUrl` TEXT DEFAULT NULL,
                    `rawTrackTitle` TEXT NOT NULL DEFAULT '',
                    `artist` TEXT DEFAULT NULL,
                    `endTimestamp` INTEGER NOT NULL DEFAULT 0,
                    `durationMs` INTEGER NOT NULL DEFAULT 0,
                    `lyricsLocator` TEXT DEFAULT NULL
                )
            """.trimIndent())
            database.execSQL("""
                INSERT INTO `track_history_new` (
                    `id`, `stationUuid`, `trackTitle`, `timestamp`, `coverArtUrl`,
                    `rawTrackTitle`, `artist`, `endTimestamp`, `durationMs`
                )
                SELECT
                    `id`, `stationUuid`, `trackTitle`, `timestamp`, `coverArtUrl`,
                    `rawTrackTitle`, `artist`, `endTimestamp`, `durationMs`
                FROM `track_history`
            """.trimIndent())
            database.execSQL("DROP TABLE `track_history`")
            database.execSQL("ALTER TABLE `track_history_new` RENAME TO `track_history`")
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_track_history_stationUuid_timestamp` ON `track_history` (`stationUuid`, `timestamp`)"
            )
            database.execSQL(
                "ALTER TABLE `stations` ADD COLUMN `volumeLevel` REAL NOT NULL DEFAULT 1.0"
            )
            database.execSQL(
                "ALTER TABLE `recent_stations` ADD COLUMN `volumeLevel` REAL DEFAULT NULL"
            )
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `player_grid_layouts` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `mode` TEXT NOT NULL,
                    `orientation` TEXT NOT NULL,
                    `isActive` INTEGER NOT NULL,
                    `schemaVersion` INTEGER NOT NULL,
                    `layoutJson` TEXT NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
            """.trimIndent())
            database.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_player_grid_layouts_mode_orientation_isActive` ON `player_grid_layouts` (`mode`, `orientation`, `isActive`)"
            )
        }
    }

    /**
     * Stations get a text `position` in place of `orderIndex`, for sync, keeping their order.
     * Adds the tables that sync uses; they stay empty until the user turns sync on. Saved songs
     * get their `syncId` later, before their first sync.
     */
    val MIGRATION_13_14 = object : Migration(13, 14) {
        override fun migrate(database: SupportSQLiteDatabase) {
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `stations_new` (
                    `stationUuid` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `url` TEXT NOT NULL,
                    `urlResolved` TEXT NOT NULL,
                    `favicon` TEXT NOT NULL,
                    `tags` TEXT NOT NULL,
                    `countryCode` TEXT NOT NULL,
                    `languageCodes` TEXT NOT NULL DEFAULT '',
                    `codec` TEXT NOT NULL,
                    `bitrate` INTEGER NOT NULL,
                    `homepage` TEXT NOT NULL DEFAULT '',
                    `iso3166_2` TEXT,
                    `geoLat` REAL,
                    `geoLong` REAL,
                    `isCustom` INTEGER NOT NULL DEFAULT 0,
                    `isFavorite` INTEGER NOT NULL DEFAULT 0,
                    `addedAt` INTEGER,
                    `position` TEXT NOT NULL DEFAULT '',
                    `lastPlayedAt` INTEGER,
                    `volumeLevel` REAL NOT NULL DEFAULT 1.0,
                    PRIMARY KEY(`stationUuid`)
                )
            """.trimIndent())
            database.execSQL("""
                INSERT INTO `stations_new` (
                    `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`, `countryCode`,
                    `languageCodes`, `codec`, `bitrate`, `homepage`, `iso3166_2`, `geoLat`, `geoLong`,
                    `isCustom`, `isFavorite`, `addedAt`, `lastPlayedAt`, `volumeLevel`
                )
                SELECT
                    `stationUuid`, `name`, `url`, `urlResolved`, `favicon`, `tags`, `countryCode`,
                    `languageCodes`, `codec`, `bitrate`, `homepage`, `iso3166_2`, `geoLat`, `geoLong`,
                    `isCustom`, `isFavorite`, `addedAt`, `lastPlayedAt`, `volumeLevel`
                FROM `stations`
            """.trimIndent())
            val order = mutableListOf<String>()
            database.query("SELECT `stationUuid` FROM `stations` ORDER BY `orderIndex`, `stationUuid`").use { cursor ->
                while (cursor.moveToNext()) order += cursor.getString(0)
            }
            order.zip(Positions.spread(order.size)).forEach { (stationUuid, position) ->
                database.execSQL(
                    "UPDATE `stations_new` SET `position` = ? WHERE `stationUuid` = ?",
                    arrayOf<Any>(position, stationUuid)
                )
            }
            database.execSQL("DROP TABLE `stations`")
            database.execSQL("ALTER TABLE `stations_new` RENAME TO `stations`")
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_stations_position` ON `stations` (`position`)")

            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `sync_copy` (
                    `kind` TEXT NOT NULL,
                    `id` TEXT NOT NULL,
                    `data` TEXT NOT NULL,
                    `position` TEXT NOT NULL,
                    `addedAt` INTEGER,
                    `removed` INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(`kind`, `id`)
                )
            """.trimIndent())
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `sync_state` (
                    `kind` TEXT NOT NULL,
                    `accountId` TEXT NOT NULL,
                    `since` INTEGER NOT NULL DEFAULT 0,
                    `pendingRequest` TEXT,
                    `lastSyncedAt` INTEGER,
                    PRIMARY KEY(`kind`)
                )
            """.trimIndent())
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `sync_refused` (
                    `kind` TEXT NOT NULL,
                    `id` TEXT NOT NULL,
                    `op` TEXT NOT NULL,
                    `reason` TEXT NOT NULL,
                    `dataHash` TEXT NOT NULL,
                    PRIMARY KEY(`kind`, `id`)
                )
            """.trimIndent())
            database.execSQL("""
                CREATE TABLE IF NOT EXISTS `sync_conflict` (
                    `id` TEXT NOT NULL,
                    `removed` INTEGER NOT NULL,
                    `fields` TEXT NOT NULL,
                    `data` TEXT NOT NULL,
                    PRIMARY KEY(`id`)
                )
            """.trimIndent())

            database.execSQL("ALTER TABLE `starred_tracks` ADD COLUMN `syncId` TEXT DEFAULT NULL")
            database.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_starred_tracks_syncId` ON `starred_tracks` (`syncId`)"
            )

            joinPlayerLayoutOrientations(database)
        }
    }

    /** Player layouts used to be saved per orientation; now each one holds both. */
    private fun joinPlayerLayoutOrientations(database: SupportSQLiteDatabase) {
        val old = mutableListOf<OrientationLayout>()
        database.query(
            "SELECT `id`, `name`, `mode`, `orientation`, `isActive`, `layoutJson`, `updatedAt` " +
                "FROM `player_grid_layouts` ORDER BY `updatedAt` DESC, `name` ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                old += OrientationLayout(
                    id = cursor.getString(0),
                    name = cursor.getString(1),
                    mode = cursor.getString(2),
                    orientation = cursor.getString(3),
                    isActive = cursor.getInt(4) != 0,
                    layoutJson = cursor.getString(5),
                    updatedAt = cursor.getLong(6)
                )
            }
        }

        database.execSQL("DROP TABLE `player_grid_layouts`")
        database.execSQL("""
            CREATE TABLE IF NOT EXISTS `player_grid_layouts` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `mode` TEXT NOT NULL,
                `isActive` INTEGER NOT NULL,
                `schemaVersion` INTEGER NOT NULL,
                `portraitJson` TEXT NOT NULL,
                `landscapeJson` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
        """.trimIndent())
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_player_grid_layouts_mode_isActive` ON `player_grid_layouts` (`mode`, `isActive`)"
        )

        OrientationLayoutJoiner.join(old).forEach { layout ->
            database.execSQL(
                "INSERT INTO `player_grid_layouts` (`id`, `name`, `mode`, `isActive`, `schemaVersion`, " +
                    "`portraitJson`, `landscapeJson`, `updatedAt`) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(
                    layout.id,
                    layout.name,
                    layout.mode,
                    if (layout.isActive) 1 else 0,
                    layout.schemaVersion,
                    layout.portraitJson,
                    layout.landscapeJson,
                    layout.updatedAt
                )
            )
        }
    }

    val ALL_MIGRATIONS = arrayOf(MIGRATION_3_4, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)
}
