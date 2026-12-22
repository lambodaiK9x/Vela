package app.vela.core.data

import app.vela.core.model.LatLng
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.content
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The request [ValhallaRouter] sends for a motorbike trip: the motor_scooter profile and the two settings. */
class ValhallaMotorbikeTest {
    private val a = LatLng(10.78, 106.70)
    private val b = LatLng(10.79, 106.71)
    private val c = LatLng(10.80, 106.72)

    private fun body(points: List<LatLng>, alternates: Boolean = false, motorbike: Boolean = true, heading: Double? = null, top: Int = 45, primary: Double = 0.5): JsonObject =
        Json.parseToJsonElement(ValhallaRouter.requestJson(points, alternates, motorbike, heading, top, primary)).jsonObject

    private fun options(o: JsonObject, costing: String) = o["costing_options"]!!.jsonObject[costing]!!.jsonObject

    @Test
    fun `a motorbike trip is asked on the motor scooter profile with the two settings`() {
        val o = body(listOf(a, b), top = 60, primary = 0.8)
        assertEquals("motor_scooter", o["costing"]!!.jsonPrimitive.content)
        val opts = options(o, "motor_scooter")
        assertEquals(60, opts["top_speed"]!!.jsonPrimitive.intOrNull)
        assertEquals(0.8, opts["use_primary"]!!.jsonPrimitive.doubleOrNull!!, 1e-9)
        assertNull(opts["use_highways"])
        assertNull(opts["use_trails"])
    }

    @Test
    fun `the settings the app holds are used when none is given`() {
        val keepTop = RoutingPrefs.motorbikeTopKph
        val keepPrimary = RoutingPrefs.motorbikePrimary
        try {
            RoutingPrefs.motorbikeTopKph = 55
            RoutingPrefs.motorbikePrimary = 0.2
            val o = Json.parseToJsonElement(ValhallaRouter.requestJson(listOf(a, b), false, true, null)).jsonObject
            val opts = options(o, "motor_scooter")
            assertEquals(55, opts["top_speed"]!!.jsonPrimitive.intOrNull)
            assertEquals(0.2, opts["use_primary"]!!.jsonPrimitive.doubleOrNull!!, 1e-9)
        } finally {
            RoutingPrefs.motorbikeTopKph = keepTop
            RoutingPrefs.motorbikePrimary = keepPrimary
        }
    }

    @Test
    fun `the defaults are the ones chosen on the Valhalla page`() {
        assertEquals(70, RoutingPrefs.MOTORBIKE_TOP_KPH_DEFAULT)
        assertEquals(1.0, RoutingPrefs.MOTORBIKE_PRIMARY_DEFAULT, 0.0)
        val opts = options(body(listOf(a, b)), "motor_scooter")
        assertEquals(1.0, opts["use_hills"]!!.jsonPrimitive.doubleOrNull!!, 1e-9)
        assertEquals(0.5, opts["use_living_streets"]!!.jsonPrimitive.doubleOrNull!!, 1e-9)
    }

    @Test
    fun `a value the profile would refuse is brought inside what it accepts`() {
        assertEquals(20 to 1.0, ValhallaRouter.scooterOptions(5, 2.0))
        assertEquals(120 to 0.0, ValhallaRouter.scooterOptions(500, -1.0))
        assertEquals(60 to 0.5, ValhallaRouter.scooterOptions(60, Double.NaN))
        assertEquals(45 to 0.5, ValhallaRouter.scooterOptions(45, 0.5))
    }

    @Test
    fun `a bike trip still goes to the bicycle profile`() {
        val o = body(listOf(a, b), motorbike = false)
        assertEquals("bicycle", o["costing"]!!.jsonPrimitive.content)
        val opts = options(o, "bicycle")
        assertEquals("Hybrid", opts["bicycle_type"]!!.jsonPrimitive.content)
        assertNull(opts["top_speed"])
    }

    @Test
    fun `stops are passed through, alternates only for a plain trip, a reroute sets off the way the rider goes`() {
        val three = body(listOf(a, b, c), alternates = true, heading = 450.0)
        val locs = three["locations"]!!.jsonArray.map { it.jsonObject }
        assertNull(locs[0]["type"])
        assertEquals("through", locs[1]["type"]!!.jsonPrimitive.content)
        assertNull(three["alternates"])
        assertEquals(90, locs[0]["heading"]!!.jsonPrimitive.intOrNull)
        assertNotNull(locs[0]["heading_tolerance"])
        assertEquals(2, body(listOf(a, b), alternates = true)["alternates"]!!.jsonPrimitive.intOrNull)
        assertFalse(body(listOf(a, b), alternates = false).containsKey("alternates"))
    }
}
