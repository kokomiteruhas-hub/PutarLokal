package id.putarlokal.app

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun Klip(state: AppState) {
    val list = state.feed.filter { it.isShort }
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Belum ada video tegak (maks. 3 menit).") }
        return
    }
    val pager = rememberPagerState { list.size }
    var seed by remember { mutableLongStateOf(state.seed) }
    LaunchedEffect(state.seed) {
        if (seed != state.seed) {
            seed = state.seed
            pager.scrollToPage(0)
        }
    }
    LaunchedEffect(state.clipStart, list.size) {
        val index = list.indexOfFirst { it.id == state.clipStart }
        if (index >= 0) {
            pager.scrollToPage(index)
            state.clipStart = null
        }
    }
    val active = list.getOrNull(pager.settledPage)
    LaunchedEffect(active?.id) { active?.let { state.play(it, expand = false) } }

    VerticalPager(pager, Modifier.fillMaxSize().background(Color.Black), key = { list.getOrNull(it)?.id ?: -it }) { page ->
        val v = list.getOrNull(page) ?: return@VerticalPager
        ClipPage(state, v, page == pager.settledPage && state.current?.id == v.id)
    }
}

@Composable
private fun ClipPage(state: AppState, v: Video, active: Boolean) {
    var heart by remember { mutableIntStateOf(0) }
    var showHeart by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current

    LaunchedEffect(heart) {
        if (heart > 0) {
            showHeart = true
            delay(600)
            showHeart = false
        }
    }
    LaunchedEffect(active) {
        while (active) {
            progress = (state.player.currentPosition.toFloat() / v.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
            delay(100)
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (active) MainPlayerView(state, Modifier.fillMaxSize()) else Thumb(v, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().pointerInput(v.id) {
            var fast = false
            detectTapGestures(
                onTap = { state.toggle() },
                onDoubleTap = {
                    if (v.id !in state.liked) state.toggleLiked(v.id)
                    heart++
                },
                onLongPress = {
                    fast = true
                    state.player.setPlaybackSpeed(2f)
                },
                onPress = {
                    tryAwaitRelease()
                    if (fast) {
                        fast = false
                        state.player.setPlaybackSpeed(state.speed)
                    }
                }
            )
        })
        AnimatedVisibility(active && !state.playing, Modifier.align(Alignment.Center), enter = scaleIn() + fadeIn(), exit = fadeOut()) {
            Icon(Icons.Default.PlayArrow, null, Modifier.size(72.dp), Color.White)
        }
        AnimatedVisibility(showHeart, Modifier.align(Alignment.Center), enter = scaleIn(spring(dampingRatio = 0.4f)), exit = fadeOut() + scaleOut()) {
            Icon(Icons.Default.Favorite, null, Modifier.size(120.dp), Accent)
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SideButton(Icons.Default.ThumbUp, "Suka", v.id in state.liked) { state.toggleLiked(v.id) }
            SideButton(Icons.Default.Bookmark, "Simpan", v.id in state.later) { state.toggleLater(v.id) }
            SideButton(Icons.Default.Share, "Bagikan", false) { share(context, v) }
            Menu(state, v, Color.White)
        }
        Text("${v.folder}\n${v.title}", color = Color.White, maxLines = 3,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 80.dp, bottom = 16.dp))
        LinearProgressIndicator({ if (active) progress else 0f }, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp))
    }
}

@Composable
private fun SideButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (active) 1.3f else 1f, spring(dampingRatio = 0.35f), label = label)
    IconButton(onClick) {
        Icon(icon, label, Modifier.graphicsLayer { scaleX = scale; scaleY = scale }, if (active) Accent else Color.White)
    }
    Text(label, color = Color.White, fontSize = 11.sp)
}
