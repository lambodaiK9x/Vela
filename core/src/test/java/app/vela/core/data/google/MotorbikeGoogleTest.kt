package app.vela.core.data.google

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.vela.core.config.CalibrationStore
import app.vela.core.config.JsTransforms
import app.vela.core.data.RouteEngine
import app.vela.core.data.RoutingPrefs
import app.vela.core.data.naming.HybridRoute
import app.vela.core.data.naming.MotorbikeLine
import app.vela.core.diag.DiagLog
import app.vela.core.model.LatLng
import app.vela.core.model.ManeuverType
import app.vela.core.model.Route
import app.vela.core.model.RouteSource
import app.vela.core.model.TravelMode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Collections

/**
 * A motorbike trip: Google's two-wheeler line with the steps the open matcher reads off it, the open
 * router's own route when Google gives none or the setting is off. The line goes 1000 m east, 800 m
 * south, 1000 m east, 800 m north; the fake matcher answers with a turn at each corner of the shape it is sent.
 */
class MotorbikeGoogleTest {
    private val lat0 = 10.7629
    private val lng0 = 106.6573
    private val mPerDegLng = 111_320.0 * Math.cos(Math.toRadians(lat0))
    private fun pt(e: Double, n: Double) = LatLng(lat0 + n / 111_320.0, lng0 + e / mPerDegLng)
    private val line = (0..50).map { pt(it * 20.0, 0.0) } + (1..40).map { pt(1000.0, -it * 20.0) } +
        (1..50).map { pt(1000.0 + it * 20.0, -800.0) } + (1..40).map { pt(2000.0, -800.0 + it * 20.0) }
    private val other = (0..100).map { pt(it * 20.0, 0.0) }
    private val origin = line.first()
    private val destination = line.last()

    private fun arr(size: Int, vararg at: Pair<Int, String>): String {
        val m = at.toMap()
        return (0 until size).joinToString(",", "[", "]") { m[it] ?: "null" }
    }

    private fun geometry(l: List<LatLng>): String {
        var la = 0L; var ln = 0L
        val dLat = l.map { p -> val v = Math.round(p.lat * 1e7); (v - la).also { la = v } }
        val dLng = l.map { p -> val v = Math.round(p.lng * 1e7); (v - ln).also { ln = v } }
        return "[[${dLat.joinToString(",")}],[${dLng.joinToString(",")}]]"
    }

    private fun googleReply(): String {
        fun summary(m: Int, typ: Int, traffic: Int) = arr(11, 2 to "[$m]", 3 to "[$typ]", 10 to "[[$traffic,\"now\"]]")
        val routes = listOf(arr(8, 0 to summary(3600, 500, 590)), arr(8, 0 to summary(2000, 540, 640)))
        return "[" + arr(8, 1 to routes.joinToString(",", "[", "]"), 7 to "[${geometry(line)},${geometry(other)}]") + "]"
    }

    private fun heading(a: LatLng, b: LatLng) = Math.toDegrees(Math.atan2((b.lng - a.lng) * mPerDegLng, (b.lat - a.lat) * 111_320.0))
    private fun meters(a: LatLng, b: LatLng) = Math.hypot((b.lng - a.lng) * mPerDegLng, (b.lat - a.lat) * 111_320.0)
    /** The street under a piece from [a] to [b]. */
    private fun street(a: LatLng, b: LatLng): String {
        val h = heading(a, b)
        return if (h > 135 || h < -135) "Lý Thường Kiệt" else if (kotlin.math.abs(h) < 45) "Cao Thắng" else if (a.lat < lat0 - 0.003) "3 Tháng 2" else "Lữ Gia"
    }
    /** Where [l] runs straight, as index ranges. */
    private fun runs(l: List<LatLng>): List<IntRange> {
        val out = ArrayList<IntRange>(); var from = 0
        for (i in 1 until l.lastIndex) {
            if (meters(l[i - 1], l[i]) < 0.5 || meters(l[i], l[i + 1]) < 0.5) continue
            val d = (heading(l[i], l[i + 1]) - heading(l[i - 1], l[i]) + 540) % 360 - 180
            if (kotlin.math.abs(d) > 45) { out += from..i; from = i }
        }
        return out + listOf(from..l.lastIndex)
    }

    private fun trip(l: List<LatLng>): String {
        val rs = runs(l)
        val mid = rs.mapIndexed { k, r ->
            val type = if (k == 0) 1 else {
                val p = rs[k - 1]
                val d = (heading(l[r.first], l[r.last]) - heading(l[p.first], l[p.last]) + 540) % 360 - 180
                if (d > 0) 10 else 15
            }
            val m = (r.first until r.last).sumOf { meters(l[it], l[it + 1]) } / 1000
            """{"type":$type,"street_names":["${street(l[r.first], l[r.last])}"],"length":$m,"time":60,"begin_shape_index":${r.first},"end_shape_index":${r.last}}"""
        }
        val end = """{"type":5,"length":0,"time":0,"begin_shape_index":${l.lastIndex},"end_shape_index":${l.lastIndex}}"""
        val shape = PolylineCodec.encode(l, 6).replace("\\", "\\\\")
        return """{"trip":{"legs":[{"shape":"$shape","maneuvers":[${(mid + end).joinToString(",")}]}]}}"""
    }

    private fun attributes(l: List<LatLng>): String {
        val shape = PolylineCodec.encode(l, 6).replace("\\", "\\\\")
        val edges = runs(l).joinToString(",") { r ->
            """{"names":["${street(l[r.first], l[r.last])}"],"length":${(r.first until r.last).sumOf { meters(l[it], l[it + 1]) } / 1000},"begin_shape_index":${r.first}}"""
        }
        return """{"shape":"$shape","edges":[$edges]}"""
    }

    private fun context(dir: File): Context {
        @Suppress("UNCHECKED_CAST")
        val prefs = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java, SharedPreferences.Editor::class.java)) { proxy, m, args ->
            when (m.name) {
                "edit", "putBoolean", "putString", "putInt", "putLong", "putFloat", "putStringSet", "remove", "clear" -> proxy
                "commit", "equals", "contains" -> false
                "getBoolean", "getString", "getInt", "getLong", "getFloat", "getStringSet" -> args?.getOrNull(1)
                "getAll" -> emptyMap<String, Any>()
                "hashCode" -> 0
                else -> null
            }
        } as SharedPreferences
        return object : ContextWrapper(null) {
            override fun getFilesDir() = dir
            override fun getCacheDir() = dir
            override fun getSharedPreferences(name: String?, mode: Int) = prefs
        }
    }

    private val noEngine = object : RouteEngine {
        override fun isReady(mode: TravelMode) = false
        override fun route(origin: LatLng, destination: LatLng, mode: TravelMode, avoidTolls: Boolean, avoidHighways: Boolean, avoidFerries: Boolean, departBearingDeg: Double?, maxMs: Long?) = emptyList<Route>()
    }

    private fun reply(r: Request, code: Int, body: String = ""): Response =
        Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()

    private val asked = Collections.synchronizedList(ArrayList<String>())
    private val googlePb = Collections.synchronizedList(ArrayList<String>())
    private val costings = Collections.synchronizedList(ArrayList<String>())

    private fun source(googleUp: Boolean = true, matcher: (List<LatLng>, Boolean) -> Boolean = { _, _ -> true }, edgesUp: Boolean = true): GoogleMapsDataSource {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val r = chain.request()
            val path = r.url.encodedPath
            asked += path
            fun body(): JsonObject = Json.parseToJsonElement(okio.Buffer().also { r.body!!.writeTo(it) }.readUtf8()).jsonObject
            fun points(o: JsonObject, key: String) = o[key]!!.jsonArray.map { LatLng(it.jsonObject["lat"]!!.jsonPrimitive.double, it.jsonObject["lon"]!!.jsonPrimitive.double) }
            when {
                path == "/maps/preview/directions" -> { googlePb += r.url.queryParameter("pb").orEmpty(); if (googleUp) reply(r, 200, googleReply()) else reply(r, 503) }
                path == "/trace_route" || path == "/trace_attributes" -> {
                    val o = body(); val shape = points(o, "shape")
                    val costing = o["costing"]!!.jsonPrimitive.content
                    costings += costing
                    val loose = o["costing_options"]?.jsonObject?.get(costing)?.jsonObject?.get("ignore_oneways")?.jsonPrimitive?.booleanOrNull == true
                    if (!matcher(shape, loose)) reply(r, 400)
                    else if (path == "/trace_route") reply(r, 200, trip(shape)) else if (edgesUp) reply(r, 200, attributes(shape)) else reply(r, 503)
                }
                path == "/route" -> reply(r, 200, trip(line))
                else -> reply(r, 503)
            }
        }.build()
        val ctx = context(kotlin.io.path.createTempDirectory("vela-motorbike").toFile().apply { deleteOnExit() })
        val store = CalibrationStore(ctx, http)
        return GoogleMapsDataSource(http, GoogleSession(http, store), store, JsTransforms(store), DiagLog(ctx), noEngine)
    }

    private fun GoogleMapsDataSource.ride(urgent: Boolean = false) = runBlocking { directions(origin, destination, TravelMode.MOTORCYCLE, urgent = urgent) }
    private val turns = listOf(ManeuverType.DEPART, ManeuverType.TURN_RIGHT, ManeuverType.TURN_LEFT, ManeuverType.TURN_LEFT, ManeuverType.ARRIVE)
    private val streets = listOf("Lữ Gia", "Lý Thường Kiệt", "3 Tháng 2", "Cao Thắng")

    @After fun reset() { RoutingPrefs.motorbikeGoogle = true }

    @Test fun `google's two-wheeler line carries the open map's steps`() {
        val routes = source().ride()
        assertEquals(2, routes.size)
        val top = routes.first()
        assertTrue(googlePb.single().contains("!1e9!2e3!5e2!6b1!8b1"))
        assertEquals(setOf("motor_scooter"), costings.toSet())
        assertFalse("$asked", asked.any { it == "/route" || "/route/v1/" in it })
        assertEquals(line.size, top.polyline.size)
        assertTrue(top.polyline.zip(line).all { (a, b) -> meters(a, b) < 0.1 })
        assertEquals(590.0, top.durationInTrafficSeconds!!, 1e-6)
        assertEquals(RouteSource.GOOGLE_HYBRID, top.source)
        assertEquals(turns, top.maneuvers.map { it.type })
        assertEquals(streets, top.maneuvers.dropLast(1).map { it.road })
        assertEquals(1000.0, top.maneuvers[0].distanceMeters, 15.0)
        assertEquals(800.0, top.maneuvers[1].distanceMeters, 15.0)
        assertTrue(top.drivable && top.hasRealSteps && !top.namesShort)
        assertNotNull(top.drawPolyline)
    }

    @Test fun `another of google's routes gets its steps when picked`() {
        val source = source()
        val alt = source.ride()[1]
        assertTrue(alt.provisional)
        val named = runBlocking { source.nameRoute(alt, alt.polyline.first(), alt.polyline.last(), TravelMode.MOTORCYCLE) }
        assertTrue(named.drivable && named.hasRealSteps)
        assertEquals(640.0, named.durationInTrafficSeconds!!, 1e-6)
    }

    @Test fun `a line refused whole is matched in pieces and loses no turn`() {
        val top = source(matcher = { shape, _ -> shape.zipWithNext { a, b -> meters(a, b) }.sum() < 3000.0 }).ride().first()
        assertEquals(turns, top.maneuvers.map { it.type })
        assertEquals(streets, top.maneuvers.dropLast(1).map { it.road })
        assertFalse(top.namesShort)
    }

    @Test fun `a street ridden against its one-way is matched as ridden`() {
        val top = source(matcher = { _, loose -> loose }).ride().first()
        assertEquals(streets, top.maneuvers.dropLast(1).map { it.road })
    }

    @Test fun `street names stand when the edges do not come back`() {
        assertEquals(streets, source(edgesUp = false).ride().first().maneuvers.dropLast(1).map { it.road })
    }

    @Test fun `with the matcher out the line's own corners are said`() {
        for (urgent in listOf(false, true)) {
            val top = source(matcher = { _, _ -> false }).ride(urgent).first()
            assertEquals(turns, top.maneuvers.map { it.type })
            assertTrue(top.drivable && top.namesShort)
            assertEquals(590.0, top.durationInTrafficSeconds!!, 1e-6)
        }
    }

    @Test fun `with google silent the open router's route is taken`() {
        val top = source(googleUp = false).ride().first()
        assertEquals(RouteSource.VALHALLA, top.source)
        assertTrue("/route" in asked)
    }

    @Test fun `with the setting off google is not asked`() {
        RoutingPrefs.motorbikeGoogle = false
        assertEquals(RouteSource.VALHALLA, source().ride().single().source)
        assertTrue("$asked", asked.none { it == "/maps/preview/directions" })
    }

    @Test fun `the motorbike chip shows google's two-wheeler time`() {
        assertEquals(590.0, runBlocking { source().driveEta(origin, destination, mode = TravelMode.MOTORCYCLE) }!!, 1e-6)
        assertTrue(googlePb.single().contains("!1e9"))
        assertTrue(asked.none { it.startsWith("/trace") })
    }

    @Test fun `pieces cover the line end to end and are cut on straight road`() {
        val total = HybridRoute.lengthOf(line)
        for (n in 2..6) {
            val cut = MotorbikeLine.cut(line, n)
            assertEquals(n, cut.size)
            assertEquals(0.0, cut.first().fromM, 0.0)
            assertEquals(total, cut.last().toM, 0.0)
            cut.zipWithNext { a, b -> assertEquals(a.toM, b.fromM, 0.0) }
            for (c in cut.dropLast(1)) for (corner in listOf(1000.0, 1800.0, 2800.0))
                assertTrue("cut at ${c.toM} of $n", kotlin.math.abs(c.toM - corner) > 40.0)
        }
    }
}
