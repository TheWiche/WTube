package com.wtube.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The top of a screen that was opened from another: the way back and its name. */
@Composable
fun ScreenTitle(title: String, onBack: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.ArrowBack,
            "Atrás",
            Modifier.clip(CircleShape).clickable(onClick = onBack).padding(10.dp)
        )
        Text(
            title,
            Modifier.weight(1f).padding(start = 4.dp, end = 8.dp),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        trailing()
    }
}

/** Everything in one row of the home screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryListScreen(
    vm: AppViewModel,
    target: Screen.CategoryList,
    actions: VideoActions,
    bottomPadding: PaddingValues
) {
    val category = target.category
    LaunchedEffect(category, vm.accountVersion) { vm.loadFeed(category) }
    val state = vm.feed(category)
    val progress = progressById(vm)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle(category.label, { vm.back() })
        PullToRefreshBox(
            isRefreshing = state.loading && state.videos.isNotEmpty(),
            onRefresh = { vm.loadFeed(category, again = true, pulled = true) },
            modifier = Modifier.fillMaxSize()
        ) {
            // After a pull the list starts from its top again, not from where its first card went.
            val list = key(state.turn) { rememberLazyListState() }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = bottomPadding) {
                if (state.videos.isEmpty()) {
                    if (state.loading) {
                        items(3) { CardSkeleton() }
                    } else {
                        item {
                            Message("Nada por aquí", state.error.orEmpty(), "Reintentar") { vm.loadFeed(category, again = true) }
                        }
                    }
                } else {
                    items(state.videos, key = { it.id }) { VideoCard(it, actions, progress[it.id] ?: 0f) }
                    if (state.next != null) {
                        item(key = "more") { MoreRow(state.videos.size, state.moreFailed) { vm.feedMore(category) } }
                    }
                }
            }
        }
    }
}

@Composable
fun SavedScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    val saved by vm.library.saved.collectAsState()
    val progress = progressById(vm)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle("Guardados", { vm.back() })
        LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomPadding) {
            items(saved, key = { it.id }) { VideoRow(it, actions, progress[it.id] ?: 0f) }
            if (saved.isEmpty()) item { Message("Está vacía") }
        }
    }
}

@Composable
fun HistoryScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    val history by vm.library.history.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle("Historial", { vm.back() }) {
            if (history.isNotEmpty()) {
                TextAction(if (confirmClear) "Toca otra vez" else "Borrar") {
                    if (confirmClear) vm.library.clearHistory()
                    confirmClear = !confirmClear
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomPadding) {
            items(history, key = { it.video.id }) { VideoRow(it.video, actions, it.progress) }
            if (history.isEmpty()) item { Box(Modifier.fillMaxWidth()) { Message("Lo que veas aparecerá aquí.") } }
        }
    }
}
