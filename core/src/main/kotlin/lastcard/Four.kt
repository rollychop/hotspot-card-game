package lastcard

import kotlinx.serialization.json.*
import kotlin.random.Random

/**
 * Four in a Row. Discs fall to the lowest free cell; four in a line wins.
 * Three or four players get a bigger board, and because they block each other so much, the most lines of three wins once it is full,
 * and between equals whoever got there first.
 */
class Four(players: List<String>, first: Int = 0) : BoardGame(players, first) {
    val cols = if (players.size == 2) 7 else 9
    val rows = if (players.size == 2) 6 else 8
    /** The corner of whoever owns each cell, or -1. Rows count from the top. */
    private val cells = IntArray(cols * rows) { -1 }
    private var last = -1
    private var line = emptyList<Int>()
    /** When each player last made another line of three. */
    private val grew = mutableMapOf<String, Int>()

    override fun play(player: String, m: JsonObject): String? {
        if (m.str("t") != "drop") return null
        val col = m.int("col") ?: -1
        if (col !in 0 until cols) return "Tap a column"
        val cell = landing(col)
        if (cell < 0) return "That column is full"
        val slot = slots.getValue(player)
        val before = threes(player)
        cells[cell] = slot
        if (threes(player) > before) grew[player] = actions
        last = cell
        event("drop", player, "cell" to cell)
        line = lineAt(cell, slot)
        if (line.isNotEmpty()) finish(player)
        else if (open().isEmpty()) finish(if (players.size == 2) null else {
            val best = players.maxOf(::threes)
            if (best == 0) null else players.filter { threes(it) == best }.minBy { grew[it] ?: 0 }
        })
        else nextTurn()
        return null
    }

    private fun landing(col: Int) = (rows - 1 downTo 0).firstOrNull { cells[it * cols + col] < 0 }?.let { it * cols + col } ?: -1
    private fun open() = (0 until cols).filter { cells[it] < 0 }

    /** Every cell of a line of four or more through [cell], or nothing. */
    private fun lineAt(cell: Int, slot: Int): List<Int> {
        for ((dx, dy) in WAYS) {
            fun arm(s: Int): List<Int> {
                var x = cell % cols; var y = cell / cols
                return buildList {
                    while (true) {
                        x += dx * s; y += dy * s
                        if (x !in 0 until cols || y !in 0 until rows || cells[y * cols + x] != slot) break
                        add(y * cols + x)
                    }
                }
            }
            val all = arm(-1).reversed() + cell + arm(1)
            if (all.size >= 4) return all
        }
        return emptyList()
    }

    /** How many lines of three [player] has. */
    fun threes(player: String): Int {
        val slot = slots.getValue(player)
        var sum = 0
        for (y in 0 until rows) for (x in 0 until cols) for ((dx, dy) in WAYS) {
            if (x + dx * 2 in 0 until cols && y + dy * 2 in 0 until rows && (0..2).all { cells[(y + dy * it) * cols + x + dx * it] == slot }) sum++
        }
        return sum
    }

    private fun wins(col: Int, slot: Int) = landing(col).let { it >= 0 && lineAt(it, slot).isNotEmpty() }
    private inline fun <T> trying(col: Int, slot: Int, f: () -> T): T {
        val cell = landing(col)
        cells[cell] = slot
        return f().also { cells[cell] = -1 }
    }

    override fun autoMove(player: String, level: Int, steady: Boolean, rng: Random) {
        act(player, buildJsonObject { put("t", "drop"); put("col", choose(level, rng)) })
    }

    internal fun choose(level: Int, rng: Random): Int {
        // Middle columns are part of more lines, so equal choices lean that way.
        val free = open().shuffled(rng).sortedBy { if (level == 0) 0 else kotlin.math.abs(it - cols / 2) }
        val me = slots.getValue(current)
        val rivals = players.indexOf(current).let { i -> (1 until players.size).map { slots.getValue(players[(i + it) % players.size]) } }
        if (level > 0 || rng.nextInt(100) < 60) {
            free.find { wins(it, me) }?.let { return it }
            for (r in rivals) free.find { wins(it, r) }?.let { return it }
        }
        if (level == 0) return free.first()
        // Don't put a disc right under a cell that a rival needs.
        val safe = free.filter { c -> trying(c, me) { rivals.none { wins(c, it) } } }.ifEmpty { free }
        if (level == 2) {
            return if (players.size == 2) safe.maxBy { c -> trying(c, me) { -search(rivals[0], me, DEPTH, -WIN * 2, WIN * 2) } }
            else safe.maxBy { c -> trying(c, me) { worth(me) * players.size - rivals.sumOf(::worth) } }
        }
        return if (rng.nextInt(100) < 50) safe.first() else safe.random(rng)
    }

    /** Looks ahead for two players: how good the position is for [slot], who moves next. */
    private fun search(slot: Int, other: Int, depth: Int, low: Int, high: Int): Int {
        val free = open()
        if (free.isEmpty()) return 0
        if (free.any { wins(it, slot) }) return WIN + depth
        if (depth == 0) return worth(slot) - worth(other)
        var best = low
        for (c in free.sortedBy { kotlin.math.abs(it - cols / 2) }) {
            val v = trying(c, slot) { -search(other, slot, depth - 1, -high, -best) }
            if (v > best) best = v
            if (best >= high) break
        }
        return best
    }

    /** Counts the lines of four that [slot] could still finish, more for those nearly done. */
    private fun worth(slot: Int): Int {
        var sum = 0
        for (y in 0 until rows) for (x in 0 until cols) for ((dx, dy) in WAYS) {
            if (x + dx * 3 !in 0 until cols || y + dy * 3 !in 0 until rows) continue
            var mine = 0
            for (i in 0..3) { val v = cells[(y + dy * i) * cols + x + dx * i]; if (v == slot) mine++ else if (v >= 0) { mine = -9; break } }
            if (mine > 0) sum += WORTH[mine]
        }
        return sum
    }

    override fun botPause() = 1100L..1600L

    override fun view(out: JsonObjectBuilder, me: String) {
        out.put("cols", cols); out.put("rows", rows); out.put("last", last)
        out.ints("cells", cells.asIterable()); out.ints("line", line)
    }

    override fun seat(out: JsonObjectBuilder, player: String) {
        super.seat(out, player)
        if (player in slots && players.size > 2) out.put("threes", threes(player))
    }

    private companion object {
        val WAYS = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)
        val WORTH = listOf(0, 1, 6, 30, 0)
        const val WIN = 100_000
        const val DEPTH = 5
    }
}
