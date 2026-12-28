package com.xmgo.music.data.playlists

import com.xmgo.music.data.local.dao.LocalSongDao
import com.xmgo.music.data.local.dao.PlaylistDao
import com.xmgo.music.data.local.entity.LocalSongEntity
import com.xmgo.music.data.local.entity.PlaylistEntity
import com.xmgo.music.data.local.entity.PlaylistSongEntity
import com.xmgo.music.playback.CloudSourceType
import com.xmgo.music.playback.CloudStream
import com.xmgo.music.playback.CloudTrack
import com.xmgo.music.playback.PlayableEntry
import com.xmgo.music.playback.PluginStream
import com.xmgo.music.playback.SongStore
import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import java.util.UUID

/** 可加入歌单的曲目锚点（三类来源统一入口）。 */
sealed interface PlaylistAnchor {
    val mediaId: String
    val title: String
    val artist: String
    val album: String?
    val durationMs: Long
    val artworkUri: String?

    data class Local(val song: LocalSongEntity) : PlaylistAnchor {
        override val mediaId: String get() = song.mediaId
        override val title: String get() = song.title
        override val artist: String get() = song.artist
        override val album: String? get() = song.album
        override val durationMs: Long get() = song.durationMs
        override val artworkUri: String? get() = null
    }

    data class Plugin(val song: Song) : PlaylistAnchor {
        override val mediaId: String get() = PluginStream.mediaIdOf(song)
        override val title: String get() = song.name
        override val artist: String get() = song.artists.joinToString(" / ")
        override val album: String? get() = song.album
        override val durationMs: Long get() = song.durationMs
        override val artworkUri: String? get() = song.artworkUrl
    }

    data class Cloud(val track: CloudTrack) : PlaylistAnchor {
        override val mediaId: String get() = CloudStream.mediaIdOf(track)
        /** 保留原始文件名（含扩展名）：CloudTrack.toMediaItem 会自己截扩展名，往返无损。 */
        override val title: String get() = track.name
        override val artist: String get() = track.sourceType.displayName
        override val album: String? get() = null
        override val durationMs: Long get() = 0
        override val artworkUri: String? get() = null
    }
}

/** 解析后的歌单条目：entry 为 null 表示来源当前不可用（插件卸载 / 文件消失 / 账号退出）。 */
data class ResolvedPlaylistEntry(
    val anchor: PlaylistSongEntity,
    val entry: PlayableEntry?,
    val unavailableReason: String? = null
)

/**
 * 自建跨源歌单仓库：负责锚点持久化与播放时实时解析。
 *
 * 列表展示只读 Room，不碰插件与网络；播放时才按 kind 解析为 PlayableEntry，
 * 交给 playEntriesStaged 做秒开 + 后台补队列。
 */
class PlaylistRepository(
    private val playlistDao: PlaylistDao,
    private val localSongDao: LocalSongDao,
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    fun observePlaylists(): Flow<List<PlaylistEntity>> = playlistDao.observePlaylists()

    fun observeSongs(playlistId: String): Flow<List<PlaylistSongEntity>> =
        playlistDao.observeSongs(playlistId)

    suspend fun playlistsContaining(mediaId: String): List<String> =
        playlistDao.playlistIdsContaining(mediaId)

    suspend fun create(name: String): String {
        val id = UUID.randomUUID().toString()
        playlistDao.insertPlaylist(PlaylistEntity(id = id, name = name.trim()))
        return id
    }

    suspend fun rename(playlistId: String, name: String) {
        val current = playlistDao.getPlaylist(playlistId) ?: return
        playlistDao.upsertPlaylist(
            current.copy(name = name.trim(), updatedAt = System.currentTimeMillis())
        )
    }

    suspend fun delete(playlistId: String) = playlistDao.deletePlaylist(playlistId)

    /** 批量添加，按 mediaId 去重；返回实际新增条数。 */
    suspend fun add(playlistId: String, anchors: List<PlaylistAnchor>): Int {
        if (anchors.isEmpty()) return 0
        var next = playlistDao.maxPosition(playlistId)?.plus(1) ?: 0
        val distinct = anchors.distinctBy { it.mediaId }
        val rows = distinct.map { anchor ->
            PlaylistSongEntity(
                playlistId = playlistId,
                mediaId = anchor.mediaId,
                position = next++,
                kind = kindOf(anchor),
                title = anchor.title,
                artist = anchor.artist,
                album = anchor.album,
                durationMs = anchor.durationMs,
                artworkUri = anchor.artworkUri,
                sourceId = sourceIdOf(anchor),
                rawId = rawIdOf(anchor),
                rawSongJson = (anchor as? PlaylistAnchor.Plugin)?.song
                    ?.let { runCatching { json.encodeToString(Song.serializer(), it) }.getOrNull() },
                canonicalKey = com.xmgo.music.playback.canonicalKey(
                    anchor.title,
                    anchor.artist.split(" / ").filter { it.isNotBlank() }
                )
            )
        }
        return playlistDao.insertSongs(rows).size
    }

    suspend fun remove(playlistId: String, mediaIds: Collection<String>) {
        if (mediaIds.isEmpty()) return
        playlistDao.deleteSongs(playlistId, mediaIds)
    }

    suspend fun reorder(playlistId: String, orderedMediaIds: List<String>) =
        playlistDao.reorder(playlistId, orderedMediaIds)

    /** 实时解析整份歌单。不可用的条目保留在列表中，但 entry = null 供 UI 灰显。 */
    suspend fun resolve(playlistId: String): List<ResolvedPlaylistEntry> =
        playlistDao.getSongs(playlistId).map { anchor ->
            when (anchor.kind) {
                PlaylistSongEntity.KIND_LOCAL -> {
                    val id = anchor.rawId?.toLongOrNull()
                    val song = id?.let { localSongDao.getById(it) }
                    if (song != null) {
                        ResolvedPlaylistEntry(anchor, PlayableEntry.Local(song))
                    } else {
                        ResolvedPlaylistEntry(anchor, null, "本地文件已移除")
                    }
                }

                PlaylistSongEntity.KIND_PLUGIN -> {
                    val song = runCatching {
                        anchor.rawSongJson?.let { json.decodeFromString(Song.serializer(), it) }
                    }.getOrNull() ?: Song(
                        id = anchor.mediaId,
                        name = anchor.title,
                        artists = anchor.artist.split(" / ").filter { it.isNotBlank() },
                        album = anchor.album,
                        durationMs = anchor.durationMs,
                        artworkUrl = anchor.artworkUri,
                        sourceId = anchor.sourceId.orEmpty(),
                        rawId = anchor.rawId ?: anchor.mediaId.substringAfter(':')
                    )
                    SongStore.put(song)
                    ResolvedPlaylistEntry(anchor, PlayableEntry.Online(song))
                }

                PlaylistSongEntity.KIND_CLOUD -> {
                    val type = runCatching {
                        anchor.sourceId?.let { CloudSourceType.valueOf(it) }
                    }.getOrNull()
                    if (type != null && !anchor.rawId.isNullOrBlank()) {
                        ResolvedPlaylistEntry(
                            anchor,
                            PlayableEntry.Cloud(CloudTrack(anchor.rawId, anchor.title, 0, type))
                        )
                    } else {
                        ResolvedPlaylistEntry(anchor, null, "网盘来源不可用")
                    }
                }

                else -> ResolvedPlaylistEntry(anchor, null, "未知来源")
            }
        }

    /** 只取当前可播放的条目，供「播放全部」使用。 */
    suspend fun playableEntries(playlistId: String): List<PlayableEntry> =
        resolve(playlistId).mapNotNull { it.entry }

    private fun kindOf(anchor: PlaylistAnchor): String = when (anchor) {
        is PlaylistAnchor.Local -> PlaylistSongEntity.KIND_LOCAL
        is PlaylistAnchor.Plugin -> PlaylistSongEntity.KIND_PLUGIN
        is PlaylistAnchor.Cloud -> PlaylistSongEntity.KIND_CLOUD
    }

    private fun sourceIdOf(anchor: PlaylistAnchor): String? = when (anchor) {
        is PlaylistAnchor.Local -> null
        is PlaylistAnchor.Plugin -> anchor.song.sourceId
        is PlaylistAnchor.Cloud -> anchor.track.sourceType.name
    }

    private fun rawIdOf(anchor: PlaylistAnchor): String? = when (anchor) {
        is PlaylistAnchor.Local -> anchor.song.id.toString()
        is PlaylistAnchor.Plugin -> anchor.song.rawId
        is PlaylistAnchor.Cloud -> anchor.track.fileId
    }
}
