package com.wtube.app.data

/** Reads `subscriptions.csv` from Google Takeout. Its header is translated, so it is ignored. */
object Takeout {
    private val CHANNEL_ID = Regex("UC[A-Za-z0-9_-]{22}")

    fun parseSubscriptions(csv: String): List<Channel> =
        csv.lineSequence().mapNotNull { line ->
            val columns = line.split(',', limit = 3)
            if (columns.size < 3) return@mapNotNull null
            val id = columns[0].trim().removeSurrounding("\"")
            if (!CHANNEL_ID.matches(id)) return@mapNotNull null
            val name = columns[2].trim().removeSurrounding("\"").replace("\"\"", "\"")
            Channel("https://www.youtube.com/channel/$id", name)
        }.distinctBy { it.url }.toList()
}
