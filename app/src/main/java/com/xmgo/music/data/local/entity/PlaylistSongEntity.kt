package com.xmgo.music.data.local.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * 歌单条目：以全局 mediaId 定位，同时冗余锚点元数据。
 *
 * 为什么不只存 mediaId：插件可能卸载、网盘可能换账号、本地文件可能丢失；
 * 列表展示必须零网络、零插件依赖，播放时才按 [kind] 实时解析。
 *
 * mediaId 约定（三类互不冲突）：
 * - local  : `local:<MediaStore _ID>`
 * - plugin : `<sourceId>:<rawId>`
 * - cloud  : `cloud/<sourceType>/<fileId>`
 */
@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "mediaId"],
    indices = [Index("mediaId"), Index("canonicalKey")]
)
data class PlaylistSongEntity(
    val playlistId: String,
    val mediaId: String,
    /** 排序位；重排时整表重写为 0..n-1。 */
    val position: Int,
    /** "local" | "plugin" | "cloud" */
    val kind: String,
    val addedAt: Long = System.currentTimeMillis(),
    val title: String,
    val artist: String = "",
    val album: String? = null,
    val durationMs: Long = 0,
    val artworkUri: String? = null,
    /** plugin: sourceId；cloud: sourceType.name；local: null */
    val sourceId: String? = null,
    /** plugin: rawId；cloud: fileId；local: MediaStore _ID 字符串 */
    val rawId: String? = null,
    /** 插件 Song 完整 JSON 快照，用于重建 SongStore 与未来的多源换源。 */
    val rawSongJson: String? = null,
    /** 归一化同曲键（跨源合并用，v4 起）；空串表示未计算。 */
    val canonicalKey: String = ""
) {
    companion object {
        const val KIND_LOCAL = "local"
        const val KIND_PLUGIN = "plugin"
        const val KIND_CLOUD = "cloud"
    }
}
