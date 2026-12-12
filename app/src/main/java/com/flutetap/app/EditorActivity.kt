package com.flutetap.app

import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.flutetap.app.core.NotationParser
import com.flutetap.app.core.Prefs
import com.flutetap.app.core.ScoreItem
import com.flutetap.app.core.ScoreStore

class EditorActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SCORE_ID = "score_id"
        const val EXTRA_NAME = "name"
        const val EXTRA_NOTATION = "notation"
    }

    private lateinit var etName: EditText
    private lateinit var etNotation: EditText
    private lateinit var tvStats: TextView
    private lateinit var tvErrors: TextView
    private lateinit var tvTitle: TextView
    private var scoreId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)

        etName = findViewById(R.id.etName)
        etNotation = findViewById(R.id.etNotation)
        tvStats = findViewById(R.id.tvStats)
        tvErrors = findViewById(R.id.tvErrors)
        tvTitle = findViewById(R.id.tvTitle)

        scoreId = intent.getStringExtra(EXTRA_SCORE_ID) ?: ""

        if (scoreId.isNotEmpty()) {
            val item = ScoreStore.get(this, scoreId)
            if (item != null) {
                etName.setText(item.name)
                etNotation.setText(item.notation)
                tvTitle.text = "编辑乐谱"
            }
        } else {
            val name = intent.getStringExtra(EXTRA_NAME) ?: ""
            val notation = intent.getStringExtra(EXTRA_NOTATION) ?: ""
            if (name.isNotEmpty()) etName.setText(name)
            if (notation.isNotEmpty()) etNotation.setText(notation)
            tvTitle.text = "新建乐谱"
        }

        etNotation.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(s: Editable?) {
                updateStats()
            }
        })

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSave).setOnClickListener {
            save()
            finish()
        }
        findViewById<View>(R.id.btnPreview).setOnClickListener { saveAndOpenOverlay() }

        updateStats()
    }

    private fun updateStats() {
        val parsed = NotationParser.parse(etNotation.text.toString())
        val seconds = parsed.steps * Prefs.stepMs(this) / 1000
        tvStats.text = "共 ${parsed.noteCount} 个音符 · 约 $seconds 秒"
        tvErrors.text = if (parsed.errors.isEmpty()) {
            ""
        } else {
            "格式提示：" + parsed.errors.joinToString("；")
        }
    }

    private fun save() {
        val name = etName.text.toString().trim().ifEmpty { "未命名乐谱" }
        val notation = etNotation.text.toString().trim()
        val id = if (scoreId.isEmpty()) ScoreStore.newId() else scoreId
        ScoreStore.save(this, ScoreItem(id, name, notation, System.currentTimeMillis()))
        scoreId = id
        Prefs.setLastScoreId(this, id)
        Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
    }

    private fun saveAndOpenOverlay() {
        val parsed = NotationParser.parse(etNotation.text.toString())
        if (parsed.isEmpty) {
            Toast.makeText(this, "乐谱是空的", Toast.LENGTH_SHORT).show()
            return
        }
        save()
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先在首页授予悬浮窗权限", Toast.LENGTH_LONG).show()
            return
        }
        OverlayService.start(this, scoreId)
        Toast.makeText(this, "悬浮窗已打开，切回游戏再点 ▶", Toast.LENGTH_LONG).show()
    }
}
