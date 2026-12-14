package id.putarlokal.app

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
fun Home(state: AppState) {
    var chip by rememberSaveable { mutableStateOf("Semua") }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var lastSeed by rememberSaveable { mutableLongStateOf(state.seed) }
    var showTop by remember { mutableStateOf(true) }
    val list = rememberLazyListState()
    BackHandler(searching && !state.expanded) { searching = false; query = "" }
    LaunchedEffect(state.seed) {
        if (lastSeed != state.seed) {
            lastSeed = state.seed
            list.scrollToItem(0)
            showTop = true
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
                    IconButton({ searching = false; query = "" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
                    TextField(query, { query = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Cari video") })
                } else {
                    Text("PutarLokal", Modifier.weight(1f).padding(start = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    IconButton({ state.reshuffle() }) { Icon(Icons.Default.Shuffle, "Acak") }
                    IconButton({ searching = true }) { Icon(Icons.Default.Search, "Cari") }
                }
            }
        }
        val folders = state.videos.map { it.folder }.distinct()
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("Semua", "Belum ditonton") + folders) {
                FilterChip(chip == it, { chip = it }, { Text(it) })
            }
        }
        val shown = state.feed.filter {
            if (searching && query.isNotBlank()) it.title.contains(query, true)
            else !it.isShort && when (chip) {
                "Semua" -> true
                "Belum ditonton" -> it.id !in state.history
                else -> it.folder == chip
            }
        }
        PullToRefreshBox(state.loading && state.videos.isNotEmpty(), { state.reshuffle() }, Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), list) {
                if (state.loading && state.videos.isEmpty()) items(4) { Skeleton() }
                else if (shown.isEmpty()) item { Empty("Tidak ada video.") }
                items(shown, key = { it.id }) {
                    Box(Modifier.animateItem()) {
                        if (searching) RowCard(state, it) else BigCard(state, it)
                    }
                }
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
private fun VideoList(state: AppState, title: String, list: List<Video>, onBack: (() -> Unit)?, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") }
            Text(title, Modifier.weight(1f).padding(start = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            action?.invoke()
        }
        LazyColumn {
            if (list.isEmpty()) item { Empty("Masih kosong.") }
            items(list, key = { it.id }) { RowCard(state, it) }
        }
    }
}

@Composable
fun History(state: AppState) {
    VideoList(state, "Riwayat", state.pick(state.history), null) {
        TextButton({ state.clearHistory() }) { Text("Hapus semua") }
    }
}

@Composable
fun Library(state: AppState) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(open != null && !state.expanded) { open = null }
    val folders = state.videos.groupBy { it.folder }
    val selected = open
    if (selected != null) {
        val list = when (selected) {
            "Disukai" -> state.pick(state.liked)
            "Tonton nanti" -> state.pick(state.later)
            else -> folders[selected.removePrefix("folder:")].orEmpty()
        }
        VideoList(state, selected.removePrefix("folder:"), list, { open = null })
        return
    }
    @Composable
    fun Entry(label: String, count: Int, key: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
        ListItem(
            headlineContent = { Text(label) },
            supportingContent = { Text("$count video") },
            leadingContent = { Icon(icon, null) },
            modifier = Modifier.clickable { open = key }
        )
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item { Text("Koleksi", Modifier.padding(16.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
        item { Entry("Tonton nanti", state.pick(state.later).size, "Tonton nanti", Icons.Default.Schedule) }
        item { Entry("Disukai", state.pick(state.liked).size, "Disukai", Icons.Default.ThumbUp) }
        item { Text("Folder di HP", Modifier.padding(16.dp), fontWeight = FontWeight.Bold) }
        items(folders.keys.toList()) { Entry(it, folders[it]!!.size, "folder:$it", Icons.Default.Folder) }
    }
}

