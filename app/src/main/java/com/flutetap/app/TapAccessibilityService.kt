package com.flutetap.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.PointF
import android.view.accessibility.AccessibilityEvent

/**
 * 只用无障碍的手势能力往屏幕上“点一下”，
 * 不读屏幕内容、不注入窗口、不影响其他应用的数据。
 */
class TapAccessibilityService : AccessibilityService() {

    companion object {
        /** 服务连上后由 onServiceConnected 赋值，断开时置空。 */
        @Volatile
        var instance: TapAccessibilityService? = null

        fun isConnected(): Boolean = instance != null

        /** 在若干点同时按下并保持 holdMs 毫秒。 */
        fun tapAt(points: List<PointF>, holdMs: Long): Boolean {
            val svc = instance ?: return false
            if (points.isEmpty()) return false
            return svc.dispatch(points, holdMs)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 不需要监听任何事件
    }

    override fun onInterrupt() {
        // 不需要中断处理
    }

    private fun dispatch(points: List<PointF>, holdMs: Long): Boolean {
        val duration = holdMs.coerceIn(20L, 900L)
        return try {
            val builder = GestureDescription.Builder()
            for (p in points) {
                val path = Path()
                path.moveTo(p.x, p.y)
                builder.addStroke(
                    GestureDescription.StrokeDescription(path, 0L, duration)
                )
            }
            dispatchGesture(builder.build(), null, null)
        } catch (t: Throwable) {
            false
        }
    }
}
