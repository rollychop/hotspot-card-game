package lastcard

import kotlinx.serialization.json.*
import kotlin.random.Random

/** What the simple board games share: turns, corners, events and how a game ends. */
abstract class BoardGame(final override val players: List<String>, first: Int) : Match {
    /** Corner of the screen, clockwise, which also sets the colour. Two players sit opposite each other. */
    val slots: Map<String, Int> = players.withIndex().associate { (i, p) -> p to if (players.size == 2) i * 2 else i }
    private var turnIndex = first % players.size
    private val events = mutableListOf<JsonObject>()
    final override val current get() = players[turnIndex]
    final override var winner: String? = null; private set
    final override var over = false; private set
    final override var actions = 0; private set
    override val prize get() = 1

    final override fun act(player: String, m: JsonObject): String? {
        if (over) return "The game is over"
        if (player != current) return "It's not your turn"
        play(player, m)?.let { return it }
        actions++
        return null
    }

    /** One move by the player whose turn it is. Returns an error to show, or null when it was made. */
    protected abstract fun play(player: String, m: JsonObject): String?

    override fun timeUp(player: String) = autoMove(player, 1, true, Random)
    override fun takeEvents() = events.toList().also { events.clear() }
    override fun seat(out: JsonObjectBuilder, player: String) { slots[player]?.let { out.put("slot", it) } }

    protected fun event(type: String, player: String, vararg more: Pair<String, Int>) {
        events += buildJsonObject { put("type", type); put("player", player); for ((k, v) in more) put(k, v) }
    }
    protected fun nextTurn() { turnIndex = (turnIndex + 1) % players.size }
    /** Nobody wins when [by] is null. */
    protected fun finish(by: String?) {
        winner = by
        over = true
        event(if (by == null) "draw" else "win", by ?: current)
    }
}

internal fun JsonObjectBuilder.ints(key: String, list: Iterable<Int>) { putJsonArray(key) { list.forEach { add(it) } } }
