package com.xmgo.music.playback

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class KaraokeScoreState(
    val running: Boolean = false,
    /** 已拿到录音权限。 */
    val permitted: Boolean = false,
    /** 麦克风音量 0..1（驱动电平条）。 */
    val level: Float = 0f,
    /** 当前检测到的音名（如 A4）；没唱或测不准时为 null。 */
    val note: String? = null,
    /** 0..100：跟唱时长占比 × 0.6 + 音高稳定度 × 0.4。 */
    val score: Int = 0,
    /** 跟唱时长占比（%）。 */
    val coverage: Int = 0,
    /** 音高稳定度（%，连续两次音高相差 60 音分以内算稳）。 */
    val stablePercent: Int = 0,
    /** 当前检测到的音高（MIDI 音高，浮点；没唱到为 null）。 */
    val midi: Float? = null,
    /** 当前音高相对最近半音的偏差（音分，负数偏低 / 正数偏高）。 */
    val cents: Int? = null,
    /** 最近几秒的音高轨迹（MIDI，Float.NaN 表示静音），给音准线绘制用。 */
    val trail: List<Float> = emptyList(),
    /** 与 [trail] 一一对应的采样时刻（SystemClock.elapsedRealtime 毫秒），用于对齐歌曲时间轴。 */
    val trailTimes: List<Long> = emptyList()
)

/**
 * K 歌打分：麦克风采集 + 自相关基频检测。
 *
 * 没有分离出的人声参考轨，所以打分基于「跟唱时长占比 + 音高稳定度」，
 * 不做逐音与参考旋律的比对，界面也如实标注。
 */
object KaraokeScorer {
    private const val SAMPLE_RATE = 16000
    private const val WINDOW = 1024
    private const val MIN_FREQ = 80f
    private const val MAX_FREQ = 1000f
    /** 音量阈值（rms 归一化到 0..1）。 */
    private const val SING_THRESHOLD = 0.02f
    /** 相邻两次音高差在这个音分数以内算稳定。 */
    private const val STABLE_CENTS = 60f
    /** YIN 累积均值归一化差函数的谷值阈值（参考 TarsosDSP / AllKaraoke 常用取值）。 */
    private const val YIN_THRESHOLD = 0.18f
    /** 音高轨迹保留的帧数（每帧约 64ms，约 7.7 秒）。 */
    private const val TRAIL_MAX = 120

    private val _state = MutableStateFlow(KaraokeScoreState())
    val state: StateFlow<KaraokeScoreState> = _state.asStateFlow()

    @Volatile
    private var running = false
    private var worker: Thread? = null

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun start(context: Context) {
        val granted = hasPermission(context)
        _state.value = KaraokeScoreState(permitted = granted)
        if (!granted || running) return
        running = true
        _state.value = KaraokeScoreState(permitted = true, running = true)
        worker = Thread { loop() }.apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
        _state.value = KaraokeScoreState(
            permitted = _state.value.permitted,
            running = false,
            score = _state.value.score,
            coverage = _state.value.coverage,
            stablePercent = _state.value.stablePercent,
            midi = null,
            cents = null,
            trail = _state.value.trail,
            trailTimes = _state.value.trailTimes
        )
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufSize = maxOf(minBuf, WINDOW * 4)
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize
            )
        } catch (_: Throwable) {
            null
        }
        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record?.release() }
            running = false
            _state.update { it.copy(running = false) }
            return
        }
        try {
            record.startRecording()
            val buf = ShortArray(WINDOW)
            var totalFrames = 0
            var singingFrames = 0
            var stableFrames = 0
            var prevPitch = 0f
            val trail = ArrayDeque<Float>()
            val trailTimes = ArrayDeque<Long>()
            while (running) {
                var read = 0
                while (read < WINDOW && running) {
                    val n = record.read(buf, read, WINDOW - read)
                    if (n <= 0) break
                    read += n
                }
                if (read < WINDOW) continue
                totalFrames++
                var sumSq = 0.0
                for (s in buf) {
                    val v = s / 32768f
                    sumSq += v * v
                }
                val rms = sqrt(sumSq / WINDOW).toFloat()
                val singing = rms >= SING_THRESHOLD
                var pitch: Float? = null
                if (singing) {
                    pitch = detectPitch(buf)
                    singingFrames++
                    if (pitch != null) {
                        if (prevPitch > 0f && abs(cents(prevPitch, pitch)) <= STABLE_CENTS) {
                            stableFrames++
                        }
                        prevPitch = pitch
                    } else {
                        prevPitch = 0f
                    }
                } else {
                    prevPitch = 0f
                }
                val coverage = if (totalFrames > 0) singingFrames * 100 / totalFrames else 0
                val stable = if (singingFrames > 0) stableFrames * 100 / singingFrames else 0
                val score = (coverage * 0.6f + stable * 0.4f).roundToInt().coerceIn(0, 100)
                // 音高转 MIDI（浮点，保留偏差），连续静音记 NaN 断开轨迹
                val midi = pitch?.let { 69f + 12f * log2(it / 440f) }
                val cents = midi?.let { ((it - it.roundToInt()) * 100f).roundToInt() }
                trail.addLast(midi ?: Float.NaN)
                trailTimes.addLast(SystemClock.elapsedRealtime())
                while (trail.size > TRAIL_MAX) trail.removeFirst()
                while (trailTimes.size > TRAIL_MAX) trailTimes.removeFirst()
                _state.update {
                    it.copy(
                        running = true,
                        level = (rms / 0.25f).coerceIn(0f, 1f),
                        note = pitch?.let(::noteName),
                        score = score,
                        coverage = coverage,
                        stablePercent = stable,
                        midi = midi,
                        cents = cents,
                        trail = trail.toList(),
                        trailTimes = trailTimes.toList()
                    )
                }
            }
        } catch (_: Throwable) {
            // 录音被中断等：静默结束，不影响播放
        } finally {
            runCatching { record.stop() }
            record.release()
            running = false
            _state.update { it.copy(running = false, level = 0f, note = null, midi = null, cents = null) }
        }
    }

    /**
     * YIN 基频估计（de Cheveigné & Kawahara 2002；参数参考 TarsosDSP / AllKaraoke，实现自行编写）。
     *
     * 累积均值归一化差函数（CMNDF）里第一个低于 [YIN_THRESHOLD] 的谷，取基频周期；
     * 在原始差函数上做抛物线插值细化周期。相比「取最大归一化自相关」的朴素做法，
     * 第一个谷天然落在基频而不是倍频上，避免音准线在八度之间来回跳成锯齿。
     */
    private fun detectPitch(buf: ShortArray): Float? {
        val n = buf.size
        var mean = 0.0
        for (s in buf) mean += s
        mean /= n
        val x = FloatArray(n) { ((buf[it] - mean) / 32768.0).toFloat() }
        val minTau = (SAMPLE_RATE / MAX_FREQ).toInt().coerceAtLeast(2)
        val maxTau = (SAMPLE_RATE / MIN_FREQ).toInt().coerceAtMost(n / 2 - 1)
        if (maxTau <= minTau) return null
        // 差函数 d(tau)：窗内平移 tau 后的均方误差
        val diff = FloatArray(maxTau + 1)
        for (tau in 1..maxTau) {
            var sum = 0f
            val limit = n - tau
            var j = 0
            while (j < limit) {
                val d = x[j] - x[j + tau]
                sum += d * d
                j++
            }
            diff[tau] = sum
        }
        var running = 0f
        for (tau in 1..maxTau) {
            running += diff[tau]
            if (tau < minTau) continue
            val cmndf = if (running > 0f) diff[tau] * tau / running else 1f
            if (cmndf < YIN_THRESHOLD) {
                // 走到谷底，用相邻三点抛物线插值细化周期
                var best = tau
                while (best + 1 <= maxTau && diff[best + 1] < diff[best]) best++
                if (best > minTau && best < maxTau) {
                    val y0 = diff[best - 1]
                    val y1 = diff[best]
                    val y2 = diff[best + 1]
                    val denom = y0 - 2f * y1 + y2
                    val shift = if (abs(denom) > 1e-9f) ((y0 - y2) / (2f * denom)).coerceIn(-0.5f, 0.5f) else 0f
                    val refined = best + shift
                    return if (refined > 0f) SAMPLE_RATE / refined else best.toFloat()
                }
                return SAMPLE_RATE / best.toFloat()
            }
        }
        return null
    }

    private fun cents(a: Float, b: Float): Float =
        1200f * log2(a.toDouble() / b.toDouble()).toFloat()

    private fun noteName(freq: Float): String {
        val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val midi = (69 + 12 * log2(freq / 440f)).roundToInt()
        if (midi < 0) return ""
        val octave = midi / 12 - 1
        return names[midi % 12] + octave
    }
}
