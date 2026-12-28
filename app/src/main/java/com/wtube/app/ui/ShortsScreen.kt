package com.wtube.app.ui

import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.wtube.app.R
import com.wtube.app.data.Channel
import com.wtube.app.data.ShortVideo
import com.wtube.app.player.ShortsPlayer
import kotlinx.coroutines.delay

/** The one on screen, the next and the one before. */
private const val PHONE_PLAYERS = 3
/** A Short left before this has not really been watched. */
private const val WATCHED_MS = 3_000L
/** Behind the buttons and under the letters, which must be read over any picture. */
private val OverVideo = Color(0x66000000)
private val Readable = Shadow(Color(0xB3000000), Offset(0f, 1f), 6f)

/** Vertical videos, one per screen: swipe up for the next one, tap to pause. */
@Composable
fun ShortsScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    LaunchedEffect(vm.accountVersion) { vm.loadShorts() }
    val state = vm.shorts
    val player = rememberShortsPlayer(vm, PHONE_PLAYERS)
    LaunchedEffect(state.videos.isEmpty()) { if (state.videos.isEmpty()) player.leave() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            state.videos.isNotEmpty() -> ShortsPages(vm, actions, player, bottomPadding.calculateBottomPadding())
            state.loading -> Spinner(Modifier.align(Alignment.Center))
            else -> Box(Modifier.align(Alignment.Center)) {
                Message("Shorts", state.error.orEmpty(), "Reintentar") { vm.loadShorts(again = true) }
            }
        }
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Shorts", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(shadow = Readable))
            RoundAction(Icons.Rounded.Search, "Buscar", size = 40.dp, fill = OverVideo) { vm.openSearch() }
        }
    }
}

/**
 * The players for the Shorts on screen. They pause with the app, give way to the main player, and
 * are let go with the screen.
 */
@Composable
fun rememberShortsPlayer(vm: AppViewModel, size: Int): ShortsPlayer {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val player = remember {
        ShortsPlayer(context, vm.youtube, size, scope) { id, watchedMs ->
            if (watchedMs >= WATCHED_MS) vm.watchedShort(id, watchedMs)
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    var started by remember { mutableStateOf(false) }
    LifecycleStartEffect(player) {
        started = true
        onStopOrDispose {
            started = false
            player.setVisible(false)
        }
    }
    LaunchedEffect(started, vm.playerExpanded) { player.setVisible(started && !vm.playerExpanded) }
    // Only one thing sounds at a time.
    LaunchedEffect(Unit) { vm.engine.player.pause() }

    val view = LocalView.current
    val playing = !player.paused
    DisposableEffect(view, playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }

    val account by vm.accounts.current.collectAsState()
    val current = vm.shorts.videos.getOrNull(vm.shortsIndex)?.id
    LaunchedEffect(current, account?.api) {
        if (current != null && account != null) {
            // Not for every one swiped past.
            delay(800)
            vm.learnShort(current)
        }
    }
    return player
}

/** Points the players at the Short at [index], and keeps what comes after it ready. */
fun followShorts(vm: AppViewModel, player: ShortsPlayer, index: Int) {
    val videos = vm.shorts.videos
    val current = videos.getOrNull(index)
    if (current == null) {
        player.leave()
        vm.moreShorts()
        return
    }
    vm.shortsIndex = index
    player.show(current.id, listOfNotNull(videos.getOrNull(index + 1)?.id, videos.getOrNull(index - 1)?.id))
    videos.getOrNull(index + 2)?.let { vm.youtube.prefetch(it.id) }
    // What is written over each one, ready before it comes into view.
    for (i in index..index + 2) vm.detailShort(i)
    if (index >= videos.size - 3) vm.moreShorts()
}

@Composable
private fun ShortsPages(vm: AppViewModel, actions: VideoActions, player: ShortsPlayer, bottom: Dp) {
    val pager = rememberPagerState(vm.shortsIndex.coerceIn(0, vm.shorts.videos.lastIndex)) {
        vm.shorts.videos.size + if (vm.shorts.next != null) 1 else 0
    }
    val videos = vm.shorts.videos
    val index = pager.currentPage
    LaunchedEffect(index, videos.getOrNull(index)?.id, videos.size) { followShorts(vm, player, index) }

    VerticalPager(
        pager,
        Modifier.fillMaxSize(),
        beyondViewportPageCount = 1,
        key = { videos.getOrNull(it)?.id ?: "more" }
    ) { page ->
        val short = videos.getOrNull(page)
        if (short == null) MoreShorts(vm)
        else ShortPage(vm, actions, player, short, active = page == index, bottom)
    }
}

@Composable
private fun MoreShorts(vm: AppViewModel) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (vm.shorts.moreFailed) ActionButton("No se pudo cargar más. Reintentar", primary = true) { vm.moreShorts() }
        else Spinner()
    }
}

@Composable
private fun ShortPage(
    vm: AppViewModel,
    actions: VideoActions,
    player: ShortsPlayer,
    short: ShortVideo,
    active: Boolean,
    bottom: Dp
) {
    val slot = player.slot(short.id)
    Box(Modifier.fillMaxSize()) {
        ShortPicture(short, slot, Modifier.fillMaxSize())
        // So that what is written over the video can be read.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x80000000), 0.17f to Color.Transparent,
                    0.52f to Color.Transparent, 1f to Color(0xE0000000)
                )
            )
        )
        Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { player.toggle() })
        ShortStatus(player, slot, active, Modifier.align(Alignment.Center))
        ShortActions(
            vm, actions, short, slot,
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = bottom + 14.dp)
        )
        ShortInfo(
            vm, actions, short,
            Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 92.dp, bottom = bottom + 14.dp)
        )
        ShortProgress(
            slot, active,
            Modifier.align(Alignment.BottomStart).padding(start = 18.dp, end = 18.dp, bottom = bottom)
        )
    }
}

/** What stands over the picture while there is nothing to watch, or it is paused. */
@Composable
fun ShortStatus(player: ShortsPlayer, slot: ShortsPlayer.Slot?, active: Boolean, modifier: Modifier) {
    val error = slot?.error
    when {
        error != null -> Column(modifier.padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            ActionButton("Reintentar", Modifier.padding(top = 14.dp), primary = true, onClick = player::retry)
        }
        active && player.paused -> Box(
            modifier.size(72.dp).clip(CircleShape).background(Color(0x99000000)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.PlayArrow, "Reproducir", Modifier.size(40.dp), tint = Ink)
        }
        slot == null || slot.buffering -> LateSpinner(modifier)
    }
}

/** Only for a wait that is noticed: going round to the start takes an instant. */
@Composable
private fun LateSpinner(modifier: Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(500)
        show = true
    }
    if (show) Spinner(modifier)
}

/** The video, with its still picture over it until it starts. */
@OptIn(UnstableApi::class)
@Composable
fun ShortPicture(short: ShortVideo, slot: ShortsPlayer.Slot?, modifier: Modifier) {
    Box(modifier) {
        if (slot != null) {
            val size = slot.videoSize
            // Vertical videos fill the screen; wider ones are shown whole.
            val fill = size.height == 0 || size.width * size.pixelWidthHeightRatio / size.height < 0.7f
            AndroidView(
                factory = { LayoutInflater.from(it).inflate(R.layout.video_surface, null) as PlayerView },
                modifier = Modifier.fillMaxSize(),
                onReset = { it.player = null },
                onRelease = { it.player = null },
                update = {
                    it.player = slot.player
                    it.resizeMode =
                        if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            )
        }
        if (slot?.rendered != true) {
            AsyncImage(short.picture, short.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun ShortActions(
    vm: AppViewModel,
    actions: VideoActions,
    short: ShortVideo,
    slot: ShortsPlayer.Slot?,
    modifier: Modifier
) {
    val account by vm.accounts.current.collectAsState()
    val likedVideos by vm.accounts.liked.collectAsState()
    // What the extraction knows is fuller: the title as written, the duration.
    val video = slot?.stream?.video ?: short.asVideo()
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (account != null) {
            val liked = likedVideos[short.id] ?: short.liked
            SideAction(
                if (liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                if (short.likes >= 0) formatCount(short.likes) else "Me gusta",
                liked
            ) { vm.accounts.setLiked(short.id, !liked) }
        }
        val saved = actions.isSaved(video)
        SideAction(
            if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
            if (saved) "Guardado" else "Guardar",
            saved
        ) { actions.toggleSaved(video) }
        SideAction(Icons.Rounded.Share, "Compartir", false) { actions.share(video) }
    }
}

@Composable
private fun SideAction(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        RoundAction(icon, label, active = active, size = 50.dp, fill = OverVideo, onClick = onClick)
        Text(label, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall.copy(shadow = Readable))
    }
}

@Composable
private fun ShortInfo(vm: AppViewModel, actions: VideoActions, short: ShortVideo, modifier: Modifier) {
    Column(modifier) {
        if (short.channel.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val open = Modifier.clickable(enabled = short.channelUrl.isNotEmpty()) {
                    actions.openChannel(short.channelUrl, short.channel)
                }
                Avatar(short.channelAvatar, short.channel, 38.dp)
                Text(
                    short.channel,
                    Modifier.weight(1f, fill = false).then(open).padding(start = 10.dp, end = 12.dp),
                    style = MaterialTheme.typography.titleSmall.copy(shadow = Readable),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (short.channelUrl.isNotEmpty()) {
                    val subscription = subscriptionTo(vm, Channel(short.channelUrl, short.channel, short.channelAvatar))
                    SubscribeButton(subscription.subscribed, onClick = subscription.toggle)
                }
            }
        }
        if (short.title.isNotEmpty()) {
            Text(
                short.title,
                Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.titleSmall.copy(shadow = Readable),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ShortProgress(slot: ShortsPlayer.Slot?, active: Boolean, modifier: Modifier) {
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(slot, active) {
        while (slot != null && active) {
            val duration = slot.player.duration
            progress = if (duration > 0) (slot.player.currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f
            delay(100)
        }
    }
    Box(modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color(0x55FFFFFF))) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Signal))
    }
}
