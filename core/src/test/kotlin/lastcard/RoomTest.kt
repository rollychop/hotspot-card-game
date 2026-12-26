package lastcard

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import kotlin.test.*

class RoomTest {
    private fun last(c: Conn): JsonObject { var s = ""; while (true) s = c.out.tryReceive().getOrNull() ?: break; return Json.parseToJsonElement(s).jsonObject }
    private fun JsonObject.text(k: String) = getValue(k).jsonPrimitive.content
    private fun say(vararg p: Pair<String, Any>) = buildJsonObject { for ((k, v) in p) if (v is Boolean) put(k, v) else put(k, "$v") }

    @Test fun hostCanStopAGameEarly() = runBlocking {
        val scope = CoroutineScope(Job())
        for (game in GameKind.entries) {
            val room = Room(scope, "secret", { emptyList() })
            val a = Conn(); val b = Conn()
            val host = room.hello(a, "token-host", "Host", "secret", 0, null)!!
            val guest = room.hello(b, "token-guest", "Guest", null, 1, null)!!
            room.handle(host, say("t" to "game", "game" to game.id))
            room.handle(host, say("t" to "start"))
            last(a).let { assertEquals("playing", it.text("phase")); assertEquals("1", it.text("round")) }
            // Without saying so on purpose, a running game stays as it is, and a guest can never stop it.
            room.handle(host, say("t" to "start")); room.handle(host, say("t" to "lobby")); room.handle(guest, say("t" to "lobby", "stop" to true))
            last(a).let { assertEquals("playing", it.text("phase")); assertEquals("1", it.text("round")) }
            room.handle(host, say("t" to "start", "stop" to true))
            last(b).let { assertEquals("playing", it.text("phase")); assertEquals("2", it.text("round")) }
            room.handle(host, say("t" to "lobby", "stop" to true))
            last(b).let { assertEquals("lobby", it.text("phase")); assertEquals(2, it.getValue("players").jsonArray.size) }
        }
        scope.cancel()
    }

    @Test fun theHostsNotificationsFollowTheTable() = runBlocking {
        val scope = CoroutineScope(Job())
        val seen = mutableListOf<TableNow?>()
        val room = Room(scope, "secret", { emptyList() }, onNow = { seen += it })
        val host = room.hello(Conn(), "token-host", "Host", "secret", 0, null)!!
        room.handle(host, say("t" to "game", "game" to "dots"))
        room.handle(host, say("t" to "addBot"))
        assertEquals(TableNow("Dots and Boxes", false, emptyMap(), null, false), seen.last())
        val guest = room.hello(Conn(), "token-guest", "Guest", null, 1, null)!!
        assertEquals(mapOf(guest.id to "Guest"), seen.last()!!.guests)
        val before = seen.size
        room.handle(host, say("t" to "react", "e" to 1)); room.handle(host, say("t" to "here"))
        assertEquals(before, seen.size, "nothing new, nothing said")
        room.handle(host, say("t" to "start"))
        seen.last()!!.let { assertTrue(it.playing); assertEquals(it.turn == "Host", it.hostsTurn) }
        room.handle(host, say("t" to "close"))
        assertNull(seen.last())
        // Practice is nobody else's business.
        val again = room.hello(Conn(), "token-host", "Host", "secret", 0, null)!!
        val open = seen.size
        room.handle(again, buildJsonObject { put("t", "solo"); putJsonArray("bots") { addJsonObject { put("name", "Asha") } } })
        assertEquals(listOf<TableNow?>(null), seen.drop(open))
        scope.cancel()
    }

    @Test fun onlyTheHostTurnsMoveHintsOn() = runBlocking {
        val scope = CoroutineScope(Job())
        val room = Room(scope, "secret", { emptyList() })
        val a = Conn(); val b = Conn()
        val host = room.hello(a, "token-host", "Host", "secret", 0, null)!!
        val guest = room.hello(b, "token-guest", "Guest", null, 1, null)!!
        room.handle(host, say("t" to "start"))
        assertEquals("false", last(b).text("hints"))
        room.handle(guest, say("t" to "hints", "on" to true))
        assertEquals("false", last(b).text("hints"))
        room.handle(host, say("t" to "hints", "on" to true))
        last(b).let { assertEquals("true", it.text("hints")); assertEquals("playing", it.text("phase")) }
        scope.cancel()
    }

    private fun JsonObject.player(name: String) = getValue("players").jsonArray.map { it.jsonObject }.first { it.text("name") == name }

    @Test fun anyoneCanGoFirstAndThenItRotates() = runBlocking {
        val scope = CoroutineScope(Job())
        val first = mutableSetOf<String>()
        repeat(60) {
            val room = Room(scope, "secret", { emptyList() })
            val a = Conn()
            val host = room.hello(a, "token-host", "Host", "secret", 0, null)!!
            room.hello(Conn(), "token-guest", "Guest", null, 1, null)
            room.handle(host, say("t" to "start"))
            val one = last(a).text("turn")
            first += one
            room.handle(host, say("t" to "start", "stop" to true))
            assertNotEquals(one, last(a).text("turn"))
        }
        assertEquals(2, first.size)
        scope.cancel()
    }

    @Test fun theTableSeesWhySomebodyIsAway() = runBlocking {
        val scope = CoroutineScope(Job())
        val room = Room(scope, "secret", { emptyList() })
        val a = Conn(); val b = Conn(); val c = Conn()
        room.hello(a, "token-host", "Host", "secret", 0, null)!!
        val guest = room.hello(b, "token-guest", "Guest", null, 1, null)!!
        assertEquals("true", last(a).player("Guest").text("on"))
        room.handle(guest, say("t" to "away"))
        assertEquals("hidden", last(a).player("Guest").text("why"))
        room.handle(guest, say("t" to "here"))
        assertEquals("true", last(a).player("Guest").text("on"))
        room.gone(guest, b)
        assertEquals("lost", last(a).player("Guest").text("why"))
        // The same phone gets the same seat, and a late goodbye from its old connection changes nothing.
        assertSame(guest, room.hello(c, "token-guest", "", null, 1, null))
        room.gone(guest, b)
        assertEquals("true", last(a).player("Guest").text("on"))
        room.handle(guest, say("t" to "away", "why" to "closed")); room.gone(guest, c)
        assertEquals("closed", last(a).player("Guest").text("why"))
        scope.cancel()
    }

    @Test fun anAwayPlayerNeverHoldsUpTheTableAndHearsAboutIt() = runBlocking {
        val scope = CoroutineScope(Job())
        val room = Room(scope, "secret", { emptyList() }, awayDelay = 40)
        val a = Conn(); val b = Conn()
        val host = room.hello(a, "token-host", "Host", "secret", 0, null)!!
        val guest = room.hello(b, "token-guest", "Guest", null, 1, null)!!
        room.handle(host, say("t" to "rules", "timer" to 0))
        room.handle(host, say("t" to "start"))
        if (last(a).text("turn") == host.id) { room.handle(host, say("t" to "draw")); room.handle(host, say("t" to "pass")) }
        room.handle(guest, say("t" to "away"))
        withTimeout(5000) { while (last(a).text("turn") != host.id) { delay(120); room.handle(host, say("t" to "here")) } }
        while (b.out.tryReceive().isSuccess) Unit
        room.handle(guest, say("t" to "here"))
        assertEquals("note", Json.parseToJsonElement(b.out.tryReceive().getOrThrow()).jsonObject.text("t"))
        scope.cancel()
    }

    @Test fun aGameAloneWaitsForYou() = runBlocking {
        val scope = CoroutineScope(Job())
        val room = Room(scope, "secret", { emptyList() }, awayDelay = 20)
        val a = Conn()
        val host = room.hello(a, "token-host", "Host", "secret", 0, null)!!
        room.handle(host, say("t" to "local", "people" to 0)) // refused: nobody listed
        room.handle(host, say("t" to "rules", "timer" to 0))
        room.handle(host, buildJsonObject { put("t", "local"); putJsonArray("people") { repeat(2) { add(buildJsonObject { put("name", "P$it") }) } } })
        val turn = last(a).text("turn")
        room.handle(host, say("t" to "away")); delay(300)
        room.handle(host, say("t" to "here"))
        assertEquals(turn, last(a).text("turn"))
        scope.cancel()
    }

    @Test fun practiceSeatsTheBotsYouPicked() = runBlocking {
        val scope = CoroutineScope(Job())
        for (game in GameKind.entries) for (count in 1..3) {
            val room = Room(scope, "secret", { emptyList() })
            val a = Conn()
            val host = room.hello(a, "token-host", "Asha", "secret", 0, null)!!
            room.handle(host, say("t" to "game", "game" to game.id))
            room.handle(host, say("t" to "solo")) // refused: no bots listed
            room.handle(host, buildJsonObject { put("t", "solo"); putJsonArray("bots") { repeat(count) { add(buildJsonObject { put("name", "Asha"); put("face", it) }) } } })
            last(a).let {
                assertEquals("playing", it.text("phase")); assertEquals("true", it.text("solo"))
                assertEquals(listOf("Asha", "Asha 2", "Asha 3", "Asha 4").take(count + 1), it.getValue("players").jsonArray.map { p -> p.jsonObject.text("name") })
                assertEquals(count, it.getValue("players").jsonArray.count { p -> p.jsonObject.text("bot") == "true" })
            }
        }
        scope.cancel()
    }
}
