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
            while (g.winner == null) {
                val p = g.current
                assertNull(if (g.choosing) g.move(p, LudoBot.choose(g, p, seed % 3)) else g.roll(p))
                assertTrue(g.places.values.all { t -> t.all { it in -1..Ludo.HOME } })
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

    @Test fun threeSixesLoseTheTurn() {
        val g = game()
        g.roll("p1", 6); g.roll("p1", 6); if (g.choosing) g.move("p1", 0)
        val before = g.places.getValue("p1").toList()
        g.roll("p1", 6)
        assertEquals("p2", g.current); assertEquals(before, g.places.getValue("p1").toList())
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
        // Fair dice go over 60 about once in a hundred billion runs.
        for (counts in all) { val even = counts.sum() / 6.0; assertTrue(counts.sumOf { (it - even) * (it - even) / even } < 60, counts.toList().toString()) }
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
