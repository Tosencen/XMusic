package com.xmgo.music.data.lx

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/** 最多保存的自定义音源数量（和参考项目一致的上限，避免无限堆脚本）。 */
const val MAX_LX_SOURCES = 12

/** 单个脚本大小上限。 */
const val MAX_LX_SCRIPT_BYTES = 2 * 1024 * 1024

/**
 * 落雪音源存储：元数据与脚本分开落盘。
 *
 * 元数据是一个小 JSON（列表快照要进 UI），脚本单独存文件（几百 KB 的 JS 不适合进快照）。
 * 脚本文件名带 hash，内容变了就是新文件，旧文件顺带清掉。
 */
class LxSourceStore(context: Context) {
    private val directory = File(context.filesDir, "lx-sources")
    private val metadataFile = File(directory, "sources.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private val mutex = Mutex()
    private val mutableRecords = MutableStateFlow(readRecords())
    val records: StateFlow<List<LxSourceRecord>> = mutableRecords.asStateFlow()

    fun get(id: String): LxSourceRecord? = mutableRecords.value.firstOrNull { it.id == id }

    fun findByUrl(url: String): LxSourceRecord? = mutableRecords.value.firstOrNull {
        it.sourceUrl.isNotBlank() && it.sourceUrl == url
    }

    /** 读脚本内容；文件不在了（被删/换 hash）抛「请重新导入」。 */
    suspend fun readScript(id: String): String = withContext(Dispatchers.IO) {
        val record = get(id) ?: throw IllegalArgumentException("音源不存在或已删除")
        val bytes = try {
            AtomicFile(scriptFile(id, record.scriptHash)).openRead().use { it.readBytes() }
        } catch (_: java.io.IOException) {
            throw IllegalArgumentException("音源脚本文件不存在，请重新导入")
        }
        require(bytes.size <= MAX_LX_SCRIPT_BYTES) { "音源脚本文件超过大小限制" }
        bytes.toString(Charsets.UTF_8)
    }

    /** 保存音源：写脚本 + 更新元数据。 */
    suspend fun save(record: LxSourceRecord, script: String): LxSourceRecord = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = mutableRecords.value
            require(record.id.isNotBlank() && record.name.isNotBlank()) { "音源信息不完整" }
            require(record.id in current.map { it.id } || current.size < MAX_LX_SOURCES) {
                "最多保存 $MAX_LX_SOURCES 个自定义音源"
            }
            val bytes = script.toByteArray(Charsets.UTF_8)
            require(bytes.size <= MAX_LX_SCRIPT_BYTES) { "脚本超过 2 MB，无法导入" }
            val target = scriptFile(record.id, record.scriptHash)
            atomicWrite(target, bytes)
            val updated = current.indexOfFirst { it.id == record.id }.let { index ->
                if (index >= 0) current.toMutableList().apply { this[index] = record } else current + record
            }
            writeRecords(updated)
            // 清掉同 id 的旧脚本文件（换 hash 后残留）
            directory.listFiles()?.filter { it.name.startsWith("${record.id}-") && it.name != target.name }
                ?.forEach { it.delete() }
            record
        }
    }

    suspend fun setEnabled(id: String, enabled: Boolean) = update(id) { it.copy(enabled = enabled) }

    /** 调整排序（delta 为 ±1）。音源按列表顺序依次尝试取流，顺序即优先级。 */
    suspend fun move(id: String, delta: Int) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = mutableRecords.value.toMutableList()
            val from = current.indexOfFirst { it.id == id }
            if (from < 0) return@withLock
            val to = (from + delta).coerceIn(0, current.lastIndex)
            if (from == to) return@withLock
            val item = current.removeAt(from)
            current.add(to, item)
            writeRecords(current)
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = mutableRecords.value
            if (current.none { it.id == id }) return@withLock
            writeRecords(current.filterNot { it.id == id })
            directory.listFiles()?.filter { it.name.startsWith("$id-") }?.forEach { it.delete() }
        }
    }

    private suspend fun update(id: String, transform: (LxSourceRecord) -> LxSourceRecord) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = mutableRecords.value
                val index = current.indexOfFirst { it.id == id }
                if (index < 0) return@withLock
                val updated = current.toMutableList()
                updated[index] = transform(updated[index])
                writeRecords(updated)
            }
        }
    }

    private fun readRecords(): List<LxSourceRecord> = runCatching {
        val text = AtomicFile(metadataFile).openRead().use { it.readBytes().toString(Charsets.UTF_8) }
        json.decodeFromString<List<LxSourceRecord>>(text)
            .filter { it.id.isNotBlank() && it.name.isNotBlank() }
            .take(MAX_LX_SOURCES)
    }.getOrDefault(emptyList())

    private fun writeRecords(records: List<LxSourceRecord>) {
        atomicWrite(metadataFile, json.encodeToString(records).toByteArray(Charsets.UTF_8))
        mutableRecords.value = records
    }

    private fun scriptFile(id: String, hash: String): File {
        require(id.all { it.isLetterOrDigit() || it == '_' || it == '-' }) { "非法音源 ID" }
        require(hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' }) { "非法脚本哈希" }
        return File(directory, "$id-$hash.js")
    }

    private fun atomicWrite(file: File, bytes: ByteArray) {
        directory.mkdirs()
        val atomic = AtomicFile(file)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            output.flush()
            atomic.finishWrite(output)
        } catch (error: Throwable) {
            atomic.failWrite(output)
            throw error
        }
    }
}
