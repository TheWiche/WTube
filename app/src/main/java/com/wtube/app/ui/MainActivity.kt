package com.wtube.app.ui

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.wtube.app.data.Video
import com.wtube.app.data.YouTubeRepository
import com.wtube.app.player.NowPlaying
import com.wtube.app.player.PlaybackService
import com.wtube.app.ui.tv.TvApp
import com.wtube.app.ui.tv.TvUpdatePrompt

private val NavBarHeight = 64.dp
private val NavFade = 22.dp

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private var inPip by mutableStateOf(false)
    private var leftPip = false
    private var controller: ListenableFuture<MediaController>? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app is always dark: light system icons and no scrim behind the buttons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        // A connected controller is what lets the session service run and show its notification.
        controller = MediaController.Builder(
            this,
            SessionToken(this, ComponentName(this, PlaybackService::class.java))
        ).buildAsync()
        setContent { WTubeTheme { App() } }
        if (savedInstanceState == null) handleLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    /** Opens a video shared from, or tapped in, another app. */
    private fun handleLink(intent: Intent) {
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        val id = YouTubeRepository.videoId(text) ?: return
        vm.open(Video(id, "Cargando…"))
    }

    override fun onStart() {
        super.onStart()
        leftPip = false
        vm.engine.setOnScreen(true)
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        // Closing the floating window means "stop", not "keep playing".
        if (!vm.settings.backgroundPlayback || leftPip) {
            vm.engine.player.pause()
        } else {
            vm.engine.setOnScreen(false)
        }
    }

    override fun onDestroy() {
        controller?.let(MediaController::releaseFuture)
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        leftPip = !isInPictureInPictureMode
    }

    override fun onPostResume() {
        super.onPostResume()
        leftPip = false
    }

    private fun enterPip() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || vm.settings.askedNotifications) return
        vm.settings.askedNotifications = true
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun share(video: Video) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, video.url)
        startActivity(Intent.createChooser(send, "Compartir"))
    }

    @Composable
    private fun App() {
        val now by vm.engine.now.collectAsState()
        val saved by vm.library.saved.collectAsState()
        val account by vm.accounts.current.collectAsState()
        val watchLater by vm.accounts.watchLater.collectAsState()
        val signedIn = account != null
        val tv = vm.settings.tvMode

        val actions = remember(saved, watchLater, signedIn) {
            VideoActions(
                open = vm::open,
                toggleSaved = { video ->
                    if (signedIn) vm.accounts.setWatchLater(video.id, video.id !in watchLater)
                    else vm.library.toggleSaved(video)
                },
                isSaved = { video -> if (signedIn) video.id in watchLater else saved.any { it.id == video.id } },
                share = ::share,
                openChannel = vm::openChannel,
                account = signedIn,
                listen = vm::listen
            )
        }

        LaunchedEffect(Unit) {
            vm.accounts.messages.collect { Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show() }
        }

        LaunchedEffect(now != null) {
            // A television has no use for the notification: its remote controls playback directly.
            if (now == null) vm.playerExpanded = false else if (!tv) askForNotifications()
        }

        if (tv) {
            LaunchedEffect(Unit) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                applyImmersive(true)
            }
            TvApp(vm, actions)
            TvUpdatePrompt(vm.updater, hidden = vm.playerExpanded && now != null)
        } else {
            PhoneApp(now, actions)
            // Not over a video being watched, nor in the floating window.
            UpdatePrompt(vm.updater, hidden = inPip || (vm.playerExpanded && now != null))
        }
    }

    @Composable
    private fun PhoneApp(now: NowPlaying?, actions: VideoActions) {
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val fullscreen = now != null && vm.playerExpanded && landscape && !inPip

        LaunchedEffect(fullscreen) { applyImmersive(fullscreen) }
        LaunchedEffect(vm.playerExpanded) {
            if (!vm.playerExpanded) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }

        fun toggleFullscreen() {
            requestedOrientation = if (fullscreen) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }

        BackHandler(enabled = fullscreen || vm.playerExpanded || vm.backStack.size > 1) {
            when {
                fullscreen -> toggleFullscreen()
                vm.playerExpanded -> vm.playerExpanded = false
                else -> vm.back()
            }
        }

        Surface(Modifier.fillMaxSize(), color = Bg, contentColor = Ink) {
            Box(Modifier.fillMaxSize()) {
                val systemNav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                // Shorts have the screen to themselves: the mini player waits.
                val player = now?.takeIf { vm.screen != Screen.Shorts || vm.playerExpanded }
                val bottom = PaddingValues(
                    bottom = systemNav + NavBarHeight + if (player != null) MiniPlayerHeight + 8.dp else NavFade
                )
                when (val screen = vm.screen) {
                    Screen.Home -> HomeScreen(vm, actions, bottom)
                    Screen.Search -> SearchScreen(vm, actions, bottom)
                    Screen.Library -> LibraryScreen(vm, actions, bottom)
                    is Screen.ChannelView -> ChannelScreen(vm, screen, actions, bottom)
                    is Screen.Collection -> CollectionScreen(vm, screen, actions, bottom)
                    is Screen.CategoryList -> CategoryListScreen(vm, screen, actions, bottom)
                    Screen.Saved -> SavedScreen(vm, actions, bottom)
                    Screen.History -> HistoryScreen(vm, actions, bottom)
                    Screen.Shorts -> ShortsScreen(vm, actions, bottom)
                }
                NavBar(Modifier.align(Alignment.BottomCenter))
                player?.let {
                    PlayerOverlay(
                        vm, it, actions, NavBarHeight, fullscreen, inPip,
                        onToggleFullscreen = ::toggleFullscreen,
                        onPip = ::enterPip
                    )
                }
            }
        }
    }

    private fun applyImmersive(immersive: Boolean) {
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        if (immersive) {
            insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insets.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insets.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    @Composable
    private fun NavBar(modifier: Modifier) {
        Column(modifier.fillMaxWidth()) {
            // What scrolls underneath fades out instead of meeting an edge.
            Box(Modifier.fillMaxWidth().height(NavFade).background(Brush.verticalGradient(listOf(Color.Transparent, Bg))))
            Box(Modifier.fillMaxWidth().background(Bg).navigationBarsPadding().height(NavBarHeight)) {
                // Searching happens on top of a section, which stays marked.
                val current = vm.backStack.lastOrNull { it.isTab && it != Screen.Search }
                Row(Modifier.fillMaxSize()) {
                    NavItem("Inicio", Icons.Rounded.Home, Icons.Outlined.Home, current, Screen.Home)
                    NavItem("Shorts", ShortsFilled, ShortsOutlined, current, Screen.Shorts)
                    NavItem("Biblioteca", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary, current, Screen.Library)
                }
            }
        }
    }

    @Composable
    private fun RowScope.NavItem(
        label: String,
        filled: ImageVector,
        outlined: ImageVector,
        current: Screen?,
        target: Screen
    ) {
        val selected = current == target
        val color = if (selected) Ink else Muted
        Column(
            Modifier.weight(1f).fillMaxHeight().clickable {
                // Shorts again, while on them, brings new ones.
                if (target == Screen.Shorts && vm.screen == target) vm.loadShorts(again = true)
                else vm.navigate(target)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(if (selected) filled else outlined, null, tint = color)
            Text(label, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}
