package lastcard

import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/** Serves the game page and the live connection. Runs inside the host's phone. */
class GameServer(
    preferredPort: Int = 8080,
    private val appName: String = "Patta Party",
    onTable: (String?) -> Unit = {},
    onNow: (TableNow?) -> Unit = {},
    addresses: () -> List<String> = ::localAddresses,
    private val onError: (Exception) -> Unit = {},
) {
    val port = (preferredPort..preferredPort + 20).first(::isFree)
    val hostSecret: String = UUID.randomUUID().toString()
    val hostUrl = "http://127.0.0.1:$port/?host=$hostSecret"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val room = Room(scope, hostSecret, { addresses().map { "http://$it:$port" } }, onTable = onTable, onNow = onNow)

    private val server = embeddedServer(CIO, port = port, host = "0.0.0.0") {
        install(WebSockets) {
            pingPeriod = 5.seconds
            timeout = 12.seconds
            maxFrameSize = 8 * 1024
        }
        routing {
            get("/") { file("index.html", ContentType.Text.Html.withCharset(Charsets.UTF_8)) }
            for (name in listOf("report.js", "app.js", "update.js", "cards.js", "ludo.js", "boards.js", "snakes.js", "dots.js", "four.js", "awake.js")) get("/$name") { file(name, ContentType.Text.JavaScript.withCharset(Charsets.UTF_8)) }
            get("/style.css") { file("style.css", ContentType.Text.CSS.withCharset(Charsets.UTF_8)) }
            get("/table") { call.respondText(room.summary().toString(), ContentType.Application.Json) }
            get("/baloo2.woff2") { file("baloo2.woff2", ContentType("font", "woff2")) }
            get("/qr.svg") {
                val text = call.request.queryParameters["u"].orEmpty()
                if (text.isEmpty() || text.length > 200) call.respond(HttpStatusCode.BadRequest)
                else call.respondText(qrSvg(text), ContentType.Image.SVG)
            }
            webSocket("/ws") { session() }
        }
    }

    fun start() { server.start(wait = false) }

    fun stop() {
        runBlocking { withTimeoutOrNull(500) { room.shut(); delay(150) } }
        scope.cancel()
        server.stop(200, 1000)
    }

    private suspend fun ApplicationCall.sendFile(name: String, type: ContentType) {
        var bytes = GameServer::class.java.classLoader!!.getResourceAsStream("web/$name")!!.use { it.readBytes() }
        if (name.endsWith(".html")) bytes = bytes.decodeToString().replace("{{APP}}", appName).encodeToByteArray()
        response.headers.append(HttpHeaders.CacheControl, "no-cache")
        respondBytes(bytes, type)
    }

    private suspend fun RoutingContext.file(name: String, type: ContentType) = call.sendFile(name, type)

    private suspend fun DefaultWebSocketServerSession.session() {
        val conn = Conn()
        val writer = launch {
            for (text in conn.out) send(Frame.Text(text))
            close()
        }
        var player: Player? = null
        try {
            for (frame in incoming) {
                if (frame !is Frame.Text) continue
                val m = runCatching { Json.parseToJsonElement(frame.readText()).jsonObject }.getOrNull() ?: continue
                try {
                    when (m.str("t")) {
                        "ping" -> conn.send(msg("pong"))
                        "hello" -> {
                            player = room.hello(conn, m.str("token").orEmpty(), m.str("name").orEmpty(), m.str("host"), m.int("face") ?: 0, m["claim"]?.let { m.flag("claim") })
                        }
                        else -> player?.let { room.handle(it, m) }
                    }
                } catch (e: Exception) {
                    // Ktor would close this connection and only write to its log.
                    if (e !is CancellationException) onError(e)
                    throw e
                }
            }
        } finally {
            withContext(NonCancellable) { player?.let { room.gone(it, conn) } }
            conn.out.close()
            writer.cancel()
        }
    }
}

private fun isFree(port: Int) = runCatching { ServerSocket(port).close() }.isSuccess

/** Addresses friends can reach: hotspot and Wi-Fi, never mobile data or VPN. Hotspot first. */
fun localAddresses(): List<String> = runCatching {
    val skip = listOf("rmnet", "ccmni", "pdp", "tun", "ppp", "wwan", "clat", "v4-", "dummy", "p2p", "docker")
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { n -> n.isUp && !n.isLoopback && skip.none { n.name.startsWith(it) } }
        .sortedBy { n -> if (Regex("ap|swlan|wlan[1-9]").containsMatchIn(n.name)) 0 else 1 }
        .flatMap { n -> n.inetAddresses.toList() }
        .filter { it is Inet4Address && it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress }
        .distinct()
}.getOrDefault(emptyList())

fun qrSvg(text: String): String {
    val m = Encoder.encode(text, ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix
    val path = StringBuilder()
    for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y).toInt() == 1) path.append("M$x ${y}h1v1h-1z")
    return """<svg xmlns="http://www.w3.org/2000/svg" viewBox="-3 -3 ${m.width + 6} ${m.height + 6}" shape-rendering="crispEdges"><path fill="#fff" d="M-3-3h${m.width + 6}v${m.height + 6}h-${m.width + 6}z"/><path fill="#1d1726" d="$path"/></svg>"""
}
