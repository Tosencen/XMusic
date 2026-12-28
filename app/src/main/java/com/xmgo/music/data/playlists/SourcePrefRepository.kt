package com.xmgo.music.data.playlists

import com.xmgo.music.data.local.dao.SourcePrefDao
import com.xmgo.music.data.local.entity.SourcePrefEntity
import com.xmgo.music.playback.SourceResolver
import kotlinx.coroutines.flow.Flow

/**
 * 音源偏好：用户固定的优先音源 + 各音源排序。
 * 固定音源写入 [SourceResolver]，聚合换源时优先尝试该平台。
 */
class SourcePrefRepository(private val dao: SourcePrefDao) {

    fun observeAll(): Flow<List<SourcePrefEntity>> = dao.observeAll()

    suspend fun pinnedSourceId(): String? = dao.getPinned()?.sourceId

    suspend fun setPinned(sourceId: String?) {
        dao.clearPinned()
        if (sourceId.isNullOrBlank()) {
            SourceResolver.pinnedSourceId = null
            return
        }
        val existing = dao.get(sourceId)
        dao.upsert(
            (existing ?: SourcePrefEntity(sourceId = sourceId)).copy(
                pinned = true,
                updatedAt = System.currentTimeMillis()
            )
        )
        SourceResolver.pinnedSourceId = sourceId
    }

    suspend fun setPriority(order: List<String>) {
        order.forEachIndexed { index, sourceId ->
            val existing = dao.get(sourceId) ?: SourcePrefEntity(sourceId = sourceId)
            dao.upsert(existing.copy(priority = index, updatedAt = System.currentTimeMillis()))
        }
    }

    /** 启动时把固定音源载入内存，供换源策略立即生效。 */
    suspend fun loadIntoResolver() {
        SourceResolver.pinnedSourceId = pinnedSourceId()
    }
}
