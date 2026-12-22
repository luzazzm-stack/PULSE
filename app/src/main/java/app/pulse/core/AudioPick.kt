package app.pulse.core

/** One audio stream on offer, reduced to what decides whether it is the right one. */
data class AudioOption(
    val url: String,
    val bitrate: Int,
    val codec: String,          // "mp4a.40.2", "opus", "ec-3"…; "" when not stated
    val m4a: Boolean,           // in an MP4 container (what .m4a downloads need)
    val channels: Int,          // 0 when not stated
    val original: Boolean,      // marked as the video's own language (only videos with several tracks say)
    val defaultTrack: Boolean,  // the track YouTube plays by default; true when a video has just one
    val drc: Boolean,           // the volume-levelled variant
)

/** Stereo (or mono) AAC, Opus or Vorbis: what every phone decodes. Surround AC-3 / E-AC-3 often isn't. */
private val AudioOption.decodable: Boolean
    get() = channels <= 2 &&
        (codec.isEmpty() || codec == "mp4a" || codec.startsWith("mp4a.40") || codec == "opus" || codec == "vorbis")

/**
 * The stream to play or download: one the phone can decode, then the video's own language (else the default
 * one — never an automatic dub just because its bitrate is a shade higher), then not volume-levelled, and only
 * then bitrate: the highest up to [maxKbps], else the lowest above it. Preferences rather than filters, so there
 * is always an answer when there is any stream.
 */
fun bestAudio(options: List<AudioOption>, maxKbps: Int = Int.MAX_VALUE): AudioOption? = options.maxWithOrNull(
    compareBy<AudioOption> { it.decodable }
        .thenBy { it.original }
        .thenBy { it.defaultTrack }
        .thenBy { !it.drc }
        .thenBy { if (it.bitrate <= maxKbps) it.bitrate else -it.bitrate },
)

/** Stream URLs carry the track's tags, e.g. xtags=acont%3Doriginal%3Adrc%3D1%3Alang%3Den-US. */
fun urlHasTag(url: String, tag: String, value: String): Boolean =
    url.contains("$tag%3D$value") || url.contains("$tag=$value")
