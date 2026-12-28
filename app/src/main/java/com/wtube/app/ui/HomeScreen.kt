package com.wtube.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wtube.app.R
import com.wtube.app.data.HistoryEntry
import com.wtube.app.data.Video
import kotlinx.coroutines.delay

/** How many videos take turns at the top of the home screen. */
private const val FEATURED = 5
private const val TURN_MS = 7_000L
/** How many videos a row holds; the rest are behind its title. */
internal const val ROW_LIMIT = 20

/** One video featured large at the top, then a row for each kind of thing to watch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    val home = vm.home
    val progress = progressById(vm)
    val history by vm.library.history.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val unfinished = history.unfinished()
    // What was left half way leads; the recommendations follow it.
    val resume = unfinished.firstOrNull()
    val featured = remember(resume?.video?.id, home.videos) {
        (listOfNotNull(resume?.video) + home.videos).distinctBy { it.id }.take(FEATURED)
    }
    val shown = remember(featured) { featured.mapTo(HashSet()) { it.id } }
    val others = unfinished.filter { it.video.id !in shown }
    val rows = Category.entries.filter { it != Category.FOR_YOU && (!it.needsAccount || account != null) }

    val list = rememberLazyListState()
    LaunchedEffect(vm.homeVersion) { if (list.firstVisibleItemIndex == 0) list.scrollToItem(0) }
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 60 } }
    // Once the search field at the top has gone by, it stays there instead.
    val barGone = with(LocalDensity.current) { 62.dp.roundToPx() }
    val pinned by remember(barGone) {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > barGone }
    }
    val refresh = rememberPullToRefreshState()
    // The spinner stays until what was pulled for has arrived, even on a screen that had nothing.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(pulled, home.loading) { if (pulled && !home.loading) pulled = false }
    val refreshing = pulled || home.loading && home.videos.isNotEmpty()

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                pulled = true
                vm.refreshHome(pulled = true)
            },
            modifier = Modifier.fillMaxSize(),
            state = refresh,
            indicator = {
                PullToRefreshDefaults.Indicator(refresh, refreshing, Modifier.align(Alignment.TopCenter).statusBarsPadding())
            }
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = bottomPadding) {
                item(key = "featured") { Featured(vm, actions, featured, progress, resume) }
                home.notice?.let { notice ->
                    item(key = "notice") {
                        Text(
                            notice,
                            Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
                if (others.isNotEmpty()) {
                    item(key = "resume") {
                        Column {
                            SectionHeader("Seguir viendo", onOpen = { vm.navigate(Screen.History) })
                            ContinueShelf(others, actions)
                        }
                    }
                }
                item(key = Category.FOR_YOU.name) {
                    HomeRow(vm, Category.FOR_YOU, actions, progress, except = shown)
                }
                items(rows, key = { it.name }) { HomeRow(vm, it, actions, progress) }
            }
        }
        // Once the picture at the top has gone by, the clock and the battery need something behind them.
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsTopHeight(WindowInsets.statusBars)
                .background(if (scrolled) Bg.copy(alpha = 0.94f) else Color.Transparent)
        )
        AnimatedVisibility(pinned, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth().background(Bg).statusBarsPadding()) { HomeBar(vm) }
        }
    }
}

@Composable
private fun HomeRow(
    vm: AppViewModel,
    category: Category,
    actions: VideoActions,
    progress: Map<String, Float>,
    except: Set<String> = emptySet()
) {
    if (category != Category.FOR_YOU) LaunchedEffect(category, vm.accountVersion) { vm.loadFeed(category) }
    val feed = vm.feed(category)
    val videos = feed.videos.filter { it.id !in except }.take(ROW_LIMIT)
    // Everything there is may be up there already.
    if (videos.isEmpty() && feed.videos.isNotEmpty()) return

    // The recommendations get larger cards, with their whole title.
    val large = category == Category.FOR_YOU
    val width = if (large) 264.dp else 196.dp
    Column {
        SectionHeader(category.label, onOpen = { vm.openFeed(category) })
        when {
            videos.isNotEmpty() -> key(feed.turn) {
                Shelf {
                    items(videos, key = { it.id }) {
                        ShelfCard(
                            it,
                            actions,
                            width,
                            progress[it.id] ?: 0f,
                            subtitle = if (large) it.byline() else it.channel,
                            titleLines = if (large) 2 else 1
                        )
                    }
                    item(key = "all") { SeeAllCard(width) { vm.openFeed(category) } }
                }
            }
            feed.loading -> ShelfSkeleton(width)
            else -> Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    feed.error ?: "Nada por ahora",
                    Modifier.weight(1f, fill = false).padding(end = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted
                )
                TextAction("Reintentar") { vm.loadFeed(category, again = true) }
            }
        }
    }
}

/** The videos that take turns at the top, over a soft copy of the one showing. */
@Composable
private fun Featured(
    vm: AppViewModel,
    actions: VideoActions,
    videos: List<Video>,
    progress: Map<String, Float>,
    resume: HistoryEntry?
) {
    // After a pull it starts over, on the first of the new recommendations: what was left half way
    // is still one swipe back.
    val turn = vm.home.turn
    val pager = key(turn) {
        rememberPagerState(if (turn > 0 && resume != null && videos.size > 1) 1 else 0) { videos.size }
    }
    val ids = videos.map { it.id }
    // The wait starts over with every page, whether it turned by itself or by hand.
    LaunchedEffect(pager, ids, pager.settledPage) {
        while (videos.size > 1) {
            delay(TURN_MS)
            // Not while it is being moved by hand, or hidden behind the player.
            if (!pager.isScrollInProgress && !vm.playerExpanded) {
                pager.animateScrollToPage((pager.currentPage + 1) % videos.size)
            }
        }
    }
    val current = videos.getOrNull(pager.currentPage)

    Box(Modifier.fillMaxWidth()) {
        Crossfade(current?.thumbnail.orEmpty(), Modifier.matchParentSize(), tween(600), label = "backdrop") {
            SoftImage(it, Modifier.fillMaxSize())
        }
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(0f to Color(0x66000000), 0.4f to Color(0x1F000000), 1f to Bg))
        )
        Column(Modifier.fillMaxWidth().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            HomeBar(vm)
            when {
                videos.isNotEmpty() -> {
                    HorizontalPager(pager, key = { videos.getOrNull(it)?.id ?: it }, verticalAlignment = Alignment.Top) { page ->
                        val video = videos.getOrNull(page) ?: return@HorizontalPager
                        FeaturedPage(actions, video, progress[video.id] ?: 0f, resume?.takeIf { it.video.id == video.id })
                    }
                    Dots(videos.size, pager.currentPage)
                }
                vm.home.loading -> FeaturedSkeleton()
                else -> Message("Nada por aquí", vm.home.error.orEmpty(), "Reintentar", vm::refreshHome)
            }
        }
    }
}

/** The top of the home screen: where to search, and whose account this is. */
@Composable
private fun HomeBar(vm: AppViewModel) {
    val account by vm.accounts.current.collectAsState()
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(R.drawable.ic_mark), "WTube", Modifier.size(28.dp), tint = Ink)
        Row(
            Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                .height(42.dp)
                .clip(CircleShape)
                .background(Glass)
                .clickable(onClick = vm::openSearch)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val color = Ink.copy(alpha = 0.85f)
            Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = color)
            Text("Buscar en WTube", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = color)
        }
        val signedIn = account
        if (signedIn != null) {
            Avatar(signedIn.profile.avatar, signedIn.profile.name, 36.dp) { vm.navigate(Screen.Library) }
        } else {
            RoundAction(Icons.Rounded.Person, "Tu cuenta", size = 38.dp) { vm.navigate(Screen.Library) }
        }
    }
}

@Composable
private fun FeaturedPage(actions: VideoActions, video: Video, progress: Float, resume: HistoryEntry?) {
    val saved = actions.isSaved(video)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(22.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .shadow(24.dp, shape)
                .clip(shape)
                .background(Panel)
                .border(1.dp, Color(0x24FFFFFF), shape)
                .clickable { actions.open(video) }
        ) {
            AsyncImage(video.thumbnail, video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (video.live) {
                Text(
                    "EN DIRECTO",
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Signal)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }
        Box(Modifier.padding(top = 14.dp, start = 8.dp, end = 8.dp), contentAlignment = Alignment.Center) {
            // Holds the room of two lines, so that nothing below moves from one video to the next.
            Text("", style = MaterialTheme.typography.headlineSmall, minLines = 2)
            Text(
                video.title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            video.byline(),
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = Ink.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            Modifier.padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The pill takes what the two round buttons leave, so that they are never squeezed.
            PlayPill(progress, resume?.let { timeLeft(video.durationSec, it.positionMs) }, Modifier.weight(1f, fill = false)) {
                actions.open(video)
            }
            RoundAction(Icons.Rounded.Headphones, "Escuchar", size = 48.dp) { actions.listen(video) }
            RoundAction(
                if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                if (saved) "Quitar de guardados" else "Guardar",
                active = saved,
                size = 48.dp
            ) { actions.toggleSaved(video) }
        }
    }
}

/** The main button; for a video left half way it shows how far along it is. */
@Composable
private fun PlayPill(progress: Float, left: String?, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(48.dp).clip(CircleShape).background(Ink).clickable(onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.PlayArrow, null, Modifier.padding(end = 8.dp).size(22.dp), tint = Bg)
        if (left != null) {
            // The little bar is the first thing to give way on a narrow screen.
            Box(
                Modifier
                    .weight(1f, fill = false)
                    .padding(end = 10.dp)
                    .width(32.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Bg.copy(alpha = 0.18f))
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Bg))
            }
        }
        Text(
            if (left != null) "Te $left" else "Reproducir",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Bg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Dots(count: Int, current: Int) {
    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) {
            Box(
                Modifier
                    .width(if (it == current) 18.dp else 6.dp)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(if (it == current) Ink else Color(0x59FFFFFF))
            )
        }
    }
}

@Composable
private fun FeaturedSkeleton() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(22.dp)).placeholder())
        Box(Modifier.padding(top = 20.dp).fillMaxWidth(0.8f).height(22.dp).clip(CircleShape).placeholder())
        Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.5f).height(13.dp).clip(CircleShape).placeholder())
        Box(Modifier.padding(top = 18.dp).width(220.dp).height(48.dp).clip(CircleShape).placeholder())
    }
}
