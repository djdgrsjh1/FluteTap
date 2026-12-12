package com.flutetap.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.flutetap.app.core.KeyLayout
import com.flutetap.app.core.NotationParser
import com.flutetap.app.core.PlayConfig
import com.flutetap.app.core.PlayMode
import com.flutetap.app.core.Player
import com.flutetap.app.core.Prefs
import com.flutetap.app.core.ScoreItem
import com.flutetap.app.core.ScoreStore

class OverlayService : Service(), Player.Listener {

    companion object {
        private const val CHANNEL_ID = "flute_play"
        private const val NOTIFY_ID = 4211

        const val ACTION_OPEN = "com.flutetap.app.action.OPEN"
        const val ACTION_CLOSE = "com.flutetap.app.action.CLOSE"
        const val EXTRA_SCORE_ID = "score_id"

        fun start(ctx: Context, scoreId: String) {
            val i = Intent(ctx, OverlayService::class.java)
            i.action = ACTION_OPEN
            i.putExtra(EXTRA_SCORE_ID, scoreId)
            ContextCompat.startForegroundService(ctx, i)
        }

        fun close(ctx: Context) {
            val i = Intent(ctx, OverlayService::class.java)
            i.action = ACTION_CLOSE
            try {
                ctx.startService(i)
            } catch (e: Exception) {
                // 服务没在跑，忽略
            }
        }
    }

    private var wm: WindowManager? = null
    private var panel: View? = null
    private var params: WindowManager.LayoutParams? = null

    private var tvName: TextView? = null
    private var tvStep: TextView? = null
    private var tvProgress: TextView? = null
    private var bar: ProgressBar? = null
    private var btnPlay: TextView? = null
    private var btnMode: TextView? = null

    private var scoreId: String = ""
    private var playMode: PlayMode = PlayMode.SINGLE_LOOP
    private var dragDx = 0f
    private var dragDy = 0f

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFY_ID, buildNotification())
        Player.listener = this
        playMode = PlayMode.fromInt(Prefs.playMode(this))
        showPanel()
        scoreId = Prefs.lastScoreId(this)
        loadScore(false)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CLOSE -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_OPEN -> {
                val id = intent.getStringExtra(EXTRA_SCORE_ID) ?: ""
                if (id.isNotEmpty() && id != scoreId) {
                    scoreId = id
                    Prefs.setLastScoreId(this, id)
                    loadScore(false)
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "演奏控制", NotificationManager.IMPORTANCE_LOW)
            ch.description = "悬浮窗运行时的常驻通知"
            nm.createNotificationChannel(ch)
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_noti)
            .setContentTitle("竖笛自动弹奏 · 悬浮窗已开启")
            .setContentText("切回游戏即可，点击这里回到设置")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()
    }

    private fun showPanel() {
        if (panel != null) return
        val manager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = manager

        val view = LayoutInflater.from(this).inflate(R.layout.overlay_panel, null)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = Prefs.overlayX(this)
        lp.y = Prefs.overlayY(this)

        try {
            manager.addView(view, lp)
        } catch (e: Exception) {
            stopSelf()
            return
        }

        panel = view
        params = lp

        tvName = view.findViewById(R.id.tvName)
        tvStep = view.findViewById(R.id.tvStep)
        tvProgress = view.findViewById(R.id.tvProgress)
        bar = view.findViewById(R.id.progressBar)
        btnPlay = view.findViewById(R.id.btnPlay)
        btnMode = view.findViewById(R.id.btnMode)

        btnMode?.text = playMode.shortLabel

        view.findViewById<View>(R.id.btnPlay).setOnClickListener { Player.toggle() }
        view.findViewById<View>(R.id.btnStop).setOnClickListener { Player.stop() }
        view.findViewById<View>(R.id.btnClose).setOnClickListener { stopSelf() }
        view.findViewById<View>(R.id.btnSlower).setOnClickListener { applyStep(-20) }
        view.findViewById<View>(R.id.btnFaster).setOnClickListener { applyStep(20) }

        view.findViewById<View>(R.id.btnNext).setOnClickListener {
            if (nextScore()) Player.start()
        }

        view.findViewById<View>(R.id.btnMode).setOnClickListener {
            playMode = playMode.next()
            Prefs.setPlayMode(this, playMode.ordinal)
            btnMode?.text = playMode.shortLabel
            tvName?.text = currentNameWithMode()
        }

        view.findViewById<View>(R.id.dragHandle).setOnTouchListener { _, e ->
            val p = params ?: return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragDx = e.rawX - p.x
                    dragDy = e.rawY - p.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    p.x = (e.rawX - dragDx).toInt()
                    p.y = (e.rawY - dragDy).toInt()
                    try {
                        wm?.updateViewLayout(panel, p)
                    } catch (ex: Exception) {
                        // 忽略偶发的布局更新失败
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    Prefs.setOverlayPos(this, p.x, p.y)
                    true
                }
                else -> false
            }
        }
    }

    private fun currentNameWithMode(): String {
        val item = ScoreStore.get(this, scoreId)
        return item?.name ?: "未选择乐谱"
    }

    private fun applyStep(delta: Int) {
        val playing = Player.isPlaying
        if (playing) Player.pause()
        val v = (Prefs.stepMs(this) + delta).coerceIn(100, 1000)
        Prefs.setStepMs(this, v)
        loadScore(playing)
        tvStep?.text = "${v}ms"
        if (playing) Player.start()
    }

    private fun loadScore(keepIndex: Boolean) {
        val item = ScoreStore.get(this, scoreId)
        tvName?.text = item?.name ?: "未选择乐谱"
        tvStep?.text = "${Prefs.stepMs(this)}ms"
        if (item == null) {
            tvProgress?.text = "0 / 0"
            bar?.progress = 0
            return
        }
        val parsed = NotationParser.parse(item.notation)
        val cfg = PlayConfig(
            Prefs.stepMs(this),
            Prefs.holdMs(this),
            Prefs.jitterMs(this)
        )
        val values = KeyLayout.load(this)
        val pts = ArrayList<PointF?>(KeyLayout.COUNT)
        for (k in 1..KeyLayout.COUNT) {
            pts.add(KeyLayout.px(this, values, k))
        }
        Player.prepare(item.id, pts, parsed, cfg, keepIndex)
        tvProgress?.text = "0 / ${parsed.noteCount}"
        bar?.progress = 0
    }

    /** 切到下一首：顺序=列表下一首，随机=任意别的，单曲=不动。 */
    private fun nextScore(): Boolean {
        val all = ScoreStore.list(this)
        if (all.isEmpty()) return false

        val next: ScoreItem? = when (playMode) {
            PlayMode.RANDOM -> {
                if (all.size == 1) all[0] else all.filter { it.id != scoreId }.random()
            }
            else -> {
                val idx = all.indexOfFirst { it.id == scoreId }
                all[(if (idx >= 0) idx + 1 else 0) % all.size]
            }
        }
        if (next == null) return false
        scoreId = next.id
        Prefs.setLastScoreId(this, next.id)
        loadScore(false)
        return true
    }

    override fun onStateChanged(playing: Boolean) {
        btnPlay?.text = if (playing) "❚❚" else "▶"
    }

    override fun onProgress(index: Int, total: Int) {
        tvProgress?.text = "$index / $total"
        bar?.progress = if (total <= 0) 0 else index * 100 / total
    }

    override fun onFinish() {
        btnPlay?.text = "▶"
        when (playMode) {
            PlayMode.SINGLE_LOOP -> {
                Player.start()
            }
            PlayMode.SEQUENTIAL, PlayMode.RANDOM -> {
                if (nextScore()) Player.start()
            }
        }
    }

    override fun onDestroy() {
        Player.listener = null
        Player.stop()
        val v = panel
        if (v != null) {
            try {
                wm?.removeView(v)
            } catch (e: Exception) {
                // 已经移除了
            }
        }
        panel = null
        super.onDestroy()
    }
}
