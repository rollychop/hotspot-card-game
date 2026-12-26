package lastcard

import kotlin.random.Random

/**
 * Ludo. A token's place is counted from its own start: -1 in the yard, 0..50 on the shared track,
 * 51..55 in its home column and 56 home. The first player with [goal] tokens home wins. A player's own tokens may
 * share any square. Two or more of them on a square that isn't safe are a block, which no rival can land on or pass.
 * Pure rules, like [Round].
 */
class Ludo(val players: List<String>, private val rng: Random, first: Int = 0, val goal: Int = 4) {
    data class Event(val type: String, val player: String, val n: Int = 0, val token: Int = 0, val from: Int = 0, val to: Int = 0)

    /** Corner of the board, clockwise. Two players sit opposite each other. */
    val slots: Map<String, Int> = players.withIndex().associate { (i, p) -> p to if (players.size == 2) i * 2 else i }
    val places: Map<String, IntArray> = players.associateWith {
        // Shorter games start with one token already out.
        IntArray(4) { t -> if (goal < 4 && t == 0) 0 else -1 }
    }
    /** How often each player has rolled each number, from 1 at index 0 to 6 at index 5. */
    val rolls: Map<String, IntArray> = players.associateWith { IntArray(6) }
    private var turnIndex = first % players.size
    var die = 0; private set
    /** The current player has rolled and must choose a token. */
    var choosing = false; private set
    /** How many sixes in a row each player has just rolled. After two, the next roll is 1 to 5. */
    private val sixes = players.associateWith { 0 }.toMutableMap()
    var winner: String? = null; private set
    var actions = 0; private set
    private val events = mutableListOf<Event>()

    val current: String get() = players[turnIndex]

    fun takeEvents(): List<Event> = events.toList().also { events.clear() }

    /** The square on the shared track, or null when the token is somewhere no one can catch it. */
    fun square(player: String, place: Int): Int? = if (place in 0..50) (slots.getValue(player) * 13 + place) % 52 else null

    fun moves(player: String): List<Int> =
        if (winner != null || player != current || !choosing) emptyList() else fitting(player)

    private fun fitting(player: String) = places.getValue(player).let { mine -> mine.indices.filter { canGo(player, mine[it]) } }
    private fun canGo(player: String, place: Int): Boolean {
        if (place < 0 && die != 6) return false
        val to = target(place)
        return to <= HOME && (place + 1..to).none { blocked(player, it) }
    }

    /** Whether a rival's block stands where [player] would be at [place]. */
    private fun blocked(player: String, place: Int): Boolean {
        val at = square(player, place) ?: return false
        return at % 13 !in SAFE && players.any { p -> p != player && places.getValue(p).count { square(p, it) == at } > 1 }
    }

    fun roll(player: String, value: Int = rng.nextInt(1, 7)): String? {
        turnError(player)?.let { return it }
        if (choosing) return "Pick a token to move"
        actions++
        // Never three sixes in a row: a third one is rolled again as 1 to 5.
        die = if (value == 6 && sixes[player] == 2) rng.nextInt(1, 6) else value
        rolls.getValue(player)[die - 1]++
        sixes[player] = if (die == 6) sixes.getValue(player) + 1 else 0
        events += Event("roll", player, die)
        choosing = true
        val options = fitting(player)
        val places = places.getValue(player)
        // Nothing to decide: move straight away.
        if (options.isEmpty()) { events += Event("stuck", player); endMove(again = die == 6) }
        else if (options.map { places[it] }.distinct().size == 1) go(player, options[0])
        return null
    }

    fun move(player: String, token: Int): String? {
        turnError(player)?.let { return it }
        if (!choosing) return "Roll first"
        if (token !in fitting(player)) return "That token can't move $die"
        actions++
        go(player, token)
        return null
    }

    /** Whose tokens would be sent back if [player] landed on [place]. */
    fun hits(player: String, place: Int): List<Pair<String, Int>> {
        val at = square(player, place) ?: return emptyList()
        if (at % 13 in SAFE) return emptyList()
        return players.filter { it != player }.flatMap { p ->
            places.getValue(p).withIndex().filter { square(p, it.value) == at }.map { p to it.index }
        }
    }

    fun target(place: Int) = if (place < 0) 0 else place + die

    private fun go(player: String, token: Int) {
        val mine = places.getValue(player)
        val from = mine[token]
        val to = target(from)
        val hit = hits(player, to)
        mine[token] = to
        events += Event("move", player, die, token, from, to)
        for ((p, t) in hit) {
            events += Event("hit", p, token = t, from = places.getValue(p)[t], to = -1)
            places.getValue(p)[t] = -1
        }
        if (to == HOME) events += Event("home", player, mine.count { it == HOME })
        if (mine.count { it == HOME } == goal) {
            winner = player
            choosing = false
            events += Event("win", player)
        } else endMove(again = die == 6 || hit.isNotEmpty() || to == HOME)
    }

    private fun endMove(again: Boolean) {
        choosing = false
        if (!again) nextTurn()
    }

    private fun nextTurn() {
        choosing = false
        turnIndex = (turnIndex + 1) % players.size
    }

    private fun turnError(player: String) = when {
        winner != null -> "The game is over"
        player != current -> "It's not your turn"
        else -> null
    }

    companion object {
        const val HOME = 56
        private const val STAR = 8
        /** Start squares and stars, counted from each corner's start. */
        val SAFE = setOf(0, STAR)
    }
}

object LudoBot {
    fun choose(game: Ludo, player: String, level: Int = 1): Int {
        val options = game.moves(player)
        if (level == 0) return options.random()
        if (level == 2) return options.maxBy { worth(game, player, it) }
        val mine = game.places.getValue(player)
        return options.maxByOrNull { t ->
            val from = mine[t]
            val to = game.target(from)
            var value = to
            val hit = game.hits(player, to)
            if (hit.isNotEmpty()) value += 100 + hit.sumOf { (p, i) -> game.places.getValue(p)[i] }
            if (to == Ludo.HOME) value += 80
            if (from < 0) value += 60
            if (to > 50 && from <= 50) value += 50
            value
        }!!
    }

    /** What a sharp bot cares about, in steps along the board. Found by playing thousands of games against normal bots, for each length of game. */
    private class Taste(val danger: Double, val rivals: Double, val again: Double, val chase: Double, val yard: Double, val lane: Double, val spare: Double, val leader: Double, val hit: Double)
    private val tastes = mapOf(
        1 to Taste(danger = .09, rivals = .59, again = 2.97, chase = .36, yard = 3.37, lane = 6.01, spare = .36, leader = .97, hit = 7.5),
        2 to Taste(danger = .22, rivals = .53, again = 9.54, chase = .23, yard = 19.88, lane = 20.91, spare = .33, leader = 1.0, hit = 18.56),
        4 to Taste(danger = .69, rivals = .55, again = 4.56, chase = .33, yard = 33.69, lane = 2.01, spare = .37, leader = .12, hit = 34.17),
    )

    /** How good the board is for [player] after moving [token]. */
    private fun worth(game: Ludo, player: String, token: Int): Double {
        val w = tastes.getValue(game.goal)
        val to = game.target(game.places.getValue(player)[token])
        val hits = game.hits(player, to)
        val after = game.places.mapValues { (p, t) ->
            IntArray(4) { i -> if (p == player && i == token) to else if (p to i in hits) -1 else t[i] }
        }
        val rivals = game.players.filter { it != player }
        var value = race(after.getValue(player), game.goal, w) -
            w.rivals * rivals.map { race(after.getValue(it), game.goal, w) }.let { r -> r.max() * w.leader + r.average() * (1 - w.leader) }
        // Another roll is worth about one turn.
        if (game.die == 6 || hits.isNotEmpty() || to == Ludo.HOME) value += w.again
        if (hits.isNotEmpty()) value += w.hit
        for (rival in rivals) value -= w.danger * threat(game, after, player, rival, w) - w.chase * threat(game, after, rival, player, w)
        return value
    }

    /** Progress of the tokens that count towards winning; the others matter a little, as spares. */
    private fun race(places: IntArray, goal: Int, w: Taste): Double =
        places.sortedDescending().withIndex().sumOf { (i, x) -> (if (i < goal) 1.0 else w.spare) * if (x < 0) -w.yard else if (x > 50) x + w.lane else x.toDouble() }

    /** Steps [player] can expect to lose to [rival]'s next roll. */
    private fun threat(game: Ludo, places: Map<String, IntArray>, player: String, rival: String, w: Taste): Double {
        val mine = places.getValue(player)
        return mine.withIndex().sumOf { (i, x) ->
            val at = game.square(player, x) ?: return@sumOf 0.0
            if (at % 13 in Ludo.SAFE || mine.count { it == x } > 1) return@sumOf 0.0
            val chance = places.getValue(rival).sumOf { r ->
                val gap = game.square(rival, r)?.let { (at - it).mod(52) } ?: 0
                if (gap == 0 || r + gap > 50) 0.0 else if (gap < 6) 1 / 6.0 else if (gap == 6) 1 / 5.0 else if (gap <= 12) 1 / 36.0 else 0.0
            }
            val lost = race(mine, game.goal, w) - race(IntArray(4) { if (it == i) -1 else mine[it] }, game.goal, w)
            minOf(chance, 1.0) * lost
        }
    }
}
