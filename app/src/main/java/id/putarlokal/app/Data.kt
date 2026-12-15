package id.putarlokal.app

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

data class Video(
    val id: Long,
    val uri: Uri,
    val title: String,
    val folder: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val size: Long,
    val addedSec: Long,
) {
    /** Short = video tegak (tinggi > lebar) dengan durasi maksimal 3 menit. */
    val isShort get() = height > width && durationMs in 1..180_000
}

fun loadVideos(context: Context): List<Video> {
    val columns = mutableListOf(
        MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT,
        MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED,
    )
    if (Build.VERSION.SDK_INT >= 30) columns += MediaStore.MediaColumns.ORIENTATION

    val result = mutableListOf<Video>()
    context.contentResolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, columns.toTypedArray(),
        null, null, MediaStore.Video.Media.DATE_ADDED + " DESC"
    )?.use { c ->
        while (c.moveToNext()) {
            val id = c.getLong(0)
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
            var duration = c.getLong(3)
            var w = c.getInt(4)
            var h = c.getInt(5)
            var rotation = if (Build.VERSION.SDK_INT >= 30) c.getInt(8) else 0
            // Android lama (atau data kosong): baca langsung dari file.
            if (Build.VERSION.SDK_INT < 30 || w == 0 || h == 0 || duration == 0L) {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(context, uri)
                    fun meta(key: Int) = r.extractMetadata(key)?.toLongOrNull() ?: 0L
                    w = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
                    h = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
                    rotation = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt()
                    duration = meta(MediaMetadataRetriever.METADATA_KEY_DURATION)
                } catch (_: Exception) {
                } finally {
                    r.release()
                }
            }
            if (rotation == 90 || rotation == 270) w = h.also { h = w }
            result += Video(
                id, uri, (c.getString(1) ?: "Video").substringBeforeLast('.'),
                c.getString(2) ?: "Lainnya", duration, w, h, c.getLong(6), c.getLong(7)
            )
        }
    }
    return result
}

data class Playlist(val name: String, val ids: List<Long>)

/** Riwayat, posisi terakhir, suka, dan tonton nanti. Disimpan di HP. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("putarlokal", Context.MODE_PRIVATE)

    fun list(key: String): List<Long> =
        prefs.getString(key, "")!!.split(",").mapNotNull { it.toLongOrNull() }

    fun save(key: String, ids: List<Long>) {
        prefs.edit().putString(key, ids.joinToString(",")).apply()
    }

    fun text(key: String): String = prefs.getString(key, "")!!
    fun setText(key: String, value: String) = prefs.edit().putString(key, value).apply()
    fun flag(key: String, default: Boolean) = prefs.getBoolean(key, default)
    fun setFlag(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    fun number(key: String) = prefs.getLong(key, 0L)
    fun setNumber(key: String, value: Long) = prefs.edit().putLong(key, value).apply()

    fun playlists(): List<Playlist> = runCatching {
        val json = org.json.JSONObject(text("playlists").ifEmpty { "{}" })
        json.keys().asSequence().map { name ->
            val ids = json.getJSONArray(name)
            Playlist(name, List(ids.length()) { ids.getLong(it) })
        }.sortedBy { it.name.lowercase() }.toList()
    }.getOrDefault(emptyList())

    fun savePlaylists(all: List<Playlist>) {
        val json = org.json.JSONObject()
        all.forEach { json.put(it.name, org.json.JSONArray(it.ids)) }
        setText("playlists", json.toString())
    }

    fun position(id: Long) = prefs.getLong("pos_$id", 0L)

    fun setPosition(id: Long, ms: Long) {
        prefs.edit().putLong("pos_$id", ms).apply()
    }
}
