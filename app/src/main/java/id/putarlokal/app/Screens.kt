package id.putarlokal.app

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun AppState.pick(ids: List<Long>): List<Video> {
    val byId = videos.associateBy { it.id }
    return ids.mapNotNull { byId[it] }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { Text(text) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Home(state: AppState, onOpenClip: (Long) -> Unit) {
    var chip by rememberSaveable { mutableStateOf("Semua") }
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var lastSeed by rememberSaveable { mutableLongStateOf(state.seed) }
    var showTop by remember { mutableStateOf(true) }
    var autoId by remember { mutableStateOf<Long?>(null) }
    val list = rememberLazyListState()
    fun closeSearch() { searching = false; submitted = false; query = "" }
    fun search(text: String) { query = text; submitted = true; state.addSearch(text) }
    BackHandler(searching && !state.expanded) { closeSearch() }
    LaunchedEffect(state.seed) {
        if (lastSeed != state.seed) {
            lastSeed = state.seed
            list.scrollToItem(0)
            showTop = true
        }
    }
    // Preview otomatis (ExoPlayer kedua) saat guliran berhenti.
    LaunchedEffect(list.isScrollInProgress, chip, state.videos.size) {
        autoId = null
        if (!list.isScrollInProgress) {
            delay(1200)
            autoId = list.layoutInfo.visibleItemsInfo
                .firstOrNull { it.key is Long && it.offset >= -it.size / 4 }?.key as? Long
        }
    }
    val scroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -8) showTop = false else if (available.y > 8) showTop = true
                return Offset.Zero
            }
        }
    }

    Column(Modifier.nestedScroll(scroll)) {
        AnimatedVisibility(showTop || searching) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (searching) {
                    IconButton({ closeSearch() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
                    TextField(
                        query, { query = it; submitted = false }, Modifier.weight(1f), singleLine = true,
                        placeholder = { Text("Cari video") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search(query) })
                    )
                    if (query.isNotEmpty()) IconButton({ query = ""; submitted = false }) { Icon(Icons.Default.Close, "Hapus") }
                } else {
                    Text("PutarLokal", Modifier.weight(1f).padding(start = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    IconButton({ state.reshuffle() }) { Icon(Icons.Default.Shuffle, "Acak") }
                    IconButton({ searching = true }) { Icon(Icons.Default.Search, "Cari") }
                }
            }
        }
        if (searching) {
            if (submitted) {
                val found = state.feed.filter { it.title.contains(query, true) || it.folder.contains(query, true) }
                LazyColumn(Modifier.fillMaxSize()) {
                    if (found.isEmpty()) item { Empty("Tidak ditemukan.") }
                    items(found, key = { it.id }) { BigCard(state, it) }
                }
            } else {
                val past = state.searches.filter { it.contains(query, true) }
                val titles = if (query.isBlank()) emptyList() else
                    state.feed.filter { it.title.contains(query, true) }.map { it.title }.distinct().take(8)
                LazyColumn(Modifier.fillMaxSize()) {
                    items(past) { text ->
                        ListItem({ Text(text) }, Modifier.clickable { search(text) },
                            leadingContent = { Icon(Icons.Default.History, null) },
                            trailingContent = { IconButton({ state.removeSearch(text) }) { Icon(Icons.Default.Close, "Hapus") } })
                    }
                    items(titles - past.toSet()) { text ->
                        ListItem({ Text(text, maxLines = 1) }, Modifier.clickable { search(text) },
                            leadingContent = { Icon(Icons.Default.Search, null) })
                    }
                }
            }
            return@Column
        }
        val folders = state.videos.map { it.folder }.distinct()
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("Semua", "Belum ditonton", "Lanjutkan") + folders) {
                FilterChip(chip == it, { chip = it }, { Text(it) })
            }
        }
        val shown = state.feed.filter {
            !it.isShort && when (chip) {
                "Semua" -> true
                "Belum ditonton" -> it.id !in state.history
                "Lanjutkan" -> it.id in state.history && state.progress(it) in 0.02f..0.95f
                else -> it.folder == chip
            }
        }
        val clips = if (chip == "Semua") state.feed.filter { it.isShort }.take(12) else emptyList()
        PullToRefreshBox(state.loading && state.videos.isNotEmpty(), { state.reshuffle() }, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), list) {
                if (state.loading && state.videos.isEmpty()) items(4) { Skeleton() }
                else if (shown.isEmpty() && clips.isEmpty()) item { Empty("Tidak ada video.") }
                val card: @Composable (Video) -> Unit = {
                    BigCard(state, it, state.feedPreview && state.foreground && !state.expanded && autoId == it.id)
                }
                items(shown.take(2), key = { it.id }) { Box(Modifier.animateItem()) { card(it) } }
                if (clips.isNotEmpty()) item(key = "rak-klip") { ClipShelf(clips, onOpenClip) }
                items(shown.drop(2), key = { it.id }) { Box(Modifier.animateItem()) { card(it) } }
            }
        }
    }
}

@Composable
private fun ClipShelf(clips: List<Video>, onOpen: (Long) -> Unit) {
    Column(Modifier.padding(bottom = 16.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Bolt, null, tint = Accent)
            Text(" Klip", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(clips, key = { it.id }) { v ->
                PreviewThumb(v, 0f, Modifier.width(150.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(12.dp))) { onOpen(v.id) }
            }
        }
    }
}

@Composable
private fun Skeleton() {
    val shine by rememberInfiniteTransition(label = "kilau").animateFloat(
        0.3f, 0.8f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "kilau")
    val box = Modifier.graphicsLayer { alpha = shine }.background(Color(0xFF2A2F34), RoundedCornerShape(6.dp))
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).then(box))
        Box(Modifier.padding(12.dp).fillMaxWidth(0.8f).height(16.dp).then(box))
        Box(Modifier.padding(start = 12.dp).fillMaxWidth(0.5f).height(12.dp).then(box))
    }
}

@Composable
private fun TopTitle(title: String, onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
        Text(title, Modifier.weight(1f).padding(start = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        action?.invoke()
    }
}

/** Seperti daftar langganan: tiap folder di HP menjadi satu "saluran". */
@Composable
fun Folders(state: AppState) {
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf("Terbaru") }
    BackHandler(folder != null && !state.expanded) { folder = null }
    val visible = state.videos.filter { it.id !in state.hidden }
    val names = visible.map { it.folder }.distinct()
    val base = visible.filter { folder == null || it.folder == folder }
    val list = when (sort) {
        "Terlama" -> base.sortedBy { it.addedSec }
        "Terpanjang" -> base.sortedByDescending { it.durationMs }
        "Terbesar" -> base.sortedByDescending { it.size }
        else -> base.sortedByDescending { it.addedSec }
    }
    Column(Modifier.fillMaxSize()) {
        TopTitle(folder ?: "Folder", if (folder != null) ({ folder = null }) else null) {
            list.firstOrNull()?.let { first ->
                TextButton({
                    state.play(first)
                    list.drop(1).take(100).forEach { state.enqueue(it) }
                }) { Text("Putar semua") }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(names) { name ->
                Column(Modifier.width(68.dp).clickable { folder = if (folder == name) null else name }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(if (folder == name) Accent else Color(0xFF115E59)), Alignment.Center) {
                        Text(name.take(1).uppercase(), fontSize = 22.sp)
                    }
                    Text(name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("Terbaru", "Terlama", "Terpanjang", "Terbesar")) {
                FilterChip(sort == it, { sort = it }, { Text(it) })
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (list.isEmpty()) item { Empty("Tidak ada video.") }
            items(list, key = { it.id }) { BigCard(state, it) }
        }
    }
}

@Composable
fun You(state: AppState) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(open != null && !state.expanded) { open = null }
    val page = open
    if (page != null) {
        val playlist = state.playlists.find { "p:" + it.name == page }
        when {
            page == "riwayat" -> HistoryPage(state) { open = null }
            page == "suka" -> VideoList(state, "Disukai", state.pick(state.liked), { open = null })
            page == "nanti" -> VideoList(state, "Tonton nanti", state.pick(state.later), { open = null })
            page == "tersembunyi" -> Column {
                TopTitle("Video tersembunyi", { open = null })
                LazyColumn {
                    items(state.pick(state.hidden), key = { it.id }) { v ->
                        ListItem({ Text(v.title, maxLines = 2) }, trailingContent = { TextButton({ state.unhide(v.id) }) { Text("Tampilkan") } })
                    }
                }
            }
            playlist != null -> VideoList(state, playlist.name, state.pick(playlist.ids), { open = null }) {
                TextButton({ state.deletePlaylist(playlist.name); open = null }) { Text("Hapus playlist") }
            }
            else -> open = null
        }
        return
    }
    @Composable
    fun Entry(label: String, detail: String, icon: androidx.compose.ui.graphics.vector.ImageVector, key: String) {
        ListItem({ Text(label) }, Modifier.clickable { open = key },
            supportingContent = { Text(detail) }, leadingContent = { Icon(icon, null) })
    }
    val recent = state.pick(state.history).take(10)
    LazyColumn(Modifier.fillMaxSize()) {
        item { TopTitle("Anda") }
        item {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Riwayat", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                TextButton({ open = "riwayat" }) { Text("Lihat semua") }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recent, key = { it.id }) { v ->
                    Column(Modifier.width(150.dp)) {
                        PreviewThumb(v, state.progress(v), Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) { state.play(v) }
                        Text(v.title, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item { Entry("Tonton nanti", "${state.pick(state.later).size} video", Icons.Default.Schedule, "nanti") }
        item { Entry("Disukai", "${state.pick(state.liked).size} video", Icons.Default.ThumbUp, "suka") }
        items(state.playlists, key = { "p:" + it.name }) {
            Entry(it.name, "Playlist • ${state.pick(it.ids).size} video", Icons.Default.PlaylistPlay, "p:" + it.name)
        }
        item { Entry("Video tersembunyi", "${state.pick(state.hidden).size} video", Icons.Default.VisibilityOff, "tersembunyi") }
        item {
            HorizontalDivider()
            ListItem({ Text("Putar otomatis video berikutnya") }, trailingContent = { Switch(state.autoplay, { state.changeAutoplay(it) }) })
            ListItem({ Text("Preview otomatis di Beranda") }, trailingContent = { Switch(state.feedPreview, { state.changeFeedPreview(it) }) })
            val total = state.videos.sumOf { it.size }
            ListItem({ Text("Penyimpanan video") }, supportingContent = { Text("${state.videos.size} video • ${fileSize(total)}") })
        }
    }
}

@Composable
private fun HistoryPage(state: AppState, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val today = java.time.LocalDate.now()
    val groups = state.pick(state.history).filter { it.title.contains(query, true) }.groupBy {
        val day = java.time.Instant.ofEpochMilli(state.watchedAt(it.id)).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        when (day) {
            today -> "Hari ini"
            today.minusDays(1) -> "Kemarin"
            else -> "Sebelumnya"
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopTitle("Riwayat", onBack) { TextButton({ state.clearHistory() }) { Text("Hapus semua") } }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true,
            placeholder = { Text("Cari di riwayat") })
        LazyColumn {
            if (groups.isEmpty()) item { Empty("Masih kosong.") }
            groups.forEach { (label, videos) ->
                item { Text(label, Modifier.padding(12.dp), fontWeight = FontWeight.Bold) }
                items(videos, key = { it.id }) { RowCard(state, it) }
            }
        }
    }
}

@Composable
private fun VideoList(state: AppState, title: String, list: List<Video>, onBack: () -> Unit, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxSize()) {
        TopTitle(title, onBack, action)
        list.firstOrNull()?.let { first ->
            Button({
                state.play(first)
                list.drop(1).forEach { state.enqueue(it) }
            }, Modifier.padding(horizontal = 12.dp).fillMaxWidth()) { Text("Putar semua") }
        }
        LazyColumn {
            if (list.isEmpty()) item { Empty("Masih kosong.") }
            items(list, key = { it.id }) { RowCard(state, it) }
        }
    }
}
