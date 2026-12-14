package id.putarlokal.app

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
fun App(state: AppState) {
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        "Beranda" to Icons.Default.Home,
        "Klip" to Icons.Default.Bolt,
        "Riwayat" to Icons.Default.History,
        "Koleksi" to Icons.Default.VideoLibrary,
    )
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                Column {
                    val v = state.current
                    if (v != null && !state.expanded && !(tab == 1 && v.isShort)) MiniPlayer(state, v)
                    NavigationBar {
                        tabs.forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(tab == i, { tab = i }, { Icon(icon, label) }, label = { Text(label) })
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                // Layar di bawah dilepas saat halaman tonton terbuka, agar preview ikut berhenti.
                if (!state.expanded) when (tab) {
                    0 -> Home(state)
                    1 -> Shorts(state)
                    2 -> History(state)
                    else -> Library(state)
                }
            }
        }
        val v = state.current
        if (v != null && state.expanded) Watch(state, v)
    }
}
