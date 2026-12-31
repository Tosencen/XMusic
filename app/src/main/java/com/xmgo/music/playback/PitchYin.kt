package com.xmgo.music.playback

import kotlin.math.abs

/**
 * YIN 基频估计（de Cheveigné & Kawahara 2002；参数参考 TarsosDSP / AllKaraoke，实现自行编写）。
 *
 * 累积均值归一化差函数（CMNDF）中第一个低于 [threshold] 的谷即为基频周期，
 * 在原始差函数上做抛物线插值细化。话筒打分与播放音频参考音高共用这一份，
 * 保证「唱准」与「参考音」在同一套音高尺度上比较。
 */
object PitchYin {
    private const val MIN_HZ = 80f
    private const val MAX_HZ = 1000f
    private const val DEFAULT_THRESHOLD = 0.18f

    /** 返回 Hz；未检出明显周期或音量过小时返回 null。 */
    fun detect(
        samples: FloatArray,
        sampleRate: Int = 16_000,
        threshold: Float = DEFAULT_THRESHOLD,
        offset: Int = 0,
        minHz: Float = MIN_HZ,
        maxHz: Float = MAX_HZ
    ): Float? {
        val n = samples.size - offset
        if (n <= 0) return null
        val minTau = (sampleRate / maxHz).toInt().coerceAtLeast(2)
        val maxTau = (sampleRate / minHz).toInt().coerceAtMost(n / 2 - 1)
        if (maxTau <= minTau) return null
        val diff = FloatArray(maxTau + 1)
        for (tau in 1..maxTau) {
            var sum = 0f
            val limit = n - tau
            var j = 0
            while (j < limit) {
                val d = samples[offset + j] - samples[offset + j + tau]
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
            if (cmndf < threshold) {
                var best = tau
                while (best + 1 <= maxTau && diff[best + 1] < diff[best]) best++
                if (best > minTau && best < maxTau) {
                    val y0 = diff[best - 1]
                    val y1 = diff[best]
                    val y2 = diff[best + 1]
                    val denom = y0 - 2f * y1 + y2
                    val shift = if (abs(denom) > 1e-9f) ((y0 - y2) / (2f * denom)).coerceIn(-0.5f, 0.5f) else 0f
                    val refined = best + shift
                    return if (refined > 0f) sampleRate / refined else best.toFloat()
                }
                return sampleRate / best.toFloat()
            }
        }
        return null
    }

    fun hzToMidi(hz: Float): Float = 69f + 12f * kotlin.math.log2(hz / 440f)
}
