package com.xmgo.music.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 一段参考音。音高是歌曲**原调**（升降调由界面按当前 keyShift 平移），
 * 起止时刻是 [SystemClock.elapsedRealtime] 毫秒，界面换算到歌曲时间轴后画横条。
 */
data class ReferenceNote(
    val startAtMs: Long,
    val endAtMs: Long,
    val midi: Int,
    val pitch: Float = midi.toFloat()
)

data class ReferencePitchState(
    val notes: List<ReferenceNote> = emptyList()
)

/**
 * 播放音频参考音高提取：从 AudioSink 的 PCM 中置声道（人声通常在中间）实时取主旋律音高，
 * 切成一段段 [ReferenceNote] 供音准线画参考音横条、判「唱准」。
 *
 * 与参考项目「离线从干净人声轨提 contour」不同，这里只有混音流，所以走实时旁路：
 * 12kHz 中置单声道、170ms 窗、20ms 步进，[MelodySalience] 谐波显著度提主旋律 +
 * 三帧中值 + 八度跳变纠正 + 连续音高切分，分析在独立后台线程，不占音频线程。
 * 切歌 / 拖动 / 升降调时 [reset] 清掉旧音符。
 */
object ReferencePitchTracker {
    const val TARGET_RATE = 12_000

    private const val WINDOW = 2048         // 170ms @12kHz，半音分辨率约 6Hz
    private const val HOP_SAMPLES = 240     // 20ms
    private const val HOP_MS = 20L
    private const val MIN_RMS = 0.0025f
    /** 混音里偶发漏检：短时沿用上一帧音高，避免把一句唱词切碎。 */
    private const val MAX_HOLD_FRAMES = 6
    private const val MIN_MIDI = 48f        // C3
    private const val MAX_MIDI = 84f        // C6
    /** 带通：去直流/超低频与高频镲片，显著度计算本身再做谱白化。 */
    private const val HP_HZ = 120f
    private const val LP_HZ = 3_000f
    private const val SPLIT_SEMITONES = 0.8f
    private const val SPLIT_FRAMES = 4
    private const val BRIDGE_MS = 180L
    private const val MIN_NOTE_MS = 90L
    /** 一个音最长 1.5s 就收笔，持续垫底长音也切成可读的横条。 */
    private const val MAX_NOTE_MS = 1_500L
    private const val KEEP_MS = 12_000L
    private const val MAX_NOTES = 36

    /** 仅在 K 歌页开启，避免平时播放白耗电。 */
    @Volatile
    var enabled: Boolean = false
        private set

    private val _state = MutableStateFlow(ReferencePitchState())
    val state: StateFlow<ReferencePitchState> = _state.asStateFlow()

    private class Chunk(val samples: FloatArray, val atMs: Long)

    private val lock = Any()
    private val queue = ArrayDeque<Chunk>()
    private var worker: Thread? = null
    private var generation = 0
    private var analysisGen = -1

    // 以下仅由分析线程读写，跨「队列取空→线程退出→下一块重启」保留，避免把正在唱的音符切碎
    private val history = FloatArray(WINDOW + HOP_SAMPLES)
    private val filtered = FloatArray(WINDOW + HOP_SAMPLES)
    private val hpA = 1f / (1f + (2f * Math.PI * HP_HZ / TARGET_RATE).toFloat())
    private val lpA = (1f - Math.exp(-2.0 * Math.PI * LP_HZ / TARGET_RATE)).toFloat()
    private var hpIn = 0f
    private var hpOut = 0f
    private var lpOut = 0f
    private var filled = 0
    private var lastMidi = Float.NaN
    private val median = FloatArray(3) { Float.NaN }
    private var medianHead = 0
    private var holdFrames = 0
    private var lastPublishMs = 0L
    private val notes = ArrayList<ReferenceNote>()
    private val builder = NoteBuilder()
    private val salience = MelodySalience(WINDOW, TARGET_RATE)

    /** 音频线程调用：送入降采样到 [TARGET_RATE] 的中置单声道，[atMs] 为这一块进入 AudioSink 的墙上时刻。 */
    fun feed(mono: FloatArray, atMs: Long) {
        if (!enabled || mono.isEmpty()) return
        synchronized(lock) {
            queue.addLast(Chunk(mono.copyOf(), atMs))
            if (queue.size > 64) queue.removeFirst()
            if (worker == null) {
                worker = Thread { loop(generation) }.apply {
                    isDaemon = true
                    name = "xm-reference-pitch"
                    start()
                }
            }
        }
    }

    fun setEnabled(value: Boolean) {
        enabled = value
        if (!value) reset()
    }

    fun reset() {
        synchronized(lock) {
            generation++
            queue.clear()
        }
        _state.value = ReferencePitchState()
    }

    private fun clearAnalysis() {
        filled = 0
        hpIn = 0f; hpOut = 0f; lpOut = 0f
        lastMidi = Float.NaN
        median.fill(Float.NaN)
        medianHead = 0
        holdFrames = 0
        notes.clear()
        builder.reset()
    }

    private fun loop(gen: Int) {
        if (analysisGen != gen) {
            clearAnalysis()
            analysisGen = gen
        }
        while (true) {
            val chunk = synchronized(lock) {
                if (gen != generation) {
                    clearAnalysis()
                    // 必须连 worker 一起清：否则 feed() 看到非空就永不重启，
                    // 换歌/拖进度/升降调（都走 reset）之后参考音提取整个进程内停摆
                    worker = null
                    return
                }
                queue.removeFirstOrNull()
            }
            if (chunk == null) {
                synchronized(lock) {
                    if (gen != generation) {
                        clearAnalysis()
                        worker = null
                        return
                    }
                    if (queue.isEmpty()) {
                        worker = null
                        return
                    }
                }
                continue
            }
            var offset = 0
            var dirty = false
            while (offset < chunk.samples.size) {
                val take = minOf(HOP_SAMPLES, chunk.samples.size - offset)
                val atMs = chunk.atMs + offset * 1000L / TARGET_RATE
                if (filled + take <= history.size) {
                    System.arraycopy(chunk.samples, offset, history, filled, take)
                    filled += take
                } else {
                    val drop = filled + take - history.size
                    System.arraycopy(history, drop, history, 0, filled - drop)
                    System.arraycopy(chunk.samples, offset, history, filled - drop, take)
                    filled = history.size
                }
                val writeFrom = filled - take
                for (k in 0 until take) {
                    val x = history[writeFrom + k]
                    val hp = hpA * (hpOut + x - hpIn)
                    hpIn = x
                    hpOut = hp
                    lpOut += lpA * (hp - lpOut)
                    filtered[writeFrom + k] = lpOut
                }
                offset += take
                if (filled < WINDOW) continue

                val winStart = filled - WINDOW
                var sumSq = 0f
                var j = 0
                while (j < WINDOW) {
                    val v = filtered[winStart + j]
                    sumSq += v * v
                    j++
                }
                val rms = sqrt(sumSq / WINDOW)
                val detected = if (rms >= MIN_RMS) {
                    salience.detect(filtered, winStart, lastMidi)
                        ?.first?.takeIf { it in MIN_MIDI..MAX_MIDI }
                } else null

                median[medianHead] = detected ?: Float.NaN
                medianHead = (medianHead + 1) % 3
                var midi = medianOf3(median[0], median[1], median[2])
                if (!midi.isNaN()) {
                    holdFrames = 0
                } else if (rms >= MIN_RMS && !lastMidi.isNaN() && holdFrames < MAX_HOLD_FRAMES) {
                    midi = lastMidi
                    holdFrames++
                }
                if (!midi.isNaN() && !lastMidi.isNaN()) {
                    val diff = midi - lastMidi
                    if (abs(diff) >= 9f) {
                        // YIN 偶发锁到八度：挪回离上一帧最近的八度
                        midi -= 12f * (diff / 12f).roundToInt()
                    } else if (abs(diff) > 3.5f) {
                        midi = lastMidi + diff.coerceIn(-3.5f, 3.5f)
                    }
                }
                lastMidi = midi
                // 窗中心对应的墙上时刻
                val frameAt = atMs - WINDOW * 500L / TARGET_RATE
                builder.push(midi, frameAt)?.let { note ->
                    notes.add(note)
                    dirty = true
                }
            }
            val wall = SystemClock.elapsedRealtime()
            while (notes.isNotEmpty() && (notes[0].endAtMs < wall - KEEP_MS || notes.size > MAX_NOTES)) {
                notes.removeAt(0)
                dirty = true
            }
            // 进行中的横条每 200ms 发布一次，让音准线跟着长
            if (!dirty && wall - lastPublishMs >= 200L && builder.current() != null) {
                dirty = true
            }
            if (dirty) {
                lastPublishMs = wall
                synchronized(lock) {
                    if (gen == generation) {
                        val all = builder.current()?.let { notes + it } ?: notes.toList()
                        _state.value = ReferencePitchState(notes = all)
                    }
                }
            }
        }
    }

    private fun medianOf3(a: Float, b: Float, c: Float): Float {
        var n = 0
        val scratch = FloatArray(3)
        if (!a.isNaN()) scratch[n++] = a
        if (!b.isNaN()) scratch[n++] = b
        if (!c.isNaN()) scratch[n++] = c
        if (n == 0) return Float.NaN
        java.util.Arrays.sort(scratch, 0, n)
        return scratch[n / 2]
    }

    /** 把连续帧音高切成音符：音高持续变化或停顿超过阈值就断开。 */
    private class NoteBuilder {
        private var start = 0L
        private var end = 0L
        private var sum = 0f
        private var count = 0
        private var pitch = Float.NaN
        private var deviating = 0
        private var devStart = 0L
        private var devPitch = Float.NaN

        fun reset() {
            count = 0
            sum = 0f
            pitch = Float.NaN
            deviating = 0
        }

        /** 进行中那段（还没收笔）也暴露出来，否则音准线上永远缺最新一截横条。 */
        fun current(): ReferenceNote? {
            if (count == 0 || pitch.isNaN()) return null
            return ReferenceNote(start, end, pitch.roundToInt().coerceIn(0, 127), pitch)
        }

        fun push(midi: Float, atMs: Long): ReferenceNote? {
            if (midi.isNaN()) {
                return if (count > 0 && atMs - end > BRIDGE_MS) close(end) else null
            }
            if (count == 0) {
                open(atMs, midi)
                return null
            }
            if (abs(midi - pitch) > SPLIT_SEMITONES) {
                deviating++
                if (deviating == 1) {
                    devStart = atMs
                    devPitch = midi
                }
                if (deviating >= SPLIT_FRAMES) {
                    val done = close(devStart)
                    open(devStart, devPitch)
                    end = atMs + HOP_MS
                    sum += midi
                    count++
                    pitch = sum / count
                    return done
                }
                return null
            }
            deviating = 0
            end = atMs + HOP_MS
            sum += midi
            count++
            pitch = sum / count
            // 持平过久的长音也定期收笔：混音里常有持续垫底长音，不收笔就永远没有横条
            return if (end - start >= MAX_NOTE_MS) {
                val carried = pitch
                val done = close(end)
                open(end, carried)
                done
            } else null
        }

        private fun open(atMs: Long, midi: Float) {
            start = atMs
            end = atMs + HOP_MS
            sum = midi
            count = 1
            pitch = midi
            deviating = 0
        }

        private fun close(at: Long): ReferenceNote? {
            val result = if (count > 0 && at - start >= MIN_NOTE_MS) {
                ReferenceNote(start, at, pitch.roundToInt().coerceIn(0, 127), pitch)
            } else null
            count = 0
            sum = 0f
            pitch = Float.NaN
            deviating = 0
            return result
        }
    }
}

/** 按墙上时刻找覆盖 [atMs] 的参考音（[notes] 已按开始时间排好序）。 */
internal fun referenceNoteAt(notes: List<ReferenceNote>, atMs: Long): ReferenceNote? {
    var lo = 0
    var hi = notes.lastIndex
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val note = notes[mid]
        when {
            atMs < note.startAtMs -> hi = mid - 1
            atMs >= note.endAtMs -> lo = mid + 1
            else -> return note
        }
    }
    return null
}
