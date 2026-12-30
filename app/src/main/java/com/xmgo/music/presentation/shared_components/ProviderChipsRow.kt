package com.xmgo.music.presentation.shared_components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xmgo.music.plugin.model.InstalledPlugin

/**
 * 音源切换 chips 行（对齐 myMusic 的 ProviderChips）。
 *
 * 选中的音源是填充态并带 ✓，其余是描边态；横向可滚动。
 * 首页与歌单页共用 —— 换源后各自重新拉数据。
 */
@Composable
fun ProviderChipsRow(
    plugins: List<InstalledPlugin>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp)
) {
    val listState = rememberLazyListState()
    val selectedIndex = plugins.indexOfFirst { it.id == selectedId }
    LaunchedEffect(selectedIndex, plugins.size) {
        if (selectedIndex >= 0) {
            listState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
        }
    }
    LazyRow(
        modifier = modifier,
        state = listState,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(plugins, key = { it.id }) { plugin ->
            val selected = plugin.id == selectedId
            FilterChip(
                selected = selected,
                onClick = { onSelect(plugin.id) },
                // 对齐 myMusic 的 MusicChip：选中 16dp 圆角填充态 + 对勾，未选中 8dp 圆角描边态
                shape = RoundedCornerShape(if (selected) 16.dp else 8.dp),
                label = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(plugin.name)
                    }
                }
            )
        }
    }
}
