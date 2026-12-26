package lastcard

import kotlinx.serialization.json.*
import kotlin.random.Random
import kotlin.test.*

class BoardGamesTest {
    private fun names(n: Int) = (1..n).map { "p$it" }
    private fun move(t: String, key: String, v: Int) = buildJsonObject { put("t", t); put(key, v) }
    private fun Match.types() = takeEvents().map { it.str("type") }

    /** Four players block each other a lot, so a full board is settled by lines of three. */
    @Test fun fourInARowSeldomDrawsWithMorePlayers() {
        for (n in 3..4) {
            val wins = (0 until 200).groupingBy { play(Four(names(n)), it, List(n) { 1 }) }.eachCount()
            println("Four with $n players: $wins")
            assertTrue((wins[null] ?: 0) < 5, "$n players: $wins")
        }
    }

    /** Plays to the end. Seat [i] plays at `levels[i]`. */
    private fun play(g: Match, seed: Int, levels: List<Int>): String? {
        val rng = Random(seed)
        var turns = 0
        while (!g.over) {
            val before = g.actions
            g.autoMove(g.current, levels[g.players.indexOf(g.current)], false, rng)
            assertEquals(before + 1, g.actions, "a bot made a move that isn't allowed")
            assertTrue(++turns < 5000, "seed $seed never ends")
        }
        assertEquals(if (g.winner == null) "draw" else "win", g.types().last())
        return g.winner
    }

    @Test fun everyGameFinishes() {
        for (kind in GameKind.entries.drop(2)) for (seed in 0 until 300) {
            val n = 2 + seed % 3
            play(kind.start(names(n), Random(seed), seed, kind.tidy(JsonObject(emptyMap()))), seed, List(n) { if (n > 2) seed % 3 else seed % 2 })
        }
    }

    @Test fun strongerBotsWinMore() {
        for (kind in listOf(GameKind.DOTS, GameKind.FOUR)) for (level in 1..2) {
            var strong = 0; var weak = 0
            for (seed in 0 until 60) {
                val w = play(kind.start(names(2), Random(seed), seed, kind.tidy(JsonObject(emptyMap()))), seed, listOf(level, level - 1))
                if (w == "p1") strong++ else if (w == "p2") weak++
            }
            println("$kind level $level beats ${level - 1}: $strong to $weak")
            assertTrue(strong > weak * 1.5, "$kind level $level: $strong to $weak")
        }
    }

    @Test fun onlyTheCurrentPlayerMoves() {
        val g = Four(names(2))
        assertNotNull(g.act("p2", move("drop", "col", 0)))
        assertNull(g.act("p1", move("drop", "col", 0)))
        assertEquals("p2", g.current)
        assertNotNull(g.act("p2", move("drop", "col", 7)))
        assertEquals("p2", g.current)
    }

    @Test fun snakesAndLadders() {
        val g = Snakes(names(2), Random(1))
        g.roll("p1", 6) // only a 1 opens
        assertEquals(0, g.places["p1"]); assertEquals(listOf("roll", "stuck"), g.types()); assertEquals("p2", g.current)
        g.roll("p2", 1); assertEquals(1, g.places["p2"]); assertEquals("p1", g.current); g.takeEvents()
        g.roll("p1", 1); g.takeEvents()
        g.roll("p2", 1) // to 2, up to 22
        assertEquals(22, g.places["p2"]); assertEquals(listOf("roll", "move", "ladder"), g.types())
        g.roll("p1", 6); assertEquals(29, g.places["p1"]); assertEquals("p2", g.current) // a six gives no extra roll
        g.roll("p2", 1); g.roll("p1", 2); assertEquals(10, g.places["p1"]) // 31 is a snake
    }

    @Test fun snakesBoardIsSound() {
        val ends = Snakes.JUMPS.values
        assertTrue(Snakes.JUMPS.keys.none { it in ends } && ends.toSet().size == ends.size)
        assertTrue((Snakes.JUMPS.keys + ends).all { it in 2..99 })
    }

    @Test fun lastSquareNeedsTheExactRoll() {
        for (exact in listOf(true, false)) {
            val g = Snakes(names(2), Random(1), exact = exact)
            // 0, 1, 7 -> 29, 35, 41, 47, 53, 59, 65, 71, 77, 83, 89, 94, 99
            for (n in listOf(1, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 5, 5)) g.roll("p1", n)
            assertEquals(99, g.places["p1"])
            g.roll("p1", 2)
            assertEquals(if (exact) 99 else 100, g.places["p1"]); assertEquals(!exact, g.over)
        }
    }

    @Test fun closingABoxGivesAnotherTurn() {
        val g = Dots(names(2), n = 4)
        // The top left box: above 0, below 4, left 20, right 21.
        for ((p, l) in listOf("p1" to 0, "p2" to 4, "p1" to 20)) assertNull(g.act(p, move("line", "line", l)))
        assertNotNull(g.act("p2", move("line", "line", 20)))
        g.act("p2", move("line", "line", 21))
        assertEquals(1, g.claimed("p2")); assertEquals("p2", g.current)
    }

    @Test fun fourInALineWins() {
        val g = Four(names(2))
        for (c in listOf(0, 0, 1, 1, 2, 2, 3)) assertNull(g.act(g.current, move("drop", "col", c)))
        assertEquals("p1", g.winner)
        assertNotNull(g.act("p2", move("drop", "col", 4)))
    }

    @Test fun aDrawHasNoWinner() {
        val draws = (0 until 400).count { seed -> play(Dots(names(2), n = 4), seed, listOf(1, 1)) == null }
        assertTrue(draws in 1..200, "$draws of 400 games were drawn")
    }
}
