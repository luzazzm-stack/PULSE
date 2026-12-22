package app.pulse.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/** Key in a media item's request extras: the URL of the picture that belongs to the item's sound. */
const val EXTRA_PICTURE_URL = "app.pulse.PICTURE_URL"

/** Plays an item's separate picture and sound streams as one; every other item goes to [inner] unchanged. */
@UnstableApi
class JoiningSourceFactory(private val inner: MediaSource.Factory) : MediaSource.Factory {
    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory =
        apply { inner.setDrmSessionManagerProvider(provider) }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory =
        apply { inner.setLoadErrorHandlingPolicy(policy) }

    override fun getSupportedTypes(): IntArray = inner.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val sound = inner.createMediaSource(mediaItem)
        val picture = mediaItem.requestMetadata.extras?.getString(EXTRA_PICTURE_URL) ?: return sound
        // The two files differ by a few milliseconds in length: clip to the shorter one.
        return MergingMediaSource(true, true, inner.createMediaSource(mediaItem.buildUpon().setUri(picture).build()), sound)
    }
}
