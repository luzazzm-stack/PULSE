package app.pulse.core

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Immutable
data class Played(val track: StreamItem, val at: Long, val count: Int)

/** [track] goes on top with one more play. Playing on (a seek, a resume) is not a new play: the top entry stays as it is. */
fun List<Played>.withPlay(track: StreamItem, now: Long, limit: Int): List<Played> {
    if (firstOrNull()?.track?.url == track.url) return this
    val before = firstOrNull { it.track.url == track.url }
    return (listOf(Played(track, now, (before?.count ?: 0) + 1)) + filterNot { it.track.url == track.url }).take(limit)
}

/** Songs played at least twice, the most played first. */
fun List<Played>.mostPlayed(): List<Played> = filter { it.count > 1 }.sortedWith(compareByDescending<Played> { it.count }.thenByDescending { it.at })

/** What was played, newest first, in filesDir/history.json. */
object HistoryStore {
    private const val LIMIT = 300

    private val _played = MutableStateFlow<List<Played>>(emptyList())
    val played = _played.asStateFlow()
    private val io = CoroutineScope(Dispatchers.IO)
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.filesDir, "history.json")
        _played.value = f.readOrSetAside(
            { e, aside -> Log.e("PULSE", "history.json unreadable — kept as ${aside.name}", e) }, ::parse,
        ) ?: emptyList()
        file = f
    }

    fun record(track: StreamItem) {
        val before = _played.value
        _played.update { it.withPlay(track, System.currentTimeMillis(), LIMIT) }
        if (_played.value !== before) io.launch { save() }
    }

    fun clear() {
        _played.value = emptyList()
        io.launch { save() }
    }

    @Synchronized
    private fun save() {
        val arr = JSONArray()
        _played.value.forEach { p -> arr.put(p.track.toJson().put("at", p.at).put("n", p.count)) }
        runCatching { file?.writeTextAtomically(arr.toString()) }.onFailure { e -> Log.e("PULSE", "history save failed", e) }
    }

    private fun parse(json: String): List<Played> {
        val a = JSONArray(json)
        return (0 until a.length()).map { i -> a.getJSONObject(i).let { Played(streamItemOf(it), it.optLong("at"), it.optInt("n", 1)) } }
    }
}

fun StreamItem.toJson(): JSONObject = JSONObject()
    .put("url", url).put("title", title).put("uploader", uploader).put("dur", durationSec).put("thumb", thumbnailUrl ?: JSONObject.NULL)

fun streamItemOf(o: JSONObject) = StreamItem(
    url = o.getString("url"), title = o.getString("title"), uploader = o.getString("uploader"),
    durationSec = o.optLong("dur", 0), thumbnailUrl = if (o.isNull("thumb")) null else o.optString("thumb"),
)
