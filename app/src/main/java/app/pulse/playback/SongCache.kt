package app.pulse.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.util.TreeSet

/** What was streamed stays on the phone up to a chosen size, so a song that is played again needs no data for its sound. */
@OptIn(UnstableApi::class)
object SongCache {
    private var cache: SimpleCache? = null
    private val evictor = Evictor()
    val enabled get() = evictor.max > 0

    /** Opens on first use; [maxMb] can change at any time, 0 = off and emptied. */
    @Synchronized fun setMax(maxMb: Int) { evictor.max = maxMb * 1024L * 1024L; cache?.let(evictor::trim) }

    @Synchronized private fun open(context: Context): SimpleCache = cache ?: SimpleCache(
        File(context.applicationContext.cacheDir, "songs"), evictor, StandaloneDatabaseProvider(context.applicationContext),
    ).also { cache = it }

    fun factory(context: Context): DataSource.Factory = CacheDataSource.Factory().setCache(open(context))
        .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory()).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Reads the disk on first use: call off the main thread. */
    fun usedMb(context: Context): Int = (runCatching { open(context).cacheSpace }.getOrDefault(0L) / (1024 * 1024)).toInt()

    fun clear(context: Context) { runCatching { open(context).let { c -> c.keys.toList().forEach(c::removeResource) } } }

    /**
     * The same recording keeps its key although YouTube hands out a new address each time: the video, the format, and the
     * file's size and date. Null for anything that isn't streamed.
     */
    fun keyFor(watchUrl: String, stream: Uri): String? {
        if (stream.scheme?.startsWith("http") != true) return null
        fun p(name: String) = runCatching { stream.getQueryParameter(name) }.getOrNull()
        val id = runCatching { Uri.parse(watchUrl).getQueryParameter("v") }.getOrNull() ?: return null
        val itag = p("itag") ?: return null
        val size = p("clen") ?: return null
        return "$id:$itag:$size:${p("lmt").orEmpty()}"
    }

    /** Least recently played goes first (Media3's own evictor can't change its size). */
    private class Evictor : CacheEvictor {
        @Volatile var max = 500L * 1024 * 1024
        private var size = 0L
        private val spans = TreeSet<CacheSpan> { a, b -> if (a.lastTouchTimestamp != b.lastTouchTimestamp) a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp) else a.compareTo(b) }

        override fun requiresCacheSpanTouches() = true
        override fun onCacheInitialized() {}
        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) { if (length > 0) trim(cache, length) }
        override fun onSpanAdded(cache: Cache, span: CacheSpan) { spans.add(span); size += span.length; trim(cache) }
        override fun onSpanRemoved(cache: Cache, span: CacheSpan) { spans.remove(span); size -= span.length }
        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) { onSpanRemoved(cache, oldSpan); onSpanAdded(cache, newSpan) }

        fun trim(cache: Cache, room: Long = 0) { synchronized(cache) { while (size + room > max && spans.isNotEmpty()) cache.removeSpan(spans.first()) } }
    }
}
