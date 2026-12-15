package id.putarlokal.app

import androidx.compose.runtime.derivedStateOf
import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppState(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)

    var videos by mutableStateOf(listOf<Video>())
        private set
    var loading by mutableStateOf(false)
        private set
    /** Angka acak penentu urutan Beranda dan Klip. */
    var seed by mutableStateOf(System.nanoTime())
        private set
    var hidden by mutableStateOf(store.list("hidden"))
        private set
    val feed by derivedStateOf {
        videos.filter { it.id !in hidden }.sortedBy {
            val x = (it.id xor seed) * -0x61c8864680b583ebL
            (x xor (x ushr 31)) * -0x40a7b892e31b1a47L
        }
    }
    var fullscreen by mutableStateOf(false)
    var speed by mutableStateOf(1f)
        private set
    var current by mutableStateOf<Video?>(null)
        private set
    var expanded by mutableStateOf(false)
    var playing by mutableStateOf(false)
        private set

    var history by mutableStateOf(store.list("history"))
        private set
    var liked by mutableStateOf(store.list("liked"))
        private set
    var later by mutableStateOf(store.list("later"))
        private set

    var playlists by mutableStateOf(store.playlists())
        private set
    var queue by mutableStateOf(listOf<Long>())
        private set
    var searches by mutableStateOf(store.text("searches").split("\n").filter { it.isNotBlank() })
        private set
    var autoplay by mutableStateOf(store.flag("autoplay", true))
        private set
    var feedPreview by mutableStateOf(store.flag("feedPreview", true))
        private set
    var loop by mutableStateOf(false)
        private set
    var sleepMinutes by mutableStateOf(0)
        private set
    var upNext by mutableStateOf<Video?>(null)
        private set
    var countdown by mutableStateOf(0)
        private set
    var inPip by mutableStateOf(false)
    var foreground by mutableStateOf(true)
    var zoom by mutableStateOf(false)
    var locked by mutableStateOf(false)
    var clipStart by mutableStateOf<Long?>(null)
    var justHidden by mutableStateOf<Video?>(null)
    private var countdownJob: Job? = null
    private var sleepJob: Job? = null

    /** ExoPlayer UTAMA. Player preview dibuat terpisah di UI. */
    val player: ExoPlayer = ExoPlayer.Builder(app)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true
        )
        .setHandleAudioBecomingNoisy(true)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (!isPlaying) savePosition()
            }

            override fun onPlaybackStateChanged(state: Int) {
                val v = current ?: return
                if (state == Player.STATE_ENDED && !v.isShort) {
                    store.setPosition(v.id, 0)
                    finished(v)
                }
            }
        })
        viewModelScope.launch {
            while (true) {
                delay(3000)
                if (player.isPlaying) savePosition()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            loading = true
            videos = withContext(Dispatchers.IO) {
                runCatching { loadVideos(getApplication()) }.getOrDefault(emptyList())
            }
            loading = false
        }
    }

    fun next(v: Video) = step(v, 1)

    fun previous(v: Video) = step(v, -1)

    private fun step(v: Video, by: Int): Video? {
        val longs = feed.filter { !it.isShort }
        val i = longs.indexOfFirst { it.id == v.id }
        return if (longs.size > 1) longs[(i + by + longs.size) % longs.size] else null
    }

    fun reshuffle() {
        seed = System.nanoTime()
        refresh()
    }

    fun changeSpeed(value: Float) {
        speed = value
        player.setPlaybackSpeed(value)
    }

    private fun finished(v: Video) {
        val queued = queue.firstNotNullOfOrNull { id -> videos.find { it.id == id } }
        if (queued != null) {
            queue = queue - queued.id
            play(queued, expanded)
            return
        }
        if (!autoplay) return
        val target = next(v) ?: return
        upNext = target
        countdownJob = viewModelScope.launch {
            for (i in 5 downTo 1) {
                countdown = i
                delay(1000)
            }
            if (foreground || inPip) play(target, expanded)
        }
    }

    fun cancelNext() {
        countdownJob?.cancel()
        upNext = null
    }

    fun toggleLoop() {
        loop = !loop
        if (current?.isShort == false) {
            player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        }
    }

    fun changeAutoplay(value: Boolean) {
        autoplay = value
        store.setFlag("autoplay", value)
    }

    fun changeFeedPreview(value: Boolean) {
        feedPreview = value
        store.setFlag("feedPreview", value)
    }

    fun sleepAfter(minutes: Int) {
        sleepJob?.cancel()
        sleepMinutes = minutes
        if (minutes > 0) sleepJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            cancelNext()
            player.pause()
            sleepMinutes = 0
        }
    }

    fun playNext(v: Video) {
        if (current == null) play(v) else queue = listOf(v.id) + (queue - v.id)
    }

    fun enqueue(v: Video) {
        if (current == null) play(v) else queue = (queue - v.id) + v.id
    }

    fun dequeue(id: Long) {
        queue = queue - id
    }

    fun hide(v: Video) {
        hidden = listOf(v.id) + (hidden - v.id)
        store.save("hidden", hidden)
        justHidden = v
    }

    fun unhide(id: Long) {
        hidden = hidden - id
        store.save("hidden", hidden)
    }

    fun createPlaylist(name: String, id: Long) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        if (playlists.none { it.name == clean }) {
            playlists = (playlists + Playlist(clean, listOf(id))).sortedBy { it.name.lowercase() }
            store.savePlaylists(playlists)
        }
    }

    fun toggleInPlaylist(name: String, id: Long) {
        playlists = playlists.map {
            if (it.name != name) it else it.copy(ids = if (id in it.ids) it.ids - id else it.ids + id)
        }
        store.savePlaylists(playlists)
    }

    fun deletePlaylist(name: String) {
        playlists = playlists.filter { it.name != name }
        store.savePlaylists(playlists)
    }

    fun addSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        searches = (listOf(clean) + (searches - clean)).take(20)
        store.setText("searches", searches.joinToString("\n"))
    }

    fun removeSearch(query: String) {
        searches = searches - query
        store.setText("searches", searches.joinToString("\n"))
    }

    fun removeHistory(id: Long) {
        history = history - id
        store.save("history", history)
    }

    fun views(id: Long) = store.number("views_$id")

    fun watchedAt(id: Long) = store.number("at_$id")

    fun play(v: Video, expand: Boolean = true) {
        cancelNext()
        savePosition()
        queue = queue - v.id
        store.setNumber("views_${v.id}", views(v.id) + 1)
        store.setNumber("at_${v.id}", System.currentTimeMillis())
        current = v
        expanded = expand
        player.setPlaybackSpeed(speed)
        player.repeatMode = if (v.isShort || loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        val saved = if (v.isShort) 0L else store.position(v.id)
        val start = if (saved < v.durationMs - 3000) saved else 0L
        player.setMediaItem(MediaItem.fromUri(v.uri), start)
        player.prepare()
        player.play()
        history = (listOf(v.id) + history.filter { it != v.id }).take(200)
        store.save("history", history)
    }

    fun close() {
        cancelNext()
        queue = emptyList()
        locked = false
        savePosition()
        player.stop()
        player.clearMediaItems()
        current = null
        expanded = false
        fullscreen = false
    }

    fun toggle() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun progress(v: Video): Float =
        if (v.durationMs <= 0) 0f else (store.position(v.id).toFloat() / v.durationMs).coerceIn(0f, 1f)

    fun toggleLiked(id: Long) {
        liked = if (id in liked) liked - id else listOf(id) + liked
        store.save("liked", liked)
    }

    fun toggleLater(id: Long) {
        later = if (id in later) later - id else listOf(id) + later
        store.save("later", later)
    }

    fun clearHistory() {
        history = emptyList()
        store.save("history", history)
    }

    private fun savePosition() {
        val v = current ?: return
        if (player.mediaItemCount > 0 && !v.isShort && player.playbackState != Player.STATE_ENDED) {
            store.setPosition(v.id, player.currentPosition)
        }
    }

    override fun onCleared() {
        savePosition()
        player.release()
    }
}
