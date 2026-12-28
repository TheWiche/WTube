package com.wtube.app

import com.wtube.app.data.Release
import com.wtube.app.data.Releases
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateTest {
    @get:Rule val folder = TemporaryFolder()

    private val download = "https://github.com/TheWiche/WTube/releases/download"

    private fun answer(tag: String, url: String = "$download/$tag/WTube.apk", extra: String = "") = """
        {"tag_name": "$tag", "draft": false, "prerelease": false, $extra "body": "Cosas nuevas",
         "assets": [
           {"name": "notas.txt", "browser_download_url": "$download/$tag/notas.txt", "size": 3},
           {"name": "WTube.apk", "browser_download_url": "$url", "size": 1234,
            "digest": "sha256:abc123"}
         ]}
    """

    @Test
    fun readsTheReleaseToInstall() {
        val release = Releases.parse(answer("v0.7.0"))!!
        assertEquals("0.7.0", release.version)
        assertEquals("$download/v0.7.0/WTube.apk", release.url)
        assertEquals(1234, release.size)
        assertEquals("abc123", release.sha256)
        assertEquals("Cosas nuevas", release.notes)
    }

    @Test
    fun ignoresWhatIsNotAPublishedApp() {
        assertNull(Releases.parse(answer("v1.0.0", url = "https://example.com/WTube.apk")))
        assertNull(Releases.parse("""{"tag_name": "v1.0.0", "assets": []}"""))
        assertNull(Releases.parse("""{"tag_name": "v1.0.0", "prerelease": true, "assets": []}"""))
        assertNull(Releases.parse(answer("v1.0.0").replace("\"draft\": false", "\"draft\": true")))
    }

    @Test
    fun comparesVersionsByTheirNumbers() {
        assertTrue(Releases.isNewer("0.7.0", "0.6.0"))
        assertTrue(Releases.isNewer("0.10.0", "0.9.9"))
        assertTrue(Releases.isNewer("v1.0", "0.9.9"))
        assertTrue(Releases.isNewer("0.7.1", "0.7"))
        assertFalse(Releases.isNewer("0.7.0", "0.7.0"))
        assertFalse(Releases.isNewer("0.7", "0.7.0"))
        assertFalse(Releases.isNewer("0.6.9", "0.7.0"))
    }

    @Test
    fun showsTheNotesAsPlainText() {
        val notes = "## Novedades\r\n\r\n- **Shorts** en `la app`.\r\n- Ver [el código](https://example.com).\r\n\r\n\r\n" +
            "## Instalar\r\n\r\nDescarga el APK."
        assertEquals("Novedades\n\n•  Shorts en la app.\n•  Ver el código.", Releases.readable(notes))
    }

    @Test
    fun keepsOnlyAWholeAndUntouchedDownload() = runBlocking {
        val bytes = ByteArray(300_000) { (it % 251).toByte() }
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val release = Release("9.9.9", "", "$download/v9.9.9/WTube.apk", bytes.size.toLong(), sha256)
        val file = File(folder.root, "updates/WTube.apk")

        val progress = mutableListOf<Float>()
        Releases.save(bytes.inputStream(), release, file) { progress += it }
        assertTrue(Releases.matches(file, release))
        assertEquals(1f, progress.last())
        assertEquals(progress.sorted(), progress)

        // Cut short, or changed on the way: nothing is left in place of the app.
        file.delete()
        assertThrows(IOException::class.java) {
            runBlocking { Releases.save(bytes.copyOf(1000).inputStream(), release, file) {} }
        }
        val changed = bytes.copyOf().also { it[5] = 0x7f }
        assertThrows(IOException::class.java) {
            runBlocking { Releases.save(changed.inputStream(), release, file) {} }
        }
        assertFalse(file.exists())
        assertEquals(emptyList<String>(), file.parentFile!!.list()!!.toList())
    }
}
