package app.pulse.core

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** Thin wrapper over NewPipeExtractor's YouTube service — search + trending + stream resolution. Call off the main thread. */
object Extractor {

    private val yt = ServiceList.YouTube

    fun searchMusic(query: String, videos: Boolean = false): List<StreamItem> {
        val filter = if (videos) "music_videos" else "music_songs"
        val handler = yt.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(yt, handler)
        return info.relatedItems.filterIsInstance<StreamInfoItem>().map { it.toItem() }
    }

    fun trending(): List<StreamItem> {
        val kl = yt.kioskList
        val id = kl.defaultKioskId
        val handler = kl.getListLinkHandlerFactoryByType(id).fromId(id)
        val info = KioskInfo.getInfo(yt, handler.url)
        return info.relatedItems.filterIsInstance<StreamInfoItem>().map { it.toItem() }
    }

    fun streamInfo(url: String): StreamData {
        val info = StreamInfo.getInfo(yt, url)
        val audio = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.map { it.toOption() }
        val audioUrl = bestAudio(audio, Quality.streamKbps)?.url
        val m4aUrl = bestAudio(audio.filter { it.m4a })?.url
        val muxed = info.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val pictures = info.videoOnlyStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .map { VideoOption(it.content, it.codec.orEmpty(), it.resolution.heightValue(), it.fps, it.bitrate) }
        // One file with both, or the separate picture: whichever is sharper within the chosen quality.
        fun pick(maxHeight: Int, sound: String?): Pair<String?, String?> {
            val both = muxed.filter { it.resolution.heightValue() <= maxHeight }.maxByOrNull { it.resolution.heightValue() } ?: muxed.minByOrNull { it.resolution.heightValue() }
            val picture = bestVideoOnly(pictures, maxHeight).takeIf { sound != null }
            return if (both != null && (picture == null || both.resolution.heightValue() >= picture.height)) both.content to null else null to picture?.url
        }
        val (videoUrl, videoOnlyUrl) = pick(Quality.streamHeight, audioUrl)
        val (dlVideoUrl, dlVideoOnlyUrl) = pick(Quality.downloadHeight, m4aUrl)
        return StreamData(
            url = url,
            title = info.name,
            uploader = info.uploaderName ?: "",
            durationMs = info.duration * 1000,
            thumbnailUrl = info.thumbnails.bestUrl(),
            audioUrl = audioUrl,
            videoUrl = videoUrl,
            m4aUrl = m4aUrl,
            videoOnlyUrl = videoOnlyUrl,
            dlVideoUrl = dlVideoUrl,
            dlVideoOnlyUrl = dlVideoOnlyUrl,
        )
    }

    private fun AudioStream.toOption() = AudioOption(
        url = content,
        bitrate = averageBitrate,
        codec = codec.orEmpty(),
        m4a = format == MediaFormat.M4A,
        channels = itagItem?.audioChannels ?: 0,
        original = audioTrackType == AudioTrackType.ORIGINAL,
        // NewPipe doesn't pass on which track is the default; with no type at all there is only one.
        defaultTrack = audioTrackType == null,
        drc = urlHasTag(content, "drc", "1"),
    )

    private fun StreamInfoItem.toItem() = StreamItem(
        url = url,
        title = name,
        uploader = uploaderName ?: "",
        durationSec = duration,
        thumbnailUrl = thumbnails.bestUrl(),
    )

    private fun List<Image>.bestUrl(): String? = maxByOrNull { it.height }?.url

    private fun String.heightValue(): Int = takeWhile { it.isDigit() }.toIntOrNull() ?: 0
}
