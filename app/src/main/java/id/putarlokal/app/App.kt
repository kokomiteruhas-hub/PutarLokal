package id.putarlokal.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

@Composable
fun App(state: AppState) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        Triple("Beranda", Icons.Filled.Home, Icons.Outlined.Home),
        Triple("Klip", Icons.Filled.Bolt, Icons.Outlined.Bolt),
        Triple("Folder", Icons.Filled.Folder, Icons.Outlined.Folder),
        Triple("Anda", Icons.Filled.AccountCircle, Icons.Outlined.AccountCircle),
    )
    val holder = rememberSaveableStateHolder()
    // 0 = halaman tonton penuh, 1 = mini player.
    val sheet = remember { Animatable(1f) }
    var navHeight by remember { mutableIntStateOf(0) }
    val current = state.current
    val showSheet = current != null && !(tab == 1 && current.isShort)

    fun select(i: Int) {
        if (i == tab) {
            if (i <= 1) state.reshuffle()
            return
        }
        if (tab == 1 && state.current?.isShort == true) state.close()
        tab = i
    }
    BackHandler(tab != 0 && !state.expanded) { select(0) }

    val host = remember { SnackbarHostState() }
    val gone = state.justHidden
    LaunchedEffect(gone) {
        if (gone != null) {
            val result = host.showSnackbar("Video disembunyikan", "Urungkan", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) state.unhide(gone.id)
            state.justHidden = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val bottom = with(density) { navHeight.toDp() } +
            if (showSheet && !state.expanded) MiniHeight else MiniHeight * 0
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = bottom)) {
            Crossfade(tab, animationSpec = tween(180), label = "tab") { page ->
                holder.SaveableStateProvider(page) {
                    when (page) {
                        0 -> Home(state) { id -> state.clipStart = id; select(1) }
                        1 -> Klip(state)
                        2 -> Folders(state)
                        else -> You(state)
                    }
                }
            }
        }
        if (showSheet) PlayerSheet(state, current!!, sheet, navHeight)
        SnackbarHost(host, Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { navHeight.toDp() } + 8.dp))
        if (!state.fullscreen) NavigationBar(
            Modifier.align(Alignment.BottomCenter)
                .onSizeChanged { navHeight = it.height }
                .graphicsLayer { translationY = if (showSheet) (1f - sheet.value) * size.height else 0f }
        ) {
            tabs.forEachIndexed { i, (label, on, off) ->
                NavigationBarItem(
                    tab == i, { select(i) },
                    { Icon(if (tab == i) on else off, label) }, label = { Text(label) })
            }
        }
        if (state.inPip) MainPlayerView(state, Modifier.fillMaxSize(), pip = true)
    }
}
