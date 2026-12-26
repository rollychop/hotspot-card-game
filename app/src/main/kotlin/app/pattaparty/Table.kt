package app.pattaparty

import android.content.Context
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
        val opening = Runnable { HostService.open(app) }
        Notices.open(app)
        lateinit var made: GameServer
        made = GameServer(appName = app.getString(R.string.app_name), onTable = { host ->
            main.post {
                main.removeCallbacks(opening)
                if (host != null) {
                    // Practice and pass and play open a table for a moment too. Those need no service.
                    main.postDelayed(opening, 500)
                    nearby.announce(host, made.port)
                } else {
                    HostService.close()
                    nearby.hide()
                }
            }
        }, onNow = { now -> main.post { Notices.table(now) } }, onError = Reports::problem)
        made.start()
        made.also { server = it }
    }

    @Synchronized fun shut() {
        server?.stop()
        server = null
    }
}
