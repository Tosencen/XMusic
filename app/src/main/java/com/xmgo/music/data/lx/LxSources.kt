package com.xmgo.music.data.lx

import android.content.Context
import android.util.Log
import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** 取流结果：直链 + 命中的音源与音质。 */
data class LxResolvedStream(
    val record: LxSourceRecord,
    val quality: String,
    val url: String
)

/**
 * 落雪自定义音源总入口。
 *
 * 职责：
 * - 管理音源的导入/更新/启停/排序/删除（脚本落盘在 [LxSourceStore]）；
 * - 为每个音源维护一个运行中的 [LxScriptEngine]，探测能力表、按序尝试取流；
 * - 供播放层调用：给一首来自某个平台的歌找一个可播的直链。
 *
 * 音源顺序即优先级：列表靠前的先试。
 */
object LxSources {
    private const val TAG = "LxSources"
    private const val MAX_SCRIPT_BYTES = 2 * 1024 * 1024

    private class EngineEntry(val hash: String, val engine: LxScriptEngine)

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
    private val engines = ConcurrentHashMap<String, EngineEntry>()
    private val engineLocks = ConcurrentHashMap<String, Mutex>()
    private val importMutex = Mutex()
    private val notices = MutableStateFlow<List<LxUpdateNotice>>(emptyList())
    private val configurationGeneration = AtomicLong(0)

    @Volatile
    private var store: LxSourceStore? = null

    @Volatile
    private var appContext: Context? = null

    val updateNotices: StateFlow<List<LxUpdateNotice>> = notices.asStateFlow()
    val records: StateFlow<List<LxSourceRecord>> get() = requireStore().records
    val generation: Long get() = configurationGeneration.get()

    fun attach(context: Context) {
        if (store != null) return
        synchronized(this) {
            if (store == null) {
                appContext = context.applicationContext
                store = LxSourceStore(context.applicationContext)
            }
        }
    }

    /** 该平台是否有可用的落雪音源（脚本声明了对应能力且已启用）。 */
    fun supports(providerId: String): Boolean {
        val source = LxPlatform.sourceKey(providerId) ?: return false
        return requireStore().records.value.orEmpty().any {
            it.enabled && it.capabilities[source]?.actions?.contains("musicUrl") == true
        }
    }

    /**
     * 可用于该平台的落雪音源（已启用 + 声明了取流能力），按列表顺序（优先级）。
     */
    fun candidatesFor(providerId: String): List<LxSourceRecord> {
        val source = LxPlatform.sourceKey(providerId) ?: return emptyList()
        return requireStore().records.value.filter {
            it.enabled && it.capabilities[source]?.actions?.contains("musicUrl") == true
        }
    }

    /**
     * 用指定的落雪音源取流（用户显式从「选择音源」里挑了某个音源时走这里）。
     *
     * @param recordId 落雪音源 id
     * @param platform 落雪平台 key（kw/kg/tx/wy/mg/qs）
     * @param song 原曲（脚本按歌名/歌手/平台 id 自己找流）
     */
    suspend fun resolveWith(recordId: String, platform: String, song: Song): LxResolvedStream? {
        val record = requireStore().get(recordId) ?: return null
        if (!record.enabled) return null
        val capability = record.capabilities[platform] ?: return null
        if (!capability.actions.contains("musicUrl")) return null
        return runCatching {
            val engine = engineFor(record)
            val tier = LxProtocol.attemptQualities(capability, "auto").firstOrNull()
            val url = engine.musicUrl(platform, tier, song, capability)
            if (url.isBlank()) return null
            LxResolvedStream(record, capability.qualities.firstOrNull().orEmpty(), url)
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "音源 ${record.name} 取流失败：${error.message}")
            null
        }
    }

    /**
     * 取流：按音源顺序逐个尝试，第一个成功即返回。
     *
     * 失败不抛异常而是返回 null —— 落雪音源是「备胎」性质的解析渠道，
     * 失败应回落到插件自身的取流逻辑，而不是打断播放。
     */
    suspend fun resolve(song: Song, quality: String = "auto"): LxResolvedStream? {
        val source = LxPlatform.sourceKey(song.sourceId) ?: return null
        val candidates = requireStore().records.value
            .filter { it.enabled && it.capabilities[source]?.actions?.contains("musicUrl") == true }
        for (record in candidates) {
            val capability = record.capabilities[source] ?: continue
            val result = runCatching {
                val engine = engineFor(record)
                val tier = LxProtocol.attemptQualities(capability, quality).firstOrNull()
                engine.musicUrl(source, tier, song, capability)
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "音源 ${record.name} 取流失败：${error.message}")
                null
            }
            if (!result.isNullOrBlank()) {
                return LxResolvedStream(record, capability.qualities.firstOrNull().orEmpty(), result)
            }
        }
        return null
    }

    /** 从在线地址导入音源脚本。 */
    suspend fun importOnline(url: String): LxSourceRecord = importMutex.withLock {
        require(url.startsWith("http://") || url.startsWith("https://")) { "音源地址无效" }
        val script = downloadScript(url)
        importScript(script, url)
    }

    /** 从本地脚本文本导入（文件读取在外面做）。 */
    suspend fun importLocal(script: String, sourceUrl: String = ""): LxSourceRecord = importMutex.withLock {
        importScript(script, sourceUrl)
    }

    private suspend fun importScript(script: String, sourceUrl: String): LxSourceRecord {
        require(script.toByteArray(Charsets.UTF_8).size <= MAX_SCRIPT_BYTES) { "脚本超过 2 MB，无法导入" }
        val metadata = LxScriptHeaders.parse(script)
        val sourceStore = requireStore()
        // 同 URL 重复导入视为更新（保留原 id 与位置），否则新增一条
        val existing = sourceStore.findByUrl(sourceUrl).takeIf { sourceUrl.isNotBlank() }
        val id = existing?.id ?: "lx_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val hash = sha256(script)
        val capabilities = probeCapabilities(id, script, metadata)
        val record = LxSourceRecord(
            id = id,
            name = metadata.name,
            description = metadata.description,
            version = metadata.version,
            author = metadata.author,
            homepage = metadata.homepage,
            sourceUrl = sourceUrl,
            scriptHash = hash,
            enabled = true,
            importedAt = existing?.importedAt ?: System.currentTimeMillis(),
            capabilities = capabilities,
            capabilityVersion = LX_CAPABILITY_SCHEMA_VERSION
        )
        sourceStore.save(record, script)
        closeEngine(id)
        bumpGeneration()
        return record
    }

    /** 更新已有音源（重新拉脚本）。 */
    suspend fun update(record: LxSourceRecord): LxSourceRecord = importMutex.withLock {
        val sourceUrl = record.sourceUrl
        if (sourceUrl.isBlank()) {
            throw IllegalArgumentException("本地导入的音源没有更新地址")
        }
        val script = downloadScript(sourceUrl)
        val metadata = LxScriptHeaders.parse(script)
        val capabilities = probeCapabilities(record.id, script, metadata)
        val updated = record.copy(
            name = metadata.name,
            description = metadata.description,
            version = metadata.version,
            author = metadata.author,
            homepage = metadata.homepage,
            scriptHash = sha256(script),
            capabilities = capabilities,
            capabilityVersion = LX_CAPABILITY_SCHEMA_VERSION
        )
        requireStore().save(updated, script)
        closeEngine(record.id)
        bumpGeneration()
        updated
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        requireStore().setEnabled(id, enabled)
        if (!enabled) closeEngine(id)
        bumpGeneration()
    }

    suspend fun move(id: String, delta: Int) {
        requireStore().move(id, delta)
        bumpGeneration()
    }

    suspend fun delete(id: String) {
        closeEngine(id)
        requireStore().delete(id)
        bumpGeneration()
    }

    fun dismissUpdateNotice(sourceId: String) {
        notices.value = notices.value.filterNot { it.sourceId == sourceId }
    }

    /**
     * 探测脚本能力表：起一次引擎，等脚本上报 inited。
     *
     * 探测失败保留空能力表（音源仍可导入，只是暂时没有可用平台），
     * 不让一次网络抖动把用户已经导入的音源搞没了。
     */
    private suspend fun probeCapabilities(
        id: String,
        script: String,
        metadata: LxScriptMetadata
    ): Map<String, LxCapability> {
        val context = appContext ?: return emptyMap()
        val engine = LxScriptEngine(
            appContext = context,
            sourceId = id,
            metadata = metadata,
            rawScript = script,
            client = client,
            onUpdateNotice = { notice ->
                notices.value = notices.value.filterNot { it.sourceId == notice.sourceId } + notice
            }
        )
        return try {
            engine.start()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            Log.w(TAG, "能力表探测失败：${error.message}")
            emptyMap()
        } finally {
            engine.close()
        }
    }

    /** 取（必要时启动）某个音源的引擎。 */
    private suspend fun engineFor(record: LxSourceRecord): LxScriptEngine {
        val existing = engines[record.id]
        if (existing != null && existing.hash == record.scriptHash && !existing.engine.isClosed) {
            return existing.engine
        }
        val lock = engineLocks.getOrPut(record.id) { Mutex() }
        return lock.withLock {
            val again = engines[record.id]
            if (again != null && again.hash == record.scriptHash && !again.engine.isClosed) {
                return@withLock again.engine
            }
            val context = appContext ?: throw IllegalStateException("落雪运行环境未初始化")
            val script = requireStore().readScript(record.id)
            val metadata = LxScriptMetadata(
                name = record.name,
                description = record.description,
                version = record.version,
                author = record.author,
                homepage = record.homepage
            )
            val engine = LxScriptEngine(
                appContext = context,
                sourceId = record.id,
                metadata = metadata,
                rawScript = script,
                client = client,
                onUpdateNotice = { notice ->
                    notices.value = notices.value.filterNot { it.sourceId == notice.sourceId } + notice
                }
            )
            engine.start()
            engines[record.id] = EngineEntry(record.scriptHash, engine)
            engine
        }
    }

    private fun closeEngine(id: String) {
        engines.remove(id)?.engine?.close()
    }

    private fun bumpGeneration() {
        configurationGeneration.incrementAndGet()
    }

    private fun requireStore(): LxSourceStore =
        store ?: throw IllegalStateException("落雪运行环境未初始化")

    private suspend fun downloadScript(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", "XMusic/1.0").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("下载音源失败：HTTP ${response.code}")
            val bytes = response.body?.bytes() ?: throw IllegalStateException("音源内容为空")
            require(bytes.size <= MAX_SCRIPT_BYTES) { "音源脚本超过 2 MB" }
            bytes.toString(Charsets.UTF_8)
        }
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
