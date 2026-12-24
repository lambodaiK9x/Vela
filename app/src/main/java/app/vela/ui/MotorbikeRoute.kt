package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import app.vela.core.data.RoutingPrefs

/**
 * The settings of a motorbike route (Settings, Navigation): whose route it is, and the top speed and how willing the
 * rider is to use primary roads, for the open router's motor_scooter profile. Mirrors into
 * [RoutingPrefs.motorbikeTopKph] and [RoutingPrefs.motorbikePrimary], which every motorbike
 * request reads, reroutes included, so a change applies to the next route without a restart.
 */
object MotorbikeRoute {
    /** The top speeds offered, km/h. 45 is the profile's own default. */
    val SPEEDS = listOf(45, 50, 55, 60, 65, 70)

    /** The primary-road settings offered: avoid them, in between, prefer them. */
    const val PRIMARY_LESS = 0.2
    const val PRIMARY_NORMAL = 0.5
    const val PRIMARY_MORE = 1.0

    /** Hills: avoid, normal, do not mind. Living streets: avoid, normal, prefer. */
    val HILLS = listOf(0.0, 0.5, 1.0)
    val LIVING = listOf(0.1, 0.5, 1.0)

    val topKph = mutableStateOf(RoutingPrefs.MOTORBIKE_TOP_KPH_DEFAULT)
    val primary = mutableStateOf(RoutingPrefs.MOTORBIKE_PRIMARY_DEFAULT)

    val hills = mutableStateOf(RoutingPrefs.MOTORBIKE_HILLS_DEFAULT)
    val living = mutableStateOf(RoutingPrefs.MOTORBIKE_LIVING_DEFAULT)

    /** Google's two-wheeler route with the open map's steps ([RoutingPrefs.motorbikeGoogle]), on by
     *  default. Off: the open router's own route, which the settings below tune. */
    val google = mutableStateOf(true)

    fun setGoogle(context: Context, value: Boolean) {
        google.value = value
        mirror()
        prefs(context).edit().putBoolean(KEY_GOOGLE, value).apply()
    }

    fun init(context: Context) {
        val p = prefs(context)
        google.value = p.getBoolean(KEY_GOOGLE, true)
        topKph.value = p.getInt(KEY_TOP, RoutingPrefs.MOTORBIKE_TOP_KPH_DEFAULT).coerceIn(20, 120)
        primary.value = hundredths(p.getFloat(KEY_PRIMARY, RoutingPrefs.MOTORBIKE_PRIMARY_DEFAULT.toFloat()).toDouble())
        // "Prefer main roads" was 0.8 in the earlier version of this patch.
        if (primary.value == 0.8) primary.value = PRIMARY_MORE
        hills.value = hundredths(p.getFloat(KEY_HILLS, RoutingPrefs.MOTORBIKE_HILLS_DEFAULT.toFloat()).toDouble())
        living.value = hundredths(p.getFloat(KEY_LIVING, RoutingPrefs.MOTORBIKE_LIVING_DEFAULT.toFloat()).toDouble())
        mirror()
    }

    fun setHills(context: Context, value: Double) {
        hills.value = hundredths(value)
        mirror()
        prefs(context).edit().putFloat(KEY_HILLS, hills.value.toFloat()).apply()
    }

    fun setLiving(context: Context, value: Double) {
        living.value = hundredths(value)
        mirror()
        prefs(context).edit().putFloat(KEY_LIVING, living.value.toFloat()).apply()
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
        RoutingPrefs.motorbikeGoogle = google.value
        RoutingPrefs.motorbikeTopKph = topKph.value
        RoutingPrefs.motorbikePrimary = primary.value
        RoutingPrefs.motorbikeHills = hills.value
        RoutingPrefs.motorbikeLiving = living.value
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)

    private const val KEY_GOOGLE = "motorbike_google"
    private const val KEY_TOP = "motorbike_top_kph"
    private const val KEY_PRIMARY = "motorbike_use_primary"
    private const val KEY_HILLS = "motorbike_use_hills"
    private const val KEY_LIVING = "motorbike_use_living_streets"
}
