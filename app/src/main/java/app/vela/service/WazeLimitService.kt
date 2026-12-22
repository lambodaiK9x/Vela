package app.vela.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import app.vela.R
import app.vela.data.WazeMod
import app.vela.ui.WazeAlertText

/**
 * The limit Waze Mod shares, as a status bar icon, so it stays in view while another app is in
 * front. Its own foreground service because the phone screen lets go of Waze Mod when it stops.
 * Ends from its notification, with the switches, or after [IDLE_MS] with no data, or when Vela is swiped out of the recents.
 */
class WazeLimitService : Service() {
    private data class State(val limit: Int, val over: Boolean, val alert: String?)

    private val main = Handler(Looper.getMainLooper())
    private var shown: State? = null
    private var lastData = 0L

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (WazeMod.data.value != null) lastData = now
            // The drive's own card carries the limit while a route runs: one notification.
            if (now - lastData > IDLE_MS || NavigationService.driving) return stopSelf()
            val state = read()
            if (state != shown) {
                shown = state
                manager().notify(ID, build(state))
            }
            main.postDelayed(this, 1000)
        }
    }

    override fun getResources(): android.content.res.Resources = app.vela.ui.AppLocale.appResources ?: super.getResources()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Default importance so the icon is not tucked away as a silent one; no sound.
        val channel = NotificationChannel(CHANNEL, getString(R.string.wazemod_bar_channel), NotificationManager.IMPORTANCE_DEFAULT)
        channel.setSound(null, null)
        channel.enableVibration(false)
        channel.setShowBadge(false)
        manager().createNotificationChannel(channel)
        WazeMod.acquire()
        main.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        lastData = SystemClock.elapsedRealtime()
        val state = read().also { shown = it }
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID, build(state), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID, build(state))
        }
        return START_NOT_STICKY
    }

    // Vela swiped out of the recents: the icon goes with it. Opening Vela again brings it back.
    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        main.removeCallbacks(tick)
        WazeMod.release()
        super.onDestroy()
    }

    private fun manager() = getSystemService(NotificationManager::class.java)

    private fun read(): State {
        val d = WazeMod.data.value
        return State(d?.limitKmh ?: 0, d?.overspeed == true, d?.alerts?.firstOrNull()?.let(WazeAlertText::line))
    }

    private fun build(s: State): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, WazeLimitService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)
            ?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val number = if (s.limit > 0) s.limit.toString() else "--"
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(Icon.createWithBitmap(sign(number, s.over)))
            .setContentTitle(
                if (s.limit > 0) getString(R.string.wazemod_bar_limit, s.limit) else getString(R.string.wazemod_bar_waiting),
            )
            .setContentText(s.alert)
            .setContentIntent(open)
            .setDeleteIntent(stop)
            .addAction(Notification.Action.Builder(null, getString(R.string.wazemod_bar_hide), stop).build())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (Build.VERSION.SDK_INT >= 36) {
            // Android 16 Live Update: a status bar chip with the number as text.
            builder.setShortCriticalText(number)
            builder.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        }
        return builder.build()
    }

    companion object {
    // The system keeps only the alpha of a small icon: a ring around the number, or, over the
    // limit, a solid disc with the number cut out.
    fun sign(number: String, over: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        if (over) {
            canvas.drawCircle(48f, 48f, 48f, paint)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            canvas.drawCircle(48f, 48f, 44f, paint)
            paint.style = Paint.Style.FILL
        }
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        paint.textSize = if (number.length >= 3) 48f else 62f
        if (over) paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        canvas.drawText(number, 48f, 48f - (paint.ascent() + paint.descent()) / 2f, paint)
        return bitmap
    }

        /** Start or stop to match the two switches. Call from a visible screen. */
        fun sync(context: Context) {
            val intent = Intent(context, WazeLimitService::class.java)
            if (WazeMod.on.value && WazeMod.statusBar.value && !NavigationService.driving) {
                runCatching { context.startForegroundService(intent) }
            } else {
                context.stopService(intent)
            }
        }

        private const val STOP = "app.vela.action.STOP_WAZE_LIMIT"
        private const val CHANNEL = "waze_limit"
        private const val ID = 4711
        private const val IDLE_MS = 2 * 60_000L
    }
}
