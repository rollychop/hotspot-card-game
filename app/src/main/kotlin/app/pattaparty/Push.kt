package app.pattaparty

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * News through Firebase Cloud Messaging topics. The phone is unknown to Firebase Messaging until somebody turns a topic on,
 * and forgotten again when the last one goes off.
 */
object Push {
    fun available(context: Context) = FirebaseApp.getApps(context).isNotEmpty()

    /** Brings Firebase in line with the switches. It keeps what it couldn't send and tries again when there is internet. */
    fun follow(context: Context) {
        if (!available(context)) return
        val fcm = FirebaseMessaging.getInstance()
        val news = Notice.entries.filter { it.topic != null }
        if (news.any(Notices::chosen)) {
            fcm.isAutoInitEnabled = true
            for (n in news) if (Notices.chosen(n)) fcm.subscribeToTopic(n.topic!!) else fcm.unsubscribeFromTopic(n.topic!!)
        } else if (fcm.isAutoInitEnabled) {
            fcm.isAutoInitEnabled = false
            for (n in news) fcm.unsubscribeFromTopic(n.topic!!)
            // Without internet this fails, and the unsubscribing above still happens later.
            fcm.deleteToken()
        }
    }
}

class PushService : FirebaseMessagingService() {
    override fun onCreate() {
        super.onCreate()
        Notices.open(this)
    }

    override fun onNewToken(token: String) {
        // A new token starts without topics.
        if (Notice.entries.any { it.topic != null && Notices.chosen(it) }) Push.follow(this)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val n = Notice.entries.find { it.topic != null && message.from == "/topics/${it.topic}" } ?: return
        val note = message.notification ?: return
        Notices.news(n, note.title ?: getString(R.string.app_name), note.body.orEmpty())
    }
}
