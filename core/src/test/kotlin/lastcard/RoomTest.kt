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
}
