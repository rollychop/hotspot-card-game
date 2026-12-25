package lastcard

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import kotlin.random.Random

const val MAX_PLAYERS = 6

class Conn {
    val out = Channel<String>(64)
    fun send(o: JsonObject) { if (out.trySend(o.toString()).isFailure) out.close() }
}

class Player(val id: String, val token: String, var name: String, val host: Boolean, var bot: Boolean) {
    /** Real bots can be removed by the host. A bot standing in for a person gives the seat back when they return. */
    val pureBot = bot
    var conn: Conn? = null
    var score = 0
    var wins = 0
    val connected get() = bot || conn != null
}

/** The one table this phone hosts: who is seated, whose turn it is, and what each person may see. */
class Room(
    private val scope: CoroutineScope,
    private val hostSecret: String,
    private val joinUrls: () -> List<String>,
    private val rng: Random = Random.Default,
    private val botDelay: LongRange = 1200L..2000L,
    private val awayDelay: Long = 12_000,
) {
    private val lock = Mutex()
    private val players = mutableListOf<Player>()
    private var round: Round? = null
    private var roundNumber = 0
    private var gained = 0
    private var nextId = 1
    private var urls = joinUrls()
    private var autoJob: Job? = null
    private var autoKey = ""

    init {
        scope.launch {
            while (isActive) {
                delay(2000)
                val now = joinUrls()
                lock.withLock { if (now != urls) { urls = now; broadcast(emptyList()) } }
            }
        }
    }

    /** Returns the seated player, or null when the person still has to give a name (or the table is full). */
    suspend fun hello(conn: Conn, token: String, name: String, secret: String?): Player? = lock.withLock {
        if (token.length < 8) return null
        var p = players.find { it.token == token && !it.pureBot }
        if (p == null) {
            val clean = name.filter { !it.isISOControl() }.trim().take(14)
            if (clean.isEmpty()) { conn.send(msg("needName")); return null }
            if (players.size >= MAX_PLAYERS) { conn.send(msg("full")); return null }
            val isHost = secret == hostSecret && players.none { it.host }
            p = Player("p${nextId++}", token, unique(clean), isHost, false)
            players += p
        }
        p.conn?.takeIf { it !== conn }?.let { it.send(msg("replaced")); it.out.close() }
        p.conn = conn
        p.bot = false
        broadcast(emptyList())
        p
    }

    suspend fun gone(p: Player, conn: Conn) = lock.withLock {
        if (p.conn !== conn) return@withLock
        p.conn = null
        broadcast(emptyList())
    }

    suspend fun handle(p: Player, m: JsonObject) = lock.withLock {
        if (p !in players) return@withLock
        val r = round
        val me = p.id
        val error: String? = when (m.str("t")) {
            "play" -> r?.play(me, m["card"]?.jsonPrimitive?.intOrNull ?: -1, m.str("suit")?.let { s -> Suit.entries.find { it.name == s } })
            "draw" -> r?.draw(me)
            "pass" -> r?.pass(me)
            "call" -> r?.call(me)
            "catch" -> r?.catch(me)
            "leave" -> { if (!p.host) unseat(p, "left"); null }
            "start" -> if (p.host) start() else "Only the host can start"
            "lobby" -> { if (p.host && r?.winner != null) { round = null }; null }
            "addBot" -> if (p.host && r == null) addBot() else null
            "remove" -> {
                val target = players.find { it.id == m.str("id") }
                if (p.host && target != null && !target.host) unseat(target, "removed")
                null
            }
            else -> null
        }
        if (error != null) p.conn?.send(msg("toast") { put("text", error) }) else afterAction()
    }

    private fun afterAction() {
        val r = round
        val events = r?.takeEvents().orEmpty()
        if (events.any { it.type == "win" }) {
            val w = players.find { it.id == r!!.winner }
            gained = r!!.pointsFor(r.winner!!)
            w?.let { it.score += gained; it.wins++ }
        }
        broadcast(events)
    }

    private fun start(): String? {
        if (round != null && round!!.winner == null) return null
        // Seats that a bot was only minding are freed between rounds.
        if (round != null) players.removeAll { it.bot && !it.pureBot }
        if (players.size < 2) return "You need at least 2 players. Add a bot to try it out"
        round = Round(players.map { it.id }, rng, roundNumber++)
        return null
    }

    private fun addBot(): String? {
        if (players.size >= MAX_PLAYERS) return "The table is full"
        val name = listOf("Asha", "Kabir", "Mira", "Dev", "Tara", "Neel").first { n -> players.none { it.name == n } }
        players += Player("p${nextId++}", "bot", name, false, true)
        return null
    }

    private fun unseat(p: Player, why: String) {
        p.conn?.let { it.send(msg(why)); it.out.close() }
        p.conn = null
        val playing = round?.let { it.winner == null && p.id in it.hands } ?: false
        if (playing) p.bot = true else players -= p
    }

    private fun unique(name: String): String {
        if (players.none { it.name.equals(name, true) }) return name
        return (2..99).map { "$name $it" }.first { n -> players.none { it.name.equals(n, true) } }
    }

    private fun broadcast(events: List<Event>) {
        for (p in players) p.conn?.send(view(p, events))
        scheduleAuto()
    }

    /** Moves for bots, and for people whose phone dropped off, so the table never gets stuck. */
    private fun scheduleAuto() {
        val r = round
        val p = r?.takeIf { it.winner == null }?.let { x -> players.find { it.id == x.current } }
        val key = if (p == null || (!p.bot && p.connected)) "" else "$roundNumber/${r.actions}/${p.id}/${p.bot}"
        if (key == autoKey) return
        autoKey = key
        autoJob?.cancel()
        if (key.isEmpty()) return
        val pause = if (!p!!.bot) awayDelay else botDelay.random() + if (r!!.exposed != null) 900 else 0
        autoJob = scope.launch {
            delay(pause)
            lock.withLock {
                if (autoKey != key || round !== r) return@withLock
                autoKey = "" // this job is done; let the next broadcast schedule a new one
                autoJob = null
                autoMove(r!!, p)
                afterAction()
            }
        }
    }

    private fun autoMove(r: Round, p: Player) {
        if (p.bot && r.exposed != null && r.exposed != p.id && rng.nextInt(100) < 50) r.catch(p.id)
        val choice = Bot.choose(r, p.id)
        if (choice == null) {
            if (r.drawn != null) r.pass(p.id) else r.draw(p.id)
            return
        }
        if (r.canCall(p.id) && (!p.bot || rng.nextInt(100) < 80)) r.call(p.id)
        r.play(p.id, choice.first.id, choice.second)
    }

    private fun view(me: Player, events: List<Event>) = buildJsonObject {
        val r = round
        val over = r?.winner != null
        put("t", "state")
        put("phase", if (r == null) "lobby" else if (over) "over" else "playing")
        put("you", me.id)
        put("host", me.host)
        put("round", roundNumber)
        put("max", MAX_PLAYERS)
        putJsonArray("urls") { urls.forEach { add(it) } }
        putJsonArray("players") {
            for (p in players) addJsonObject {
                put("id", p.id); put("name", p.name); put("bot", p.bot); put("host", p.host)
                put("on", p.connected); put("score", p.score); put("wins", p.wins)
                val hand = r?.hands?.get(p.id)
                put("in", hand != null)
                if (r != null && hand != null) {
                    put("count", hand.size)
                    put("called", p.id in r.called && hand.size == 1)
                    put("exposed", r.exposed == p.id)
                    if (over) putJsonArray("cards") { hand.forEach { add(json(it)) } }
                }
            }
        }
        if (r != null) {
            putJsonArray("order") { r.players.forEach { add(it) } }
            put("top", json(r.top)); put("suit", r.suit.name); put("dir", r.direction)
            put("turn", r.current); put("pile", r.pile.size)
            put("winner", r.winner); put("gained", if (over) gained else 0)
            r.hands[me.id]?.let { hand ->
                putJsonArray("hand") {
                    for (c in hand) add(json(c, r.playable(me.id, c)))
                }
                put("canPass", !over && r.current == me.id && r.drawn != null)
                put("canDraw", !over && r.current == me.id && r.drawn == null)
                put("canCall", r.canCall(me.id))
            }
        }
        putJsonArray("events") {
            for (e in events) addJsonObject {
                put("type", e.type); put("player", e.player); put("count", e.count); put("by", e.by)
                e.card?.let { put("card", json(it)) }
            }
        }
    }

    private fun json(c: Card, ok: Boolean? = null) = buildJsonObject {
        put("id", c.id); put("s", c.suit?.name ?: "W"); put("k", c.kind)
        if (ok != null) put("ok", ok)
    }
}

fun msg(type: String, more: JsonObjectBuilder.() -> Unit = {}) = buildJsonObject { put("t", type); more() }
fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
