package app.pattaparty

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A version published on GitHub Releases, with the APK attached to it. */
data class Release(val version: String, val notes: String, val url: String, val size: Long, val sha256: String?) {
    fun toJson(): String = JSONObject().put("version", version).put("notes", notes).put("url", url).put("size", size).put("sha256", sha256 ?: "").toString()

    /** Saves the APK to [to], which only appears once the whole file has arrived unchanged. */
    fun download(to: File, progress: (Long) -> Unit) {
        val part = File(to.path + ".part")
        val hash = MessageDigest.getInstance("SHA-256")
        try {
            open(url) { c ->
                c.inputStream.use { from ->
                    part.outputStream().use { out ->
                        val buffer = ByteArray(32 * 1024)
                        var done = 0L
                        while (true) {
                            val n = from.read(buffer)
                            if (n < 0) break
                            done += n
                            if (done > size) throw IOException("The file is larger than announced")
                            out.write(buffer, 0, n)
                            hash.update(buffer, 0, n)
                            progress(done)
                        }
                        if (done != size) throw IOException("The file is incomplete")
                    }
                }
            }
            val sum = hash.digest().joinToString("") { "%02x".format(it) }
            if (sha256 != null && !sha256.equals(sum, ignoreCase = true)) throw IOException("The file was changed on the way")
            if (!part.renameTo(to)) throw IOException("The file can't be saved")
        } finally {
            part.delete()
        }
    }

    companion object {
        const val LATEST = "https://api.github.com/repos/rollychop/hotspot-card-game/releases/latest"

        /** The newest published release, or null while there is none with an APK. */
        fun latest(from: String = LATEST): Release? = open(from) { c ->
            if (c.responseCode == 404) null else parse(c.inputStream.use { it.readBytes().decodeToString() })
        }

        fun parse(text: String): Release? {
            val r = JSONObject(text)
            val version = r.getString("tag_name").removePrefix("v")
            val assets = r.getJSONArray("assets")
            val apk = (0 until assets.length()).map(assets::getJSONObject).find { it.getString("name").endsWith(".apk") } ?: return null
            return Release(version, r.optString("body").takeIf { !r.isNull("body") }.orEmpty().trim(), apk.getString("browser_download_url"), apk.getLong("size"),
                apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"))
        }

        fun fromJson(text: String): Release? = runCatching {
            JSONObject(text).run { Release(getString("version"), getString("notes"), getString("url"), getLong("size"), getString("sha256").ifEmpty { null }) }
        }.getOrNull()

        /** 1.10 is newer than 1.9. */
        fun newer(a: String, b: String): Boolean {
            val x = numbers(a)
            val y = numbers(b)
            for (i in 0 until maxOf(x.size, y.size)) {
                val d = (x.getOrNull(i) ?: 0) - (y.getOrNull(i) ?: 0)
                if (d != 0) return d > 0
            }
            return false
        }

        private fun numbers(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

        private fun <T> open(url: String, use: (HttpURLConnection) -> T): T {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("User-Agent", "PattaParty") // Android's own names the phone model
            return try { use(c) } finally { c.disconnect() }
        }
    }
}
