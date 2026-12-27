package com.wtube.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    val state = vm.home
    val progress = progressById(vm)
    val list = rememberLazyListState()
    // Without this, a refreshed list stays anchored to whichever card was first before.
    LaunchedEffect(vm.homeVersion) {
        if (list.firstVisibleItemIndex < 3) list.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.padding(start = 18.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GradientTitle("WTube")
            Spacer(Modifier.width(8.dp).weight(1f))
            Icon(
                Icons.Rounded.Search,
                "Buscar",
                Modifier.glassButton { vm.navigate(Screen.Search) }
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(Category.entries) { category ->
                NeonChip(category.label, selected = category == vm.category) { vm.selectCategory(category) }
            }
        }
        PullToRefreshBox(
            isRefreshing = state.loading && state.videos.isNotEmpty(),
            onRefresh = vm::refreshHome
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = bottomPadding) {
                if (state.videos.isEmpty()) {
                    if (state.loading) {
                        items(3) { VideoSkeleton() }
                    } else {
                        item {
                            Message("Nada por aquí", state.error.orEmpty(), "Reintentar", vm::refreshHome)
                        }
                    }
                }
                items(state.videos, key = { it.id }) { video ->
                    VideoCard(video, actions, progress[video.id] ?: 0f)
                }
            }
        }
    }
}
