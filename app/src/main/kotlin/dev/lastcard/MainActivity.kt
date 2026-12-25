package dev.lastcard

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlin.concurrent.thread

/** Shows the host's own seat. Everything on screen is the same page friends open in their browser. */
class MainActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#1d1726"))
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.textZoom = 100
            addJavascriptInterface(Bridge(), "App")
            webViewClient = object : WebViewClient() {
                // Only the game's own page may load here.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                    request.url.host != "127.0.0.1"
            }
        }
        setContentView(web)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            web.setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                (v.layoutParams as android.view.ViewGroup.MarginLayoutParams).setMargins(i.left, i.top, i.right, i.bottom)
                v.requestLayout()
                WindowInsets.CONSUMED
            }
        }
        startForegroundService(Intent(this, HostService::class.java))
        thread {
            val url = Table.open().hostUrl
            runOnUiThread { if (!isDestroyed) web.loadUrl(url) }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("!!(window.onBack && onBack())") { handled ->
            if (handled != "true" && !isFinishing) AlertDialog.Builder(this)
                .setTitle("Close the table?")
                .setMessage("The game ends for everyone.")
                .setPositiveButton("Close table") { _, _ -> finish() }
                .setNegativeButton("Keep playing", null)
                .show()
        }
    }

    override fun onDestroy() {
        if (isFinishing) stopService(Intent(this, HostService::class.java))
        web.destroy()
        super.onDestroy()
    }

    inner class Bridge {
        @JavascriptInterface
        fun hotspot() = runOnUiThread {
            val tether = Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.TetherSettings"))
            runCatching { startActivity(tether) }
                .recoverCatching { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
                .recoverCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
    }
}
