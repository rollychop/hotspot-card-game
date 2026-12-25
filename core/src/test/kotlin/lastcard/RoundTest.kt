package lastcard

import kotlin.random.Random
import kotlin.test.*

class RoundTest {
    private fun Round.allCards() = hands.values.flatten() + pile + discard

    @Test fun deckIsStandard() {
        val d = fullDeck()
        assertEquals(108, d.size)
        assertEquals(4, d.count { it.kind == "+4" })
        assertEquals(8, d.count { it.kind == "+2" })
        assertEquals(4, d.count { it.kind == "0" })
    }

    @Test fun thousandsOfGamesFinishAndNeverLoseACard() {
        for (seed in 0 until 3000) {
            val rng = Random(seed)
            val r = Round((1..(2 + seed % 5)).map { "p$it" }, rng, seed)
            var turns = 0
            while (r.winner == null) {
                val p = r.current
                val before = r.top
                val c = Bot.choose(r, p)
                if (rng.nextInt(3) > 0) r.call(p)
                val err = if (c != null) r.play(p, c.first.id, c.second) else if (r.drawn != null) r.pass(p) else r.draw(p)
                assertNull(err, "seed $seed after $before")
                if (rng.nextBoolean()) r.exposed?.let { e -> r.catch(r.players.first { it != e }) }
                assertEquals(108, r.allCards().map { it.id }.toSet().size)
                assertEquals(108, r.allCards().size)
                assertTrue(++turns < 5000, "seed $seed never ends")
            }
            assertTrue(r.hands.getValue(r.winner!!).isEmpty())
        }
    }

    /** Finds a deal where the first player can play [kind] straight away. */
    private fun dealWith(n: Int, kind: String): Pair<Round, Card> {
        for (seed in 0 until 5000) {
            val r = Round((1..n).map { "p$it" }, Random(seed))
            r.hands.getValue("p1").find { it.kind == kind && r.fits("p1", it) }?.let { return r to it }
        }
        error("no deal")
    }

    @Test fun actionCards() {
        dealWith(3, "skip").let { (r, c) -> assertNull(r.play("p1", c.id, null)); assertEquals("p3", r.current) }
        dealWith(3, "rev").let { (r, c) -> assertNull(r.play("p1", c.id, null)); assertEquals("p3", r.current) }
        dealWith(2, "rev").let { (r, c) -> assertNull(r.play("p1", c.id, null)); assertEquals("p1", r.current) }
        dealWith(3, "+2").let { (r, c) ->
            r.play("p1", c.id, null); assertEquals("p3", r.current); assertEquals(9, r.hands.getValue("p2").size)
        }
        dealWith(3, "+4").let { (r, c) ->
            assertNotNull(r.play("p1", c.id, null), "needs a colour")
            r.play("p1", c.id, Suit.G)
            assertEquals(Suit.G, r.suit); assertEquals("p3", r.current); assertEquals(11, r.hands.getValue("p2").size)
        }
    }

    @Test fun wildDrawFourIsRefusedWhileHoldingTheColour() {
        for (seed in 0 until 5000) {
            val r = Round(listOf("p1", "p2"), Random(seed))
            val h = r.hands.getValue("p1")
            val four = h.find { it.kind == "+4" } ?: continue
            if (h.none { it.suit == r.suit }) continue
            assertNotNull(r.play("p1", four.id, Suit.R)); assertEquals("p1", r.current)
            return
        }
    }

    @Test fun outOfTurnMovesAreRefused() {
        val r = Round(listOf("p1", "p2"), Random(1))
        assertNotNull(r.draw("p2")); assertNotNull(r.pass("p1"))
        assertNotNull(r.play("p2", r.hands.getValue("p2")[0].id, Suit.R))
        assertNotNull(r.play("p1", r.hands.getValue("p2")[0].id, Suit.R))
    }

    @Test fun forgettingToCallCanBeCaughtOnce() {
        for (seed in 0 until 500) {
            val r = Round(listOf("p1", "p2", "p3"), Random(seed))
            while (r.winner == null && r.exposed == null) {
                val c = Bot.choose(r, r.current)
                if (c != null) r.play(r.current, c.first.id, c.second) else if (r.drawn != null) r.pass(r.current) else r.draw(r.current)
            }
            val e = r.exposed ?: continue
            assertNotNull(r.catch(e))
            val other = r.players.first { it != e }
            assertNull(r.catch(other)); assertEquals(3, r.hands.getValue(e).size); assertNotNull(r.catch(other))
            return
        }
        fail("never exposed")
    }
}
