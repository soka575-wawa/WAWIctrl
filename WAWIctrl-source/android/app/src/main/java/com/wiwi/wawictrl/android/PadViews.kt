package com.wiwi.wawictrl.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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

class MotionSensorDiagramView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101722.toInt() }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF46536A.toInt(); style = Paint.Style.STROKE; strokeWidth = 2f
    }
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF344158.toInt(); strokeWidth = 2f }
    private val accelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9B8CFF.toInt(); strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
    private val gyroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF31BE8B.toInt(); strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 25f
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
    }
    private val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF939DB1.toInt(); textSize = 19f }
    private var accel: MotionSample? = null
    private var gyro: MotionSample? = null
    private var english = false

    fun setSamples(accel: MotionSample?, gyro: MotionSample?, english: Boolean) {
        if (this.accel != accel || this.gyro != gyro || this.english != english) {
            this.accel = accel
            this.gyro = gyro
            this.english = english
            invalidate()
        }
    }

    fun setThemeColors(surface: Int, outline: Int, accent: Int, active: Int) {
        panel.color = surface
        border.color = outline
        axis.color = outline
        accelPaint.color = accent
        gyroPaint.color = active
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val half = width / 2f
        drawSensor(
            canvas, 8f, 8f, half - 12f, height - 16f,
            if (english) "ACCELEROMETER" else "ACELERÓMETRO", accel, accelPaint
        )
        drawSensor(
            canvas, half + 4f, 8f, half - 12f, height - 16f,
            if (english) "GYROSCOPE" else "GIROSCOPIO", gyro, gyroPaint
        )
    }

    private fun drawSensor(
        canvas: Canvas,
        left: Float,
        top: Float,
        panelWidth: Float,
        panelHeight: Float,
        title: String,
        sample: MotionSample?,
        vectorPaint: Paint
    ) {
        val rect = RectF(left, top, left + panelWidth, top + panelHeight)
        canvas.drawRoundRect(rect, 14f, 14f, panel)
        canvas.drawRoundRect(rect, 14f, 14f, border)
        canvas.drawText(title, left + 12f, top + 25f, textPaint)
        val cx = left + panelWidth / 2f
        val cy = top + panelHeight * 0.56f
        val radius = min(panelWidth * 0.31f, panelHeight * 0.31f)
        canvas.drawCircle(cx, cy, radius, border)
        canvas.drawLine(cx - radius, cy, cx + radius, cy, axis)
        canvas.drawLine(cx, cy - radius, cx, cy + radius, axis)
        if (sample == null) {
            canvas.drawText(
                if (english) "NO DATA" else "SIN DATOS",
                left + 12f, top + panelHeight - 12f, mutedPaint
            )
            return
        }
        val magnitude = maxOf(
            1f, kotlin.math.abs(sample.x.toFloat()),
            kotlin.math.abs(sample.y.toFloat()), kotlin.math.abs(sample.z.toFloat())
        )
        val endX = cx + (sample.x / magnitude).coerceIn(-1f, 1f) * radius * 0.78f
        val endY = cy - (sample.y / magnitude).coerceIn(-1f, 1f) * radius * 0.78f
        canvas.drawLine(cx, cy, endX, endY, vectorPaint)
        canvas.drawCircle(endX, endY, 7f, vectorPaint)
        val values = "X ${sample.x}   Y ${sample.y}   Z ${sample.z}"
        canvas.drawText(values, left + 12f, top + panelHeight - 12f, mutedPaint)
    }
}
