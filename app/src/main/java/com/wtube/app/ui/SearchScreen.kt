package com.wtube.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.wtube.app.data.Channel

@Composable
fun SearchScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    val state = vm.search
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val progress = progressById(vm)
    LaunchedEffect(Unit) { if (state.submitted.isEmpty()) requester.requestFocus() }

    fun submit(query: String) {
        focus.clearFocus()
        vm.submitSearch(query)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(CircleShape)
                .background(Panel)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Opened on top of a section, the search says how to go back to it.
            if (vm.backStack.size > 1) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    "Volver",
                    Modifier.size(22.dp).clip(CircleShape).clickable {
                        focus.clearFocus()
                        vm.back()
                    },
                    tint = Ink
                )
            } else {
                Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = Muted)
            }
            BasicTextField(
                value = state.text,
                onValueChange = vm::typeSearch,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp).focusRequester(requester),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                cursorBrush = SolidColor(Ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(state.text) }),
                decorationBox = { field ->
                    Box {
                        if (state.text.isEmpty()) {
                            Text("Buscar vídeos o canales", style = MaterialTheme.typography.bodyLarge, color = Muted)
                        }
                        field()
                    }
                }
            )
            if (state.text.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close,
                    "Borrar",
                    Modifier.size(22.dp).clip(CircleShape).clickable { vm.typeSearch("") },
                    tint = Muted
                )
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomPadding) {
            if (state.submitted.isEmpty()) {
                items(state.suggestions) { suggestion ->
                    Row(
                        Modifier.fillMaxWidth().clickable { submit(suggestion) }.padding(horizontal = 20.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = Muted)
                        Text(suggestion, Modifier.weight(1f).padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge)
                        Icon(
                            Icons.Rounded.NorthWest,
                            "Completar",
                            Modifier.size(20.dp).clip(CircleShape).clickable { vm.typeSearch(suggestion) },
                            tint = Muted
                        )
                    }
                }
            } else {
                items(state.channels, key = { it.url }) { ChannelRow(it, actions) }
                items(state.videos, key = { it.id }) { VideoRow(it, actions, progress[it.id] ?: 0f) }
                if (state.loading) {
                    if (state.videos.isEmpty()) {
                        items(5) { RowSkeleton() }
                    } else {
                        item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { Spinner() } }
                    }
                } else if (state.next != null) {
                    item { LaunchedEffect(state.next) { vm.searchMore() } }
                } else if (state.videos.isEmpty() && state.channels.isEmpty()) {
                    item {
                        Message("Sin resultados", state.error.orEmpty(), "Reintentar") { submit(state.submitted) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(channel: Channel, actions: VideoActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { actions.openChannel(channel.url, channel.name) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(channel.avatar, channel.name, 56.dp)
        Column(Modifier.padding(start = 16.dp)) {
            Text(channel.name, style = MaterialTheme.typography.titleSmall)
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
