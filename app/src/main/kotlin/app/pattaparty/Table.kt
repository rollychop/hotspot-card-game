package app.pattaparty

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import lastcard.GameServer

/** The game server inside this app. It outlives the screen, so turning or reloading the page never ends a game. */
object Table {
    private var server: GameServer? = null
    private val main = Handler(Looper.getMainLooper())

    @Synchronized fun open(context: Context): GameServer = server ?: run {
        val app = context.applicationContext
        val nearby = Nearby(app)
        lateinit var made: GameServer
        made = GameServer(appName = app.getString(R.string.app_name), onTable = { host ->
            main.post {
                val service = Intent(app, HostService::class.java)
                if (host != null) {
                    // Android refuses this when the app is in the background; the game still runs without it.
                    runCatching { app.startForegroundService(service) }
                    nearby.announce(host, made.port)
                } else {
                    app.stopService(service)
                    nearby.hide()
                }
            }
        }, onError = Reports::problem)
        made.start()
        made.also { server = it }
    }

    @Synchronized fun shut() {
        server?.stop()
        server = null
    }
}
