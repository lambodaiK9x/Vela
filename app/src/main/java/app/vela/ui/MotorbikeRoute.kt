package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import app.vela.core.data.RoutingPrefs

/**
 * The two settings of a motorbike route (Settings, Navigation): the top speed and how willing the
 * rider is to use primary roads, for the open router's motor_scooter profile. Mirrors into
 * [RoutingPrefs.motorbikeTopKph] and [RoutingPrefs.motorbikePrimary], which every motorbike
 * request reads, reroutes included, so a change applies to the next route without a restart.
 */
object MotorbikeRoute {
    /** The top speeds offered, km/h. The first is the profile's own default. */
    val SPEEDS = listOf(RoutingPrefs.MOTORBIKE_TOP_KPH_DEFAULT, 50, 55, 60, 65, 70)

    /** The primary-road settings offered: avoid them, the profile's default, prefer them. */
    const val PRIMARY_LESS = 0.2
    const val PRIMARY_MORE = 0.8

    val topKph = mutableStateOf(RoutingPrefs.MOTORBIKE_TOP_KPH_DEFAULT)
    val primary = mutableStateOf(RoutingPrefs.MOTORBIKE_PRIMARY_DEFAULT)

    fun init(context: Context) {
        val p = prefs(context)
        topKph.value = p.getInt(KEY_TOP, RoutingPrefs.MOTORBIKE_TOP_KPH_DEFAULT).coerceIn(20, 120)
        primary.value = hundredths(p.getFloat(KEY_PRIMARY, RoutingPrefs.MOTORBIKE_PRIMARY_DEFAULT.toFloat()).toDouble())
        mirror()
    }

    fun setTopKph(context: Context, kph: Int) {
        topKph.value = kph.coerceIn(20, 120)
        mirror()
        prefs(context).edit().putInt(KEY_TOP, topKph.value).apply()
    }

    fun setPrimary(context: Context, value: Double) {
        primary.value = hundredths(value)
        mirror()
        prefs(context).edit().putFloat(KEY_PRIMARY, primary.value.toFloat()).apply()
    }

    /** [x] between 0 and 1 in whole hundredths, so a stored 0.2f is the 0.2 the choices are compared with. */
    private fun hundredths(x: Double): Double = Math.round(x.coerceIn(0.0, 1.0) * 100.0) / 100.0

    private fun mirror() {
        RoutingPrefs.motorbikeTopKph = topKph.value
        RoutingPrefs.motorbikePrimary = primary.value
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)

    private const val KEY_TOP = "motorbike_top_kph"
    private const val KEY_PRIMARY = "motorbike_use_primary"
}
