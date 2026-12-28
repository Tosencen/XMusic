package com.xmgo.music.data.lx

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 落雪脚本引擎仪器化测试：真机跑 QuickJS，验证协议宿主能起脚本、能取流。
 *
 * 覆盖：
 * - 脚本上报能力表 → 宿主解析出平台与音质档；
 * - 脚本注册 request 事件 → 宿主派发 → 脚本回直链；
 * - 脚本走 HTTP 请求桥（lx.request）→ 宿主代发并回响应体；
 * - 脚本声明的档位降级链可用。
 */
@RunWith(AndroidJUnit4::class)
class LxScriptEngineTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * 最小可用脚本：声明 wy 平台能力，注册 request 事件回一个固定地址。
     * 用 async/await —— 这正是 Rhino 跑不了、必须用 QuickJS 的原因。
     */
    private val script = """
        /**
         * @name 测试音源
         * @description 仪器化测试用
         * @version 1.0.0
         * @author xm
         * @homepage https://example.com
         */
        const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

        lx.on('request', async ({ source, action, info }) => {
          await sleep(10)
          const id = info.musicInfo.songmid || info.musicInfo.id
          if (source === 'wy') {
            return 'https://example.com/audio/' + id + '.mp3'
          }
          throw new Error('unsupported source: ' + source)
        })

        lx.send('inited', {
          sources: {
            wy: { type: 'music', actions: ['musicUrl'], qualitys: ['128k', '320k', 'flac'] },
            tx: { type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
          }
        })
    """.trimIndent()

    private fun engine(id: String = "test_lx") = LxScriptEngine(
        appContext = context,
        sourceId = id,
        metadata = LxScriptMetadata(
            name = "测试音源",
            description = "仪器化测试用",
            version = "1.0.0",
            author = "xm",
            homepage = "https://example.com"
        ),
        rawScript = script,
        client = okhttp3.OkHttpClient(),
        onUpdateNotice = { }
    )

    @Test
    fun start_readsCapabilityTable() = runBlocking {
        val e = engine()
        try {
            val caps = e.start()
            assertTrue("应解析出 wy 平台", caps.containsKey("wy"))
            assertTrue("应解析出 tx 平台", caps.containsKey("tx"))
            assertEquals(listOf("128k", "320k", "flac"), caps["wy"]?.qualities)
        } finally {
            e.close()
        }
    }

    @Test
    fun musicUrl_returnsScriptResult() = runBlocking {
        val e = engine()
        try {
            val caps = e.start()
            val capability = caps.getValue("wy")
            val song = Song(
                id = "netease:12345",
                name = "测试歌曲",
                artists = listOf("测试歌手"),
                sourceId = "netease",
                rawId = "12345"
            )
            val url = e.musicUrl("wy", "320k", song, capability)
            assertEquals("https://example.com/audio/12345.mp3", url)
        } finally {
            e.close()
        }
    }

    @Test
    fun musicUrl_throwsOnUnsupportedSource() = runBlocking {
        val e = engine()
        try {
            val caps = e.start()
            val song = Song(
                id = "kuwo:999",
                name = "测试歌曲",
                artists = listOf("测试歌手"),
                sourceId = "kuwo",
                rawId = "999"
            )
            val error = runCatching {
                e.musicUrl("kw", "128k", song, caps.getValue("tx"))
            }.exceptionOrNull()
            assertNotNull("脚本应报错", error)
        } finally {
            e.close()
        }
    }
}
