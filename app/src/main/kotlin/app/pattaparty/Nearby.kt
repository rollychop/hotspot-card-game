package app.pattaparty

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkCapabilities.TRANSPORT_ETHERNET
import android.net.NetworkCapabilities.TRANSPORT_WIFI
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import lastcard.localAddresses
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Announces this phone's table on the local network and finds tables on other phones. */
class Nearby(context: Context) {
    private val app = context.applicationContext
    private val nsd = app.getSystemService(NsdManager::class.java)
    private val links = app.getSystemService(ConnectivityManager::class.java)
    private val wifi = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var announced: NsdManager.RegistrationListener? = null
    @Volatile private var search: Search? = null
    private var watch: ConnectivityManager.NetworkCallback? = null

    fun announce(host: String, port: Int) {
        hide()
        val info = NsdServiceInfo().apply { serviceName = "Patta Party $host"; serviceType = TYPE; setPort(port); setAttribute("ip", localAddresses().take(4).joinToString(",")) }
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

    /** Uses the network that [host] is on, even when the phone would rather use mobile data. Null goes back to normal. */
    fun use(host: String?) {
        watch?.let { runCatching { links.unregisterNetworkCallback(it) } }
        watch = null
        runCatching { links.bindProcessToNetwork(host?.let(::networkFor)) }
        if (host == null) return
        // Wi-Fi that drops and comes back is a new network to Android. Without moving over, the game could never reconnect.
        watch = object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) {
                runCatching { networkFor(host)?.let { if (it != links.boundNetworkForProcess) links.bindProcessToNetwork(it) } }
            }
        }.also { w ->
            val wifi = NetworkRequest.Builder().addTransportType(TRANSPORT_WIFI).removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
            runCatching { links.registerNetworkCallback(wifi, w) }
        }
    }

    @Suppress("DEPRECATION") // the replacement only reports changes, and this needs the state right now
    private fun local() = links.allNetworks.filter { n ->
        links.getNetworkCapabilities(n)?.run { hasTransport(TRANSPORT_WIFI) || hasTransport(TRANSPORT_ETHERNET) } ?: false
    }

    private fun networkFor(host: String): Network? {
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return null
        return local().find { n -> links.getLinkProperties(n)?.routes?.any { !it.isDefaultRoute && it.matches(address) } ?: false }
    }

    /** On a friend's hotspot, their phone is the router, so it can be asked directly even if discovery is blocked. */
    private fun routers(): List<String> = local().mapNotNull { links.getLinkProperties(it) }
        .flatMap { l -> l.routes.filter { it.isDefaultRoute }.map { it.gateway } + (if (Build.VERSION.SDK_INT >= 30) l.dhcpServerAddress else null) }
        .filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }.filter { it != "0.0.0.0" }.distinct()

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
            val list = JSONArray()
            for (place in (places + routers().map { "$it:8080" }).filter { it.substringBefore(':') !in mine }.sorted()) {
                val t = runCatching { ask(place) }.getOrNull() ?: continue
                if (t.optString("app") == "pattaparty" && t.optBoolean("open")) list.put(t.put("url", "http://$place"))
            }
            val now = list.toString()
            if (now != last) { last = now; found(now) }
        }

        private fun ask(place: String): JSONObject {
            val c = URL("http://$place/table").let { networkFor(place.substringBefore(':'))?.openConnection(it) ?: it.openConnection() } as HttpURLConnection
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
                    override fun onServiceResolved(i: NsdServiceInfo) { addresses(i).forEach { places += "$it:${i.port}" }; done.countDown() }
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) = done.countDown()
                }) }
                done.await(3, TimeUnit.SECONDS)
            } }
        }
        /** Android may report only the IPv6 address, so the table also sends its IPv4 ones along. */
        private fun addresses(i: NsdServiceInfo): Set<String> {
            @Suppress("DEPRECATION")
            val seen = if (Build.VERSION.SDK_INT >= 34) i.hostAddresses else listOfNotNull(i.host)
            val sent = i.attributes["ip"]?.decodeToString().orEmpty().split(',')
            return (seen.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress } + sent.filter { it.matches(Regex("[0-9.]{7,15}")) }).toSet()
        }

        override fun onServiceLost(s: NsdServiceInfo) {}
        override fun onDiscoveryStarted(type: String) {}
        override fun onDiscoveryStopped(type: String) {}
        override fun onStartDiscoveryFailed(type: String, code: Int) {}
        override fun onStopDiscoveryFailed(type: String, code: Int) {}
    }

    private companion object { const val TYPE = "_pattaparty._tcp" }
}
