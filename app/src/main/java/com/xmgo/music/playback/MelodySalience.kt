package com.xmgo.music.playback

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 复调混音里的主旋律音高估计（谐波显著度 + 连续性偏好）。
 *
 * 与 [PitchYin] 直接找波形周期不同：先把中置声道做 FFT 并做局部谱白化，
 * 再对 48..84 每个半音累加 1..4 次谐波的显著度（基频权重最高，基频远弱于二次谐波时降权防八度误判），
 * 最后给接近上一帧音高的候选加连续性奖励。适合从有人声/主奏的流行混音里提参考旋律。
 *
 * 只供参考音横条使用；话筒打分仍用 [PitchYin]，两者音高尺度一致（MIDI）。
 */
internal class MelodySalience(
    private val fftSize: Int = 2048,
    private val sampleRate: Int = ReferencePitchTracker.TARGET_RATE
) {
    private val bins = fftSize / 2 + 1
    private val re = FloatArray(fftSize)
    private val im = FloatArray(fftSize)
    private val mag = FloatArray(bins)
    private val white = FloatArray(bins)
    private val prefix = FloatArray(bins + 1)
    private val window = FloatArray(fftSize)
    private val bitRev = IntArray(fftSize)
    private val cosT = FloatArray(fftSize / 2)
    private val sinT = FloatArray(fftSize / 2)
    /** 低于 G3 基本是贝斯/底鼓，不参与主旋律候选。 */
    private val minMidi = 55
    private val maxMidi = 84
    private val harmonicWeight = floatArrayOf(1.0f, 0.65f, 0.35f, 0.18f)

    init {
        for (i in 0 until fftSize) {
            window[i] = (0.5f - 0.5f * cos(2.0 * Math.PI * i / (fftSize - 1))).toFloat()
        }
        val bits = Integer.numberOfTrailingZeros(fftSize)
        for (i in 0 until fftSize) bitRev[i] = Integer.reverse(i) ushr (32 - bits)
        for (i in 0 until fftSize / 2) {
            val angle = -2.0 * Math.PI * i / fftSize
            cosT[i] = cos(angle).toFloat()
            sinT[i] = sin(angle).toFloat()
        }
    }

    /** 返回 Pair(连续 MIDI 音高, 置信度 0..1)；没有清晰主旋律时返回 null。 */
    fun detect(samples: FloatArray, offset: Int, prevMidi: Float): Pair<Float, Float>? {
        if (offset < 0 || offset + fftSize > samples.size) return null
        for (i in 0 until fftSize) {
            re[i] = samples[offset + i] * window[i]
            im[i] = 0f
        }
        fft()
        prefix[0] = 0f
        for (k in 0 until bins) {
            mag[k] = sqrt(re[k] * re[k] + im[k] * im[k])
            prefix[k + 1] = prefix[k] + mag[k]
        }
        // 局部谱白化：压掉宽带伴奏底噪，突出谐波峰
        val radius = 8
        for (k in 0 until bins) {
            val a = max(0, k - radius)
            val b = min(bins, k + radius + 1)
            val avg = (prefix[b] - prefix[a]) / (b - a)
            white[k] = ln(1f + max(0f, mag[k] - 0.72f * avg))
        }

        var bestMidi = -1
        var bestScore = 0f
        var sumScore = 0f
        var bestBin = 0
        for (m in minMidi..maxMidi) {
            val f0 = 440.0 * Math.pow(2.0, (m - 69) / 12.0)
            val bin = (f0 * fftSize / sampleRate).toFloat()
            var score = 0f
            for (h in harmonicWeight.indices) {
                val center = (bin * (h + 1)).roundToInt()
                if (center >= bins) break
                var peak = 0f
                for (k in max(0, center - 1)..min(bins - 1, center + 1)) {
                    if (white[k] > peak) peak = white[k]
                }
                score += peak * harmonicWeight[h]
            }
            // 基频明显弱于二次谐波时多半是八度往上误判，降权
            val b1 = bin.roundToInt()
            val b2 = (bin * 2f).roundToInt()
            if (b1 in 0 until bins && b2 in 0 until bins && mag[b2] > mag[b1] * 1.6f) {
                score *= 0.55f
            }
            // 混音能量随频率下降，给高音一点补偿，避免永远锁在最低候选上
            score *= min(1.8f, max(0.6f, sqrt((f0 / 220.0).toFloat())))
            if (!prevMidi.isNaN()) {
                score *= (1f + 0.30f * exp(-abs(m - prevMidi) / 2.0)).toFloat()
            }
            sumScore += score
            if (score > bestScore) {
                bestScore = score
                bestMidi = m
                bestBin = b1
            }
        }
        if (bestMidi < 0) return null
        val mean = sumScore / (maxMidi - minMidi + 1)
        val confidence = if (mean > 0f) (bestScore / mean - 1f).coerceIn(0f, 1f) else 0f
        if (confidence < 0.12f) return null
        // 在基频峰附近做抛物线插值，保留音分偏差
        var fine = bestMidi.toFloat()
        if (bestBin in 1 until bins - 1) {
            val y0 = white[bestBin - 1]
            val y1 = white[bestBin]
            val y2 = white[bestBin + 1]
            val denom = y0 - 2f * y1 + y2
            if (denom < -1e-9f) {
                val shift = ((y0 - y2) / (2f * denom)).coerceIn(-0.5f, 0.5f)
                val hz = (bestBin + shift) * sampleRate / fftSize
                val midi = PitchYin.hzToMidi(hz.toFloat())
                if (abs(midi - bestMidi) <= 1f) fine = midi
            }
        }
        return fine to confidence
    }

    private fun fft() {
        for (i in 0 until fftSize) {
            val j = bitRev[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= fftSize) {
            val half = len / 2
            val step = fftSize / len
            var start = 0
            while (start < fftSize) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosT[k]
                    val wi = sinT[k]
                    val l = j + half
                    val tr = re[l] * wr - im[l] * wi
                    val ti = re[l] * wi + im[l] * wr
                    re[l] = re[j] - tr
                    im[l] = im[j] - ti
                    re[j] += tr
                    im[j] += ti
                    k += step
                }
                start += len
            }
            len *= 2
        }
    }
}
