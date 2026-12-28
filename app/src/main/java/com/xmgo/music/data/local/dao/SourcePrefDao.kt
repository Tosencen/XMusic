package com.xmgo.music.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.xmgo.music.data.local.entity.SourcePrefEntity
import kotlinx.coroutines.flow.Flow

/** 音源偏好 DAO（固定首选音源 + 音源优先级）。 */
@Dao
interface SourcePrefDao {
    @Query("SELECT * FROM source_prefs ORDER BY priority ASC, sourceId ASC")
    fun observeAll(): Flow<List<SourcePrefEntity>>

    @Query("SELECT * FROM source_prefs WHERE pinned = 1 LIMIT 1")
    suspend fun getPinned(): SourcePrefEntity?

    @Query("SELECT * FROM source_prefs WHERE sourceId = :sourceId")
    suspend fun get(sourceId: String): SourcePrefEntity?

    @Upsert
    suspend fun upsert(pref: SourcePrefEntity)

    @Query("UPDATE source_prefs SET pinned = 0")
    suspend fun clearPinned()

    @Query("DELETE FROM source_prefs")
    suspend fun clearAll()
}
