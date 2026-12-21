package app.rustplayer

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.media.MediaMetadataRetriever
import org.json.JSONArray
import org.json.JSONObject

object Core {
    init { System.loadLibrary("rustplayer_core") }
    external fun next(cur: Int, len: Int, forward: Boolean, shuffle: Boolean, repeat: Int, auto: Boolean, seed: Int): Int
}

data class Track(val uri: String, val title: String, val artist: String, val album: String, val ms: Long, val folder: String)

class Store(private val c: Context) {
    val prefs = c.getSharedPreferences("rustplayer", Context.MODE_PRIVATE)

    fun list(key: String): MutableList<String> {
        val a = JSONArray(prefs.getString(key, "[]"))
        return MutableList(a.length()) { a.getString(it) }
    }
    fun save(key: String, v: List<String>) = prefs.edit().putString(key, JSONArray(v).toString()).apply()

    fun playlists(): JSONObject = JSONObject(prefs.getString("playlists", "{}")!!)
    fun savePlaylists(o: JSONObject) = prefs.edit().putString("playlists", o.toString()).apply()

    fun describe(uri: String): Track {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(c, Uri.parse(uri))
            fun m(k: Int, d: String) = r.extractMetadata(k) ?: d
            Track(uri, m(MediaMetadataRetriever.METADATA_KEY_TITLE, Uri.parse(uri).lastPathSegment ?: "Unknown"),
                m(MediaMetadataRetriever.METADATA_KEY_ARTIST, "Unknown artist"),
                m(MediaMetadataRetriever.METADATA_KEY_ALBUM, ""),
                m(MediaMetadataRetriever.METADATA_KEY_DURATION, "0").toLong(), "Imported")
        } catch (e: Exception) { Track(uri, "Unreadable file", "", "", 0, "Imported") }
        finally { r.release() }
    }

    fun art(uri: String): ByteArray? {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(c, Uri.parse(uri)); r.embeddedPicture } catch (e: Exception) { null } finally { r.release() }
    }

    /** Device audio plus imported files. Call off the main thread. */
    fun scan(): List<Track> {
        val out = mutableListOf<Track>()
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val cols = arrayOf("_id", "title", "artist", "album", "duration", "_data")
        try {
            c.contentResolver.query(base, cols, "is_music != 0", null, null)?.use {
                while (it.moveToNext()) {
                    val path = it.getString(5) ?: ""
                    if (path.substringAfterLast('.').lowercase() !in listOf("mp3", "flac", "wav", "ogg")) continue
                    out.add(Track("$base/${it.getLong(0)}", it.getString(1) ?: "Unknown", it.getString(2) ?: "Unknown artist",
                        it.getString(3) ?: "", it.getLong(4), path.substringBeforeLast('/')))
                }
            }
        } catch (e: SecurityException) { /* Permission denied: imported files still work. */ }
        return out + list("imported").map { describe(it) }
    }
}
