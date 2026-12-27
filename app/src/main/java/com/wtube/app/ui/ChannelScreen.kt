package com.wtube.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wtube.app.data.Channel
import com.wtube.app.data.account.YouTubeAccount

@Composable
fun ChannelScreen(
    vm: AppViewModel,
    target: Screen.ChannelView,
    actions: VideoActions,
    bottomPadding: PaddingValues
) {
    val state = vm.channels[target.url] ?: ChannelState()
    val account by vm.accounts.current.collectAsState()
    val progress = progressById(vm)
    val page = state.page
    // To know whether the account already follows this channel.
    LaunchedEffect(account?.api) { vm.loadAccountLists() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                "Atrás",
                Modifier.clip(CircleShape).clickable { vm.back() }.padding(12.dp)
            )
            Text(
                page?.channel?.name ?: target.name,
                Modifier.padding(start = 4.dp, end = 16.dp),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomPadding) {
            if (page != null) {
                item {
                    val channel = page.channel
                    val subscription = subscriptionTo(vm, channel, target.url)
                    if (page.banner.isNotEmpty()) {
                        AsyncImage(
                            page.banner,
                            null,
                            Modifier.fillMaxWidth().aspectRatio(3.6f).background(Panel),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(channel.avatar, channel.name, 72.dp)
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(channel.name, style = MaterialTheme.typography.headlineSmall)
                            if (channel.subscribers >= 0) {
                                Text(
                                    "${formatCount(channel.subscribers)} suscriptores",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted
                                )
                            }
                        }
                    }
                    SubscribeButton(
                        subscription.subscribed,
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        subscription.toggle
                    )
                    SectionHeader("Vídeos")
                }
                items(page.videos, key = { it.id }) {
                    VideoRow(it, actions, progress[it.id] ?: 0f, showChannel = false)
                }
                if (page.next != null) {
                    item { LaunchedEffect(page.next) { vm.channelMore(target.url) } }
                }
            }
            if (state.loading) {
                item { Box(Modifier.fillMaxWidth().padding(28.dp), Alignment.Center) { Spinner() } }
            }
            if (state.error != null) {
                item { Message("Algo falló", state.error, "Reintentar") { vm.loadChannel(target.url) } }
            }
        }
    }
}

/** Whether a channel is followed, by the account when there is one, and how to change that. */
class Subscription(val subscribed: Boolean, val toggle: () -> Unit)

@Composable
fun subscriptionTo(vm: AppViewModel, channel: Channel, pageUrl: String = channel.url): Subscription {
    val subscriptions by vm.library.subscriptions.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val followed by vm.accounts.subscribed.collectAsState()
    val id = (YouTubeAccount.channelId(channel.url) ?: YouTubeAccount.channelId(pageUrl))?.takeIf { account != null }
    val subscribed = if (id != null) followed[id] == true
    else subscriptions.any { it.url == pageUrl || it.url == channel.url }
    return Subscription(subscribed) {
        if (id != null) vm.accounts.setSubscribed(id, !subscribed)
        else vm.library.toggleSubscription(subscriptions.firstOrNull { it.url == pageUrl } ?: channel)
    }
}

@Composable
fun SubscribeButton(subscribed: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    ActionButton(
        if (subscribed) "Suscrito" else "Suscribirme",
        modifier,
        primary = !subscribed,
        icon = if (subscribed) Icons.Rounded.Check else null,
        onClick = onClick
    )
}
