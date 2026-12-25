package lastcard

import kotlin.random.Random

/** r, y, g, b. Wild cards have no colour of their own. */
enum class Suit { R, Y, G, B }

data class Card(val id: Int, val suit: Suit?, val kind: String) {
    val points: Int
        get() = when (kind) {
            "skip", "rev", "+2" -> 20
            "wild", "+4" -> 50
            else -> kind.toInt()
        }
}

data class Event(
    val type: String,
    val player: String? = null,
    val card: Card? = null,
    val count: Int = 0,
    val by: String? = null,
)

fun fullDeck(): List<Card> {
    val cards = mutableListOf<Card>()
    fun add(suit: Suit?, kind: String) { cards += Card(cards.size, suit, kind) }
    for (s in Suit.entries) {
        add(s, "0")
        repeat(2) {
            for (n in 1..9) add(s, "$n")
            add(s, "skip"); add(s, "rev"); add(s, "+2")
        }
    }
    repeat(4) { add(null, "wild"); add(null, "+4") }
    return cards
}

/** One deal of the game. Pure rules: no networking, no timers. Actions return an error message or null. */
class Round(val players: List<String>, private val rng: Random, first: Int = 0) {
    val hands: Map<String, MutableList<Card>> = players.associateWith { mutableListOf() }
    val pile = ArrayDeque(fullDeck().shuffled(rng))
    val discard = mutableListOf<Card>()
    var suit: Suit; private set
    var direction = 1; private set
    private var turnIndex = first % players.size
    /** The card the current player just drew and may still play. */
    var drawn: Card? = null; private set
    val called = mutableSetOf<String>()
    /** Went down to one card without calling it. Can be caught until the next player acts. */
    var exposed: String? = null; private set
    var winner: String? = null; private set
    /** Counts plays, draws and passes. */
    var actions = 0; private set
    private val events = mutableListOf<Event>()

    val current: String get() = players[turnIndex]
    val top: Card get() = discard.last()

    init {
        repeat(7) { for (p in players) hands.getValue(p) += pile.removeFirst() }
        // Always open on a number card so nobody is hit before their first turn.
        val i = pile.indexOfFirst { it.suit != null && it.kind[0].isDigit() }
        val start = pile.removeAt(i)
        discard += start
        suit = start.suit!!
        events += Event("deal")
    }

    fun takeEvents(): List<Event> = events.toList().also { events.clear() }

    fun fits(player: String, card: Card): Boolean = when (card.kind) {
        "wild" -> true
        "+4" -> hands.getValue(player).none { it.suit == suit }
        else -> card.suit == suit || card.kind == top.kind
    }

    fun playable(player: String, card: Card): Boolean =
        winner == null && player == current && (drawn == null || drawn == card) && fits(player, card)

    fun canCall(player: String): Boolean {
        val hand = hands[player] ?: return false
        if (winner != null || player in called) return false
        return hand.size == 1 || (hand.size == 2 && hand.any { playable(player, it) })
    }

    fun play(player: String, cardId: Int, chosen: Suit?): String? {
        turnError(player)?.let { return it }
        val hand = hands.getValue(player)
        val card = hand.find { it.id == cardId } ?: return "That card is not in your hand"
        if (drawn != null && drawn != card) return "Play the card you drew, or pass"
        if (!fits(player, card)) {
            return if (card.kind == "+4") "You can use +4 only when you have no card of the current colour"
            else "That card doesn't match the colour or symbol"
        }
        if (card.suit == null && chosen == null) return "Pick a colour"

        begin(player)
        hand -= card
        discard += card
        suit = card.suit ?: chosen!!
        events += Event("play", player, card)
        if (hand.size == 1 && player !in called) exposed = player

        var steps = 1
        when (card.kind) {
            "rev" -> {
                direction = -direction
                events += Event("reverse")
                if (players.size == 2) { steps = 2; events += Event("skip", peek(1)) }
            }
            "skip" -> { steps = 2; events += Event("skip", peek(1)) }
            "+2" -> { steps = 2; give(peek(1), 2, "penalty") }
            "+4" -> { steps = 2; give(peek(1), 4, "penalty") }
        }
        if (hand.isEmpty()) {
            winner = player
            exposed = null
            events += Event("win", player)
        } else advance(steps)
        return null
    }

    fun draw(player: String): String? {
        turnError(player)?.let { return it }
        if (drawn != null) return "You already drew. Play that card or pass"
        begin(player)
        val card = give(player, 1, "draw").firstOrNull()
        if (card != null && fits(player, card)) drawn = card else advance(1)
        return null
    }

    fun pass(player: String): String? {
        turnError(player)?.let { return it }
        if (drawn == null) return "Draw a card first"
        begin(player)
        advance(1)
        return null
    }

    fun call(player: String): String? {
        if (!canCall(player)) return "You can call it when you are down to your last card"
        called += player
        if (exposed == player) exposed = null
        events += Event("call", player)
        return null
    }

    fun catch(by: String): String? {
        val target = exposed
        if (target == null || target == by || by !in hands) return "Too late!"
        exposed = null
        events += Event("caught", target, by = by)
        give(target, 2, "penalty")
        return null
    }

    fun pointsFor(player: String) = hands.filterKeys { it != player }.values.flatten().sumOf { it.points }

    private fun turnError(player: String) = when {
        winner != null -> "The round is over"
        player != current -> "It's not your turn"
        else -> null
    }

    private fun begin(player: String) {
        actions++
        if (exposed != player) exposed = null
    }

    private fun peek(steps: Int) = players[(turnIndex + direction * steps).mod(players.size)]

    private fun advance(steps: Int) {
        turnIndex = (turnIndex + direction * steps).mod(players.size)
        drawn = null
    }

    private fun give(player: String, n: Int, type: String): List<Card> {
        val got = mutableListOf<Card>()
        repeat(n) {
            if (pile.isEmpty() && discard.size > 1) {
                val last = discard.removeLast0()
                pile.addAll(discard.shuffled(rng))
                discard.clear()
                discard += last
                events += Event("shuffle")
            }
            pile.removeFirstOrNull()?.let { got += it }
        }
        hands.getValue(player) += got
        if (got.isNotEmpty()) called -= player
        if (got.isNotEmpty() || type == "penalty") events += Event(type, player, count = got.size)
        return got
    }

    // MutableList.removeLast() resolves to a Java 21 method that older Android versions don't have.
    private fun MutableList<Card>.removeLast0(): Card = removeAt(lastIndex)
}

/** A simple but sensible computer player. */
object Bot {
    fun choose(round: Round, player: String): Pair<Card, Suit?>? {
        val hand = round.hands.getValue(player)
        val options = hand.filter { round.playable(player, it) }
        if (options.isEmpty()) return null
        val best = hand.filter { it.suit != null }.groupingBy { it.suit!! }.eachCount().maxByOrNull { it.value }?.key ?: Suit.entries.random()
        val card = options.maxByOrNull { c ->
            // Keep wilds for later, prefer the colour we hold most of.
            (if (c.suit == null) -100 else c.points) + (if (c.suit == best) 5 else 0)
        }!!
        return card to if (card.suit == null) best else null
    }
}
