package app.pattaparty

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.Build
import lastcard.TableNow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Every notification the app can show. Each kind has its own Android channel, so the phone's settings can change them one by one,
 * and its own switch in the app. The news kinds are push topics, off until somebody turns them on.
 */
enum class Notice(val channel: String, val title: Int, val about: Int, val importance: Int, val topic: String? = null) {
    JOINED("joined", R.string.notice_joined, R.string.notice_joined_about, NotificationManager.IMPORTANCE_DEFAULT),
    TURN("turn", R.string.notice_turn, R.string.notice_turn_about, NotificationManager.IMPORTANCE_HIGH),
    // Topics belong to the whole Firebase project, so their names say which app they are for.
    NEW_GAMES("new_games", R.string.notice_games, R.string.notice_games_about, NotificationManager.IMPORTANCE_DEFAULT, "pattaparty_new_games"),
    UPDATES("updates", R.string.notice_updates, R.string.notice_updates_about, NotificationManager.IMPORTANCE_LOW, "pattaparty_updates"),
}

@SuppressLint("StaticFieldLeak") // only the application context is kept
object Notices {
    const val HOST = "host"
    private const val HOST_ID = 1
    /** After this many missed turns the host has clearly put the phone down, so it stays quiet until they look again. */
    private const val TURN_ALERTS = 2
    private lateinit var app: Context
    private lateinit var manager: NotificationManager
    private lateinit var saved: SharedPreferences

    /** Whether our own screen is showing. There is nothing to notify about what somebody can already see. */
    private var visible = false
    private var last: TableNow? = null
    private val arrived = linkedMapOf<String, String>()
    private var turnAlerts = 0

    fun open(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        manager = app.getSystemService(NotificationManager::class.java)
        saved = app.getSharedPreferences("notices", Context.MODE_PRIVATE)
        manager.createNotificationChannelGroups(listOf(
            NotificationChannelGroup("table", app.getString(R.string.group_table)),
            NotificationChannelGroup("news", app.getString(R.string.group_news)),
        ))
        manager.createNotificationChannels(listOf(channel(HOST, R.string.channel, R.string.channel_about, NotificationManager.IMPORTANCE_LOW, "table")) +
            Notice.entries.map { channel(it.channel, it.title, it.about, it.importance, if (it.topic == null) "table" else "news") })
    }

    private fun channel(id: String, name: Int, about: Int, importance: Int, group: String) =
        NotificationChannel(id, app.getString(name), importance).apply {
            description = app.getString(about)
            this.group = group
            setShowBadge(id != HOST)
        }

    /* ---- settings ---- */
    val allowed get() = manager.areNotificationsEnabled()
    /** Android asks for permission only from version 13 on, and stops showing the question after two refusals. */
    var asked: Boolean
        get() = saved.getBoolean("asked", false)
        set(yes) = saved.edit().putBoolean("asked", yes).apply()

    fun chosen(n: Notice) = saved.getBoolean(n.channel, n.topic == null)
    /** The phone's own settings win over the switch in the app. */
    fun blocked(n: Notice) = manager.getNotificationChannel(n.channel)?.importance == NotificationManager.IMPORTANCE_NONE
    private fun on(n: Notice) = allowed && chosen(n) && !blocked(n)

    fun choose(n: Notice, on: Boolean) {
        saved.edit().putBoolean(n.channel, on).apply()
        if (n.topic != null) Push.follow(app)
        else if (!on) manager.cancel(n.ordinal + 10)
    }

    /** For the settings sheet in the game page. */
    fun describe() = JSONObject().put("allowed", allowed).put("list", JSONArray(
        Notice.entries.filter { it.topic == null || Push.available(app) }.map {
            JSONObject().put("id", it.channel).put("name", app.getString(it.title)).put("text", app.getString(it.about))
                .put("group", app.getString(if (it.topic == null) R.string.group_table else R.string.group_news))
                .put("on", chosen(it) && !blocked(it))
        }
    )).toString()

    /* ---- at the table ---- */
    fun look(now: Boolean) {
        visible = now
        if (!now) return
        arrived.clear()
        turnAlerts = 0
        manager.cancel(Notice.JOINED.ordinal + 10)
        manager.cancel(Notice.TURN.ordinal + 10)
    }

    /** The table changed. Runs on the main thread, in order. */
    fun table(now: TableNow?) {
        val before = last
        last = now
        HostService.refresh()
        val myTurn = now?.hostsTurn == true
        if (!myTurn) manager.cancel(Notice.TURN.ordinal + 10)
        if (now == null) {
            arrived.clear()
            manager.cancel(Notice.JOINED.ordinal + 10)
        }
        if (visible || now == null || before == null) return

        arrived.keys.retainAll(now.guests.keys)
        val fresh = now.guests - before.guests.keys
        if (fresh.isNotEmpty()) {
            arrived += fresh
            val names = names(arrived.values.toList())
            show(Notice.JOINED, app.getString(R.string.joined, names), app.getString(R.string.joined_more, now.guests.size + 1))
        }
        if (myTurn && !before.hostsTurn && turnAlerts++ < TURN_ALERTS) show(Notice.TURN, app.getString(R.string.your_turn, now.game), app.getString(R.string.your_turn_more))
    }

    /** What the hosting service shows for as long as the table is open. */
    fun hosting(): Notification {
        val now = last
        val guests = now?.guests?.values?.toList().orEmpty()
        val text = when {
            now?.playing == true && now.hostsTurn -> app.getString(R.string.host_your_turn)
            now?.playing == true && now.turn != null -> app.getString(R.string.host_turn, now.turn)
            guests.isEmpty() -> app.getString(R.string.host_waiting)
            else -> app.getString(R.string.host_here, names(guests))
        }
        val close = Intent(app, MainActivity::class.java).setAction(MainActivity.CLOSE)
        val b = builder(HOST, if (now == null) app.getString(R.string.table_open) else app.getString(R.string.host_title, now.game), text)
            .setOngoing(true).setShowWhen(false).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(null, app.getString(R.string.host_close), PendingIntent.getActivity(app, 1, close, PendingIntent.FLAG_IMMUTABLE)).build())
        // Newer versions wait 10 seconds otherwise.
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return b.build()
    }

    fun start(service: HostService) = hosting().let {
        if (Build.VERSION.SDK_INT >= 29) service.startForeground(HOST_ID, it, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else service.startForeground(HOST_ID, it)
    }

    fun update() = manager.notify(HOST_ID, hosting())

    /** A push message that arrived while the app was open. Android shows the others by itself. */
    fun news(n: Notice, title: String, text: String) = show(n, title, text)

    private fun show(n: Notice, title: String, text: String) {
        if (!on(n)) return
        manager.notify(n.ordinal + 10, builder(n.channel, title, text).setAutoCancel(true)
            .setCategory(if (n.topic == null) Notification.CATEGORY_SOCIAL else Notification.CATEGORY_RECOMMENDATION).build())
    }

    private fun builder(channel: String, title: String, text: String) = Notification.Builder(app, channel)
        .setSmallIcon(R.drawable.ic_note).setColor(app.getColor(R.color.gold))
        .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
        .setContentIntent(PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    private fun names(all: List<String>) = when {
        all.size > 3 -> app.getString(R.string.names_more, all.take(2).joinToString(", "), all.size - 2)
        all.size > 1 -> app.getString(R.string.names_and, all.dropLast(1).joinToString(", "), all.last())
        else -> all.firstOrNull().orEmpty()
    }
}
