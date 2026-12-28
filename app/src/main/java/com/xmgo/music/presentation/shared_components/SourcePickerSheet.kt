package com.xmgo.music.presentation.shared_components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.xmgo.music.data.lx.LX_SOURCE_ID
import com.xmgo.music.data.lx.LxPlatform
import com.xmgo.music.data.lx.LxSourceRecord
import com.xmgo.music.data.lx.LxSources
import com.xmgo.music.data.lx.LxStream
import com.xmgo.music.playback.AggregatedTrack
import com.xmgo.music.plugin.model.Song
import com.xmgo.music.presentation.shared_components.formatDuration

/** 同曲多源选择弹层：逐平台列出可用候选，点击直接切到该源播放。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcePickerSheet(
    track: AggregatedTrack,
    sourceLabels: Map<String, String>,
    onPick: (Song) -> Unit,
    onDismiss: () -> Unit
) {
    // 落雪音源候选：以伪音源（sourceId = lx）的形式追加在平台候选之后。
    // 落雪不提供搜索，只给已知歌曲换一条取流线路，所以只能在已知歌上出现。
    //
    // 配对规则：曲目的每个平台候选 × 落雪脚本声明支持的平台 —— 只要脚本认识这个平台，
    // 就能用它给该平台的这首歌另开一条取流线路（脚本内部会自己按歌名/歌手找流）。
    val lxRecords by LxSources.records.collectAsState()
    val lxCandidates = remember(track, lxRecords) {
        val records = lxRecords.filter { it.enabled }
        if (records.isEmpty()) {
            emptyList()
        } else {
            track.candidates.flatMap { candidate ->
                val platform = LxPlatform.sourceKey(candidate.sourceId) ?: return@flatMap emptyList()
                records
                    .filter { it.capabilities[platform]?.actions?.contains("musicUrl") == true }
                    .map { record -> LxStream.songOf(record, platform, candidate) }
            }.distinctBy { it.rawId }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
    val all = track.candidates + lxCandidates
    Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text("选择音源", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "${track.title} · ${track.artist}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            all.forEachIndexed { index, song ->
                val isLx = song.sourceId == LX_SOURCE_ID
                androidx.compose.foundation.layout.Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(if (index == 0) 16.dp else 8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable {
                            onDismiss()
                            onPick(song)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isLx) {
                                "落雪 · ${lxLabelOf(song, lxRecords)}"
                            } else {
                                sourceLabels[song.sourceId] ?: song.sourceId
                            },
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = listOfNotNull(
                                song.artists.joinToString(" / ").ifEmpty { null },
                                song.album
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    if (song.durationMs > 0) {
                        Text(
                            text = formatDuration(song.durationMs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (index < all.lastIndex) Spacer(Modifier.height(2.dp))
            }
        }
    }
}

/** 落雪伪音源条目上显示的音源名（脚本名 · 平台）。 */
private fun lxLabelOf(song: Song, records: List<LxSourceRecord>): String {
    val entry = LxStream.parse(song.rawId) ?: return "音源"
    val platform = LxPlatform.labels[entry.platform] ?: entry.platform
    val script = records.firstOrNull { it.id == entry.recordId }?.name ?: "音源"
    return "$script · $platform"
}
