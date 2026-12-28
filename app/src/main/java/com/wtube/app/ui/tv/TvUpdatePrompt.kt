package com.wtube.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wtube.app.data.Releases
import com.wtube.app.ui.Fill
import com.wtube.app.ui.Ink
import com.wtube.app.ui.Muted
import com.wtube.app.ui.Panel
import com.wtube.app.ui.Signal
import com.wtube.app.ui.rememberInstalling
import com.wtube.app.ui.updateDetail
import com.wtube.app.update.UpdateState
import com.wtube.app.update.Updater

/** The television's notice of a new version: everything is done with the remote, inside the app. */
@Composable
fun TvUpdatePrompt(updater: Updater, hidden: Boolean) {
    val state by updater.state.collectAsState()
    val installing = rememberInstalling(updater, state)
    val release = state.release ?: return
    if (updater.dismissed || hidden) return
    val first = remember { FocusRequester() }
    Dialog(
        onDismissRequest = { updater.dismissed = true },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Panel)
                .ignoreHeldKey()
                .padding(28.dp)
        ) {
            Text("Actualización disponible", style = MaterialTheme.typography.labelLarge, color = Signal)
            Text("WTube ${release.version}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineMedium)
            Text(updateDetail(release), style = MaterialTheme.typography.bodySmall, color = Muted)
            val notes = remember(release.notes) { Releases.readable(release.notes) }
            if (notes.isNotEmpty()) {
                Text(
                    notes,
                    Modifier.padding(top = 14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.copy(alpha = 0.85f),
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val current = state
            val message = when {
                current is UpdateState.Failed -> current.message
                current !is UpdateState.Ready -> null
                installing.needsPermission ->
                    "Android pide un permiso, una sola vez: activa WTube en la pantalla que se abre y vuelve."
                else -> "Cuando termine de instalarse, elige «Abrir»."
            }
            if (message != null) {
                Text(
                    message,
                    Modifier.padding(top = 14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (current is UpdateState.Failed) Signal else Muted
                )
            }
            if (current is UpdateState.Downloading) {
                Box(Modifier.padding(top = 18.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(Fill)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(current.progress).background(Signal))
                }
                Text(
                    "Descargando… ${(current.progress * 100).toInt()} %",
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
            }

            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val main = Modifier.focusRequester(first)
                when (current) {
                    is UpdateState.Downloading -> TvButton("Cancelar", main) { updater.cancel() }
                    // One button for both steps, so that the remote stays on it between them.
                    is UpdateState.Ready -> TvButton(
                        if (installing.needsPermission) "Dar permiso" else "Instalar",
                        main,
                        onClick = if (installing.needsPermission) installing.allow else installing.install
                    )
                    is UpdateState.Failed -> TvButton("Reintentar", main) { updater.download() }
                    else -> TvButton("Actualizar", main) { updater.download() }
                }
                if (current !is UpdateState.Downloading) TvButton("Más tarde") { updater.dismissed = true }
            }
        }
        // The remote follows the main button from one step to the next, not with every per cent.
        LaunchedEffect(state::class) { runCatching { first.requestFocus() } }
    }
}
