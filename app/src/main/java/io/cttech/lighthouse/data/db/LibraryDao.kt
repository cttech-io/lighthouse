package io.cttech.lighthouse.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    @Query("SELECT * FROM games ORDER BY sortTitle")
    fun observeGames(): Flow<List<GameEntity>>

    @Query("SELECT * FROM favourites ORDER BY addedAt")
    fun observeFavourites(): Flow<List<FavouriteEntity>>

    @Query("SELECT * FROM games WHERE platformId = :platformId AND kind = :kind")
    suspend fun games(platformId: String, kind: GameKind): List<GameEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGames(games: List<GameEntity>)

    @Update
    suspend fun updateGames(games: List<GameEntity>)

    @Query("DELETE FROM games WHERE id IN (:ids)")
    suspend fun deleteGameRows(ids: List<Long>)

    /** In parts: Android 11's SQLite takes at most 999 values in one statement, and throws above that. */
    @Transaction
    suspend fun deleteGames(ids: List<Long>) = ids.chunked(500).forEach { deleteGameRows(it) }

    /** Makes the stored games for one platform+kind match [scanned], keeping ids and addedAt for survivors. */
    @Transaction
    suspend fun replaceGames(platformId: String, kind: GameKind, scanned: List<GameEntity>) {
        val existing = games(platformId, kind).associateBy { it.locator }
        val incoming = scanned.associateBy { it.locator }
        val removed = existing.values.filter { it.locator !in incoming }.map { it.id }
        val added = scanned.filter { it.locator !in existing }
        val changed = scanned.mapNotNull { s ->
            val old = existing[s.locator] ?: return@mapNotNull null
            val merged = s.copy(id = old.id, addedAt = old.addedAt) // added once: a rescan doesn't make it new again
            if (merged != old) merged else null
        }
        // Only write when something changed: every write re-emits the observed queries.
        if (removed.isNotEmpty()) deleteGames(removed)
        if (added.isNotEmpty()) insertGames(added)
        if (changed.isNotEmpty()) updateGames(changed)
    }

    @Query("SELECT * FROM plays ORDER BY lastPlayedAt DESC")
    fun observePlays(): Flow<List<PlayEntity>>

    @Query("INSERT INTO plays (gameKey, lastPlayedAt, launchCount) VALUES (:key, :at, 1) ON CONFLICT(gameKey) DO UPDATE SET lastPlayedAt = :at, launchCount = launchCount + 1")
    suspend fun recordLaunch(key: String, at: Long)

    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    @Query("SELECT * FROM sessions WHERE endedAt IS NULL")
    suspend fun openSessions(): List<SessionEntity>

    /** The time so far ([endedAt] null: still open). Without a measurement (Usage access was taken away) the last one stays. */
    @Query("UPDATE sessions SET endedAt = :endedAt, playedMs = COALESCE(:playedMs, playedMs) WHERE id = :id")
    suspend fun updateSession(id: Long, endedAt: Long?, playedMs: Long?)

    @Query("SELECT gameKey, SUM(playedMs) AS playedMs FROM sessions WHERE playedMs IS NOT NULL GROUP BY gameKey")
    fun observePlayTime(): Flow<List<PlayTimeTotal>>

    @Query("SELECT * FROM covers")
    fun observeCovers(): Flow<List<CoverEntity>>

    @Query("SELECT * FROM covers")
    suspend fun covers(): List<CoverEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putCover(cover: CoverEntity)

    /** One write (one UI refresh) for a whole batch of covers. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putCovers(covers: List<CoverEntity>)

    @Query("DELETE FROM covers WHERE gameKey = :key")
    suspend fun deleteCover(key: String)

    @Query("SELECT * FROM games")
    suspend fun allGames(): List<GameEntity>

    @Query("SELECT gameKey FROM hidden ORDER BY hiddenAt")
    fun observeHidden(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun hide(h: HiddenEntity)

    @Query("DELETE FROM hidden WHERE gameKey = :key")
    suspend fun unhide(key: String)

    @Query("SELECT * FROM sources ORDER BY id")
    suspend fun sources(): List<SourceEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSources(sources: List<SourceEntity>)

    @Query("SELECT * FROM sources ORDER BY platformId, path")
    fun observeSources(): Flow<List<SourceEntity>>

    @Update
    suspend fun updateSource(source: SourceEntity)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun deleteSource(id: Long)

    @Query("SELECT * FROM sources WHERE path = :path")
    suspend fun sourceByPath(path: String): SourceEntity?

    @Query("SELECT * FROM collections ORDER BY id")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collection_items ORDER BY addedAt")
    fun observeCollectionItems(): Flow<List<CollectionItemEntity>>

    @Insert
    suspend fun insertCollection(c: CollectionEntity): Long

    @Query("UPDATE collections SET name = :name WHERE id = :id")
    suspend fun renameCollection(id: Long, name: String)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteCollectionRow(id: Long)

    @Query("DELETE FROM collection_items WHERE collectionId = :id")
    suspend fun clearCollection(id: Long)

    @Transaction
    suspend fun deleteCollection(id: Long) { clearCollection(id); deleteCollectionRow(id) }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addToCollection(item: CollectionItemEntity)

    @Query("DELETE FROM collection_items WHERE collectionId = :id AND gameKey = :key")
    suspend fun removeFromCollection(id: Long, key: String)

    @Query("SELECT COUNT(*) FROM collection_items WHERE collectionId = :id AND gameKey = :key")
    suspend fun inCollection(id: Long, key: String): Int

    @Query("SELECT id FROM collections WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun collectionNamed(name: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavourite(f: FavouriteEntity)

    @Query("DELETE FROM favourites WHERE gameKey = :key")
    suspend fun removeFavourite(key: String)

    @Query("SELECT COUNT(*) FROM favourites WHERE gameKey = :key")
    suspend fun isFavourite(key: String): Int

    @Query("SELECT gameKey FROM favourites ORDER BY addedAt")
    suspend fun favouriteKeys(): List<String>

    @Query("UPDATE favourites SET addedAt = :position WHERE gameKey = :key")
    suspend fun setFavouritePosition(key: String, position: Long)

    /** Favourites sort by addedAt, so a chosen order is stored as 0, 1, 2…; ones added later (a timestamp) go after. */
    @Transaction
    suspend fun setFavouriteOrder(keys: List<String>) = keys.forEachIndexed { i, key -> setFavouritePosition(key, i.toLong()) }

    // --- Games whose file moved -------------------------------------------------------------------

    /** Every game key the user's data (favourites, play time, covers…) hangs on, whether or not the game is here. */
    @Query(
        "SELECT gameKey FROM favourites UNION SELECT gameKey FROM plays UNION SELECT gameKey FROM sessions " +
            "UNION SELECT gameKey FROM covers UNION SELECT gameKey FROM hidden UNION SELECT gameKey FROM collection_items",
    )
    suspend fun userDataKeys(): List<String>

    @Query("UPDATE OR IGNORE favourites SET gameKey = :new WHERE gameKey = :old") suspend fun moveFavouriteKey(old: String, new: String)
    @Query("UPDATE OR IGNORE hidden SET gameKey = :new WHERE gameKey = :old") suspend fun moveHiddenKey(old: String, new: String)
    @Query("UPDATE OR IGNORE covers SET gameKey = :new WHERE gameKey = :old") suspend fun moveCoverKey(old: String, new: String)
    @Query("UPDATE OR IGNORE collection_items SET gameKey = :new WHERE gameKey = :old") suspend fun moveCollectionKey(old: String, new: String)
    @Query("UPDATE sessions SET gameKey = :new WHERE gameKey = :old") suspend fun moveSessionKey(old: String, new: String)
    @Query("DELETE FROM collection_items WHERE gameKey = :key") suspend fun removeFromCollections(key: String)
    @Query("DELETE FROM plays WHERE gameKey = :key") suspend fun deletePlay(key: String)
    @Query("SELECT * FROM plays WHERE gameKey = :key") suspend fun play(key: String): PlayEntity?

    /**
     * Moves everything stored for a game onto its new key ([moves]: old -> new). Where the new key already has its own
     * (a cover, say), that stays; launches are added together.
     */
    @Transaction
    suspend fun moveKeys(moves: Map<String, String>) = moves.forEach { (old, new) ->
        moveFavouriteKey(old, new); removeFavourite(old)
        moveHiddenKey(old, new); unhide(old)
        moveCoverKey(old, new); deleteCover(old)
        moveCollectionKey(old, new); removeFromCollections(old)
        moveSessionKey(old, new)
        play(old)?.let { was ->
            val now = play(new)
            insertPlays(listOf(PlayEntity(new, maxOf(was.lastPlayedAt, now?.lastPlayedAt ?: 0), was.launchCount + (now?.launchCount ?: 0))))
            deletePlay(old)
        }
    }

    // --- Backup and restore ---------------------------------------------------------------------

    @Query("SELECT * FROM favourites ORDER BY addedAt") suspend fun favourites(): List<FavouriteEntity>
    @Query("SELECT * FROM plays") suspend fun plays(): List<PlayEntity>
    @Query("SELECT * FROM sessions ORDER BY startedAt") suspend fun sessions(): List<SessionEntity>
    @Query("SELECT * FROM hidden ORDER BY hiddenAt") suspend fun hiddenItems(): List<HiddenEntity>
    @Query("SELECT * FROM collections ORDER BY id") suspend fun collections(): List<CollectionEntity>
    @Query("SELECT * FROM collection_items ORDER BY addedAt") suspend fun collectionItems(): List<CollectionItemEntity>

    @Query("DELETE FROM favourites") suspend fun clearFavourites()
    @Query("DELETE FROM plays") suspend fun clearPlays()
    @Query("DELETE FROM sessions") suspend fun clearSessions()
    @Query("DELETE FROM covers") suspend fun clearCovers()
    @Query("DELETE FROM hidden") suspend fun clearHidden()
    @Query("DELETE FROM collection_items") suspend fun clearCollectionItems()
    @Query("DELETE FROM collections") suspend fun clearCollections()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFavourites(rows: List<FavouriteEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPlays(rows: List<PlayEntity>)
    @Insert suspend fun insertSessions(rows: List<SessionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertHidden(rows: List<HiddenEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCollections(rows: List<CollectionEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCollectionItems(rows: List<CollectionItemEntity>)

    /**
     * Replaces everything the user built up (favourites, launches, play time, covers, hidden items, collections) in
     * one go, so a failed restore leaves the library as it was. Folders and the games list aren't touched.
     */
    @Transaction
    suspend fun restore(
        favourites: List<FavouriteEntity>, plays: List<PlayEntity>, sessions: List<SessionEntity>, covers: List<CoverEntity>,
        hidden: List<HiddenEntity>, collections: List<CollectionEntity>, items: List<CollectionItemEntity>,
    ) {
        clearFavourites(); clearPlays(); clearSessions(); clearCovers(); clearHidden(); clearCollectionItems(); clearCollections()
        insertFavourites(favourites); insertPlays(plays); insertSessions(sessions); putCovers(covers)
        insertHidden(hidden); insertCollections(collections); insertCollectionItems(items)
    }
}
