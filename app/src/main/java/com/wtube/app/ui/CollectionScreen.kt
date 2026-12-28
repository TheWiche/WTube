package com.wtube.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One of the account's lists: watch later, liked videos, history or a playlist. */
@Composable
fun CollectionScreen(
    vm: AppViewModel,
    target: Screen.Collection,
    actions: VideoActions,
    bottomPadding: PaddingValues
) {
    val state = vm.collections[target.browseId] ?: CollectionState()
    val progress = progressById(vm)

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle(target.title, { vm.back() })

        LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomPadding) {
            items(state.videos, key = { it.id }) { VideoRow(it, actions, progress[it.id] ?: 0f) }
            if (state.next != null && !state.loading) {
                item(key = "more") {
                    MoreRow(state.videos.size, state.moreFailed) { vm.collectionMore(target.browseId) }
                }
            }
            if (state.loading) {
                item { Box(Modifier.fillMaxWidth().padding(28.dp), Alignment.Center) { Spinner() } }
            }
            if (state.error != null) {
                item { Message("Algo falló", state.error, "Reintentar") { vm.loadCollection(target.browseId) } }
            } else if (!state.loading && state.videos.isEmpty()) {
                item { Message("Está vacía") }
            }
        }
    }
}
