package id.putarlokal.app

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.ThumbUp as ThumbUpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

val MiniHeight = 64.dp

@Composable
fun MainPlayerView(state: AppState, modifier: Modifier, crop: Boolean = false, pip: Boolean = false) {
    AndroidView(
        factory = {
            (LayoutInflater.from(it).inflate(R.layout.main_player, null) as PlayerView)
                .apply { keepScreenOn = true }
        },
        update = {
            it.player = if (state.inPip == pip) state.player else null
            it.resizeMode = if (crop) AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else AspectRatioFrameLayout.RESIZE_MODE_FIT
        },
        onRelease = { it.player = null },
        modifier = modifier.background(Color.Black)
    )
}

/** Satu lembar yang berubah mulus dari halaman tonton menjadi mini player. */
@Composable
fun PlayerSheet(state: AppState, v: Video, sheet: Animatable<Float, AnimationVector1D>, navHeight: Int) {
    val activity = LocalContext.current as Activity
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val full = state.fullscreen
    val dismiss = remember { Animatable(0f) }
    val spec = spring<Float>(dampingRatio = 0.85f, stiffness = 380f)

    LaunchedEffect(state.expanded) { sheet.animateTo(if (state.expanded) 0f else 1f, spec) }
    LaunchedEffect(v.id) { dismiss.snapTo(0f) }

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
            state.locked = false
            state.zoom = false
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    BackHandler(state.expanded) { if (full) state.fullscreen = false else state.expanded = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val top = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
        val miniTop = constraints.maxHeight - navHeight - with(density) { MiniHeight.toPx() }
        val videoFull = width * 9f / 16f
        val t = if (full) 0f else sheet.value.coerceIn(0f, 1f)
        val miniPx = with(density) { MiniHeight.toPx() }
        var fullDrag by remember { mutableFloatStateOf(0f) }

        val drag = rememberDraggableState { delta ->
            if (full) fullDrag += delta
            else scope.launch {
                if (sheet.value >= 0.999f && (delta > 0 || dismiss.value > 0)) {
                    dismiss.snapTo((dismiss.value + delta).coerceAtLeast(0f))
                } else {
                    if (sheet.value <= 0.001f && delta < 0) fullDrag += delta
                    sheet.snapTo((sheet.value + delta / miniTop).coerceIn(0f, 1f))
                }
            }
        }
        val dragModifier = Modifier.draggable(
            drag, Orientation.Vertical,
            enabled = !state.locked,
            onDragStarted = { fullDrag = 0f },
            onDragStopped = { velocity ->
                if (full) {
                    if (fullDrag > 120) state.fullscreen = false
                } else if (dismiss.value > 0f) {
                    if (dismiss.value > miniPx / 2 || velocity > 1500) state.close()
                    else dismiss.animateTo(0f)
                } else if (fullDrag < -120 && sheet.value <= 0.001f) {
                    state.fullscreen = true
                } else {
                    val mini = if (velocity > 800) true else if (velocity < -800) false else sheet.value > 0.4f
                    state.expanded = !mini
                    sheet.animateTo(if (mini) 1f else 0f, spec, velocity / miniTop)
                }
            }
        )

        Surface(
            Modifier.offset { IntOffset(0, (miniTop * t + dismiss.value).roundToInt()) }
                .fillMaxWidth()
                .height(if (t >= 1f) MiniHeight else androidx.compose.ui.unit.lerp(maxHeight, MiniHeight, t)),
            tonalElevation = if (t >= 1f) 6.dp else 0.dp,
            color = if (full) Color.Black else MaterialTheme.colorScheme.surface
        ) {
            Box(Modifier.fillMaxSize().alpha(1f - (dismiss.value / miniPx).coerceIn(0f, 1f))) {
                if (!full && t < 0.99f) {
                    Box(Modifier.fillMaxSize().padding(top = top + videoFull).graphicsLayer {
                        alpha = (1f - sheet.value * 1.6f).coerceIn(0f, 1f)
                    }) { Details(state, v) }
                }
                if (t > 0.01f) Row(
                    Modifier.fillMaxWidth().height(MiniHeight)
                        .graphicsLayer { alpha = ((sheet.value - 0.6f) / 0.4f).coerceIn(0f, 1f) }
                        .then(dragModifier)
                        .clickable { state.expanded = true }
                        .padding(start = 120.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(v.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                        Text(v.folder, maxLines = 1, color = Color.Gray, fontSize = 11.sp)
                    }
                    IconButton({ state.toggle() }) {
                        Icon(if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Putar/jeda")
                    }
                    IconButton({ state.close() }) { Icon(Icons.Default.Close, "Tutup") }
                }
                val videoModifier = if (full) Modifier.fillMaxSize() else Modifier
                    .padding(top = androidx.compose.ui.unit.lerp(top, 0.dp, t))
                    .size(
                        androidx.compose.ui.unit.lerp(width, 120.dp, t),
                        androidx.compose.ui.unit.lerp(videoFull, MiniHeight, t)
                    )
                Box(videoModifier.then(dragModifier)) {
                    MainPlayerView(state, Modifier.fillMaxSize(), crop = full && state.zoom)
                    if (t < 0.05f) {
                        Controls(state, v)
                        UpNext(state)
                    }
                    else Box(Modifier.fillMaxSize().clickable { state.expanded = true })
                }
                if (t > 0.95f) Progress(state, v, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

@Composable
private fun position(state: AppState): State<Long> = produceState(state.player.currentPosition, state) {
    while (true) {
        value = state.player.currentPosition
        delay(200)
    }
}

@Composable
private fun Progress(state: AppState, v: Video, modifier: Modifier) {
    val pos by position(state)
    Box(modifier.fillMaxWidth((pos.toFloat() / v.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)).height(2.dp).background(Accent))
}

/** Ketuk: tampilkan kontrol. Ketuk ganda: lompat 10 detik. Tahan: 2x. */
@Composable
private fun Controls(state: AppState, v: Video) {
    var visible by remember { mutableStateOf(false) }
    var scrub by remember { mutableStateOf<Float?>(null) }
    var jump by remember { mutableIntStateOf(0) }
    var jumpCount by remember { mutableIntStateOf(0) }
    var fast by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var touch by remember { mutableIntStateOf(0) }
    val pos by position(state)

    LaunchedEffect(visible, state.playing, scrub, touch, settings) {
        if (visible && state.playing && scrub == null && !settings) {
            delay(3000)
            visible = false
        }
    }
    LaunchedEffect(jumpCount) {
        delay(600)
        jump = 0
    }

    if (state.locked) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { visible = !visible } }) {
            if (visible) FilledTonalButton({ state.locked = false }, Modifier.align(Alignment.TopCenter).padding(top = 24.dp)) {
                Icon(Icons.Default.LockOpen, null)
                Text(" Buka kunci")
            }
        }
        return
    }
    if (settings) PlayerSettings(state) { settings = false }

    Box(Modifier.fillMaxSize().pointerInput(state.fullscreen) {
        if (state.fullscreen) awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val event = awaitPointerEvent()
                if (event.changes.count { it.pressed } >= 2) {
                    val zoom = event.calculateZoom()
                    if (zoom > 1.01f) state.zoom = true else if (zoom < 0.99f) state.zoom = false
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }.pointerInput(Unit) {
        detectTapGestures(
            onTap = { visible = !visible },
            onDoubleTap = { offset ->
                val forward = offset.x > size.width / 2
                if (forward) state.player.seekForward() else state.player.seekBack()
                jump = if (forward) 1 else -1
                jumpCount++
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
    }) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0x73000000))) {
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth()) {
                    IconButton({ if (state.fullscreen) state.fullscreen = false else state.expanded = false }) {
                        Icon(Icons.Default.KeyboardArrowDown, "Perkecil", tint = Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.fullscreen) IconButton({ state.locked = true; visible = false }) {
                        Icon(Icons.Default.Lock, "Kunci layar", tint = Color.White)
                    }
                    IconButton({ settings = true }) { Icon(Icons.Default.Settings, "Setelan", tint = Color.White) }
                }
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircleButton(Icons.Default.SkipPrevious, 44) { touch++; state.previous(v)?.let { state.play(it) } }
                    CircleButton(if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow, 60) { touch++; state.toggle() }
                    CircleButton(Icons.Default.SkipNext, 44) { touch++; state.next(v)?.let { state.play(it) } }
                }
                Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val shown = scrub?.let { (it * v.durationMs).toLong() } ?: pos
                        Text("${duration(shown)} / ${duration(v.durationMs)}", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton({ state.fullscreen = !state.fullscreen }) {
                            Icon(if (state.fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, "Layar penuh", tint = Color.White)
                        }
                    }
                    Slider(
                        scrub ?: (pos.toFloat() / v.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f),
                        { scrub = it },
                        onValueChangeFinished = {
                            scrub?.let { state.player.seekTo((it * v.durationMs).toLong()) }
                            scrub = null
                        },
                        modifier = Modifier.height(24.dp)
                    )
                }
            }
        }
        AnimatedVisibility(
            jump != 0, Modifier.align(if (jump < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(32.dp),
            enter = fadeIn() + scaleIn(), exit = fadeOut()
        ) {
            var last by remember { mutableIntStateOf(1) }
            if (jump != 0) last = jump
            Text(if (last < 0) "« 10 detik" else "10 detik »", color = Color.White, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(Color(0x99000000)).padding(16.dp))
        }
        if (fast) Text("2x ▶▶", color = Color.White, modifier = Modifier.align(Alignment.TopCenter)
            .padding(top = 8.dp).clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 4.dp))
        if (!visible) Progress(state, v, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun CircleButton(icon: androidx.compose.ui.graphics.vector.ImageVector, size: Int, onClick: () -> Unit) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color(0x66000000)).clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, null, Modifier.size((size * 0.6f).dp), Color.White)
    }
}

@Composable
private fun Details(state: AppState, v: Video) {
    val context = LocalContext.current
    val list = rememberLazyListState()
    LaunchedEffect(v.id) { list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), list) {
        item {
            var more by remember(v.id) { mutableStateOf(false) }
            Column(Modifier.clickable { more = !more }.padding(12.dp).animateContentSize()) {
                Text(v.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = if (more) 10 else 2, overflow = TextOverflow.Ellipsis)
                Text("${info(state, v)}  ...selengkapnya".takeIf { !more } ?: "${info(state, v)}\nUkuran ${fileSize(v.size)}\nResolusi ${v.width}×${v.height}\nDurasi ${duration(v.durationMs)}",
                    color = Color.Gray, fontSize = 12.sp)
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val liked = v.id in state.liked
                val bounce by animateFloatAsState(if (liked) 1.25f else 1f, spring(dampingRatio = 0.35f), label = "suka")
                AssistChip({ state.toggleLiked(v.id) }, { Text(if (liked) "Disukai" else "Suka") }, shape = CircleShape,
                    leadingIcon = { Icon(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUpOutline, null, Modifier.size(18.dp).graphicsLayer { scaleX = bounce; scaleY = bounce }) })
                AssistChip({ state.toggleLater(v.id) }, { Text(if (v.id in state.later) "Tersimpan" else "Simpan") }, shape = CircleShape)
                var adding by remember { mutableStateOf(false) }
                AssistChip({ adding = true }, { Text("Playlist") }, shape = CircleShape)
                AssistChip({ state.toggleLoop() }, { Text(if (state.loop) "Ulangi: aktif" else "Ulangi") }, shape = CircleShape)
                AssistChip({ share(context, v) }, { Text("Bagikan") }, shape = CircleShape)
                if (adding) PlaylistDialog(state, v) { adding = false }
            }
            val queued = state.queue.mapNotNull { id -> state.videos.find { it.id == id } }
            if (queued.isNotEmpty()) {
                Text("Antrean (${queued.size})", Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
                queued.forEach { item ->
                    ListItem(
                        { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        Modifier.clickable { state.play(item) },
                        leadingContent = { Thumb(item, Modifier.size(80.dp, 45.dp)) },
                        trailingContent = { IconButton({ state.dequeue(item.id) }) { Icon(Icons.Default.Close, "Hapus") } })
                }
            }
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Berikutnya", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text("Putar otomatis  ", fontSize = 12.sp)
                Switch(state.autoplay, { state.changeAutoplay(it) })
            }
        }
        items(state.feed.filter { !it.isShort && it.id != v.id }, key = { it.id }) { BigCard(state, it) }
    }
}

@Composable
private fun UpNext(state: AppState) {
    val target = state.upNext ?: return
    Column(Modifier.fillMaxSize().background(Color(0xE6000000)), Arrangement.Center, Alignment.CenterHorizontally) {
        Text("Berikutnya dalam ${state.countdown}", color = Color.White, fontSize = 12.sp)
        Text(target.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        LinearProgressIndicator({ (6 - state.countdown) / 5f }, Modifier.padding(12.dp).width(160.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton({ state.cancelNext() }) { Text("Batal", color = Color.White) }
            Button({ state.play(target, state.expanded) }) { Text("Putar sekarang") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSettings(state: AppState, onClose: () -> Unit) {
    ModalBottomSheet(onClose) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Kecepatan", fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach {
                    FilterChip(state.speed == it, { state.changeSpeed(it) }, { Text("${it}x") })
                }
            }
            Text("Timer tidur", Modifier.padding(top = 12.dp), fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 10, 15, 30, 45, 60).forEach {
                    FilterChip(state.sleepMinutes == it, { state.sleepAfter(it) }, { Text(if (it == 0) "Mati" else "$it menit") })
                }
            }
            ListItem({ Text("Ulangi video ini") }, trailingContent = { Switch(state.loop, { state.toggleLoop() }) })
            ListItem({ Text("Putar otomatis") }, trailingContent = { Switch(state.autoplay, { state.changeAutoplay(it) }) })
        }
    }
}
