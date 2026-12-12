package com.flutetap.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.flutetap.app.core.KeyLayout
import com.flutetap.app.core.MidiImporter
import com.flutetap.app.core.NotationParser
import com.flutetap.app.core.ParsedScore
import com.flutetap.app.core.Prefs
import com.flutetap.app.core.ScoreItem
import com.flutetap.app.core.ScoreStore

class MainActivity : AppCompatActivity() {

    private lateinit var tvOverlayState: TextView
    private lateinit var tvAccState: TextView
    private lateinit var tvNotiState: TextView
    private lateinit var tvStep: TextView
    private lateinit var tvHold: TextView
    private lateinit var tvJitter: TextView
    private lateinit var tvScoreCount: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvCalibState: TextView
    private lateinit var llScores: LinearLayout
    private lateinit var cbLoop: CheckBox

    private val pickText = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importText(uri)
    }

    private val pickMidi = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importMidi(uri)
    }

    private val pickAudio = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            startActivity(
                Intent(this, TranscribeActivity::class.java)
                    .putExtra(TranscribeActivity.EXTRA_URI, uri.toString())
            )
        }
    }

    private val askNoti = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshPermissionUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvOverlayState = findViewById(R.id.tvOverlayState)
        tvAccState = findViewById(R.id.tvAccState)
        tvNotiState = findViewById(R.id.tvNotiState)
        tvStep = findViewById(R.id.tvStep)
        tvHold = findViewById(R.id.tvHold)
        tvJitter = findViewById(R.id.tvJitter)
        tvScoreCount = findViewById(R.id.tvScoreCount)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvCalibState = findViewById(R.id.tvCalibState)
        llScores = findViewById(R.id.llScores)
        cbLoop = findViewById(R.id.cbLoop)

        findViewById<View>(R.id.btnOverlayPerm).setOnClickListener {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } catch (e: Exception) {
                toast("无法打开悬浮窗设置页")
            }
        }

        findViewById<View>(R.id.btnAccPerm).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                toast("无法打开无障碍设置页")
            }
        }

        findViewById<View>(R.id.btnNotiPerm).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                askNoti.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                toast("当前系统不需要单独授权通知")
            }
        }

        findViewById<View>(R.id.btnCalibrate).setOnClickListener {
            startActivity(Intent(this, CalibrateActivity::class.java))
        }

        findViewById<View>(R.id.btnNew).setOnClickListener {
            startActivity(Intent(this, EditorActivity::class.java))
        }

        findViewById<View>(R.id.btnImportText).setOnClickListener {
            pickText.launch(arrayOf("text/plain", "text/*", "*/*"))
        }

        findViewById<View>(R.id.btnImportMidi).setOnClickListener {
            pickMidi.launch(
                arrayOf("audio/midi", "audio/x-midi", "application/octet-stream", "*/*")
            )
        }

        findViewById<View>(R.id.btnImportAudio).setOnClickListener {
            pickAudio.launch(arrayOf("audio/*"))
        }

        findViewById<View>(R.id.btnStart).setOnClickListener {
            val items = ScoreStore.list(this)
            val last = Prefs.lastScoreId(this)
            val target = items.firstOrNull { it.id == last } ?: items.firstOrNull()
            if (target == null) {
                toast("先新建或导入一首乐谱")
            } else {
                openOverlay(target.id)
            }
        }

        setupSeekBars()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionUi()
        renderScores()
        updateCalibState()
    }

    private fun setupSeekBars() {
        val sbStep = findViewById<SeekBar>(R.id.sbStep)
        val sbHold = findViewById<SeekBar>(R.id.sbHold)
        val sbJitter = findViewById<SeekBar>(R.id.sbJitter)

        sbStep.progress = (Prefs.stepMs(this) - 100).coerceIn(0, 900)
        sbHold.progress = (Prefs.holdMs(this) - 20).coerceIn(0, 180)
        sbJitter.progress = Prefs.jitterMs(this).coerceIn(0, 40)
        cbLoop.isChecked = Prefs.loop(this)

        sbStep.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = 100 + progress
                Prefs.setStepMs(this@MainActivity, v)
                tvStep.text = "每格间隔：$v ms"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        sbHold.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = 20 + progress
                Prefs.setHoldMs(this@MainActivity, v)
                tvHold.text = "按键时长：$v ms"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        sbJitter.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                Prefs.setJitterMs(this@MainActivity, progress)
                tvJitter.text = "模拟手工抖动：±$progress ms"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        cbLoop.setOnCheckedChangeListener { _, checked ->
            Prefs.setLoop(this, checked)
        }

        tvStep.text = "每格间隔：${Prefs.stepMs(this)} ms"
        tvHold.text = "按键时长：${Prefs.holdMs(this)} ms"
        tvJitter.text = "模拟手工抖动：±${Prefs.jitterMs(this)} ms"
    }

    private fun refreshPermissionUi() {
        val overlay = Settings.canDrawOverlays(this)
        tvOverlayState.text = if (overlay) "悬浮窗权限：已授权" else "悬浮窗权限：未授权"
        tvOverlayState.setTextColor(
            ContextCompat.getColor(this, if (overlay) R.color.ok else R.color.textDim)
        )

        val acc = TapAccessibilityService.isConnected()
        tvAccState.text = if (acc) "无障碍点击服务：已开启" else "无障碍点击服务：未开启"
        tvAccState.setTextColor(
            ContextCompat.getColor(this, if (acc) R.color.ok else R.color.textDim)
        )

        val noti = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        tvNotiState.text = if (noti) "通知权限：已授权" else "通知权限：未授权（不影响使用）"
        tvNotiState.setTextColor(
            ContextCompat.getColor(this, if (noti) R.color.ok else R.color.textDim)
        )
    }

    private fun updateCalibState() {
        tvCalibState.text = if (KeyLayout.isCustom(this)) {
            "当前使用自定义校准坐标（8 个按键）"
        } else {
            "当前使用默认坐标（取自参考截图，第 8 键为推算值，建议校准一次）"
        }
    }

    private fun renderScores() {
        llScores.removeAllViews()
        val items = ScoreStore.list(this)
        tvScoreCount.text = "${items.size} 首"
        tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        if (items.isEmpty()) return

        val inflater = LayoutInflater.from(this)
        for (item in items) {
            val row = inflater.inflate(R.layout.item_score, llScores, false)
            val parsed = NotationParser.parse(item.notation)
            row.findViewById<TextView>(R.id.tvScoreName).text = item.name
            row.findViewById<TextView>(R.id.tvScoreMeta).text =
                "${parsed.noteCount} 个音符 · 约 ${estimateSeconds(parsed)} 秒"
            row.findViewById<View>(R.id.btnPlayScore).setOnClickListener {
                openOverlay(item.id)
            }
            row.findViewById<View>(R.id.btnEditScore).setOnClickListener {
                startActivity(
                    Intent(this, EditorActivity::class.java)
                        .putExtra(EditorActivity.EXTRA_SCORE_ID, item.id)
                )
            }
            row.findViewById<View>(R.id.btnDeleteScore).setOnClickListener {
                confirmDelete(item)
            }
            llScores.addView(row)
        }
    }

    private fun estimateSeconds(parsed: ParsedScore): Int =
        parsed.steps * Prefs.stepMs(this) / 1000

    private fun confirmDelete(item: ScoreItem) {
        AlertDialog.Builder(this)
            .setTitle("删除乐谱")
            .setMessage("确定删除《${item.name}》？")
            .setPositiveButton("删除") { _, _ ->
                ScoreStore.delete(this, item.id)
                if (Prefs.lastScoreId(this) == item.id) Prefs.setLastScoreId(this, "")
                renderScores()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun openOverlay(scoreId: String) {
        if (!Settings.canDrawOverlays(this)) {
            toast("请先授予“悬浮窗”权限")
            return
        }
        if (!TapAccessibilityService.isConnected()) {
            toast("请先开启“无障碍点击服务”")
            return
        }
        Prefs.setLastScoreId(this, scoreId)
        OverlayService.start(this, scoreId)
        toast("悬浮窗已打开，切回游戏后点 ▶ 开始")
    }

    private fun importText(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            if (text.isNullOrBlank()) {
                toast("文件是空的")
                return
            }
            startActivity(
                Intent(this, EditorActivity::class.java)
                    .putExtra(EditorActivity.EXTRA_NAME, displayName(uri, "导入的乐谱"))
                    .putExtra(EditorActivity.EXTRA_NOTATION, text)
            )
        } catch (e: Exception) {
            toast("读取失败：" + (e.message ?: "未知错误"))
        }
    }

    private fun importMidi(uri: Uri) {
        try {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null || bytes.isEmpty()) {
                toast("读取失败")
                return
            }
            val notes = MidiImporter.parse(bytes)
            if (notes.isEmpty()) {
                toast("没有解析到音符")
                return
            }
            val notation = MidiImporter.toNotation(
                notes,
                Prefs.rootPc(this),
                Prefs.stepMs(this),
                Prefs.useOctaveKey(this)
            )
            startActivity(
                Intent(this, EditorActivity::class.java)
                    .putExtra(EditorActivity.EXTRA_NAME, displayName(uri, "MIDI 乐谱"))
                    .putExtra(EditorActivity.EXTRA_NOTATION, notation)
            )
        } catch (e: Exception) {
            toast("解析失败：" + (e.message ?: "文件格式不支持"))
        }
    }

    private fun displayName(uri: Uri, fallback: String): String {
        val seg = uri.lastPathSegment ?: return fallback
        val name = seg.substringAfterLast('/').substringBeforeLast('.')
        return if (name.isBlank()) fallback else name
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
