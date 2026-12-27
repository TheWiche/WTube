package com.wtube.app.ui.tv

import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.wtube.app.R
import com.wtube.app.data.Channel
import com.wtube.app.player.NowPlaying
import com.wtube.app.ui.AppViewModel
import com.wtube.app.ui.Bg
import com.wtube.app.ui.Ink
import com.wtube.app.ui.Muted
import com.wtube.app.ui.Panel
import com.wtube.app.ui.SPEEDS
import com.wtube.app.ui.Signal
import com.wtube.app.ui.Spinner
import com.wtube.app.ui.TIMERS
import com.wtube.app.ui.VideoActions
import com.wtube.app.ui.facts
import com.wtube.app.ui.formatCount
import com.wtube.app.ui.formatTime
import com.wtube.app.ui.rememberPosition
import com.wtube.app.ui.subscriptionTo
import kotlinx.coroutines.delay

private enum class Choices { QUALITY, SPEED, TIMER }

/** Where the remote lands when the controls appear. */
private enum class Landing { PLAY, BAR }

private const val HIDE_AFTER_MS = 5_000L
private const val BANNER_MS = 4_000L

/**
 * The full screen player. With nothing on the picture, OK pauses, left and right seek and up or
 * down bring the controls; Back hides them, and then leaves.
 */
@Composable
fun TvPlayer(vm: AppViewModel, now: NowPlaying, actions: VideoActions, onLeave: () -> Unit) {
    val engine = vm.engine
    val state by engine.state.collectAsState()
    var controls by remember { mutableStateOf(false) }
    var landing by remember { mutableStateOf(Landing.PLAY) }
    var choices by remember { mutableStateOf<Choices?>(null) }
    var cardMenu by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    var banner by remember { mutableStateOf(true) }
    // The press of OK in course began on the bare picture.
    var onPicture by remember { mutableStateOf(false) }
    val catcher = remember { FocusRequester() }

    fun show(on: Landing) {
        landing = on
        controls = true
        interaction++
    }

    /** Holding the button repeats very fast: one repeat in four counts, and later each jumps more. */
    fun seek(direction: Int, repeat: Int) {
        interaction++
        if (now.stream == null || repeat % 4 != 0) return
        val player = engine.player
        val step = if (repeat >= 24) 30_000L else 10_000L
        val target = (player.currentPosition + direction * step).coerceAtLeast(0)
        player.seekTo(if (player.duration > 1_000) minOf(target, player.duration - 1_000) else target)
    }

    BackHandler { if (controls && now.error == null) controls = false else onLeave() }

    // However the player is left, it stops: there is nowhere else on a television to see it.
    DisposableEffect(Unit) { onDispose { if (!vm.playerExpanded) engine.player.pause() } }

    // The controls stay while a panel or a video's menu is open over them.
    LaunchedEffect(controls, interaction, state.playing, choices, cardMenu) {
        if (controls && state.playing && choices == null && !cardMenu) {
            delay(HIDE_AFTER_MS)
            controls = false
        }
    }
    LaunchedEffect(controls, now.error) {
        if (!controls && now.error == null) runCatching { catcher.requestFocus() }
    }
    // At the end of the last video there is nothing to watch but what to do next.
    LaunchedEffect(state.ended) { if (state.ended) show(Landing.PLAY) }
    LaunchedEffect(now.video.id, now.stream != null) {
        banner = true
        if (now.stream != null) {
            delay(BANNER_MS)
            banner = false
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                val down = event.type == KeyEventType.KeyDown
                val repeat = event.nativeKeyEvent.repeatCount
                if (down) interaction++
                // Keys of their own on many remotes. They work wherever the focus is.
                val media: (() -> Unit)? = when (event.key) {
                    Key.MediaPlayPause -> { { engine.togglePlay(); show(Landing.PLAY) } }
                    Key.MediaPlay -> { { engine.player.play() } }
                    Key.MediaPause -> { { engine.player.pause(); show(Landing.PLAY) } }
                    Key.MediaNext -> { { engine.next() } }
                    Key.MediaPrevious -> { { engine.previous() } }
                    Key.MediaFastForward -> { { seek(1, repeat); show(Landing.BAR) } }
                    Key.MediaRewind -> { { seek(-1, repeat); show(Landing.BAR) } }
                    Key.MediaStop -> { { onLeave() } }
                    else -> null
                }
                if (media != null) {
                    if (down) media()
                    true
                } else if (!event.isConfirm()) {
                    false
                } else if (down && repeat == 0) {
                    onPicture = !controls
                    false
                } else {
                    // It brought the controls up, and ends there: otherwise holding it or letting
                    // go would also press the button the remote has just landed on.
                    onPicture
                }
            }
    ) {
        TvVideoSurface(vm)

        if (now.stream == null) {
            // Loading or failed: the thumbnail stands in for the video.
            AsyncImage(now.video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.45f)
        }

        // What has the remote while nothing is on the picture.
        Box(
            Modifier
                .fillMaxSize()
                .focusRequester(catcher)
                .focusProperties { canFocus = !controls && now.error == null }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when {
                        event.isConfirm() -> {
                            engine.togglePlay()
                            show(Landing.PLAY)
                        }
                        event.key == Key.DirectionLeft -> {
                            seek(-1, event.nativeKeyEvent.repeatCount)
                            show(Landing.BAR)
                        }
                        event.key == Key.DirectionRight -> {
                            seek(1, event.nativeKeyEvent.repeatCount)
                            show(Landing.BAR)
                        }
                        event.key == Key.DirectionUp || event.key == Key.DirectionDown || event.key == Key.Menu ->
                            show(Landing.PLAY)
                        else -> return@onKeyEvent false
                    }
                    true
                }
                .focusable()
        )

        if (now.error != null) {
            Failure(vm, now.error, onLeave)
        } else {
            if (now.loading || state.buffering) Spinner(Modifier.align(Alignment.Center), 52.dp)
            if (controls) {
                Controls(
                    vm, now, actions, landing,
                    seek = ::seek,
                    onChoices = { choices = it },
                    onMenu = { cardMenu = it },
                    onPicked = { controls = false }
                )
            } else if (banner) {
                Banner(now)
            }
        }
    }

    choices?.let { Choose(vm, it) { choices = null } }
}

@OptIn(UnstableApi::class)
@Composable
private fun TvVideoSurface(vm: AppViewModel) {
    val state by vm.engine.state.collectAsState()
    val view = LocalView.current
    view.keepScreenOn = state.playing
    DisposableEffect(Unit) { onDispose { view.keepScreenOn = false } }
    AndroidView(
        factory = { context ->
            (LayoutInflater.from(context).inflate(R.layout.video_surface_tv, null) as PlayerView)
                .apply { player = vm.engine.player }
        },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize()
    )
}

/** The title, for a moment as a video starts. */
@Composable
private fun BoxScope.Banner(now: NowPlaying) {
    Column(
        Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
            .padding(start = TvEdgeX, end = TvEdgeX, top = TvEdgeY, bottom = 40.dp)
    ) {
        Text(now.video.title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(now.video.channel, style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}

@Composable
private fun BoxScope.Failure(vm: AppViewModel, error: String, onLeave: () -> Unit) {
    val upNext by vm.engine.upNext.collectAsState()
    val retry = remember { FocusRequester() }
    LaunchedEffect(error) { runCatching { retry.requestFocus() } }
    Column(
        Modifier.align(Alignment.Center).padding(horizontal = TvEdgeX),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(error, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 3)
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton("Reintentar", Modifier.focusRequester(retry), onClick = vm.engine::retry)
            if (upNext.isNotEmpty()) TvButton("Siguiente", onClick = vm.engine::next)
            TvButton("Volver", onClick = onLeave)
        }
    }
}

@Composable
private fun BoxScope.Controls(
    vm: AppViewModel,
    now: NowPlaying,
    actions: VideoActions,
    landing: Landing,
    seek: (direction: Int, repeat: Int) -> Unit,
    onChoices: (Choices) -> Unit,
    onMenu: (open: Boolean) -> Unit,
    onPicked: () -> Unit
) {
    val engine = vm.engine
    val state by engine.state.collectAsState()
    val upNext by engine.upNext.collectAsState()
    val preloaded by engine.preloadedId.collectAsState()
    val sleepAt by engine.sleepAtMs.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val liked by vm.accounts.liked.collectAsState()
    val play = remember { FocusRequester() }
    val bar = remember { FocusRequester() }
    val video = now.video
    LaunchedEffect(landing) { runCatching { (if (landing == Landing.PLAY) play else bar).requestFocus() } }

    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.3f to Color(0xD9000000), 1f to Color(0xF2000000)))
            .padding(start = TvEdgeX - 6.dp, end = TvEdgeX - 6.dp, top = 56.dp, bottom = TvEdgeY - 8.dp)
    ) {
        Column(Modifier.padding(horizontal = 6.dp)) {
            Text(video.title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val likes = now.stream?.likes?.takeIf { it >= 0 }?.let { formatCount(it) + " me gusta" }.orEmpty()
            Text(
                listOf(video.channel, video.facts(), likes).filter { it.isNotBlank() }.joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            SeekBar(vm, now, bar, seek)
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            RoundButton(Icons.Rounded.SkipPrevious, "Anterior", onClick = engine::previous)
            val icon = when {
                state.ended -> Icons.Rounded.Replay
                state.playing -> Icons.Rounded.Pause
                else -> Icons.Rounded.PlayArrow
            }
            RoundButton(
                icon,
                if (state.playing) "Pausar" else "Reproducir",
                Modifier.focusRequester(play),
                onClick = engine::togglePlay
            )
            RoundButton(Icons.Rounded.SkipNext, "Siguiente", onClick = engine::next)
            Spacer(Modifier.weight(1f))
            if (account != null) {
                val likes = liked[video.id] == true
                RoundButton(
                    if (likes) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                    "Me gusta",
                    active = likes
                ) { vm.accounts.setLiked(video.id, !likes) }
            }
            val saved = actions.isSaved(video)
            RoundButton(
                if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                if (saved) "Guardado" else "Guardar",
                active = saved
            ) { actions.toggleSaved(video) }
            if (video.channelUrl.isNotEmpty()) {
                val subscription = subscriptionTo(
                    vm,
                    Channel(video.channelUrl, video.channel, video.channelAvatar, now.stream?.subscribers ?: -1)
                )
                RoundButton(
                    if (subscription.subscribed) Icons.Rounded.HowToReg else Icons.Rounded.PersonAdd,
                    if (subscription.subscribed) "Suscrito" else "Suscribirme",
                    active = subscription.subscribed,
                    onClick = subscription.toggle
                )
                RoundButton(Icons.Rounded.Person, "Canal") { actions.openChannel(video.channelUrl, video.channel) }
            }
            RoundButton(Icons.Rounded.HighQuality, "Calidad") { onChoices(Choices.QUALITY) }
            RoundButton(Icons.Rounded.SlowMotionVideo, "Velocidad") { onChoices(Choices.SPEED) }
            val minutes = sleepAt?.let { ((it - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1) }
            RoundButton(
                Icons.Rounded.Bedtime,
                minutes?.let { "$it min" } ?: "Apagado",
                active = sleepAt != null
            ) { onChoices(Choices.TIMER) }
            RoundButton(
                Icons.AutoMirrored.Rounded.PlaylistPlay,
                if (vm.settings.autoplay) "Automático: sí" else "Automático: no",
                active = vm.settings.autoplay
            ) { engine.setAutoplay(!vm.settings.autoplay) }
            RoundButton(
                Icons.Rounded.Headphones,
                if (vm.settings.backgroundPlayback) "Al salir: suena" else "Al salir: pausa",
                active = vm.settings.backgroundPlayback
            ) { vm.settings.backgroundPlayback = !vm.settings.backgroundPlayback }
        }

        if (upNext.isNotEmpty()) {
            Text("A continuación", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.titleSmall, color = Color.White)
            TvShelf(upNext, { it.id }) { _, next ->
                TvVideoCard(
                    next,
                    actions.copy(open = { actions.open(it); onPicked() }),
                    Modifier.width(152.dp),
                    tag = if (next.id == preloaded) "Siguiente · ya cargado" else null,
                    compact = true,
                    onMenu = onMenu
                )
            }
        }
    }
}

/** The progress line: with the remote on it, left and right seek. */
@Composable
private fun SeekBar(
    vm: AppViewModel,
    now: NowPlaying,
    requester: FocusRequester,
    seek: (direction: Int, repeat: Int) -> Unit
) {
    val (position, duration, buffered) = rememberPosition(vm)
    var focused by remember { mutableStateOf(false) }
    val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (now.video.live) "EN DIRECTO" else formatTime(position),
            style = MaterialTheme.typography.labelLarge,
            color = if (now.video.live) Signal else Color.White
        )
        Canvas(
            Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
                .height(22.dp)
                .focusRequester(requester)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when {
                        event.key == Key.DirectionLeft -> seek(-1, event.nativeKeyEvent.repeatCount)
                        event.key == Key.DirectionRight -> seek(1, event.nativeKeyEvent.repeatCount)
                        // Once for each press, however long it is held.
                        event.isConfirm() -> if (event.nativeKeyEvent.repeatCount == 0) vm.engine.togglePlay()
                        else -> return@onKeyEvent false
                    }
                    true
                }
                .focusable()
        ) {
            val y = size.height / 2
            val stroke = (if (focused) 6.dp else 4.dp).toPx()
            fun line(to: Float, color: Color) =
                drawLine(color, Offset(0f, y), Offset(size.width * to, y), stroke, StrokeCap.Round)
            line(1f, Color(0x40FFFFFF))
            if (duration > 0) line((buffered.toFloat() / duration).coerceIn(0f, 1f), Color(0x73FFFFFF))
            line(fraction, Signal)
            val knob = Offset(size.width * fraction, y)
            if (focused) drawCircle(Color.White, 11.dp.toPx(), knob)
            drawCircle(Signal, (if (focused) 8.dp else 6.dp).toPx(), knob)
        }
        Text(formatTime(duration), style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

/** A round control; its name shows under it while the remote is on it. */
@Composable
private fun RoundButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier
                .onFocusChanged { focused = it.isFocused }
                .size(44.dp)
                .clip(CircleShape)
                .background(if (focused) Ink else if (active) Color(0x4DFFFFFF) else Color(0x1FFFFFFF))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, label, Modifier.size(24.dp), tint = if (focused) Bg else Ink)
        }
        Text(
            if (focused) label else "",
            Modifier.padding(top = 2.dp, bottom = 4.dp).wrapContentWidth(unbounded = true),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Quality, speed or sleep timer, on a panel at the side. */
@Composable
private fun Choose(vm: AppViewModel, choices: Choices, onDismiss: () -> Unit) {
    val engine = vm.engine
    val qualities by engine.qualities.collectAsState()
    val quality by engine.quality.collectAsState()
    val state by engine.state.collectAsState()
    val now by engine.now.collectAsState()
    val sleepAt by engine.sleepAtMs.collectAsState()
    val first = remember { FocusRequester() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), Alignment.CenterEnd) {
            Column(
                Modifier
                    .width(340.dp)
                    .fillMaxHeight()
                    .background(Panel)
                    .ignoreHeldKey()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 20.dp, top = TvEdgeY, bottom = TvEdgeY)
            ) {
                fun choose(action: () -> Unit) {
                    action()
                    onDismiss()
                }

                @Composable
                fun option(label: String, selected: Boolean, start: Boolean, action: () -> Unit) {
                    TvLine(label, if (start) Modifier.focusRequester(first) else Modifier, checked = selected) {
                        choose(action)
                    }
                }
                val title = Modifier.padding(start = 14.dp)
                when (choices) {
                    Choices.QUALITY -> {
                        TvHeader("Calidad" + if (state.videoHeight > 0) " · ahora ${state.videoHeight}p" else "", title)
                        if (now?.lowered == true) {
                            Text(
                                "Las calidades altas fallaron en este vídeo.",
                                title.padding(bottom = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted
                            )
                        }
                        option("Automática", quality == null, quality == null) { engine.selectQuality(null) }
                        qualities.forEach { each ->
                            option(each.label, quality == each, quality == each) { engine.selectQuality(each) }
                        }
                    }
                    Choices.SPEED -> {
                        TvHeader("Velocidad", title)
                        SPEEDS.forEach { speed ->
                            val selected = vm.settings.speed == speed
                            option(if (speed == 1f) "Normal" else "${speed}x", selected, selected) { engine.setSpeed(speed) }
                        }
                    }
                    Choices.TIMER -> {
                        TvHeader("Pausar dentro de", title)
                        TIMERS.forEachIndexed { index, minutes ->
                            option("$minutes minutos", false, index == 0) { engine.setSleepTimer(minutes) }
                        }
                        if (sleepAt != null) option("Quitar temporizador", false, false) { engine.setSleepTimer(null) }
                    }
                }
            }
        }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}
