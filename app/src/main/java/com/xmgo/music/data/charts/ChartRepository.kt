package com.xmgo.music.data.charts

import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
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

    /** 汽水音乐官方榜（公开接口，和参考项目使用同一组榜单 id 与封面）。 */
    private data class SodaTop(val id: String, val name: String, val cover: String, val desc: String)
    private val sodaTops = listOf(
        SodaTop("7036274230471712007", "热歌榜", "https://p3-luna.douyinpic.com/img/tos-cn-i-b829550vbb/d0d8d48461a62748e84689cdf049b19a.png~tplv-b829550vbb-resize:960:960.png", "汽水音乐内每周热度最高的50首歌，每周四更新"),
        SodaTop("7060812597884869927", "新歌榜", "https://p3-luna.douyinpic.com/img/tos-cn-i-b829550vbb/f12f7eb5b54d0899c7c724df009668a8.png~tplv-b829550vbb-resize:960:960.png", "近期发行的热度最高的50首新歌，每周四更新"),
        SodaTop("7061475546400005410", "欧美榜", "https://p3-luna.douyinpic.com/img/tos-cn-i-b829550vbb/33747550ed5499b58feda42a21748637.png~tplv-b829550vbb-resize:960:960.png", "汽水音乐内每周热度最高的50首外文歌曲，每周四更新"),
        SodaTop("7415959718721494311", "音乐人歌曲榜", "https://p3-luna.douyinpic.com/img/tos-cn-v-2774c002/o8FQKiQQBxHWa2hzsBNAgYOX6iEHEAibADAbfB~tplv-b829550vbb-resize:960:960.png", "抖音音乐人开放平台上传歌曲，综合每周站内热度排序展示")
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
            // 各来源各自限时，慢/被墙的平台不能拖住整页榜单
            val neteaseJob = async {
                withTimeoutOrNull(7_000) {
                    neteaseTops.mapNotNull { (id, name) -> fetchNetease(id, name) }
                } ?: emptyList()
            }
            val qqJob = async {
                withTimeoutOrNull(7_000) {
                    qqTops.map { (topId, name) ->
                        async { qqGate.withPermit { fetchQq(topId, name) } }
                    }.awaitAll().filterNotNull()
                } ?: emptyList()
            }
            val sodaJob = async {
                withTimeoutOrNull(7_000) {
                    sodaTops.map { top -> async { fetchSoda(top) } }.awaitAll().filterNotNull()
                } ?: emptyList()
            }
            // QQ 榜单封面单取一次全量映射（参考 myMusic 的 QQProvider.topLists 思路）：
            // fcg_v8_toplist_cp 的 topinfo.pic_h5 是暗灰底纯文字图，视觉上像没封面；
            // musicu.fcg 的 frontPicUrl / headPicUrl 才是带代言人/插画的正式榜单封面。
            val qqCoversJob = async { withTimeoutOrNull(4_000) { qqCoverMap() } ?: emptyMap() }
            val qqCovers = qqCoversJob.await()
            val qqList = qqJob.await().map { chart ->
                val topId = chart.id.removePrefix("qq:").toIntOrNull()
                val cover = topId?.let { qqCovers[it] }
                if (cover != null) chart.copy(coverUrl = cover) else chart
            }
            // 网易云在前（飙升 / 热歌 / 新歌 / 原创），QQ 分类榜与汽水官方榜在后
            (neteaseJob.await() + qqList + sodaJob.await())
                .filter { it.songs.isNotEmpty() }
        }
    }

    /** 首页主推的飙升榜：优先网易云，其次 QQ。 */
    suspend fun risingChart(): Chart? = charts()
        .firstOrNull { it.sourceId == "netease" && it.name.contains("飙升") }
        ?: charts().firstOrNull { it.name.contains("飙升") || it.name.contains("热歌") }

    // ---------------------------------------------------------------- QQ

    /**
     * QQ 全量榜单封面映射（topId → 正式封面地址）。
     *
     * 参考 myMusic 的 `QQProvider.topLists()`：调 `musicToplist.ToplistInfoServer/GetAll`，
     * 按 frontPicUrl → mbFrontPicUrl → headPicUrl → mbHeadPicUrl → musichallPicUrl 的顺序取第一张。
     * 只读取公开榜单元数据，不涉及任何上游源码或资源打包。
     */
    private fun qqCoverMap(): Map<Int, String> = runCatching {
        val payload = """
            {"comm":{"cv":4747474,"ct":24,"format":"json","inCharset":"utf-8","outCharset":"utf-8",
            "notice":0,"platform":"yqq.json","needNewCode":1,"uin":"0","g_tk_new_20200303":5381,"g_tk":5381},
            "topList":{"module":"musicToplist.ToplistInfoServer","method":"GetAll","param":{}}}
        """.trimIndent().replace(Regex("\\s+"), "")
        val url = "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data=" +
            java.net.URLEncoder.encode(payload, "UTF-8")
        val root = json.parseToJsonElement(get(url, referer = "https://y.qq.com/")).jsonObject
        val groups = root["topList"]?.jsonObject?.get("data")?.jsonObject
            ?.get("group")?.jsonArray ?: return emptyMap()
        val covers = mutableMapOf<Int, String>()
        for (group in groups) {
            val items = group.jsonObject["toplist"]?.jsonArray ?: continue
            for (item in items) {
                val obj = item.jsonObject
                val topId = obj["topId"]?.jsonPrimitive?.intOrNull ?: continue
                val cover = firstNonBlank(
                    obj["frontPicUrl"], obj["mbFrontPicUrl"], obj["headPicUrl"],
                    obj["mbHeadPicUrl"], obj["musichallPicUrl"]
                )?.replaceFirst("http://", "https://") ?: continue
                covers[topId] = cover
            }
        }
        covers
    }.onFailure { Log.w("ChartRepository", "fetchQq covers failed: ${it.message}") }
        .getOrDefault(emptyMap())

    private fun firstNonBlank(vararg values: JsonElement?): String? =
        values.firstNotNullOfOrNull { it?.jsonPrimitive?.contentOrNull?.takeIf(String::isNotBlank) }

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
            coverUrl = info?.get("pic_h5")?.jsonPrimitive?.contentOrNull
                ?.replaceFirst("http://", "https://"),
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


    // ------------------------------------------------------------ 汽水音乐

    private fun fetchSoda(top: SodaTop): Chart? = runCatching {
        val body = get(
            "https://api5-lf.qishui.com/luna/charts/${top.id}?charge=0",
            referer = "https://www.douyin.com/"
        )
        val root = json.parseToJsonElement(body).jsonObject
        val chart = root["chart"]?.jsonObject ?: return null
        val ranks = chart["track_ranks"]?.jsonArray ?: return null
        val songs = ranks.mapNotNull { el ->
            val track = el.jsonObject["track"]?.jsonObject ?: return@mapNotNull null
            val id = track["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val album = track["album"]?.jsonObject
            Song(
                id = id,
                name = track["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                artists = (track["artists"]?.jsonArray ?: emptyList())
                    .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.contentOrNull },
                album = album?.get("name")?.jsonPrimitive?.contentOrNull,
                durationMs = track["duration"]?.jsonPrimitive?.longOrNull ?: 0L,
                artworkUrl = sodaCoverUrl(album?.get("url_cover")?.jsonObject),
                sourceId = "soda",
                rawId = id
            )
        }
        Chart(
            id = "soda:${top.id}",
            name = chart["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: top.name,
            sourceId = "soda",
            coverUrl = top.cover,
            description = top.desc,
            songs = songs
        )
    }.onSuccess { c -> Log.i("ChartRepository", "soda ${top.id} -> ${c?.name} songs=${c?.songs?.size}") }
        .onFailure { Log.w("ChartRepository", "fetchSoda id=${top.id} failed: ${it.message}") }.getOrNull()

    private fun sodaCoverUrl(image: JsonObject?): String? {
        image ?: return null
        val uri = image["uri"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val prefix = image["template_prefix"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (uri.isNotBlank() && prefix.isNotBlank()) {
            return "https://p3-luna.douyinpic.com/img/$uri~$prefix-resize:960:960.png"
        }
        val base = image["urls"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
        return base + uri
    }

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
