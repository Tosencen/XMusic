package com.xmgo.music.data.lx

import kotlinx.serialization.Serializable

/**
 * 落雪（洛雪）平台标识 → 我方插件源 id 的双向映射。
 *
 * 落雪脚本只认自己那套短 key（kw/kg/tx/wy/mg/qs/local），而我方的 qplug 插件用的是
 * 自己的 sourceId。两边靠这张表对齐：插件搜到的歌带着插件 id，交给落雪脚本取流时
 * 换成脚本认识的短 key，脚本返回直链后再还原成我方可播放的条目。
 *
 * 注意 `rg`（QQ 音乐）在落雪生态里既可能指 QQ 也可能指 Radio，这里统一映射到 QQ。
 */
object LxPlatform {
    /** 落雪短 key → 我方插件 sourceId。 */
    val providerOf: Map<String, String> = mapOf(
        "kw" to "kuwo",
        "kg" to "kugou",
        "tx" to "qq",
        "wy" to "netease",
        "mg" to "migu",
        "qs" to "soda"
    )

    /** 我方插件 sourceId → 落雪短 key（providerOf 的逆映射）。 */
    val sourceOf: Map<String, String> = providerOf.entries.associate { (lx, ours) -> ours to lx }

    /** 展示名（音源选择面板用）。 */
    val labels: Map<String, String> = mapOf(
        "kw" to "酷我音乐",
        "kg" to "酷狗音乐",
        "tx" to "QQ 音乐",
        "wy" to "网易云音乐",
        "mg" to "咪咕音乐",
        "qs" to "汽水音乐",
        "local" to "本地音乐"
    )

    /** 落雪脚本可能声明的平台全集（宿主只转发这里列出的 key）。 */
    val allSources: List<String> = listOf("kw", "kg", "tx", "wy", "mg", "qs", "local")

    /** 各平台允许的动作；非 local 只取流。 */
    val supportActions: Map<String, List<String>> = mapOf(
        "kw" to listOf("musicUrl"),
        "kg" to listOf("musicUrl"),
        "tx" to listOf("musicUrl"),
        "wy" to listOf("musicUrl"),
        "mg" to listOf("musicUrl"),
        "qs" to listOf("musicUrl"),
        "local" to listOf("musicUrl", "lyric", "pic")
    )

    fun sourceKey(providerId: String): String? = sourceOf[providerId]

    fun providerId(sourceKey: String): String? = providerOf[sourceKey]
}

/**
 * 单个平台的取流能力：脚本声明它支持这个平台、有哪些音质档、能做哪些动作。
 */
@Serializable
data class LxCapability(
    val name: String = "",
    val actions: List<String> = emptyList(),
    val qualities: List<String> = emptyList()
)

/**
 * 一个落雪音源（元数据）。脚本本体另存文件，避免几百 KB 的 JS 塞进列表快照。
 */
@Serializable
data class LxSourceRecord(
    val id: String,
    val name: String,
    val description: String = "",
    val version: String = "",
    val author: String = "",
    val homepage: String = "",
    /** 导入来源 URL（本地导入为空）。 */
    val sourceUrl: String = "",
    /** 脚本内容 SHA-256；同时作为脚本文件名的一部分（改动即新文件）。 */
    val scriptHash: String = "",
    val enabled: Boolean = true,
    /** 导入时间戳。 */
    val importedAt: Long = 0,
    /** 平台能力表：落雪短 key → 能力。 */
    val capabilities: Map<String, LxCapability> = emptyMap(),
    /** 能力表协议版本；升级后需要重新探测。 */
    val capabilityVersion: Int = LX_CAPABILITY_SCHEMA_VERSION
) {
    /** 脚本文件改名时需要重探能力表。 */
    fun needsCapabilityRefresh(): Boolean = capabilityVersion != LX_CAPABILITY_SCHEMA_VERSION
}

/** 能力表协议版本：宿主认识的新平台/新动作进来就 +1，旧记录启动时重探。 */
const val LX_CAPABILITY_SCHEMA_VERSION = 1

/** 脚本更新提示（脚本自己调用 lx.send('updateAlert') 时上报）。 */
data class LxUpdateNotice(
    val sourceId: String,
    val name: String,
    val log: String,
    val updateUrl: String
)
