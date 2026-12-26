package app.pattaparty

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Updates for the APK shared outside Google Play: finds a newer GitHub release, downloads it and hands it to Android's installer.
 * The play version of this class has the same functions. The page draws everything, see update.js.
 */
object Updates {
    const val SOURCE = "direct"
    private const val EVERY = 12 * 60 * 60 * 1000L

    private lateinit var saved: SharedPreferences
    private lateinit var folder: File
    private var activity: Activity? = null
    private var tell: ((String) -> Unit)? = null
    private var release: Release? = null
    @Volatile private var busy = false
    private var asking = false

    @Volatile var state: String = "{}"
        private set

    fun open(on: Activity, told: (String) -> Unit) {
        activity = on
        tell = told
        if (busy) return
        saved = on.applicationContext.getSharedPreferences("update", Context.MODE_PRIVATE)
        // The files folder, because Android may empty the cache between the download and the install.
        folder = File(on.applicationContext.filesDir, "update")
        found(saved.getString("release", null)?.let(Release::fromJson))
    }

    fun close(on: Activity) {
        if (activity === on) { activity = null; tell = null }
    }

    /** Back from Android's settings, where the person may just have allowed the install. */
    fun resumed() {
        if (!asking) return
        asking = false
        if (activity?.packageManager?.canRequestPackageInstalls() == true) install() else release?.let { say("ready", it) }
    }

    /** By itself the app looks twice a day at most, and says nothing when that fails: it is often used without internet. */
    fun check(asked: Boolean) {
        val now = System.currentTimeMillis()
        if (busy || !asked && now - saved.getLong("checked", 0) in 0 until EVERY) return
        busy = true
        if (asked) say("checking")
        thread {
            val got = runCatching { Release.latest() }
            busy = false
            got.onSuccess { r ->
                saved.edit().putLong("checked", now).putString("release", r?.toJson()).apply()
                found(r, checked = true)
            }.onFailure { if (asked) say("offline") }
        }
    }

    fun get() {
        val r = release ?: return
        if (busy) return
        busy = true
        say("downloading", r)
        thread {
            var shown = 0L
            val ok = runCatching {
                folder.mkdirs()
                r.download(file(r)) { done ->
                    if (done - shown >= r.size / 50) { shown = done; say("downloading", r, done) }
                }
                if (!fits(file(r))) throw IOException("Not an update for this app")
            }
            busy = false
            if (ok.isSuccess) say("ready", r) else { file(r).delete(); say("failed", r) }
        }
    }

    fun install() {
        val on = activity ?: return
        val r = release ?: return
        if (!file(r).exists()) return say("available", r)
        if (!on.packageManager.canRequestPackageInstalls()) return say("permission", r)
        val apk = FileProvider.getUriForFile(on, on.packageName + ".update", file(r))
        runCatching {
            on.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(apk, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.onSuccess { say("ready", r) }.onFailure { say("failed", r) }
    }

    fun allow() {
        val on = activity ?: return
        asking = runCatching { on.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + on.packageName))) }.isSuccess
    }

    private fun file(r: Release) = File(folder, "PattaParty-${r.version.filter { it.isLetterOrDigit() || it == '.' }}.apk")

    private fun found(r: Release?, checked: Boolean = false) {
        release = r?.takeIf { Release.newer(it.version, BuildConfig.VERSION_NAME) }
        val now = release
        folder.listFiles()?.forEach { if (now == null || it != file(now)) it.delete() }
        when {
            now == null -> say(if (checked) "latest" else "idle")
            file(now).exists() -> say("ready", now)
            else -> say("available", now)
        }
    }

    /** The installer checks the signature itself. This avoids sending people there with a file it will refuse. */
    private fun fits(apk: File): Boolean {
        val on = activity ?: return true
        @Suppress("DEPRECATION")
        val info = on.packageManager.getPackageArchiveInfo(apk.path, 0) ?: return false
        @Suppress("DEPRECATION")
        return info.packageName == on.packageName && info.versionCode > BuildConfig.VERSION_CODE
    }

    private fun say(what: String, r: Release? = null, done: Long = 0) {
        val s = JSONObject().put("state", what)
        if (r != null) s.put("version", r.version).put("notes", r.notes).put("size", r.size).put("done", done)
        state = s.toString()
        tell?.invoke(state)
    }
}
