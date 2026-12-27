package com.wtube.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wtube.app.data.Video

/** What a video's long press and overflow menu can do. */
data class VideoActions(
    val open: (Video) -> Unit,
    val toggleSaved: (Video) -> Unit,
    val isSaved: (Video) -> Boolean,
    val share: (Video) -> Unit,
    val openChannel: (url: String, name: String) -> Unit
)

@Composable
fun GradientTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.headlineMedium.copy(brush = Accent),
        fontWeight = FontWeight.Bold
    )
}

/** A round glass button for icons in headers. */
fun Modifier.glassButton(onClick: () -> Unit): Modifier =
    glass(CircleShape).clickable(onClick = onClick).padding(10.dp)

/** How much of each watched video has been seen, for the bars under thumbnails. */
@Composable
fun progressById(vm: AppViewModel): Map<String, Float> {
    val history by vm.library.history.collectAsState()
    return remember(history) { history.associate { it.video.id to it.progress } }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).clip(CircleShape).background(Accent))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

/** Two arcs chasing each other, the app's loading indicator. */
@Composable
fun OrbitLoader(modifier: Modifier = Modifier, size: Dp = 46.dp) {
    val angle by rememberInfiniteTransition(label = "orbit").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "angle"
    )
    Canvas(modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.08f, cap = StrokeCap.Round)
        rotate(angle) {
            drawArc(Cyan, 0f, 110f, false, style = stroke)
            drawArc(Violet, 180f, 110f, false, style = stroke)
        }
    }
}

/** A light that sweeps over placeholders while content loads. */
@Composable
fun Modifier.shimmer(): Modifier {
    val shift by rememberInfiniteTransition(label = "shimmer").animateFloat(
        -1f, 2f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "shift"
    )
    return background(Color(0x0DFFFFFF)).drawWithContent {
        drawContent()
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, Color(0x14A5F3FC), Color.Transparent),
                start = Offset(size.width * (shift - 0.6f), 0f),
                end = Offset(size.width * shift, size.height)
            )
        )
    }
}

@Composable
fun VideoSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(22.dp)).shimmer())
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth(0.85f).height(16.dp).clip(CircleShape).shimmer())
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(0.5f).height(12.dp).clip(CircleShape).shimmer())
    }
}

@Composable
fun Avatar(url: String, name: String, size: Dp, onClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .border(1.5.dp, Accent, CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(3.dp)
            .clip(CircleShape)
            .background(Panel),
        contentAlignment = Alignment.Center
    ) {
        Text(name.take(1).uppercase(), fontWeight = FontWeight.Bold, color = Cyan)
        if (url.isNotEmpty()) {
            AsyncImage(url, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
fun Thumbnail(video: Video, shape: RoundedCornerShape, modifier: Modifier, progress: Float = 0f) {
    Box(modifier.aspectRatio(16f / 9f).glass(shape, Panel)) {
        AsyncImage(video.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        val badge = if (video.live) "● EN VIVO" else if (video.durationSec > 0) formatTime(video.durationSec * 1000) else ""
        if (badge.isNotEmpty()) {
            Text(
                badge,
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .glass(RoundedCornerShape(8.dp), if (video.live) Color(0xCCF43F9E) else Color(0xB3060713))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        }
        if (progress > 0f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x66000000))) {
                Box(Modifier.fillMaxWidth(progress).height(3.dp).background(Accent))
            }
        }
    }
}

@Composable
private fun VideoMenu(video: Video, actions: VideoActions, expanded: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(expanded, onDismiss) {
        DropdownMenuItem(
            text = { Text(if (actions.isSaved(video)) "Quitar de guardados" else "Guardar para después") },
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

/** The large card of the home screen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(video: Video, actions: VideoActions, progress: Float = 0f) {
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { actions.open(video) }, onLongClick = { menu = true })
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Thumbnail(video, RoundedCornerShape(22.dp), Modifier.fillMaxWidth(), progress)
        Row(Modifier.padding(top = 10.dp)) {
            Avatar(video.channelAvatar, video.channel, 40.dp) {
                if (video.channelUrl.isNotEmpty()) actions.openChannel(video.channelUrl, video.channel)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    video.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    video.byline(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                Icon(
                    Icons.Rounded.MoreVert,
                    "Opciones",
                    Modifier.clip(CircleShape).clickable { menu = true }.padding(4.dp),
                    tint = Muted
                )
                VideoMenu(video, actions, menu) { menu = false }
            }
        }
    }
}

/** The compact row of search, up next and the library. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(video: Video, actions: VideoActions, progress: Float = 0f, tag: String? = null) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = { actions.open(video) }, onLongClick = { menu = true })
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Thumbnail(video, RoundedCornerShape(14.dp), Modifier.width(150.dp), progress)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            if (tag != null) {
                Text(tag, style = MaterialTheme.typography.labelSmall.copy(brush = Accent), fontWeight = FontWeight.Bold)
            }
            Text(
                video.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                video.byline(),
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            VideoMenu(video, actions, menu) { menu = false }
        }
    }
}

@Composable
fun NeonChip(text: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val shape = CircleShape
    Row(
        Modifier
            .then(if (selected) Modifier.clip(shape).background(Accent) else Modifier.glass(shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val color = if (selected) Space else Ink
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
fun Message(title: String, detail: String = "", action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Canvas(Modifier.size(64.dp)) {
            drawCircle(Accent, size.minDimension / 2f, style = Stroke(2.dp.toPx()))
            drawCircle(Cyan, size.minDimension / 9f, center = Offset(size.width * 0.82f, size.height * 0.2f))
            drawRect(Accent, Offset(size.width * 0.36f, size.height * 0.48f), Size(size.width * 0.28f, 2.dp.toPx()))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (detail.isNotEmpty()) {
            Text(detail, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            NeonChip(action, selected = true, onClick = onAction)
        }
    }
}
