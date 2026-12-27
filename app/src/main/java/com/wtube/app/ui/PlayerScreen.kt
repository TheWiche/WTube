package com.wtube.app.ui

import android.view.LayoutInflater
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.wtube.app.R
import com.wtube.app.data.Channel
import com.wtube.app.data.account.YouTubeAccount
import com.wtube.app.player.NowPlaying
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val MiniPlayerHeight = 64.dp
/** Shorter than the bar, which keeps its progress line above the picture. */
private val MiniVideoHeight = 62.dp
private val MiniVideoWidth = MiniVideoHeight * 16f / 9f
private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private val TIMERS = listOf(15, 30, 45, 60, 90)

private enum class Sheet { QUALITY, SPEED, TIMER }

/**
 * The player, drawn over the rest of the app. A single video surface travels between the mini
 * player and the full player, so playback never blinks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerOverlay(
    vm: AppViewModel,
    now: NowPlaying,
    actions: VideoActions,
    navBarHeight: Dp,
    fullscreen: Boolean,
    inPip: Boolean,
    onToggleFullscreen: () -> Unit,
    onPip: () -> Unit
) {
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val scope = rememberCoroutineScope()
    // 0 is the mini player, 1 the full one.
    val expansion = remember { Animatable(0f) }
    var dragging by remember { mutableStateOf(false) }
    val smooth = spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
    // How far the mini player has been pushed aside to close it, in pixels.
    val swipe = remember { mutableFloatStateOf(0f) }
    val tint by animateColorAsState(rememberTint(now.video.thumbnail), tween(500), label = "tint")

    LaunchedEffect(vm.playerExpanded, dragging) {
        if (!dragging) expansion.animateTo(if (vm.playerExpanded) 1f else 0f, smooth)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The spring overshoots a little; sizes must not.
        val p = if (fullscreen || inPip) 1f else expansion.value.coerceIn(0f, 1f)
        val density = LocalDensity.current
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val systemNav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val width = maxWidth
        val height = maxHeight
        val miniTop = height - systemNav - navBarHeight - MiniPlayerHeight
        val fullVideoHeight = width * 9f / 16f

        val videoX: Dp
        val videoY: Dp
        val videoW: Dp
        val videoH: Dp
        if (fullscreen || inPip) {
            videoX = 0.dp
            videoY = 0.dp
            videoW = width
            videoH = height
        } else {
            videoX = lerp(with(density) { swipe.floatValue.toDp() }, 0.dp, p)
            videoY = lerp(miniTop + (MiniPlayerHeight - MiniVideoHeight), statusBar, p)
            videoW = lerp(MiniVideoWidth, width, p)
            videoH = lerp(MiniVideoHeight, fullVideoHeight, p)
        }

        // Page behind the video.
        if (p > 0.01f && !fullscreen && !inPip) {
            Box(
                Modifier
                    .offset(y = (miniTop * (1f - p)))
                    .fillMaxSize()
                    .alpha((p * 1.6f).coerceAtMost(1f))
                    .background(tint)
                    // Swallows touches, so nothing underneath reacts.
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Box(Modifier.fillMaxWidth().height(statusBar).background(Color.Black))
                WatchDetails(
                    vm, now, actions,
                    Modifier.fillMaxSize().padding(top = statusBar + fullVideoHeight),
                    onSheet = { sheet = it }
                )
                // Keeps the list from running under the system buttons.
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(systemNav).background(tint.copy(alpha = 0.92f)))
            }
        }

        if (fullscreen || inPip) {
            Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } })
        }

        if (p < 0.99f) {
            MiniBar(vm, now, tint, swipe, Modifier.offset(y = miniTop).alpha(1f - p))
        }

        Box(
            Modifier
                .offset { with(density) { IntOffset(videoX.toPx().roundToInt(), videoY.toPx().roundToInt()) } }
                .size(videoW, videoH)
                .background(Color.Black)
                .pointerInput(fullscreen, inPip, vm.playerExpanded) {
                    if (fullscreen || inPip) return@pointerInput
                    var dragged = 0f
                    val travel = (miniTop - statusBar).toPx()
                    val start = if (vm.playerExpanded) 1f else 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragged = 0f
                            dragging = true
                        },
                        onDragEnd = {
                            if (abs(dragged) > travel * 0.18f) vm.playerExpanded = dragged < 0
                            dragging = false
                        },
                        onDragCancel = { dragging = false }
                    ) { change, amount ->
                        change.consume()
                        dragged += amount
                        scope.launch { expansion.snapTo((start - dragged / travel).coerceIn(0f, 1f)) }
                    }
                }
        ) {
            VideoSurface(vm)
            if (p > 0.99f && !inPip) {
                PlayerControls(vm, now, fullscreen, onToggleFullscreen, onPip, onSheet = { sheet = it })
            } else if (!inPip) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { vm.playerExpanded = true } })
            }
        }
    }

    PlayerSheet(vm, sheet) { sheet = null }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(vm: AppViewModel) {
    val state by vm.engine.state.collectAsState()
    val view = LocalView.current
    view.keepScreenOn = state.playing
    AndroidView(
        factory = { context ->
            (LayoutInflater.from(context).inflate(R.layout.video_surface, null) as PlayerView)
                .apply { player = vm.engine.player }
        },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun BoxScope.PlayerControls(
    vm: AppViewModel,
    now: NowPlaying,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onPip: () -> Unit,
    onSheet: (Sheet) -> Unit
) {
    val engine = vm.engine
    val state by engine.state.collectAsState()
    val upNext by engine.upNext.collectAsState()
    var visible by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    var seekHint by remember { mutableStateOf<Pair<Boolean, Int>?>(null) }
    val pinned = !state.playing || now.error != null

    LaunchedEffect(visible, interaction, pinned) {
        if (visible && !pinned) {
            delay(3500)
            visible = false
        }
    }
    LaunchedEffect(seekHint) {
        if (seekHint != null) {
            delay(700)
            seekHint = null
        }
    }

    if (now.stream == null) {
        // Loading or failed: the thumbnail stands in for the video.
        AsyncImage(now.video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.45f)
    }

    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures(
                onTap = { visible = !visible },
                onDoubleTap = { offset ->
                    val forward = offset.x > size.width / 2
                    if (forward) engine.player.seekForward() else engine.player.seekBack()
                    val total = seekHint?.takeIf { it.first == forward }?.second ?: 0
                    seekHint = forward to total + 10
                }
            )
        }
    )

    seekHint?.let { (forward, seconds) ->
        Text(
            if (forward) "+$seconds s" else "−$seconds s",
            Modifier
                .align(if (forward) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 32.dp)
                .clip(CircleShape)
                .background(Color(0xB3000000))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White
        )
    }

    if (now.error != null) {
        Column(Modifier.align(Alignment.Center).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(now.error, style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 3)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionButton("Reintentar", primary = true, onClick = engine::retry)
                if (upNext.isNotEmpty()) ActionButton("Siguiente", onClick = engine::next)
            }
        }
    } else if (now.loading || state.buffering) {
        Spinner(Modifier.align(Alignment.Center), 46.dp)
    }

    AnimatedVisibility(visible || (pinned && now.stream != null && now.error == null), enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color(0x73000000))) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ControlIcon(Icons.Rounded.KeyboardArrowDown, "Minimizar", 28.dp) {
                    if (fullscreen) onToggleFullscreen()
                    vm.playerExpanded = false
                }
                Text(
                    if (fullscreen) now.video.title else "",
                    Modifier.weight(1f).padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                ControlIcon(Icons.Rounded.HighQuality, "Calidad") { onSheet(Sheet.QUALITY) }
                ControlIcon(Icons.Rounded.SlowMotionVideo, "Velocidad") { onSheet(Sheet.SPEED) }
                ControlIcon(Icons.Rounded.PictureInPictureAlt, "Ventana flotante", onClick = onPip)
            }

            if (now.error == null && !now.loading) {
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(36.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ControlIcon(Icons.Rounded.SkipPrevious, "Anterior", 32.dp) {
                        interaction++
                        engine.previous()
                    }
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color(0x80000000))
                            .clickable {
                                interaction++
                                engine.togglePlay()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val icon = when {
                            state.ended -> Icons.Rounded.Replay
                            state.playing -> Icons.Rounded.Pause
                            else -> Icons.Rounded.PlayArrow
                        }
                        Icon(icon, "Reproducir o pausar", Modifier.size(42.dp), tint = Color.White)
                    }
                    ControlIcon(Icons.Rounded.SkipNext, "Siguiente", 32.dp) {
                        interaction++
                        engine.next()
                    }
                }
            }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp)) {
                SeekSection(vm, now, fullscreen, onToggleFullscreen) { interaction++ }
            }
        }
    }
}

@Composable
private fun ControlIcon(icon: ImageVector, label: String, size: Dp = 24.dp, onClick: () -> Unit) {
    Icon(
        icon,
        label,
        Modifier.clip(CircleShape).clickable(onClick = onClick).padding(8.dp).size(size),
        tint = Color.White
    )
}

/** Reads position, duration and buffered position a few times per second while on screen. */
@Composable
private fun rememberPosition(vm: AppViewModel): Triple<Long, Long, Long> {
    var value by remember { mutableStateOf(Triple(0L, 0L, 0L)) }
    LaunchedEffect(Unit) {
        while (true) {
            val player = vm.engine.player
            value = Triple(
                player.currentPosition.coerceAtLeast(0),
                player.duration.coerceAtLeast(0),
                player.bufferedPosition.coerceAtLeast(0)
            )
            delay(250)
        }
    }
    return value
}

@Composable
private fun SeekSection(
    vm: AppViewModel,
    now: NowPlaying,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onInteraction: () -> Unit
) {
    val (position, duration, buffered) = rememberPosition(vm)
    var scrub by remember { mutableStateOf<Float?>(null) }
    val fraction = scrub ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (now.video.live) "EN DIRECTO"
            else formatTime(scrub?.let { (it * duration).toLong() } ?: position) + " / " + formatTime(duration),
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = if (now.video.live) Signal else Color.White
        )
        ControlIcon(
            if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
            "Pantalla completa",
            onClick = onToggleFullscreen
        )
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(duration) {
                detectTapGestures { offset ->
                    if (duration > 0) vm.engine.player.seekTo((offset.x / size.width * duration).toLong())
                    onInteraction()
                }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { scrub = (it.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        scrub?.let { if (duration > 0) vm.engine.player.seekTo((it * duration).toLong()) }
                        scrub = null
                    },
                    onDragCancel = { scrub = null }
                ) { change, _ ->
                    change.consume()
                    scrub = (change.position.x / size.width).coerceIn(0f, 1f)
                    onInteraction()
                }
            }
    ) {
        val y = size.height / 2
        val stroke = 3.dp.toPx()
        fun line(to: Float, color: Color) =
            drawLine(color, Offset(0f, y), Offset(size.width * to, y), stroke, StrokeCap.Round)
        line(1f, Color(0x40FFFFFF))
        if (duration > 0) line((buffered.toFloat() / duration).coerceIn(0f, 1f), Color(0x73FFFFFF))
        line(fraction, Signal)
        drawCircle(Signal, if (scrub != null) 9.dp.toPx() else 6.dp.toPx(), Offset(size.width * fraction, y))
    }
}

@Composable
private fun MiniBar(vm: AppViewModel, now: NowPlaying, color: Color, swipe: MutableFloatState, modifier: Modifier) {
    val state by vm.engine.state.collectAsState()
    Box(
        modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .offset { IntOffset(swipe.floatValue.roundToInt(), 0) }
            .background(color)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (abs(swipe.floatValue) > size.width / 3) vm.engine.close()
                        swipe.floatValue = 0f
                    },
                    onDragCancel = { swipe.floatValue = 0f }
                ) { change, amount ->
                    change.consume()
                    swipe.floatValue += amount
                }
            }
            .clickable { vm.playerExpanded = true }
    ) {
        Row(
            Modifier.fillMaxSize().padding(start = MiniVideoWidth + 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    now.video.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    now.error ?: now.video.channel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (now.error == null) Muted else Signal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val icon = if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
            ControlIcon(icon, "Reproducir o pausar", 28.dp, vm.engine::togglePlay)
            ControlIcon(Icons.Rounded.Close, "Cerrar", onClick = vm.engine::close)
        }
        MiniProgress(vm)
    }
}

@Composable
private fun MiniProgress(vm: AppViewModel) {
    val (position, duration) = rememberPosition(vm)
    val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().height(MiniPlayerHeight - MiniVideoHeight).background(Line)) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Signal))
    }
}

@Composable
private fun WatchDetails(
    vm: AppViewModel,
    now: NowPlaying,
    actions: VideoActions,
    modifier: Modifier,
    onSheet: (Sheet) -> Unit
) {
    val engine = vm.engine
    val upNext by engine.upNext.collectAsState()
    val preloaded by engine.preloadedId.collectAsState()
    val sleepAt by engine.sleepAtMs.collectAsState()
    val subscriptions by vm.library.subscriptions.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val accountSubscriptions by vm.accounts.subscribed.collectAsState()
    val likedVideos by vm.accounts.liked.collectAsState()
    val progress = progressById(vm)
    var showDescription by remember(now.video.id) { mutableStateOf(false) }
    val video = now.video
    val stream = now.stream
    val description = remember(stream?.description) { plainText(stream?.description.orEmpty()) }

    // Starts at the top again for every video.
    key(video.id) {
        LazyColumn(modifier, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
                    Text(video.title, style = MaterialTheme.typography.titleLarge)
                    val facts = listOf(
                        video.facts(),
                        stream?.likes?.takeIf { it >= 0 }?.let { formatCount(it) + " me gusta" }.orEmpty()
                    ).filter { it.isNotBlank() }.joinToString("  ·  ")
                    Text(facts, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = video.channelUrl.isNotEmpty()) {
                            actions.openChannel(video.channelUrl, video.channel)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(video.channelAvatar, video.channel, 40.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(video.channel, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val followers = stream?.subscribers ?: -1
                        if (followers >= 0) {
                            Text("${formatCount(followers)} suscriptores", style = MaterialTheme.typography.labelMedium, color = Muted)
                        }
                    }
                    if (video.channelUrl.isNotEmpty()) {
                        val accountChannel = YouTubeAccount.channelId(video.channelUrl)?.takeIf { account != null }
                        val subscribed = if (accountChannel != null) accountSubscriptions[accountChannel] == true
                        else subscriptions.any { it.url == video.channelUrl }
                        SubscribeButton(subscribed) {
                            if (accountChannel != null) {
                                vm.accounts.setSubscribed(accountChannel, !subscribed)
                            } else {
                                vm.library.toggleSubscription(
                                    Channel(video.channelUrl, video.channel, video.channelAvatar, stream?.subscribers ?: -1)
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                    if (account != null) {
                        val liked = likedVideos[video.id] == true
                        WatchAction(
                            "Me gusta",
                            if (liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                            active = liked,
                            Modifier.weight(1f)
                        ) { vm.accounts.setLiked(video.id, !liked) }
                    }
                    val isSaved = actions.isSaved(video)
                    WatchAction(
                        if (isSaved) "Guardado" else "Guardar",
                        if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        active = isSaved,
                        Modifier.weight(1f)
                    ) { actions.toggleSaved(video) }
                    WatchAction("2º plano", Icons.Rounded.Headphones, vm.settings.backgroundPlayback, Modifier.weight(1f)) {
                        vm.settings.backgroundPlayback = !vm.settings.backgroundPlayback
                    }
                    val minutes = sleepAt?.let { ((it - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1) }
                    WatchAction(
                        minutes?.let { "$it min" } ?: "Apagado",
                        Icons.Rounded.Bedtime,
                        active = sleepAt != null,
                        Modifier.weight(1f)
                    ) { onSheet(Sheet.TIMER) }
                    WatchAction("Compartir", Icons.Rounded.Share, active = false, Modifier.weight(1f)) {
                        actions.share(video)
                    }
                }
            }
            if (description.isNotBlank()) {
                item {
                    Text(
                        description,
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Fill)
                            .clickable(remember { MutableInteractionSource() }, null) { showDescription = !showDescription }
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (showDescription) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            item {
                HorizontalDivider(Modifier.padding(top = 8.dp), color = Line)
                SectionHeader("A continuación") {
                    Text("Automático", style = MaterialTheme.typography.labelMedium, color = Muted)
                    Switch(vm.settings.autoplay, engine::setAutoplay, Modifier.padding(start = 10.dp).height(28.dp))
                }
            }
            if (now.loading) items(3) { RowSkeleton() }
            items(upNext, key = { it.id }) { next ->
                VideoRow(next, actions, progress[next.id] ?: 0f, if (next.id == preloaded) "Siguiente · ya cargado" else null)
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

/** A round toggle with its name underneath. */
@Composable
private fun WatchAction(label: String, icon: ImageVector, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (active) Ink else Fill),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(22.dp), tint = if (active) Bg else Ink)
        }
        Text(
            label,
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (active) Ink else Muted,
            maxLines = 1
        )
    }
}

private fun plainText(html: String): String =
    android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSheet(vm: AppViewModel, sheet: Sheet?, onDismiss: () -> Unit) {
    if (sheet == null) return
    val engine = vm.engine
    val qualities by engine.qualities.collectAsState()
    val quality by engine.quality.collectAsState()
    val state by engine.state.collectAsState()
    val now by engine.now.collectAsState()
    val sleepAt by engine.sleepAtMs.collectAsState()

    // Fully open from the start; half open hides the last options.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = Panel) {
        fun choose(action: () -> Unit) {
            action()
            onDismiss()
        }
        LazyColumn(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            when (sheet) {
                Sheet.QUALITY -> {
                    item { SectionHeader("Calidad" + if (state.videoHeight > 0) " · ahora ${state.videoHeight}p" else "") }
                    if (now?.lowered == true) {
                        item {
                            Text(
                                "Las calidades altas fallaron en este vídeo.",
                                Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted
                            )
                        }
                    }
                    item { Option("Automática", quality == null) { choose { engine.selectQuality(null) } } }
                    items(qualities) { option ->
                        Option(option.label, quality == option) { choose { engine.selectQuality(option) } }
                    }
                }
                Sheet.SPEED -> {
                    item { SectionHeader("Velocidad") }
                    items(SPEEDS) { speed ->
                        Option(if (speed == 1f) "Normal" else "${speed}x", vm.settings.speed == speed) {
                            choose { engine.setSpeed(speed) }
                        }
                    }
                }
                Sheet.TIMER -> {
                    item { SectionHeader("Pausar dentro de") }
                    items(TIMERS) { minutes ->
                        Option("$minutes minutos", false) { choose { engine.setSleepTimer(minutes) } }
                    }
                    if (sleepAt != null) {
                        item { Option("Quitar temporizador", false) { choose { engine.setSleepTimer(null) } } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Option(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (selected) Ink else Muted)
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = Signal)
    }
}
