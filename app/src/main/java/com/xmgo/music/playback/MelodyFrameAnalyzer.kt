package com.xmgo.music.playback

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 逐帧主旋律提取 + 切音符：实时旁路（[ReferencePitchTracker]，时刻是墙上时钟）与
 * 离线整轨分析（[OfflineReference]，时刻是歌曲时间轴）共用同一条 DSP。
 *
 * 拆出来的目的：两边的窗口长度、带通、中值、切分阈值必须是同一套，否则离线画出来的
 * 横条和实时判「唱准」用的参考音会对不齐。
 *
 * 12kHz 中置单声道进（按 [HOP_SAMPLES] 切帧），[ReferenceNote] 出。
 * 状态只被调用方那一条线程持有，不加锁。
 */
internal class MelodyFrameAnalyzer {
    companion object {
        const val WINDOW = 2048         // 170ms @12kHz，半音分辨率约 6Hz
        const val HOP_SAMPLES = 240     // 20ms
        const val HOP_MS = 20L
        const val MIN_RMS = 0.0025f
        /** 混音里偶发漏检：短时沿用上一帧音高，避免把一句唱词切碎。 */
        const val MAX_HOLD_FRAMES = 6
        const val MIN_MIDI = 48f        // C3
        const val MAX_MIDI = 84f        // C6
        /** 带通：去直流/超低频与高频镲片，显著度计算本身再做谱白化。 */
        const val HP_HZ = 120f
        const val LP_HZ = 3_000f
        const val SPLIT_SEMITONES = 0.8f
        const val SPLIT_FRAMES = 4
        const val BRIDGE_MS = 180L
        const val MIN_NOTE_MS = 90L
        /** 一个音最长 1.5s 就收笔，持续垫底长音也切成可读的横条。 */
        const val MAX_NOTE_MS = 1_500L
    }

    private val history = FloatArray(WINDOW + HOP_SAMPLES)
    private val filtered = FloatArray(WINDOW + HOP_SAMPLES)
    private val hpA = 1f / (1f + (2f * Math.PI * HP_HZ / ReferencePitchTracker.TARGET_RATE).toFloat())
    private val lpA = (1f - Math.exp(-2.0 * Math.PI * LP_HZ / ReferencePitchTracker.TARGET_RATE)).toFloat()
    private var hpIn = 0f
    private var hpOut = 0f
    private var lpOut = 0f
    private var filled = 0
    private var lastMidi = Float.NaN
    private val median = FloatArray(3) { Float.NaN }
    private var medianHead = 0
    private var holdFrames = 0
    private val builder = NoteBuilder()
    private val salience = MelodySalience(WINDOW, ReferencePitchTracker.TARGET_RATE)

    /** 进行中那段（还没收笔）也暴露出来，否则音准线上永远缺最新一截横条。 */
    fun current(): ReferenceNote? = builder.current()

    /** 清空滤波/中值/切分状态：换歌或整轨重新分析时调用。 */
    fun reset() {
        filled = 0
        hpIn = 0f; hpOut = 0f; lpOut = 0f
        lastMidi = Float.NaN
        median.fill(Float.NaN)
        medianHead = 0
        holdFrames = 0
        builder.reset()
    }

    /**
     * 送入一段 12kHz 单声道；[chunkStartAtMs] 是这段**首采样**的时刻
     * （实时传墙上时钟，离线传歌曲毫秒）。返回这段时间里新收笔的音符。
     */
    fun push(mono: FloatArray, chunkStartAtMs: Long): List<ReferenceNote> {
        val closed = ArrayList<ReferenceNote>(2)
        var offset = 0
        while (offset < mono.size) {
            val take = minOf(HOP_SAMPLES, mono.size - offset)
            val atMs = chunkStartAtMs + offset * 1000L / ReferencePitchTracker.TARGET_RATE
            if (filled + take <= history.size) {
                System.arraycopy(mono, offset, history, filled, take)
                filled += take
            } else {
                val drop = filled + take - history.size
                System.arraycopy(history, drop, history, 0, filled - drop)
                System.arraycopy(mono, offset, history, filled - drop, take)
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
                    // 谐波显著度偶发锁到八度：挪回离上一帧最近的八度
                    midi -= 12f * (diff / 12f).roundToInt()
                } else if (abs(diff) > 3.5f) {
                    midi = lastMidi + diff.coerceIn(-3.5f, 3.5f)
                }
            }
            lastMidi = midi
            // 窗中心对应的时刻
            val frameAt = atMs - WINDOW * 500L / ReferencePitchTracker.TARGET_RATE
            builder.push(midi, frameAt)?.let { closed.add(it) }
        }
        return closed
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
