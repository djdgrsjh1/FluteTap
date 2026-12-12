package com.flutetap.app.core

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 音频转谱（v2）。
 *
 * 相比第一版的改进：
 *  1. 先做高通/低通滤波，压掉低频轰鸣和高频嘶声，YIN 更稳；
 *  2. 用高频能量的正向跳变做起音检测 —— 每按一次键都能切出一个新音，
 *     所以《小星星》这种“同一个音连着按”的旋律不会被并成一个长音；
 *  3. 先统计 12 个音级的时长权重猜调性（Krumhansl 轮廓），再折叠到 1..7，
 *     相当于自动选一个最贴近的调来转调，跑调半音也能落到正确的键上；
 *  4. 从起音间隔里估出节拍网格，按网格量化，节奏不再被固定的“每格间隔”拉歪。
 */
object PitchTracker {

    data class Result(
        val notation: String,
        val noteCount: Int,
        val voicedFrames: Int,
        val gridMs: Int,
        val rootName: String
    )

    private const val FRAME = 512
    private const val HOP = 128
    private const val MIN_HZ = 110.0
    private const val MAX_HZ = 1200.0
    private const val MAX_SECONDS = 100
    private const val MIN_RUN_FRAMES = 3

    fun transcribe(samples: ShortArray, sampleRate: Int): Result {
        if (samples.isEmpty() || sampleRate <= 0) return Result("", 0, 0, 0, "")

        // 1. 降到 11k 左右，速度翻倍，精度够用
        val factor = if (sampleRate >= 20000) 2 else 1
        val sr = sampleRate / factor
        val maxLen = minOf(samples.size / factor, sr * MAX_SECONDS)
        if (maxLen < FRAME * 4) return Result("", 0, 0, 0, "")

        val x = DoubleArray(maxLen)
        if (factor == 2) {
            for (i in 0 until maxLen) {
                val a = samples[i * 2].toInt()
                val b = if (i * 2 + 1 < samples.size) samples[i * 2 + 1].toInt() else a
                x[i] = (a + b) / 65536.0
            }
        } else {
            for (i in 0 until maxLen) x[i] = samples[i] / 32768.0
        }

        highPass(x, sr, 90.0)
        lowPass(x, sr, 1600.0)

        val frameCount = (maxLen - FRAME) / HOP
        if (frameCount < 8) return Result("", 0, 0, 0, "")

        val rms = DoubleArray(frameCount)
        val hf = DoubleArray(frameCount)

        for (f in 0 until frameCount) {
            val off = f * HOP
            var sum = 0.0
            var diffSum = 0.0
            var prev = if (off > 0) x[off - 1] else 0.0
            for (i in 0 until FRAME) {
                val v = x[off + i]
                sum += v * v
                val d = v - prev
                diffSum += d * d
                prev = v
            }
            rms[f] = sqrt(sum / FRAME)
            hf[f] = sqrt(diffSum / FRAME)
        }

        val peak = rms.maxOrNull() ?: 0.0
        if (peak <= 1e-6) return Result("", 0, 0, 0, "")
        val gate = peak * 0.05

        // 2. 逐帧基频
        val pitchHz = DoubleArray(frameCount)
        var voiced = 0
        val window = DoubleArray(FRAME)
        for (f in 0 until frameCount) {
            if (rms[f] < gate) continue
            val off = f * HOP
            for (i in 0 until FRAME) window[i] = x[off + i]
            val hz = detectPitch(window, sr)
            if (hz >= MIN_HZ && hz <= MAX_HZ) {
                pitchHz[f] = hz
                voiced++
            }
        }
        if (voiced < 5) return Result("", 0, 0, 0, "")

        // 3. 转半音 + 中值滤波
        val rawMidi = DoubleArray(frameCount)
        for (f in 0 until frameCount) {
            if (pitchHz[f] > 0) rawMidi[f] = 69.0 + 12.0 * log2(pitchHz[f] / 440.0)
        }
        val smooth = DoubleArray(frameCount)
        for (f in 0 until frameCount) {
            val vals = ArrayList<Double>(5)
            for (k in -2..2) {
                val idx = f + k
                if (idx in 0 until frameCount && rawMidi[idx] > 0) vals.add(rawMidi[idx])
            }
            smooth[f] = if (vals.isEmpty()) 0.0 else {
                vals.sort()
                vals[vals.size / 2]
            }
        }

        // 4. 起音点：高频能量的正向跳变，配合局部自适应阈值
        val flux = DoubleArray(frameCount)
        for (f in 1 until frameCount) {
            val d = hf[f] - hf[f - 1]
            if (d > 0) flux[f] = d
        }
        val onset = BooleanArray(frameCount)
        val win = 8
        for (f in 1 until frameCount - 1) {
            if (flux[f] <= 0.0) continue
            var localSum = 0.0
            var count = 0
            for (k in -win..win) {
                val idx = f + k
                if (idx in 0 until frameCount) {
                    localSum += flux[idx]
                    count++
                }
            }
            val localMean = if (count > 0) localSum / count else 0.0
            if (flux[f] > localMean * 1.7 && rms[f] > gate) onset[f] = true
        }
        val minGap = (0.06 * sr / HOP).toInt().coerceAtLeast(2)
        var lastOnset = -10000
        for (f in 0 until frameCount) {
            if (!onset[f]) continue
            if (f - lastOnset < minGap) onset[f] = false else lastOnset = f
        }

        // 5. 同音高连续帧合成一段
        val runs = ArrayList<IntArray>() // [startFrame, midi, endFrame)
        var runStart = -1
        var curMidi = -1
        for (f in 0 until frameCount) {
            val m = if (smooth[f] > 0) smooth[f].roundToInt() else -1
            if (m != curMidi) {
                if (curMidi > 0 && runStart >= 0 && f - runStart >= MIN_RUN_FRAMES) {
                    runs.add(intArrayOf(runStart, curMidi, f))
                }
                curMidi = m
                runStart = f
            }
        }
        if (curMidi > 0 && runStart >= 0 && frameCount - runStart >= MIN_RUN_FRAMES) {
            runs.add(intArrayOf(runStart, curMidi, frameCount))
        }
        if (runs.isEmpty()) return Result("", 0, 0, 0, "")

        // 6. 段内再按起音切开（同一个音连按也能切出来）
        val noteFrames = ArrayList<Int>()
        val noteMidi = ArrayList<Int>()
        for (i in runs.indices) {
            val rs = runs[i][0]
            val re = runs[i][2]
            val midiV = runs[i][1]
            var emitted = false
            var lastEmit = -10000
            for (f in rs until re) {
                if (!onset[f]) continue
                if (f - lastEmit < minGap) continue
                if (!emitted && f - rs > minGap) {
                    noteFrames.add(rs)
                    noteMidi.add(midiV)
                }
                noteFrames.add(f)
                noteMidi.add(midiV)
                lastEmit = f
                emitted = true
            }
            if (!emitted) {
                noteFrames.add(rs)
                noteMidi.add(midiV)
            }
        }
        if (noteFrames.isEmpty()) return Result("", 0, 0, 0, "")

        // 7. 猜调性（按持续时长加权）
        val hist = DoubleArray(12)
        for (i in runs.indices) {
            val dur = (runs[i][2] - runs[i][0]).toDouble()
            val pc = ((runs[i][1] % 12) + 12) % 12
            hist[pc] += dur
        }
        val rootPc = Scale.detectRoot(hist)

        // 8. 估节拍网格 + 量化
        val onsetsMs = DoubleArray(noteFrames.size) { noteFrames[it] * HOP * 1000.0 / sr }
        val grid = estimateGrid(onsetsMs)

        val events = ArrayList<TapEvent>(noteFrames.size)
        var lastStep = -1
        for (i in noteFrames.indices) {
            var step = (onsetsMs[i] / grid).roundToInt()
            if (step <= lastStep) step = lastStep + 1
            lastStep = step
            events.add(TapEvent(intArrayOf(Scale.degreeOfPitch(noteMidi[i], rootPc)), step))
        }
        if (events.isEmpty()) return Result("", 0, 0, grid, Scale.noteName(rootPc))

        val header = "// ${Scale.noteName(rootPc)} 大调 · 约 ${grid}ms/格，" +
            "可以把首页“每格间隔”调到 $grid 还原原速\n"
        return Result(
            header + NotationParser.render(events),
            events.size,
            voiced,
            grid,
            Scale.noteName(rootPc)
        )
    }

    /** 从起音间隔里找主时值，作为一格的毫秒数。 */
    private fun estimateGrid(onsetsMs: DoubleArray): Int {
        if (onsetsMs.size < 4) return 220
        val buckets = IntArray(130) // 60..1239 ms，每桶 10ms
        var any = false
        for (i in 1 until onsetsMs.size) {
            val d = onsetsMs[i] - onsetsMs[i - 1]
            if (d < 60.0 || d > 1239.0) continue
            val idx = ((d - 60.0) / 10.0).toInt().coerceIn(0, 129)
            buckets[idx]++
            any = true
        }
        if (!any) return 220

        var bestIdx = -1
        var bestCount = -1
        for (i in buckets.indices) {
            val c = buckets[i] + (if (i + 1 < buckets.size) buckets[i + 1] else 0)
            if (c > bestCount) {
                bestCount = c
                bestIdx = i
            }
        }
        var g = 60.0 + bestIdx * 10.0 + 5.0
        // 落到不舒服的极端值时，按八度关系折回来
        while (g > 460.0) g /= 2.0
        while (g < 110.0) g *= 2.0
        return g.roundToInt().coerceIn(80, 500)
    }

    private fun highPass(x: DoubleArray, sr: Int, cutoff: Double) {
        val rc = 1.0 / (2.0 * Math.PI * cutoff)
        val dt = 1.0 / sr
        val alpha = rc / (rc + dt)
        var prevX = 0.0
        var prevY = 0.0
        for (i in x.indices) {
            val y = alpha * (prevY + x[i] - prevX)
            prevX = x[i]
            prevY = y
            x[i] = y
        }
    }

    private fun lowPass(x: DoubleArray, sr: Int, cutoff: Double) {
        val rc = 1.0 / (2.0 * Math.PI * cutoff)
        val dt = 1.0 / sr
        val alpha = dt / (rc + dt)
        if (x.isEmpty()) return
        var prev = x[0]
        for (i in x.indices) {
            prev += alpha * (x[i] - prev)
            x[i] = prev
        }
    }

    /** YIN 基频检测，返回 0 表示这一帧没有可靠音高。 */
    private fun detectPitch(x: DoubleArray, sampleRate: Int): Double {
        val n = x.size
        val minLag = (sampleRate / MAX_HZ).toInt().coerceAtLeast(4)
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
