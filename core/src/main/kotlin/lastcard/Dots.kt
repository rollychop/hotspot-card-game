package lastcard

import kotlinx.serialization.json.*
import kotlin.random.Random

/**
 * Dots and Boxes with [n] by [n] boxes. Closing a box claims it and gives another turn; most boxes wins.
 * Lines are numbered row by row, first every line going across, then every line going down.
 */
class Dots(players: List<String>, first: Int = 0, private val n: Int = 5) : BoardGame(players, first) {
    private val across = n * (n + 1)
    /** The corner of whoever drew each line and claimed each box, or -1. */
    private val lines = IntArray(across * 2) { -1 }
    private val boxes = IntArray(n * n) { -1 }
    private var last = -1

    fun claimed(player: String) = boxes.count { it == slots[player] }

    override fun play(player: String, m: JsonObject): String? {
        if (m.str("t") != "line") return null
        val line = m.int("line") ?: -1
        if (line !in lines.indices) return "Tap between two dots"
        if (lines[line] >= 0) return "That line is already drawn"
        val slot = slots.getValue(player)
        lines[line] = slot
        last = line
        event("line", player, "line" to line)
        val closed = boxesAt(line).filter { open(it) == 0 }
        for (b in closed) { boxes[b] = slot; event("box", player, "box" to b) }
        if (boxes.none { it < 0 }) {
            val best = players.maxOf(::claimed)
            finish(players.filter { claimed(it) == best }.singleOrNull())
        } else if (closed.isEmpty()) nextTurn()
        return null
    }

    private fun boxesAt(line: Int): List<Int> = if (line < across) {
        val r = line / n; val c = line % n
        listOfNotNull(if (r > 0) (r - 1) * n + c else null, if (r < n) r * n + c else null)
    } else {
        val r = (line - across) / (n + 1); val c = (line - across) % (n + 1)
        listOfNotNull(if (c > 0) r * n + c - 1 else null, if (c < n) r * n + c else null)
    }

    private fun sides(box: Int): List<Int> {
        val r = box / n; val c = box % n; val down = across + r * (n + 1) + c
        return listOf(box, box + n, down, down + 1)
    }
    private fun open(box: Int) = sides(box).count { lines[it] < 0 }

    /** How many boxes the next player could take in a row if [line] were drawn. */
    private fun givesAway(line: Int): Int {
        val drawn = mutableListOf(line)
        lines[line] = 0
        var taken = 0
        while (true) {
            val b = boxes.indices.find { open(it) == 1 } ?: break
            val side = sides(b).first { lines[it] < 0 }
            taken += boxesAt(side).count { open(it) == 1 }
            lines[side] = 0
            drawn += side
        }
        drawn.forEach { lines[it] = -1 }
        return taken
    }

    override fun autoMove(player: String, level: Int, steady: Boolean, rng: Random) {
        act(player, buildJsonObject { put("t", "line"); put("line", choose(level, rng)) })
    }

    internal fun choose(level: Int, rng: Random): Int {
        val free = lines.indices.filter { lines[it] < 0 }.shuffled(rng)
        if (level == 0 && rng.nextInt(100) < 40) return free.first()
        val taking = free.filter { l -> boxesAt(l).any { open(it) == 1 } }
        val safe = free.filter { l -> boxesAt(l).none { open(it) <= 2 } }
        if (taking.isNotEmpty()) return (if (level == 2 && safe.isEmpty()) leaveTwo(taking) else null) ?: taking.first()
        if (safe.isNotEmpty()) return safe.first()
        return if (level == 2) free.minBy(::givesAway) else free.first()
    }

    /**
     * The expert trick for two players: instead of taking the last two boxes of a chain, close it off beyond them,
     * so the rival takes those two and then has to open the next, longer chain.
     */
    private fun leaveTwo(taking: List<Int>): Int? {
        if (players.size != 2) return null
        val ready = boxes.indices.singleOrNull { open(it) == 1 } ?: return null
        val line = taking.singleOrNull() ?: return null
        val next = boxesAt(line).singleOrNull { it != ready } ?: return null
        if (open(next) != 2) return null
        val far = sides(next).single { lines[it] < 0 && it != line }
        if (boxesAt(far).any { it != next && open(it) <= 2 }) return null
        val left = boxes.count { it < 0 } - 2
        // Only worth it when the chains still to come are long, and never when taking the two decides the game.
        val me = claimed(current)
        val rival = players.first { it != current }.let(::claimed)
        if (left < 4 || me + 2 > rival + left) return null
        val opened = lines.indices.filter { lines[it] < 0 && it != line && it != far }.minOfOrNull(::givesAway) ?: return null
        return if (opened >= 3) far else null
    }

    override fun botPause() = 900L..1400L

    override fun view(out: JsonObjectBuilder, me: String) {
        out.put("n", n); out.put("last", last)
        out.ints("lines", lines.asIterable()); out.ints("boxes", boxes.asIterable())
    }

    override fun seat(out: JsonObjectBuilder, player: String) {
        super.seat(out, player)
        if (player in slots) out.put("count", claimed(player))
    }
}
