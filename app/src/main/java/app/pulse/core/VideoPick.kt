package app.pulse.core

/** A picture-only stream as the resolver sees it. */
data class VideoOption(val url: String, val codec: String, val height: Int, val fps: Int, val bitrate: Int)

private const val MAX_HEIGHT = 720   // sharp on a phone, without the data and heat of 1080p

/**
 * The picture to show or save. YouTube no longer offers files with picture and sound together for most videos, so
 * this one is joined with the audio stream. H.264 only: every phone decodes it and it fits in an .mp4.
 */
fun bestVideoOnly(options: List<VideoOption>): VideoOption? = options
    .filter { it.url.isNotBlank() && it.codec.startsWith("avc1") && it.height in 1..MAX_HEIGHT }
    .maxWithOrNull(compareBy({ it.height }, { it.fps <= 30 }, { it.bitrate }))
