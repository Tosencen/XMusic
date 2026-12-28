package com.xmgo.music.data.charts

import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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

    /** QQ 只取「巅峰榜·热歌」（topid=26，即 QQ 的飙升榜）；其余 topid 是地区/风格细分榜。 */
    private val qqTops = listOf(
        QQ_TOP_HOT to "巅峰榜·热歌"
    )
    private val neteaseTops = listOf(
        NETEASE_TOP_RISING to "飙升榜",
        NETEASE_TOP_NEW to "新歌榜",
        NETEASE_TOP_ORIGINAL to "原创榜"
    )

    /** 全部可用榜单（失败的平台静默跳过）。 */
    suspend fun charts(): List<Chart> = withContext(Dispatchers.IO) {
        coroutineScope {
            val jobs = buildList {
                // 网易云在前（飙升榜 / 新歌榜 / 原创榜），QQ 巅峰榜在后
                neteaseTops.forEach { (id, name) ->
                    add(async { fetchNetease(id, name) })
                }
                qqTops.forEach { (topId, name) ->
                    add(async { fetchQq(topId, name) })
                }
            }
            jobs.awaitAll().filterNotNull().filter { it.songs.isNotEmpty() }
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
            description = info?.get("info")?.jsonPrimitive?.contentOrNull.orEmpty(),
            hotCount = info?.get("listennum")?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0,
            songs = songs
        )
    }.getOrNull()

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
            val id = t["id"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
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
            description = result["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            songs = songs
        )
    }.getOrNull()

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

        const val QQ_TOP_HOT = 26
        const val QQ_TOP_NEW = 17
        const val QQ_TOP_ORIGINAL = 29

        const val NETEASE_TOP_RISING = 19723756L
        const val NETEASE_TOP_NEW = 3779629L
        const val NETEASE_TOP_ORIGINAL = 2884035L
    }
}
