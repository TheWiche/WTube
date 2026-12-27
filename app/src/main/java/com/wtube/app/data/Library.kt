package com.wtube.app.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(val video: Video, val positionMs: Long, val watchedAt: Long) {
    /** How much was watched, from 0 to 1. */
    val progress: Float
        get() = if (video.durationSec <= 0) 0f
        else (positionMs / (video.durationSec * 1000f)).coerceIn(0f, 1f)
}

/** History, saved videos and subscriptions, kept only on this device as JSON files. */
class Library(private val dir: File) {
    private val writer = Executors.newSingleThreadExecutor()

    private val _history = MutableStateFlow(read("history") { it.toHistory() })
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _saved = MutableStateFlow(read("saved") { it.toVideo() })
    val saved: StateFlow<List<Video>> = _saved.asStateFlow()

    private val _subscriptions = MutableStateFlow(read("subscriptions") { it.toChannel() })
    val subscriptions: StateFlow<List<Channel>> = _subscriptions.asStateFlow()

    /** The last home screen, shown at once on the next launch while a new one loads. */
    var cachedFeed: List<Video> = read("feed") { it.toVideo() }
        set(value) {
            field = value
            write("feed", value) { it.toJson() }
        }

    fun recordWatch(video: Video, positionMs: Long, now: Long = System.currentTimeMillis()) {
        _history.update { list ->
            (listOf(HistoryEntry(video, positionMs, now)) + list.filterNot { it.video.id == video.id })
                .take(MAX_HISTORY)
        }
        write("history", _history.value) { it.toJson() }
    }

    /** Where to continue [id], or 0 for videos never started or practically finished. */
    fun resumePosition(id: String): Long {
        val entry = _history.value.firstOrNull { it.video.id == id } ?: return 0
        return if (entry.progress in 0.02f..0.95f) entry.positionMs else 0
    }

    fun clearHistory() {
        _history.value = emptyList()
        write("history", emptyList<HistoryEntry>()) { it.toJson() }
    }

    fun toggleSaved(video: Video) {
        _saved.update { list ->
            if (list.any { it.id == video.id }) list.filterNot { it.id == video.id }
            else listOf(video) + list
        }
        write("saved", _saved.value) { it.toJson() }
    }

    fun isSubscribed(channelUrl: String) = _subscriptions.value.any { it.url == channelUrl }

    fun toggleSubscription(channel: Channel) {
        _subscriptions.update { list ->
            if (list.any { it.url == channel.url }) list.filterNot { it.url == channel.url }
            else list + channel
        }
        write("subscriptions", _subscriptions.value) { it.toJson() }
    }

    /** Returns how many channels were new. */
    fun importSubscriptions(channels: List<Channel>): Int {
        val before = _subscriptions.value.size
        _subscriptions.update { list -> (list + channels).distinctBy { it.url } }
        write("subscriptions", _subscriptions.value) { it.toJson() }
        return _subscriptions.value.size - before
    }

    /** Blocks until pending writes are on disk. */
    fun flush() {
        writer.submit {}.get()
    }

    private fun <T> read(name: String, parse: (JSONObject) -> T): List<T> = runCatching {
        val array = JSONArray(File(dir, "$name.json").readText())
        (0 until array.length()).map { parse(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun <T> write(name: String, items: List<T>, toJson: (T) -> JSONObject) {
        writer.execute {
            runCatching {
                dir.mkdirs()
                val temp = File(dir, "$name.tmp")
                temp.writeText(JSONArray(items.map(toJson)).toString())
                // Unlike File.renameTo, this replaces the old file on every system.
                Files.move(
                    temp.toPath(), File(dir, "$name.json").toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
                )
            }
        }
    }

    private fun Video.toJson() = JSONObject()
        .put("id", id).put("title", title).put("channel", channel).put("channelUrl", channelUrl)
        .put("channelAvatar", channelAvatar).put("thumbnail", thumbnail)
        .put("duration", durationSec).put("views", views).put("uploaded", uploaded)
        .put("uploadedAt", uploadedAtMs).put("live", live)

    private fun JSONObject.toVideo() = Video(
        id = getString("id"),
        title = getString("title"),
        channel = optString("channel"),
        channelUrl = optString("channelUrl"),
        channelAvatar = optString("channelAvatar"),
        thumbnail = optString("thumbnail"),
        durationSec = optLong("duration"),
        views = optLong("views", -1),
        uploaded = optString("uploaded"),
        uploadedAtMs = optLong("uploadedAt"),
        live = optBoolean("live")
    )

    private fun HistoryEntry.toJson() =
        video.toJson().put("position", positionMs).put("watchedAt", watchedAt)

    private fun JSONObject.toHistory() =
        HistoryEntry(toVideo(), optLong("position"), optLong("watchedAt"))

    private fun Channel.toJson() = JSONObject()
        .put("url", url).put("name", name).put("avatar", avatar).put("subscribers", subscribers)

    private fun JSONObject.toChannel() = Channel(
        url = getString("url"),
        name = getString("name"),
        avatar = optString("avatar"),
        subscribers = optLong("subscribers", -1)
    )

    private companion object {
        const val MAX_HISTORY = 300
    }
}
