package app.pulse.core

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Stream-URL resolution with a cache, so skipping back and forth is instant.
 *
 * Resolved by NewPipe only ([Extractor.streamInfo]). There used to be a faster direct call as YouTube's iOS client;
 * YouTube now refuses that version (HTTP 400, seen 22 Dec 2026), and newer ones get URLs that stop with 403 after the
 * first 1 MiB, i.e. songs that die after a minute.
 *
 * Cache: small LRU keyed by watch URL. Googlevideo URLs live ~6h; entries are trusted for 45min,
 * which is short enough that an expired-in-cache URL is rare and long enough that skip-back-and-forth,
 * prefetch, and "download the song I'm playing" all reuse one resolution. Call off the main thread.
 */
object StreamResolver {

    private const val MAX_ENTRIES = 30
    private const val TTL_MS = 45 * 60 * 1000L

    // For [isServed] only.
    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private class Entry(val data: StreamData, val at: Long)

    private val cache = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean = size > MAX_ENTRIES
    }

    /** Resolve a watch URL to stream URLs: a fresh cache hit is instant. Throws when it fails; a success is always cached. */
    fun resolve(url: String): StreamData {
        synchronized(cache) {
            val hit = cache[url]
            if (hit != null) {
                if (System.currentTimeMillis() - hit.at < TTL_MS) return hit.data
                cache.remove(url)
            }
        }
        val data = Extractor.streamInfo(url)
        synchronized(cache) { cache[url] = Entry(data, System.currentTimeMillis()) }
        return data
    }

    /** True when googlevideo actually serves [streamUrl]: a 2-byte ranged GET. YouTube sometimes
     *  refuses a URL with 403, which used to surface only as a few seconds of silence when the player
     *  reached it. */
    fun isServed(streamUrl: String): Boolean = runCatching {
        http.newCall(Request.Builder().url(streamUrl).header("Range", "bytes=0-1").build()).execute().use { it.isSuccessful }
    }.getOrDefault(true)   // network hiccup: don't churn the resolver, let the player's own retry handle it

    fun clear() = synchronized(cache) { cache.clear() }

    /** Drop a cached entry — used after a player error, when the cached URL is exactly what died. */
    fun evict(url: String) {
        synchronized(cache) { cache.remove(url) }
    }
}
