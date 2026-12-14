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
    val feed by derivedStateOf {
        videos.sortedBy {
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
                    next(v)?.let { play(it, expanded) }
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

    fun play(v: Video, expand: Boolean = true) {
        savePosition()
        current = v
        expanded = expand
        player.setPlaybackSpeed(speed)
        player.repeatMode = if (v.isShort) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        val saved = if (v.isShort) 0L else store.position(v.id)
        val start = if (saved < v.durationMs - 3000) saved else 0L
        player.setMediaItem(MediaItem.fromUri(v.uri), start)
        player.prepare()
        player.play()
        history = (listOf(v.id) + history.filter { it != v.id }).take(200)
        store.save("history", history)
    }

    fun close() {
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
