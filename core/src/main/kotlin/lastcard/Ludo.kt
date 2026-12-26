package lastcard

import kotlin.random.Random

/**
 * Ludo. A token's place is counted from its own start: -1 in the yard, 0..50 on the shared track,
 * 51..55 in its home column and 56 home. The first player with [goal] tokens home wins. Pure rules, like [Round].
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
    private var sixes = 0
    var winner: String? = null; private set
    var actions = 0; private set
    private val events = mutableListOf<Event>()

    val current: String get() = players[turnIndex]

    fun takeEvents(): List<Event> = events.toList().also { events.clear() }

    /** The square on the shared track, or null when the token is somewhere no one can catch it. */
    fun square(player: String, place: Int): Int? = if (place in 0..50) (slots.getValue(player) * 13 + place) % 52 else null

    fun moves(player: String): List<Int> =
        if (winner != null || player != current || !choosing) emptyList() else fitting(player)

    private fun fitting(player: String) = places.getValue(player).indices.filter { canGo(places.getValue(player)[it]) }
    private fun canGo(place: Int) = if (place < 0) die == 6 else place + die <= HOME

    fun roll(player: String, value: Int = rng.nextInt(1, 7)): String? {
        turnError(player)?.let { return it }
        if (choosing) return "Pick a token to move"
        actions++
        die = value
        rolls.getValue(player)[value - 1]++
        sixes = if (die == 6) sixes + 1 else 0
        events += Event("roll", player, die)
        if (sixes == 3) {
            events += Event("sixes", player)
            nextTurn()
            return null
        }
        choosing = true
        val options = fitting(player)
        val places = places.getValue(player)
        // Nothing to decide: move straight away.
        if (options.isEmpty()) { events += Event("stuck", player); endMove(again = false) }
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
        sixes = 0
        turnIndex = (turnIndex + 1) % players.size
    }

    private fun turnError(player: String) = when {
        winner != null -> "The game is over"
        player != current -> "It's not your turn"
        else -> null
    }

    companion object {
        const val HOME = 56
        /** Start squares and stars, counted from each corner's start. */
        val SAFE = setOf(0, 8)
    }
}

object LudoBot {
    fun choose(game: Ludo, player: String, level: Int = 1): Int {
        val options = game.moves(player)
        if (level == 0) return options.random()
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
            if (level == 2) value += danger(game, player, from) - danger(game, player, to)
            value
        }!!
    }

    /** How much we'd lose at [place], weighed by how many rivals are within one roll behind it. */
    private fun danger(game: Ludo, player: String, place: Int): Int {
        val at = game.square(player, place) ?: return 0
        if (at % 13 in Ludo.SAFE) return 0
        val near = game.players.filter { it != player }.sumOf { p ->
            game.places.getValue(p).count { x -> game.square(p, x)?.let { (at - it).mod(52) in 1..6 && x + (at - it).mod(52) <= 50 } ?: false }
        }
        return near * (20 + place)
    }
}
