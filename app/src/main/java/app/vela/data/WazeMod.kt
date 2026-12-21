package app.vela.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import com.wazemod.api.IWazeModData
import com.wazemod.api.IWazeModListener

/**
 * Road data read from the Waze Mod app on this phone (its Data API, V14+): the posted limit and
 * the alerts ahead. Off by default. Vela sends nothing, and Waze Mod shares only after the user
 * grants access there. All state changes happen on the main thread.
 */
object WazeMod {
    enum class Status { OFF, MISSING, CONNECTING, NEEDS_ACCESS, CONNECTED }
    data class Alert(val type: Int, val distanceM: Int, val value: Int, val delayMin: Int)
    data class Data(val limitKmh: Int, val overspeed: Boolean, val alerts: List<Alert>)

    val on = mutableStateOf(false)
    val status = mutableStateOf(Status.OFF)
    val data = mutableStateOf<Data?>(null)
    val statusBar = mutableStateOf(false)

    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { data.value = null }
    private var app: Context? = null
    private var users = 0
    private var bound = false
    private var api: IWazeModData? = null

    fun init(context: Context) {
        app = context.applicationContext
        on.value = prefs(context).getBoolean(KEY, false)
        statusBar.value = prefs(context).getBoolean(KEY_BAR, false)
    }

    fun set(context: Context, value: Boolean) {
        on.value = value
        prefs(context).edit().putBoolean(KEY, value).apply()
        reconnect()
    }

    /** The status bar icon (service/WazeLimitService.kt). */
    fun setStatusBar(context: Context, value: Boolean) {
        statusBar.value = value
        prefs(context).edit().putBoolean(KEY_BAR, value).apply()
    }

    /** The phone screen or a car session wants data. Pair with [release]. */
    fun acquire() { if (++users == 1) connect() }
    fun release() { if (users > 0 && --users == 0) disconnect() }
    fun reconnect() { disconnect(); if (users > 0) connect() }

    fun limitKmh(): Double? = data.value?.limitKmh?.takeIf { it > 0 }?.toDouble()

    /** Waze Mod's own permission screen. Must be started for a result. */
    fun accessIntent(context: Context): Intent? {
        val pkg = service(context)?.packageName ?: return null
        return Intent(ACTION_ACCESS).setPackage(pkg).takeIf { it.resolveActivity(context.packageManager) != null }
    }

    // Only known packages: any app may declare the action and feed made-up alerts.
    private fun service(c: Context) = c.packageManager.queryIntentServices(Intent(ACTION_BIND), 0)
        .map { it.serviceInfo }
        .filter { it.packageName in PACKAGES }
        .minByOrNull { PACKAGES.indexOf(it.packageName) }

    private fun connect() {
        val c = app ?: return
        if (!on.value) return
        val s = service(c) ?: run { status.value = Status.MISSING; return }
        status.value = Status.CONNECTING
        bound = true
        val intent = Intent(ACTION_BIND).setClassName(s.packageName, s.name)
        val ok = runCatching { c.bindService(intent, connection, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!ok) { disconnect(); status.value = Status.NEEDS_ACCESS }
    }

    private fun disconnect() {
        runCatching { api?.unregisterListener(listener) }
        api = null
        if (bound) runCatching { app?.unbindService(connection) }
        bound = false
        main.removeCallbacks(expire)
        data.value = null
        status.value = Status.OFF
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val s = IWazeModData.Stub.asInterface(binder)
            try {
                if (s.apiVersion < 1) { disconnect(); status.value = Status.MISSING; return }
                api = s
                s.registerListener(listener)
                status.value = Status.CONNECTED
                accept(s.snapshot)
            } catch (e: SecurityException) {
                disconnect(); status.value = Status.NEEDS_ACCESS
            } catch (e: Exception) {
                disconnect()
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            api = null
            data.value = null
            status.value = Status.CONNECTING
        }

        override fun onBindingDied(name: ComponentName) = reconnect()
    }

    private val listener = object : IWazeModListener.Stub() {
        override fun onUpdate(snapshot: Bundle?) = accept(snapshot)
        override fun onRevoked() {
            main.post { disconnect(); status.value = Status.NEEDS_ACCESS }
        }
    }

    private fun accept(bundle: Bundle?) {
        val parsed = runCatching { parse(bundle!!) }.getOrNull() ?: return
        main.post {
            if (api == null) return@post
            data.value = parsed
            // A silent source must not leave an old camera on screen.
            main.removeCallbacks(expire)
            main.postDelayed(expire, STALE_MS)
        }
    }

    @Suppress("DEPRECATION")
    private fun parse(b: Bundle): Data {
        b.classLoader = javaClass.classLoader
        val alerts = b.getParcelableArray("alerts")?.filterIsInstance<Bundle>().orEmpty()
            .map { Alert(it.getInt("type"), it.getInt("distance_m"), it.getInt("value"), it.getInt("jam_delay_min")) }
            .filter { it.type > 0 && it.distanceM >= 0 }
            .sortedBy { it.distanceM }
        return Data(b.getInt("speed_limit"), b.getBoolean("overspeed"), alerts)
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)

    private val PACKAGES = listOf("com.chisadin.wazemod", "com.waze", "com.chisadin.linhtinh")
    private const val ACTION_BIND = "com.wazemod.api.action.BIND"
    private const val ACTION_ACCESS = "com.wazemod.api.action.REQUEST_ACCESS"
    private const val KEY = "waze_mod_alerts"
    private const val KEY_BAR = "waze_mod_status_bar"
    private const val STALE_MS = 10_000L
}
