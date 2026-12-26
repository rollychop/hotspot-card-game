package app.pattaparty

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import org.json.JSONObject

/**
 * Crash reports and how the app is used, through Firebase, only after the person says yes.
 * A build without google-services.json has no Firebase, and then every call here does nothing.
 */
@SuppressLint("StaticFieldLeak") // Firebase keeps only the application context
object Reports {
    private var saved: SharedPreferences? = null
    private var analytics: FirebaseAnalytics? = null
    private var crashes: FirebaseCrashlytics? = null

    fun open(context: Context) {
        if (saved != null || FirebaseApp.getApps(context).isEmpty()) return
        analytics = FirebaseAnalytics.getInstance(context.applicationContext)
        crashes = FirebaseCrashlytics.getInstance()
        saved = context.applicationContext.getSharedPreferences("reports", Context.MODE_PRIVATE)
        if (state != "on") crashes?.deleteUnsentReports()
    }

    /** "none" without Firebase, "ask" until the person has chosen, then "on" or "off". */
    val state: String get() = saved?.run { if (!contains("on")) "ask" else if (getBoolean("on", false)) "on" else "off" } ?: "none"

    fun choose(on: Boolean) {
        val s = saved ?: return
        s.edit().putBoolean("on", on).apply()
        crashes?.setCrashlyticsCollectionEnabled(on)
        analytics?.setAnalyticsCollectionEnabled(on)
        if (!on) {
            crashes?.deleteUnsentReports()
            analytics?.resetAnalyticsData()
        }
    }

    fun event(name: String, details: JSONObject = JSONObject()) {
        if (state != "on") return
        val b = Bundle()
        for (key in details.keys()) when (val v = details.get(key)) {
            is Number -> b.putLong(key, v.toLong())
            else -> b.putString(key, v.toString())
        }
        analytics?.logEvent(name, b)
        // What was on screen, and in which game, goes along with a crash.
        crashes?.log("$name $details")
        when (name) {
            "screen_view" -> crashes?.setCustomKey("screen", details.optString("screen_name"))
            "game_start" -> { crashes?.setCustomKey("game", details.optString("game")); crashes?.setCustomKey("way", details.optString("way")) }
        }
    }

    /** Groups this player belongs to, such as their favourite game. */
    fun about(groups: JSONObject) {
        if (state == "on") for (key in groups.keys()) analytics?.setUserProperty(key, groups.getString(key))
    }

    private var opened = false

    /** The first home screen is there. Tells how long the app took to open. */
    fun ready() {
        if (opened) return
        opened = true
        event("app_ready", JSONObject().put("ms", SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()))
    }

    /** An error the app survived. Android crashes reach Crashlytics by themselves. */
    fun problem(e: Exception) {
        if (state == "on") crashes?.recordException(e)
    }
}

/** An error in the game page, with its script lines as the stack so that Crashlytics groups equal ones. */
class PageError(kind: String, text: String, stack: String) :
    // Quoted parts can hold what somebody typed.
    Exception("$kind: ${text.take(300).replace(Regex("\"[^\"]*\"|'[^']*'"), "…")}") {
    init {
        stackTrace = LINE.findAll(stack).take(30).map { m ->
            val (name, file, line) = m.destructured
            StackTraceElement("page", name.ifEmpty { "script" }, file, line.toInt())
        }.toList().toTypedArray()
    }

    override fun fillInStackTrace(): Throwable = this

    private companion object {
        val LINE = Regex("""at (?:(?:async |new )?([\w.$<>]+)[^(\n]*\()?[^\s()]*?/([\w.-]*)(?:\?[^\s():]*)?:(\d+):\d+""")
    }
}
