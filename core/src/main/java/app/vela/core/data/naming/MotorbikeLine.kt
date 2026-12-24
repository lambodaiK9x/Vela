package app.vela.core.data.naming

import app.vela.core.model.LatLng
import app.vela.core.model.Maneuver
import app.vela.core.model.Route
import kotlin.math.abs

/**
 * A motorbike trip on Google's two-wheeler line with the open map's steps. Google's line is the way
 * to go; the steps come from matching that line to the road network, whole or in pieces ([cut]),
 * and are put on it by [HybridRoute.stitch] with every meter of the line inside a stretch.
 */
object MotorbikeLine {
    /** How far a cut may move from its even place to find straight road, and how far around it the
     *  road has to be straight. */
    private const val SEEK_M = 250.0
    private const val CLEAR_M = 60.0
    private const val STEP_M = 10.0

    /**
     * [line] as [parts] pieces of about the same length that meet end to end and cover all of it.
     * Each cut sits where the line is straightest near its even place: a piece that began or ended
     * at a corner would read that turn as its start, and it would not be said.
     */
    fun cut(line: List<LatLng>, parts: Int): List<HybridRoute.Stretch> {
        val total = HybridRoute.lengthOf(line)
        if (parts < 2 || total <= 0.0) return listOf(HybridRoute.Stretch(0.0, total))
        val cum = app.vela.core.nav.RouteProjection.cumulative(line)
        val each = total / parts
        fun bendNear(at: Double): Double {
            var most = 0.0
            var o = -CLEAR_M
            while (o <= CLEAR_M) {
                val x = at + o
                if (x in 0.0..total) most = maxOf(most, abs(app.vela.core.nav.StepAudit.bendAt(line, cum, x)))
                o += STEP_M
            }
            return most
        }
        val reach = minOf(SEEK_M, each / 3)
        val cuts = (1 until parts).map { i ->
            var best = i * each; var bestBend = bendNear(best)
            var o = STEP_M
            while (o <= reach) {
                for (x in listOf(i * each - o, i * each + o)) bendNear(x).let { if (it < bestBend - 1.0) { best = x; bestBend = it } }
                o += STEP_M
            }
            best
        }
        val ends = listOf(0.0) + cuts + total
        return ends.zipWithNext { a, b -> HybridRoute.Stretch(a, b) }
    }

    /**
     * Google's route [g] with the steps of [named], each piece's own from start to end, its first a
     * departure and its last an arrival. [untrusted] is where a match is off the line: its steps
     * there are left out and the line's own corners are said bare. [shapes] are the matched roads of
     * the pieces that follow the line throughout, for the line to draw. Google's line, distance,
     * times and traffic are kept. Null when the steps could not be placed.
     */
    fun build(
        g: Route, named: List<Pair<HybridRoute.Stretch, List<Maneuver>>>,
        untrusted: List<HybridRoute.Stretch> = emptyList(), shapes: Map<HybridRoute.Stretch, List<LatLng>> = emptyMap(),
    ): Route? = HybridRoute.stitch(g, g, named, untrusted)
        ?.let { it.copy(drawPolyline = HybridRoute.drawLine(g.polyline, g.polyline, named.map { n -> n.first }, shapes)) }
}
