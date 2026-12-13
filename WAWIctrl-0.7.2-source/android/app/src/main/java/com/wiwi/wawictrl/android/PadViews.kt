package com.wiwi.wawictrl.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

class CirclePadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF141B27.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF46536A.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF354156.toInt(); strokeWidth = 2f
    }
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9B8CFF.toInt() }
    private var xValue = 0
    private var yValue = 0

    fun setAxes(x: Int, y: Int) {
        xValue = x
        yValue = y
        invalidate()
    }

    fun setThemeColors(surface: Int, outline: Int, accent: Int) {
        bg.color = surface
        ring.color = outline
        axis.color = outline
        marker.color = accent
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        // El relleno y el contorno usan el mismo radio: el borde coincide con el limite visible.
        val radius = min(width, height) * 0.43f
        canvas.drawCircle(cx, cy, radius, bg)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, axis)
        canvas.drawLine(cx, cy - radius, cx, cy + radius, axis)
        // El contorno se dibuja al final para que los ejes no tapen el borde del círculo.
        canvas.drawCircle(cx, cy, radius, ring)
        val nx = (xValue / 156f).coerceIn(-1f, 1f)
        val ny = (yValue / 156f).coerceIn(-1f, 1f)
        canvas.drawCircle(cx + nx * radius * 0.78f, cy - ny * radius * 0.78f, 12f, marker)
    }
}

class TouchPanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val screen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF141B27.toInt() }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF46536A.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF43D6A0.toInt() }
    private var active = false
    private var touchX = 0
    private var touchY = 0

    fun setTouch(isActive: Boolean, x: Int, y: Int) {
        active = isActive
        touchX = x
        touchY = y
        invalidate()
    }

    fun setThemeColors(surface: Int, outline: Int, accent: Int) {
        screen.color = surface
        border.color = outline
        marker.color = accent
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val availableWidth = width - 24f
        val availableHeight = height - 12f
        val boxWidth = min(availableWidth, availableHeight * (4f / 3f))
        val boxHeight = boxWidth * (3f / 4f)
        val left = (width - boxWidth) / 2f
        val top = (height - boxHeight) / 2f
        val rect = RectF(left, top, left + boxWidth, top + boxHeight)
        canvas.drawRoundRect(rect, 16f, 16f, screen)
        canvas.drawRoundRect(rect, 16f, 16f, border)
        if (active) {
            val nx = (touchX / 320f).coerceIn(0f, 1f)
            val ny = (touchY / 240f).coerceIn(0f, 1f)
            canvas.drawCircle(left + nx * boxWidth, top + ny * boxHeight, 11f, marker)
        }
    }
}
