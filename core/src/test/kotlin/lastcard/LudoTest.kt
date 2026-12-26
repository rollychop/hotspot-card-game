package lastcard

import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom
import kotlin.test.*

class LudoTest {
    @Test fun thousandsOfGamesFinish() {
        for (seed in 0 until 2000) {
            val rng = Random(seed)
            val g = Ludo((1..(2 + seed % 3)).map { "p$it" }, rng, seed, listOf(1, 2, 4)[seed / 3 % 3])
            var turns = 0
            val sixes = g.players.associateWith { 0 }.toMutableMap()
            while (g.winner == null) {
                val p = g.current
                val rolling = !g.choosing
                assertNull(if (rolling) g.roll(p) else g.move(p, LudoBot.choose(g, p, seed % 3)))
                assertTrue(g.places.values.all { t -> t.all { it in -1..Ludo.HOME } })
                if (rolling) sixes[p] = if (g.die == 6) sixes.getValue(p) + 1 else 0
                assertTrue(sixes.getValue(p) < 3)
                assertTrue(++turns < 20000, "seed $seed never ends")
            }
            assertEquals(g.goal, g.places.getValue(g.winner!!).count { it == Ludo.HOME })
        }
    }

    private fun game(n: Int = 2) = Ludo((1..n).map { "p$it" }, Random(1))

    @Test fun needsASixToComeOut() {
        val g = game()
        g.roll("p1", 5); assertEquals("p2", g.current)
        g.roll("p2", 6) // every token is in the yard, so the choice is made for the player
        assertEquals(0, g.places.getValue("p2")[0]); assertEquals("p2", g.current)
    }

    @Test fun aThirdSixIsRolledAgain() {
        val seen = (0 until 200).map { seed ->
            val g = Ludo(listOf("p1", "p2"), Random(seed))
            repeat(2) { g.roll("p1", 6); assertEquals(6, g.die); if (g.choosing) g.move("p1", 0) }
            g.roll("p1", 6); g.die
        }
        assertEquals((1..5).toSet(), seen.toSet())
        val g = game()
        repeat(2) { g.roll("p1", 6); if (g.choosing) g.move("p1", 0) }
        g.roll("p1", 6)
        assertEquals(6 + g.die, g.places.getValue("p1")[0], "the new number is the one that is played")
        assertEquals(2, g.rolls.getValue("p1")[5]); assertEquals(3, g.rolls.getValue("p1").sum()); assertEquals("p2", g.current)
    }

    @Test fun ownTokensMayShareAnySquare() {
        val g = game(); val mine = g.places.getValue("p1")
        mine[0] = 9; mine[1] = 6
        g.roll("p1", 3); assertEquals(listOf(0, 1), g.moves("p1")); assertNull(g.move("p1", 1)); assertEquals(listOf(9, 9), mine.take(2))
        g.roll("p2", 1)
        mine[0] = 0; mine[1] = -1; mine[2] = 56; mine[3] = 56
        g.roll("p1", 6); assertNull(g.move("p1", 1)); assertEquals(listOf(0, 0), mine.take(2), "a second token comes out onto the first")
    }

    /** Puts p2's first two tokens on the square where p1 would be at [place]. */
    private fun block(g: Ludo, place: Int) { val at = (place - 26).mod(52); g.places.getValue("p2").let { it[0] = at; it[1] = at } }

    @Test fun aBlockCannotBeTakenOrPassed() {
        for (n in 3..5) {
            val g = game(); g.places.getValue("p1")[0] = 27; block(g, 30)
            g.roll("p1", n)
            assertEquals(27, g.places.getValue("p1")[0]); assertEquals(4, g.places.getValue("p2")[0]); assertEquals("p2", g.current)
        }
        val g = game(); g.places.getValue("p1")[0] = 27; block(g, 30)
        g.roll("p1", 2); assertEquals(29, g.places.getValue("p1")[0], "up to the block is fine")
        g.roll("p2", 5) // both are on one square, so one moves by itself and the block is gone
        g.roll("p1", 1); assertEquals(-1, g.places.getValue("p2")[1], "a token left alone can be taken")
    }

    @Test fun ownBlocksAndBlocksOnSafeSquaresLetYouPass() {
        val own = game(); own.places.getValue("p1").let { it[0] = 27; it[1] = 30; it[2] = 30; it[3] = 56 }
        own.roll("p1", 5); assertNull(own.move("p1", 0)); assertEquals(32, own.places.getValue("p1")[0])
        for (safe in listOf(26, 34)) {
            val g = game(); g.places.getValue("p1")[0] = safe - 2; block(g, safe)
            g.roll("p1", 3); assertEquals(safe + 1, g.places.getValue("p1")[0])
        }
    }

    @Test fun aSixRollsAgainEvenWithNoMove() {
        val g = game(); g.places.getValue("p1").let { it[0] = 54; it[1] = 56; it[2] = 56; it[3] = 56 }
        g.roll("p1", 6); assertEquals("p1", g.current); assertFalse(g.choosing)
        g.roll("p1", 2); assertEquals("p1", g.winner)
    }

    @Test fun ownTokensMayShareTheWayHome() {
        val g = game(); val mine = g.places.getValue("p1")
        mine[0] = 52; mine[1] = 49
        g.roll("p1", 3); assertEquals(listOf(0, 1), g.moves("p1"))
        assertNull(g.move("p1", 1)); assertEquals(listOf(52, 52), mine.take(2))
    }

    @Test fun landingOnARivalSendsItBackAndRollsAgain() {
        val g = game()
        g.places.getValue("p1")[0] = 20
        g.places.getValue("p2")[0] = (g.square("p1", 23)!! - 26).mod(52)
        assertEquals(g.square("p1", 23), g.square("p2", g.places.getValue("p2")[0]))
        g.roll("p1", 3)
        assertEquals(-1, g.places.getValue("p2")[0]); assertEquals("p1", g.current)
    }

    @Test fun starsAreSafe() {
        val g = game()
        g.places.getValue("p1")[0] = 20
        g.places.getValue("p2")[0] = (g.square("p1", 21)!! - 26).mod(52)
        g.roll("p1", 1)
        assertTrue(g.places.getValue("p2")[0] >= 0); assertEquals("p2", g.current)
    }

    @Test fun homeNeedsTheExactNumber() {
        val g = game()
        g.places.getValue("p1")[0] = 54
        g.roll("p1", 3); assertEquals(54, g.places.getValue("p1")[0]); assertEquals("p2", g.current)
        g.roll("p2", 1)
        g.roll("p1", 2); assertEquals(Ludo.HOME, g.places.getValue("p1")[0]); assertEquals("p1", g.current, "coming home rolls again")
    }

    @Test fun everyRollIsCounted() {
        val g = game()
        g.roll("p1", 5); g.roll("p2", 5); g.roll("p1", 1)
        assertNotNull(g.roll("p1"), "a refused roll")
        assertEquals(listOf(1, 0, 0, 0, 1, 0), g.rolls.getValue("p1").toList())
        assertEquals(listOf(0, 0, 0, 0, 1, 0), g.rolls.getValue("p2").toList())
    }

    @Test fun peopleAndBotsGetTheSameFairDice() {
        val rng = SecureRandom().asKotlinRandom()
        val all = List(2) { IntArray(6) }
        repeat(2000) {
            val g = Ludo(listOf("p1", "p2"), rng, it, 4)
            while (g.winner == null) { val p = g.current; if (g.choosing) g.move(p, LudoBot.choose(g, p, if (p == "p1") 2 else 0)) else g.roll(p) }
            g.players.forEachIndexed { i, p -> g.rolls.getValue(p).forEachIndexed { n, c -> all[i][n] += c } }
        }
        // After two sixes a third can't come, so 7 of 43 rolls are sixes. Fair dice go over 60 about once in a hundred billion runs.
        for (counts in all) {
            val chance = List(6) { if (it == 5) 7 / 43.0 else 7.2 / 43.0 }
            assertTrue(counts.withIndex().sumOf { (i, c) -> val due = counts.sum() * chance[i]; (c - due) * (c - due) / due } < 60, counts.toList().toString())
        }
    }

    @Test fun sharpBotsBeatNormalOnes() {
        for (goal in listOf(1, 2, 4)) {
            val wins = (0 until 2000).count { n ->
                val g = Ludo(listOf("p1", "p2"), Random(n), n / 2, goal)
                val sharp = "p${1 + n % 2}"
                while (g.winner == null) { val p = g.current; if (g.choosing) g.move(p, LudoBot.choose(g, p, if (p == sharp) 2 else 1)) else g.roll(p) }
                g.winner == sharp
            }
            assertTrue(wins > 1040, "goal $goal: $wins of 2000")
        }
    }

    @Test fun movesOutOfTurnAreRefused() {
        val g = game()
        assertNotNull(g.roll("p2")); assertNotNull(g.move("p1", 0))
    }
}
