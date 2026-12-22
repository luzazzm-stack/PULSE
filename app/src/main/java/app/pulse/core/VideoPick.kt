package app.pulse.core

/** A picture-only stream as the resolver sees it. */
data class VideoOption(val url: String, val codec: String, val height: Int, val fps: Int, val bitrate: Int)

const val DEFAULT_HEIGHT = 720   // sharp on a phone, without the data and heat of 1080p

/**
 * The picture to show or save. YouTube no longer offers files with picture and sound together for most videos, so
 * this one is joined with the audio stream. H.264 only: every phone decodes it and it fits in an .mp4.
 * The sharpest up to [maxHeight]; when a video only comes sharper than that, the least sharp one.
 */
fun bestVideoOnly(options: List<VideoOption>, maxHeight: Int = DEFAULT_HEIGHT): VideoOption? = options
    .filter { it.url.isNotBlank() && it.codec.startsWith("avc1") && it.height > 0 }
    .maxWithOrNull(compareBy({ if (it.height <= maxHeight) it.height else -it.height }, { it.fps <= 30 }, { it.bitrate }))

/** What the user chose in Settings. Read when a song is resolved. */
object Quality {
    @Volatile var streamKbps = Int.MAX_VALUE
    @Volatile var streamHeight = DEFAULT_HEIGHT
    @Volatile var downloadHeight = DEFAULT_HEIGHT

    fun set(s: AppSettings) {
        if (s.streamKbps == streamKbps && s.streamHeight == streamHeight && s.downloadHeight == downloadHeight) return
        streamKbps = s.streamKbps; streamHeight = s.streamHeight; downloadHeight = s.downloadHeight
        StreamResolver.clear()   // cached picks were made for the old choice
    }
}
