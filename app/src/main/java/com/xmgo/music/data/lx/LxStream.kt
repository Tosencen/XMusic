package com.xmgo.music.data.lx

import com.xmgo.music.plugin.model.Song

/**
 * 落雪音源的伪音源（sourceId）。
 *
 * 落雪音源不提供搜索（它只是「给已知歌曲换一条取流线路」），
 * 所以它以伪音源的身份出现在「选择音源」面板里：点它 = 用这个落雪脚本给当前这首歌取流。
 */
const val LX_SOURCE_ID = "lx"

/**
 * 落雪伪音源的条目编解码。
 *
 * rawId 用 `|` 分隔四段：落雪音源 id、落雪平台 key、原曲的插件 sourceId、原曲的平台歌曲 id。
 * 用 `|` 而不是 `:` 是为了不与 mediaId 的 `sourceId:rawId` 分隔符打架。
 *
 * 保留原曲的 sourceId 是为了让歌词/详情还能回到原平台查 —— 落雪只管取流，
 * 不负责歌词。
 */
object LxStream {
    private const val SEP = '|'

    /** 原曲 → 落雪伪音源条目。 */
    fun songOf(record: LxSourceRecord, platform: String, origin: Song): Song = Song(
        id = "${LX_SOURCE_ID}:${encode(record.id, platform, origin.sourceId, origin.rawId)}",
        name = origin.name,
        artists = origin.artists,
        album = origin.album,
        durationMs = origin.durationMs,
        artworkUrl = origin.artworkUrl,
        sourceId = LX_SOURCE_ID,
        rawId = encode(record.id, platform, origin.sourceId, origin.rawId)
    )

    /** 解析 rawId → (落雪音源 id, 平台 key, 原曲 sourceId, 原曲平台 id)；不是落雪条目返回 null。 */
    fun parse(rawId: String): LxEntry? {
        val parts = rawId.split(SEP)
        if (parts.size != 4) return null
        return LxEntry(parts[0], parts[1], parts[2], parts[3])
    }

    private fun encode(vararg parts: String): String = parts.joinToString(SEP.toString())
}

/** 落雪伪音源条目的解码结果。 */
data class LxEntry(
    /** 落雪音源 id。 */
    val recordId: String,
    /** 落雪平台 key（kw/kg/tx/wy/mg/qs）。 */
    val platform: String,
    /** 原曲所在插件的 sourceId。 */
    val originSourceId: String,
    /** 原曲在该平台上的歌曲 id。 */
    val originRawId: String
)
