package com.wtube.app.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wtube.app.Settings
import com.wtube.app.BuildConfig
import com.wtube.app.account.Account
import com.wtube.app.data.Channel
import com.wtube.app.data.account.YouTubeAccount
import com.wtube.app.data.Takeout

private val QUALITY_LIMITS = listOf(0, Settings.HIGHEST_QUALITY, 1080, 720, 480, 360)

fun nextQualityLimit(current: Int): Int = QUALITY_LIMITS[(QUALITY_LIMITS.indexOf(current) + 1) % QUALITY_LIMITS.size]

fun qualityLimitLabel(limit: Int): String = when (limit) {
    0 -> "Automática"
    Settings.HIGHEST_QUALITY -> "La más alta"
    else -> "Hasta ${limit}p"
}

@Composable
fun LibraryScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    val history by vm.library.history.collectAsState()
    val saved by vm.library.saved.collectAsState()
    val subscriptions by vm.library.subscriptions.collectAsState()
    val account by vm.accounts.current.collectAsState()
    val context = LocalContext.current
    LaunchedEffect(account?.api) { vm.loadAccountLists() }
    var allHistory by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull().orEmpty()
        val channels = Takeout.parseSubscriptions(text)
        val message = if (channels.isEmpty()) {
            "Ese archivo no tiene suscripciones"
        } else {
            "${vm.library.importSubscriptions(channels)} canales nuevos"
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = bottomPadding) {
        item {
            Text(
                "Biblioteca",
                Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                style = MaterialTheme.typography.headlineMedium
            )
        }

        item {
            AccountCard(
                account,
                onSignIn = { context.startActivity(Intent(context, SignInActivity::class.java)) },
                onSignOut = vm.accounts::signOut
            )
        }

        val unfinished = history.unfinished()
        if (unfinished.isNotEmpty()) {
            item { SectionHeader("Seguir viendo") }
            item { ContinueShelf(unfinished, actions) }
        }

        if (account != null) {
            val lists = vm.accountLists
            item { SectionHeader("Tus listas") }
            item {
                ListEntry("Ver más tarde", icon = Icons.Rounded.BookmarkBorder) {
                    vm.openCollection("VL" + YouTubeAccount.WATCH_LATER, "Ver más tarde")
                }
                ListEntry("Vídeos que te gustan", icon = Icons.Outlined.ThumbUp) {
                    vm.openCollection("VL" + YouTubeAccount.LIKED, "Vídeos que te gustan")
                }
                ListEntry("Historial de YouTube", icon = Icons.Rounded.History) {
                    vm.openCollection(YouTubeAccount.HISTORY, "Historial de YouTube")
                }
            }
            items(lists.playlists, key = { "playlist-" + it.id }) { playlist ->
                ListEntry(playlist.title, playlist.detail, thumbnail = playlist.thumbnail) {
                    vm.openCollection("VL" + playlist.id, playlist.title)
                }
            }

            item { SectionHeader("Suscripciones") }
            item {
                when {
                    lists.channels.isNotEmpty() -> ChannelShelf(lists.channels, actions)
                    lists.loaded -> Hint("No llegó ningún canal de tu cuenta.")
                    else -> Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { Spinner() }
                }
            }
        } else {
            item {
                SectionHeader("Suscripciones") {
                    TextAction("Importar") { importer.launch(arrayOf("text/*", "application/octet-stream")) }
                }
            }
            if (subscriptions.isEmpty()) {
                item {
                    Hint(
                        "Inicia sesión, o suscríbete aquí a canales. También puedes traerlos sin cuenta: en " +
                            "takeout.google.com exporta «YouTube → suscripciones» e importa subscriptions.csv."
                    )
                }
            } else {
                item { ChannelShelf(subscriptions, actions) }
            }
        }

        // With an account, "Guardar" goes to Watch later; what was saved on the phone before stays.
        if (account == null || saved.isNotEmpty()) {
            item { SectionHeader(if (account == null) "Guardados" else "Guardados en este teléfono") }
            if (saved.isEmpty()) {
                item { Hint("Mantén pulsado un vídeo para guardarlo.") }
            }
            items(saved, key = { "saved-" + it.id }) { VideoRow(it, actions) }
        }

        item {
            SectionHeader(if (account == null) "Historial" else "Visto en este teléfono") {
                if (history.size > 8) {
                    TextAction(if (allHistory) "Ver menos" else "Ver todo") { allHistory = !allHistory }
                }
            }
        }
        if (history.isEmpty()) {
            item { Hint("Lo que veas aparecerá aquí.") }
        }
        items(if (allHistory) history else history.take(8), key = { "history-" + it.video.id }) {
            VideoRow(it.video, actions, it.progress)
        }
        if (history.isNotEmpty()) {
            item {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    TextAction(if (confirmClear) "Toca otra vez para borrar" else "Borrar historial") {
                        if (confirmClear) vm.library.clearHistory()
                        confirmClear = !confirmClear
                    }
                }
            }
        }

        item {
            HorizontalDivider(Modifier.padding(top = 18.dp), color = Line)
            SectionHeader("Ajustes")
            if (account != null) {
                SettingSwitch(
                    "Guardar lo que veo en mi cuenta",
                    "Añade lo que ves a tu historial de YouTube",
                    vm.settings.syncHistory
                ) { vm.settings.syncHistory = it }
            }
            SettingSwitch(
                "Escuchar en segundo plano",
                "Sigue sonando al salir o apagar la pantalla",
                vm.settings.backgroundPlayback
            ) { vm.settings.backgroundPlayback = it }
            SettingSwitch(
                "Reproducir siguiente",
                "Pasa solo al vídeo de «A continuación»",
                vm.settings.autoplay,
                vm.engine::setAutoplay
            )
            SettingRow("Calidad por defecto", qualityLimitLabel(vm.settings.maxQuality)) {
                vm.settings.maxQuality = nextQualityLimit(vm.settings.maxQuality)
                vm.engine.onMaxQualityChanged()
            }
            SettingSwitch(
                "Modo televisor",
                "Pantalla y controles para mando a distancia",
                vm.settings.tvMode
            ) { vm.settings.tvMode = it }
        }
        item {
            Text(
                "WTube ${BuildConfig.VERSION_NAME} · Software libre (GPL-3.0) · Usa NewPipeExtractor.\n" +
                    if (account == null) "Sin cuenta: tus datos se quedan en este teléfono."
                    else "Tu sesión se guarda cifrada en este teléfono. Los vídeos se piden sin tu cuenta.",
                Modifier.fillMaxWidth().padding(24.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AccountCard(account: Account?, onSignIn: () -> Unit, onSignOut: () -> Unit) {
    if (account == null) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Panel)
                .padding(16.dp)
        ) {
            Text("Tu cuenta de YouTube", style = MaterialTheme.typography.titleMedium)
            Text(
                "Tus recomendaciones, suscripciones, Ver más tarde, Me gusta, listas e historial.",
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
            ActionButton("Iniciar sesión", Modifier.fillMaxWidth().padding(top = 12.dp), primary = true, onClick = onSignIn)
        }
    } else {
        var confirm by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(account.profile.avatar, account.profile.name, 48.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(account.profile.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (account.profile.handle.isNotEmpty()) {
                    Text(account.profile.handle, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
            TextAction(if (confirm) "Toca otra vez" else "Cerrar sesión") {
                if (confirm) onSignOut()
                confirm = !confirm
            }
        }
    }
}

@Composable
private fun ChannelShelf(channels: List<Channel>, actions: VideoActions) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(channels, key = { it.url }) { channel ->
            Column(
                Modifier.width(76.dp).clickable { actions.openChannel(channel.url, channel.name) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Avatar(channel.avatar, channel.name, 60.dp)
                Text(
                    channel.name,
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** A row that opens one of the account's lists. */
@Composable
private fun ListEntry(
    title: String,
    detail: String = "",
    icon: ImageVector? = null,
    thumbnail: String = "",
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.width(72.dp).height(40.dp).clip(RoundedCornerShape(8.dp)).background(Fill),
            contentAlignment = Alignment.Center
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = Ink)
            if (thumbnail.isNotEmpty()) {
                AsyncImage(thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = Muted)
}

@Composable
private fun SettingRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = Muted)
    }
}

@Composable
private fun SettingSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Switch(checked, onChange)
    }
}
