package com.freddy.panelff

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

class AimAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: AimAccessibilityService? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var activeStroke: GestureDescription.StrokeDescription? = null
    private var lastX = 0f
    private var lastY = 0f

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun startHold(x: Float, y: Float) {
        if (activeStroke != null) return
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x + 0.01f, y + 0.01f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 40, true)
        activeStroke = stroke
        lastX = x
        lastY = y
        val g = GestureDescription.Builder().addStroke(stroke).build()
        handler.post { dispatchGesture(g, null, null) }
    }

    fun continueTo(x: Float, y: Float, durationMs: Long = 12) {
        val prev = activeStroke ?: return
        val dx = x - lastX
        val dy = y - lastY
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(dx, dy)
        }
        val next = prev.continueStroke(path, 0, durationMs.coerceAtLeast(1), true)
        activeStroke = next
        lastX = x
        lastY = y
        val g = GestureDescription.Builder().addStroke(next).build()
        handler.post { dispatchGesture(g, null, null) }
    }

    fun endHold() {
        val prev = activeStroke ?: return
        activeStroke = null
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(0.01f, 0.01f)
        }
        val end = prev.continueStroke(path, 0, 1, false)
        val g = GestureDescription.Builder().addStroke(end).build()
        handler.post { dispatchGesture(g, null, null) }
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long = 80) {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, ms))
            .build()
        handler.post { dispatchGesture(g, null, null) }
    }
}
