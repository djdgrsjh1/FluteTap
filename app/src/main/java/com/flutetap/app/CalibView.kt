package com.flutetap.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.flutetap.app.core.KeyLayout

/**
 * 校准画板：把参考截图按比例铺满，用户点哪里就记下哪里的“相对坐标”，
 * 这样换设备、换分辨率都不用改代码。
 */
class CalibView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val bitmap: Bitmap? = try {
        BitmapFactory.decodeResource(resources, R.drawable.ref_shot)
    } catch (e: Exception) {
        null
    }

    private val imageRect = RectF()
    private val dots = ArrayList<PointF>()

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7CE0C3")
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#08120F")
        textSize = 30f
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#96A0B8")
        textSize = 28f
        textAlign = Paint.Align.CENTER
    }

    var onDotsChanged: (() -> Unit)? = null

    fun count(): Int = dots.size

    fun clear() {
        dots.clear()
        invalidate()
        onDotsChanged?.invoke()
    }

    fun setPoints(values: FloatArray) {
        dots.clear()
        var i = 0
        while (i + 1 < values.size && dots.size < KeyLayout.COUNT) {
            dots.add(PointF(values[i], values[i + 1]))
            i += 2
        }
        invalidate()
        onDotsChanged?.invoke()
    }

    fun currentPoints(): FloatArray {
        val out = FloatArray(dots.size * 2)
        for (i in dots.indices) {
            out[i * 2] = dots[i].x
            out[i * 2 + 1] = dots[i].y
        }
        return out
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeImageRect()
    }

    private fun computeImageRect() {
        val b = bitmap
        if (b == null || b.width == 0 || b.height == 0) {
            imageRect.set(0f, 0f, width.toFloat(), height.toFloat())
            return
        }
        val scale = minOf(width.toFloat() / b.width, height.toFloat() / b.height)
        val w = b.width * scale
        val h = b.height * scale
        val left = (width - w) / 2f
        val top = (height - h) / 2f
        imageRect.set(left, top, left + w, top + h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val b = bitmap
        if (b != null) {
            canvas.drawBitmap(b, null, imageRect, null)
        } else {
            canvas.drawText("参考图缺失", width / 2f, height / 2f, hintPaint)
        }

        for (i in dots.indices) {
            val cx = imageRect.left + dots[i].x * imageRect.width()
            val cy = imageRect.top + dots[i].y * imageRect.height()
            canvas.drawCircle(cx, cy, 20f, dotPaint)
            canvas.drawCircle(cx, cy, 20f, ringPaint)
            val baseline = cy - (numberPaint.descent() + numberPaint.ascent()) / 2f
            canvas.drawText((i + 1).toString(), cx, baseline, numberPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            if (imageRect.width() <= 1f) computeImageRect()
            if (!imageRect.contains(event.x, event.y)) return false
            if (dots.size >= KeyLayout.COUNT) return true
            val nx = (event.x - imageRect.left) / imageRect.width()
            val ny = (event.y - imageRect.top) / imageRect.height()
            dots.add(PointF(nx, ny))
            invalidate()
            onDotsChanged?.invoke()
            return true
        }
        return super.onTouchEvent(event)
    }
}
