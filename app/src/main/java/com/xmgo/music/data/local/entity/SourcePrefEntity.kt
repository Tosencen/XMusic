package com.xmgo.music.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 音源偏好（v5）：用户固定的优先音源与各音源的排序。
 * 固定音源在聚合换源时优先尝试；排序决定候选源的尝试顺序。
 */
@Entity(tableName = "source_prefs")
data class SourcePrefEntity(
    @PrimaryKey val sourceId: String,
    val priority: Int = 0,
    val pinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)
