package com.wtube.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.wtube.app.data.Channel
import com.wtube.app.ui.AppViewModel
import com.wtube.app.ui.Avatar
import com.wtube.app.ui.Category
import com.wtube.app.ui.ChannelState
import com.wtube.app.ui.CollectionState
import com.wtube.app.ui.Ink
import com.wtube.app.ui.Muted
import com.wtube.app.ui.Panel
import com.wtube.app.ui.Screen
import com.wtube.app.ui.Spinner
import com.wtube.app.ui.VideoActions
import com.wtube.app.ui.formatCount
import com.wtube.app.ui.placeholder
import com.wtube.app.ui.progressById
import com.wtube.app.ui.subscriptionTo
import com.wtube.app.ui.unfinished

/** The width of a card in a shelf; grids make theirs at least a little smaller. */
val TvCardWidth = 188.dp

@Composable
fun TvHome(vm: AppViewModel, actions: VideoActions, memory: FocusMemory) {
    val state = vm.home
    val progress = progressById(vm)
    val history by vm.library.history.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val categories = Category.entries.filter { !it.needsAccount || account != null }
    val resume = if (vm.category == Category.FOR_YOU) history.unfinished() else emptyList()
    val grid = rememberLazyGridState()
    LaunchedEffect(vm.homeVersion) { if (grid.firstVisibleItemIndex < 3) grid.scrollToItem(0) }

    TvGrid(grid) {
        full("tabs") {
            LazyRow(
                modifier = Modifier.menuOnTheLeft(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            ) {
                itemsIndexed(categories) { _, category ->
                    TvButton(
                        category.label,
                        Modifier.place(memory, HOME, "tab:" + category.name),
                        selected = category == vm.category
                    ) { vm.selectCategory(category) }
                }
            }
        }
        state.notice?.let { notice ->
            full("notice") { Text(notice, style = MaterialTheme.typography.bodySmall, color = Muted) }
        }
        if (state.videos.isEmpty()) {
            if (state.loading) {
                items(8) { TvCardSkeleton() }
            } else {
                full("empty") {
                    TvMessage(
                        "Nada por aquí",
                        state.error.orEmpty(),
                        "Reintentar",
                        Modifier.place(memory, HOME, "retry", first = true),
                        vm::refreshHome
                    )
                }
            }
        } else {
            if (resume.isNotEmpty()) {
                full("resume") {
                    Column {
                        TvHeader("Seguir viendo")
                        TvShelf(resume, { it.video.id }) { index, entry ->
                            TvVideoCard(
                                entry.video,
                                actions,
                                Modifier.width(TvCardWidth).place(memory, HOME, "resume:" + entry.video.id, index == 0),
                                entry.progress
                            )
                        }
                        TvHeader(vm.category.label)
                    }
                }
            }
            itemsIndexed(state.videos, key = { _, video -> video.id }) { index, video ->
                TvVideoCard(
                    video,
                    actions,
                    Modifier.place(memory, HOME, video.id, first = index == 0 && resume.isEmpty()),
                    progress[video.id] ?: 0f
                )
            }
            if (state.next != null) {
                full("more") { TvMore(state.videos.size, state.moreFailed, vm::homeMore) }
            }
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
                .clip(RoundedCornerShape(14.dp))
                .background(Panel)
                .border(2.dp, if (focused) Ink else Color.Transparent, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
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
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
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
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).placeholder())
        Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(4.dp)).placeholder())
        Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.5f).height(12.dp).clip(RoundedCornerShape(4.dp)).placeholder())
    }
}

private const val HOME = "home"
private const val SEARCH = "search"
