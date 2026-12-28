package com.wtube.app.ui.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.wtube.app.data.Video
import com.wtube.app.ui.Bg
import com.wtube.app.ui.CardCorner
import com.wtube.app.ui.Fill
import com.wtube.app.ui.Ink
import com.wtube.app.ui.Muted
import com.wtube.app.ui.Panel
import com.wtube.app.ui.Signal
import com.wtube.app.ui.Thumbnail
import com.wtube.app.ui.VideoActions
import com.wtube.app.ui.byline
import com.wtube.app.ui.facts
import kotlinx.coroutines.delay

/** Room left at the edges: many televisions cut off the outermost part of the picture. */
val TvEdgeX = 40.dp
val TvEdgeY = 24.dp

/**
 * Keeps the focused item a quarter of the way into a list, as television apps do, so what comes
 * next is always in sight.
 */
@OptIn(ExperimentalFoundationApi::class)
val TvScroll = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val target = containerSize * 0.25f
        // Something too tall to start there is shown whole if it can be.
        return offset - if (size <= containerSize && containerSize - target < size) containerSize - size else target
    }
}

/**
 * Where the remote was on each screen, to put it back there when the screen returns, and where it
 * lands on a screen seen for the first time.
 */
@Stable
class FocusMemory {
    private val places = HashMap<String, String>()
    private val shown = HashMap<Pair<String, String>, FocusRequester>()
    private val forgotten = mutableStateMapOf<String, Int>()
    private var waiting by mutableStateOf<String?>(null)

    /** A screen came into view: the remote should land somewhere in it. */
    fun enter(screen: String) {
        waiting = screen
    }

    fun isWaiting(screen: String) = waiting == screen

    fun wants(screen: String, key: String, first: Boolean): Boolean {
        if (waiting != screen) return false
        forgotten[screen]
        return places[screen]?.let { it == key } ?: first
    }

    /** The remote is somewhere, or someone is moving it: nothing else should take it. */
    fun placed() {
        waiting = null
    }

    fun note(screen: String, key: String) {
        places[screen] = key
        if (waiting == screen) waiting = null
    }

    fun show(screen: String, key: String, requester: FocusRequester) {
        shown[screen to key] = requester
    }

    fun hide(screen: String, key: String, requester: FocusRequester) {
        shown.remove(screen to key, requester)
    }

    /** The remote comes back into a screen: to where it was, if that is still in sight. */
    fun restore(screen: String) {
        val requester = places[screen]?.let { shown[screen to it] } ?: return
        runCatching { requester.requestFocus() }
    }

    /** What was remembered is gone: the first item will do. */
    fun forget(screen: String) {
        places.remove(screen)
        forgotten[screen] = (forgotten[screen] ?: 0) + 1
    }
}

/** Places the remote on a screen as it appears. */
@Composable
fun Arrival(memory: FocusMemory, screen: String) {
    LaunchedEffect(screen) {
        memory.enter(screen)
        delay(700)
        if (memory.isWaiting(screen)) memory.forget(screen)
    }
}

/** Marks an item the remote can come back to; goes before the modifier that makes it focusable. */
@Composable
fun Modifier.place(memory: FocusMemory, screen: String, key: String, first: Boolean = false): Modifier {
    val requester = remember { FocusRequester() }
    DisposableEffect(memory, screen, key) {
        memory.show(screen, key, requester)
        onDispose { memory.hide(screen, key, requester) }
    }
    if (memory.wants(screen, key, first)) {
        LaunchedEffect(Unit) { runCatching { requester.requestFocus(FocusDirection.Enter) } }
    }
    return focusRequester(requester).onFocusChanged { if (it.isFocused) memory.note(screen, key) }
}

/**
 * Holding OK opens a menu; the button's repeats and release must not then press what is in it.
 * Goes on the menu itself.
 */
fun Modifier.ignoreHeldKey(): Modifier = onPreviewKeyEvent { it.isHeldConfirm() }

/** The menu at the side of the screens; there is none in the player. */
val LocalSideMenu = staticCompositionLocalOf<FocusRequester?> { null }

/**
 * For a row of things: leaving it leftwards goes to the menu. Rows do not line up to the pixel,
 * so from the start of one, the search for what lies to the left would otherwise drop onto a card
 * further down that begins a little earlier.
 */
@Composable
fun Modifier.menuOnTheLeft(): Modifier {
    val menu = LocalSideMenu.current ?: return this
    return focusProperties {
        onExit = { if (requestedFocusDirection == FocusDirection.Left) runCatching { menu.requestFocus() } }
    }.focusGroup()
}

fun KeyEvent.isConfirm(): Boolean = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

private fun KeyEvent.isHeldConfirm(): Boolean = isConfirm() && nativeKeyEvent.repeatCount > 0

/** A pill that turns solid when the remote is on it, so it reads from across the room. */
@Composable
fun TvButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val color = if (focused || selected) Bg else Ink
    Row(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(CircleShape)
            .background(if (focused) Ink else if (selected) Color(0xCCF4F4F5) else Fill)
            .border(2.dp, if (focused) Signal else Color.Transparent, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(18.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

/** A line of a list: a setting, a menu entry, a suggestion. */
@Composable
fun TvLine(
    title: String,
    modifier: Modifier = Modifier,
    value: String = "",
    detail: String = "",
    icon: ImageVector? = null,
    checked: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val color = if (focused) Bg else Ink
    val faint = if (focused) Color(0xB30F0F11) else Muted
    Row(
        modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) Ink else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 14.dp).size(20.dp), tint = faint)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = color, maxLines = 2)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = faint)
        }
        if (value.isNotEmpty()) {
            Text(value, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge, color = faint)
        }
        if (checked) Icon(Icons.Rounded.Check, null, Modifier.padding(start = 12.dp).size(20.dp), tint = Signal)
    }
}

/** A video in a grid or a shelf. Holding OK opens its menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvVideoCard(
    video: Video,
    actions: VideoActions,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    tag: String? = null,
    showChannel: Boolean = true,
    /** Without the line under the title, where height is short. */
    compact: Boolean = false,
    titleLines: Int = 2,
    /** The line under the title, instead of the usual one. */
    subtitle: String? = null,
    onFocused: () -> Unit = {},
    onMenu: (open: Boolean) -> Unit = {}
) {
    var focused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "focus")
    // OK went down on this card and has not been let go.
    var pressed by remember { mutableStateOf(false) }
    Column(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused() else pressed = false
            }
            // OK is handled here rather than by the click below. Held, the system repeats the press,
            // and that opens the menu: a timer of our own would also open it on a short press
            // whenever the app is too busy to see the release in time.
            .onPreviewKeyEvent { event ->
                if (!event.isConfirm()) return@onPreviewKeyEvent false
                val key = event.nativeKeyEvent
                if (event.type == KeyEventType.KeyDown) {
                    if (key.repeatCount == 0) {
                        pressed = true
                    } else if (pressed) {
                        pressed = false
                        menu = true
                    }
                } else if (pressed) {
                    pressed = false
                    if (!key.isCanceled) actions.open(video)
                }
                true
            }
            // For a finger or a mouse.
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = { actions.open(video) },
                onLongClick = { menu = true }
            )
    ) {
        Thumbnail(
            video,
            Modifier.fillMaxWidth().border(3.dp, if (focused) Ink else Color.Transparent, RoundedCornerShape(CardCorner)),
            progress = progress
        )
        if (tag != null) {
            Text(tag, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = Signal)
        }
        Text(
            video.title,
            Modifier.padding(top = if (tag == null) 8.dp else 2.dp),
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            color = if (focused) Ink else Color(0xFFDADADF),
            maxLines = titleLines,
            minLines = titleLines,
            overflow = TextOverflow.Ellipsis
        )
        if (!compact) {
            Text(
                subtitle ?: if (showChannel) video.byline() else video.facts(),
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (menu) {
        DisposableEffect(Unit) {
            onMenu(true)
            onDispose { onMenu(false) }
        }
        TvMenu(video, actions) { menu = false }
    }
}

@Composable
private fun TvMenu(video: Video, actions: VideoActions, onDismiss: () -> Unit) {
    TvDialog(onDismiss) { first ->
        Text(
            video.title,
            Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val list = if (actions.account) "Ver más tarde" else "guardados"
        TvLine(
            if (actions.isSaved(video)) "Quitar de $list" else "Guardar en $list",
            Modifier.focusRequester(first)
        ) {
            actions.toggleSaved(video)
            onDismiss()
        }
        if (video.channelUrl.isNotEmpty()) {
            TvLine("Ir al canal") {
                onDismiss()
                actions.openChannel(video.channelUrl, video.channel)
            }
        }
        TvLine("Cancelar", onClick = onDismiss)
    }
}

/** A small window in the middle of the screen; the remote starts on what takes [content]'s requester. */
@Composable
fun TvDialog(onDismiss: () -> Unit, content: @Composable (first: FocusRequester) -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(360.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Panel)
                .ignoreHeldKey()
                .padding(10.dp)
                .padding(top = 6.dp)
        ) {
            content(first)
        }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}

/** A title over a group of things. */
@Composable
fun TvHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 8.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
}

/** A message with something to do about it, in the middle of an empty screen. */
@Composable
fun TvMessage(
    title: String,
    detail: String = "",
    action: String? = null,
    modifier: Modifier = Modifier,
    onAction: () -> Unit = {}
) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp).menuOnTheLeft(), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = Muted)
            if (action != null) TvButton(action, modifier, onClick = onAction)
        }
    }
}
