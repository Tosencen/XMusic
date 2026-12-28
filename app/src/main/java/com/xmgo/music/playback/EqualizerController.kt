package com.xmgo.music.playback

import android.media.audiofx.Equalizer
import com.xmgo.music.data.datastore.EqualizerSettings
import com.xmgo.music.data.datastore.EqualizerStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class EqualizerAvailability { NoSession, Available, Unsupported }

data class EqualizerBand(
    val band: Int,
    val freqHz: Int,
    val levelDb: Float,
    val minDb: Float,
    val maxDb: Float
)

data class EqPreset(
    val id: String,
    val label: String,
    /** 目标频率(Hz) → 增益(dB)；按频率就近映射到设备实际频段。 */
    val curve: List<Pair<Int, Float>> = emptyList()
)

object EqPresets {
    val flat = EqPreset("flat", "平直")
    val pop = EqPreset("pop", "流行", listOf(60 to 4f, 230 to 2f, 910 to 0f, 3600 to 2f, 14000 to 3f))
    val rock = EqPreset("rock", "摇滚", listOf(60 to 5f, 230 to 2f, 910 to -1f, 3600 to 3f, 14000 to 4f))
    val jazz = EqPreset("jazz", "爵士", listOf(60 to 3f, 230 to 1f, 910 to 0f, 3600 to 2f, 14000 to 3f))
    val vocal = EqPreset("vocal", "人声", listOf(60 to -2f, 230 to -1f, 910 to 3f, 3600 to 2f, 14000 to 0f))
    val all = listOf(flat, pop, rock, jazz, vocal)
    const val CUSTOM = "custom"

    fun byId(id: String): EqPreset? = all.firstOrNull { it.id == id }

    /**
     * 按设备实际频段中心频率，把预设曲线映射成各频段增益（dB）。
     * 纯函数：设备频段数与预设曲线点数无关，按对数距离就近匹配。
     */
    fun curveFor(preset: EqPreset, bandFreqs: List<Int>): List<Float> =
        bandFreqs.map { bandHz ->
            val nearest = preset.curve.minByOrNull { (freq, _) ->
                kotlin.math.abs(
                    kotlin.math.ln(freq.toDouble().coerceAtLeast(1.0)) -
                        kotlin.math.ln(bandHz.toDouble().coerceAtLeast(1.0))
                )
            }
            nearest?.second ?: 0f
        }
}

data class EqualizerUiState(
    val availability: EqualizerAvailability = EqualizerAvailability.NoSession,
    val settings: EqualizerSettings = EqualizerSettings(),
    val bands: List<EqualizerBand> = emptyList(),
    val effective: Boolean = false
)

/**
 * 均衡器：绑定当前 Media3 audio session，设置随本机保存。
 * 设备不支持时明确返回 [EqualizerAvailability.Unsupported]，不影响正常播放。
 */
class EqualizerController(
    private val store: EqualizerStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(EqualizerUiState())
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    private var effect: Equalizer? = null
    private var attachedSession = 0
    private var current = EqualizerSettings()
    private var loadJob: Job? = null

    init {
        loadJob = scope.launch {
            store.settings.collect { saved ->
                val changed = saved != current
                current = saved
                if (changed) {
                    effect?.let { eq ->
                        runCatching { eq.enabled = saved.enabled }
                        applyCurve(eq, saved)
                    }
                }
                publish()
            }
        }
    }

    @Synchronized
    fun attach(sessionId: Int) {
        if (sessionId <= 0 || sessionId == attachedSession) return
        releaseEffect()
        attachedSession = sessionId
        try {
            val eq = Equalizer(0, sessionId)
            effect = eq
            eq.enabled = current.enabled
            applyCurve(eq, current)
            _state.update {
                it.copy(
                    availability = EqualizerAvailability.Available,
                    effective = current.enabled
                )
            }
            publish()
        } catch (e: Exception) {
            effect = null
            _state.update {
                it.copy(
                    availability = EqualizerAvailability.Unsupported,
                    effective = false
                )
            }
        }
    }

    @Synchronized
    fun release() {
        releaseEffect()
        attachedSession = 0
        loadJob?.cancel()
        _state.update { it.copy(availability = EqualizerAvailability.NoSession, effective = false) }
    }

    private fun releaseEffect() {
        runCatching { effect?.release() }
        effect = null
    }

    fun setEnabled(enabled: Boolean) = update(current.copy(enabled = enabled))

    fun setPreset(presetId: String) {
        val preset = EqPresets.byId(presetId) ?: return
        update(current.copy(presetId = preset.id, levels = curveFor(preset, _state.value.bands)))
    }

    fun setBandLevel(band: Int, levelDb: Float) {
        val bands = _state.value.bands
        if (band !in bands.indices) return
        val levels = bands.mapIndexed { i, b ->
            if (i == band) levelDb.coerceIn(b.minDb, b.maxDb) else b.levelDb
        }
        update(current.copy(presetId = EqPresets.CUSTOM, levels = levels))
    }

    private fun update(next: EqualizerSettings) {
        current = next
        effect?.let { eq ->
            runCatching { eq.enabled = next.enabled }
            applyCurve(eq, next)
        }
        publish()
        scope.launch { store.save(next) }
    }

    private fun applyCurve(eq: Equalizer, settings: EqualizerSettings) {
        val count = runCatching { eq.numberOfBands.toInt() }.getOrNull() ?: return
        val range = runCatching { eq.bandLevelRange }.getOrNull() ?: return
        val minDb = range[0] / 100f
        val maxDb = range[1] / 100f
        val bands = (0 until count).map { i ->
            val freq = runCatching { centerFreq(eq, i) }.getOrElse { 1000 }
            EqualizerBand(i, freq, 0f, minDb, maxDb)
        }
        val levels = if (settings.presetId == EqPresets.CUSTOM && settings.levels.size == count) {
            settings.levels
        } else {
            curveFor(EqPresets.byId(settings.presetId) ?: EqPresets.flat, bands)
        }
        bands.indices.forEach { i ->
            val db = levels.getOrElse(i) { 0f }.coerceIn(minDb, maxDb)
            runCatching {
                eq.setBandLevel(i.toShort(), (db * 100).roundToInt().toShort())
            }
        }
    }

    private fun curveFor(preset: EqPreset, bands: List<EqualizerBand>): List<Float> =
        EqPresets.curveFor(preset, bands.map { it.freqHz }).mapIndexed { index, db ->
            val band = bands.getOrNull(index)
            if (band == null) db else db.coerceIn(band.minDb, band.maxDb)
        }

    /**
     * 频段中心频率（Hz）。
     *
     * 注意 Android 的 `getCenterFreq` 返回的是**毫赫兹**（mHz），要除以 1000；
     * `getBandFreqRange` 文档写 Hz，但部分实现（含模拟器）同样按 mHz 返回，
     * 这里用「中点超过 20kHz 即按 mHz 处理」的启发式兜底（人耳上限 20kHz，
     * 真机的频段中点不会超过这个量级）。
     */
    private fun centerFreq(eq: Equalizer, band: Int): Int {
        val direct = runCatching { eq.getCenterFreq(band.toShort()) }.getOrNull()
        if (direct != null && direct > 0) return direct / 1000
        val range = eq.getBandFreqRange(band.toShort())
        val mid = (range[0].toInt() + range[1].toInt()) / 2
        return if (mid > 20_000) mid / 1000 else mid
    }

    private fun publish() {
        val eq = effect
        val bands = if (eq != null) {
            runCatching {
                val count = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minDb = range[0] / 100f
                val maxDb = range[1] / 100f
                (0 until count).map { i ->
                    EqualizerBand(
                        band = i,
                        freqHz = centerFreq(eq, i),
                        levelDb = eq.getBandLevel(i.toShort()) / 100f,
                        minDb = minDb,
                        maxDb = maxDb
                    )
                }
            }.getOrDefault(emptyList())
        } else emptyList()
        _state.update {
            it.copy(
                settings = current,
                bands = bands,
                effective = it.availability == EqualizerAvailability.Available && current.enabled
            )
        }
    }
}
