package com.wtube.app.data.account

import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonWriter
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/** The session no longer works: YouTube answered as if nobody had signed in. */
class SignedOutException : IOException("La sesión de YouTube ya no es válida")

/** What identifies a signed-in browser. [pageId] is set when the channel is a brand account. */
class Session(val cookies: Cookies, val userSessionId: String?, val pageId: String?) {
    companion object {
        /** [dataSyncId] is `pageId||userId` for a brand account and `userId||` otherwise. */
        fun of(cookies: Cookies, dataSyncId: String?): Session {
            val first = dataSyncId?.substringBefore("||").orEmpty()
            val second = dataSyncId?.substringAfter("||", "").orEmpty()
            return if (second.isNotEmpty()) Session(cookies, second, first.ifEmpty { null })
            else Session(cookies, first.ifEmpty { null }, null)
        }
    }
}

/**
 * YouTube's own API, as its web page calls it. The session's cookies are only ever sent to
 * youtube.com, and redirects are not followed so they cannot leave it. With no [session] the
 * requests are anonymous, which is how the tests use it.
 */
class InnerTube(
    private val session: Session?,
    private val country: String = "CO",
    private val onCookiesChanged: () -> Unit = {},
    private val clientVersion: () -> String = { YoutubeParsingHelper.getClientVersion() }
) {
    fun post(endpoint: String, language: String = LANGUAGE, body: JsonObject.() -> Unit): JsonObject {
        val version = clientVersion()
        val request = JsonObject().also { root ->
            root["context"] = context(version, language)
            root.body()
        }
        val connection = open(URL("${SapisidAuth.ORIGIN}/youtubei/v1/$endpoint?prettyPrint=false"))
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Origin", SapisidAuth.ORIGIN)
            connection.setRequestProperty("X-Youtube-Client-Name", "1")
            connection.setRequestProperty("X-Youtube-Client-Version", version)
            session?.let { authorize(connection, it) }
            connection.outputStream.use { it.write(JsonWriter.string(request).toByteArray()) }
            val code = connection.responseCode
            keepCookies(connection)
            if (session != null && code == 401) throw SignedOutException()
            if (code != 200) throw IOException("YouTube respondió $code a $endpoint")
            val response = JsonParser.`object`().from(connection.inputStream.bufferedReader().use { it.readText() })
            val context = response.getObject("responseContext").getObject("mainAppWebResponseContext")
            if (session != null && context.getBoolean("loggedOut", false)) throw SignedOutException()
            return response
        } finally {
            connection.disconnect()
        }
    }

    /** A statistics request, such as the ones that record what was watched. */
    fun ping(url: String) {
        val target = URL(url)
        require(target.protocol == "https" && isYouTube(target.host)) { "Not a YouTube address" }
        val connection = open(target)
        try {
            // Signed like the other requests, so a brand channel's history gets its own.
            session?.let { authorize(connection, it) }
            val code = connection.responseCode
            keepCookies(connection)
            if (code >= 400) throw IOException("YouTube respondió $code al registrar lo visto")
        } finally {
            connection.disconnect()
        }
    }

    private fun open(url: URL) = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = TIMEOUT_MS
        readTimeout = TIMEOUT_MS
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", USER_AGENT)
        setRequestProperty("Accept-Language", LANGUAGE)
        setRequestProperty("Referer", "${SapisidAuth.ORIGIN}/")
    }

    private fun authorize(connection: HttpURLConnection, session: Session) {
        val authorization = SapisidAuth.header(
            session.cookies, session.userSessionId, System.currentTimeMillis() / 1000
        ) ?: throw SignedOutException()
        connection.setRequestProperty("Cookie", session.cookies.header)
        connection.setRequestProperty("Authorization", authorization)
        connection.setRequestProperty("X-Origin", SapisidAuth.ORIGIN)
        connection.setRequestProperty("X-Goog-AuthUser", "0")
        connection.setRequestProperty("X-Youtube-Bootstrap-Logged-In", "true")
        session.pageId?.let { connection.setRequestProperty("X-Goog-PageId", it) }
    }

    private fun keepCookies(connection: HttpURLConnection) {
        val cookies = session?.cookies ?: return
        val set = connection.headerFields.entries
            .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
            .flatMap { it.value }
        if (set.isNotEmpty() && cookies.update(set)) onCookiesChanged()
    }

    private fun context(version: String, language: String) = JsonObject().also { context ->
        context["client"] = JsonObject().also {
            it["clientName"] = "WEB"
            it["clientVersion"] = version
            it["hl"] = language
            it["gl"] = country
            it["platform"] = "DESKTOP"
        }
        context["user"] = JsonObject().also { it["lockedSafetyMode"] = false }
        context["request"] = JsonObject().also { it["useSsl"] = true }
    }

    companion object {
        /**
         * The language the extractor's parsers understand, as it asks for itself. In Spanish they
         * would read "1,2 M de vistas" as 1. The app words numbers and dates on its own.
         */
        const val LANGUAGE = "en-GB"
        private const val TIMEOUT_MS = 15_000
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        fun isYouTube(host: String) = host == "youtube.com" || host.endsWith(".youtube.com")
    }
}
