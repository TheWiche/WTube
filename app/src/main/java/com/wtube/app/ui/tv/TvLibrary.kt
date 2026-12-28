package com.wtube.app.ui.tv

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.History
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wtube.app.BuildConfig
import com.wtube.app.account.Account
import com.wtube.app.data.Channel
import com.wtube.app.data.account.YouTubeAccount
import com.wtube.app.ui.AppViewModel
import com.wtube.app.ui.Avatar
import com.wtube.app.ui.CardCorner
import com.wtube.app.ui.Ink
import com.wtube.app.ui.Muted
import com.wtube.app.ui.Panel
import com.wtube.app.ui.SignInActivity
import com.wtube.app.ui.Spinner
import com.wtube.app.ui.VideoActions
import com.wtube.app.ui.nextQualityLimit
import com.wtube.app.ui.onUpdatesPressed
import com.wtube.app.ui.qualityLimitLabel
import com.wtube.app.ui.unfinished
import com.wtube.app.ui.updateSummary

private const val LIBRARY = "library"

/** How much of the phone's history the television shows in its shelf. */
private const val HISTORY_SHOWN = 20

@Composable
fun TvLibrary(vm: AppViewModel, actions: VideoActions, memory: FocusMemory) {
    val history by vm.library.history.collectAsState()
    val saved by vm.library.saved.collectAsState()
    val subscriptions by vm.library.subscriptions.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val update by vm.updater.state.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(account?.api) { vm.loadAccountLists() }
    var confirmClear by remember { mutableStateOf(false) }

    @Composable
    fun video(prefix: String, id: String) = Modifier.width(TvCardWidth).place(memory, LIBRARY, "$prefix:$id")

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 8.dp, end = TvEdgeX, top = TvEdgeY, bottom = TvEdgeY)
    ) {
        item {
            Text("Biblioteca", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.headlineMedium)
        }
        item {
            AccountPanel(
                account,
                Modifier.place(memory, LIBRARY, "account", first = true),
                onSignIn = { context.startActivity(Intent(context, SignInActivity::class.java)) },
                onSignOut = vm.accounts::signOut
            )
        }

        val unfinished = history.unfinished()
        if (unfinished.isNotEmpty()) {
            item {
                Column {
                    TvHeader("Seguir viendo")
                    TvShelf(unfinished, { it.video.id }) { _, entry ->
                        TvVideoCard(entry.video, actions, video("resume", entry.video.id), entry.progress)
                    }
                }
            }
        }

        if (account != null) {
            val lists = vm.accountLists
            item {
                Column {
                    TvHeader("Tus listas")
                    Row(
                        Modifier.padding(start = 6.dp, bottom = 6.dp).menuOnTheLeft(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TvButton("Ver más tarde", Modifier.place(memory, LIBRARY, "later"), Icons.Rounded.BookmarkBorder) {
                            vm.openCollection("VL" + YouTubeAccount.WATCH_LATER, "Ver más tarde")
                        }
                        TvButton("Me gusta", Modifier.place(memory, LIBRARY, "liked"), Icons.Outlined.ThumbUp) {
                            vm.openCollection("VL" + YouTubeAccount.LIKED, "Vídeos que te gustan")
                        }
                        TvButton("Historial de YouTube", Modifier.place(memory, LIBRARY, "history"), Icons.Rounded.History) {
                            vm.openCollection(YouTubeAccount.HISTORY, "Historial de YouTube")
                        }
                    }
                    if (lists.playlists.isNotEmpty()) {
                        TvShelf(lists.playlists, { it.id }) { _, playlist ->
                            PlaylistCard(
                                playlist.title,
                                playlist.detail,
                                playlist.thumbnail,
                                Modifier.place(memory, LIBRARY, "playlist:" + playlist.id)
                            ) { vm.openCollection("VL" + playlist.id, playlist.title) }
                        }
                    }
                }
            }
            item {
                Column {
                    TvHeader("Suscripciones")
                    when {
                        lists.channels.isNotEmpty() -> ChannelShelf(lists.channels, actions, memory)
                        lists.loaded -> Hint("No llegó ningún canal de tu cuenta.")
                        else -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() }
                    }
                }
            }
        } else {
            item {
                Column {
                    TvHeader("Suscripciones")
                    if (subscriptions.isEmpty()) {
                        Hint("Inicia sesión, o suscríbete aquí a canales desde sus páginas.")
                    } else {
                        ChannelShelf(subscriptions, actions, memory)
                    }
                }
            }
        }

        // With an account, "Guardar" goes to Watch later; what was saved on this device before stays.
        if (account == null || saved.isNotEmpty()) {
            item {
                Column {
                    TvHeader(if (account == null) "Guardados" else "Guardados en este televisor")
                    if (saved.isEmpty()) {
                        Hint("Mantén pulsado OK sobre un vídeo para guardarlo.")
                    } else {
                        TvShelf(saved, { it.id }) { _, it ->
                            TvVideoCard(it, actions, video("saved", it.id))
                        }
                    }
                }
            }
        }

        item {
            Column {
                TvHeader(if (account == null) "Historial" else "Visto en este televisor")
                if (history.isEmpty()) {
                    Hint("Lo que veas aparecerá aquí.")
                } else {
                    TvShelf(history.take(HISTORY_SHOWN), { it.video.id }) { _, entry ->
                        TvVideoCard(entry.video, actions, video("history", entry.video.id), entry.progress)
                    }
                    TvButton(
                        if (confirmClear) "Pulsa otra vez para borrar" else "Borrar historial",
                        Modifier.padding(start = 6.dp, top = 4.dp).menuOnTheLeft().place(memory, LIBRARY, "clear")
                    ) {
                        if (confirmClear) vm.library.clearHistory()
                        confirmClear = !confirmClear
                    }
                }
            }
        }

        item {
            Column(Modifier.width(560.dp).menuOnTheLeft()) {
                TvHeader("Ajustes", Modifier.padding(top = 10.dp))
                fun yes(value: Boolean) = if (value) "Sí" else "No"
                if (account != null) {
                    TvLine(
                        "Guardar lo que veo en mi cuenta",
                        Modifier.place(memory, LIBRARY, "sync"),
                        value = yes(vm.settings.syncHistory),
                        detail = "Añade lo que ves a tu historial de YouTube"
                    ) { vm.settings.syncHistory = !vm.settings.syncHistory }
                }
                TvLine(
                    "Seguir sonando al salir",
                    Modifier.place(memory, LIBRARY, "background"),
                    value = yes(vm.settings.backgroundPlayback),
                    detail = "Al pulsar Inicio en el mando, el vídeo sigue sonando"
                ) { vm.settings.backgroundPlayback = !vm.settings.backgroundPlayback }
                TvLine(
                    "Reproducir siguiente",
                    Modifier.place(memory, LIBRARY, "autoplay"),
                    value = yes(vm.settings.autoplay),
                    detail = "Pasa solo al vídeo de «A continuación»"
                ) { vm.engine.setAutoplay(!vm.settings.autoplay) }
                TvLine(
                    "Calidad por defecto",
                    Modifier.place(memory, LIBRARY, "quality"),
                    value = qualityLimitLabel(vm.settings.maxQuality)
                ) {
                    vm.settings.maxQuality = nextQualityLimit(vm.settings.maxQuality)
                    vm.engine.onMaxQualityChanged()
                }
                TvLine(
                    "Modo televisor",
                    Modifier.place(memory, LIBRARY, "tv"),
                    value = yes(vm.settings.tvMode),
                    detail = "Desactívalo para usar la pantalla de teléfono"
                ) { vm.settings.tvMode = !vm.settings.tvMode }
                TvLine(
                    "Actualizaciones",
                    Modifier.place(memory, LIBRARY, "updates"),
                    value = updateSummary(update)
                ) { onUpdatesPressed(vm.updater, update) }
            }
        }
        item {
            Text(
                "WTube ${BuildConfig.VERSION_NAME} · Software libre (GPL-3.0) · Usa NewPipeExtractor.\n" +
                    if (account == null) "Sin cuenta: tus datos se quedan en este televisor."
                    else "Tu sesión se guarda cifrada en este televisor. Los vídeos se piden sin tu cuenta.",
                Modifier.fillMaxWidth().padding(24.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AccountPanel(account: Account?, modifier: Modifier, onSignIn: () -> Unit, onSignOut: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(
        Modifier.width(640.dp).clip(RoundedCornerShape(14.dp)).background(Panel).padding(18.dp).menuOnTheLeft(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (account != null) Avatar(account.profile.avatar, account.profile.name, 52.dp)
        Column(Modifier.weight(1f).padding(end = 16.dp, start = if (account == null) 0.dp else 14.dp)) {
            Text(
                account?.profile?.name ?: "Tu cuenta de YouTube",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val detail = if (account == null) "Recomendaciones, suscripciones, listas e historial."
            else account.profile.handle
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        if (account == null) {
            TvButton("Iniciar sesión", modifier, selected = true, onClick = onSignIn)
        } else {
            TvButton(if (confirm) "Pulsa otra vez" else "Cerrar sesión", modifier) {
                if (confirm) onSignOut()
                confirm = !confirm
            }
        }
    }
}

@Composable
private fun ChannelShelf(channels: List<Channel>, actions: VideoActions, memory: FocusMemory) {
    TvShelf(channels, { it.url }) { _, channel ->
        var focused by remember { mutableStateOf(false) }
        Column(
            Modifier
                .width(96.dp)
                .place(memory, LIBRARY, "channel:" + channel.url)
                .onFocusChanged { focused = it.isFocused }
                .clip(RoundedCornerShape(14.dp))
                .background(if (focused) Panel else Color.Transparent)
                .border(2.dp, if (focused) Ink else Color.Transparent, RoundedCornerShape(14.dp))
                .clickable { actions.openChannel(channel.url, channel.name) }
                .padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Avatar(channel.avatar, channel.name, 64.dp)
            Text(
                channel.name,
                Modifier.fillMaxWidth().padding(top = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = if (focused) Ink else Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun PlaylistCard(title: String, detail: String, thumbnail: String, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier.width(TvCardWidth).onFocusChanged { focused = it.isFocused }.clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .border(3.dp, if (focused) Ink else Color.Transparent, RoundedCornerShape(CardCorner))
                .clip(RoundedCornerShape(CardCorner))
                .background(Panel)
        ) {
            if (thumbnail.isNotEmpty()) AsyncImage(thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Text(
            title,
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (detail.isNotEmpty()) {
            Text(detail, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(start = 6.dp, bottom = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Muted)
}
