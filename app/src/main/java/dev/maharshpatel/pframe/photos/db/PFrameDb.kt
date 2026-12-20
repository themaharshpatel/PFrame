package dev.maharshpatel.pframe.photos.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * One row of the pool (F03 section 1). Normal rows have [isMemory] false and belong to one
 * [generation]; memory rows have the key `mem:<asset id>`, [generation] 0 and survive rebuilds.
 *
 * The primary key is (`id`, `generation`), not `id` alone, so a rebuild can insert the new
 * generation next to the old one and drop it again on failure (decision in `docs/DECISIONS.md`).
 */
@Entity(
    tableName = "pool_asset",
    primaryKeys = ["id", "generation"],
    indices = [
        Index(value = ["generation", "sort_key"]),
        Index(value = ["is_memory", "memory_date"]),
    ],
)
data class PoolAssetEntity(
    /** Asset id, or `mem:<asset id>` for a memory row. */
    @ColumnInfo(name = "id") val id: String,
    /** Width in px, 0 if unknown. */
    @ColumnInfo(name = "width") val width: Int,
    /** Height in px, 0 if unknown. */
    @ColumnInfo(name = "height") val height: Int,
    /** ISO local date-time the photo was taken, if known. */
    @ColumnInfo(name = "taken_at") val takenAt: String?,
    /** Build generation; 0 for memory rows. */
    @ColumnInfo(name = "generation") val generation: Int,
    /** Order key; the lowest unshown key is shown next. */
    @ColumnInfo(name = "sort_key") val sortKey: Long,
    /** True for an "On this day" row. */
    @ColumnInfo(name = "is_memory") val isMemory: Boolean,
    /** ISO date the memory row is for, null for normal rows. */
    @ColumnInfo(name = "memory_date") val memoryDate: String?,
)

/** A pool key shown in the current cycle. */
@Entity(tableName = "shown", primaryKeys = ["asset_id"])
data class ShownEntity(
    /** Pool key (asset id or `mem:<id>`). */
    @ColumnInfo(name = "asset_id") val assetId: String,
    /** Cycle it was shown in. */
    @ColumnInfo(name = "cycle") val cycle: Int,
    /** Epoch millis when shown. */
    @ColumnInfo(name = "shown_at") val shownAt: Long,
)

/** An asset in an excluded album or showing an excluded person (filters memories). */
@Entity(tableName = "excluded_asset", primaryKeys = ["id"])
data class ExcludedAssetEntity(
    /** Asset id. */
    @ColumnInfo(name = "id") val id: String,
)

/** The pool's single state row (`key` is always 0). */
@Entity(tableName = "pool_meta", primaryKeys = ["key"])
data class PoolMetaEntity(
    /** Always 0. */
    @ColumnInfo(name = "key") val key: Int = 0,
    /** Generation of the committed pool; 0 before the first build. */
    @ColumnInfo(name = "generation") val generation: Int = 0,
    /** Epoch millis of the last committed build, 0 if none. */
    @ColumnInfo(name = "built_at") val builtAt: Long = 0,
    /** Hash of the query the pool was built with, null if none. */
    @ColumnInfo(name = "query_hash") val queryHash: String? = null,
    /** Current cycle number. */
    @ColumnInfo(name = "cycle") val cycle: Int = 0,
    /** ISO date whose memories were loaded, null if none. */
    @ColumnInfo(name = "memories_date") val memoriesDate: String? = null,
)

/** All queries of the pool. */
@Dao
interface PoolDao {

    /** The meta row, null before the first write. */
    @Query("SELECT * FROM pool_meta WHERE `key` = 0")
    suspend fun meta(): PoolMetaEntity?

    /** Writes the meta row. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(meta: PoolMetaEntity)

    /** Inserts pool rows. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAssets(rows: List<PoolAssetEntity>)

    /** Number of normal rows in [generation]. */
    @Query("SELECT COUNT(*) FROM pool_asset WHERE is_memory = 0 AND generation = :generation")
    suspend fun countNormal(generation: Int): Int

    /** Deletes normal rows of [generation]. */
    @Query("DELETE FROM pool_asset WHERE is_memory = 0 AND generation = :generation")
    suspend fun deleteGeneration(generation: Int)

    /** Deletes normal rows of every generation except [generation]. */
    @Query("DELETE FROM pool_asset WHERE is_memory = 0 AND generation != :generation")
    suspend fun deleteOtherGenerations(generation: Int)

    /** Removes `shown` entries whose key is no longer in the pool. */
    @Query("DELETE FROM shown WHERE asset_id NOT IN (SELECT id FROM pool_asset)")
    suspend fun deleteOrphanShown()

    /**
     * Candidates in order: normal rows of [generation] (skipping those that are a memory
     * [today]) and, if [withMemories], memory rows of [today]; none shown in [cycle].
     */
    @Query(
        """
        SELECT * FROM (
            SELECT p.* FROM pool_asset p
            WHERE p.is_memory = 0 AND p.generation = :generation
              AND NOT EXISTS (SELECT 1 FROM pool_asset m WHERE m.id = 'mem:' || p.id AND m.memory_date = :today)
              AND NOT EXISTS (SELECT 1 FROM shown s WHERE s.asset_id = p.id AND s.cycle = :cycle)
            UNION ALL
            SELECT p.* FROM pool_asset p
            WHERE :withMemories AND p.is_memory = 1 AND p.memory_date = :today
              AND NOT EXISTS (SELECT 1 FROM shown s WHERE s.asset_id = p.id AND s.cycle = :cycle)
        )
        ORDER BY sort_key, id
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun unshown(
        generation: Int,
        today: String,
        cycle: Int,
        withMemories: Boolean,
        limit: Int,
        offset: Int,
    ): List<PoolAssetEntity>

    /** Rows shown in this cycle, least recently shown first (offline fallback). */
    @Query(
        """
        SELECT p.* FROM pool_asset p JOIN shown s ON s.asset_id = p.id
        WHERE (p.is_memory = 0 AND p.generation = :generation) OR (p.is_memory = 1 AND p.memory_date = :today)
        ORDER BY s.shown_at, p.sort_key, p.id
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun shownOldestFirst(generation: Int, today: String, limit: Int, offset: Int): List<PoolAssetEntity>

    /** Memory rows of [date] in order. */
    @Query("SELECT * FROM pool_asset WHERE is_memory = 1 AND memory_date = :date ORDER BY sort_key, id")
    suspend fun memories(date: String): List<PoolAssetEntity>

    /** All memory rows, any date. */
    @Query("SELECT * FROM pool_asset WHERE is_memory = 1")
    suspend fun allMemories(): List<PoolAssetEntity>

    /** Deletes memory rows not of [date]. */
    @Query("DELETE FROM pool_asset WHERE is_memory = 1 AND (memory_date IS NULL OR memory_date != :date)")
    suspend fun deleteMemoriesNotOf(date: String)

    /** Deletes every memory row. */
    @Query("DELETE FROM pool_asset WHERE is_memory = 1")
    suspend fun deleteAllMemories()

    /** Deletes memory rows whose asset is in `excluded_asset`. */
    @Query("DELETE FROM pool_asset WHERE is_memory = 1 AND substr(id, 5) IN (SELECT id FROM excluded_asset)")
    suspend fun deleteExcludedMemories()

    /** Sets the sort key of row [id] in [generation]. */
    @Query("UPDATE pool_asset SET sort_key = :sortKey WHERE id = :id AND generation = :generation")
    suspend fun setSortKey(id: String, generation: Int, sortKey: Long)

    /** Up to [limit] normal row ids of [generation] after [afterId], by id. */
    @Query("SELECT id FROM pool_asset WHERE is_memory = 0 AND generation = :generation AND id > :afterId ORDER BY id LIMIT :limit")
    suspend fun idsAfter(generation: Int, afterId: String, limit: Int): List<String>

    /** Lowest and highest sort keys of unshown normal rows of [generation]. */
    @Query(
        """
        SELECT MIN(sort_key) AS low, MAX(sort_key) AS high FROM pool_asset p
        WHERE p.is_memory = 0 AND p.generation = :generation
          AND NOT EXISTS (SELECT 1 FROM shown s WHERE s.asset_id = p.id AND s.cycle = :cycle)
        """,
    )
    suspend fun unshownKeyRange(generation: Int, cycle: Int): KeyRange

    /** Lowest and highest sort keys of normal rows of [generation]. */
    @Query("SELECT MIN(sort_key) AS low, MAX(sort_key) AS high FROM pool_asset WHERE is_memory = 0 AND generation = :generation")
    suspend fun keyRange(generation: Int): KeyRange

    /** Highest sort key of any row. */
    @Query("SELECT MAX(sort_key) FROM pool_asset")
    suspend fun maxSortKey(): Long?

    /** Rows with key [id] or [memId], any generation. */
    @Query("SELECT * FROM pool_asset WHERE id = :id OR id = :memId")
    suspend fun rowsFor(id: String, memId: String): List<PoolAssetEntity>

    /** Deletes rows with key [id] or [memId]. */
    @Query("DELETE FROM pool_asset WHERE id = :id OR id = :memId")
    suspend fun deleteRows(id: String, memId: String)

    /** Records shown keys. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShown(rows: List<ShownEntity>)

    /** Deletes shown entries of [id] and [memId]. */
    @Query("DELETE FROM shown WHERE asset_id = :id OR asset_id = :memId")
    suspend fun deleteShown(id: String, memId: String)

    /** Clears `shown`. */
    @Query("DELETE FROM shown")
    suspend fun clearShown()

    /** The [n] most recently shown keys, newest first. */
    @Query("SELECT asset_id FROM shown ORDER BY shown_at DESC, rowid DESC LIMIT :n")
    suspend fun lastShown(n: Int): List<String>

    /** Replaces the exclusion set. */
    @Query("DELETE FROM excluded_asset")
    suspend fun clearExcluded()

    /** Adds to the exclusion set. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExcluded(rows: List<ExcludedAssetEntity>)

    /** All excluded asset ids. */
    @Query("SELECT id FROM excluded_asset")
    suspend fun excludedIds(): List<String>
}

/** Result of a min/max query; both null on an empty set. */
data class KeyRange(
    /** Lowest key. */
    val low: Long?,
    /** Highest key. */
    val high: Long?,
)

/** PFrame's Room database (F03 section 1). Version 1; no destructive migration. */
@Database(
    entities = [PoolAssetEntity::class, ShownEntity::class, ExcludedAssetEntity::class, PoolMetaEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class PFrameDb : RoomDatabase() {

    /** The pool DAO. */
    abstract fun poolDao(): PoolDao

    /** Companion with the builder. */
    companion object {
        /** File name of the database. */
        const val NAME = "pframe.db"

        /** Opens the on-disk database. */
        fun open(context: Context): PFrameDb =
            Room.databaseBuilder(context.applicationContext, PFrameDb::class.java, NAME).build()
    }
}
