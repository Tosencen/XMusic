package com.xmgo.music.data.lx

import com.xmgo.music.plugin.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 落雪协议层单测：能力表解析、请求负载构造、音质降级链、条目编解码。 */
class LxProtocolTest {

    @Test
    fun parseInit_readsCapabilityTable() {
        val data = """
            {"status":"true","info":{"sources":{
              "wy":{"type":"music","actions":["musicUrl"],"qualitys":["128k","320k","flac"]},
              "kw":{"type":"music","actions":["musicUrl"],"qualitys":["128k"]}
            }}}
        """.trimIndent()
        val caps = LxProtocol.parseInit(data)
        assertEquals(2, caps.size)
        assertTrue(caps.containsKey("wy"))
        assertEquals(listOf("128k", "320k", "flac"), caps["wy"]?.qualities)
        assertEquals(listOf("musicUrl"), caps["kw"]?.actions)
    }

    @Test
    fun parseInit_rejectsFailedStatus() {
        val data = """{"status":"false","errorMessage":"脚本崩了"}"""
        val error = runCatching { LxProtocol.parseInit(data) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertEquals("脚本崩了", error?.message)
    }

    @Test
    fun parseInit_dropsUnknownPlatformAndEmptyActions() {
        val data = """
            {"status":"true","info":{"sources":{
              "wy":{"type":"music","actions":["musicUrl"],"qualitys":["128k"]},
              "xx":{"type":"music","actions":["musicUrl"],"qualitys":["128k"]},
              "kw":{"type":"music","actions":[],"qualitys":["128k"]},
              "tx":{"type":"video","actions":["musicUrl"],"qualitys":["128k"]}
            }}}
        """.trimIndent()
        val caps = LxProtocol.parseInit(data)
        // xx 不在白名单、kw 没有可用动作、tx 不是 music —— 全部剔除
        assertEquals(setOf("wy"), caps.keys)
    }

    @Test
    fun requestPayload_carriesSongFields() {
        val song = Song(
            id = "qq:mid123",
            name = "晴天",
            artists = listOf("周杰伦"),
            album = "叶惠美",
            durationMs = 269_000,
            sourceId = "qq",
            rawId = "mid123"
        )
        val payload = LxProtocol.requestPayload("tx", "320k", song)
        assertEquals("tx", payload["source"]?.toString()?.trim('"'))
        assertEquals("musicUrl", payload["action"]?.toString()?.trim('"'))
        val info = payload["info"] as kotlinx.serialization.json.JsonObject
        assertEquals("320k", (info["type"] as kotlinx.serialization.json.JsonPrimitive).content)
        val musicInfo = info["musicInfo"] as kotlinx.serialization.json.JsonObject
        assertEquals("mid123", (musicInfo["songmid"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("晴天", (musicInfo["name"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("周杰伦", (musicInfo["singer"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("04:29", (musicInfo["interval"] as kotlinx.serialization.json.JsonPrimitive).content)
    }

    @Test
    fun attemptQualities_degradesWhenPreferredTierMissing() {
        val capability = LxCapability(qualities = listOf("128k"))
        // 用户要无损，脚本只有 128k → 降级链最终落到 128k
        val tiers = LxProtocol.attemptQualities(capability, "flac")
        assertEquals(listOf("128k"), tiers)
        // 脚本一个档都没声明 → 交 null 让脚本自己挑
        val empty = LxProtocol.attemptQualities(LxCapability(), "auto")
        assertEquals(listOf<String?>(null), empty)
    }

    @Test
    fun preferredQualities_respectsDeclaredTiers() {
        val capability = LxCapability(qualities = listOf("320k", "flac"))
        assertEquals(listOf("flac"), LxProtocol.preferredQualities(capability, "flac"))
        assertEquals(listOf("320k"), LxProtocol.preferredQualities(capability, "320k"))
        // hires 降级链是 hires→flac24bit→flac→sq，脚本只声明了 flac → 落到 flac
        assertEquals(listOf("flac"), LxProtocol.preferredQualities(capability, "hires"))
        // 一个档都没声明的脚本不产出偏好链（交给 attemptQualities 兜底）
        assertTrue(LxProtocol.preferredQualities(LxCapability(), "hires").isEmpty())
    }

    @Test
    fun lxStream_roundTripsEntry() {
        val origin = Song(
            id = "netease:12345",
            name = "测试",
            artists = listOf("歌手"),
            sourceId = "netease",
            rawId = "12345"
        )
        val record = LxSourceRecord(id = "lx_abc", name = "测试音源")
        val entry = LxStream.songOf(record, "wy", origin)
        assertEquals(LX_SOURCE_ID, entry.sourceId)

        val parsed = LxStream.parse(entry.rawId)
        assertNotNull(parsed)
        assertEquals("lx_abc", parsed?.recordId)
        assertEquals("wy", parsed?.platform)
        assertEquals("netease", parsed?.originSourceId)
        assertEquals("12345", parsed?.originRawId)
    }

    @Test
    fun lxStream_rejectsNonLxRawId() {
        assertNull(LxStream.parse("12345"))
        assertNull(LxStream.parse("a|b|c"))
    }

    @Test
    fun scriptHeaders_readsMetadata() {
        val script = """
            /**
             * @name 我的音源
             * @description 测试用
             * @version 1.2.3
             * @author 老陈
             * @homepage https://example.com
             */
            console.log('hi')
        """.trimIndent()
        val meta = LxScriptHeaders.parse(script)
        assertEquals("我的音源", meta.name)
        assertEquals("测试用", meta.description)
        assertEquals("1.2.3", meta.version)
        assertEquals("老陈", meta.author)
    }

    @Test
    fun scriptHeaders_rejectsScriptWithoutName() {
        val error = runCatching { LxScriptHeaders.parse("console.log('x')") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun platformMapping_roundTrips() {
        assertEquals("wy", LxPlatform.sourceKey("netease"))
        assertEquals("tx", LxPlatform.sourceKey("qq"))
        assertEquals("netease", LxPlatform.providerId("wy"))
        assertEquals("qq", LxPlatform.providerId("tx"))
        assertNull(LxPlatform.sourceKey("unknown"))
        // 落雪白名单覆盖我方全部主流插件
        assertTrue(LxPlatform.allSources.containsAll(listOf("kw", "kg", "tx", "wy", "mg", "qs")))
    }
}
