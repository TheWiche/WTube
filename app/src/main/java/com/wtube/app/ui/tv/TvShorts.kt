package com.wtube.app.ui.tv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.ThumbUp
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wtube.app.data.Channel
import com.wtube.app.data.ShortVideo
import com.wtube.app.player.ShortsPlayer
import com.wtube.app.ui.AppViewModel
import com.wtube.app.ui.Avatar
import com.wtube.app.ui.Bg
import com.wtube.app.ui.Ink
import com.wtube.app.ui.Muted
import com.wtube.app.ui.ShortPicture
import com.wtube.app.ui.ShortProgress
import com.wtube.app.ui.ShortStatus
import com.wtube.app.ui.SoftImage
import com.wtube.app.ui.Spinner
import com.wtube.app.ui.VideoActions
import com.wtube.app.ui.followShorts
import com.wtube.app.ui.formatCount
import com.wtube.app.ui.rememberShortsPlayer
import com.wtube.app.ui.subscriptionTo

private const val SHORTS = "shorts"
/** A television decodes fewer videos at once: the one on screen and the next. */
private const val TV_PLAYERS = 2

/**
 * One Short at a time in the middle of the screen: up and down on the remote change it, OK pauses,
 * and what can be done with it is to the sides.
 */
@Composable
fun TvShorts(vm: AppViewModel, actions: VideoActions, memory: FocusMemory) {
    LaunchedEffect(vm.accountVersion) { vm.loadShorts() }
    val state = vm.shorts
    val player = rememberShortsPlayer(vm, TV_PLAYERS)
    LaunchedEffect(state.videos.isEmpty()) { if (state.videos.isEmpty()) player.leave() }
    if (state.videos.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            if (state.loading) Spinner(size = 52.dp)
            else TvMessage(
                "Shorts",
                state.error.orEmpty(),
                "Reintentar",
                Modifier.place(memory, SHORTS, "retry", first = true)
            ) { vm.loadShorts(again = true) }
        }
        return
    }
    val index = vm.shortsIndex.coerceIn(0, state.videos.lastIndex)
    val short = state.videos[index]
    LaunchedEffect(index, short.id, state.videos.size) { followShorts(vm, player, index) }

    fun go(step: Int) {
        val target = index + step
        if (target in state.videos.indices) vm.shortsIndex = target
        else if (step > 0) vm.moreShorts()
    }

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            // Keys of their own on many remotes. They work wherever the focus is.
            val media: (() -> Unit)? = when (event.key) {
                Key.MediaPlayPause -> { { player.toggle() } }
                Key.MediaPlay -> { { player.resume() } }
                Key.MediaPause -> { { player.pause() } }
                Key.MediaNext -> { { go(1) } }
                Key.MediaPrevious -> { { go(-1) } }
                else -> null
            }
            if (media != null && event.type == KeyEventType.KeyDown) media()
            media != null
        }
    ) {
        Crossfade(short.picture, Modifier.fillMaxSize(), tween(400), label = "backdrop") {
            SoftImage(it, Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Color(0x8C000000)))
        // Melts into the side menu.
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Bg, 0.16f to Color.Transparent)))
        Row(
            Modifier.fillMaxSize().padding(vertical = 20.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Bottom
        ) {
            About(vm, actions, short, memory)
            Screen(vm, player, index, memory, ::go)
            Buttons(vm, actions, short, player, memory)
        }
    }
}

@Composable
private fun About(vm: AppViewModel, actions: VideoActions, short: ShortVideo, memory: FocusMemory) {
    Column(Modifier.width(250.dp).padding(end = 24.dp, bottom = 10.dp).menuOnTheLeft()) {
        if (short.channel.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(short.channelAvatar, short.channel, 34.dp)
                Text(
                    short.channel,
                    Modifier.padding(start = 10.dp),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            short.title,
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        if (short.channelUrl.isNotEmpty()) {
            val subscription = subscriptionTo(vm, Channel(short.channelUrl, short.channel, short.channelAvatar))
            TvButton(
                if (subscription.subscribed) "Suscrito" else "Suscribirme",
                Modifier.padding(top = 14.dp).place(memory, SHORTS, "subscribe"),
                onClick = subscription.toggle
            )
            TvButton("Ir al canal", Modifier.padding(top = 10.dp).place(memory, SHORTS, "channel")) {
                actions.openChannel(short.channelUrl, short.channel)
            }
        }
    }
}

/** The video itself: what the remote starts on. */
@Composable
private fun Screen(vm: AppViewModel, player: ShortsPlayer, index: Int, memory: FocusMemory, go: (Int) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .fillMaxHeight()
            .aspectRatio(9f / 16f)
            .clip(shape)
            .background(Color.Black)
            .border(3.dp, if (focused) Ink else Color.Transparent, shape)
            .place(memory, SHORTS, "video", first = true)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionUp -> -1
                    Key.DirectionDown -> 1
                    else -> 0
                }
                val confirm = event.isConfirm()
                if (event.type == KeyEventType.KeyDown) {
                    if (step != 0) go(step)
                    else if (confirm && event.nativeKeyEvent.repeatCount == 0) player.toggle()
                }
                step != 0 || confirm
            }
            .focusable()
            // For a finger or a mouse.
            .pointerInput(player) { detectTapGestures { player.toggle() } }
    ) {
        // The next one comes up from below, as on a phone.
        AnimatedContent(
            index,
            transitionSpec = {
                val down = targetState > initialState
                slideInVertically { if (down) it else -it } togetherWith slideOutVertically { if (down) -it else it }
            },
            label = "short"
        ) { page ->
            val short = vm.shorts.videos.getOrNull(page) ?: return@AnimatedContent
            val slot = player.slot(short.id)
            Box(Modifier.fillMaxSize()) {
                ShortPicture(short, slot, Modifier.fillMaxSize())
                ShortStatus(player, slot, active = page == index, Modifier.align(Alignment.Center))
                ShortProgress(
                    slot,
                    active = page == index,
                    Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun Buttons(
    vm: AppViewModel,
    actions: VideoActions,
    short: ShortVideo,
    player: ShortsPlayer,
    memory: FocusMemory
) {
    val account by vm.accounts.current.collectAsState()
    val likedVideos by vm.accounts.liked.collectAsState()
    val video = player.slot(short.id)?.stream?.video ?: short.asVideo()
    Column(Modifier.width(220.dp).padding(start = 24.dp, bottom = 10.dp)) {
        if (account != null) {
            val liked = likedVideos[short.id] ?: short.liked
            TvButton(
                if (short.likes >= 0) formatCount(short.likes) else "Me gusta",
                Modifier.place(memory, SHORTS, "like"),
                icon = if (liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                selected = liked
            ) { vm.accounts.setLiked(short.id, !liked) }
        }
        val saved = actions.isSaved(video)
        TvButton(
            if (saved) "Guardado" else "Guardar",
            Modifier.padding(top = 10.dp).place(memory, SHORTS, "save"),
            icon = if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
            selected = saved
        ) { actions.toggleSaved(video) }
        Column(Modifier.padding(top = 34.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Hint(listOf(Icons.Rounded.KeyboardArrowUp, Icons.Rounded.KeyboardArrowDown), "Cambiar de Short")
            Hint(listOf(Icons.Rounded.Pause), "OK para pausar")
        }
    }
}

@Composable
private fun Hint(icons: List<ImageVector>, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(44.dp)) {
            icons.forEach { Icon(it, null, Modifier.size(20.dp), tint = Muted) }
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}
