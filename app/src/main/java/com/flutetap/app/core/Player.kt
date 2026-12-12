package com.flutetap.app.core

import android.graphics.PointF
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import com.flutetap.app.TapAccessibilityService
import kotlin.random.Random

/**
 * 一首曲子的播放调度：把“第几步按哪个键”换成毫秒时间轴，按顺序点。
 * 放完之后不再自己循环，交给 OverlayService 根据播放模式决定下一首。
 */
object Player {

    interface Listener {
        fun onStateChanged(playing: Boolean)
        fun onProgress(index: Int, total: Int)
        fun onFinish()
    }

    var listener: Listener? = null

    private val thread = HandlerThread("flute-player").also { it.start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())

    private var timeline: List<Pair<Long, IntArray>> = emptyList()
    private var points: List<PointF?> = emptyList()
    private var cfg = PlayConfig(260, 55, 10)
    private var index = 0
    private var songId: String = ""

    @Volatile
    var isPlaying: Boolean = false
        private set

    @Volatile
    var total: Int = 0
        private set

    fun prepare(
        id: String,
        keyPoints: List<PointF?>,
        parsed: ParsedScore,
        config: PlayConfig,
        keepIndex: Boolean = false
    ) {
        points = keyPoints
        cfg = config
        songId = id
        timeline = parsed.events
            .map { Pair(it.step.toLong() * config.stepMs, it.keys) }
            .sortedBy { it.first }
        total = timeline.size
        index = if (keepIndex) index.coerceIn(0, (total - 1).coerceAtLeast(0)) else 0
    }

    fun currentSongId(): String = songId

    fun start() {
        if (timeline.isEmpty() || isPlaying) return
        isPlaying = true
        if (index >= timeline.size) index = 0
        notifyState(true)
        worker.post(tick)
    }

    fun pause() {
        if (!isPlaying) return
        isPlaying = false
        worker.removeCallbacks(tick)
        notifyState(false)
    }

    fun stop() {
        isPlaying = false
        worker.removeCallbacks(tick)
        index = 0
        notifyState(false)
        notifyProgress(0)
    }

    fun toggle() {
        if (isPlaying) pause() else start()
    }

    private fun notifyState(playing: Boolean) {
        main.post { listener?.onStateChanged(playing) }
    }

    private fun notifyProgress(i: Int) {
        val t = total
        main.post { listener?.onProgress(i, t) }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!isPlaying) return

            val ev = timeline.getOrNull(index)
            if (ev == null) {
                finish()
                return
            }

            val keys = ev.second
            val pts = ArrayList<PointF>(keys.size)
            for (k in keys) {
                val p = points.getOrNull(k - 1)
                if (p != null) pts.add(p)
            }

            if (pts.isNotEmpty()) {
                if (cfg.jitterMs > 0) {
                    val jitterPx = 3f
                    val moved = ArrayList<PointF>(pts.size)
                    for (p in pts) {
                        moved.add(
                            PointF(
                                p.x + (Random.nextFloat() - 0.5f) * jitterPx,
                                p.y + (Random.nextFloat() - 0.5f) * jitterPx
                            )
                        )
                    }
                    TapAccessibilityService.tapAt(moved, cfg.holdMs.toLong())
                } else {
                    TapAccessibilityService.tapAt(pts, cfg.holdMs.toLong())
                }
            }

            notifyProgress(index)
            index++

            val next = timeline.getOrNull(index)
            if (next == null) {
                finish()
            } else {
                var delay = next.first - ev.first
                if (cfg.jitterMs > 0) {
                    val half = cfg.jitterMs.toLong()
                    delay += Random.nextLong(0L, half + 1L) - half / 2L
                }
                worker.postDelayed(this, delay.coerceAtLeast(6L))
            }
        }
    }

    private fun finish() {
        isPlaying = false
        index = 0
        notifyState(false)
        main.post { listener?.onFinish() }
    }
}
