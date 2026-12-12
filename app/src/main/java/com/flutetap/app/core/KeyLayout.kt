package com.flutetap.app.core

import android.content.Context
import android.graphics.Point
import android.graphics.PointF
import android.os.Build
import android.view.WindowManager

/**
 * 八个按键的坐标，全部按屏幕比例（0..1）保存，
 * 这样换分辨率、换横竖屏都不需要重新校准。
 *
 * 默认值来自参考截图 2059x927 上量出的七个按键圆心，
 * 第 8 键为按等间距推算的位置（截图里被角色挡住了 / 不在画面内），
 * 若实际位置不同，进“校准”页面点一遍即可。
 */
object KeyLayout {
    const val COUNT = 8

    private const val FILE = "flute_keys"
    private const val KEY = "values"

    private val DEFAULT = floatArrayOf(
        0.2477f, 0.7976f,
        0.3363f, 0.7978f,
        0.4181f, 0.7975f,
        0.4998f, 0.7978f,
        0.5815f, 0.7980f,
        0.6634f, 0.7974f,
        0.7450f, 0.7983f,
        0.8279f, 0.7980f
    )

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun defaultLayout(): FloatArray = DEFAULT.copyOf()

    fun load(ctx: Context): FloatArray {
        val raw = prefs(ctx).getString(KEY, null) ?: return defaultLayout()
        val parts = raw.split(',')
        if (parts.size != COUNT * 2) return defaultLayout()
        val out = FloatArray(COUNT * 2)
        for (i in out.indices) {
            val v = parts[i].trim().toFloatOrNull() ?: return defaultLayout()
            out[i] = v
        }
        return out
    }

    fun save(ctx: Context, values: FloatArray) {
        val sb = StringBuilder()
        for (i in 0 until COUNT * 2) {
            if (i > 0) sb.append(',')
            sb.append(String.format(java.util.Locale.US, "%.5f", values[i]))
        }
        prefs(ctx).edit().putString(KEY, sb.toString()).apply()
    }

    fun reset(ctx: Context) {
        prefs(ctx).edit().remove(KEY).apply()
    }

    fun isCustom(ctx: Context): Boolean = prefs(ctx).contains(KEY)

    fun realSize(ctx: Context): Point {
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            val p = Point()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(p)
            p
        }
    }

    /** 取第 key 个按键（1..8）的屏幕像素坐标。 */
    fun px(ctx: Context, values: FloatArray, key: Int): PointF {
        val size = realSize(ctx)
        var k = key
        if (k < 1) k = 1
        if (k > COUNT) k = COUNT
        val i = (k - 1) * 2
        return PointF(values[i] * size.x, values[i + 1] * size.y)
    }
}
