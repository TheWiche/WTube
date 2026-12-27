package com.wtube.app.ui

import android.app.Application
import androidx.compose.runtime.getValue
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
import com.wtube.app.data.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface Screen {
    data object Home : Screen
    data object Search : Screen
    data object Library : Screen
    data class ChannelView(val url: String, val name: String) : Screen
}

enum class Category(val label: String, val query: String?) {
    FOR_YOU("Para ti", null),
    TRENDING("Tendencias", null),
    MUSIC("Música", "música nueva"),
    TECH("Tecnología", "tecnología"),
    GAMING("Gaming", "gaming"),
    NEWS("Noticias", "noticias hoy"),
    LIVE("En directo", "en vivo ahora")
}

data class FeedState(val videos: List<Video> = emptyList(), val loading: Boolean = false, val error: String? = null)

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

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as WTubeApp
    val youtube = app.youtube
    val library = app.library
    val engine = app.engine
    val settings = app.settings

    val backStack = mutableStateListOf<Screen>(Screen.Home)
    val screen: Screen get() = backStack.last()

    var playerExpanded by mutableStateOf(false)

    var category by mutableStateOf(Category.FOR_YOU)
        private set
    var home by mutableStateOf(FeedState(library.cachedFeed))
        private set
    /** Goes up each time the home screen receives a new list, so it can start at the top. */
    var homeVersion by mutableStateOf(0)
        private set
    var search by mutableStateOf(SearchState())
        private set
    val channels = mutableStateMapOf<String, ChannelState>()

    private var homeJob: Job? = null
    private var suggestionJob: Job? = null
    private var searchJob: Job? = null

    init {
        refreshHome()
    }

    fun open(video: Video) {
        engine.play(video)
        playerExpanded = true
    }

    fun navigate(target: Screen) {
        if (target == screen) return
        // The three tabs replace each other; channels stack on top of them.
        if (target !is Screen.ChannelView) {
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

    fun selectCategory(value: Category) {
        if (value == category) return refreshHome()
        category = value
        home = FeedState(if (value == Category.FOR_YOU) library.cachedFeed else emptyList())
        refreshHome()
    }

    fun refreshHome() {
        val target = category
        homeJob?.cancel()
        home = home.copy(loading = true, error = null)
        homeJob = viewModelScope.launch {
            try {
                val videos = when (target) {
                    Category.FOR_YOU -> forYou()
                    Category.TRENDING -> Feed.mix(youtube.trending(), emptySet())
                    else -> youtube.search(target.query!!).videos
                }
                if (videos.isEmpty()) {
                    home = home.copy(loading = false, error = "No llegó ningún vídeo. Revisa tu internet.")
                    return@launch
                }
                home = FeedState(videos)
                homeVersion++
                if (target == Category.FOR_YOU) library.cachedFeed = videos
                // The first cards are the likeliest taps: have their streams ready.
                videos.take(2).forEach { youtube.prefetch(it.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                home = home.copy(loading = false, error = "No se pudo cargar. Revisa tu internet.")
            }
        }
    }

    /** Uploads from subscriptions and videos related to the latest ones watched. */
    private suspend fun forYou(): List<Video> = coroutineScope {
        val watched = library.history.value
        val subscriptions = library.subscriptions.value.shuffled().take(8)
        val uploads = subscriptions.map { channel ->
            async { quietly { youtube.channel(channel.url).videos.take(8) } }
        }
        val related = watched.take(3).map { entry ->
            async { quietly { youtube.stream(entry.video.id).related.take(12) } }
        }
        val seen = watched.filter { it.progress > 0.5f }.map { it.video.id }.toSet()
        val mixed = Feed.mix((uploads + related).awaitAll(), seen)
        if (mixed.size >= 10) mixed else Feed.mix(listOf(mixed) + youtube.trending(), seen)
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
}
