package com.wtube.app.ui.tv

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.wtube.app.data.Channel
import com.wtube.app.data.HistoryEntry
import com.wtube.app.data.Video
import com.wtube.app.ui.AppViewModel
import com.wtube.app.ui.Avatar
import com.wtube.app.ui.Bg
import com.wtube.app.ui.CardCorner
import com.wtube.app.ui.Fill
import com.wtube.app.ui.Category
import com.wtube.app.ui.ChannelState
import com.wtube.app.ui.CollectionState
import com.wtube.app.ui.Ink
import com.wtube.app.ui.Muted
import com.wtube.app.ui.Panel
import com.wtube.app.ui.ROW_LIMIT
import com.wtube.app.ui.Signal
import com.wtube.app.ui.Screen
import com.wtube.app.ui.Spinner
import com.wtube.app.ui.VideoActions
import com.wtube.app.ui.facts
import com.wtube.app.ui.formatCount
import com.wtube.app.ui.placeholder
import com.wtube.app.ui.progressById
import com.wtube.app.ui.subscriptionTo
import com.wtube.app.ui.timeLeft
import com.wtube.app.ui.unfinished
import kotlinx.coroutines.delay

/** The width of a card in a shelf; grids make theirs at least a little smaller. */
val TvCardWidth = 188.dp
/** Room around the cards of a shelf, for the focused one to grow into. */
private val TvShelfPadding = 6.dp
/** The height of a row's title. */
private val TvRowTitle = 36.dp
/** The part of the home screen given to the video under the remote. */
private val TvFeaturedHeight = 244.dp

/**
 * The video under the remote fills the top of the screen; below it, a row for each kind of thing to
 * watch. The row being walked stays in the same place while the rows move past.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvHome(vm: AppViewModel, actions: VideoActions, memory: FocusMemory) {
    val progress = progressById(vm)
    val history by vm.library.history.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val resume = history.unfinished()
    val home = vm.home
    val rows = Category.entries.filter { it != Category.FOR_YOU && (!it.needsAccount || account != null) }

    var pointed by remember { mutableStateOf<Video?>(null) }
    val wanted = pointed ?: resume.firstOrNull()?.video ?: home.videos.firstOrNull()
    var shown by remember { mutableStateOf(wanted) }
    LaunchedEffect(wanted?.id) {
        // Not for every card the remote goes past while an arrow is held.
        if (shown != null) delay(180)
        shown = wanted
    }

    val list = rememberLazyListState()
    val density = LocalDensity.current
    val rowScroll = remember(density) {
        object : BringIntoViewSpec {
            val top = with(density) { (TvRowTitle + TvShelfPadding).toPx() }
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - top
        }
    }

    Box(Modifier.fillMaxSize()) {
        shown?.let { TvBackdrop(it, Modifier.align(Alignment.TopEnd)) }
        Column(Modifier.fillMaxSize()) {
            TvFeatured(shown, history.firstOrNull { it.video.id == shown?.id }, home.notice)
            CompositionLocalProvider(LocalBringIntoViewSpec provides rowScroll) {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    state = list,
                    contentPadding = PaddingValues(bottom = 160.dp)
                ) {
                    if (resume.isNotEmpty()) {
                        item(key = "resume") {
                            TvRow("Seguir viendo") {
                                TvShelf(resume, { it.video.id }) { index, entry ->
                                    val left = timeLeft(entry.video.durationSec, entry.positionMs)
                                    TvVideoCard(
                                        entry.video,
                                        actions,
                                        Modifier.width(TvCardWidth).place(memory, HOME, "resume:" + entry.video.id, index == 0),
                                        entry.progress,
                                        titleLines = 1,
                                        subtitle = listOf(entry.video.channel, left).filter { it.isNotBlank() }.joinToString("  ·  "),
                                        onFocused = { pointed = entry.video }
                                    )
                                }
                            }
                        }
                    }
                    item(key = Category.FOR_YOU.name) {
                        TvCategoryRow(vm, Category.FOR_YOU, actions, memory, progress, first = resume.isEmpty()) { pointed = it }
                    }
                    items(rows, key = { it.name }) { category ->
                        TvCategoryRow(vm, category, actions, memory, progress, first = false) { pointed = it }
                    }
                }
            }
        }
    }
}

/** YouTube's widest picture of a video, which not every video has. */
private fun largeThumbnail(video: Video): String? =
    "https://i.ytimg.com/vi/${video.id}/maxresdefault.jpg".takeIf { video.thumbnail.contains("ytimg.com") }

/** The picture of the video under the remote, melting into the background. */
@Composable
private fun TvBackdrop(video: Video, modifier: Modifier) {
    Box(modifier.width(600.dp).aspectRatio(16f / 9f)) {
        Crossfade(video, Modifier.fillMaxSize(), tween(350), label = "backdrop") { it ->
            AsyncImage(it.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            // Drawn over the smaller one; where there is none, the smaller one stays.
            largeThumbnail(it)?.let { url -> AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(0f to Bg, 0.24f to Bg.copy(alpha = 0.86f), 0.6f to Color.Transparent)
            )
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0.38f to Color.Transparent, 0.72f to Bg.copy(alpha = 0.92f), 0.82f to Bg)
            )
        )
    }
}

@Composable
private fun TvFeatured(video: Video?, entry: HistoryEntry?, notice: String?) {
    Column(
        Modifier
            .fillMaxWidth()
            .height(TvFeaturedHeight)
            .padding(start = 8.dp, top = TvEdgeY + 8.dp, end = TvEdgeX)
    ) {
        if (video != null) {
            if (video.channel.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(video.channelAvatar, video.channel, 26.dp)
                    Text(
                        video.channel,
                        Modifier.padding(start = 10.dp),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1
                    )
                }
            }
            Text(
                video.title,
                Modifier.width(420.dp).padding(top = 8.dp),
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 31.sp, lineHeight = 36.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                video.facts(),
                Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.copy(alpha = 0.75f),
                maxLines = 1
            )
            if (entry != null && entry.progress in 0.02f..0.95f) {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(190.dp).height(5.dp).clip(CircleShape).background(Color(0x4DFFFFFF))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(entry.progress).background(Signal))
                    }
                    Text(
                        "Te " + timeLeft(video.durationSec, entry.positionMs),
                        Modifier.padding(start = 12.dp),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        if (notice != null) {
            Text(
                notice,
                Modifier.width(420.dp).padding(top = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 2
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvRow(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Box(Modifier.height(TvRowTitle).padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        // Along a row the remote stays a quarter of the way in, whatever the rows do.
        CompositionLocalProvider(LocalBringIntoViewSpec provides TvScroll, content = content)
    }
}

@Composable
private fun TvCategoryRow(
    vm: AppViewModel,
    category: Category,
    actions: VideoActions,
    memory: FocusMemory,
    progress: Map<String, Float>,
    first: Boolean,
    onPointed: (Video) -> Unit
) {
    if (category != Category.FOR_YOU) LaunchedEffect(category, vm.accountVersion) { vm.loadFeed(category) }
    val feed = vm.feed(category)
    val videos: List<Video?> = feed.videos.take(ROW_LIMIT)

    TvRow(category.label) {
        when {
            videos.isNotEmpty() -> TvShelf(videos + null, { it?.id ?: "all" }) { index, video ->
                if (video == null) {
                    TvSeeAll(Modifier.width(TvCardWidth).place(memory, HOME, category.name + ":all")) {
                        vm.openFeed(category)
                    }
                } else {
                    TvVideoCard(
                        video,
                        actions,
                        Modifier.width(TvCardWidth).place(memory, HOME, category.name + ":" + video.id, first && index == 0),
                        progress[video.id] ?: 0f,
                        titleLines = 1,
                        subtitle = video.channel,
                        onFocused = { onPointed(video) }
                    )
                }
            }
            feed.loading -> Row(
                Modifier.padding(TvShelfPadding),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                repeat(4) { Box(Modifier.width(TvCardWidth)) { TvCardSkeleton() } }
            }
            else -> Row(
                Modifier.padding(TvShelfPadding).menuOnTheLeft(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    feed.error ?: "Nada por ahora",
                    Modifier.padding(end = 14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted
                )
                TvButton("Reintentar", Modifier.place(memory, HOME, category.name + ":retry", first)) {
                    vm.loadFeed(category, again = true)
                }
            }
        }
    }
}

/** The end of a row: a card that opens all of it. */
@Composable
private fun TvSeeAll(modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(CardCorner))
            .background(if (focused) Ink else Fill)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text("Ver todo", style = MaterialTheme.typography.labelLarge, color = if (focused) Bg else Ink)
    }
}

/** All of one row, as a grid that goes on. */
@Composable
fun TvCategory(vm: AppViewModel, target: Screen.CategoryList, actions: VideoActions, memory: FocusMemory) {
    val category = target.category
    LaunchedEffect(category, vm.accountVersion) { vm.loadFeed(category) }
    val state = vm.feed(category)
    val progress = progressById(vm)
    val screen = target.key
    val grid = rememberLazyGridState()

    TvGrid(grid) {
        full("title") { TvHeader(category.label) }
        itemsIndexed(state.videos, key = { _, video -> video.id }) { index, video ->
            TvVideoCard(
                video,
                actions,
                Modifier.place(memory, screen, video.id, first = index == 0),
                progress[video.id] ?: 0f
            )
        }
        if (state.videos.isEmpty()) {
            if (state.loading) {
                items(8) { TvCardSkeleton() }
            } else {
                full("empty") {
                    TvMessage("Nada por aquí", state.error.orEmpty(), "Reintentar", Modifier.place(memory, screen, "retry", first = true)) {
                        vm.loadFeed(category, again = true)
                    }
                }
            }
        } else if (state.next != null && !state.loading) {
            full("more") { TvMore(state.videos.size, state.moreFailed) { vm.feedMore(category) } }
        }
    }
}

@Composable
fun TvSearch(vm: AppViewModel, actions: VideoActions, memory: FocusMemory) {
    val state = vm.search
    val focus = LocalFocusManager.current
    val progress = progressById(vm)
    val grid = rememberLazyGridState()
    val typing = state.submitted.isEmpty()

    fun submit(query: String) {
        // Closes the keyboard, and sends the remote to what is found.
        focus.clearFocus()
        vm.submitSearch(query)
        memory.forget(SEARCH)
        memory.enter(SEARCH)
    }

    TvGrid(grid) {
        full("field") { SearchField(vm, Modifier.place(memory, SEARCH, "field", first = typing), ::submit) }
        if (typing) {
            state.suggestions.forEach { suggestion ->
                full("suggestion:$suggestion") {
                    TvLine(suggestion, Modifier.width(520.dp).menuOnTheLeft(), icon = Icons.Rounded.Search) {
                        submit(suggestion)
                    }
                }
            }
        } else {
            val channels = state.channels.take(2)
            channels.forEachIndexed { index, channel ->
                full("channel:" + channel.url) {
                    ChannelLine(channel, Modifier.place(memory, SEARCH, channel.url, first = index == 0), actions)
                }
            }
            itemsIndexed(state.videos, key = { _, video -> video.id }) { index, video ->
                TvVideoCard(
                    video,
                    actions,
                    Modifier.place(memory, SEARCH, video.id, first = index == 0 && channels.isEmpty()),
                    progress[video.id] ?: 0f
                )
            }
            if (state.loading) {
                if (state.videos.isEmpty()) {
                    items(8) { TvCardSkeleton() }
                } else {
                    full("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() } }
                }
            } else if (state.next != null) {
                full("more") { LaunchedEffect(state.next) { vm.searchMore() } }
            } else if (state.videos.isEmpty() && state.channels.isEmpty()) {
                full("nothing") {
                    TvMessage(
                        "Sin resultados",
                        state.error.orEmpty(),
                        "Reintentar",
                        Modifier.place(memory, SEARCH, "retry", first = true)
                    ) { submit(state.submitted) }
                }
            }
        }
    }
}

@Composable
private fun SearchField(vm: AppViewModel, modifier: Modifier, onSubmit: (String) -> Unit) {
    val state = vm.search
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    Row(Modifier.menuOnTheLeft(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .width(520.dp)
                .clip(CircleShape)
                .background(Panel)
                .border(2.dp, if (focused) Ink else Color.Transparent, CircleShape)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = Muted)
            BasicTextField(
                value = state.text,
                onValueChange = vm::typeSearch,
                modifier = modifier
                    .weight(1f)
                    .padding(start = 12.dp)
                    .onFocusChanged { focused = it.isFocused }
                    // With many remotes a text field keeps the arrows for itself and nothing else
                    // could be reached: up and down always leave it, left too while it is empty.
                    .onPreviewKeyEvent { event ->
                        val direction = when (event.key) {
                            Key.DirectionUp -> FocusDirection.Up
                            Key.DirectionDown -> FocusDirection.Down
                            Key.DirectionLeft -> FocusDirection.Left.takeIf { state.text.isEmpty() }
                            else -> null
                        }
                        when {
                            direction != null -> {
                                if (event.type == KeyEventType.KeyDown) focus.moveFocus(direction)
                                true
                            }
                            event.key == Key.DirectionCenter -> {
                                // Only a press that began here: the keyboard may close on a press
                                // and leave its release, which would open it again.
                                if (event.type == KeyEventType.KeyUp && pressed) keyboard?.show()
                                pressed = event.type == KeyEventType.KeyDown
                                true
                            }
                            else -> false
                        }
                    },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                cursorBrush = SolidColor(Ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit(state.text) }),
                decorationBox = { field ->
                    Box {
                        if (state.text.isEmpty()) {
                            Text("Buscar vídeos o canales", style = MaterialTheme.typography.bodyLarge, color = Muted)
                        }
                        field()
                    }
                }
            )
        }
        if (state.text.isNotEmpty()) {
            TvButton("Borrar", Modifier.padding(start = 12.dp), icon = Icons.Rounded.Close) { vm.typeSearch("") }
        }
    }
}

@Composable
private fun ChannelLine(channel: Channel, modifier: Modifier, actions: VideoActions) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .menuOnTheLeft()
            .then(modifier)
            .width(520.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Panel else Color.Transparent)
            .border(2.dp, if (focused) Ink else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable { actions.openChannel(channel.url, channel.name) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(channel.avatar, channel.name, 56.dp)
        Column(Modifier.padding(start = 16.dp)) {
            Text(channel.name, style = MaterialTheme.typography.titleMedium)
            if (channel.subscribers >= 0) {
                Text(
                    "${formatCount(channel.subscribers)} suscriptores",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
            }
        }
    }
}

@Composable
fun TvChannel(vm: AppViewModel, target: Screen.ChannelView, actions: VideoActions, memory: FocusMemory) {
    val state = vm.channels[target.url] ?: ChannelState()
    val account by vm.accounts.current.collectAsState()
    val progress = progressById(vm)
    val page = state.page
    val screen = target.key
    val grid = rememberLazyGridState()
    // To know whether the account already follows this channel.
    LaunchedEffect(account?.api) { vm.loadAccountLists() }

    TvGrid(grid) {
        full("header") {
            Row(Modifier.padding(vertical = 8.dp).menuOnTheLeft(), verticalAlignment = Alignment.CenterVertically) {
                val channel = page?.channel ?: Channel(target.url, target.name)
                Avatar(channel.avatar, channel.name, 72.dp)
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(channel.name, style = MaterialTheme.typography.headlineSmall)
                    if (channel.subscribers >= 0) {
                        Text(
                            "${formatCount(channel.subscribers)} suscriptores",
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                    }
                }
                if (page != null) {
                    val subscription = subscriptionTo(vm, page.channel, target.url)
                    TvButton(
                        if (subscription.subscribed) "Suscrito" else "Suscribirme",
                        Modifier.place(memory, screen, "subscribe", first = page.videos.isEmpty()),
                        icon = if (subscription.subscribed) Icons.Rounded.Check else null,
                        selected = !subscription.subscribed,
                        onClick = subscription.toggle
                    )
                }
            }
        }
        if (page != null) {
            itemsIndexed(page.videos, key = { _, video -> video.id }) { index, video ->
                TvVideoCard(
                    video,
                    actions,
                    Modifier.place(memory, screen, video.id, first = index == 0),
                    progress[video.id] ?: 0f,
                    showChannel = false
                )
            }
            if (page.next != null) {
                full("more") { LaunchedEffect(page.next) { vm.channelMore(target.url) } }
            }
        }
        if (state.loading) {
            full("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() } }
        }
        state.error?.let { error ->
            full("error") {
                TvMessage("Algo falló", error, "Reintentar", Modifier.place(memory, screen, "retry", first = true)) {
                    vm.loadChannel(target.url)
                }
            }
        }
    }
}

/** One of the account's lists: watch later, liked videos, history or a playlist. */
@Composable
fun TvCollection(vm: AppViewModel, target: Screen.Collection, actions: VideoActions, memory: FocusMemory) {
    val state = vm.collections[target.browseId] ?: CollectionState()
    val progress = progressById(vm)
    val screen = target.key
    val grid = rememberLazyGridState()

    TvGrid(grid) {
        full("title") { TvHeader(target.title) }
        itemsIndexed(state.videos, key = { _, video -> video.id }) { index, video ->
            TvVideoCard(
                video,
                actions,
                Modifier.place(memory, screen, video.id, first = index == 0),
                progress[video.id] ?: 0f
            )
        }
        if (state.next != null && !state.loading) {
            full("more") {
                TvMore(state.videos.size, state.moreFailed) { vm.collectionMore(target.browseId) }
            }
        }
        if (state.loading) {
            full("loading") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() } }
        }
        if (state.error != null) {
            full("error") {
                TvMessage("Algo falló", state.error, "Reintentar", Modifier.place(memory, screen, "retry", first = true)) {
                    vm.loadCollection(target.browseId)
                }
            }
        } else if (!state.loading && state.videos.isEmpty()) {
            full("empty") { TvMessage("Está vacía") }
        }
    }
}

@Composable
private fun TvGrid(state: LazyGridState, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(176.dp),
        modifier = Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(start = 8.dp, end = TvEdgeX, top = TvEdgeY, bottom = TvEdgeY),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content
    )
}

private fun LazyGridScope.full(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

/** A row of cards to move along; some room around it lets the focused one grow. */
@Composable
fun <T> TvShelf(items: List<T>, key: (T) -> Any, content: @Composable (Int, T) -> Unit) {
    LazyRow(
        modifier = Modifier.menuOnTheLeft(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(horizontal = TvShelfPadding, vertical = TvShelfPadding)
    ) {
        itemsIndexed(items, key = { _, item -> key(item) }) { index, item -> content(index, item) }
    }
}

/** The end of a grid with more pages: asks for the next one when it comes into view. */
@Composable
private fun TvMore(shown: Int, failed: Boolean, loadMore: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(16.dp).menuOnTheLeft(), Alignment.Center) {
        if (failed) {
            TvButton("No se pudo cargar más. Reintentar", onClick = loadMore)
        } else {
            LaunchedEffect(shown) { loadMore() }
            Spinner()
        }
    }
}

@Composable
private fun TvCardSkeleton() {
    Column {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(CardCorner)).placeholder())
        Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(4.dp)).placeholder())
        Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.5f).height(12.dp).clip(RoundedCornerShape(4.dp)).placeholder())
    }
}

private const val HOME = "home"
private const val SEARCH = "search"
