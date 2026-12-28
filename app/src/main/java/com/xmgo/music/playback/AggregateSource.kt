package com.xmgo.music.playback

import com.xmgo.music.plugin.model.Song
import java.util.LinkedHashMap

/** 同一录音在多个平台的候选音源集合。 */
data class AggregatedTrack(
    val key: String,
    val title: String,
    val artist: String,
    val candidates: List<Song>
) {
    val primary: Song get() = candidates.first()
    val mediaId: String get() = PluginStream.mediaIdOf(primary)
}

private val PUNCT = Regex("[\\s\\p{Punct}\\p{IsPunctuation}\\u3000-\\u303F\\uFF00-\\uFFEF]+")
private val FEAT = Regex(
    "(?i)\\s*\\((?:feat\\.?|ft\\.?|with)\\s+[^)]*\\)" +
        "|\\s*[-/]?\\s*(?:feat\\.?|ft\\.)\\s+.*"
)

/**
 * 归一化「同一录音」键：大小写、标点、空白、feat 后缀不参与比较。
 * 歌手为空时不跨源合并（避免同名不同曲误合并），退化为按 mediaId 独立。
 */
fun canonicalKey(title: String, artists: List<String>): String {
    val t = PUNCT.replace(FEAT.replace(title, "").lowercase(), "")
    val a = artists.firstOrNull().orEmpty().lowercase().let { PUNCT.replace(it, "") }
    return if (a.isEmpty()) "" else "$t|$a"
}

/** 把多平台搜索结果按同一录音合并，组内候选按 [priority] 排序（主音源优先）。 */
fun aggregateSongs(
    songs: List<Song>,
    priority: List<String> = emptyList()
): List<AggregatedTrack> {
    val distinct = songs.distinctBy { PluginStream.mediaIdOf(it) }
    val groups = LinkedHashMap<String, MutableList<Song>>()
    val solo = mutableListOf<Song>()
    distinct.forEach { song ->
        val key = canonicalKey(song.name, song.artists)
        if (key.isEmpty()) {
            solo.add(song)
        } else {
            groups.getOrPut(key) { mutableListOf() }.add(song)
        }
    }
    fun sortCandidates(list: List<Song>) = list.sortedBy { song ->
        val i = priority.indexOf(song.sourceId)
        if (i < 0) Int.MAX_VALUE else i
    }
    val merged = groups.map { (key, list) ->
        val sorted = sortCandidates(list)
        AggregatedTrack(
            key = key,
            title = sorted.first().name,
            artist = sorted.first().artists.joinToString(" / "),
            candidates = sorted
        )
    }
    val singles = solo.map { song ->
        AggregatedTrack(
            key = "solo:${PluginStream.mediaIdOf(song)}",
            title = song.name,
            artist = song.artists.joinToString(" / "),
            candidates = listOf(song)
        )
    }
    // 保持原搜索结果的首现顺序：以组首曲在 distinct 中的位置排序
    val order = distinct.mapIndexed { i, s -> PluginStream.mediaIdOf(s) to i }.toMap()
    return (merged + singles).sortedBy { order[it.mediaId] ?: Int.MAX_VALUE }
}

/**
 * 播放失败自动换源的状态中心（进程内 LRU）。
 *
 * 由聚合搜索 / 歌单 / 播放队列登记同曲候选；播放失败时按优先级返回下一个
 * 尚未在负缓存中的候选源，避免死循环重试同一个坏源。
 */
object SourceResolver {
    private const val MAX_TRACKS = 512
    private const val FAILURE_TTL_MS = 30_000L

    private val groups = object : LinkedHashMap<String, List<Song>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Song>>) =
            size > MAX_TRACKS
    }
    private val keyOfMediaId = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) =
            size > MAX_TRACKS
    }
    private val failed = mutableMapOf<String, Long>()
    private val lock = Any()

    @Volatile
    var pinnedSourceId: String? = null

    fun register(tracks: List<AggregatedTrack>) {
        synchronized(lock) {
            tracks.forEach { track ->
                groups[track.key] = track.candidates
                track.candidates.forEach { keyOfMediaId[PluginStream.mediaIdOf(it)] = track.key }
            }
        }
    }

    fun register(songs: List<Song>, priority: List<String> = emptyList()) =
        register(aggregateSongs(songs, priority))

    fun candidatesOf(mediaId: String): List<Song> = synchronized(lock) {
        val key = keyOfMediaId[mediaId] ?: return@synchronized emptyList()
        groups[key].orEmpty()
    }

    fun markFailed(mediaId: String) = synchronized(lock) {
        failed[mediaId] = System.currentTimeMillis()
    }

    fun clearFailed(mediaId: String) = synchronized(lock) {
        failed.remove(mediaId)
    }

    /** 返回下一个可换的候选源（跳过负缓存与当前 mediaId）；按固定源优先排序。 */
    fun nextCandidate(mediaId: String): Song? = synchronized(lock) {
        val now = System.currentTimeMillis()
        val candidates = candidatesOf(mediaId)
        val pinned = pinnedSourceId
        val ordered = if (pinned != null) {
            candidates.sortedBy { if (it.sourceId == pinned) 0 else 1 }
        } else candidates
        ordered.firstOrNull { candidate ->
            val id = PluginStream.mediaIdOf(candidate)
            id != mediaId && (failed[id]?.let { now - it >= FAILURE_TTL_MS } != false)
        }
    }
}
