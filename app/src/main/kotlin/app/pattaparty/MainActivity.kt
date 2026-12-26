package app.pattaparty

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.webkit.*
import android.window.OnBackInvokedDispatcher
import lastcard.localAddresses
import org.json.JSONObject
import kotlin.concurrent.thread

/** Shows the game page: this phone's own table, or a friend's. Friends without the app see the same page in a browser. */
class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var nearby: Nearby
    private var home: Uri? = null
    /** The friend's table on screen, or null at our own. */
    private var visiting: Uri? = null
    private var visitFrom = 0L
    private val bridge = Bridge()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Reports.open(this)
        Notices.open(this)
        nearby = Nearby(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        web = WebView(this).apply {
            setBackgroundColor(getColor(R.color.ink))
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.textZoom = 100
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = Pages()
        }
        setContentView(web)
        // After the page exists, because this can call back at once.
        Updates.open(this) { state ->
            // Only our own page hears about updates.
            runOnUiThread { if (!isDestroyed && visiting == null) web.evaluateJavascript("window.onUpdate && onUpdate(JSON.parse(${JSONObject.quote(state)}))", null) }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            web.setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                (v.layoutParams as ViewGroup.MarginLayoutParams).setMargins(i.left, i.top, i.right, i.bottom)
                v.requestLayout()
                WindowInsets.CONSUMED
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::back)
        }
        showHome()
    }

    override fun onStart() {
        super.onStart()
        Notices.look(true)
        // Back from the phone's settings, the switches may have changed.
        tellPage()
    }

    override fun onStop() {
        Notices.look(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The game page asks first, with the same choices as its own End button.
        if (intent.action == CLOSE && visiting == null) web.evaluateJavascript("S && S.host && endSheet()", null)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        tellPage()
    }

    private fun tellPage() {
        if (visiting == null) web.evaluateJavascript("window.onNotices && onNotices()", null)
    }

    private fun askForNotices() {
        if (Build.VERSION.SDK_INT < 33) return
        Notices.asked = true
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private fun openSettings(channel: String?) {
        val to = Intent(if (channel == null) Settings.ACTION_APP_NOTIFICATION_SETTINGS else Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, channel)
        runCatching { startActivity(to) }
    }

    private fun showHome(failed: Boolean = false) {
        if (visiting != null) Reports.event(if (failed) "join_failed" else "visit_end", JSONObject().put("seconds", (SystemClock.elapsedRealtime() - visitFrom) / 1000))
        visiting = null
        nearby.use(null)
        web.addJavascriptInterface(bridge, "App")
        thread {
            val url = Table.open(this).hostUrl
            runOnUiThread { if (!isDestroyed) { home = Uri.parse(url); web.loadUrl(url) } }
        }
    }

    private fun visit(url: String, name: String, face: Int, colour: String) {
        val to = Uri.parse(url)
        if (to.scheme != "http" || to.host.isNullOrEmpty()) return
        nearby.stop()
        visiting = to
        visitFrom = SystemClock.elapsedRealtime()
        nearby.use(to.host)
        // A page served by another phone gets no access to this one.
        web.removeJavascriptInterface("App")
        web.loadUrl("http://${to.host}:${if (to.port > 0) to.port else 8080}/#app=1&name=${Uri.encode(name)}&face=$face&colour=${Uri.encode(colour)}")
    }

    @SuppressLint("GestureBackNavigation") // newer versions use the callback registered in onCreate
    @Deprecated("Android 12 and older")
    override fun onBackPressed() = back()

    private fun back() {
        web.evaluateJavascript("window.onBack ? onBack() : 'ask'") { answer ->
            if (isFinishing) return@evaluateJavascript
            when (answer?.trim('"')) {
                "done" -> Unit
                "exit" -> finish()
                else -> ask()
            }
        }
    }

    private fun ask() {
        val guest = visiting != null
        AlertDialog.Builder(this)
            .setTitle(if (guest) R.string.leave_title else R.string.close_title)
            .setMessage(if (guest) R.string.leave_text else R.string.close_text)
            .setPositiveButton(if (guest) R.string.leave_yes else R.string.close_yes) { _, _ -> if (guest) showHome() else finish() }
            .setNegativeButton(R.string.keep_playing, null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        Updates.resumed()
    }

    override fun onDestroy() {
        Updates.close(this)
        nearby.stop()
        nearby.use(null)
        if (isFinishing) {
            HostService.close()
            thread { Table.shut() }
        }
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    private inner class Pages : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.url.scheme == "app") { showHome(); return true }
            // Only the table on screen may load here.
            return request.url.host != (visiting ?: home)?.host
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (visiting == null) Reports.ready()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame || visiting == null) return
            showHome(failed = true)
            if (!isFinishing) AlertDialog.Builder(this@MainActivity)
                .setTitle(R.string.no_table_title).setMessage(R.string.no_table_text)
                .setPositiveButton(android.R.string.ok, null).show()
        }

        /** Low memory can end the page while the app is in the background. The table itself keeps running. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (detail.didCrash()) Reports.problem(RuntimeException("The page crashed"))
            recreate()
            return true
        }
    }

    /** What our own page may ask of the phone. */
    inner class Bridge {
        @JavascriptInterface
        fun hotspot() = runOnUiThread {
            val tether = Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.TetherSettings"))
            runCatching { startActivity(tether) }
                .recoverCatching { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                .recoverCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }

        @JavascriptInterface
        fun find() = nearby.find(localAddresses().toSet()) { list ->
            runOnUiThread { if (!isDestroyed) web.evaluateJavascript("onTables(JSON.parse(${JSONObject.quote(list)}))", null) }
        }

        @JavascriptInterface
        fun stopFind() = nearby.stop()

        @JavascriptInterface
        fun join(url: String, name: String, face: Int, colour: String) = runOnUiThread { visit(url, name, face, colour) }

        @JavascriptInterface
        fun reports() = Reports.state

        @JavascriptInterface
        fun setReports(on: Boolean) = Reports.choose(on)

        @JavascriptInterface
        fun event(name: String, details: String) = Reports.event(name, JSONObject(details))

        @JavascriptInterface
        fun about(groups: String) = Reports.about(JSONObject(groups))

        @JavascriptInterface
        fun problem(kind: String, text: String, stack: String) = Reports.problem(PageError(kind, text, stack))

        /** The person is opening a table, the moment when it is clear what notifications are for. Asked once; Settings can ask again. */
        @JavascriptInterface
        fun hosting() = runOnUiThread { if (!Notices.allowed && !Notices.asked) askForNotices() }

        @JavascriptInterface
        fun notices() = Notices.describe()

        @JavascriptInterface
        fun setNotice(id: String, on: Boolean) = runOnUiThread {
            val n = Notice.entries.find { it.channel == id } ?: return@runOnUiThread
            Notices.choose(n, on)
            if (on && Notices.blocked(n)) openSettings(n.channel)
        }

        @JavascriptInterface
        fun allowNotices() = runOnUiThread {
            // After two refusals Android no longer shows its question, so only its settings can help.
            val canAsk = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                (!Notices.asked || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
            if (canAsk) askForNotices() else openSettings(null)
        }

        @JavascriptInterface
        fun noticeSettings() = runOnUiThread { openSettings(null) }

        @JavascriptInterface
        fun version(): String = JSONObject().put("name", BuildConfig.VERSION_NAME).put("code", BuildConfig.VERSION_CODE).put("source", Updates.SOURCE).toString()

        @JavascriptInterface
        fun update() = Updates.state

        @JavascriptInterface
        fun checkUpdate(asked: Boolean) = runOnUiThread { Updates.check(asked) }

        @JavascriptInterface
        fun getUpdate() = runOnUiThread { Updates.get() }

        @JavascriptInterface
        fun installUpdate() = runOnUiThread { if (visiting == null) Updates.install() }

        @JavascriptInterface
        fun allowUpdate() = runOnUiThread { Updates.allow() }

        @JavascriptInterface
        fun privacy() = runOnUiThread { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.privacy_url)))) } }
    }

    companion object { const val CLOSE = "app.pattaparty.CLOSE" }
}
