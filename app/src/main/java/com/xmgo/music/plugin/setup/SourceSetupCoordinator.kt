package com.xmgo.music.plugin.setup

import android.util.Log
import com.xmgo.music.plugin.PluginManager
import com.xmgo.music.plugin.catalog.CatalogRelease
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 单个音源的准备状态。 */
data class SourceSetupItem(
    val id: String,
    val name: String,
    val description: String,
    val state: State = State.Pending
) {
    enum class State { Pending, Installing, Done, Failed }
}

/**
 * 首启音源准备的整体状态。
 *
 * 参考项目（myMusic）的做法是「音源全部内置，首次打开直接可用」——
 * 它内置了各平台的原生 provider，用户不用做任何事就能搜歌播放。
 *
 * 我方是插件制，等价体验的做法：**首启自动把核心音源下载装好**，用户不用逐个勾选。
 * 装完直接进应用；失败可重试，也可跳过（跳过后仍能从「设置 → 插件管理」手动装）。
 */
sealed interface SourceSetupState {
    /** 正在拉取插件目录。 */
    data object FetchingCatalog : SourceSetupState

    /** 正在安装。 */
    data class Installing(
        val items: List<SourceSetupItem>,
        val done: Int,
        val total: Int
    ) : SourceSetupState

    /** 全部完成（可能有失败项）。 */
    data class Finished(
        val items: List<SourceSetupItem>,
        val succeeded: Int,
        val failed: Int
    ) : SourceSetupState

    /** 目录拉取失败（网络问题），可重试。 */
    data class CatalogFailed(val message: String) : SourceSetupState
}

/**
 * 首启音源准备协调器。
 *
 * 流程：拉目录 → 并发安装核心音源 → 汇总结果。
 * 安装并发受限（3 路）：再多会把 GitHub 与镜像站打挂，也撑爆手机带宽。
 */
class SourceSetupCoordinator(
    private val pluginManager: PluginManager,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    companion object {
        private const val TAG = "SourceSetup"

        /**
         * 首启默认安装的核心音源。
         *
         * 取的是「国内主流平台 + 各自都有独立版权体系」的那几个：
         * 网易云 / QQ / 酷我 / 酷狗 / 咪咕 / 汽水 / B 站 / Apple Music。
         *
         * 对应参考项目（myMusic）内置原生 provider 的可落地集合 —— 它把
         * NetEase/QQ/Kuwo/Kugou/Migu/Soda/Bilibili/Apple 全部内置，首启零下载即用；
         * 我方插件制等价于「首启一次装好这 8 个」。它另外内置的 YouTube Music /
         * Spotify / Joox 没有对应的 .qplug 插件、也不在落雪协议白名单里，
         * 且 YouTube/Spotify 需要境外账号、Joox 已停服，故不在首启范围。
         */
        val DEFAULT_SOURCES = listOf(
            "netease", "qq", "kuwo", "kugou", "migu", "soda", "bilibili", "apple"
        )
    }

    private val mutableState = MutableStateFlow<SourceSetupState>(SourceSetupState.FetchingCatalog)
    val state: StateFlow<SourceSetupState> = mutableState.asStateFlow()

    /** 是否已经跑过一次（避免重复触发）。 */
    @Volatile
    private var started = false

    /** 开始准备。已有插件够用时直接跳过。 */
    fun start() {
        if (started) return
        started = true
        scope.launch { runSetup() }
    }

    /** 重新拉目录并重试失败项。 */
    fun retry() {
        scope.launch {
            mutableState.value = SourceSetupState.FetchingCatalog
            runSetup()
        }
    }

    private suspend fun runSetup() {
        val catalog = fetchCatalog()
        if (catalog.isEmpty()) return

        val targets = catalog.filter { it.source.id in DEFAULT_SOURCES }
            .filter { release -> pluginManager.plugins.none { it.id == release.source.id } }
        if (targets.isEmpty()) {
            mutableState.value = SourceSetupState.Finished(
                items = emptyList(),
                succeeded = 0,
                failed = 0
            )
            return
        }

        val items = targets.map {
            SourceSetupItem(it.source.id, it.source.name, it.source.description, SourceSetupItem.State.Pending)
        }.toMutableList()
        mutableState.value = SourceSetupState.Installing(items, 0, targets.size)

        var succeeded = 0
        var failed = 0
        // 分批并发：每批 3 个，避免把镜像站打挂
        targets.chunked(3).forEach { batch ->
            val results = coroutineScope {
                batch.map { release ->
                    async { installOne(release, items) }
                }.awaitAll()
            }
            results.forEach { ok ->
                if (ok) succeeded++ else failed++
            }
            val done = succeeded + failed
            mutableState.value = SourceSetupState.Installing(items.toList(), done, targets.size)
        }

        Log.i(TAG, "source setup finished: $succeeded ok, $failed failed")
        mutableState.value = SourceSetupState.Finished(items.toList(), succeeded, failed)
    }

    private suspend fun installOne(release: CatalogRelease, items: MutableList<SourceSetupItem>): Boolean {
        markState(items, release.source.id, SourceSetupItem.State.Installing)
        return withContext(Dispatchers.IO) {
            runCatching {
                val tmp = java.io.File.createTempFile("setup", ".qplug", pluginManager.cacheDir())
                pluginManager.downloadRelease(release, tmp)
                pluginManager.install(tmp)
                tmp.delete()
            }.fold(
                onSuccess = {
                    markState(items, release.source.id, SourceSetupItem.State.Done)
                    true
                },
                onFailure = { error ->
                    Log.w(TAG, "install ${release.source.id} failed: ${error.message}")
                    markState(items, release.source.id, SourceSetupItem.State.Failed)
                    false
                }
            )
        }
    }

    private fun markState(items: MutableList<SourceSetupItem>, id: String, state: SourceSetupItem.State) {
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0) items[index] = items[index].copy(state = state)
    }

    private suspend fun fetchCatalog(): List<CatalogRelease> =
        withContext(Dispatchers.IO) {
            val result = runCatching { pluginManager.catalogLatest() }
            result.getOrElse { error ->
                Log.w(TAG, "catalog fetch failed: ${error.message}")
                mutableState.value = SourceSetupState.CatalogFailed(error.message ?: "网络异常")
                emptyList()
            }
        }
}
