package com.xmgo.music.data.lx

import com.xmgo.music.plugin.model.Song
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 落雪脚本协议：能力表解析 + 取流请求构造。
 *
 * 协议本身来自落雪生态的公开约定（脚本调用 `lx.on('request')` 注册处理器，
 * 宿主用 `{source, action, info}` 派发，脚本回 `{data: {type, url}}`）。
 * 这里只实现我方用到的子集：取流（musicUrl）+ 能力表探测。
 */
internal object LxProtocol {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * 解析脚本 init 时上报的能力表：`{status, info: {sources: {kw: {type, actions, qualitys}}}}`。
     * 只保留宿主认识且声明了可用动作的平台。
     */
    fun parseInit(data: String): Map<String, LxCapability> {
        val root = json.parseToJsonElement(data).jsonObject
        if (root["status"]?.jsonPrimitive?.contentOrNull != "true") {
            throw IllegalArgumentException(
                root["errorMessage"]?.jsonPrimitive?.contentOrNull ?: "脚本初始化失败"
            )
        }
        val sources = root["info"]?.jsonObject?.get("sources")?.jsonObject
            ?: throw IllegalArgumentException("脚本没有返回 sources 能力表")
        val result = linkedMapOf<String, LxCapability>()
        for ((key, element) in sources) {
            if (key !in LxPlatform.allSources) continue
            val source = element as? JsonObject ?: continue
            if (source["type"]?.jsonPrimitive?.contentOrNull != "music") continue
            val allowed = LxPlatform.supportActions[key].orEmpty()
            val actions = source["actions"].stringList().filter { it in allowed }.distinct()
            if (actions.isEmpty()) continue
            // 音质档不裁剪：脚本声明什么就保留什么，实际请求哪一档由 attemptQualities 决定，
            // 取不到再降档（宁可降档也要让歌响起来）。
            val qualities = if (key == "local") emptyList() else source["qualitys"].stringList().distinct()
            result[key] = LxCapability(
                name = source["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                actions = actions,
                qualities = qualities
            )
        }
        require(result.isNotEmpty()) { "脚本没有声明可用的音乐平台" }
        return result
    }

    /** 构造取流请求负载。 */
    fun requestPayload(source: String, quality: String?, song: Song): JsonObject = buildJsonObject {
        put("source", source)
        put("action", "musicUrl")
        put("info", buildJsonObject {
            if (quality == null) put("type", JsonPrimitive(null)) else put("type", quality)
            put("musicInfo", musicInfo(source, song))
        })
    }

    /**
     * 脚本侧的歌曲信息。
     *
     * 字段名跟落雪生态的约定对齐（脚本普遍读 `songmid`/`hash`/`id`），
     * 多写几个同义字段（name/songname、singer/artist）免得脚本按哪种写法都拿得到。
     *
     * 我方的 [Song] 模型只保留归一化后的字段（没有落雪的 extra 字典），
     * 所以平台专属 id 一律走 `rawId`——各插件的 rawId 就是该平台自己的歌曲 id：
     * QQ 是 songmid、酷狗是 hash、酷我是 rid、网易是数字 id，落雪脚本都认。
     */
    fun musicInfo(source: String, song: Song): JsonObject = buildJsonObject {
        val raw = song.rawId.ifBlank { song.id }
        put("id", raw)
        put("songmid", raw)
        // 哈希为空就不写这个键：脚本普遍用 `hash ?? songmid ?? id` 取值，
        // 空串会让它们直接判成缺 id。酷狗的平台 id 本身就是 hash。
        val hash = if (source == "kg") raw else ""
        if (hash.isNotBlank()) put("hash", hash)
        put("name", song.name)
        put("songname", song.name)
        val singer = song.artists.joinToString(", ")
        put("singer", singer)
        put("artist", singer)
        put("album", song.album.orEmpty())
        put("albumname", song.album.orEmpty())
        put("duration", song.durationMs)
        put("interval", song.durationMs.toInterval())
        put("img", song.artworkUrl.orEmpty())
        put("cover", song.artworkUrl.orEmpty())
        put("source", source)
    }

    /**
     * 偏好档位链：把用户选的音质档翻译成一串请求档位（从高到低降）。
     */
    fun preferredQualities(capability: LxCapability, requested: String = "auto"): List<String> {
        val preferred = when (requested.trim().lowercase()) {
            "auto" -> listOf("320k", "128k", "flac", "flac24bit")
            "preview", "standard", "128", "128k", "m500", "pq" -> listOf("128k")
            "high", "320", "320k", "m800", "hq", "exhigh", "highest" -> listOf("320k")
            "lossless", "flac", "f000" -> listOf("flac")
            "hires", "hi_res", "hi-res", "24bit", "sq", "zq", "zq24" ->
                listOf("hires", "flac24bit", "flac", "sq")
            "ultra", "640", "640k", "ogg", "o801" ->
                listOf("ultra", "hires", "flac24bit", "flac")
            "spatial", "sky", "jyeffect", "atmos", "q000", "dolby" ->
                listOf("atmos", "atmos_plus", "hires", "flac24bit", "flac")
            "master", "ai00", "zq32", "jymaster" ->
                listOf("master", "hires", "flac24bit", "flac")
            else -> emptyList()
        }
        return preferred.filter { it in capability.qualities }
    }

    /**
     * 单个平台的尝试档位：锁的档脚本没有就顺着降——偏好链 → 自动档链 → 脚本声明的全部档位，
     * 一个档都没声明就交 null 让脚本自己挑。宁可降档也要让歌响。
     */
    fun attemptQualities(capability: LxCapability, requested: String): List<String?> =
        preferredQualities(capability, requested)
            .ifEmpty { preferredQualities(capability, "auto") }
            .ifEmpty { capability.qualities }
            .ifEmpty { listOf<String?>(null) }

    /** 各平台的歌曲标识字段：不同平台的 id 语义不一样。 */
    private fun Song.songMid(source: String): String {
        val raw = rawId.ifBlank { id }
        return when (source) {
            // 咪咕用 copyrightId，我方咪咕插件的 rawId 就是它
            "mg" -> raw.substringBefore('|')
            else -> raw
        }
    }

    private fun JsonElement?.stringList(): List<String> = (this as? JsonArray).orEmpty().mapNotNull {
        (it as? JsonPrimitive)?.contentOrNull
    }

    private fun Long.toInterval(): String =
        if (this <= 0) "" else "%02d:%02d".format(this / 60_000, (this % 60_000) / 1000)
}
