package com.xmgo.music.playback

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
    val stablePercent: Int = 0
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
            stablePercent = _state.value.stablePercent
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
                _state.update {
                    it.copy(
                        running = true,
                        level = (rms / 0.25f).coerceIn(0f, 1f),
                        note = pitch?.let(::noteName),
                        score = score,
                        coverage = coverage,
                        stablePercent = stable
                    )
                }
            }
        } catch (_: Throwable) {
            // 录音被中断等：静默结束，不影响播放
        } finally {
            runCatching { record.stop() }
            record.release()
            running = false
            _state.update { it.copy(running = false, level = 0f, note = null) }
        }
    }

    /** 自相关基频检测：返回 Hz；音量太小或找不到明显周期时返回 null。 */
    private fun detectPitch(buf: ShortArray): Float? {
        val n = buf.size
        val half = n / 2
        var mean = 0.0
        for (s in buf) mean += s
        mean /= n
        val x = FloatArray(n) { ((buf[it] - mean) / 32768.0).toFloat() }
        var e0 = 0f
        for (i in 0 until half) e0 += x[i] * x[i]
        if (e0 <= 0f) return null
        val minLag = (SAMPLE_RATE / MAX_FREQ).toInt().coerceAtLeast(1)
        val maxLag = (SAMPLE_RATE / MIN_FREQ).toInt().coerceAtMost(half - 1)
        var bestLag = -1
        var bestScore = 0f
        for (lag in minLag..maxLag) {
            var corr = 0f
            var elag = 0f
            for (i in 0 until half) {
                val a = x[i]
                val b = x[i + lag]
                corr += a * b
                elag += b * b
            }
            if (elag <= 0f) continue
            val score = corr / sqrt(e0 * elag)
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }
        if (bestLag < 0 || bestScore < 0.6f) return null
        return SAMPLE_RATE.toFloat() / bestLag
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
