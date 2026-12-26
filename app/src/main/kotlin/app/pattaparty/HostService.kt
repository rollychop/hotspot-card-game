package app.pattaparty

import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager

/** Runs only while a table is open to friends, so the game survives a look at hotspot settings or a locked screen. */
class HostService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android ends the app if a service it was asked to start never gets this far, even when the table has closed meanwhile.
        Notices.open(this)
        Notices.start(this)
        running = this
        if (!wanted) { stopSelf(); return START_NOT_STICKY }
        if (wifi == null) {
            @Suppress("DEPRECATION")
            wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "pattaparty:host").apply { acquire() }
        }
        stayAwake()
        return START_NOT_STICKY
    }

    /** Every change at the table starts the four hours again, so only a forgotten table lets the phone sleep. */
    private fun stayAwake() {
        val w = wake ?: getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pattaparty:host")
            .apply { setReferenceCounted(false) }.also { wake = it }
        w.acquire(4 * 60 * 60 * 1000L)
    }

    /** Swiping the app away closes the table. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        Table.shut()
        stopSelf()
    }

    override fun onDestroy() {
        if (running === this) running = null
        wake?.takeIf { it.isHeld }?.release()
        wifi?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    /** All of this runs on the main thread. */
    companion object {
        private var running: HostService? = null
        private var wanted = false

        fun open(app: Context) {
            wanted = true
            // Android refuses this when the app is in the background; the game still runs without it.
            if (running == null) runCatching { app.startForegroundService(Intent(app, HostService::class.java)) }
        }

        /** Stopping a service that is still starting would crash the app. That one sees [wanted] and stops by itself. */
        fun close() {
            wanted = false
            running?.stopSelf()
            running = null
        }

        fun refresh() {
            if (!wanted) return
            running?.let { it.stayAwake(); Notices.update() }
        }
    }
}
