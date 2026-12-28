package com.wtube.app.data

import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A version of WTube published on GitHub. */
data class Release(
    val version: String,
    /** What the release says about itself, in Markdown. */
    val notes: String,
    val url: String,
    val size: Long,
    /** The file's SHA-256 as GitHub reports it, when it does. */
    val sha256: String?
)

/** Where new versions come from: the releases of the project's repository. */
object Releases {
    private const val LATEST = "https://api.github.com/repos/TheWiche/WTube/releases/latest"

    /** Nothing is downloaded from anywhere else. */
    private const val DOWNLOADS = "https://github.com/TheWiche/WTube/releases/download/"

    /** The latest release, or null if there is none with an app to install. */
    fun latest(): Release? {
        val connection = open(LATEST).apply { setRequestProperty("Accept", "application/vnd.github+json") }
        try {
            val code = connection.responseCode
            if (code == 404) return null
            if (code != 200) throw IOException("GitHub respondió $code")
            return parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    fun parse(answer: String): Release? {
        val release = JsonParser.`object`().from(answer)
        if (release.getBoolean("draft") || release.getBoolean("prerelease")) return null
        val version = release.getString("tag_name")?.removePrefix("v") ?: return null
        val app = release.getArray("assets").filterIsInstance<JsonObject>().firstOrNull {
            it.getString("name").orEmpty().endsWith(".apk") &&
                it.getString("browser_download_url").orEmpty().startsWith(DOWNLOADS)
        } ?: return null
        return Release(
            version = version,
            notes = release.getString("body").orEmpty(),
            url = app.getString("browser_download_url"),
            size = app.getLong("size"),
            sha256 = app.getString("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
        )
    }

    /** Whether [version] comes after [than], comparing "0.10.0" by its numbers. */
    fun isNewer(version: String, than: String): Boolean {
        fun numbers(text: String) = text.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val one = numbers(version)
        val other = numbers(than)
        for (i in 0 until maxOf(one.size, other.size)) {
            val difference = one.getOrElse(i) { 0 }.compareTo(other.getOrElse(i) { 0 })
            if (difference != 0) return difference > 0
        }
        return false
    }

    /** The notes as plain text, without the part about installing by hand. */
    fun readable(notes: String): String = notes.replace("\r", "")
        .substringBefore("\n## Instalar")
        .lines()
        .joinToString("\n") { line ->
            val text = line.trim()
            when {
                text.startsWith("#") -> text.trimStart('#').trim()
                text.startsWith("- ") || text.startsWith("* ") -> "•  " + text.drop(2)
                else -> text
            }
        }
        .replace("**", "")
        .replace("`", "")
        .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

    /**
     * Downloads the release's app to [file], telling how far along it is, from 0 to 1. Only a whole
     * file that matches what was published ends up there.
     */
    suspend fun download(release: Release, file: File, progress: (Float) -> Unit) {
        val connection = open(release.url)
        try {
            val code = connection.responseCode
            if (code != 200) throw IOException("GitHub respondió $code al descargar")
            connection.inputStream.use { save(it, release, file, progress) }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun save(input: InputStream, release: Release, file: File, progress: (Float) -> Unit) {
        file.parentFile?.mkdirs()
        // A name of its own: a download just cancelled may still be letting go of its file.
        val part = File(file.path + "." + System.nanoTime() + ".part")
        try {
            write(input, release, part, progress)
            if (!matches(part, release)) throw IOException("La descarga llegó incompleta o dañada")
            file.delete()
            if (!part.renameTo(file)) throw IOException("No se pudo guardar la descarga")
        } finally {
            part.delete()
        }
    }

    private suspend fun write(input: InputStream, release: Release, part: File, progress: (Float) -> Unit) {
        part.outputStream().use { output ->
            val buffer = ByteArray(BUFFER)
            var done = 0L
            var percent = -1
            while (true) {
                val read = input.read(buffer)
                currentCoroutineContext().ensureActive()
                if (read < 0) break
                output.write(buffer, 0, read)
                done += read
                if (release.size > 0) {
                    val now = (done * 100 / release.size).toInt().coerceAtMost(100)
                    if (now != percent) {
                        percent = now
                        progress(now / 100f)
                    }
                }
            }
        }
    }

    /** Whether [file] is exactly the release's app. */
    fun matches(file: File, release: Release): Boolean {
        if (!file.isFile || file.length() != release.size) return false
        val expected = release.sha256 ?: return true
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, ignoreCase = true)
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "WTube")
    }

    private const val BUFFER = 64 * 1024
}
