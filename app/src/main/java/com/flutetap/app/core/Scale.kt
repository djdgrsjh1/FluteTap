package com.flutetap.app.core

import kotlin.math.abs

/**
 * 音高到“竖笛七个音”的映射。
 * 乐器只有 do re mi fa so la ti（第 8 键为高音 do），
 * 所以任何旋律都要折叠到这条大调音阶上。
 */
object Scale {

    private val MAJOR = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    private val NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** 返回 1..7，对应唱名 do..ti。 */
    fun degreeOfPitch(pitch: Int, rootPc: Int): Int {
        val pc = ((pitch - rootPc) % 12 + 12) % 12
        var best = 0
        var bestDist = 99
        for (i in MAJOR.indices) {
            var d = abs(pc - MAJOR[i])
            if (d > 6) d = 12 - d
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best + 1
    }

    /**
     * @param refPitch 整首曲子的中位音高，用来判断“这个 do 是不是高八度”。
     * @return 1..8
     */
    fun keyOf(pitch: Int, rootPc: Int, useOctaveKey: Boolean, refPitch: Int): Int {
        val degree = degreeOfPitch(pitch, rootPc)
        if (useOctaveKey && degree == 1 && pitch - refPitch >= 11) return 8
        return degree
    }

    fun hzToPitch(hz: Double): Double = 69.0 + 12.0 * (Math.log(hz / 440.0) / Math.log(2.0))

    fun noteName(pc: Int): String = NAMES[((pc % 12) + 12) % 12]
}
