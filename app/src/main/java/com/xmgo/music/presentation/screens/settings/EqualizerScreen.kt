package com.xmgo.music.presentation.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xmgo.music.playback.EqPreset
import com.xmgo.music.playback.EqPresets
import com.xmgo.music.playback.EqualizerAvailability
import com.xmgo.music.playback.EqualizerBand
import com.xmgo.music.playback.EqualizerController
import com.xmgo.music.presentation.shared_components.SongRowSegmentGap
import org.koin.compose.getKoin
import java.util.Locale
import kotlin.math.roundToInt

/** 均衡器设置页：总开关 + 预设 + 按设备实际频段绘制的竖向增益滑杆（对齐 myMusic）。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, bottom = 8.dp)
                        ) {
                            Text(
                                text = "频段",
                                style = MaterialTheme.typography.titleMedium
                                    .copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.weight(1f)
                            )
                            val first = state.bands.first()
                            Text(
                                text = "${formatDb(first.minDb)} 至 ${formatDb(first.maxDb)} dB",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    item {
                        BandsPanel(
                            bands = state.bands,
                            enabled = settings.enabled,
                            trackHeight = 188.dp,
                            onLevel = { index, db -> controller.setBandLevel(index, db) }
                        )
                    }
                }
            }
        }
    }
}

/** 频段面板：一排竖向滑杆，超过 5 段可横向滚动（对齐 myMusic 的 BandsPanel）。 */
@Composable
private fun BandsPanel(
    bands: List<EqualizerBand>,
    enabled: Boolean,
    trackHeight: Dp,
    onLevel: (Int, Float) -> Unit
) {
    val scrollable = bands.size > 5
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 12.dp)
            .alpha(if (enabled) 1f else 0.5f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
            horizontalArrangement = if (scrollable) Arrangement.spacedBy(6.dp) else Arrangement.SpaceEvenly
        ) {
            bands.forEachIndexed { index, band ->
                BandSlider(
                    band = band,
                    enabled = enabled,
                    trackHeight = trackHeight,
                    onLevel = { db -> onLevel(band.band, db) },
                    modifier = if (scrollable) Modifier.width(56.dp) else Modifier.weight(1f)
                )
            }
        }
    }
}

/** 竖向滑杆：secondaryContainer 底，从底部向上用 primary 填充，顶端短横线为把手。 */
@Composable
private fun BandSlider(
    band: EqualizerBand,
    enabled: Boolean,
    trackHeight: Dp,
    onLevel: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    var heightPx by remember { mutableFloatStateOf(1f) }
    val latestBand by rememberUpdatedState(band)
    val latestOnLevel by rememberUpdatedState(onLevel)
    val fraction = ((band.levelDb - band.minDb) / (band.maxDb - band.minDb)).coerceIn(0f, 1f)
    val fill = trackHeight * fraction

    fun setFromY(y: Float) {
        val ratio = 1f - (y / heightPx).coerceIn(0f, 1f)
        val db = latestBand.minDb + ratio * (latestBand.maxDb - latestBand.minDb)
        latestOnLevel(db.coerceIn(latestBand.minDb, latestBand.maxDb))
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = formatDb(band.levelDb),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(trackHeight)
                .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(band.band, enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset -> setFromY(offset.y) }
                }
                .pointerInput(band.band, enabled) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        setFromY(change.position.y)
                    }
                }
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.secondaryContainer)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(fill)
                    .clip(
                        RoundedCornerShape(
                            topStart = 4.dp,
                            topEnd = 4.dp,
                            bottomStart = 16.dp,
                            bottomEnd = 16.dp
                        )
                    )
                    .background(scheme.primary)
            )
            // 填充太矮时把手画在底色上，换成 primary 才看得见
            val onFill = fill >= 14.dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        bottom = if (onFill) fill - 10.dp else 4.dp,
                        start = 6.dp,
                        end = 6.dp
                    )
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (onFill) scheme.onPrimary else scheme.primary)
            )
        }
        Text(
            text = formatFreq(band.freqHz),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

private fun formatFreq(hz: Int): String =
    if (hz >= 1000) String.format(Locale.US, "%.1f kHz", hz / 1000f).replace(".0 kHz", " kHz")
    else "$hz Hz"

private fun formatDb(db: Float): String {
    val rounded = (db * 2).roundToInt() / 2f
    return when {
        rounded > 0.001f -> "+" + trimDb(rounded)
        rounded < -0.001f -> trimDb(rounded)
        else -> "0"
    }
}

private fun trimDb(value: Float): String =
    if (value == value.roundToInt().toFloat()) value.roundToInt().toString()
    else String.format(Locale.US, "%.1f", value)
