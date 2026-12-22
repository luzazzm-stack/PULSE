package app.pulse.core

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

@Immutable
data class Playlist(val id: String, val name: String, val tracks: List<StreamItem>)

/** Local, user-created playlists persisted to filesDir/playlists.json. */
object PlaylistStore {

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private var loaded = false
    private lateinit var storeFile: File

    fun init(context: Context) {
        if (loaded) return
        storeFile = File(context.filesDir, "playlists.json")
        _playlists.value = storeFile.readOrSetAside(
            { e, aside -> Log.e("PULSE", "playlists.json unreadable — kept as ${aside.name}", e) }, ::parse,
        ) ?: emptyList()
        loaded = true
    }

    fun create(name: String): String {
        val id = UUID.randomUUID().toString()
        _playlists.update { it + Playlist(id, name.ifBlank { "New playlist" }, emptyList()) }
        persist()
        return id
    }

    fun addTrack(playlistId: String, track: StreamItem) {
        _playlists.update { list ->
            list.map { p ->
                if (p.id == playlistId && p.tracks.none { it.url == track.url }) p.copy(tracks = p.tracks + track) else p
            }
        }
        persist()
    }

    fun rename(playlistId: String, name: String) {
        if (name.isNotBlank()) edit(playlistId) { it.copy(name = name.trim()) }
    }

    fun removeTrack(playlistId: String, url: String) = edit(playlistId) { p -> p.copy(tracks = p.tracks.filterNot { it.url == url }) }

    fun moveTrack(playlistId: String, from: Int, to: Int) = edit(playlistId) { p ->
        if (from in p.tracks.indices && to in p.tracks.indices) p.copy(tracks = p.tracks.moving(from, to)) else p
    }

    private fun edit(playlistId: String, change: (Playlist) -> Playlist) {
        _playlists.update { list -> list.map { if (it.id == playlistId) change(it) else it } }
        persist()
    }

    fun delete(playlistId: String) {
        _playlists.update { list -> list.filterNot { it.id == playlistId } }
        persist()
    }

    @Synchronized
    private fun persist() {
        val arr = JSONArray()
        _playlists.value.forEach { p ->
            val tracks = JSONArray()
            p.tracks.forEach { tracks.put(it.toJson()) }
            arr.put(JSONObject().apply { put("id", p.id); put("name", p.name); put("tracks", tracks) })
        }
        runCatching { storeFile.writeTextAtomically(arr.toString()) }
            .onFailure { e -> Log.e("PULSE", "playlists save failed", e) }
    }

    private fun parse(json: String): List<Playlist> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            val tArr = p.optJSONArray("tracks") ?: JSONArray()
            val tracks = (0 until tArr.length()).map { j -> streamItemOf(tArr.getJSONObject(j)) }
            Playlist(p.getString("id"), p.getString("name"), tracks)
        }
    }
}
