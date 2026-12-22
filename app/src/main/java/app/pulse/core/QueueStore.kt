package app.pulse.core

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The queue as it was left. */
data class SavedQueue(
    val items: List<StreamItem>, val order: List<Int>, val pos: Int, val shuffle: Boolean, val repeat: Int, val source: String, val atMs: Long = 0,
) {
    fun toJson(): String = JSONObject()
        .put("items", JSONArray().also { a -> items.forEach { a.put(it.toJson()) } })
        .put("order", JSONArray(order)).put("pos", pos).put("shuffle", shuffle).put("repeat", repeat).put("source", source).toString()

    companion object {
        /** Null when there is nothing to go on with. An order that doesn't fit the songs is replaced by the plain one. */
        fun parse(json: String): SavedQueue? {
            val o = JSONObject(json)
            val a = o.getJSONArray("items")
            val items = (0 until a.length()).map { streamItemOf(a.getJSONObject(it)) }
            if (items.isEmpty()) return null
            val saved = o.optJSONArray("order")?.let { r -> (0 until r.length()).map { r.optInt(it, -1) } }.orEmpty()
            val fits = saved.sorted() == items.indices.toList()
            return SavedQueue(
                items, if (fits) saved else items.indices.toList(), o.optInt("pos").coerceIn(items.indices),
                fits && o.optBoolean("shuffle"), o.optInt("repeat").coerceIn(0, 2), o.optString("source", "Emma"),
            )
        }
    }
}

/** Keeps the queue in two files: the songs, written when they change, and the place in the current one, written often. */
class QueueStore(context: Context) {
    private val songs = File(context.filesDir, "queue.json")
    private val place = File(context.filesDir, "queue_at.json")

    @Synchronized fun save(q: SavedQueue) = write(songs, q.toJson())
    @Synchronized fun savePlace(url: String, atMs: Long) = write(place, JSONObject().put("url", url).put("at", atMs).toString())

    fun load(): SavedQueue? = runCatching {
        if (!songs.exists()) return null
        val q = SavedQueue.parse(songs.readText()) ?: return null
        val at = runCatching { JSONObject(place.readText()) }.getOrNull()
        if (at?.optString("url") == q.items[q.order[q.pos]].url) q.copy(atMs = at.optLong("at")) else q
    }.onFailure { Log.e("PULSE", "saved queue unreadable", it) }.getOrNull()

    private fun write(f: File, text: String) { runCatching { f.writeTextAtomically(text) }.onFailure { Log.e("PULSE", "queue save failed", it) } }
}
