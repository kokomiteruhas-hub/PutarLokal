package id.putarlokal.app

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color as AColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.PlayerView

@Composable
fun MainPlayerView(state: AppState, modifier: Modifier, controls: Boolean, onFullscreen: ((Boolean) -> Unit)? = null) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                setShutterBackgroundColor(AColor.BLACK)
                keepScreenOn = true
            }
        },
        update = { view ->
            view.player = state.player
            view.useController = controls
            if (onFullscreen != null) view.setFullscreenButtonClickListener { onFullscreen(it) }
        },
        onRelease = { it.player = null },
        modifier = modifier.background(Color.Black)
    )
}

@Composable
fun Watch(state: AppState, v: Video) {
    val activity = LocalContext.current as Activity
    var full by remember { mutableStateOf(false) }

    DisposableEffect(full) {
        val window = activity.window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        if (full) {
            activity.requestedOrientation =
                if (v.height > v.width) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    BackHandler { if (full) full = false else state.expanded = false }

    Surface(Modifier.fillMaxSize()) {
        // Player tetap di posisi komposisi yang sama saat masuk/keluar layar penuh.
        Column(if (full) Modifier.fillMaxSize().background(Color.Black) else Modifier.statusBarsPadding().navigationBarsPadding()) {
            MainPlayerView(
                state,
                if (full) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                controls = true,
                onFullscreen = { full = !full }
            )
            if (!full) LazyColumn {
                item {
                    Column(Modifier.padding(12.dp)) {
                        Text(v.title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("${info(v)} • ${v.width}×${v.height}", color = Color.Gray, fontSize = 12.sp)
                        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip({ state.toggleLiked(v.id) }, { Text(if (v.id in state.liked) "Disukai" else "Suka") })
                            AssistChip({ state.toggleLater(v.id) }, { Text(if (v.id in state.later) "Tersimpan" else "Simpan") })
                            AssistChip({ share(activity, v) }, { Text("Bagikan") })
                            IconButton({ state.expanded = false }) { Icon(Icons.Default.KeyboardArrowDown, "Perkecil") }
                        }
                        Text("Berikutnya", Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
                    }
                }
                items(state.videos.filter { !it.isShort && it.id != v.id }, key = { it.id }) { RowCard(state, it) }
            }
        }
    }
}

@Composable
fun Shorts(state: AppState) {
    val list = state.videos.filter { it.isShort }
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Belum ada video tegak (maks. 3 menit).") }
        return
    }
    val pager = rememberPagerState { list.size }
    LaunchedEffect(pager.settledPage, list.size) { list.getOrNull(pager.settledPage)?.let { state.play(it, expand = false) } }
    DisposableEffect(Unit) { onDispose { state.close() } }

    VerticalPager(pager, Modifier.fillMaxSize().background(Color.Black), key = { list[it].id }) { page ->
        val v = list[page]
        Box(Modifier.fillMaxSize()) {
            if (page == pager.settledPage && state.current?.id == v.id) {
                MainPlayerView(state, Modifier.fillMaxSize(), controls = false)
            } else {
                Thumb(v, Modifier.fillMaxSize())
            }
            Box(Modifier.fillMaxSize().clickable { state.toggle() })
            if (!state.playing && page == pager.settledPage) {
                Icon(Icons.Default.PlayArrow, null, Modifier.align(Alignment.Center).size(72.dp), Color.White)
            }
            Column(Modifier.align(Alignment.BottomEnd).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SideButton(Icons.Default.ThumbUp, "Suka", v.id in state.liked) { state.toggleLiked(v.id) }
                SideButton(Icons.Default.Schedule, "Simpan", v.id in state.later) { state.toggleLater(v.id) }
                val context = LocalContext.current
                SideButton(Icons.Default.Share, "Bagikan", false) { share(context, v) }
            }
            Text(
                "${v.folder}\n${v.title}", color = Color.White, maxLines = 3,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 80.dp, bottom = 16.dp)
            )
        }
    }
}

@Composable
private fun SideButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, label, tint = if (active) Accent else Color.White) }
    Text(label, color = Color.White, fontSize = 11.sp)
}
