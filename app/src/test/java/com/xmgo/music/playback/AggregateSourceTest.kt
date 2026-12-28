package com.xmgo.music.playback

import com.xmgo.music.plugin.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 聚合搜索与自动换源核心逻辑单测。 */
class AggregateSourceTest {

    private fun song(id: String, sourceId: String, name: String, artist: String) = Song(
        id = id,
        name = name,
        artists = listOf(artist),
        sourceId = sourceId,
        rawId = id
    )

    @Test
    fun canonicalKey_normalizesCasePunctuationAndFeat() {
        val a = canonicalKey("Know My Name (feat. Sofia)", listOf("True Damage"))
        val b = canonicalKey("know my name", listOf("true damage"))
        val c = canonicalKey("Know My Name！", listOf("True Damage"))
        assertEquals(a, b)
        assertEquals(a, c)
        // 歌手为空时不生成合并键，避免同名不同曲误合并
        assertEquals("", canonicalKey("Know My Name", emptyList()))
    }

    @Test
    fun aggregateSongs_mergesSameRecordingByPriority() {
        val songs = listOf(
            song("q1", "qq", "起风了", "买辣椒也用券"),
            song("n1", "netease", "起风了 (feat. 某)", "买辣椒也用券"),
            song("k1", "kuwo", "起风了", "买辣椒也用券"),
            song("o1", "netease", "别送我", "陈鸿宇")
        )
        val merged = aggregateSongs(songs, priority = listOf("netease", "qq", "kuwo"))
        assertEquals(2, merged.size)
        assertEquals(3, merged[0].candidates.size)
        assertEquals("netease:n1", merged[0].mediaId)
        assertEquals(
            listOf("netease:n1", "qq:q1", "kuwo:k1"),
            merged[0].candidates.map { PluginStream.mediaIdOf(it) }
        )
    }

    @Test
    fun sourceResolver_rotatesCandidatesAndRespectsNegativeCache() {
        SourceResolver.pinnedSourceId = null
        val songs = listOf(
            song("q1", "qq", "起风了", "买辣椒也用券"),
            song("n1", "netease", "起风了", "买辣椒也用券"),
            song("k1", "kuwo", "起风了", "买辣椒也用券")
        )
        SourceResolver.register(songs, priority = listOf("qq", "netease", "kuwo"))
        assertEquals("netease:n1", SourceResolver.nextCandidate("qq:q1")?.let { PluginStream.mediaIdOf(it) })
        SourceResolver.markFailed("qq:q1")
        assertEquals("netease:n1", SourceResolver.nextCandidate("qq:q1")?.let { PluginStream.mediaIdOf(it) })
        SourceResolver.markFailed("netease:n1")
        assertEquals("kuwo:k1", SourceResolver.nextCandidate("qq:q1")?.let { PluginStream.mediaIdOf(it) })
        SourceResolver.markFailed("kuwo:k1")
        assertNull(SourceResolver.nextCandidate("qq:q1"))
        SourceResolver.clearFailed("netease:n1")
        assertEquals("netease:n1", SourceResolver.nextCandidate("qq:q1")?.let { PluginStream.mediaIdOf(it) })
    }
}
