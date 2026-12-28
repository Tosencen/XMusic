package com.xmgo.music.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.xmgo.music.data.local.entity.PlaylistEntity
import com.xmgo.music.data.local.entity.PlaylistSongEntity
import kotlinx.coroutines.flow.Flow

/** 自建歌单 DAO。不在数据库层用外键，删除歌单时在事务里同步清条目（schema 更稳）。 */
@Dao
interface PlaylistDao {

    @Query("SELECT * FROM playlists ORDER BY sortOrder ASC, createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylist(id: String): PlaylistEntity?

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    fun observeSongs(playlistId: String): Flow<List<PlaylistSongEntity>>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getSongs(playlistId: String): List<PlaylistSongEntity>

    @Query("SELECT playlistId FROM playlist_songs WHERE mediaId = :mediaId")
    suspend fun playlistIdsContaining(mediaId: String): List<String>

    @Query("SELECT MAX(position) FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: String): Int?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity)

    @Upsert
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongs(songs: List<PlaylistSongEntity>): LongArray

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND mediaId IN (:mediaIds)")
    suspend fun deleteSongs(playlistId: String, mediaIds: Collection<String>)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun deleteAllSongs(playlistId: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistOnly(playlistId: String)

    @Transaction
    suspend fun deletePlaylist(playlistId: String) {
        deleteAllSongs(playlistId)
        deletePlaylistOnly(playlistId)
    }

    /** 整表重写排序位，保证 position 连续且无重复。 */
    @Transaction
    suspend fun reorder(playlistId: String, orderedMediaIds: List<String>) {
        val byMediaId = getSongsByMediaIds(playlistId).associateBy { it.mediaId }
        val next = orderedMediaIds.mapIndexedNotNull { index, mediaId ->
            byMediaId[mediaId]?.copy(position = index)
        }
        deleteAllSongs(playlistId)
        if (next.isNotEmpty()) insertSongs(next)
    }

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun getSongsByMediaIds(playlistId: String): List<PlaylistSongEntity>
}
