package com.xmgo.music.data.charts

import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 一个榜单（飙升榜 / 新歌榜 / 原创榜…）。 */
data class Chart(
    val id: String,
    val name: String,
    /** 歌曲所属平台插件 id（qq / netease），播放仍走对应插件解析。 */
    val sourceId: String,
    val coverUrl: String? = null,
    val description: String = "",
    val hotCount: Long = 0,
    val songs: List<Song> = emptyList()
)

/**
 * 榜单数据源：宿主内置直连各平台公开榜单接口。
 *
 * 榜单列表本身不来自插件（插件 ABI 没有 chart 能力），但榜单里的歌曲用
 * 插件可解析的 id（QQ songmid / 网易云歌曲 id），因此播放、收藏、缓存、
 * 加入歌单仍走现成的插件链路。
 */
class ChartRepository(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 榜单列表：QQ 用 topid，网易云用官方歌单 id。
     *
     * topid 是实测出来的（QQ 官方 0-60 号分类里很多已下线，取不到的静默跳过）：
     * 26 热歌 / 27 新歌 / 4 流行指数 / 3 欧美 / 5 内地 / 6 港台 / 16 韩国 / 17 日本 /
     * 18 民谣 / 19 摇滚 / 58 说唱 / 60 抖音热歌。网易云取飙升 / 热歌 / 新歌 / 原创。
     */
    private val qqTops = listOf(
        QQ_TOP_HOT to "巅峰榜·热歌",
        QQ_TOP_NEW to "巅峰榜·新歌",
        4 to "巅峰榜·流行指数",
        3 to "巅峰榜·欧美",
        5 to "巅峰榜·内地",
        6 to "巅峰榜·港台",
        16 to "巅峰榜·韩国",
        17 to "巅峰榜·日本",
        18 to "巅峰榜·民谣",
        19 to "巅峰榜·摇滚",
        58 to "巅峰榜·说唱",
        60 to "巅峰榜·抖音热歌"
    )
    private val neteaseTops = listOf(
        NETEASE_TOP_RISING to "飙升榜",
        NETEASE_TOP_HOT to "热歌榜",
        NETEASE_TOP_NEW to "新歌榜",
        NETEASE_TOP_ORIGINAL to "原创榜"
    )

    /** 榜单内存缓存（TTL 5 分钟）：首页与榜单详情页共用，避免每次点榜单都重打十几个接口。 */
    @Volatile
    private var cachedCharts: Pair<Long, List<Chart>>? = null

    /** 全部可用榜单（失败的平台静默跳过）。 */
    suspend fun charts(): List<Chart> {
        val now = System.currentTimeMillis()
        cachedCharts?.let { (timestamp, list) ->
            if (now - timestamp < CACHE_TTL_MS && list.isNotEmpty()) return list
        }
        val fresh = fetchCharts()
        if (fresh.isNotEmpty()) cachedCharts = System.currentTimeMillis() to fresh
        return fresh
    }

    private suspend fun fetchCharts(): List<Chart> = withContext(Dispatchers.IO) {
        coroutineScope {
            // 网易云的 playlist/detail 对并发敏感（几个请求同时打会静默失败），
            // 所以网易云串行取；QQ 的 toplist 抗并发，单独放 4 个并发。
            val qqGate = Semaphore(4)
            val neteaseCharts = async {
                neteaseTops.mapNotNull { (id, name) -> fetchNetease(id, name) }
            }
            val qqCharts = qqTops.map { (topId, name) ->
                async { qqGate.withPermit { fetchQq(topId, name) } }
            }
            // 网易云在前（飙升 / 热歌 / 新歌 / 原创），QQ 分类榜在后
            (neteaseCharts.await() + qqCharts.awaitAll())
                .filterNotNull()
                .filter { it.songs.isNotEmpty() }
        }
    }

    /** 首页主推的飙升榜：优先网易云，其次 QQ。 */
    suspend fun risingChart(): Chart? = charts()
        .firstOrNull { it.sourceId == "netease" && it.name.contains("飙升") }
        ?: charts().firstOrNull { it.name.contains("飙升") || it.name.contains("热歌") }

    // ---------------------------------------------------------------- QQ

    private fun fetchQq(topId: Int, fallbackName: String): Chart? = runCatching {
        val url = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg" +
            "?topid=$topId&page=detail&type=top&song_begin=0&song_num=$QQ_SONG_NUM" +
            "&format=json&inCharset=utf-8&outCharset=utf-8&notice=0" +
            "&platform=yqq.json&needNewCode=1"
        val body = get(url, referer = "https://y.qq.com/")
        val root = json.parseToJsonElement(body).jsonObject
        if (root["code"]?.jsonPrimitive?.intOrNull != 0) return null
        val info = root["topinfo"]?.jsonObject
        val songs = (root["songlist"]?.jsonArray ?: return null).mapNotNull { el ->
            val data = el.jsonObject["data"]?.jsonObject ?: return@mapNotNull null
            val mid = data["songmid"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = data["songname"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val albumMid = data["albummid"]?.jsonPrimitive?.contentOrNull
            val artists = data["singer"]?.jsonArray
                ?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull }
                ?: emptyList()
            Song(
                id = mid,
                name = name,
                artists = artists,
                album = data["albumname"]?.jsonPrimitive?.contentOrNull,
                durationMs = (data["interval"]?.jsonPrimitive?.intOrNull ?: 0) * 1000L,
                artworkUrl = albumMid?.let {
                    // QQ 专辑图前缀固定 T002R300x300M000（albummid 自身以 000 开头）
                    "https://y.gtimg.cn/music/photo_new/T002R300x300M000$it.jpg"
                },
                sourceId = "qq",
                rawId = mid
            )
        }
        Chart(
            id = "qq:$topId",
            name = info?.get("ListName")?.jsonPrimitive?.contentOrNull ?: fallbackName,
            sourceId = "qq",
            coverUrl = info?.get("pic_h5")?.jsonPrimitive?.contentOrNull,
            description = cleanDescription(info?.get("info")?.jsonPrimitive?.contentOrNull.orEmpty()),
            hotCount = info?.get("listennum")?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0,
            songs = songs
        )
    }.onFailure { Log.w("ChartRepository", "fetchQq topid=$topId failed: ${it.message}") }
        .getOrNull()

    // ------------------------------------------------------------ 网易云

    private fun fetchNetease(playlistId: Long, fallbackName: String): Chart? = runCatching {
        val body = get(
            "https://music.163.com/api/playlist/detail?id=$playlistId",
            referer = "https://music.163.com/"
        )
        val root = json.parseToJsonElement(body).jsonObject
        val result = root["result"]?.jsonObject ?: return null
        val songs = (result["tracks"]?.jsonArray ?: return null).mapNotNull { el ->
            val t = el.jsonObject
            // 新歌榜这类歌单的 id 已经超过 Int.MAX（如 3472907400），必须用 Long 解析，
            // 否则整首歌会被丢掉（榜单解析出来是空的）
            val id = t["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val name = t["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val album = t["album"]?.jsonObject
            Song(
                id = id.toString(),
                name = name,
                artists = (t["artists"]?.jsonArray ?: emptyList())
                    .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull },
                album = album?.get("name")?.jsonPrimitive?.contentOrNull,
                durationMs = (t["duration"]?.jsonPrimitive?.intOrNull ?: 0).toLong(),
                artworkUrl = album?.get("picUrl")?.jsonPrimitive?.contentOrNull,
                sourceId = "netease",
                rawId = id.toString()
            )
        }
        Chart(
            id = "netease:$playlistId",
            name = result["name"]?.jsonPrimitive?.contentOrNull ?: fallbackName,
            sourceId = "netease",
            coverUrl = result["coverImgUrl"]?.jsonPrimitive?.contentOrNull,
            description = cleanDescription(result["description"]?.jsonPrimitive?.contentOrNull.orEmpty()),
            songs = songs
        )
    }.onSuccess { c -> Log.i("ChartRepository", "netease $playlistId -> ${c?.name} songs=${c?.songs?.size}") }
        .onFailure { Log.w("ChartRepository", "fetchNetease id=$playlistId failed: ${it.message}") }
        .getOrNull()

    /** 平台榜单简介带 HTML 标签（如 QQ 的 `<br>`），转成纯文本，避免详情页直接显示标签。 */
    private fun cleanDescription(raw: String): String =
        raw.replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    private fun get(url: String, referer: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Referer", referer)
            .header("User-Agent", UA)
            .build()
        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            return resp.body?.string() ?: throw IllegalStateException("empty body")
        }
    }

    companion object {
        private const val UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/120.0.0.0 Mobile Safari/537.36"
        private const val QQ_SONG_NUM = 50

        private const val CACHE_TTL_MS = 5 * 60_000L

        const val QQ_TOP_HOT = 26
        const val QQ_TOP_NEW = 17
        const val QQ_TOP_ORIGINAL = 29

        const val NETEASE_TOP_RISING = 19723756L
        const val NETEASE_TOP_HOT = 3778678L
        const val NETEASE_TOP_NEW = 3779629L
        const val NETEASE_TOP_ORIGINAL = 2884035L
    }
}
