package com.wtube.app.ui

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wtube.app.WTubeApp
import com.wtube.app.data.Channel
import com.wtube.app.data.ChannelPage
import com.wtube.app.data.Feed
import com.wtube.app.data.ShortVideo
import com.wtube.app.data.Video
import com.wtube.app.data.account.Playlist
import com.wtube.app.data.account.YouTubeAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface Screen {
    data object Home : Screen
    data object Search : Screen
    data object Library : Screen

    /** The feed of vertical videos. */
    data object Shorts : Screen
    data class ChannelView(val url: String, val name: String) : Screen

    /** A list of the account: watch later, liked videos, its history or one of its playlists. */
    data class Collection(val browseId: String, val title: String) : Screen

    /** Everything in one row of the home screen, as a list that goes on. */
    data class CategoryList(val category: Category) : Screen

    /** What was saved on this device. */
    data object Saved : Screen

    /** What was watched on this device. */
    data object History : Screen

    /** Tabs replace each other; the rest stack on top of them. */
    val isTab: Boolean get() = this == Home || this == Shorts || this == Search || this == Library
}

enum class Category(val label: String, val query: String?, val needsAccount: Boolean = false) {
    FOR_YOU("Para ti", null),
    SUBSCRIPTIONS("Suscripciones", null, needsAccount = true),
    TRENDING("Tendencias", null),
    MUSIC("Música", "música nueva"),
    TECH("Tecnología", "tecnología"),
    GAMING("Gaming", "gaming"),
    NEWS("Noticias", "noticias hoy"),
    LIVE("En directo", "en vivo ahora")
}

data class FeedState(
    val videos: List<Video> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /** Asks the account for the next page, when there is one. */
    val next: String? = null,
    val moreFailed: Boolean = false,
    /** Said above the list when it is not quite what was asked for. */
    val notice: String? = null,
    /** Goes up each time the screen is pulled down, so the row starts from its first card again. */
    val turn: Int = 0
)

data class CollectionState(
    val videos: List<Video> = emptyList(),
    val next: String? = null,
    val moreFailed: Boolean = false,
    val loading: Boolean = true,
    val error: String? = null
)

/** The account's channels and playlists, as the library shows them. */
data class AccountLists(
    val channels: List<Channel> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val loaded: Boolean = false
)

data class SearchState(
    val text: String = "",
    val suggestions: List<String> = emptyList(),
    val submitted: String = "",
    val videos: List<Video> = emptyList(),
    val channels: List<Channel> = emptyList(),
    val next: Any? = null,
    val loading: Boolean = false,
    val error: String? = null
)

data class ChannelState(val page: ChannelPage? = null, val loading: Boolean = true, val error: String? = null)

/** The Shorts read so far. */
data class ShortsState(
    val videos: List<ShortVideo> = emptyList(),
    val next: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val moreFailed: Boolean = false
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as WTubeApp
    val youtube = app.youtube
    val library = app.library
    val engine = app.engine
    val settings = app.settings
    val accounts = app.accounts
    val updater = app.updater

    val backStack = mutableStateListOf<Screen>(Screen.Home)
    val screen: Screen get() = backStack.last()

    var playerExpanded by mutableStateOf(false)

    /** Goes up when the account changes: rows read before then are read again. */
    var accountVersion by mutableIntStateOf(0)
        private set
    /** The rows of the home screen, each read when it is first looked at. */
    private val feeds = mutableStateMapOf(Category.FOR_YOU to FeedState(library.cachedFeed))
    /** The recommendations, which lead the home screen. */
    val home: FeedState get() = feed(Category.FOR_YOU)
    private val led = HashMap<Category, HashSet<String>>()
    /** Goes up each time new recommendations arrive, so the home screen can start at the top. */
    var homeVersion by mutableStateOf(0)
        private set
    var search by mutableStateOf(SearchState())
        private set
    val channels = mutableStateMapOf<String, ChannelState>()
    val collections = mutableStateMapOf<String, CollectionState>()
    var accountLists by mutableStateOf(AccountLists())
        private set

    /** Kept while the app is open, so that coming back to Shorts finds the same place. */
    var shorts by mutableStateOf(ShortsState())
        private set
    var shortsIndex by mutableIntStateOf(0)
    private var shortsJob: Job? = null
    /** The Shorts whose details have been asked for. */
    private val askedShorts = HashSet<String>()

    private val feedJobs = HashMap<Category, Job>()
    private val moreJobs = HashMap<Category, Job>()
    private var listsJob: Job? = null
    private val collectionJobs = ArrayList<Job>()
    private var suggestionJob: Job? = null
    private var searchJob: Job? = null

    init {
        refreshHome()
        viewModelScope.launch {
            accounts.current.map { it?.api }.distinctUntilChanged().drop(1).collect { onAccountChanged() }
        }
    }

    /** Everything on screen that belonged to the other account, or to none, goes. */
    private fun onAccountChanged() {
        feedJobs.values.forEach { it.cancel() }
        moreJobs.values.forEach { it.cancel() }
        feedJobs.clear()
        moreJobs.clear()
        listsJob?.cancel()
        collectionJobs.forEach { it.cancel() }
        collectionJobs.clear()
        collections.clear()
        accountLists = AccountLists()
        shortsJob?.cancel()
        shorts = ShortsState()
        shortsIndex = 0
        askedShorts.clear()
        backStack.removeAll { it is Screen.Collection || it is Screen.CategoryList && it.category.needsAccount }
        library.cachedFeed = emptyList()
        feeds.clear()
        led.clear()
        accountVersion++
        refreshHome()
    }

    fun open(video: Video) {
        engine.play(video)
        playerExpanded = true
    }

    /** Plays [video] without opening the player, and keeps it going with the screen off. */
    fun listen(video: Video) {
        settings.backgroundPlayback = true
        playerExpanded = false
        engine.play(video)
    }

    /** A new search, on top of whatever is showing. */
    fun openSearch() {
        playerExpanded = false
        typeSearch("")
        if (screen != Screen.Search) backStack.add(Screen.Search)
    }

    /** Reads the start of the Shorts feed, unless it is there already; [again] reads it anew. */
    fun loadShorts(again: Boolean = false) {
        if (!again && (shorts.videos.isNotEmpty() || shortsJob?.isActive == true)) return
        shortsJob?.cancel()
        shorts = ShortsState(loading = true)
        shortsIndex = 0
        askedShorts.clear()
        shortsJob = viewModelScope.launch {
            shorts = try {
                val page = accounts.shorts(null)
                if (page.shorts.isEmpty()) ShortsState(error = "No llegó ningún Short. Revisa tu internet.")
                else ShortsState(page.shorts.distinctBy { it.id }, page.next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot read the Shorts", e)
                ShortsState(error = "No se pudieron cargar los Shorts. Revisa tu internet.")
            }
        }
    }

    /** Asks for more Shorts, before the end of what there is comes into view. */
    fun moreShorts() {
        val token = shorts.next ?: return
        if (shortsJob?.isActive == true) return
        shorts = shorts.copy(moreFailed = false)
        shortsJob = viewModelScope.launch {
            try {
                val known = shorts.videos.mapTo(HashSet()) { it.id }
                var next: String? = token
                var added = emptyList<ShortVideo>()
                var tries = 0
                // Pages repeat some Shorts. One with nothing new is skipped, a few of them end the feed.
                while (added.isEmpty() && next != null && tries++ < 3) {
                    val page = accounts.shorts(next)
                    added = page.shorts.filter { known.add(it.id) }
                    next = page.next
                }
                shorts = shorts.copy(videos = shorts.videos + added, next = next.takeIf { added.isNotEmpty() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot read more Shorts", e)
                shorts = shorts.copy(moreFailed = true)
            }
        }
    }

    /** Gets the title and channel of the Short at [index], if the feed did not bring them. */
    fun detailShort(index: Int) {
        val short = shorts.videos.getOrNull(index) ?: return
        if (short.detailed || !askedShorts.add(short.id)) return
        viewModelScope.launch {
            val detailed = quietlyRead { accounts.shortDetails(short) }
            if (detailed == null) askedShorts.remove(short.id)
            else shorts = shorts.copy(videos = shorts.videos.map { if (it.id == detailed.id) detailed else it })
        }
    }

    /** With an account: whether the Short on screen is liked and its channel followed. */
    fun learnShort(id: String) {
        viewModelScope.launch {
            val since = accounts.mark()
            val info = quietlyRead { accounts.use { it.watch(id) } } ?: return@launch
            accounts.noteWatch(id, info, since)
        }
    }

    /** Records in the account's history that [watchedMs] of a Short were watched. */
    fun watchedShort(id: String, watchedMs: Long) {
        if (accounts.current.value == null || !settings.syncHistory) return
        viewModelScope.launch {
            val tracker = quietlyRead { accounts.use { it.tracker(id) } } ?: return@launch
            quietlyRead {
                withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    tracker.started(0.0, now - watchedMs)
                    tracker.progress(watchedMs / 1000.0, playing = false, nowMs = now)
                }
            }
        }
    }

    fun navigate(target: Screen) {
        if (target == screen) return
        if (target.isTab) {
            backStack.clear()
            backStack.add(Screen.Home)
            if (target != Screen.Home) backStack.add(target)
        } else {
            backStack.add(target)
        }
    }

    fun back(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    fun openChannel(url: String, name: String) {
        playerExpanded = false
        navigate(Screen.ChannelView(url, name))
        if (channels[url]?.page == null) loadChannel(url)
    }

    fun feed(category: Category): FeedState = feeds[category] ?: FeedState(loading = true)

    /** Reads a row of the home screen, unless it is there already; [again] reads it anew. */
    fun loadFeed(category: Category, again: Boolean = false, pulled: Boolean = false) {
        val old = feeds[category]
        if (!again && old != null && (old.videos.isNotEmpty() || feedJobs[category]?.isActive == true)) return
        feedJobs[category]?.cancel()
        moreJobs[category]?.cancel()
        feeds[category] = (old ?: FeedState()).copy(loading = true, error = null)
        feedJobs[category] = viewModelScope.launch {
            try {
                val feed = homeFeed(category)
                if (feed.videos.isEmpty()) {
                    feeds[category] = feed(category).copy(
                        loading = false,
                        error = "No llegó ningún vídeo. Revisa tu internet.",
                        next = null
                    )
                    return@launch
                }
                // Subscriptions are in the order they were published, and stay that way.
                val videos = if (!pulled || category == Category.SUBSCRIPTIONS) feed.videos
                else Feed.turnOver(old?.videos.orEmpty(), feed.videos, led.getOrPut(category) { HashSet() })
                feeds[category] = feed.copy(videos = videos, turn = (old?.turn ?: 0) + if (pulled) 1 else 0)
                if (category == Category.FOR_YOU) {
                    homeVersion++
                    library.cachedFeed = videos
                    // The first cards are the likeliest taps: have their streams ready.
                    videos.take(2).forEach { youtube.prefetch(it.id) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot load a row of the home screen", e)
                feeds[category] = feed(category).copy(loading = false, error = "No se pudo cargar. Revisa tu internet.")
            }
        }
    }

    /** Reads the recommendations anew, and every row that has been looked at. */
    fun refreshHome(pulled: Boolean = false) {
        (feeds.keys + Category.FOR_YOU).toList().forEach { loadFeed(it, again = true, pulled = pulled) }
    }

    fun openFeed(category: Category) {
        playerExpanded = false
        navigate(Screen.CategoryList(category))
        loadFeed(category)
    }

    private suspend fun homeFeed(target: Category): FeedState = when (target) {
        Category.FOR_YOU -> recommendations()
        Category.SUBSCRIPTIONS -> accounts.use { it.feed(YouTubeAccount.SUBSCRIPTIONS) }
            .let { FeedState(it?.videos.orEmpty(), next = it?.next) }
        Category.TRENDING -> FeedState(Feed.mix(youtube.trending(), emptySet()))
        else -> FeedState(youtube.search(target.query!!).videos)
    }

    /** The account's home page; without an account, or if it cannot be read, a mix made here. */
    private suspend fun recommendations(): FeedState {
        var notice: String? = null
        try {
            val page = accounts.use { it.feed(YouTubeAccount.HOME) }
            if (page != null && page.videos.isNotEmpty()) return FeedState(page.videos, next = page.next)
            if (page != null) notice = "YouTube aún no tiene recomendaciones para tu cuenta."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cannot read the account's home page", e)
            notice = "No llegaron tus recomendaciones. Esto es una mezcla hecha en este dispositivo."
        }
        return FeedState(forYou(), notice = notice)
    }

    /** The next page of a row, for the rows that have one. */
    fun feedMore(category: Category) {
        val state = feeds[category] ?: return
        val first = state.next ?: return
        if (state.loading || moreJobs[category]?.isActive == true) return
        feeds[category] = state.copy(moreFailed = false)
        moreJobs[category] = viewModelScope.launch {
            val page = morePages(state.videos, first)
            val current = feeds[category] ?: return@launch
            feeds[category] = if (page == null) current.copy(moreFailed = true)
            else current.copy(videos = current.videos + page.first, next = page.second)
        }
    }

    /**
     * The videos after [shown], and the token for what follows them; null if they could not be
     * read, to try again later. A page can bring nothing new (only Shorts, or repeats), so a couple
     * more are tried before giving up.
     */
    private suspend fun morePages(shown: List<Video>, first: String): Pair<List<Video>, String?>? {
        val known = shown.mapTo(HashSet()) { it.id }
        var next: String? = first
        var attempts = 0
        try {
            while (attempts++ < 3) {
                val token = next ?: break
                val page = accounts.use { it.more(token) } ?: break
                next = page.next
                val added = page.videos.filter { it.id !in known }
                if (added.isNotEmpty()) return added to next
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cannot read the next page", e)
            return null
        }
        return emptyList<Video>() to null
    }

    fun openCollection(browseId: String, title: String) {
        playerExpanded = false
        navigate(Screen.Collection(browseId, title))
        loadCollection(browseId)
    }

    /** Lists change as videos are watched and saved, so they are read again every time. */
    fun loadCollection(browseId: String) {
        val old = collections[browseId] ?: CollectionState()
        collections[browseId] = old.copy(loading = true, error = null)
        collectionJobs += viewModelScope.launch {
            collections[browseId] = try {
                val since = accounts.mark()
                val page = accounts.use { it.feed(browseId) } ?: return@launch
                noteIfWatchLater(browseId, page.videos, since)
                CollectionState(page.videos, page.next, loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot read a list", e)
                CollectionState(old.videos, loading = false, error = "No se pudo cargar la lista.")
            }
        }
    }

    fun collectionMore(browseId: String) {
        val state = collections[browseId] ?: return
        val first = state.next ?: return
        if (state.loading) return
        collections[browseId] = state.copy(loading = true, moreFailed = false)
        collectionJobs += viewModelScope.launch {
            val since = accounts.mark()
            val page = morePages(state.videos, first)
            collections[browseId] = if (page == null) {
                state.copy(loading = false, moreFailed = true)
            } else {
                noteIfWatchLater(browseId, page.first, since)
                CollectionState(state.videos + page.first, page.second, loading = false)
            }
        }
    }

    private fun noteIfWatchLater(browseId: String, videos: List<Video>, since: Long) {
        if (browseId == "VL" + YouTubeAccount.WATCH_LATER) accounts.noteWatchLater(videos.map { it.id }, since)
    }

    fun loadAccountLists() {
        if (accounts.current.value == null || listsJob?.isActive == true) return
        listsJob = viewModelScope.launch {
            accounts.refresh()
            val since = accounts.mark()
            val channels = quietlyRead { accounts.use { it.channels() } }
            channels?.let { accounts.noteChannels(it, since) }
            val playlists = quietlyRead { accounts.use { it.playlists() } }
            accountLists = AccountLists(
                channels ?: accountLists.channels,
                playlists ?: accountLists.playlists,
                loaded = true
            )
        }
    }

    private suspend fun <T> quietlyRead(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Cannot read the account", e)
        null
    }

    /** Uploads from subscriptions and videos related to the latest ones watched. */
    private suspend fun forYou(): List<Video> = coroutineScope {
        val watched = library.history.value
        val subscriptions = library.subscriptions.value.shuffled().take(8)
        val uploads = subscriptions.map { channel ->
            async { quietly { youtube.channel(channel.url).videos.take(8) } }
        }
        // What is related to the last thing watched, and to a couple of others that change each time.
        val starts = watched.take(1) + watched.drop(1).take(11).shuffled().take(2)
        val related = starts.map { entry ->
            async { quietly { youtube.stream(entry.video.id).related.take(20) } }
        }
        val seen = watched.filter { it.progress > 0.5f }.map { it.video.id }.toSet()
        val mixed = Feed.mix((uploads + related).awaitAll(), seen)
        // With little to go on, what is popular fills in, so there is something to move on to.
        if (mixed.size >= 24) mixed else Feed.mix(listOf(mixed) + youtube.trending(), seen)
    }

    private suspend fun quietly(block: suspend () -> List<Video>): List<Video> = try {
        withTimeoutOrNull(20_000) { block() }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    fun typeSearch(text: String) {
        search = search.copy(text = text, submitted = "")
        suggestionJob?.cancel()
        searchJob?.cancel()
        if (text.isBlank()) {
            search = SearchState()
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(220)
            val found = try {
                youtube.suggestions(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            search = search.copy(suggestions = found)
        }
    }

    fun submitSearch(query: String) {
        if (query.isBlank()) return
        suggestionJob?.cancel()
        searchJob?.cancel()
        search = SearchState(text = query, submitted = query, loading = true)
        searchJob = viewModelScope.launch {
            try {
                val page = youtube.search(query)
                search = search.copy(videos = page.videos, channels = page.channels, next = page.next, loading = false)
                page.videos.firstOrNull()?.let { youtube.prefetch(it.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                search = search.copy(loading = false, error = "No se pudo buscar. Revisa tu internet.")
            }
        }
    }

    fun searchMore() {
        val next = search.next ?: return
        if (search.loading) return
        search = search.copy(loading = true)
        searchJob = viewModelScope.launch {
            try {
                val page = youtube.searchMore(search.submitted, next)
                search = search.copy(
                    videos = (search.videos + page.videos).distinctBy { it.id },
                    next = page.next,
                    loading = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                search = search.copy(next = null, loading = false)
            }
        }
    }

    fun loadChannel(url: String) {
        channels[url] = ChannelState()
        viewModelScope.launch {
            channels[url] = try {
                ChannelState(youtube.channel(url), loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChannelState(loading = false, error = "No se pudo abrir el canal.")
            }
        }
    }

    fun channelMore(url: String) {
        val state = channels[url] ?: return
        val page = state.page ?: return
        val next = page.next ?: return
        if (state.loading) return
        channels[url] = state.copy(loading = true)
        viewModelScope.launch {
            channels[url] = try {
                val (videos, following) = youtube.channelMore(next)
                ChannelState(
                    page.copy(videos = (page.videos + videos).distinctBy { it.id }, next = following),
                    loading = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChannelState(page.copy(next = null), loading = false)
            }
        }
    }

    private companion object {
        const val TAG = "WTubeApp"
    }
}
