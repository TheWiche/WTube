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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
        item { GradientTitle("Biblioteca", Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) }

        val unfinished = history.filter { it.progress in 0.02f..0.95f }.take(10)
        if (unfinished.isNotEmpty()) {
            item { SectionTitle("Seguir viendo") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(unfinished, key = { it.video.id }) { entry ->
                        Column(Modifier.width(220.dp).clickable { actions.open(entry.video) }) {
                            Thumbnail(entry.video, RoundedCornerShape(16.dp), Modifier.width(220.dp), entry.progress)
                            Text(
                                entry.video.title,
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item { SectionTitle("Suscripciones") }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(subscriptions, key = { it.url }) { channel ->
                    Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(channel.avatar, channel.name, 60.dp) { actions.openChannel(channel.url, channel.name) }
                        Text(
                            channel.name,
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(16.dp)) {
                NeonChip("Importar de YouTube", selected = false) {
                    importer.launch(arrayOf("text/*", "application/octet-stream"))
                }
            }
            Text(
                "En takeout.google.com exporta «YouTube → suscripciones» y elige aquí el archivo subscriptions.csv.",
                Modifier.padding(horizontal = 18.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Muted
            )
        }

        item { SectionTitle("Guardados") }
        if (saved.isEmpty()) {
            item { Text("Mantén pulsado un vídeo para guardarlo.", Modifier.padding(horizontal = 18.dp), color = Muted) }
        }
        items(saved, key = { "saved-" + it.id }) { VideoRow(it, actions) }

        item { SectionTitle("Historial") }
        if (history.isEmpty()) {
            item { Text("Lo que veas aparecerá aquí.", Modifier.padding(horizontal = 18.dp), color = Muted) }
        }
        items(if (allHistory) history else history.take(8), key = { "history-" + it.video.id }) {
            VideoRow(it.video, actions, it.progress)
        }
        if (history.isNotEmpty()) {
            item {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (history.size > 8) {
                        NeonChip(if (allHistory) "Ver menos" else "Ver todo", selected = false) { allHistory = !allHistory }
                    }
                    NeonChip(if (confirmClear) "Toca otra vez para borrar" else "Borrar historial", selected = false) {
                        if (confirmClear) vm.library.clearHistory()
                        confirmClear = !confirmClear
                    }
                }
            }
        }

        item { SectionTitle("Ajustes") }
        item {
            Column(Modifier.padding(horizontal = 16.dp).glass(MaterialTheme.shapes.large).padding(vertical = 6.dp)) {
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
        }
        item {
            Text(
                "WTube 0.1 · Software libre (GPL-3.0) · Usa NewPipeExtractor.\nSin cuenta: tus datos se quedan en este teléfono.",
                Modifier.fillMaxWidth().padding(24.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Text(value, color = Cyan)
    }
}

@Composable
private fun SettingSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Switch(checked, onChange)
    }
}
