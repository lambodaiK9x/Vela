package app.vela.car

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import app.vela.data.WazeMod
import app.vela.ui.WazeAlertText

/** Waze Mod's two nearest alerts, drawn top center of the car map's clear area. */
internal object CarWazeAlerts {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val box = RectF()

    fun draw(canvas: Canvas, area: Rect, k: Float) {
        val alerts = WazeMod.data.value?.alerts ?: return
        text.textSize = 28f * k
        var top = area.top + 12f * k
        for (a in alerts.take(2)) {
            val line = WazeAlertText.line(a)
            val half = text.measureText(line) / 2f + 20f * k
            val x = area.exactCenterX()
            box.set(x - half, top, x + half, top + 52f * k)
            bg.color = if (WazeAlertText.isCamera(a.type)) 0xFFC62828.toInt() else 0xEE202124.toInt()
            canvas.drawRoundRect(box, 16f * k, 16f * k, bg)
            canvas.drawText(line, x, top + 36f * k, text)
            top += 60f * k
        }
    }
}
