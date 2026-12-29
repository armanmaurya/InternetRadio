package com.armanmaurya.internetradio.data.local.migration

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.armanmaurya.internetradio.data.backup.PlayerLayoutBackupCodec
import com.armanmaurya.internetradio.data.local.RadioDatabase
import com.armanmaurya.internetradio.data.local.entity.StarredTrackEntity
import com.armanmaurya.internetradio.data.repository.PlayerLayoutRepositoryImpl
import com.armanmaurya.internetradio.domain.library.model.Positions
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.GridSpec
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlacedWidget
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridDefaults
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridLayout
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.PlayerGridPresets
import com.armanmaurya.internetradio.ui.mobile.screens.player.grid.StationWidgetType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Migration13To14Test {
    private val name = "migration-test.db"
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var database: RadioDatabase? = null

    @Before
    fun setUp() {
        context.deleteDatabase(name)
    }

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(name)
    }

    /** Creates the database exactly as version 13 of the app left it, from the exported schema. */
    private fun createVersion13(fill: (SupportSQLiteDatabase) -> Unit) {
        val schema = JSONObject(
            File("schemas/com.armanmaurya.internetradio.data.local.RadioDatabase/13.json").readText()
        ).getJSONObject("database")
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(13) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indices = entity.optJSONArray("indices") ?: continue
                        for (j in 0 until indices.length()) {
                            db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                        }
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(configuration).use { helper ->
            fill(helper.writableDatabase)
        }
    }

    private fun insertStation(db: SupportSQLiteDatabase, id: String, orderIndex: Int, volume: Float = 1f) {
        db.execSQL(
            """INSERT INTO stations (stationUuid, name, url, urlResolved, favicon, tags, countryCode, codec,
               bitrate, isFavorite, addedAt, orderIndex, volumeLevel)
               VALUES (?, ?, 'http://s', 'http://s', '', '', '', 'MP3', 128, 1, 1000, ?, ?)""",
            arrayOf<Any>(id, "Station $id", orderIndex, volume)
        )
    }

    private fun insertStar(db: SupportSQLiteDatabase, station: String, title: String, starredAt: Long) {
        db.execSQL(
            """INSERT INTO starred_tracks (stationUuid, trackTitle, rawTrackTitle, artist, coverArtUrl, starredAt, lyricsLocator)
               VALUES (?, ?, ?, 'Artist', 'http://cover', ?, 'lyrics')""",
            arrayOf<Any>(station, title, "raw $title", starredAt)
        )
    }

    private fun openMigrated(): RadioDatabase =
        Room.databaseBuilder(context, RadioDatabase::class.java, name)
            .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
            .also { database = it }

    @Test
    fun `stations keep their custom order and details`() = runBlocking {
        createVersion13 { db ->
            insertStation(db, "c", orderIndex = 0, volume = 0.4f)
            insertStation(db, "a", orderIndex = 2)
            insertStation(db, "b", orderIndex = 1)
        }
        val dao = openMigrated().stationDao

        val stations = dao.getAllFavoriteEntities().sortedWith(compareBy({ it.position }, { it.stationUuid }))
        assertEquals(listOf("c", "b", "a"), stations.map { it.stationUuid })
        stations.forEach { assertTrue(it.position, Positions.isValid(it.position)) }
        assertEquals(0.4f, dao.getStationById("c")!!.volumeLevel)
        assertEquals("Station a", dao.getStationById("a")!!.name)
    }

    @Test
    fun `sync starts empty and new stations still go last`() = runBlocking {
        createVersion13 { db -> insertStation(db, "a", orderIndex = 0) }
        val migrated = openMigrated()

        assertEquals(null, migrated.syncDao.getState("station"))
        assertTrue(migrated.syncDao.getCopy("station").isEmpty())
        assertTrue(migrated.syncDao.getConflicts().isEmpty())
        val last = migrated.stationDao.getStationById("a")!!.position
        assertTrue(migrated.stationDao.nextPosition() > last)
    }

    @Test
    fun `everything since the released version is one step`() {
        createVersion13 { }
        assertEquals(14, openMigrated().openHelper.readableDatabase.version)
    }

    @Test
    fun `saved songs keep their details and wait for a sync ID`() = runBlocking {
        createVersion13 { db ->
            insertStar(db, "a", "First", starredAt = 1_000)
            insertStar(db, "a", "Second", starredAt = 2_000)
        }
        val migrated = openMigrated()

        val first = StarredTrackEntity(
            id = 1, stationUuid = "a", trackTitle = "First", rawTrackTitle = "raw First", artist = "Artist",
            coverArtUrl = "http://cover", starredAt = 1_000, lyricsLocator = "lyrics"
        )
        val second = first.copy(id = 2, trackTitle = "Second", rawTrackTitle = "raw Second", starredAt = 2_000)
        assertEquals(listOf(second, first), migrated.starredTrackDao.getStarredTracksForStationSync("a"))
        migrated.openHelper.readableDatabase.query("SELECT syncId FROM starred_tracks").use { cursor ->
            while (cursor.moveToNext()) assertTrue(cursor.isNull(0))
            assertEquals(2, cursor.count)
        }
    }

    @Test
    fun `an empty library migrates`() = runBlocking {
        createVersion13 { }
        assertTrue(openMigrated().stationDao.getAllFavoriteEntities().isEmpty())
    }

    private val tall = GridSpec(6, 14)
    private val wide = GridSpec(14, 6)

    private fun edited(spec: GridSpec) = PlayerGridLayout(
        1, listOf(PlacedWidget("p", StationWidgetType.PLAY_PAUSE, 0, 0, 0, 2, 1)), spec
    )

    private fun insertLayout(
        db: SupportSQLiteDatabase,
        id: String,
        name: String,
        orientation: String,
        active: Boolean,
        layout: PlayerGridLayout<StationWidgetType>
    ) = db.execSQL(
        """INSERT INTO player_grid_layouts (id, name, mode, orientation, isActive, schemaVersion, layoutJson, updatedAt)
           VALUES (?, ?, 'STATION', ?, ?, 1, ?, 1000)""",
        arrayOf<Any>(id, name, orientation, if (active) 1 else 0, PlayerLayoutBackupCodec.encodeLayout(layout))
    )

    private suspend fun migratedLayouts() =
        PlayerLayoutRepositoryImpl(openMigrated().playerLayoutDao).observeStationLayouts().first()

    @Test
    fun `the selected portrait and landscape layouts become one and the rest are kept`() = runBlocking {
        createVersion13 { db ->
            insertLayout(db, "p", "Custom", "PORTRAIT", true, edited(tall))
            insertLayout(db, "l", "Custom", "LANDSCAPE", true, edited(wide))
            insertLayout(db, "x", "Custom", "PORTRAIT", false, edited(tall))
        }
        val layouts = migratedLayouts()

        assertEquals("p", layouts.selectedId)
        assertEquals(mapOf("p" to "Custom", "x" to "Custom 2"), layouts.saved.associate { it.id to it.name })
        val joined = layouts.saved.first { it.id == "p" }
        assertEquals(edited(tall), joined.portrait)
        assertEquals(edited(wide), joined.landscape)
        assertEquals(
            PlayerGridDefaults.defaultStationLayout(PlayerGridDefaults.rotatedSpec(tall)),
            layouts.saved.first { it.id == "x" }.landscape
        )
    }

    @Test
    fun `an edited Minimal becomes a custom layout and an untouched one stays Minimal`() = runBlocking {
        createVersion13 { db ->
            insertLayout(
                db, "preset:STATION:PORTRAIT:minimal", "Minimal", "PORTRAIT", true,
                PlayerGridPresets.minimalStationLayout(tall)
            )
            insertLayout(db, "preset:STATION:LANDSCAPE:minimal", "Minimal", "LANDSCAPE", false, edited(wide))
        }
        val layouts = migratedLayouts()

        assertEquals("preset:STATION:minimal", layouts.selectedId)
        val custom = layouts.saved.single()
        assertEquals("Custom", custom.name)
        assertEquals(edited(wide), custom.landscape)
        assertEquals(PlayerGridPresets.minimalStationLayout(PlayerGridDefaults.rotatedSpec(wide)), custom.portrait)
    }
}
