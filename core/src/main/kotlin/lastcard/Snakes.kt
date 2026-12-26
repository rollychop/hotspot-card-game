package lastcard

import kotlinx.serialization.json.*
import kotlin.random.Random

/**
 * Snakes and Ladders on 100 squares. Everyone starts on square 1 and the first to reach 100 wins.
 * With [exact], a roll that goes past 100 doesn't count. With [sixAgain], a six gives another roll.
 */
class Snakes(players: List<String>, private val rng: Random, first: Int = 0, private val exact: Boolean = true, private val sixAgain: Boolean = true) :
    BoardGame(players, first) {
    val places: Map<String, Int> get() = at
    private val at = players.associateWith { 1 }.toMutableMap()
    private val rolls = players.associateWith { IntArray(6) }
    private var die = 0
    private var sixes = 0

    override fun play(player: String, m: JsonObject): String? {
        if (m.str("t") == "roll") roll(player, rng.nextInt(1, 7))
        return null
    }

    internal fun roll(player: String, value: Int) {
        die = value
        rolls.getValue(player)[value - 1]++
        event("roll", player, "n" to value)
        val from = at.getValue(player)
        val to = if (exact && from + value > LAST) from else minOf(LAST, from + value)
        if (to == from) event("stuck", player)
        else {
            at[player] = to
            event("move", player, "from" to from, "to" to to)
            JUMPS[to]?.let { end ->
                at[player] = end
                event(if (end > to) "ladder" else "snake", player, "from" to to, "to" to end)
            }
        }
        if (to == LAST) return finish(player)
        sixes = if (value == 6) sixes + 1 else 0
        // Like in Ludo, a third six in a row ends the turn, so nobody rolls forever.
        if (sixAgain && value == 6 && sixes < 3) event("again", player) else { sixes = 0; nextTurn() }
    }

    override fun autoMove(player: String, level: Int, steady: Boolean, rng: Random) { act(player, ROLL) }
    override fun botPause() = 1500L..2000L

    override fun view(out: JsonObjectBuilder, me: String) {
        out.put("die", die)
        out.putJsonArray("jumps") { for ((a, b) in JUMPS) addJsonArray { add(a); add(b) } }
    }

    override fun seat(out: JsonObjectBuilder, player: String) {
        super.seat(out, player)
        val place = at[player] ?: return
        out.put("place", place)
        if (over) out.ints("rolls", rolls.getValue(player).asIterable())
    }

    companion object {
        const val LAST = 100
        private val ROLL = buildJsonObject { put("t", "roll") }
        /** Ladders go up, snakes go down. */
        val JUMPS = mapOf(
            2 to 22, 7 to 29, 16 to 35, 32 to 68, 40 to 59, 45 to 76, 61 to 82, 74 to 93,
            31 to 10, 37 to 4, 54 to 27, 63 to 18, 90 to 50, 92 to 72, 95 to 66, 98 to 57,
        )
    }
}
