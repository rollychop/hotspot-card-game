package lastcard

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom

const val SEATS = 6
const val FACES = 16
const val REACTIONS = 6
/** How long to wait for somebody who has already missed two turns. */
private const val AWAY_TURN = 3_000L
private val EMPTY = JsonObject(emptyMap())
/** Set when the host means to end a game that is still being played. */
private val JsonObject.stopping get() = (this["stop"] as? JsonPrimitive)?.booleanOrNull == true

class Conn {
    val out = Channel<String>(64)
    fun send(o: JsonObject) { if (out.trySend(o.toString()).isFailure) out.close() }
}

class Player(val id: String, token: String, var name: String, val host: Boolean, var bot: Boolean, var face: Int, val local: Boolean = false) {
    var token = token; private set
    fun retake(by: String) = apply { token = by }
    /** Real bots can be removed by the host. A bot standing in for a person gives the seat back when they return. */
    val pureBot = bot
    var conn: Conn? = null
    var score = 0
    var wins = 0
    var lastReaction = 0L
    /** The last round this seat played, so people who watched go first next time. */
    var played = 0
    /** Turns in a row that ran out of time. */
    var missed = 0
    val connected get() = bot || local || conn != null
    val here get() = bot || local || (conn != null && missed < 2)
    /** Why this person isn't looking at the table: "hidden" (locked phone or another app), "closed" (left the page), "lost" (no connection) or empty. */
    var why = ""
    val on get() = here && (bot || local || why.isEmpty())
}

/** The open table in brief, for the host's notifications. [guests] are the people who joined, by id, without bots. */
data class TableNow(val game: String, val playing: Boolean, val guests: Map<String, String>, val turn: String?, val hostsTurn: Boolean)

/** The one table this phone hosts: who is seated, which game is on and whose turn it is. Works the same for every game. */
class Room(
    private val scope: CoroutineScope,
    private val hostSecret: String,
    private val joinUrls: () -> List<String>,
    /** Rolls every dice and shuffles every deck. Secure, so nobody can work out what comes next. */
    private val rng: Random = SecureRandom().asKotlinRandom(),
    private val awayDelay: Long = 12_000,
    /** Called with the host's name when friends can join, and null when they can't. */
    private val onTable: (String?) -> Unit = {},
    /** Called when something a notification shows has changed. Null while there is no table for friends. */
    private val onNow: (TableNow?) -> Unit = {},
) {
    private val lock = Mutex()
    private val players = mutableListOf<Player>()
    private var kind = GameKind.CARDS
    private val rules = GameKind.entries.associateWith { it.tidy(EMPTY) }.toMutableMap()
    private var match: Match? = null
    private var roundNumber = 0
    /** Drawn at random for the first round. After that everyone gets a turn to go first. */
    private var opener = 0
    private var gained = 0
    private var champion: String? = null
    /** Practice against bots: nobody can join and the table isn't announced. */
    private var solo = false
    /** Pass and play: everybody shares the host's phone, so the host's taps count for whoever's turn it is. */
    private var local = false
    /** Whether screens point out what can be played. The host decides for the whole table, so nobody has an edge. */
    private var hints = false
    private var nextId = 1
    private var urls = joinUrls()
    private var autoJob: Job? = null
    private var autoKey = ""
    private var deadline = 0L
    private var told: TableNow? = null

    init {
        scope.launch {
            while (isActive) {
                delay(2000)
                val now = joinUrls()
                lock.withLock { if (now != urls) { urls = now; broadcast(emptyList()) } }
            }
        }
    }

    /** Shown to phones looking for a table. */
    suspend fun summary() = lock.withLock {
        buildJsonObject {
            put("app", "pattaparty"); put("game", kind.id)
            put("host", players.find { it.host }?.name)
            put("open", !solo && players.any { it.host }); put("players", players.size); put("max", SEATS)
        }
    }

    /** Returns the seated player, or null when the person still has to give a name or can't sit down. */
    suspend fun hello(conn: Conn, token: String, name: String, secret: String?, face: Int, claim: Boolean?): Player? = lock.withLock {
        if (token.length < 8) return null
        var p = players.find { it.token == token && !it.pureBot && !it.local }
        // Only the app itself knows the secret, so it always gets the host's seat back.
        if (p == null && secret == hostSecret) p = players.find { it.host }?.retake(token)
        val isHost = secret == hostSecret && players.none { it.host }
        if (p == null) {
            if (!isHost && (solo || players.none { it.host })) { conn.send(msg("noTable")); return null }
            val clean = tidy(name)
            if (clean.isEmpty()) { conn.send(msg("needName")); return null }
            // A phone whose browser lost its seat, for example after the hotspot restarted with a new address.
            val away = players.find { !it.pureBot && !it.host && (it.conn == null || it.why.isNotEmpty()) && it.name.equals(clean, true) }
            if (away != null && claim == null) { conn.send(msg("yours") { put("name", away.name) }); return null }
            if (claim == true) p = away?.retake(token)
        }
        if (p == null) {
            val clean = tidy(name)
            if (players.size >= SEATS) { conn.send(msg("full")); return null }
            p = Player("p${nextId++}", token, unique(clean), isHost, false, face.coerceIn(0, FACES - 1))
            players += p!!
            if (isHost) onTable(p!!.name)
        }
        val seat = p!!
        seat.conn?.takeIf { it !== conn }?.let { it.send(msg("replaced")); it.out.close() }
        seat.conn = conn
        seat.bot = false
        back(seat)
        broadcast(emptyList())
        seat
    }

    suspend fun gone(p: Player, conn: Conn) = lock.withLock {
        if (p.conn !== conn) return@withLock
        p.conn = null
        if (p.why.isEmpty()) p.why = "lost"
        broadcast(emptyList())
    }

    /** Somebody is looking at the table again. */
    private fun back(p: Player) {
        if (p.why.isNotEmpty() && p.missed > 0) p.conn?.send(msg("note") { put("text", "Welcome back. Your turns were played for you.") })
        p.why = ""
        p.missed = 0
    }

    suspend fun handle(p: Player, m: JsonObject) = lock.withLock {
        if (p !in players) return@withLock
        if (m.str("t") == "away") {
            // Browsers report a closing page as closed first and hidden right after.
            if (p.why != "closed") p.why = if (m.str("why") == "closed") "closed" else "hidden"
            broadcast(emptyList())
            return@withLock
        }
        back(p)
        val playing = match?.let { !it.over } ?: false
        var error: String? = null
        when (m.str("t")) {
            "react" -> { react(p, m.int("e") ?: -1); return@withLock }
            "me" -> {
                m.str("name")?.let(::tidy)?.takeIf { it.isNotEmpty() && !it.equals(p.name, true) }?.let { p.name = unique(it) }
                m.int("face")?.let { p.face = it.coerceIn(0, FACES - 1) }
                if (p.host && !solo) onTable(p.name)
            }
            "here" -> {} // any tap brings an away player back
            "leave" -> if (!p.host) unseat(p, "left")
            "start" -> error = if (p.host) { if (m.stopping) stop(); start() } else "Only the host can start"
            "game" -> if (p.host && !playing) GameKind.entries.find { it.id == m.str("game") }?.let(::choose)
            "rules" -> if (p.host && !playing) rules[kind] = kind.tidy(m)
            "hints" -> if (p.host) hints = m.flag("on")
            "solo" -> if (p.host && match == null) error = practice(p, m)
            "local" -> if (p.host && match == null) error = passAndPlay(p, m)
            "close" -> if (p.host) { close(); return@withLock }
            "lobby" -> if (p.host && (!playing || m.stopping)) { stop(); resetIfDone() }
            "addBot" -> if (p.host && match == null) error = addBot()
            "remove" -> {
                val target = players.find { it.id == m.str("id") }
                if (p.host && target != null && !target.host) unseat(target, "removed")
            }
            else -> error = match?.let { it.act(if (local) it.current else p.id, m) }
        }
        if (error != null) p.conn?.send(msg("toast") { put("text", error) }) else afterAction()
    }

    private fun afterAction() {
        val m = match
        val events = m?.takeEvents().orEmpty()
        if (events.any { it.str("type") == "win" }) {
            gained = m!!.prize
            players.find { it.id == m.winner }?.let {
                it.score += gained; it.wins++
                val target = rules.getValue(kind).int("target") ?: 0
                if (target > 0 && it.score >= target) champion = it.id
            }
        }
        broadcast(events)
    }

    private fun choose(next: GameKind) {
        if (next == kind) return
        kind = next
        match = null
        champion = null
        clearScores()
    }

    /** The host ends a game before it is won. Nobody scores, and seats that a bot was only minding are freed. */
    private fun stop() {
        match = null
        players.removeAll { it.bot && !it.pureBot }
    }

    private fun start(): String? {
        if (match != null && !match!!.over) return null
        // Seats that a bot was only minding are freed between rounds.
        if (match != null) players.removeAll { it.bot && !it.pureBot }
        if (players.size < 2) return "You need at least 2 players. Add a bot to try it out"
        resetIfDone()
        // With more people than places, whoever has waited longest plays, and people go before bots.
        val picked = players.sortedWith(compareBy({ it.bot }, { it.played })).take(kind.max)
        val order = players.filter { it in picked }
        if (roundNumber++ == 0) opener = rng.nextInt(order.size)
        for (p in order) { p.played = roundNumber; p.missed = 0 }
        match = kind.start(order.map { it.id }, rng, opener + roundNumber - 1, rules.getValue(kind))
        return null
    }

    /** After somebody wins the match, everyone starts again from zero. */
    private fun resetIfDone() {
        if (champion == null) return
        champion = null
        clearScores()
    }

    private fun clearScores() {
        roundNumber = 0
        for (p in players) { p.score = 0; p.wins = 0; p.played = 0 }
    }

    private fun practice(host: Player, m: JsonObject): String? {
        val bots = m.people("bots")
        if (bots.size !in 1..3) return "Pick 2, 3 or 4 players"
        solo = true
        onTable(null)
        players.removeAll { it !== host }
        bots.forEachIndexed { i, x -> players += Player("p${nextId++}", "bot", unique(x.name("Bot ${i + 1}")), false, true, x.face(i + 1)) }
        return start()
    }

    private fun passAndPlay(host: Player, m: JsonObject): String? {
        val people = m.people("people")
        if (people.size !in 2..4) return "Pick 2, 3 or 4 players"
        solo = true
        local = true
        onTable(null)
        players.removeAll { it !== host }
        people.forEachIndexed { i, x ->
            val name = x.name("Player ${i + 1}")
            val face = x.face(i)
            if (i == 0) { host.name = name; host.face = face }
            else players += Player("p${nextId++}", "local", unique(name), false, false, face, local = true)
        }
        return start()
    }

    private fun JsonObject.people(key: String) = (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    private fun JsonObject.name(fallback: String) = tidy(str("name").orEmpty()).ifEmpty { fallback }
    private fun JsonObject.face(fallback: Int) = (int("face") ?: fallback).coerceIn(0, FACES - 1)

    /** The app is closing: tell everyone, so nobody keeps looking for the table. */
    suspend fun shut() = lock.withLock { close() }

    /** The host goes back to the home screen: everybody leaves and the table starts fresh. */
    private fun close() {
        for (p in players) p.conn?.let { it.send(msg(if (p.host) "home" else "closed")); if (!p.host) it.out.close() }
        players.clear()
        match = null; roundNumber = 0; champion = null; solo = false; local = false; hints = false
        onTable(null)
        tell()
        scheduleAuto()
    }

    private fun tell() {
        val m = match?.takeIf { !it.over }
        val host = players.find { it.host }
        val now = if (solo || host == null) null else TableNow(
            kind.title, m != null, players.filter { !it.host && !it.bot }.associate { it.id to it.name },
            m?.let { x -> players.find { it.id == x.current }?.name }, m != null && m.current == host.id,
        )
        if (now != told) { told = now; onNow(now) }
    }

    private fun react(p: Player, e: Int) {
        val now = System.currentTimeMillis()
        if (e !in 0 until REACTIONS || now - p.lastReaction < 600) return
        p.lastReaction = now
        for (x in players) x.conn?.send(msg("react") { put("id", p.id); put("e", e) })
    }

    private fun addBot(): String? {
        if (players.size >= SEATS) return "The table is full"
        val name = listOf("Asha", "Kabir", "Mira", "Dev", "Tara", "Neel").first { n -> players.none { it.name == n } }
        val face = (0 until FACES).filter { f -> players.none { it.face == f } }.random(rng)
        players += Player("p${nextId++}", "bot", name, false, true, face)
        return null
    }

    private fun unseat(p: Player, why: String) {
        p.conn?.let { it.send(msg(why)); it.out.close() }
        p.conn = null
        val playing = match?.let { !it.over && p.id in it.players } ?: false
        if (playing) p.bot = true else players -= p
    }

    private fun tidy(name: String) = name.filter { !it.isISOControl() }.trim().take(14)

    private fun unique(name: String): String {
        if (players.none { it.name.equals(name, true) }) return name
        return (2..99).map { "$name $it" }.first { n -> players.none { it.name.equals(n, true) } }
    }

    private fun broadcast(events: List<JsonObject>) {
        scheduleAuto()
        tell()
        for (p in players) p.conn?.send(view(p, events))
    }

    /** Moves for bots, for people whose phone dropped off and for anyone out of time, so the table never gets stuck. */
    private fun scheduleAuto() {
        val m = match
        val p = m?.takeIf { !it.over }?.let { x -> players.find { it.id == x.current } }
        val limit = if (local) 0 else rules.getValue(kind).int("timer") ?: 0
        val key = when {
            p == null -> ""
            p.bot -> "bot"
            // Playing alone, the game simply waits for you.
            solo && p.why.isNotEmpty() -> ""
            limit == 0 && p.connected -> if (p.local) "" else p.why
            else -> "${p.connected}/${p.here}"
        }.let { if (it.isEmpty()) "" else "$roundNumber/${m!!.actions}/${p!!.id}/$it" }
        if (key == autoKey) return
        autoKey = key
        autoJob?.cancel()
        deadline = 0
        if (key.isEmpty()) return
        val late = !p!!.bot && p.connected && limit > 0
        if (late && p.here) deadline = System.currentTimeMillis() + limit * 1000L
        val pause = if (p.missed >= 2) AWAY_TURN else if (late) limit * 1000L + 500 else if (!p.bot) (if (p.connected) awayDelay * 2 else awayDelay) else m!!.botPause().random()
        autoJob = scope.launch {
            delay(pause)
            lock.withLock {
                if (autoKey != key || match !== m) return@withLock
                autoKey = "" // this job is done; let the next broadcast schedule a new one
                autoJob = null
                if (!p.bot) p.missed++
                if (late) m!!.timeUp(p.id) else m!!.autoMove(p.id, rules.getValue(kind).int("level") ?: 1, !p.bot, rng)
                afterAction()
            }
        }
    }

    private fun view(me: Player, events: List<JsonObject>) = buildJsonObject {
        val m = match
        val over = m?.over == true
        val viewer = if (local && m != null) m.current else me.id
        put("t", "state"); put("game", kind.id)
        put("phase", if (m == null) "lobby" else if (over) "over" else "playing")
        put("you", viewer); put("host", me.host); put("local", local); put("round", roundNumber)
        put("max", SEATS); put("plays", kind.max); put("solo", solo); put("champ", champion); put("hints", hints)
        put("rules", rules.getValue(kind))
        putJsonArray("urls") { urls.forEach { add(it) } }
        putJsonArray("players") {
            for (p in players) addJsonObject {
                put("id", p.id); put("name", p.name); put("bot", p.bot); put("host", p.host); put("face", p.face)
                put("on", p.on); if (!p.on) put("why", p.why); put("score", p.score); put("wins", p.wins)
                put("in", m != null && p.id in m.players)
                m?.seat(this, p.id)
            }
        }
        if (m != null) {
            putJsonArray("order") { m.players.forEach { add(it) } }
            put("turn", m.current); put("winner", m.winner); put("gained", if (m.winner != null) gained else 0)
            if (deadline > 0) put("left", (deadline - System.currentTimeMillis()).coerceAtLeast(0))
            m.view(this, viewer)
        }
        putJsonArray("events") { events.forEach { add(it) } }
    }
}
