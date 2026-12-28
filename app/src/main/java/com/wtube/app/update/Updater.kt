package com.wtube.app.update

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.wtube.app.BuildConfig
import com.wtube.app.data.Release
import com.wtube.app.data.Releases
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UpdateState {
    /** The new version, in the states that are about one. */
    val release: Release? get() = null

    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(override val release: Release) : UpdateState
    data class Downloading(override val release: Release, val progress: Float) : UpdateState

    /** Downloaded and checked: ready for Android's installer. */
    data class Ready(override val release: Release, val file: File) : UpdateState
    data class Failed(override val release: Release?, val message: String) : UpdateState
}

/**
 * Looks for new versions of the app, downloads them and hands them to Android's installer, which
 * opens over the app. Used from the main thread.
 */
class Updater(private val context: Context) {
    private val scope = MainScope()
    private val directory = File(context.cacheDir, "updates")
    private var job: Job? = null

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = _state.asStateFlow()

    /** The notice was put aside; it comes back when the app is next opened. */
    var dismissed by mutableStateOf(false)

    /** The download was asked for, so the installer follows on its own. */
    var installWanted = false
        private set

    private val notes = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    /** [asked] for by hand: then a failure is said, and the notice shows again. */
    fun check(asked: Boolean = false) {
        if (job?.isActive == true) return
        if (asked) dismissed = false
        _state.value = UpdateState.Checking
        job = scope.launch {
            _state.value = try {
                val release = withContext(Dispatchers.IO) { Releases.latest() }
                if (release == null || !Releases.isNewer(release.version, BuildConfig.VERSION_NAME)) {
                    // What was downloaded for an earlier update is of no use any more.
                    withContext(Dispatchers.IO) { directory.listFiles()?.forEach { it.delete() } }
                    UpdateState.UpToDate
                } else {
                    val file = file(release)
                    if (withContext(Dispatchers.IO) { Releases.matches(file, release) }) {
                        // Android may have restarted the app when its permission was given.
                        if (notes.getString(AWAITING_PERMISSION, null) == release.version) installWanted = true
                        UpdateState.Ready(release, file)
                    } else {
                        UpdateState.Available(release)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot check for updates", e)
                if (asked) UpdateState.Failed(null, "No se pudo consultar GitHub. Revisa tu internet.")
                else UpdateState.Idle
            }
        }
    }

    fun download() {
        val release = when (val current = _state.value) {
            is UpdateState.Available, is UpdateState.Failed -> current.release ?: return
            else -> return
        }
        installWanted = true
        _state.value = UpdateState.Downloading(release, 0f)
        job = scope.launch {
            _state.value = try {
                val file = file(release)
                val problem = withContext(Dispatchers.IO) {
                    Releases.download(release, file) { done ->
                        // Told from another thread: it must not undo a «Cancelar» just pressed.
                        _state.update { if (it is UpdateState.Downloading) it.copy(progress = done) else it }
                    }
                    problemWith(file)
                }
                if (problem == null) {
                    UpdateState.Ready(release, file)
                } else {
                    file.delete()
                    installWanted = false
                    UpdateState.Failed(release, problem)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot download the update", e)
                installWanted = false
                UpdateState.Failed(release, "No se pudo descargar. Revisa tu internet y el espacio libre.")
            }
        }
    }

    fun cancel() {
        val current = _state.value as? UpdateState.Downloading ?: return
        job?.cancel()
        installWanted = false
        _state.value = UpdateState.Available(current.release)
    }

    /** Android asks once, on a screen of its own, before it lets an app install another. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the screen where that permission is given. False if this device has none. */
    fun askPermission(activity: Activity): Boolean = try {
        notes.edit().putString(AWAITING_PERMISSION, _state.value.release?.version).apply()
        activity.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName))
        )
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    /** Android's installer takes over, over the app, and offers to open the new version. */
    fun install(activity: Activity) {
        val ready = _state.value as? UpdateState.Ready ?: return
        installWanted = false
        notes.edit().remove(AWAITING_PERMISSION).apply()
        val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", ready.file)
        @Suppress("DEPRECATION")
        val intent = Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
            // A task of its own: replacing this app would take its screen with it otherwise.
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            _state.value = UpdateState.Failed(ready.release, "Este dispositivo no tiene instalador de apps.")
        }
    }

    /** Why [file] cannot replace this app, or null if it can. Android checks all this again. */
    @Suppress("DEPRECATION")
    private fun problemWith(file: File): String? {
        val packages = context.packageManager
        val new = packages.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES)
            ?: return "La descarga no es una app válida."
        val old = packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        val signatures = new.signatures
        return when {
            new.packageName != context.packageName -> "La descarga no es WTube."
            PackageInfoCompat.getLongVersionCode(new) < PackageInfoCompat.getLongVersionCode(old) ->
                "La versión publicada es anterior a la instalada."
            !signatures.isNullOrEmpty() && !signatures.contentEquals(old.signatures) ->
                "Esta copia de WTube está firmada con otra clave: desinstálala e instala la de GitHub."
            else -> null
        }
    }

    private fun file(release: Release) =
        File(directory, "WTube-" + release.version.filter { it.isLetterOrDigit() || it == '.' || it == '-' } + ".apk")

    private companion object {
        const val TAG = "WTubeUpdate"
        const val AWAITING_PERMISSION = "awaitingPermission"
    }
}
