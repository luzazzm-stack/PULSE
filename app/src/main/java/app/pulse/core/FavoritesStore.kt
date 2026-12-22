package app.pulse.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import java.io.File

/** Liked tracks (by watch URL), persisted to filesDir/favorites.json. */
object FavoritesStore {

    private val _liked = MutableStateFlow<Set<String>>(emptySet())
    val liked: StateFlow<Set<String>> = _liked.asStateFlow()

    private var loaded = false
    private lateinit var file: File

    fun init(context: Context) {
        if (loaded) return
        file = File(context.filesDir, "favorites.json")
        _liked.value = file.readOrSetAside(
            { e, aside -> Log.e("PULSE", "favorites.json unreadable — kept as ${aside.name}", e) }, ::parse,
        ) ?: emptySet()
        loaded = true
    }

    fun toggle(url: String) {
        _liked.update { if (url in it) it - url else it + url }
        persist()
    }

    /** Idempotent add/remove — used to reconcile the local store with the YouTube ACCOUNT's like
     *  state (toggle() would flip the wrong way when local and account already agree). No-ops skip
     *  the disk write. */
    fun add(url: String) {
        if (url in _liked.value) return
        _liked.update { it + url }
        persist()
    }

    fun remove(url: String) {
        if (url !in _liked.value) return
        _liked.update { it - url }
        persist()
    }

    @Synchronized
    private fun persist() {
        runCatching { file.writeTextAtomically(JSONArray(_liked.value.toList()).toString()) }
            .onFailure { e -> Log.e("PULSE", "likes save failed", e) }
    }

    private fun parse(json: String): Set<String> {
        val a = JSONArray(json)
        return (0 until a.length()).map { a.getString(it) }.toSet()
    }
}
