package lastcard

/** Runs the same server on a computer: ./gradlew :core:dev */
fun main() {
    val s = GameServer(8080, onTable = { println("TABLE $it") }) { listOf("192.168.43.1") }
    s.start()
    println("HOST ${s.hostUrl}")
    Thread.currentThread().join()
}
