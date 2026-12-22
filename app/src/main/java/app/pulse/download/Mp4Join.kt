package app.pulse.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/** Joins a picture-only .mp4 (H.264) and an .m4a (AAC) into one .mp4. Copies the streams as they are, so it is quick and lossless. */
object Mp4Join {
    fun join(picture: File, sound: File, into: File) {
        val inputs = listOf(picture to "video/", sound to "audio/")
        val extractors = ArrayList<MediaExtractor>()
        var muxer: MediaMuxer? = null
        try {
            val out = MediaMuxer(into.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            var size = 1 shl 20
            val tracks = inputs.map { (file, kind) ->
                val ex = MediaExtractor().also { extractors += it }
                ex.setDataSource(file.absolutePath)
                val i = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith(kind) }
                    ?: throw IOException("no $kind track in ${file.name}")
                ex.selectTrack(i)
                val format = ex.getTrackFormat(i)
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) size = maxOf(size, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                out.addTrack(format)
            }
            out.start()
            val buffer = ByteBuffer.allocate(size)
            val info = MediaCodec.BufferInfo()
            // Always the stream that is behind, so picture and sound sit next to each other in the file.
            val open = extractors.indices.toMutableList()
            while (open.isNotEmpty()) {
                val i = open.minByOrNull { extractors[it].sampleTime } ?: break
                val ex = extractors[i]
                val n = ex.readSampleData(buffer, 0)
                if (n < 0) { open.remove(i); continue }
                val key = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, n, ex.sampleTime, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                out.writeSampleData(tracks[i], buffer, info)
                if (!ex.advance()) open.remove(i)
            }
            out.stop()
        } catch (e: RuntimeException) {   // the media classes report bad data with these
            throw IOException("couldn't join picture and sound", e)
        } finally {
            extractors.forEach { it.release() }
            runCatching { muxer?.release() }
        }
    }
}
