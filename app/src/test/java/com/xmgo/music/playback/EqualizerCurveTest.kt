package com.xmgo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** 均衡器预设曲线 → 设备实际频段的映射（纯函数）。 */
class EqualizerCurveTest {

    @Test
    fun curveFor_mapsPresetOntoDeviceBands() {
        // 模拟器实际频段中心频率
        val bands = listOf(75, 290, 1130, 4400, 13500)
        val rock = EqPresets.curveFor(EqPresets.rock, bands)
        assertEquals(listOf(5f, 2f, -1f, 3f, 4f), rock)

        val vocal = EqPresets.curveFor(EqPresets.vocal, bands)
        assertEquals(listOf(-2f, -1f, 3f, 2f, 0f), vocal)

        assertEquals(listOf(0f, 0f, 0f, 0f, 0f), EqPresets.curveFor(EqPresets.flat, bands))
    }

    @Test
    fun curveFor_handlesBandCountMismatch() {
        // 频段数比曲线点数少/多都不崩，按就近匹配
        assertEquals(listOf(5f, 3f), EqPresets.curveFor(EqPresets.rock, listOf(75, 3600)))
        assertEquals(
            listOf(5f, 2f, -1f, 3f, 4f, 4f),
            EqPresets.curveFor(EqPresets.rock, listOf(75, 290, 1130, 4400, 13500, 16000))
        )
    }
}
