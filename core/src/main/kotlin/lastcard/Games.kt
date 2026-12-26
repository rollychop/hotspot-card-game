package lastcard

import kotlinx.serialization.json.*
import kotlin.random.Random

/** One round of any game, as the table sees it. Add a game by writing one of these and its [GameKind]. */
interface Match {
    val players: List<String>
    val current: String
    val winner: String?
    /** Finished. Some games can end in a draw, with no [winner]. */
    val over: Boolean get() = winner != null
    /** Changes with every move, so timers know the game moved on. */
    val actions: Int
    /** What winning this round adds to the score. */
    val prize: Int

    /** Returns an error to show, or null when the move was made. */
    fun act(player: String, m: JsonObject): String?
    /** One move for a bot, or for somebody who dropped off ([steady] then plays it safe on calls). */
    fun autoMove(player: String, level: Int, steady: Boolean, rng: Random)
    /** The player ran out of time. */
    fun timeUp(player: String)
    fun botPause(): LongRange
    fun takeEvents(): List<JsonObject>
    /** Adds what [me] may see. */
    fun view(out: JsonObjectBuilder, me: String)
    fun seat(out: JsonObjectBuilder, player: String)
}

/** [max] is how many can play at once; the rest of the table watches. */
enum class GameKind(val id: String, val max: Int, val title: String) {
    CARDS("cards", 6, "Last Card") {
        override fun tidy(m: JsonObject) = buildJsonObject {
            put("stack", m.flag("stack")); put("drawUntil", m.flag("drawUntil")); put("sevenZero", m.flag("sevenZero"))
            put("cards", m.pick("cards", 7, 5, 10)); put("target", m.pick("target", 200, 0, 100, 500))
            put("timer", m.pick("timer", 20, 0, 40)); put("level", m.pick("level", 1, 0, 2))
        }

        override fun start(players: List<String>, rng: Random, first: Int, rules: JsonObject) = CardMatch(
            Round(players, rng, first, Rules(rules.flag("stack"), rules.flag("drawUntil"), rules.flag("sevenZero"), rules.int("cards")!!))
        )
    },
    LUDO("ludo", 4, "Ludo") {
        override fun tidy(m: JsonObject) = buildJsonObject {
            put("goal", m.pick("goal", 1, 2, 4))
            put("timer", m.pick("timer", 20, 0, 40)); put("level", m.pick("level", 1, 0, 2))
        }

        override fun start(players: List<String>, rng: Random, first: Int, rules: JsonObject) =
            LudoMatch(Ludo(players, rng, first, rules.int("goal")!!))
    },
    SNAKES("snakes", 4, "Snakes and Ladders") {
        override fun tidy(m: JsonObject) = buildJsonObject {
            put("exact", m.pick("exact", 1, 0)); put("six", m.pick("six", 1, 0)); put("timer", m.pick("timer", 20, 0, 40))
        }

        override fun start(players: List<String>, rng: Random, first: Int, rules: JsonObject) =
            Snakes(players, rng, first, rules.int("exact") == 1, rules.int("six") == 1)
    },
    DOTS("dots", 4, "Dots and Boxes") {
        override fun tidy(m: JsonObject) = buildJsonObject {
            put("size", m.pick("size", 5, 4, 6)); put("timer", m.pick("timer", 20, 0, 40)); put("level", m.pick("level", 1, 0, 2))
        }

        override fun start(players: List<String>, rng: Random, first: Int, rules: JsonObject) = Dots(players, first, rules.int("size")!!)
    },
    FOUR("four", 4, "Four in a Row") {
        override fun tidy(m: JsonObject) = buildJsonObject {
            put("timer", m.pick("timer", 20, 0, 40)); put("level", m.pick("level", 1, 0, 2))
        }

        override fun start(players: List<String>, rng: Random, first: Int, rules: JsonObject) = Four(players, first)
    };

    /** Keeps only settings this game knows, with safe values. */
    abstract fun tidy(m: JsonObject): JsonObject
    abstract fun start(players: List<String>, rng: Random, first: Int, rules: JsonObject): Match
}

class CardMatch(private val r: Round) : Match {
    override val players get() = r.players
    override val current get() = r.current
    override val winner get() = r.winner
    override val actions get() = r.actions
    override val prize get() = r.pointsFor(r.winner!!)

    override fun act(player: String, m: JsonObject): String? = when (m.str("t")) {
        "play" -> r.play(player, m.int("card") ?: -1, m.str("suit")?.let { s -> Suit.entries.find { it.name == s } }, m.str("target"))
        "draw" -> r.draw(player)
        "pass" -> r.pass(player)
        "call" -> r.call(player)
        "catch" -> r.catch(player)
        else -> null
    }

    override fun autoMove(player: String, level: Int, steady: Boolean, rng: Random) {
        if (!steady && r.exposed != null && r.exposed != player && rng.nextInt(100) < listOf(20, 50, 90)[level]) r.catch(player)
        val move = Bot.choose(r, player, level)
        if (move == null) {
            if (r.drawn != null) r.pass(player) else r.draw(player)
            return
        }
        if (r.canCall(player) && (steady || rng.nextInt(100) < listOf(50, 80, 100)[level])) r.call(player)
        r.play(player, move.card.id, move.suit, move.target)
    }

    override fun timeUp(player: String) {
        if (r.drawn == null) r.draw(player)
        if (r.current == player && r.drawn != null) r.pass(player)
    }

    // People get a little longer to catch somebody who forgot to call.
    override fun botPause() = if (r.exposed != null) 2100L..2900L else 1200L..2000L

    override fun takeEvents() = r.takeEvents().map { e ->
        buildJsonObject {
            put("type", e.type); put("player", e.player); put("count", e.count); put("by", e.by)
            e.card?.let { put("card", json(it)) }
        }
    }

    override fun view(out: JsonObjectBuilder, me: String) = with(out) {
        put("top", json(r.top)); put("suit", r.suit.name); put("dir", r.direction); put("pending", r.pending)
        r.hands[me]?.let { hand ->
            val mine = r.winner == null && r.current == me
            putJsonArray("hand") { for (c in hand) add(json(c, r.playable(me, c))) }
            put("canPass", mine && r.drawn != null)
            put("canDraw", mine && r.drawn == null)
            put("canCall", r.canCall(me))
            put("called", me in r.called)
        }
        Unit
    }

    override fun seat(out: JsonObjectBuilder, player: String) = with(out) {
        val hand = r.hands[player] ?: return
        put("count", hand.size)
        put("called", player in r.called && hand.size == 1)
        put("exposed", r.exposed == player)
        if (r.winner != null) putJsonArray("cards") { hand.forEach { add(json(it)) } }
        Unit
    }

    private fun json(c: Card, ok: Boolean? = null) = buildJsonObject {
        put("id", c.id); put("s", c.suit?.name ?: "W"); put("k", c.kind)
        if (ok != null) put("ok", ok)
    }
}

class LudoMatch(private val g: Ludo) : Match {
    override val players get() = g.players
    override val current get() = g.current
    override val winner get() = g.winner
    override val actions get() = g.actions
    override val prize get() = 1

    override fun act(player: String, m: JsonObject): String? = when (m.str("t")) {
        "roll" -> g.roll(player)
        "move" -> g.move(player, m.int("token") ?: -1)
        else -> null
    }

    override fun autoMove(player: String, level: Int, steady: Boolean, rng: Random) {
        if (g.choosing) g.move(player, LudoBot.choose(g, player, level)) else g.roll(player)
    }

    override fun timeUp(player: String) = autoMove(player, 1, true, Random)

    // Leaves room for the dice and the token to finish moving on everyone's screen.
    override fun botPause() = if (g.choosing) 1100L..1500L else 1500L..2000L

    override fun takeEvents() = g.takeEvents().map { e ->
        buildJsonObject {
            put("type", e.type); put("player", e.player); put("n", e.n); put("token", e.token); put("from", e.from); put("to", e.to)
        }
    }

    override fun view(out: JsonObjectBuilder, me: String) = with(out) {
        put("die", g.die); put("choosing", g.choosing); put("goal", g.goal)
        putJsonArray("moves") { g.moves(me).forEach { add(it) } }
        Unit
    }

    override fun seat(out: JsonObjectBuilder, player: String) = with(out) {
        val places = g.places[player] ?: return
        put("slot", g.slots.getValue(player))
        putJsonArray("places") { places.forEach { add(it) } }
        if (g.winner != null) putJsonArray("rolls") { g.rolls.getValue(player).forEach { add(it) } }
        Unit
    }
}

fun msg(type: String, more: JsonObjectBuilder.() -> Unit = {}) = buildJsonObject { put("t", type); more() }
fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull ?: false
private fun JsonObject.pick(key: String, default: Int, vararg others: Int) = int(key)?.takeIf { it in others } ?: default
