package com.wtube.app.data.account

import java.security.MessageDigest

/**
 * The cookies of a signed-in youtube.com session. Kept in the order received, and updated with what
 * YouTube sends back so the session stays fresh.
 */
class Cookies private constructor(private val map: LinkedHashMap<String, String>) {
    private var revoked = false

    /** Forgets everything, so that nothing still holding these can send them again. */
    fun revoke(): Unit = synchronized(map) {
        revoked = true
        map.clear()
    }

    val header: String get() = synchronized(map) { map.entries.joinToString("; ") { "${it.key}=${it.value}" } }

    operator fun get(name: String): String? = synchronized(map) { map[name]?.takeIf { it.isNotEmpty() } }

    /** A browser only has these after signing in. */
    val signedIn: Boolean
        get() = this["LOGIN_INFO"] != null && (this["SAPISID"] ?: this["__Secure-3PAPISID"]) != null

    /**
     * Applies the `Set-Cookie` headers of a response from youtube.com. Returns true when a value
     * changed. Cookies for other domains are ignored.
     */
    fun update(setCookies: List<String>): Boolean = synchronized(map) {
        if (revoked) return false
        var changed = false
        for (header in setCookies) {
            val parts = header.split(';').map { it.trim() }
            val name = parts.first().substringBefore('=', "")
            if (name.isEmpty()) continue
            val value = parts.first().substringAfter('=')
            val attributes = parts.drop(1).associate {
                it.substringBefore('=').lowercase() to it.substringAfter('=', "")
            }
            val domain = attributes["domain"]?.removePrefix(".")
            if (domain != null && domain != "youtube.com" && !domain.endsWith(".youtube.com")) continue
            val expired = attributes["max-age"]?.toLongOrNull()?.let { it <= 0 } == true ||
                attributes["expires"]?.contains("1970") == true
            if (expired || value.isEmpty()) {
                if (map.remove(name) != null) changed = true
            } else if (map.put(name, value) != value) {
                changed = true
            }
        }
        changed
    }

    companion object {
        /** Reads a `name=value; other=value` cookie header. */
        fun parse(header: String): Cookies {
            val map = LinkedHashMap<String, String>()
            header.split(';').forEach { part ->
                val name = part.substringBefore('=', "").trim()
                if (name.isNotEmpty()) map[name] = part.substringAfter('=').trim()
            }
            return Cookies(map)
        }
    }
}

/** The `Authorization` header YouTube's own web client sends for a signed-in session. */
object SapisidAuth {
    const val ORIGIN = "https://www.youtube.com"

    fun header(cookies: Cookies, userSessionId: String?, nowSeconds: Long): String? {
        val schemes = listOf(
            "SAPISIDHASH" to (cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"]),
            "SAPISID1PHASH" to cookies["__Secure-1PAPISID"],
            "SAPISID3PHASH" to cookies["__Secure-3PAPISID"]
        )
        return schemes.mapNotNull { (scheme, sid) ->
            sid ?: return@mapNotNull null
            val input = listOfNotNull(userSessionId, nowSeconds.toString(), sid, ORIGIN).joinToString(" ")
            val suffix = if (userSessionId != null) "_u" else ""
            "$scheme ${nowSeconds}_${sha1(input)}$suffix"
        }.joinToString(" ").ifEmpty { null }
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
