package com.wtube.app.ui

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wtube.app.data.HistoryEntry
import com.wtube.app.data.Video

/** What a video's long press and overflow menu can do. */
data class VideoActions(
    val open: (Video) -> Unit,
    val toggleSaved: (Video) -> Unit,
    val isSaved: (Video) -> Boolean,
    val share: (Video) -> Unit,
    val openChannel: (url: String, name: String) -> Unit,
    /** Saving goes to the account's Watch later instead of this phone. */
    val account: Boolean = false,
    /** Plays without opening the player, to be heard rather than watched. */
    val listen: (Video) -> Unit = open
)

/** The rounding of the pictures on cards. */
val CardCorner = 14.dp

/** How much of each watched video has been seen, for the bars under thumbnails. */
@Composable
fun progressById(vm: AppViewModel): Map<String, Float> {
    val history by vm.library.history.collectAsState()
    return remember(history) { history.associate { it.video.id to it.progress } }
}

/** Entries that were started and not finished. */
fun List<HistoryEntry>.unfinished(): List<HistoryEntry> = filter { it.progress in 0.02f..0.95f }.take(10)

/** The title of a section; with [onOpen], tapping it shows the whole of what is under it. */
@Composable
fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            Row(
                if (onOpen != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpen) else Modifier,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text, style = MaterialTheme.typography.titleLarge)
                if (onOpen != null) Icon(Icons.Rounded.ChevronRight, "Ver todo", Modifier.size(22.dp), tint = Muted)
            }
        }
        trailing()
    }
}

/** A word that can be tapped, for the quieter actions. */
@Composable
fun TextAction(text: String, onClick: () -> Unit) {
    Text(
        text,
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelLarge,
        color = Muted
    )
}

@Composable
fun Spinner(modifier: Modifier = Modifier, size: Dp = 34.dp) {
    CircularProgressIndicator(modifier.size(size), color = Ink, strokeWidth = 2.5.dp, trackColor = Color.Transparent)
}

/** A quiet pulse for the shapes shown while content loads. */
@Composable
fun Modifier.placeholder(): Modifier {
    val color by rememberInfiniteTransition(label = "loading").animateColor(
        Color(0x0DFFFFFF), Color(0x1AFFFFFF), infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "tone"
    )
    return background(color)
}

@Composable
private fun TextPlaceholder(fraction: Float, height: Dp) {
    Box(Modifier.fillMaxWidth(fraction).height(height).clip(RoundedCornerShape(4.dp)).placeholder())
}

@Composable
fun CardSkeleton() {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 18.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).placeholder())
        Row(Modifier.padding(top = 12.dp)) {
            Box(Modifier.size(38.dp).clip(CircleShape).placeholder())
            Column(Modifier.padding(start = 12.dp, top = 2.dp)) {
                TextPlaceholder(0.9f, 14.dp)
                Spacer(Modifier.height(8.dp))
                TextPlaceholder(0.5f, 12.dp)
            }
        }
    }
}

/** A row of cards still on their way. */
@Composable
fun ShelfSkeleton(width: Dp) {
    Row(Modifier.padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(2) {
            Column(Modifier.width(width)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(CardCorner)).placeholder())
                Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.85f).height(13.dp).clip(CircleShape).placeholder())
                Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.5f).height(11.dp).clip(CircleShape).placeholder())
            }
        }
    }
}

val RowThumbnailWidth = 156.dp

@Composable
fun RowSkeleton() {
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Box(Modifier.width(RowThumbnailWidth).aspectRatio(16f / 9f).clip(RoundedCornerShape(CardCorner)).placeholder())
        Column(Modifier.padding(start = 12.dp, top = 4.dp)) {
            TextPlaceholder(1f, 13.dp)
            Spacer(Modifier.height(8.dp))
            TextPlaceholder(0.6f, 11.dp)
        }
    }
}

@Composable
fun Avatar(url: String, name: String, size: Dp, onClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Fill)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleSmall, color = Ink)
        if (url.isNotEmpty()) {
            AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
fun Thumbnail(video: Video, modifier: Modifier, corner: Dp = CardCorner, progress: Float = 0f) {
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(corner)).background(Panel)) {
        AsyncImage(video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        val badge = if (video.live) "EN DIRECTO" else if (video.durationSec > 0) formatTime(video.durationSec * 1000) else ""
        if (badge.isNotEmpty()) {
            Text(
                badge,
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 8.dp, bottom = if (progress > 0f) 15.dp else 8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (video.live) Signal else Color(0xD9000000))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        }
        if (progress > 0f) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color(0x80FFFFFF))
            ) {
                Box(Modifier.fillMaxWidth(progress.coerceAtMost(1f)).fillMaxHeight().background(Signal))
            }
        }
    }
}

@Composable
private fun VideoMenu(video: Video, actions: VideoActions, expanded: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(expanded, onDismiss) {
        DropdownMenuItem(
            text = {
                val list = if (actions.account) "Ver más tarde" else "guardados"
                Text(if (actions.isSaved(video)) "Quitar de $list" else "Guardar en $list")
            },
            onClick = { onDismiss(); actions.toggleSaved(video) }
        )
        DropdownMenuItem(text = { Text("Compartir") }, onClick = { onDismiss(); actions.share(video) })
        if (video.channelUrl.isNotEmpty()) {
            DropdownMenuItem(
                text = { Text("Ir al canal") },
                onClick = { onDismiss(); actions.openChannel(video.channelUrl, video.channel) }
            )
        }
    }
}

@Composable
private fun MoreButton(video: Video, actions: VideoActions, open: Boolean, setOpen: (Boolean) -> Unit) {
    Box {
        Icon(
            Icons.Rounded.MoreVert,
            "Opciones",
            Modifier.clip(CircleShape).clickable { setOpen(true) }.padding(4.dp).size(20.dp),
            tint = Muted
        )
        VideoMenu(video, actions, open) { setOpen(false) }
    }
}

/** A video at full width. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(video: Video, actions: VideoActions, progress: Float = 0f) {
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { actions.open(video) }, onLongClick = { menu = true })
            .padding(start = 16.dp, end = 16.dp, bottom = 18.dp)
    ) {
        Thumbnail(video, Modifier.fillMaxWidth(), corner = 16.dp, progress = progress)
        Row(Modifier.padding(top = 12.dp)) {
            Avatar(video.channelAvatar, video.channel, 38.dp) {
                if (video.channelUrl.isNotEmpty()) actions.openChannel(video.channelUrl, video.channel)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    video.byline(),
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            MoreButton(video, actions, menu) { menu = it }
        }
    }
}

/** The compact row: search, lists and up next. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(
    video: Video,
    actions: VideoActions,
    progress: Float = 0f,
    tag: String? = null,
    showChannel: Boolean = true
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { actions.open(video) }, onLongClick = { menu = true })
            .padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Thumbnail(video, Modifier.width(RowThumbnailWidth), progress = progress)
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
            if (tag != null) {
                Text(tag, style = MaterialTheme.typography.labelSmall, color = Signal)
            }
            Text(
                video.title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = if (tag == null) 3 else 2,
                overflow = TextOverflow.Ellipsis
            )
            if (showChannel && video.channel.isNotEmpty()) {
                Text(
                    video.channel,
                    Modifier.padding(top = 3.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                video.facts(),
                style = MaterialTheme.typography.labelMedium,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        MoreButton(video, actions, menu) { menu = it }
    }
}

/** A row of cards to move along sideways. */
@Composable
fun Shelf(content: LazyListScope.() -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content
    )
}

/** A card of a shelf. Holding it opens its menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfCard(
    video: Video,
    actions: VideoActions,
    width: Dp,
    progress: Float = 0f,
    subtitle: String = video.channel,
    titleLines: Int = 1
) {
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier.width(width).combinedClickable(onClick = { actions.open(video) }, onLongClick = { menu = true })
    ) {
        Thumbnail(video, Modifier.fillMaxWidth(), progress = progress)
        Text(
            video.title,
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        VideoMenu(video, actions, menu) { menu = false }
    }
}

/** The end of a shelf that has more behind it. */
@Composable
fun SeeAllCard(width: Dp, onClick: () -> Unit) {
    Box(
        Modifier.width(width).aspectRatio(16f / 9f).clip(RoundedCornerShape(CardCorner)).background(Fill).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text("Ver todo", style = MaterialTheme.typography.labelLarge)
    }
}

/** Videos left half way, to pick up where they were. */
@Composable
fun ContinueShelf(entries: List<HistoryEntry>, actions: VideoActions) {
    Shelf {
        items(entries, key = { it.video.id }) { entry ->
            val left = timeLeft(entry.video.durationSec, entry.positionMs)
            ShelfCard(
                entry.video,
                actions,
                196.dp,
                entry.progress,
                listOf(entry.video.channel, left).filter { it.isNotBlank() }.joinToString("  ·  ")
            )
        }
    }
}

/** A round button with only an icon; [label] names it for screen readers. */
@Composable
fun RoundAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = 46.dp,
    fill: Color = Glass,
    onClick: () -> Unit
) {
    Box(
        modifier.size(size).clip(CircleShape).background(if (active) Ink else fill).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, Modifier.size(22.dp), tint = if (active) Bg else Ink)
    }
}

/** The main button is solid white; the others are a faint fill. */
@Composable
fun ActionButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(if (primary) Ink else Glass)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val color = if (primary) Bg else Ink
        if (icon != null) Icon(icon, null, Modifier.padding(end = 6.dp).size(18.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
fun Message(title: String, detail: String = "", action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (detail.isNotEmpty()) {
            Text(
                detail,
                Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
                textAlign = TextAlign.Center
            )
        }
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            ActionButton(action, primary = true, onClick = onAction)
        }
    }
}

/** The end of a list with more pages: asks for the next one when it comes into view. */
@Composable
fun MoreRow(shown: Int, failed: Boolean, loadMore: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
        if (failed) {
            TextAction("No se pudo cargar más. Reintentar", loadMore)
        } else {
            LaunchedEffect(shown) { loadMore() }
            Spinner()
        }
    }
}
