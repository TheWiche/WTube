package com.wtube.app.ui

import android.view.LayoutInflater
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.wtube.app.R
import com.wtube.app.data.Channel
import com.wtube.app.player.NowPlaying
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val MiniPlayerHeight = 68.dp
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

    LaunchedEffect(vm.playerExpanded, dragging) {
        if (!dragging) expansion.animateTo(if (vm.playerExpanded) 1f else 0f, smooth)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The spring overshoots a little; sizes and corners must not.
        val p = if (fullscreen || inPip) 1f else expansion.value.coerceIn(0f, 1f)
        val density = LocalDensity.current
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val systemNav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val width = maxWidth
        val height = maxHeight
        val miniTop = height - systemNav - navBarHeight - MiniPlayerHeight - 4.dp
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
            videoX = lerp(16.dp, 0.dp, p)
            videoY = lerp(miniTop + 6.dp, statusBar, p)
            videoW = lerp(100.dp, width, p)
            videoH = lerp(56.dp, fullVideoHeight, p)
        }

        // Page behind the video.
        if (p > 0.01f && !fullscreen && !inPip) {
            Box(
                Modifier
                    .offset(y = (miniTop * (1f - p)))
                    .fillMaxSize()
                    .alpha((p * 1.6f).coerceAtMost(1f))
                    .nebula()
                    // Swallows touches, so nothing underneath reacts.
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                WatchDetails(
                    vm, now, actions,
                    Modifier.fillMaxSize().padding(top = statusBar + fullVideoHeight),
                    onSheet = { sheet = it }
                )
            }
        }

        if (fullscreen || inPip) {
            Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } })
        }

        if (p < 0.99f) {
            MiniBar(vm, now, Modifier.offset(y = miniTop).alpha(1f - p))
        }

        Box(
            Modifier
                .offset { with(density) { IntOffset(videoX.toPx().roundToInt(), videoY.toPx().roundToInt()) } }
                .size(videoW, videoH)
                .clip(RoundedCornerShape(lerp(12f, 0f, p).dp))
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
            if (forward) "$seconds s  ››" else "‹‹  $seconds s",
            Modifier
                .align(if (forward) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 32.dp)
                .glass(CircleShape, Color(0x99060713))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }

    if (now.error != null) {
        Column(Modifier.align(Alignment.Center).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(now.error, color = Color.White, maxLines = 3)
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeonChip("Reintentar", selected = true, onClick = engine::retry)
                if (upNext.isNotEmpty()) NeonChip("Siguiente", selected = false, onClick = engine::next)
            }
        }
    } else if (now.loading || state.buffering) {
        OrbitLoader(Modifier.align(Alignment.Center), 52.dp)
    }

    AnimatedVisibility(visible || (pinned && now.stream != null && now.error == null), enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color(0x66050610))) {
            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ControlIcon(Icons.Rounded.KeyboardArrowDown, "Minimizar") {
                    if (fullscreen) onToggleFullscreen()
                    vm.playerExpanded = false
                }
                Text(
                    if (fullscreen) now.video.title else "",
                    Modifier.weight(1f).padding(horizontal = 8.dp),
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
                    horizontalArrangement = Arrangement.spacedBy(34.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ControlIcon(Icons.Rounded.SkipPrevious, "Anterior", 34.dp) {
                        interaction++
                        engine.previous()
                    }
                    Box(
                        Modifier
                            .size(62.dp)
                            .shadow(24.dp, CircleShape, ambientColor = Cyan, spotColor = Violet)
                            .clip(CircleShape)
                            .background(Accent)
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
                        Icon(icon, "Reproducir o pausar", Modifier.size(36.dp), tint = Space)
                    }
                    ControlIcon(Icons.Rounded.SkipNext, "Siguiente", 34.dp) {
                        interaction++
                        engine.next()
                    }
                }
            }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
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

/** Reads the position a few times per second while it is on screen. */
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
            if (now.video.live) "● EN VIVO"
            else formatTime(scrub?.let { (it * duration).toLong() } ?: position) + "  /  " + formatTime(duration),
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = if (now.video.live) Magenta else Color.White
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
        val stroke = 4.dp.toPx()
        fun line(to: Float, brush: androidx.compose.ui.graphics.Brush) =
            drawLine(brush, Offset(0f, y), Offset(size.width * to, y), stroke, StrokeCap.Round)
        line(1f, androidx.compose.ui.graphics.SolidColor(Color(0x40FFFFFF)))
        if (duration > 0) {
            line((buffered.toFloat() / duration).coerceIn(0f, 1f), androidx.compose.ui.graphics.SolidColor(Color(0x66FFFFFF)))
        }
        line(fraction, Accent)
        val thumb = Offset(size.width * fraction, y)
        drawCircle(Color(0x5522D3EE), if (scrub != null) 14.dp.toPx() else 10.dp.toPx(), thumb)
        drawCircle(Color.White, 6.dp.toPx(), thumb)
    }
}

@Composable
private fun MiniBar(vm: AppViewModel, now: NowPlaying, modifier: Modifier) {
    val state by vm.engine.state.collectAsState()
    var swiped by remember { mutableStateOf(0f) }
    Row(
        modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .offset { IntOffset(swiped.roundToInt(), 0) }
            .padding(horizontal = 10.dp)
            .glass(RoundedCornerShape(20.dp), Panel)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (abs(swiped) > size.width / 3) vm.engine.close()
                        swiped = 0f
                    },
                    onDragCancel = { swiped = 0f }
                ) { change, amount ->
                    change.consume()
                    swiped += amount
                }
            }
            .clickable { vm.playerExpanded = true }
            .padding(start = 114.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(now.video.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                now.error ?: now.video.channel,
                style = MaterialTheme.typography.labelSmall,
                color = if (now.error == null) Muted else Magenta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        val icon = if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
        ControlIcon(icon, "Reproducir o pausar", onClick = vm.engine::togglePlay)
        ControlIcon(Icons.Rounded.Close, "Cerrar", onClick = vm.engine::close)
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
    val saved by vm.library.saved.collectAsState()
    val subscriptions by vm.library.subscriptions.collectAsState()
    val progress = progressById(vm)
    var showDescription by remember(now.video.id) { mutableStateOf(false) }
    val video = now.video
    val stream = now.stream

    // Starts at the top again for every video.
    key(video.id) {
        LazyColumn(modifier, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.clickable(remember { MutableInteractionSource() }, null) { showDescription = !showDescription }.padding(16.dp)) {
                    Text(video.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val facts = listOf(
                        if (video.views >= 0) formatCount(video.views) + " vistas" else "",
                        video.uploaded,
                        stream?.likes?.takeIf { it >= 0 }?.let { formatCount(it) + " me gusta" }.orEmpty()
                    ).filter { it.isNotBlank() }.joinToString("  ·  ")
                    Text(facts, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
                    if (stream != null && stream.description.isNotBlank()) {
                        Text(
                            if (showDescription) plainText(stream.description) else "Ver descripción",
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (showDescription) Ink else Cyan
                        )
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(video.channelAvatar, video.channel, 46.dp) {
                        if (video.channelUrl.isNotEmpty()) actions.openChannel(video.channelUrl, video.channel)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(video.channel, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val followers = stream?.subscribers ?: -1
                        if (followers >= 0) {
                            Text("${formatCount(followers)} suscriptores", style = MaterialTheme.typography.labelSmall, color = Muted)
                        }
                    }
                    if (video.channelUrl.isNotEmpty()) {
                        val subscribed = subscriptions.any { it.url == video.channelUrl }
                        SubscribeButton(subscribed) {
                            vm.library.toggleSubscription(
                                Channel(video.channelUrl, video.channel, video.channelAvatar, stream?.subscribers ?: -1)
                            )
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isSaved = saved.any { it.id == video.id }
                    NeonChip(
                        if (isSaved) "Guardado" else "Guardar",
                        selected = false,
                        icon = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder
                    ) { vm.library.toggleSaved(video) }
                    NeonChip("2º plano", vm.settings.backgroundPlayback, Icons.Rounded.Headphones) {
                        vm.settings.backgroundPlayback = !vm.settings.backgroundPlayback
                    }
                    val minutes = sleepAt?.let { ((it - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1) }
                    NeonChip(minutes?.let { "$it min" } ?: "Temporizador", sleepAt != null, Icons.Rounded.Bedtime) {
                        onSheet(Sheet.TIMER)
                    }
                    NeonChip("Compartir", selected = false, icon = Icons.Rounded.Share) { actions.share(video) }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("A continuación", Modifier.weight(1f))
                    Text("Automático", style = MaterialTheme.typography.labelMedium, color = Muted)
                    Spacer(Modifier.width(8.dp))
                    Switch(vm.settings.autoplay, engine::setAutoplay, Modifier.padding(end = 16.dp))
                }
            }
            if (now.loading) items(3) { VideoSkeleton() }
            items(upNext, key = { it.id }) { next ->
                VideoRow(next, actions, progress[next.id] ?: 0f, if (next.id == preloaded) "SIGUIENTE · LISTO" else null)
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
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
    val sleepAt by engine.sleepAtMs.collectAsState()

    // Fully open from the start; half open hides the last options.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = Panel) {
        fun choose(action: () -> Unit) {
            action()
            onDismiss()
        }
        LazyColumn(Modifier.navigationBarsPadding()) {
            when (sheet) {
                Sheet.QUALITY -> {
                    item { SectionTitle("Calidad" + if (state.videoHeight > 0) " · ahora ${state.videoHeight}p" else "") }
                    item { Option("Automática", quality == null) { choose { engine.selectQuality(null) } } }
                    items(qualities) { option ->
                        Option(option.label, quality == option) { choose { engine.selectQuality(option) } }
                    }
                }
                Sheet.SPEED -> {
                    item { SectionTitle("Velocidad") }
                    items(SPEEDS) { speed ->
                        Option(if (speed == 1f) "Normal" else "${speed}x", vm.settings.speed == speed) {
                            choose { engine.setSpeed(speed) }
                        }
                    }
                }
                Sheet.TIMER -> {
                    item { SectionTitle("Pausar dentro de") }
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
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 30.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), color = if (selected) Cyan else Ink)
        if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(Accent))
    }
}
