package com.wtube.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wtube.app.BuildConfig
import com.wtube.app.data.Takeout

private val QUALITY_LIMITS = listOf(0, 1080, 720, 480, 360)

@Composable
fun LibraryScreen(vm: AppViewModel, actions: VideoActions, bottomPadding: PaddingValues) {
    val history by vm.library.history.collectAsState()
    val saved by vm.library.saved.collectAsState()
    val subscriptions by vm.library.subscriptions.collectAsState()
    val context = LocalContext.current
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

        val unfinished = history.unfinished()
        if (unfinished.isNotEmpty()) {
            item { SectionHeader("Seguir viendo") }
            item { ContinueShelf(unfinished, actions) }
        }

        item {
            SectionHeader("Suscripciones") {
                TextAction("Importar") { importer.launch(arrayOf("text/*", "application/octet-stream")) }
            }
        }
        if (subscriptions.isEmpty()) {
            item {
                Hint(
                    "Suscríbete a canales, o trae los de tu cuenta: en takeout.google.com exporta " +
                        "«YouTube → suscripciones» y pulsa Importar con el archivo subscriptions.csv."
                )
            }
        } else {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(subscriptions, key = { it.url }) { channel ->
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
        }

        item { SectionHeader("Guardados") }
        if (saved.isEmpty()) {
            item { Hint("Mantén pulsado un vídeo para guardarlo.") }
        }
        items(saved, key = { "saved-" + it.id }) { VideoRow(it, actions) }

        item {
            SectionHeader("Historial") {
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
            SettingRow(
                "Calidad máxima",
                if (vm.settings.maxQuality == 0) "Automática" else "${vm.settings.maxQuality}p"
            ) {
                val index = QUALITY_LIMITS.indexOf(vm.settings.maxQuality)
                vm.settings.maxQuality = QUALITY_LIMITS[(index + 1) % QUALITY_LIMITS.size]
                vm.engine.onMaxQualityChanged()
            }
        }
        item {
            Text(
                "WTube ${BuildConfig.VERSION_NAME} · Software libre (GPL-3.0) · Usa NewPipeExtractor.\n" +
                    "Sin cuenta: tus datos se quedan en este teléfono.",
                Modifier.fillMaxWidth().padding(24.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                textAlign = TextAlign.Center
            )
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
