package id.putarlokal.app

import android.text.format.DateUtils
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import android.view.LayoutInflater
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

fun duration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

fun fileSize(bytes: Long): String =
    if (bytes >= 1L shl 30) String.format(Locale.US, "%.1f GB", bytes / 1073741824.0)
    else String.format(Locale.US, "%.0f MB", bytes / 1048576.0)

fun info(state: AppState, v: Video): String {
    val age = DateUtils.getRelativeTimeSpanString(v.addedSec * 1000, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    val views = state.views(v.id)
    return listOfNotNull(v.folder, if (views > 0) "${views}x ditonton" else null, age.toString()).joinToString(" • ")
}

private val cache = object : LruCache<Long, Bitmap>(32 * 1024 * 1024) {
    override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
}

private fun thumbnail(context: Context, v: Video): Bitmap? = cache.get(v.id) ?: runCatching {
    val bmp = if (Build.VERSION.SDK_INT >= 29) {
        context.contentResolver.loadThumbnail(v.uri, Size(640, 640), null)
    } else {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, v.uri)
            r.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 640, 640)
        } finally {
            r.release()
        }
    }
    bmp?.also { cache.put(v.id, it) }
}.getOrNull()

@Composable
fun Thumb(v: Video, modifier: Modifier) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(null, v.id) {
        value = withContext(Dispatchers.IO) { thumbnail(context, v) }
    }
    Box(modifier.background(Color(0xFF23272B))) {
        bmp?.let { Image(it.asImageBitmap(), v.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** ExoPlayer KEDUA: tanpa suara dan tanpa audio focus, jadi player utama tidak terganggu. */
@Composable
fun Preview(v: Video, modifier: Modifier) {
    val context = LocalContext.current
    val preview = remember(v.id) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(MediaItem.fromUri(v.uri), if (v.durationMs > 30_000) v.durationMs / 10 else 0L)
            prepare()
            play()
        }
    }
    var ready by remember(v.id) { mutableStateOf(false) }
    DisposableEffect(preview) {
        preview.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                ready = true
            }
        })
        onDispose { preview.release() }
    }
    val fade by animateFloatAsState(if (ready) 1f else 0f, tween(250), label = "preview")
    Box(modifier.graphicsLayer { alpha = fade }) {
        key(v.id) {
            AndroidView(
                factory = {
                    (LayoutInflater.from(it).inflate(R.layout.preview_player, null) as PlayerView)
                        .apply { player = preview }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
        Icon(Icons.Default.VolumeOff, null, Modifier.align(Alignment.TopEnd).padding(8.dp), Color.White)
    }
}

/** Ketuk = putar. Tekan lama dan tahan = preview. Lepas = berhenti. */
@Composable
fun PreviewThumb(v: Video, progress: Float, modifier: Modifier, auto: Boolean = false, onClick: () -> Unit) {
    var previewing by remember(v.id) { mutableStateOf(false) }
    val click by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "tekan")
    val haptic = LocalHapticFeedback.current
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }.pointerInput(v.id) {
        detectTapGestures(
            onPress = {
                pressed = true
                tryAwaitRelease()
                pressed = false
                previewing = false
            },
            onLongPress = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                previewing = true
            },
            onTap = { click() }
        )
    }) {
        Thumb(v, Modifier.fillMaxSize())
        if (previewing || auto) Preview(v, Modifier.fillMaxSize())
        if (!previewing && !auto) Text(
            duration(v.durationMs), color = Color.White, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                .background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp)
        )
        if (progress > 0f) Box(
            Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(3.dp).background(Accent)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Menu(state: AppState, v: Video, tint: Color = Color.Unspecified) {
    var open by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val context = LocalContext.current
    IconButton(onClick = { open = true }) {
        Icon(Icons.Default.MoreVert, "Menu", tint = if (tint == Color.Unspecified) LocalContentColor.current else tint)
    }
    if (adding) PlaylistDialog(state, v) { adding = false }
    if (open) ModalBottomSheet({ open = false }) {
        @Composable
        fun Item(text: String, action: () -> Unit) {
            ListItem({ Text(text) }, Modifier.clickable { open = false; action() })
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Item("Putar berikutnya") { state.playNext(v) }
            Item("Tambahkan ke antrean") { state.enqueue(v) }
            Item(if (v.id in state.later) "Hapus dari Tonton nanti" else "Simpan ke Tonton nanti") { state.toggleLater(v.id) }
            Item("Simpan ke playlist") { adding = true }
            Item(if (v.id in state.liked) "Batal suka" else "Suka") { state.toggleLiked(v.id) }
            if (v.id in state.history) Item("Hapus dari riwayat") { state.removeHistory(v.id) }
            Item("Tidak tertarik (sembunyikan)") { state.hide(v) }
            Item("Bagikan") { share(context, v) }
        }
    }
}

@Composable
fun PlaylistDialog(state: AppState, v: Video, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Simpan ke playlist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                state.playlists.forEach { list ->
                    Row(Modifier.fillMaxWidth().clickable { state.toggleInPlaylist(list.name, v.id) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(v.id in list.ids, { state.toggleInPlaylist(list.name, v.id) })
                        Text(list.name)
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Playlist baru") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton({ state.createPlaylist(name, v.id); onClose() }) { Text("Selesai") }
        }
    )
}

fun share(context: Context, v: Video) {
    val send = Intent(Intent.ACTION_SEND).setType("video/*")
        .putExtra(Intent.EXTRA_STREAM, v.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Bagikan video"))
}

/** Kartu besar di Beranda. */
@Composable
fun BigCard(state: AppState, v: Video, auto: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        PreviewThumb(v, state.progress(v), Modifier.fillMaxWidth().aspectRatio(16f / 9f), auto) { state.play(v) }
        Row(Modifier.padding(start = 12.dp, top = 10.dp)) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF115E59)), Alignment.Center) {
                Text(v.folder.take(1).uppercase())
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(info(state, v), color = Color.Gray, fontSize = 12.sp)
            }
            Menu(state, v)
        }
    }
}

/** Baris ringkas untuk riwayat, pencarian, dan daftar berikutnya. */
@Composable
fun RowCard(state: AppState, v: Video) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
        PreviewThumb(
            v, state.progress(v),
            Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
        ) { state.play(v) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            Text(info(state, v), color = Color.Gray, fontSize = 12.sp, maxLines = 2)
        }
        Menu(state, v)
    }
}
