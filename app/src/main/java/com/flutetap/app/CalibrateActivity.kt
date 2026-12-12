package com.flutetap.app

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.flutetap.app.core.KeyLayout

class CalibrateActivity : AppCompatActivity() {

    private lateinit var calibView: CalibView
    private lateinit var tvProgress: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_calibrate)

        calibView = findViewById(R.id.calibView)
        tvProgress = findViewById(R.id.tvProgress)

        calibView.onDotsChanged = { updateProgress() }
        calibView.setPoints(KeyLayout.load(this))

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<View>(R.id.btnReset).setOnClickListener {
            calibView.clear()
        }

        findViewById<View>(R.id.btnDefault).setOnClickListener {
            KeyLayout.reset(this)
            calibView.setPoints(KeyLayout.defaultLayout())
            toast("已恢复为参考坐标")
        }

        findViewById<View>(R.id.btnSave).setOnClickListener { save() }
    }

    private fun updateProgress() {
        tvProgress.text = "已记录 ${calibView.count()} / ${KeyLayout.COUNT}"
    }

    private fun save() {
        val current = calibView.currentPoints()
        val n = current.size / 2
        if (n == 0) {
            toast("还没有点任何按键")
            return
        }
        val base = KeyLayout.defaultLayout()
        for (i in 0 until n) {
            base[i * 2] = current[i * 2]
            base[i * 2 + 1] = current[i * 2 + 1]
        }
        KeyLayout.save(this, base)
        toast(if (n >= KeyLayout.COUNT) "已保存 8 个按键" else "已保存 $n 个按键，其余沿用默认值")
        finish()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
