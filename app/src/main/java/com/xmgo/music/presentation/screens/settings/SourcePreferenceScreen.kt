package com.xmgo.music.presentation.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xmgo.music.data.playlists.SourcePrefRepository
import com.xmgo.music.plugin.PluginManager
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import com.xmgo.music.presentation.shared_components.songRowSegmentShape
import kotlinx.coroutines.launch
import org.koin.compose.getKoin

/** 首选音源：固定某个平台，聚合换源时优先尝试它。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcePreferenceScreen(onNavigateUp: () -> Unit) {
    val pluginManager: PluginManager = getKoin().get()
    val repository: SourcePrefRepository = getKoin().get()
    val scope = rememberCoroutineScope()
    val plugins by pluginManager.pluginsFlow.collectAsState()
    val prefs by repository.observeAll().collectAsState(initial = emptyList())
    val pinnedId = prefs.firstOrNull { it.pinned }?.sourceId

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "首选音源",
                        style = MaterialTheme.typography.headlineLarge
                            .copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
        ) {
            val rows = listOf<Pair<String, String>?>(null) +
                plugins.map { it.id to it.name }
            itemsIndexed(rows) { index, row ->
                val sourceId = row?.first
                val title = row?.second ?: "跟随自动（不固定）"
                val selected = row == null && pinnedId == null ||
                    (sourceId != null && sourceId == pinnedId)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clip(songRowSegmentShape(index, rows.size))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable {
                            scope.launch { repository.setPinned(sourceId) }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (sourceId == null) "换源时按主音源顺序尝试"
                            else "换源时优先尝试这个平台",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (selected) Icons.Rounded.CheckCircle
                        else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
