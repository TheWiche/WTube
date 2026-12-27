package com.wtube.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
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
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                "Atrás",
                Modifier.clip(CircleShape).clickable { vm.back() }.padding(12.dp)
            )
            Text(
                target.title,
                Modifier.padding(start = 4.dp, end = 16.dp),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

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
