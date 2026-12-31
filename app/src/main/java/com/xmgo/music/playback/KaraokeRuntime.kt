package com.xmgo.music.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 伴唱（去人声）运行时：音频线程每处理一块读一次 [vocalPercent]（volatile，不加锁）。
 *
 * 人声比例语义与 myMusic 一致：100 = 原唱，30 = 导唱，0 = 伴奏。
 * 没有真伴奏轨时用实时消人声：把左右声道的「中置」估计（(L+R)/2）按比例从两侧减掉，
 * 对立体声人声歌曲有效；单声道音频不做处理。
 */
object KaraokeRuntime {
    /** 升降调范围（半音）。 */
    const val KEY_RANGE = 6

    /** 人声比例：100 原唱 / 30 导唱 / 0 伴奏。 */
    @Volatile
    var vocalPercent: Int = 100

    /** 消人声强度：0 = 原样输出，1 = 最大程度去中置人声。 */
    val reduction: Float
        get() = 1f - vocalPercent.coerceIn(0, 100) / 100f

    @UnstableApi
    val processor: AudioProcessor = VocalReductionProcessor { reduction }

    /** 半音 → 播放器 pitch 倍率（速度不变）。 */
    fun pitchForSemitones(semitones: Int): Float =
        2.0.pow(semitones.coerceIn(-KEY_RANGE, KEY_RANGE) / 12.0).toFloat()
}

/**
 * 实时消人声音频处理器：挂在 ExoPlayer 的音频处理器链最前面。
 * 只做 PCM 16-bit / float 的立体声（多声道只处理前两声道），其他编码直接透传。
 */
@UnstableApi
class VocalReductionProcessor(
    private val reduction: () -> Float
) : BaseAudioProcessor() {

    private var channelCount = 2
    private var encoding = C.ENCODING_PCM_16BIT
    private var sampleRate = 48_000

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        channelCount = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        sampleRate = inputAudioFormat.sampleRate
        return inputAudioFormat
    }

    // isActive() 继承 BaseAudioProcessor：configure 后即为 true，整条播放链常驻（含原唱模式下的参考音采样）

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        // 先旁路采中置单声道作参考音（无论是否消人声都要采：原唱模式下也需要参考音横条）
        tapReference(inputBuffer.duplicate(), size)
        val out = replaceOutputBuffer(size)
        val k = reduction().coerceIn(0f, 1f)
        if (channelCount < 2 || k <= 0f) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val ch = channelCount
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        out.order(ByteOrder.LITTLE_ENDIAN)
        if (encoding == C.ENCODING_PCM_FLOAT) {
            val frameBytes = 4 * ch
            val frames = size / frameBytes
            for (i in 0 until frames) {
                val l = inputBuffer.float
                val r = inputBuffer.float
                val center = (l + r) * 0.5f
                val nl = (l - k * center).coerceIn(-1f, 1f)
                val nr = (r - k * center).coerceIn(-1f, 1f)
                out.putFloat(nl)
                out.putFloat(nr)
                for (c in 2 until ch) out.putFloat(inputBuffer.float)
            }
            if (inputBuffer.hasRemaining()) out.put(inputBuffer)
        } else {
            val frameBytes = 2 * ch
            val frames = size / frameBytes
            for (i in 0 until frames) {
                val l = inputBuffer.short.toInt()
                val r = inputBuffer.short.toInt()
                val center = (l + r) / 2
                val nl = (l - k * center).roundToInt().coerceIn(-32768, 32767)
                val nr = (r - k * center).roundToInt().coerceIn(-32768, 32767)
                out.putShort(nl.toShort())
                out.putShort(nr.toShort())
                for (c in 2 until ch) out.putShort(inputBuffer.short)
            }
            if (inputBuffer.hasRemaining()) out.put(inputBuffer)
        }
        out.flip()
    }

    /**
     * 旁路采样播放 PCM 的中置声道 (L+R)/2 并降采样到 12kHz。
     * 主唱通常混在中间，比直接对整段立体声做 YIN 更容易锁住旋律而不是伴奏。
     * 用 duplicate 读取，不影响正常输出；分析本身在 [ReferencePitchTracker] 的后台线程。
     */
    private fun tapReference(view: ByteBuffer, size: Int) {
        if (!ReferencePitchTracker.enabled) return
        val ch = channelCount
        val isFloat = encoding == C.ENCODING_PCM_FLOAT
        val frameBytes = (if (isFloat) 4 else 2) * ch
        val frames = size / frameBytes
        val step = (sampleRate + ReferencePitchTracker.TARGET_RATE / 2) /
            ReferencePitchTracker.TARGET_RATE
        if (frames < step) return
        val mono = FloatArray(frames / step)
        view.order(ByteOrder.LITTLE_ENDIAN)
        var o = 0
        var i = 0
        while (i + step <= frames) {
            var acc = 0f
            repeat(step) {
                val center = if (isFloat) {
                    val l = view.float
                    val r = if (ch >= 2) view.float else l
                    (l + r) * 0.5f
                } else {
                    val l = view.short.toInt()
                    val r = if (ch >= 2) view.short.toInt() else l
                    (l + r) * 0.5f / 32768f
                }
                acc += center
                for (c in 2 until ch) {
                    if (isFloat) view.float else view.short
                }
            }
            mono[o++] = acc / step
            i += step
        }
        if (o > 0) ReferencePitchTracker.feed(mono.copyOf(o), SystemClock.elapsedRealtime())
    }
}
