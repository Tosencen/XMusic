package com.xmgo.music.presentation.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xmgo.music.playback.EqPreset
import com.xmgo.music.playback.EqPresets
import com.xmgo.music.playback.EqualizerAvailability
import com.xmgo.music.playback.EqualizerController
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import org.koin.compose.getKoin
import java.util.Locale
import kotlin.math.roundToInt

/** 均衡器设置页：总开关 + 预设 + 按设备实际频段绘制的增益滑杆。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(onNavigateUp: () -> Unit) {
    val controller: EqualizerController = getKoin().get()
    val state by controller.state.collectAsState()
    val settings = state.settings
    val supported = state.availability != EqualizerAvailability.Unsupported

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "均衡器",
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
                },
                actions = {
                    if (supported && state.bands.isNotEmpty()) {
                        TextButton(onClick = { controller.setPreset(EqPresets.flat.id) }) {
                            Text("重置")
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 8.dp,
                bottom = 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(SongRowSegmentGap)
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Equalizer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("启用均衡器", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = when (state.availability) {
                                    EqualizerAvailability.Unsupported ->
                                        "当前设备不支持均衡器，不影响播放"
                                    EqualizerAvailability.NoSession ->
                                        "开始播放后绑定到音频会话并生效"
                                    EqualizerAvailability.Available ->
                                        if (settings.enabled) "已生效 · 随播放会话自动应用"
                                        else "已关闭 · 开启后作用于当前播放"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.enabled && supported,
                            onCheckedChange = { controller.setEnabled(it) },
                            enabled = supported
                        )
                    }
                }
            }

            if (supported) {
                item {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "预设",
                        style = MaterialTheme.typography.titleMedium
                            .copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                    )
                }
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val chips = EqPresets.all +
                            if (settings.presetId == EqPresets.CUSTOM) {
                                listOf(EqPreset(EqPresets.CUSTOM, "自定义"))
                            } else emptyList()
                        chips.forEach { preset ->
                            FilterChip(
                                selected = settings.presetId == preset.id,
                                onClick = { controller.setPreset(preset.id) },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }

                if (state.bands.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "频段增益",
                            style = MaterialTheme.typography.titleMedium
                                .copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                        )
                    }
                    itemsIndexed(state.bands, key = { _, it -> it.band }) { index, band ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(
                                topStart = if (index == 0) 16.dp else 4.dp,
                                topEnd = if (index == 0) 16.dp else 4.dp,
                                bottomStart = if (index == state.bands.lastIndex) 16.dp else 4.dp,
                                bottomEnd = if (index == state.bands.lastIndex) 16.dp else 4.dp
                            ),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = formatFreq(band.freqHz),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = formatDb(band.levelDb),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.width(56.dp)
                                    )
                                }
                                Slider(
                                    value = band.levelDb,
                                    onValueChange = { controller.setBandLevel(band.band, it) },
                                    valueRange = band.minDb..band.maxDb,
                                    steps = ((band.maxDb - band.minDb) * 2).roundToInt()
                                        .minus(1).coerceAtLeast(0),
                                    enabled = settings.enabled
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatFreq(hz: Int): String =
    if (hz >= 1000) String.format(Locale.US, "%.1f kHz", hz / 1000f) else "$hz Hz"

private fun formatDb(db: Float): String =
    if (db > 0) "+%.1f dB".format(Locale.US, db) else "%.1f dB".format(Locale.US, db)
