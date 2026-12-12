package com.flutetap.app.core

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 单声部音高跟踪：YIN 基频检测 -> 中值滤波 -> 同音分段 -> 量化到节拍网格。
 *
 * 说明：这是“听主旋律”的算法，不是万能和弦识别。
 * 人声、笛子、钢琴单音旋律效果最好；伴奏很重的流行歌会串音，建议改用 MIDI。
 */
object PitchTracker {

    data class Result(val notation: String, val noteCount: Int, val voicedFrames: Int)

    private const val FRAME = 1024
    private const val HOP = 256
    private const val MIN_HZ = 100.0
    private const val MAX_HZ = 1200.0
    private const val MIN_RUN_FRAMES = 4

    fun transcribe(
        samples: ShortArray,
        sampleRate: Int,
        rootPc: Int,
        stepMs: Int,
        useOctaveKey: Boolean
    ): Result {
        if (samples.size < FRAME * 2) return Result("", 0, 0)

        val frameCount = (samples.size - FRAME) / HOP
        val rms = DoubleArray(frameCount)
        for (f in 0 until frameCount) {
            val off = f * HOP
            var sum = 0.0
            for (i in 0 until FRAME) {
                val v = samples[off + i] / 32768.0
                sum += v * v
            }
            rms[f] = sqrt(sum / FRAME)
        }
        val peak = rms.maxOrNull() ?: 0.0
        if (peak <= 1e-5) return Result("", 0, 0)
        val gate = peak * 0.06

        val rawPitch = IntArray(frameCount)
        var voiced = 0
        val window = DoubleArray(FRAME)
        for (f in 0 until frameCount) {
            if (rms[f] < gate) continue
            val off = f * HOP
            for (i in 0 until FRAME) window[i] = samples[off + i] / 32768.0
            val hz = detectPitch(window, sampleRate)
            if (hz >= MIN_HZ && hz <= MAX_HZ) {
                rawPitch[f] = (69.0 + 12.0 * log2(hz / 440.0)).roundToInt()
                voiced++
            }
        }
        if (voiced < 3) return Result("", 0, voiced)

        // 中值滤波，去掉偶发的八度跳变和毛刺
        val smooth = IntArray(frameCount)
        for (f in 0 until frameCount) {
            val vals = ArrayList<Int>(3)
            for (k in -1..1) {
                val idx = f + k
                if (idx in 0 until frameCount) {
                    val v = rawPitch[idx]
                    if (v > 0) vals.add(v)
                }
            }
            smooth[f] = if (vals.isEmpty()) 0 else {
                vals.sort()
                vals[vals.size / 2]
            }
        }

        // 同音高连续帧合成一段
        val segs = ArrayList<IntArray>() // [startFrame, pitch, length]
        var curPitch = 0
        var runStart = 0
        var runLen = 0
        for (f in 0 until frameCount) {
            val p = smooth[f]
            if (p == curPitch) {
                if (p != 0) runLen++
            } else {
                if (curPitch != 0 && runLen >= MIN_RUN_FRAMES) {
                    segs.add(intArrayOf(runStart, curPitch, runLen))
                }
                curPitch = p
                runStart = f
                runLen = if (p != 0) 1 else 0
            }
        }
        if (curPitch != 0 && runLen >= MIN_RUN_FRAMES) {
            segs.add(intArrayOf(runStart, curPitch, runLen))
        }
        if (segs.isEmpty()) return Result("", 0, voiced)

        val pitches = segs.map { it[1] }.sorted()
        val ref = pitches[pitches.size / 2]

        val events = ArrayList<TapEvent>(segs.size)
        var lastStep = -1
        for (s in segs) {
            val ms = s[0] * HOP * 1000.0 / sampleRate
            var step = (ms / stepMs).toInt()
            if (step <= lastStep) step = lastStep + 1
            lastStep = step
            val key = Scale.keyOf(s[1], rootPc, useOctaveKey, ref)
            events.add(TapEvent(intArrayOf(key), step))
        }

        return Result(NotationParser.render(events), events.size, voiced)
    }

    /** YIN 基频检测，返回 0 表示这一帧没有可靠音高。 */
    private fun detectPitch(x: DoubleArray, sampleRate: Int): Double {
        val n = x.size
        val minLag = (sampleRate / MAX_HZ).toInt().coerceAtLeast(8)
        val maxLag = (sampleRate / MIN_HZ).toInt().coerceAtMost(n / 2)
        if (maxLag <= minLag + 2) return 0.0

        val diff = DoubleArray(maxLag + 1)
        for (lag in minLag..maxLag) {
            var sum = 0.0
            var i = 0
            val limit = n - lag
            while (i < limit) {
                val d = x[i] - x[i + lag]
                sum += d * d
                i += 2
            }
            diff[lag] = sum
        }

        val cmnd = DoubleArray(maxLag + 1)
        cmnd[0] = 1.0
        var running = 0.0
        for (lag in 1..maxLag) {
            running += diff[lag]
            cmnd[lag] = if (running <= 1e-12) 1.0 else diff[lag] * lag / running
        }

        var best = -1
        for (lag in minLag..maxLag) {
            if (cmnd[lag] < 0.15) {
                best = lag
                break
            }
        }
        if (best < 0) {
            var minV = 1.0
            var lagMin = -1
            for (lag in minLag..maxLag) {
                if (cmnd[lag] < minV) {
                    minV = cmnd[lag]
                    lagMin = lag
                }
            }
            if (lagMin < 0 || minV > 0.45) return 0.0
            best = lagMin
        }

        var refined = best.toDouble()
        if (best > minLag && best < maxLag) {
            val a = cmnd[best - 1]
            val b = cmnd[best]
            val c = cmnd[best + 1]
            val denom = a - 2 * b + c
            if (abs(denom) > 1e-9) refined = best + 0.5 * (a - c) / denom
        }
        if (refined <= 0.0) return 0.0
        return sampleRate / refined
    }
}
