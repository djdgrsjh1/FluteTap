package com.flutetap.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.flutetap.app.core.AudioImporter
import com.flutetap.app.core.PitchTracker
import com.flutetap.app.core.Prefs

class TranscribeActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URI = "uri"
    }

    private var cancelled = false
    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_transcribe)

        tvStatus = findViewById(R.id.tvStatus)

        findViewById<View>(R.id.btnCancel).setOnClickListener {
            cancelled = true
            finish()
        }

        val uriString = intent.getStringExtra(EXTRA_URI)
        if (uriString.isNullOrEmpty()) {
            toast("没有拿到音频文件")
            finish()
            return
        }
        val uri = Uri.parse(uriString)

        Thread {
            try {
                setStatus("正在解码音频…")
                val decoded = AudioImporter.decode(this, uri)
                if (cancelled) return@Thread

                setStatus("正在识别旋律音高…")
                val result = PitchTracker.transcribe(
                    decoded.samples,
                    decoded.sampleRate,
                    Prefs.rootPc(this),
                    Prefs.stepMs(this),
                    Prefs.useOctaveKey(this)
                )
                if (cancelled) return@Thread

                runOnUiThread {
                    if (cancelled || isFinishing) return@runOnUiThread
                    if (result.noteCount == 0) {
                        Toast.makeText(
                            this,
                            "没有识别到清晰旋律，换一首单声部更明显的歌试试",
                            Toast.LENGTH_LONG
                        ).show()
                        finish()
                    } else {
                        startActivity(
                            Intent(this, EditorActivity::class.java)
                                .putExtra(EditorActivity.EXTRA_NAME, "音频转谱")
                                .putExtra(EditorActivity.EXTRA_NOTATION, result.notation)
                        )
                        finish()
                    }
                }
            } catch (e: Exception) {
                if (cancelled) return@Thread
                runOnUiThread {
                    if (cancelled || isFinishing) return@runOnUiThread
                    Toast.makeText(
                        this,
                        "分析失败：" + (e.message ?: "未知错误"),
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
            }
        }.start()
    }

    private fun setStatus(text: String) {
        runOnUiThread {
            if (!isFinishing && !cancelled) tvStatus.text = text
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
