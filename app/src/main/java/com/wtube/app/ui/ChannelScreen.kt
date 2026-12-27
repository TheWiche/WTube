package com.wtube.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wtube.app.data.Channel

@Composable
fun ChannelScreen(
    vm: AppViewModel,
    target: Screen.ChannelView,
    actions: VideoActions,
    bottomPadding: PaddingValues
) {
    val state = vm.channels[target.url] ?: ChannelState()
    val subscriptions by vm.library.subscriptions.collectAsState()
    val progress = progressById(vm)

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = bottomPadding) {
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás", Modifier.glassButton { vm.back() })
                Text(
                    state.page?.channel?.name ?: target.name,
                    Modifier.padding(start = 14.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        val page = state.page
        if (page != null) {
            item {
                if (page.banner.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(96.dp).glass(MaterialTheme.shapes.large)) {
                        AsyncImage(page.banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99050610)))))
                    }
                }
                val channel = page.channel
                val subscribed = subscriptions.any { it.url == target.url || it.url == channel.url }
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(channel.avatar, channel.name, 68.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(channel.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (channel.subscribers >= 0) {
                            Text(
                                "${formatCount(channel.subscribers)} suscriptores",
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted
                            )
                        }
                    }
                    SubscribeButton(subscribed) {
                        val saved = subscriptions.firstOrNull { it.url == target.url }
                        vm.library.toggleSubscription(saved ?: Channel(channel.url, channel.name, channel.avatar, channel.subscribers))
                    }
                }
            }
            items(page.videos, key = { it.id }) { VideoCard(it, actions, progress[it.id] ?: 0f) }
            if (page.next != null) {
                item { LaunchedEffect(page.next) { vm.channelMore(target.url) } }
            }
        }
        if (state.loading) {
            item { Box(Modifier.fillMaxWidth().padding(28.dp), Alignment.Center) { OrbitLoader() } }
        }
        if (state.error != null) {
            item { Message("Algo falló", state.error, "Reintentar") { vm.loadChannel(target.url) } }
        }
    }
}

@Composable
fun SubscribeButton(subscribed: Boolean, onClick: () -> Unit) {
    NeonChip(if (subscribed) "Suscrito" else "Suscribirme", selected = !subscribed, onClick = onClick)
}
