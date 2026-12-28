package com.wtube.app.account

import android.content.Context
import android.util.Log
import com.wtube.app.data.Channel
import com.wtube.app.data.ShortVideo
import com.wtube.app.data.ShortsPage
import com.wtube.app.data.account.Cookies
import com.wtube.app.data.account.InnerTube
import com.wtube.app.data.account.Profile
import com.wtube.app.data.account.Session
import com.wtube.app.data.account.SignedOutException
import com.wtube.app.data.account.WatchInfo
import com.wtube.app.data.account.YouTubeAccount
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A signed-in account: who it is and how to act as it. */
class Account(val profile: Profile, val api: YouTubeAccount)

/**
 * The YouTube account of the app, if the user signed in, and what is known about it: what is in
 * Watch later, which channels are followed, which videos are liked. Used from the main thread.
 */
class Accounts(
    private val context: Context,
    private val country: String,
    private val onSignedOut: () -> Unit = {}
) {
    private val store = SessionStore(File(context.noBackupFilesDir, "youtube-session"))
    private val scope = MainScope()
    private var saved: SavedSession? = null
    private var cookies: Cookies? = null
    private var profileLoaded = false
    private var watchLaterLoaded = false

    private val _current = MutableStateFlow<Account?>(null)
    val current = _current.asStateFlow()

    private val _watchLater = MutableStateFlow<Set<String>>(emptySet())
    val watchLater = _watchLater.asStateFlow()

    /** Channel id to whether it is subscribed, for the channels seen so far. */
    private val _subscribed = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val subscribed = _subscribed.asStateFlow()

    private val _liked = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val liked = _liked.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    /** A button that was pressed and that YouTube has not answered yet. */
    private class Pending(var confirmed: Boolean) {
        var latest = 0
        var inFlight = 0
    }

    /** Counts accepted changes: a list asked for before one of them must not undo it. */
    private var clock = 0L
    private val changedAt = HashMap<String, Long>()

    private val pending = HashMap<String, Pending>()
    private val sending = Mutex()
    private val reading = Mutex()

    init {
        WebData.clearLeftOvers(context)
        store.load()?.let(::activate)
    }

    /** Keeps the session that the sign-in page left, and finds out whose it is. */
    suspend fun signIn(cookieHeader: String, dataSyncId: String?) {
        val session = SavedSession(cookieHeader, dataSyncId)
        withContext(Dispatchers.IO) { store.save(session) }
        activate(session)
    }

    fun signOut() {
        forget()
        store.clear()
        WebData.clearForGood(context)
        onSignedOut()
    }

    /** For what YouTube also gives without an account. */
    private val visitor by lazy { YouTubeAccount(InnerTube(null, country)) }

    /** A page of the Shorts feed: the account's, or the general one. */
    suspend fun shorts(next: String?): ShortsPage = use { it.shorts(next) } ?: visitor.shorts(next)

    suspend fun shortDetails(short: ShortVideo): ShortVideo =
        use { it.shortDetails(short) } ?: visitor.shortDetails(short)

    /**
     * Runs [block] as the account. Returns null when there is none, or when YouTube no longer
     * accepts the session, which also signs out. An answer that arrives after signing out, or once
     * another account is in use, is dropped: null too. Other failures are thrown.
     */
    suspend fun <T> use(block: suspend (YouTubeAccount) -> T): T? {
        val account = _current.value ?: return null
        return try {
            block(account.api).takeIf { _current.value?.api === account.api }
        } catch (e: SignedOutException) {
            if (_current.value?.api === account.api) {
                signOut()
                _messages.tryEmit("Tu sesión de YouTube caducó. Vuelve a iniciar sesión.")
            }
            null
        }
    }

    /** Reads what could not be read when the app started, for instance for lack of network. */
    suspend fun refresh() = reading.withLock {
        if (!profileLoaded) quietly { loadProfile() }
        if (!watchLaterLoaded) quietly { loadWatchLater() }
    }

    /** Take this before asking YouTube for something, and hand it to the `note` function. */
    fun mark(): Long = clock

    fun noteWatch(videoId: String, info: WatchInfo, since: Long) {
        info.liked?.let { liked -> learn(likeKey(videoId), liked, since) { showLiked(videoId, it) } }
        val channel = info.channelId
        val subscribed = info.subscribed
        if (channel != null && subscribed != null) {
            learn(subscriptionKey(channel), subscribed, since) { showSubscribed(channel, it) }
        }
    }

    fun noteChannels(channels: List<Channel>, since: Long) {
        channels.mapNotNull { YouTubeAccount.channelId(it.url) }
            .forEach { id -> learn(subscriptionKey(id), true, since) { showSubscribed(id, it) } }
    }

    fun noteWatchLater(ids: List<String>, since: Long) {
        ids.forEach { id -> learn(watchLaterKey(id), true, since) { showWatchLater(id, it) } }
    }

    fun setLiked(videoId: String, liked: Boolean) = change(
        likeKey(videoId), _liked.value[videoId] == true, liked, { showLiked(videoId, it) }
    ) { it.setLiked(videoId, liked) }

    fun setSubscribed(channelId: String, subscribed: Boolean) = change(
        subscriptionKey(channelId), _subscribed.value[channelId] == true, subscribed,
        { showSubscribed(channelId, it) }
    ) { it.setSubscribed(channelId, subscribed) }

    fun setWatchLater(videoId: String, add: Boolean) = change(
        watchLaterKey(videoId), videoId in _watchLater.value, add, { showWatchLater(videoId, it) }
    ) {
        it.setWatchLater(videoId, add)
        _messages.tryEmit(if (add) "Guardado en Ver más tarde" else "Quitado de Ver más tarde")
    }

    private fun likeKey(videoId: String) = "like:$videoId"
    private fun subscriptionKey(channelId: String) = "subscription:$channelId"
    private fun watchLaterKey(videoId: String) = "later:$videoId"

    private fun showLiked(videoId: String, value: Boolean) = _liked.update { it + (videoId to value) }

    private fun showSubscribed(channelId: String, value: Boolean) =
        _subscribed.update { it + (channelId to value) }

    private fun showWatchLater(videoId: String, value: Boolean) =
        _watchLater.update { if (value) it + videoId else it - videoId }

    /**
     * What YouTube says, unless it was asked before a change it has accepted since, or a newer press
     * is still on its way there.
     */
    private fun learn(key: String, value: Boolean, since: Long, show: (Boolean) -> Unit) {
        if ((changedAt[key] ?: 0) > since) return
        val waiting = pending[key]
        if (waiting != null) waiting.confirmed = value else show(value)
    }

    /**
     * Shows a change at once and sends it. Changes go one at a time, so YouTube gets them in the
     * order they were made. If one fails and no newer one replaced it, the screen goes back to what
     * YouTube last had.
     */
    private fun change(
        key: String,
        before: Boolean,
        after: Boolean,
        show: (Boolean) -> Unit,
        send: suspend (YouTubeAccount) -> Unit
    ) {
        val api = _current.value?.api ?: return
        val entry = pending.getOrPut(key) { Pending(before) }
        val number = ++entry.latest
        entry.inFlight++
        show(after)
        scope.launch {
            try {
                sending.withLock {
                    if (_current.value?.api === api && use(send) != null) {
                        entry.confirmed = after
                        changedAt[key] = ++clock
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "YouTube did not accept a change", e)
                if (_current.value?.api === api) {
                    if (entry.latest == number) show(entry.confirmed)
                    _messages.tryEmit("No se pudo guardar en tu cuenta")
                }
            } finally {
                if (--entry.inFlight == 0 && pending[key] === entry) pending.remove(key)
            }
        }
    }

    /** Drops the account in use and everything known about it. Nothing of it is sent again. */
    private fun forget() {
        cookies?.revoke()
        synchronized(this) {
            cookies = null
            saved = null
        }
        profileLoaded = false
        watchLaterLoaded = false
        pending.clear()
        changedAt.clear()
        _current.value = null
        _watchLater.value = emptySet()
        _subscribed.value = emptyMap()
        _liked.value = emptyMap()
    }

    /** Writes a change to the stored session, unless it belongs to an account no longer in use. */
    @Synchronized
    private fun keep(owner: Cookies, change: (SavedSession) -> SavedSession) {
        val stored = saved ?: return
        if (owner !== cookies) return
        val updated = change(stored)
        saved = updated
        // Failing to write only means the next start uses slightly older cookies.
        runCatching { store.save(updated) }.onFailure { Log.w(TAG, "Cannot save the session", it) }
    }

    private fun activate(session: SavedSession) {
        forget()
        val jar = Cookies.parse(session.cookies)
        synchronized(this) {
            saved = session
            cookies = jar
        }
        val api = YouTubeAccount(
            InnerTube(Session.of(jar, session.dataSyncId), country, onCookiesChanged = {
                keep(jar) { it.copy(cookies = jar.header) }
            })
        )
        _current.value = Account(Profile(session.name.ifEmpty { "Tu cuenta" }, session.handle, session.avatar), api)
        scope.launch { refresh() }
    }

    private suspend fun loadProfile() {
        val jar = cookies ?: return
        val profile = use { it.profile() } ?: return
        val api = _current.value?.api ?: return
        profileLoaded = true
        _current.value = Account(profile, api)
        withContext(Dispatchers.IO) {
            keep(jar) { it.copy(name = profile.name, handle = profile.handle, avatar = profile.avatar) }
        }
    }

    private suspend fun loadWatchLater() {
        val since = mark()
        val ids = use { it.watchLaterIds() } ?: return
        watchLaterLoaded = true
        // Buttons pressed while the list was on its way win over it: what they show stays.
        val shown = _watchLater.value
        val newer = pending.keys + changedAt.filterValues { it > since }.keys
        _watchLater.value = ids.toMutableSet().apply {
            newer.filter { it.startsWith("later:") }.forEach { key ->
                val id = key.removePrefix("later:")
                if (id in shown) add(id) else remove(id)
            }
        }
    }

    private suspend fun quietly(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cannot read the account", e)
        }
    }

    private companion object {
        const val TAG = "WTubeAccount"
    }
}
