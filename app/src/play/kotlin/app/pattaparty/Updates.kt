package app.pattaparty

import android.app.Activity
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import org.json.JSONObject

/**
 * Updates for the Google Play version, through Google Play itself, as its policy requires. Google Play downloads
 * while the person plays, and nothing restarts until they choose to install.
 * The direct version of this class has the same functions. The page draws everything, see update.js.
 */
object Updates {
    const val SOURCE = "play"

    private var activity: Activity? = null
    private var tell: ((String) -> Unit)? = null
    private var play: AppUpdateManager? = null
    private var info: AppUpdateInfo? = null
    private val listener = InstallStateUpdatedListener { s ->
        when (s.installStatus()) {
            InstallStatus.PENDING, InstallStatus.DOWNLOADING -> say("downloading", s.totalBytesToDownload(), s.bytesDownloaded())
            InstallStatus.DOWNLOADED -> say("ready")
            InstallStatus.FAILED -> say("failed")
            InstallStatus.CANCELED -> say("available")
            else -> Unit
        }
    }

    @Volatile var state: String = """{"state":"idle"}"""
        private set

    fun open(on: Activity, told: (String) -> Unit) {
        activity = on
        tell = told
        if (play == null) play = AppUpdateManagerFactory.create(on.applicationContext).also { it.registerListener(listener) }
    }

    fun close(on: Activity) {
        if (activity === on) { activity = null; tell = null }
    }

    fun resumed() = Unit

    /** Google Play keeps the answer on the phone, so asking every time costs nothing. */
    fun check(asked: Boolean) {
        if (asked) say("checking")
        val task = play?.appUpdateInfo ?: return
        task.addOnSuccessListener { i ->
            info = i
            when {
                i.installStatus() == InstallStatus.DOWNLOADED -> say("ready")
                i.installStatus() == InstallStatus.DOWNLOADING || i.installStatus() == InstallStatus.PENDING -> say("downloading", i.totalBytesToDownload(), i.bytesDownloaded())
                i.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && i.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> say("available", i.totalBytesToDownload())
                else -> say("latest")
            }
        }.addOnFailureListener { if (asked) say("offline") }
    }

    /** Google Play asks the person once more, in its own words. */
    fun get() {
        val on = activity ?: return
        val i = info ?: return check(true)
        info = null // each answer can start one download
        play?.startUpdateFlow(i, on, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build())
            ?.addOnSuccessListener { answer -> if (answer != Activity.RESULT_OK) check(false) }
            ?.addOnFailureListener { say("failed") }
    }

    fun install() {
        play?.completeUpdate()?.addOnFailureListener { say("failed") }
    }

    fun allow() = Unit

    private fun say(what: String, size: Long = 0, done: Long = 0) {
        // Google Play gives no version name, so its version code only tells one update from the next.
        val s = JSONObject().put("state", what).put("size", size).put("done", done).put("code", info?.availableVersionCode() ?: 0)
        state = s.toString()
        tell?.invoke(state)
    }
}
