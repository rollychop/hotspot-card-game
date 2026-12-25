package app.pattaparty

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Announces this phone's table on the local network and finds tables on other phones. */
class Nearby(context: Context) {
    private val app = context.applicationContext
    private val nsd = app.getSystemService(NsdManager::class.java)
    private val wifi = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var announced: NsdManager.RegistrationListener? = null
    @Volatile private var search: Search? = null

    fun announce(host: String, port: Int) {
        hide()
        val info = NsdServiceInfo().apply { serviceName = "Patta Party $host"; serviceType = TYPE; setPort(port) }
        announced = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }.also { l -> runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) } }
    }

    fun hide() {
        announced?.let { runCatching { nsd.unregisterService(it) } }
        announced = null
    }

    /** Calls [found] with a JSON list whenever the tables nearby change, until [stop]. */
    fun find(mine: Set<String>, found: (String) -> Unit) {
        stop()
        search = Search(mine, found).also { it.start() }
    }

    fun stop() {
        search?.stop()
        search = null
    }

    private inner class Search(private val mine: Set<String>, private val found: (String) -> Unit) : NsdManager.DiscoveryListener {
        private val work = Executors.newSingleThreadScheduledExecutor()
        private val places = ConcurrentHashMap.newKeySet<String>()
        private val lock = wifi.createMulticastLock("pattaparty:find").apply { setReferenceCounted(false) }
        private var last = ""

        fun start() {
            runCatching { lock.acquire() }
            runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, this) }
            work.scheduleWithFixedDelay({ runCatching { check() } }, 0, 2, TimeUnit.SECONDS)
        }

        fun stop() {
            runCatching { nsd.stopServiceDiscovery(this) }
            runCatching { lock.release() }
            work.shutdownNow()
        }

        private fun check() {
            // On a friend's hotspot, their phone is the gateway, so it can be asked directly even if discovery is blocked.
            @Suppress("DEPRECATION")
            val gateway = wifi.dhcpInfo?.gateway?.takeIf { it != 0 }
                ?.let { g -> (0..3).joinToString(".") { "${g shr (8 * it) and 255}" } + ":8080" }
            val list = JSONArray()
            for (place in (places + listOfNotNull(gateway)).filter { it.substringBefore(':') !in mine }.sorted()) {
                val t = runCatching { ask(place) }.getOrNull() ?: continue
                if (t.optString("app") == "pattaparty" && t.optBoolean("open")) list.put(t.put("url", "http://$place"))
            }
            val now = list.toString()
            if (now != last) { last = now; found(now) }
        }

        private fun ask(place: String): JSONObject {
            val c = URL("http://$place/table").openConnection() as HttpURLConnection
            c.connectTimeout = 900
            c.readTimeout = 900
            return try { JSONObject(c.inputStream.use { it.readNBytesUpTo(2000).decodeToString() }) } finally { c.disconnect() }
        }

        private fun java.io.InputStream.readNBytesUpTo(max: Int): ByteArray {
            val buffer = ByteArray(max)
            var n = 0
            while (n < max) { val r = read(buffer, n, max - n); if (r < 0) break; n += r }
            return buffer.copyOf(n)
        }

        override fun onServiceFound(s: NsdServiceInfo) {
            // Older Android versions can look up only one service at a time.
            runCatching { work.execute {
                val done = CountDownLatch(1)
                @Suppress("DEPRECATION")
                runCatching { nsd.resolveService(s, object : NsdManager.ResolveListener {
                    override fun onServiceResolved(i: NsdServiceInfo) { i.host?.hostAddress?.takeIf { ':' !in it }?.let { places += "$it:${i.port}" }; done.countDown() }
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) = done.countDown()
                }) }
                done.await(3, TimeUnit.SECONDS)
            } }
        }
        override fun onServiceLost(s: NsdServiceInfo) {}
        override fun onDiscoveryStarted(type: String) {}
        override fun onDiscoveryStopped(type: String) {}
        override fun onStartDiscoveryFailed(type: String, code: Int) {}
        override fun onStopDiscoveryFailed(type: String, code: Int) {}
    }

    private companion object { const val TYPE = "_pattaparty._tcp" }
}
