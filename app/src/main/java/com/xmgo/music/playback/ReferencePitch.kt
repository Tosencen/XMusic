package com.xmgo.music.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 一段参考音。音高是歌曲**原调**（升降调由界面按当前 keyShift 平移）。
 * 起止时刻有两种时间轴：实时旁路（[ReferencePitchTracker]）是 [SystemClock.elapsedRealtime]
 * 毫秒，界面换算到歌曲时间轴；离线整轨分析（[OfflineReference]）直接是歌曲毫秒。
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
 *
 * 逐帧 DSP 与离线整轨分析共用 [MelodyFrameAnalyzer]；离线结果（含未来音符）见 [OfflineReference]。
 */
object ReferencePitchTracker {
    const val TARGET_RATE = 12_000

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

    // 以下仅由分析线程持有：整套 DSP（滤波/中值/切分）在 [MelodyFrameAnalyzer] 里，
    // 跨「队列取空→线程退出→下一块重启」保留，避免把正在唱的音符切碎
    private var analyzer = MelodyFrameAnalyzer()
    private var lastPublishMs = 0L
    private val notes = ArrayList<ReferenceNote>()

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
        analyzer.reset()
        notes.clear()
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
            val closed = analyzer.push(chunk.samples, chunk.atMs)
            var dirty = false
            for (note in closed) {
                notes.add(note)
                dirty = true
            }
            val wall = SystemClock.elapsedRealtime()
            while (notes.isNotEmpty() && (notes[0].endAtMs < wall - KEEP_MS || notes.size > MAX_NOTES)) {
                notes.removeAt(0)
                dirty = true
            }
            // 进行中的横条每 200ms 发布一次，让音准线跟着长
            if (!dirty && wall - lastPublishMs >= 200L && analyzer.current() != null) {
                dirty = true
            }
            if (dirty) {
                lastPublishMs = wall
                synchronized(lock) {
                    if (gen == generation) {
                        val all = analyzer.current()?.let { notes + it } ?: notes.toList()
                        _state.value = ReferencePitchState(notes = all)
                    }
                }
            }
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
