package com.wtube.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.wtube.app.R

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    val state = vm.home
    val progress = progressById(vm)
    val history by vm.library.history.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val categories = Category.entries.filter { !it.needsAccount || account != null }
    val resume = if (vm.category == Category.FOR_YOU) history.unfinished() else emptyList()
    val list = rememberLazyListState()
    // Without this, a refreshed list stays anchored to whichever card was first before.
    LaunchedEffect(vm.homeVersion) {
        if (list.firstVisibleItemIndex < 3) list.scrollToItem(0)
    }
    LaunchedEffect(vm.category) {
        if (list.firstVisibleItemIndex > 1) list.scrollToItem(1)
    }

    PullToRefreshBox(
        isRefreshing = state.loading && state.videos.isNotEmpty(),
        onRefresh = vm::refreshHome,
        modifier = Modifier.fillMaxSize().statusBarsPadding()
    ) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = bottomPadding) {
            item {
                Row(
                    Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(painterResource(R.drawable.ic_mark), null, Modifier.size(28.dp), tint = Ink)
                    Text("WTube", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.headlineMedium)
                }
            }
            stickyHeader { CategoryTabs(categories, vm.category, vm::selectCategory) }
            state.notice?.let { notice ->
                item(key = "notice") {
                    Text(
                        notice,
                        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                }
            }

            if (state.videos.isEmpty()) {
                if (state.loading) {
                    items(3) { CardSkeleton() }
                } else {
                    item { Message("Nada por aquí", state.error.orEmpty(), "Reintentar", vm::refreshHome) }
                }
            } else {
                // The first video leads, then what was left half way, then everything else.
                val first = state.videos.first()
                item(key = first.id) { VideoCard(first, actions, progress[first.id] ?: 0f) }
                if (resume.isNotEmpty()) {
                    item(key = "resume") {
                        Column(Modifier.padding(bottom = 22.dp)) {
                            SectionHeader("Seguir viendo")
                            ContinueShelf(resume, actions)
                        }
                    }
                }
                items(state.videos.drop(1), key = { it.id }) { video ->
                    VideoCard(video, actions, progress[video.id] ?: 0f)
                }
                if (state.next != null) {
                    item(key = "more") { MoreRow(state.videos.size, state.moreFailed, vm::homeMore) }
                }
            }
        }
    }
}

@Composable
private fun CategoryTabs(categories: List<Category>, selected: Category, onSelect: (Category) -> Unit) {
    Box(Modifier.fillMaxWidth().background(Bg).padding(bottom = 12.dp)) {
        HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = Line)
        LazyRow(contentPadding = PaddingValues(horizontal = 6.dp)) {
            items(categories) { category ->
                val current = category == selected
                Column(
                    Modifier.clickable { onSelect(category) }.padding(horizontal = 10.dp).width(IntrinsicSize.Max),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        category.label,
                        Modifier.padding(vertical = 11.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (current) Ink else Muted
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(if (current) Signal else Color.Transparent)
                    )
                }
            }
        }
    }
}
