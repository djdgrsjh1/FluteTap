package com.flutetap.app.core

import android.content.Context

object Prefs {
    private const val NAME = "flute_prefs"

    private fun sp(c: Context) =
        c.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun stepMs(c: Context): Int = sp(c).getInt("stepMs", 300)
    fun setStepMs(c: Context, v: Int) {
        sp(c).edit().putInt("stepMs", v).apply()
    }

    fun holdMs(c: Context): Int = sp(c).getInt("holdMs", 60)
    fun setHoldMs(c: Context, v: Int) {
        sp(c).edit().putInt("holdMs", v).apply()
    }

    fun jitterMs(c: Context): Int = sp(c).getInt("jitterMs", 10)
    fun setJitterMs(c: Context, v: Int) {
        sp(c).edit().putInt("jitterMs", v).apply()
    }

    fun loop(c: Context): Boolean = sp(c).getBoolean("loop", false)
    fun setLoop(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("loop", v).apply()
    }

    /** 基准音：0=C 1=C# ... 11=B，用于 MIDI/音频转谱的调式映射。 */
    fun rootPc(c: Context): Int = sp(c).getInt("rootPc", 0)
    fun setRootPc(c: Context, v: Int) {
        sp(c).edit().putInt("rootPc", v).apply()
    }

    fun useOctaveKey(c: Context): Boolean = sp(c).getBoolean("useOctaveKey", false)
    fun setUseOctaveKey(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("useOctaveKey", v).apply()
    }

    fun overlayX(c: Context): Int = sp(c).getInt("overlayX", 24)
    fun overlayY(c: Context): Int = sp(c).getInt("overlayY", 140)
    fun setOverlayPos(c: Context, x: Int, y: Int) {
        sp(c).edit().putInt("overlayX", x).putInt("overlayY", y).apply()
    }

    fun lastScoreId(c: Context): String = sp(c).getString("lastScoreId", "") ?: ""
    fun setLastScoreId(c: Context, v: String) {
        sp(c).edit().putString("lastScoreId", v).apply()
    }
}
