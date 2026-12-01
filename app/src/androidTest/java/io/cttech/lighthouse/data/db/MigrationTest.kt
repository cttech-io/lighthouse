package io.cttech.lighthouse.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every database version Lighthouse has shipped upgrades to the current one without losing anything: games,
 * folders, favourites, launches, covers, hidden items and play time.
 *
 * Each old database is built from that release's exported schema (app/schemas, packaged as test assets), filled
 * the way a user's would have been, then opened with the app's own [LighthouseDatabase.create] path: Room runs
 * the migrations and checks every table against what the current code expects, so a migration that leaves the
 * schema wrong fails here. (Room's MigrationTestHelper isn't used: its kotlinx.serialization needs a newer version
 * than the app ships, and AGP pins tests to the app's versions.)
 *
 * When the database version goes up, add the new version's rows to [seed] and its checks to [assertKept].
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val current = 8
    private val gta = "ps2|/storage/emulated/0/Games/PS2/GTA San Andreas.iso"
    private val chrome = "android|com.android.chrome"

    @Test
    fun everyShippedVersionUpgradesToTheCurrentOne() = runBlocking {
        for (version in 1 until current) {
            val name = "upgrade-from-$version.db"
            context.deleteDatabase(name)
            createAt(name, version)
            val db = Room.databaseBuilder(context, LighthouseDatabase::class.java, name).build()
            try {
                assertKept(db, version)
            } finally {
                db.close()
                context.deleteDatabase(name)
            }
        }
    }

    /** An old database exactly as that release created it: its tables and indices, Room's bookkeeping, its version. */
    private fun createAt(name: String, version: Int) {
        val schema = InstrumentationRegistry.getInstrumentation().context.assets
            .open("${LighthouseDatabase::class.java.name}/$version.json").bufferedReader().use { JSONObject(it.readText()) }
            .getJSONObject("database")
        val sql = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null)
        try {
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                val table = e.getString("tableName")
                sql.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = e.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) sql.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sql.execSQL(setup.getString(i))
            seed(sql, version)
            sql.version = version
        } finally {
            sql.close()
        }
    }

    /** What a user's database held at [version]. */
    private fun seed(db: SQLiteDatabase, version: Int) {
        val ignored = if (version >= 6) ", ignored" else ""
        val ignoredValue = if (version >= 6) ", 0" else ""
        db.execSQL("INSERT INTO sources (id, platformId, path, autoDetected$ignored) VALUES (1, 'ps2', '/storage/emulated/0/Games/PS2', 1$ignoredValue)")
        val isGame = if (version >= 3) ", isGame" else ""
        db.execSQL(
            "INSERT INTO games (id, platformId, kind, locator, title, sortTitle, sizeBytes, modifiedAt, addedAt$isGame) VALUES " +
                "(1, 'ps2', 'ROM', '/storage/emulated/0/Games/PS2/GTA San Andreas.iso', 'GTA San Andreas', 'gta san andreas', 4700000000, 100, 100${if (version >= 3) ", 1" else ""}), " +
                "(2, 'android', 'APP', 'com.android.chrome', 'Chrome', 'chrome', 0, 200, 200${if (version >= 3) ", 0" else ""})",
        )
        db.execSQL("INSERT INTO favourites (gameKey, addedAt) VALUES ('$gta', 300)")
        if (version >= 2) db.execSQL("INSERT INTO plays (gameKey, lastPlayedAt, launchCount) VALUES ('$gta', 400, 7)")
        if (version >= 4) db.execSQL("INSERT INTO covers (gameKey, path, source, updatedAt) VALUES ('$gta', '/data/covers/gta.webp', 'libretro', 500)")
        if (version >= 5) db.execSQL("INSERT INTO hidden (gameKey, hiddenAt) VALUES ('$chrome', 600)")
        if (version >= 7) db.execSQL("INSERT INTO sessions (gameKey, packageName, startedAt, endedAt, playedMs) VALUES ('$gta', 'com.armsx2', 700, 800, 90000)")
    }

    /** Read back through the app's DAO, as Lighthouse would after updating. */
    private suspend fun assertKept(db: LighthouseDatabase, from: Int) {
        val dao = db.library()
        val v = "from v$from"
        val games = dao.allGames().associateBy { it.key }
        assertEquals("games $v", setOf(gta, chrome), games.keys)
        assertEquals("title $v", "GTA San Andreas", games.getValue(gta).title)
        assertEquals("size $v", 4_700_000_000L, games.getValue(gta).sizeBytes)
        // Before v3 every game counted as a game; afterwards the stored choice stands.
        assertEquals("isGame $v", from < 3, games.getValue(chrome).isGame)
        assertTrue("isGame $v", games.getValue(gta).isGame)
        assertEquals("folder $v", listOf("/storage/emulated/0/Games/PS2" to false), dao.sources().map { it.path to it.ignored })
        assertEquals("favourite $v", listOf(gta), dao.observeFavourites().first().map { it.gameKey })
        val plays = dao.observePlays().first()
        if (from >= 2) assertEquals("launches $v", listOf(7), plays.map { it.launchCount }) else assertTrue(plays.isEmpty())
        val covers = dao.covers()
        if (from >= 4) assertEquals("cover $v", listOf("libretro"), covers.map { it.source }) else assertTrue(covers.isEmpty())
        val hidden = dao.observeHidden().first()
        if (from >= 5) assertEquals("hidden $v", listOf(chrome), hidden) else assertTrue(hidden.isEmpty())
        val playTime = dao.observePlayTime().first()
        if (from >= 7) assertEquals("play time $v", listOf(gta to 90_000L), playTime.map { it.gameKey to it.playedMs }) else assertTrue(playTime.isEmpty())
        assertTrue("no collections yet $v", dao.observeCollections().first().isEmpty())
    }
}
