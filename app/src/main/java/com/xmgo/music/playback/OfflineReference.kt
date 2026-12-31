package com.xmgo.music.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.MediaStore
import com.xmgo.music.data.cache.CachedMusicStore
import com.xmgo.music.plugin.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.min

/**
 * 离线整轨参考音分析：对整首歌（本地缓存文件 / 本地音乐 / 按需下载）用 MediaCodec 解码成 PCM，
 * 降采样到 12kHz 中置单声道后跑 [MelodyFrameAnalyzer]（与实时旁路同一套 DSP），
 * 得到**整首歌时间轴**的 [ReferenceNote]（含尚未唱到的未来音符），按 mediaId 缓存到磁盘。
 *
 * 实时旁路（[ReferencePitchTracker]）只能看到已经播过的混音，音准线右侧永远是空的；
 * 离线结果就绪后整条音准线都换成它，播放头右侧就有真·未来音符。分析是 fire-and-forget：
 * 进入 K 歌页触发一次，未完成前音准线继续用实时旁路兜底。
 *
 * 取文件优先级：缓存整首（[CachedMusicStore.fileFor]）→ [CachedMusicStore.cache] 下载整首
 * （与点「缓存该音乐」同一路径，命中后下次进 K 歌页免下载）→ 本地音乐（MediaStore content Uri）。
 * 云端曲目无法落文件，返回 null，永远走实时旁路。
 */
class OfflineReference(
    context: Context,
    private val cachedMusicStore: CachedMusicStore
) {
    private val appContext = context.applicationContext

    /** mediaId → 歌曲时间轴的参考音（整首，含未来）。 */
    private val _state = MutableStateFlow<Map<String, List<ReferenceNote>>>(emptyMap())
    val state: StateFlow<Map<String, List<ReferenceNote>>> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    private val json = Json { ignoreUnknownKeys = true }

    /** 触发（或跳过）[mediaId] 的离线分析：已有结果 / 正在分析时幂等返回。 */
    fun ensure(mediaId: String, song: Song?) {
        if (mediaId.isEmpty() || _state.value.containsKey(mediaId)) return
        if (!inFlight.add(mediaId)) return
        scope.launch {
            try {
                val cached = loadCache(mediaId)
                val notes = cached ?: analyze(mediaId, song) ?: return@launch
                if (notes.isEmpty()) return@launch
                if (cached == null) saveCache(mediaId, notes)
                _state.value = _state.value + (mediaId to notes)
            } finally {
                inFlight.remove(mediaId)
            }
        }
    }

    // ---------------------------------------------------------------- 取文件

    private suspend fun analyze(mediaId: String, song: Song?): List<ReferenceNote>? {
        val uri: Uri?
        val path: String?
        when {
            mediaId.startsWith("local:") -> {
                val id = mediaId.removePrefix("local:").toLongOrNull() ?: return null
                uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString())
                path = null
            }
            CloudStream.isCloudMediaId(mediaId) -> return null // 云端无本地文件，走实时旁路
            else -> {
                val file = resolvePluginFile(mediaId, song) ?: return null
                uri = null
                path = file.absolutePath
            }
        }
        return runCatching { decodeAndExtract { ex ->
            if (uri != null) ex.setDataSource(appContext, uri, null) else ex.setDataSource(path!!)
        } }
            .getOrElse {
                // 取消（退出 K 歌页）原样向上传播，别吞成「分析失败」
                if (it is kotlinx.coroutines.CancellationException) throw it
                android.util.Log.w("OfflineReference", "离线参考音分析失败: $mediaId", it)
                null
            }
    }

    /** 缓存整首优先；没有就走 [CachedMusicStore.cache] 下载整首（与手动缓存同一路径）。 */
    private suspend fun resolvePluginFile(mediaId: String, song: Song?): File? {
        cachedMusicStore.fileFor(mediaId)?.let { return it }
        if (song == null || song.sourceId == "local") return null
        runCatching { cachedMusicStore.cache(song) }
        return cachedMusicStore.fileFor(mediaId)
    }

    // ---------------------------------------------------------------- 解码 + 分析

    private suspend fun decodeAndExtract(
        open: (MediaExtractor) -> Unit
    ): List<ReferenceNote>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            open(extractor)
            val track = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val mime = extractor.getTrackFormat(track).getString(MediaFormat.KEY_MIME) ?: return null

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(extractor.getTrackFormat(track), null, null, 0)
            decoder.start()

            val analyzer = MelodyFrameAnalyzer()
            val closed = ArrayList<ReferenceNote>()
            val resampler = StreamResampler()
            var srcRate = 0
            var channels = 0
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var emitted = 0L          // 已送入分析器的 12kHz 采样数（歌曲时间轴基准）
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = decoder.getInputBuffer(inIdx)!!
                        val size = extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                when (val outIdx = decoder.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = decoder.outputFormat
                        srcRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        encoding = if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else AudioFormat.ENCODING_PCM_16BIT
                        resampler.configure(srcRate)
                    }
                    else -> if (outIdx >= 0) {
                        val buf = decoder.getOutputBuffer(outIdx)!!
                        if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                            srcRate > 0 && channels > 0
                        ) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val mono = toMono(buf, channels, encoding)
                            val out = resampler.process(mono)
                            if (out.isNotEmpty()) {
                                val startMs = emitted * 1000L / ReferencePitchTracker.TARGET_RATE
                                analyzer.push(out, startMs).let { closed.addAll(it) }
                                emitted += out.size
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            // 补一段静音让最后一个音符收笔（停顿超过 BRIDGE_MS 才断开），再把仍进行中的段落收尾
            val tailStart = emitted * 1000L / ReferencePitchTracker.TARGET_RATE
            analyzer.push(FloatArray(ReferencePitchTracker.TARGET_RATE / 2), tailStart)
                .let { closed.addAll(it) }
            analyzer.current()?.let { closed.add(it) }
            if (closed.isEmpty()) return null
            closed
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    /** 输出缓冲 → 12kHz 前的单声道 float（[-1,1]）。不认识的位深直接抛，外层兜底回实时旁路。 */
    private fun toMono(buf: ByteBuffer, channels: Int, encoding: Int): FloatArray {
        val order = ByteOrder.nativeOrder()
        return when (encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> {
                buf.order(order)
                val shorts = buf.asShortBuffer()
                val frames = shorts.remaining() / channels
                val out = FloatArray(frames)
                for (f in 0 until frames) {
                    var sum = 0f
                    for (c in 0 until channels) sum += shorts.get(f * channels + c) / 32768f
                    out[f] = sum / channels
                }
                out
            }
            AudioFormat.ENCODING_PCM_FLOAT -> {
                buf.order(order)
                val floats = buf.asFloatBuffer()
                val frames = floats.remaining() / channels
                val out = FloatArray(frames)
                for (f in 0 until frames) {
                    var sum = 0f
                    for (c in 0 until channels) sum += floats.get(f * channels + c)
                    out[f] = sum / channels
                }
                out
            }
            else -> throw IllegalStateException("不支持的 PCM 位深: $encoding")
        }
    }

    // ---------------------------------------------------------------- 磁盘缓存

    private fun cacheFile(mediaId: String): File {
        val dir = File(appContext.filesDir, "ref_notes")
        if (!dir.isDirectory) dir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-1")
            .digest(mediaId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$digest.json")
    }

    @Serializable
    private data class CachedNote(val s: Long, val e: Long, val m: Int, val p: Float)

    private fun loadCache(mediaId: String): List<ReferenceNote>? {
        val file = cacheFile(mediaId)
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString<List<CachedNote>>(file.readText(Charsets.UTF_8))
                .map { ReferenceNote(it.s, it.e, it.m, it.p) }
        }.onFailure {
            file.delete()
        }.getOrNull()
    }

    private fun saveCache(mediaId: String, notes: List<ReferenceNote>) {
        runCatching {
            val payload = notes.map { CachedNote(it.startAtMs, it.endAtMs, it.midi, it.pitch) }
            cacheFile(mediaId).writeText(json.encodeToString(payload), Charsets.UTF_8)
        }
    }
}

/**
 * 流式线性插值重采样：按绝对采样位置推进，缓冲区之间无缝（每块只需前一块的边界样本，
 * 由「输出位置永远不越过已消费位置」保证，无需跨块状态）。
 */
private class StreamResampler(private val dstRate: Int = ReferencePitchTracker.TARGET_RATE) {
    private var srcRate = 0
    private var ratio = 1.0
    private var nextPos = 0.0
    private var consumed = 0L

    fun configure(rate: Int) {
        if (rate > 0 && rate != srcRate) {
            srcRate = rate
            ratio = rate.toDouble() / dstRate
            nextPos = consumed.toDouble()
        }
    }

    fun process(input: FloatArray): FloatArray {
        if (srcRate == 0 || input.isEmpty()) return FloatArray(0)
        val out = ArrayList<Float>(input.size * dstRate / srcRate + 2)
        val last = input.lastIndex
        while (nextPos < consumed + input.size) {
            val i = nextPos - consumed
            val i0 = i.toInt()
            val frac = (i - i0).toFloat()
            val v0 = input[i0]
            val v1 = input[min(i0 + 1, last)]
            out.add(v0 + (v1 - v0) * frac)
            nextPos += ratio
        }
        consumed += input.size
        return out.toFloatArray()
    }
}
