package com.wtube.app.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.wtube.app.BuildConfig
import com.wtube.app.data.Release
import com.wtube.app.data.Releases
import com.wtube.app.update.UpdateState
import com.wtube.app.update.Updater
import java.util.Locale

/** The way to the installer: through Android's permission first, the one time it is needed. */
class Installing(val needsPermission: Boolean, val install: () -> Unit, val allow: () -> Unit)

/** Goes on a screen that stays: it starts the installer by itself once a download is done. */
@Composable
fun rememberInstalling(updater: Updater, state: UpdateState): Installing {
    val activity = LocalActivity.current
    var needsPermission by remember { mutableStateOf(false) }
    // Android's permission screen is open: coming back with it, the installer follows.
    var waiting by remember { mutableStateOf(false) }

    fun install() {
        if (activity == null) return
        needsPermission = !updater.canInstall()
        if (!needsPermission) updater.install(activity)
    }

    fun allow() {
        if (activity == null) return
        waiting = updater.askPermission(activity)
        // A device without that screen asks from the installer itself.
        if (!waiting) updater.install(activity)
    }

    LaunchedEffect(state) {
        if (state is UpdateState.Ready && updater.installWanted && !updater.dismissed) install()
    }
    LifecycleResumeEffect(updater) {
        if (waiting && updater.canInstall()) {
            waiting = false
            install()
        }
        onPauseOrDispose { }
    }
    return Installing(needsPermission, ::install, ::allow)
}

/** What the notice says under the version's number. */
fun updateDetail(release: Release): String =
    "Tienes la ${BuildConfig.VERSION_NAME}  ·  " +
        String.format(Locale("es"), "%.1f MB", release.size / 1_048_576.0)

/** What Ajustes shows next to «Actualizaciones». */
fun updateSummary(state: UpdateState): String = when (state) {
    UpdateState.Idle -> "Buscar"
    UpdateState.Checking -> "Buscando…"
    UpdateState.UpToDate -> "Al día"
    is UpdateState.Available -> "Hay una nueva: ${state.release.version}"
    is UpdateState.Downloading -> "Descargando ${(state.progress * 100).toInt()} %"
    is UpdateState.Ready -> "Lista para instalar: ${state.release.version}"
    is UpdateState.Failed -> if (state.release == null) "Sin respuesta. Reintentar" else "Falló la descarga"
}

/** A tap on it opens the notice again, or looks for a new version. */
fun onUpdatesPressed(updater: Updater, state: UpdateState) {
    if (state.release != null) updater.dismissed = false else updater.check(asked = true)
}

/** A new version, offered over the app, downloaded and installed without leaving it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatePrompt(updater: Updater, hidden: Boolean) {
    val state by updater.state.collectAsState()
    val installing = rememberInstalling(updater, state)
    val release = state.release ?: return
    if (updater.dismissed || hidden) return
    ModalBottomSheet(
        onDismissRequest = { updater.dismissed = true },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Panel
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Text("Actualización disponible", style = MaterialTheme.typography.labelMedium, color = Signal)
            Text("WTube ${release.version}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineSmall)
            Text(updateDetail(release), style = MaterialTheme.typography.bodySmall, color = Muted)
            val notes = remember(release.notes) { Releases.readable(release.notes) }
            if (notes.isNotEmpty()) {
                Text(
                    notes,
                    Modifier.padding(top = 14.dp).heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.copy(alpha = 0.85f)
                )
            }
            Column(Modifier.padding(top = 18.dp)) {
                when (val current = state) {
                    is UpdateState.Downloading -> {
                        LinearProgressIndicator(
                            progress = { current.progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = Signal,
                            trackColor = Fill,
                            gapSize = 0.dp,
                            drawStopIndicator = {}
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            Arrangement.SpaceBetween,
                            Alignment.CenterVertically
                        ) {
                            Text("Descargando… ${(current.progress * 100).toInt()} %", style = MaterialTheme.typography.bodySmall, color = Muted)
                            TextAction("Cancelar", updater::cancel)
                        }
                    }
                    is UpdateState.Ready -> {
                        Text(
                            if (installing.needsPermission) {
                                "Android pide un permiso, una sola vez: activa «Permitir desde esta fuente» y vuelve."
                            } else {
                                "Cuando termine de instalarse, toca «Abrir»."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Muted
                        )
                        Choices(
                            if (installing.needsPermission) "Dar permiso" else "Instalar",
                            if (installing.needsPermission) installing.allow else installing.install,
                            updater
                        )
                    }
                    is UpdateState.Failed -> {
                        Text(current.message, style = MaterialTheme.typography.bodySmall, color = Signal)
                        Choices("Reintentar", updater::download, updater)
                    }
                    else -> Choices("Actualizar", updater::download, updater)
                }
            }
        }
    }
}

@Composable
private fun Choices(main: String, onMain: () -> Unit, updater: Updater) {
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionButton(main, primary = true, onClick = onMain)
        ActionButton("Más tarde") { updater.dismissed = true }
    }
}
