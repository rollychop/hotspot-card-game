package app.pattaparty

import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.security.MessageDigest
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class ReleaseTest {
    private val apk = ByteArray(300_000) { (it * 7).toByte() }
    private val sum = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }

    /** Answers one request, then closes. */
    private fun serve(status: String, body: ByteArray, length: Int = body.size): String {
        val s = ServerSocket(0)
        thread(isDaemon = true) {
            s.use { it.accept().use { c ->
                val lines = c.getInputStream().bufferedReader()
                while (!lines.readLine().isNullOrEmpty()) Unit
                c.getOutputStream().run { write("HTTP/1.1 $status\r\nContent-Length: $length\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
            } }
        }
        return "http://127.0.0.1:${s.localPort}/"
    }

    private fun release(url: String, size: Int = apk.size, sha: String? = sum) = Release("2.0", "", url, size.toLong(), sha)
    private fun target() = File(createTempDirectory().toFile(), "a.apk")

    @Test fun comparesVersionsAsNumbers() {
        assertTrue(Release.newer("1.10", "1.9"))
        assertTrue(Release.newer("1.12.1", "1.12"))
        assertTrue(Release.newer("2.0", "1.12"))
        assertFalse(Release.newer("1.12", "1.12"))
        assertFalse(Release.newer("1.12.0", "1.12"))
        assertFalse(Release.newer("1.9", "1.12"))
        assertFalse(Release.newer("nonsense", "1.12"))
    }

    @Test fun readsARelease() {
        val r = Release.parse("""{"tag_name":"v1.13","body":"- New game\n","assets":[
            {"name":"PattaParty-1.13.aab","size":1,"browser_download_url":"https://x/a.aab"},
            {"name":"PattaParty-1.13.apk","size":42,"browser_download_url":"https://x/a.apk","digest":"sha256:ab"}]}""")
        assertEquals(Release("1.13", "- New game", "https://x/a.apk", 42, "ab"), r)
        assertEquals(r, Release.fromJson(r!!.toJson()))
    }

    @Test fun toleratesMissingParts() {
        assertNull(Release.parse("""{"tag_name":"v1.13","body":null,"assets":[]}"""))
        val r = Release.parse("""{"tag_name":"1.13","body":null,"assets":[{"name":"a.apk","size":4,"browser_download_url":"https://x","digest":null}]}""")
        assertEquals(Release("1.13", "", "https://x", 4, null), r)
        assertEquals(r, Release.fromJson(r!!.toJson()))
    }

    @Test fun noReleaseYetIsNotAnError() {
        assertNull(Release.latest(serve("404 Not Found", """{"message":"Not Found"}""".toByteArray())))
    }

    @Test fun otherAnswersAreErrors() {
        assertFailsWith<IOException> { Release.latest(serve("403 rate limit exceeded", ByteArray(0))) }
    }

    @Test fun downloads() {
        val to = target()
        var last = 0L
        release(serve("200 OK", apk)).download(to) { last = it }
        assertContentEquals(apk, to.readBytes())
        assertEquals(apk.size.toLong(), last)
    }

    @Test fun keepsNothingOfABadDownload() {
        val cut = apk.copyOf(1000)
        for (r in listOf(
            release(serve("200 OK", cut, apk.size)), // the connection drops
            release(serve("200 OK", cut)), // shorter than announced
            release(serve("200 OK", apk), size = 1000), // longer
            release(serve("200 OK", apk), sha = "00"),
            release(serve("500 Oops", ByteArray(0))),
        )) {
            val to = target()
            assertFailsWith<IOException> { r.download(to) {} }
            assertEquals(emptyList(), to.parentFile!!.list()!!.toList())
        }
    }
}
