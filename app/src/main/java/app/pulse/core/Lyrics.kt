package app.pulse.core

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class LyricLine(val atMs: Long, val text: String)

/** [lines] when the words come with their times, else just [plain] text. */
data class Lyrics(val lines: List<LyricLine>, val plain: String?)

private val STAMP = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

/** "[01:23.45] words" per line; one line can carry several times. Lines without a time are left out. */
fun parseLrc(lrc: String): List<LyricLine> = lrc.lineSequence().flatMap { raw ->
    val line = raw.trim()
    val stamps = generateSequence(STAMP.matchAt(line, 0)) { STAMP.matchAt(line, it.range.last + 1) }.toList()
    val text = if (stamps.isEmpty()) "" else line.substring(stamps.last().range.last + 1).trim()
    stamps.asSequence().map { m ->
        val (min, sec, frac) = m.destructured
        LyricLine(min.toLong() * 60_000 + sec.toLong() * 1000 + (if (frac.isEmpty()) 0 else frac.padEnd(3, '0').toLong()), text)
    }
}.sortedBy { it.atMs }.toList()

/** The line being sung at [ms], -1 before the first. */
fun List<LyricLine>.lineAt(ms: Long): Int = binarySearchBy(ms) { it.atMs }.let { i ->
    var at = if (i >= 0) i else -i - 2
    while (at in 0 until lastIndex && this[at + 1].atMs <= ms) at++
    at
}

private val NOISE = Regex("""\s*[(\[][^)\]]*\b(official|video|audio|lyrics?|lyrical|visuali[sz]er|remaster(ed)?|hd|4k|feat\.?|ft\.?|full song)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

/** A video's title down to the song's name, as a lyrics library would list it. */
fun songName(title: String): String =
    title.replace(NOISE, "").substringBefore(" | ").replace(Regex("""\s+-\s+(lyrical|official|video|audio)\b.*""", RegexOption.IGNORE_CASE), "").trim().ifEmpty { title }

fun firstArtist(byline: String): String? = artistOf(byline)?.split(",", " & ", " feat", " ft.", " x ")?.first()?.trim()?.ifEmpty { null }

/** Lyrics from LRCLIB, an open library of timed lyrics, else the plain ones YouTube Music has. Call off the main thread. */
object LyricsFinder {
    private val http = OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    private val found = object : LinkedHashMap<String, Lyrics>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lyrics>) = size > 40
    }

    fun find(track: StreamItem, durationSec: Long, videoId: String?): Lyrics? {
        synchronized(found) { found[track.url] }?.let { return it }
        val name = songName(track.title); val artist = firstArtist(track.uploader)
        val hits = search("track_name" to name, "artist_name" to artist).ifEmpty { search("q" to listOfNotNull(name, artist).joinToString(" ")) }
        // Times only fit the same recording, so its length has to match.
        val timed = hits.filter { durationSec > 0 && abs(it.optDouble("duration", 0.0) - durationSec) <= 4 }
            .sortedBy { abs(it.optDouble("duration", 0.0) - durationSec) }
            .firstNotNullOfOrNull { h -> parseLrc(h.text("syncedLyrics").orEmpty()).takeIf { it.size > 3 } }
        val result = if (timed != null) Lyrics(timed, null) else {
            val plain = videoId?.let { runCatching { YtMusic.lyrics(it) }.getOrNull() }
                ?: hits.takeIf { artist != null }?.firstNotNullOfOrNull { it.text("plainLyrics") }
            plain?.let { Lyrics(emptyList(), it) }
        }
        return result?.also { synchronized(found) { found[track.url] = it } }
    }

    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifBlank { null }

    private fun search(vararg query: Pair<String, String?>): List<JSONObject> = runCatching {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder().apply { query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v) } }.build()
        http.newCall(Request.Builder().url(url).header("User-Agent", "Emma music player").build()).execute().use { r ->
            if (!r.isSuccessful) return emptyList()
            val a = JSONArray(r.body!!.string())
            (0 until a.length()).map { a.getJSONObject(it) }
        }
    }.getOrDefault(emptyList())
}
