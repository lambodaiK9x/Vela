package app.vela.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import app.vela.core.model.ManeuverType
import app.vela.core.model.RoundaboutGeometry
import app.vela.ui.nav.isRoundabout
import app.vela.ui.nav.maneuverIcon
import app.vela.ui.nav.roundaboutGlyph
import app.vela.ui.nav.ManeuverGlyph
import app.vela.ui.nav.maneuverGlyph

/**
 * Canvas-drawn maneuver arrows for the nav notification's large icon (a white glyph on the
 * Vela-teal rounded square, Google-Maps style). The in-app banner glyphs are Compose
 * ImageVectors, which can't be rasterized outside a composition, so the notification draws
 * its own small set here. Which picture a type gets comes from the same [maneuverGlyph] table the
 * app's banner uses. Geometry is on a 0..96 grid scaled to the requested pixel size.
 */
object NavGlyphs {

    const val TEAL = 0xFF14857A.toInt() // ui.theme.VelaTeal; also the notification accent

    /**
     * The same picture the turn card shows: the in-app [ImageVector] for [type] (the drawn
     * roundabout, with its exit direction, when [roundabout] is known), rasterized white on
     * [background]. Falls back to the hand-drawn set below if a vector cannot be read.
     */
    fun bitmap(type: ManeuverType, sizePx: Int, background: Int = TEAL, roundabout: RoundaboutGeometry? = null): Bitmap =
        runCatching { vectorBitmap(type, sizePx, background, roundabout) }.getOrNull()
            ?: drawnBitmap(type, sizePx, background)

    private fun vectorBitmap(type: ManeuverType, sizePx: Int, background: Int, roundabout: RoundaboutGeometry?): Bitmap {
        val vector = if (isRoundabout(type)) roundaboutGlyph(roundabout) else maneuverIcon(type)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background }
        val r = sizePx * 0.22f
        c.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), r, r, bg)
        val inset = sizePx * 0.10f
        c.translate(inset, inset)
        val scale = (sizePx - 2 * inset) / vector.viewportWidth
        c.scale(scale, scale)
        drawGroup(c, vector.root)
        return bmp
    }

    private fun drawGroup(c: Canvas, g: VectorGroup) {
        c.save()
        c.translate(g.translationX + g.pivotX, g.translationY + g.pivotY)
        c.rotate(g.rotation)
        c.scale(g.scaleX, g.scaleY)
        c.translate(-g.pivotX, -g.pivotY)
        for (node in g) {
            when (node) {
                is VectorGroup -> drawGroup(c, node)
                is VectorPath -> drawPath(c, node)
                else -> Unit
            }
        }
        c.restore()
    }

    private fun drawPath(c: Canvas, n: VectorPath) {
        val path = n.pathData.toPath().asAndroidPath()
        path.fillType = if (n.pathFillType == PathFillType.EvenOdd) Path.FillType.EVEN_ODD else Path.FillType.WINDING
        if (n.fill != null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                alpha = (n.fillAlpha * 255f).toInt().coerceIn(0, 255)
                style = Paint.Style.FILL
            }
            c.drawPath(path, p)
        }
        if (n.stroke != null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                alpha = (n.strokeAlpha * 255f).toInt().coerceIn(0, 255)
                style = Paint.Style.STROKE
                strokeWidth = n.strokeLineWidth
                strokeMiter = n.strokeLineMiter
                strokeCap = when (n.strokeLineCap) {
                    StrokeCap.Round -> Paint.Cap.ROUND
                    StrokeCap.Square -> Paint.Cap.SQUARE
                    else -> Paint.Cap.BUTT
                }
                strokeJoin = when (n.strokeLineJoin) {
                    StrokeJoin.Round -> Paint.Join.ROUND
                    StrokeJoin.Bevel -> Paint.Join.BEVEL
                    else -> Paint.Join.MITER
                }
            }
            c.drawPath(path, p)
        }
    }

    private fun drawnBitmap(type: ManeuverType, sizePx: Int, background: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background }
        val r = sizePx * 0.22f
        c.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), r, r, bg)
        val s = sizePx / 96f // glyph coordinate space
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 8f * s
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }

        // Left-hand variants are the right-hand paths mirrored around the vertical axis.
        val glyph = maneuverGlyph(type)
        val mirrored = glyph == ManeuverGlyph.LEFT || glyph == ManeuverGlyph.SLIGHT_LEFT || glyph == ManeuverGlyph.SHARP_LEFT
        if (mirrored) {
            c.save()
            c.scale(-1f, 1f, sizePx / 2f, sizePx / 2f)
        }

        when (glyph) {
            ManeuverGlyph.LEFT, ManeuverGlyph.RIGHT -> {
                val p = Path().apply {
                    moveTo(38f * s, 76f * s)
                    lineTo(38f * s, 46f * s)
                    quadTo(38f * s, 34f * s, 50f * s, 34f * s)
                    lineTo(64f * s, 34f * s)
                }
                c.drawPath(p, stroke)
                c.drawPath(arrowHead(64f, 34f, 90f, s), fill)
            }
            // Ramps, forks and keeps too: only the branch the driver takes is drawn.
            ManeuverGlyph.SLIGHT_LEFT, ManeuverGlyph.SLIGHT_RIGHT -> {
                val p = Path().apply {
                    moveTo(44f * s, 78f * s)
                    lineTo(44f * s, 58f * s)
                    lineTo(58f * s, 34f * s)
                }
                c.drawPath(p, stroke)
                c.drawPath(arrowHead(58f, 34f, 30f, s), fill)
            }
            ManeuverGlyph.SHARP_LEFT, ManeuverGlyph.SHARP_RIGHT -> {
                val p = Path().apply {
                    moveTo(40f * s, 78f * s)
                    lineTo(40f * s, 42f * s)
                    lineTo(62f * s, 60f * s)
                }
                c.drawPath(p, stroke)
                c.drawPath(arrowHead(62f, 60f, 140f, s), fill)
            }
            ManeuverGlyph.UTURN -> {
                val p = Path().apply {
                    moveTo(60f * s, 76f * s)
                    lineTo(60f * s, 42f * s)
                    quadTo(60f * s, 26f * s, 47f * s, 26f * s)
                    quadTo(34f * s, 26f * s, 34f * s, 42f * s)
                    lineTo(34f * s, 58f * s)
                }
                c.drawPath(p, stroke)
                c.drawPath(arrowHead(34f, 58f, 180f, s), fill)
            }
            ManeuverGlyph.MERGE -> {
                val left = Path().apply {
                    moveTo(32f * s, 78f * s)
                    quadTo(48f * s, 60f * s, 48f * s, 44f * s)
                    lineTo(48f * s, 26f * s)
                }
                val right = Path().apply {
                    moveTo(64f * s, 78f * s)
                    quadTo(48f * s, 60f * s, 48f * s, 44f * s)
                }
                c.drawPath(left, stroke)
                c.drawPath(right, stroke)
                c.drawPath(arrowHead(48f, 26f, 0f, s), fill)
            }
            ManeuverGlyph.ROUNDABOUT -> {
                c.drawCircle(48f * s, 52f * s, 15f * s, stroke)
                c.drawLine(48f * s, 37f * s, 48f * s, 22f * s, stroke)
                c.drawPath(arrowHead(48f, 22f, 0f, s), fill)
            }
            ManeuverGlyph.FLAG -> {
                // Destination flag: pole + pennant.
                c.drawLine(38f * s, 76f * s, 38f * s, 22f * s, stroke)
                val pennant = Path().apply {
                    moveTo(38f * s, 24f * s)
                    lineTo(66f * s, 32f * s)
                    lineTo(38f * s, 42f * s)
                    close()
                }
                c.drawPath(pennant, fill)
            }
            ManeuverGlyph.ORIGIN, ManeuverGlyph.STRAIGHT, ManeuverGlyph.UNKNOWN -> { // straight-ahead arrow
                c.drawLine(48f * s, 78f * s, 48f * s, 30f * s, stroke)
                c.drawPath(arrowHead(48f, 30f, 0f, s), fill)
            }
        }
        if (mirrored) c.restore()
        return bmp
    }

    /** A filled triangular arrowhead at ([x],[y]) pointing along [angleDeg] (0 = up, 90 = right). */
    private fun arrowHead(x: Float, y: Float, angleDeg: Float, s: Float): Path {
        val len = 14f
        val half = 9f
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = Math.sin(rad).toFloat()
        val dy = -Math.cos(rad).toFloat()
        val px = -dy // perpendicular
        val py = dx
        val tipX = (x + dx * len * 0.6f) * s
        val tipY = (y + dy * len * 0.6f) * s
        val baseX = x - dx * len * 0.4f
        val baseY = y - dy * len * 0.4f
        return Path().apply {
            moveTo(tipX, tipY)
            lineTo((baseX + px * half) * s, (baseY + py * half) * s)
            lineTo((baseX - px * half) * s, (baseY - py * half) * s)
            close()
        }
    }
}
