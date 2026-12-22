package app.pulse.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/** Keys in a media item's request extras: the URL of the picture that belongs to the item's sound, and its cache key. */
const val EXTRA_PICTURE_URL = "app.pulse.PICTURE_URL"
const val EXTRA_PICTURE_KEY = "app.pulse.PICTURE_KEY"

/** Plays an item's separate picture and sound streams as one, and keeps what has a cache key in [SongCache]. */
@UnstableApi
class JoiningSourceFactory(private val context: Context) : MediaSource.Factory {
    private val plain = DefaultMediaSourceFactory(context)
    private val kept by lazy { DefaultMediaSourceFactory(SongCache.factory(context)) }
    private fun make(item: MediaItem): MediaSource =
        (if (SongCache.enabled && item.localConfiguration?.customCacheKey != null) kept else plain).createMediaSource(item)

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory =
        apply { plain.setDrmSessionManagerProvider(provider) }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory =
        apply { plain.setLoadErrorHandlingPolicy(policy); kept.setLoadErrorHandlingPolicy(policy) }

    override fun getSupportedTypes(): IntArray = plain.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val sound = make(mediaItem)
        val extras = mediaItem.requestMetadata.extras
        val picture = extras?.getString(EXTRA_PICTURE_URL) ?: return sound
        // The two files differ by a few milliseconds in length: clip to the shorter one.
        return MergingMediaSource(true, true, make(mediaItem.buildUpon().setUri(picture).setCustomCacheKey(extras.getString(EXTRA_PICTURE_KEY)).build()), sound)
    }
}
