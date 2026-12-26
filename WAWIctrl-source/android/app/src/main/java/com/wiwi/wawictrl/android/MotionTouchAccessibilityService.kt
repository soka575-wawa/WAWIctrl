package com.wiwi.wawictrl.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Keeps one synthetic finger contact alive by chaining Accessibility gesture strokes.
 * This is deliberately separate from HID mouse reports: it emits a touch gesture,
 * not a pointer move or a click.
 */
class MotionTouchAccessibilityService : AccessibilityService() {
    companion object {
        private const val SEGMENT_DURATION_MS = 70L
        private const val RELEASE_DURATION_MS = 35L
        private const val RESTART_DELAY_MS = 80L

        @Volatile private var instance: MotionTouchAccessibilityService? = null

        fun isAccessibilityEnabled(context: Context): Boolean {
            val enabled = runCatching {
                Settings.Secure.getInt(
                    context.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0
                ) == 1
            }.getOrDefault(false)
            if (!enabled) return false
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val expected = ComponentName(context, MotionTouchAccessibilityService::class.java)
            return enabledServices.split(':').any { entry ->
                ComponentName.unflattenFromString(entry) == expected
            }
        }

        fun updateFromMotion(dx: Int, dy: Int, sensitivityPercent: Int, showIndicator: Boolean) {
            instance?.updateOnMain(dx, dy, sensitivityPercent, showIndicator)
        }

        fun stopTouch() {
            instance?.stopOnMain()
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val manager by lazy { getSystemService(WINDOW_SERVICE) as WindowManager }
    private var touchActive = false
    private var stopRequested = false
    private var dispatching = false
    private var currentStroke: GestureDescription.StrokeDescription? = null
    private var currentX = 0f
    private var currentY = 0f
    private var targetX = 0f
    private var targetY = 0f
    private var screenWidth = 1
    private var screenHeight = 1
    private var indicator: View? = null
    private var indicatorParams: WindowManager.LayoutParams? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        refreshScreenSize()
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        stopOnMain()
    }

    override fun onDestroy() {
        stopOnMain()
        removeIndicator()
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun updateOnMain(dx: Int, dy: Int, sensitivityPercent: Int, showIndicator: Boolean) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { updateOnMain(dx, dy, sensitivityPercent, showIndicator) }
            return
        }
        if (!touchActive) {
            refreshScreenSize()
            currentX = screenWidth / 2f
            currentY = screenHeight / 2f
            targetX = currentX
            targetY = currentY
            currentStroke = null
            stopRequested = false
            touchActive = true
        }
        val scale = sensitivityPercent.coerceIn(25, 400) / 100f
        targetX = (targetX + dx * scale).coerceIn(1f, (screenWidth - 2).coerceAtLeast(1).toFloat())
        targetY = (targetY + dy * scale).coerceIn(1f, (screenHeight - 2).coerceAtLeast(1).toFloat())
        if (showIndicator) updateIndicator(targetX, targetY) else removeIndicator()
        if (!dispatching) dispatchNextStroke()
    }

    private fun refreshScreenSize() {
        val point = Point()
        @Suppress("DEPRECATION")
        manager.defaultDisplay.getRealSize(point)
        screenWidth = point.x.coerceAtLeast(1)
        screenHeight = point.y.coerceAtLeast(1)
    }

    private fun dispatchNextStroke() {
        if (!touchActive || dispatching) return
        val startX = currentX
        val startY = currentY
        var endX = targetX
        var endY = targetY
        // A tiny movement keeps the Path non-empty when the finger is stationary.
        if (abs(endX - startX) < 0.01f && abs(endY - startY) < 0.01f) {
            endX = (startX + 0.01f).coerceAtMost((screenWidth - 1).toFloat())
            if (abs(endX - startX) < 0.001f) endX = (startX - 0.01f).coerceAtLeast(1f)
        }
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val nextStroke = try {
            currentStroke?.continueStroke(path, 0L, SEGMENT_DURATION_MS, true)
                ?: GestureDescription.StrokeDescription(path, 0L, SEGMENT_DURATION_MS, true)
        } catch (_: IllegalArgumentException) {
            currentStroke = null
            touchActive = false
            removeIndicator()
            return
        }
        val gesture = GestureDescription.Builder().addStroke(nextStroke).build()
        dispatching = true
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                currentStroke = nextStroke
                currentX = endX
                currentY = endY
                dispatching = false
                if (stopRequested || !touchActive) {
                    dispatchFinalStroke()
                } else {
                    dispatchNextStroke()
                }
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                currentStroke = null
                dispatching = false
                if (stopRequested || !touchActive) {
                    resetGestureState()
                } else {
                    // Some Android builds cancel chained strokes when another service takes
                    // gesture ownership. Start a fresh contact rather than leaving state stale.
                    currentX = targetX
                    currentY = targetY
                    mainHandler.postDelayed({ dispatchNextStroke() }, RESTART_DELAY_MS)
                }
            }
        }, mainHandler)
        if (!accepted) {
            dispatching = false
            currentStroke = null
            mainHandler.postDelayed({
                if (touchActive && !stopRequested) dispatchNextStroke()
            }, RESTART_DELAY_MS)
        }
    }

    private fun stopOnMain() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stopOnMain() }
            return
        }
        if (!touchActive && currentStroke == null) {
            removeIndicator()
            return
        }
        touchActive = false
        stopRequested = true
        removeIndicator()
        if (!dispatching) dispatchFinalStroke()
    }

    private fun dispatchFinalStroke() {
        val previous = currentStroke
        if (previous == null || dispatching) {
            resetGestureState()
            return
        }
        val path = Path().apply {
            moveTo(currentX, currentY)
            lineTo(currentX + 0.01f, currentY)
        }
        val finalStroke = runCatching {
            previous.continueStroke(path, 0L, RELEASE_DURATION_MS, false)
        }.getOrNull()
        if (finalStroke == null) {
            resetGestureState()
            return
        }
        dispatching = true
        val accepted = dispatchGesture(
            GestureDescription.Builder().addStroke(finalStroke).build(),
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = resetGestureState()
                override fun onCancelled(gestureDescription: GestureDescription?) = resetGestureState()
            },
            mainHandler
        )
        if (!accepted) resetGestureState()
    }

    private fun resetGestureState() {
        currentStroke = null
        dispatching = false
        stopRequested = false
        touchActive = false
    }

    private fun updateIndicator(x: Float, y: Float) {
        val size = dp(20)
        if (indicator == null) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(220, 155, 140, 255))
                    setStroke(dp(2), Color.WHITE)
                }
                alpha = 0.9f
            }
            val params = WindowManager.LayoutParams(
                size,
                size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            runCatching { manager.addView(dot, params) }.onSuccess {
                indicator = dot
                indicatorParams = params
            }
        }
        val params = indicatorParams ?: return
        params.x = (x - size / 2f).roundToInt().coerceAtLeast(0)
        params.y = (y - size / 2f).roundToInt().coerceAtLeast(0)
        runCatching { indicator?.let { manager.updateViewLayout(it, params) } }
    }

    private fun removeIndicator() {
        val view = indicator ?: return
        runCatching { manager.removeView(view) }
        indicator = null
        indicatorParams = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

}
