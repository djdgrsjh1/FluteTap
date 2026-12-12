package com.flutetap.app.core

import android.content.Context

object Prefs {
    private const val NAME = "flute_prefs"

    private fun sp(c: Context) =
        c.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun stepMs(c: Context): Int = sp(c).getInt("stepMs", 260)
    fun setStepMs(c: Context, v: Int) {
        sp(c).edit().putInt("stepMs", v).apply()
    }

    fun holdMs(c: Context): Int = sp(c).getInt("holdMs", 55)
    fun setHoldMs(c: Context, v: Int) {
        sp(c).edit().putInt("holdMs", v).apply()
    }

    fun jitterMs(c: Context): Int = sp(c).getInt("jitterMs", 10)
    fun setJitterMs(c: Context, v: Int) {
        sp(c).edit().putInt("jitterMs", v).apply()
    }

    /** 播放模式：见 PlayMode.fromInt */
    fun playMode(c: Context): Int = sp(c).getInt("playMode", 0)
    fun setPlayMode(c: Context, v: Int) {
        sp(c).edit().putInt("playMode", v).apply()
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
