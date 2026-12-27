package com.wtube.app.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.wtube.app.R
import com.wtube.app.player.NowPlaying
import com.wtube.app.ui.AppViewModel
import com.wtube.app.ui.Bg
import com.wtube.app.ui.Fill
import com.wtube.app.ui.Ink
import com.wtube.app.ui.Muted
import com.wtube.app.ui.Screen
import com.wtube.app.ui.VideoActions

/** The app on a television: a menu on the left, grids to walk with the remote, and the player. */
@Composable
fun TvApp(vm: AppViewModel, actions: VideoActions) {
    val now by vm.engine.now.collectAsState()
    val memory = remember { FocusMemory() }
    // Each screen keeps its scroll while another one, or the player, is showing.
    val screens = rememberSaveableStateHolder()
    Surface(Modifier.fillMaxSize(), color = Bg, contentColor = Ink) {
        val playing = now
        if (playing != null && vm.playerExpanded) {
            TvPlayer(vm, playing, actions) {
                vm.playerExpanded = false
                vm.engine.player.pause()
            }
        } else {
            Browse(vm, actions, memory, playing) { key, content -> screens.SaveableStateProvider(key, content) }
        }
    }
}

val Screen.key: String
    get() = when (this) {
        Screen.Home -> "home"
        Screen.Search -> "search"
        Screen.Library -> "library"
        is Screen.ChannelView -> "channel:$url"
        is Screen.Collection -> "list:$browseId"
    }

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun Browse(
    vm: AppViewModel,
    actions: VideoActions,
    memory: FocusMemory,
    playing: NowPlaying?,
    keep: @Composable (String, @Composable () -> Unit) -> Unit
) {
    val screen = vm.screen
    Arrival(memory, screen.key)
    BackHandler(enabled = vm.backStack.size > 1) { vm.back() }

    // The menu's item for the section being shown.
    val menu = remember { FocusRequester() }
    Row(
        Modifier.fillMaxSize().onPreviewKeyEvent {
            // Once the remote moves, a screen still loading no longer grabs it.
            if (it.key == Key.DirectionUp || it.key == Key.DirectionDown ||
                it.key == Key.DirectionLeft || it.key == Key.DirectionRight
            ) {
                memory.placed()
            }
            false
        }
    ) {
        Rail(vm, playing, menu)
        CompositionLocalProvider(LocalBringIntoViewSpec provides TvScroll, LocalSideMenu provides menu) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    // Coming from the menu, the remote returns to where it was.
                    .focusProperties { onEnter = { memory.restore(screen.key) } }
                    .focusGroup()
            ) {
                keep(screen.key) {
                    when (screen) {
                        Screen.Home -> TvHome(vm, actions, memory)
                        Screen.Search -> TvSearch(vm, actions, memory)
                        Screen.Library -> TvLibrary(vm, actions, memory)
                        is Screen.ChannelView -> TvChannel(vm, screen, actions, memory)
                        is Screen.Collection -> TvCollection(vm, screen, actions, memory)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Rail(vm: AppViewModel, playing: NowPlaying?, selected: FocusRequester) {
    val current = vm.backStack.lastOrNull { it.isTab }
    val focus = LocalFocusManager.current

    fun go(target: Screen) {
        if (vm.screen == target) focus.moveFocus(FocusDirection.Right) else vm.navigate(target)
    }

    Column(
        Modifier
            .fillMaxHeight()
            .width(112.dp)
            .padding(start = 20.dp, top = TvEdgeY, bottom = TvEdgeY)
            // Coming from the content, the remote lands on the section being shown.
            .focusProperties { onEnter = { runCatching { selected.requestFocus() } } }
            .focusGroup(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        Icon(painterResource(R.drawable.ic_mark), "WTube", Modifier.padding(bottom = 16.dp).size(34.dp), tint = Ink)

        @Composable
        fun item(label: String, icon: ImageVector, target: Screen) {
            val here = current == target
            RailItem(label, icon, here, if (here) Modifier.focusRequester(selected) else Modifier) { go(target) }
        }
        item("Buscar", Icons.Rounded.Search, Screen.Search)
        item("Inicio", Icons.Rounded.Home, Screen.Home)
        item("Biblioteca", Icons.Rounded.VideoLibrary, Screen.Library)
        if (playing != null) {
            RailItem("Reanudar", Icons.Rounded.PlayCircle, false, Modifier) {
                vm.playerExpanded = true
                vm.engine.player.play()
            }
        }
    }
}

@Composable
private fun RailItem(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val color = if (focused) Bg else if (selected) Ink else Muted
    Column(
        modifier
            .width(86.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(16.dp))
            .background(if (focused) Ink else if (selected) Fill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        Text(label, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = color)
    }
}
