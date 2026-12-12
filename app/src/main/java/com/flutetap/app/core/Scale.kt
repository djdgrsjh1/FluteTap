package com.flutetap.app.core

import kotlin.math.abs

/**
 * 音高到“七键竖笛”的映射。
 *
 * 琴键是固定的大调七音（do re mi fa so la ti），所以任何旋律都要先判断
 * 这首歌最接近哪个大调，再折叠到 1..7 —— 相当于自动帮你选了一个转调。
 */
object Scale {

    private val MAJOR = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    private val NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Krumhansl-Kessler 大调音级轮廓，用来判断调性。 */
    private val MAJOR_PROFILE = doubleArrayOf(
        6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88
    )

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
     * 用 12 个音级的总权重（一般按持续时间累计）猜主音。
     * @param hist 长度 12，hist[0] 是 C 的权重
     */
    fun detectRoot(hist: DoubleArray): Int {
        if (hist.size < 12) return 0
        var sum = 0.0
        for (v in hist) sum += v
        if (sum <= 0.0) return 0
        var best = 0
        var bestScore = -1.0
        for (r in 0 until 12) {
            var s = 0.0
            for (i in 0 until 12) {
                s += hist[(r + i) % 12] * MAJOR_PROFILE[i]
            }
            if (s > bestScore) {
                bestScore = s
                best = r
            }
        }
        return best
    }

    fun noteName(pc: Int): String = NAMES[((pc % 12) + 12) % 12]
}
