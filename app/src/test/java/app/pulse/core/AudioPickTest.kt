package app.pulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioPickTest {

    private fun opt(
        url: String, bitrate: Int, codec: String = "mp4a.40.2", channels: Int = 2,
        original: Boolean = false, defaultTrack: Boolean = false, drc: Boolean = false,
    ) = AudioOption(url, bitrate, codec, codec.startsWith("mp4a"), channels, original, defaultTrack, drc)

    @Test fun originalBeatsADubWithAHigherBitrate() {
        val pick = bestAudio(listOf(opt("dub", 130_000), opt("original", 128_000, original = true, defaultTrack = true)))
        assertEquals("original", pick?.url)
    }

    @Test fun originalBeatsTheDefaultTrackWhenTheyDiffer() {
        val pick = bestAudio(listOf(opt("english-dub", 128_000, defaultTrack = true), opt("original", 128_000, original = true)))
        assertEquals("original", pick?.url)
    }

    @Test fun volumeLevelledVariantLosesAtEqualBitrate() {
        val pick = bestAudio(listOf(opt("drc", 128_001, defaultTrack = true, drc = true), opt("plain", 128_000, defaultTrack = true)))
        assertEquals("plain", pick?.url)
    }

    @Test fun surroundNeverBeatsStereo() {
        val pick = bestAudio(
            listOf(
                opt("eac3", 384_000, codec = "ec-3", channels = 6, defaultTrack = true),
                opt("aac51", 256_000, channels = 6, defaultTrack = true),
                opt("stereo", 128_000, defaultTrack = true),
            )
        )
        assertEquals("stereo", pick?.url)
    }

    @Test fun amongEqualsBitrateDecides() {
        val pick = bestAudio(listOf(opt("low", 50_000, defaultTrack = true), opt("opus", 160_000, codec = "opus", defaultTrack = true)))
        assertEquals("opus", pick?.url)
    }

    @Test fun surroundOnlyIsStillAnAnswer() {
        assertEquals("eac3", bestAudio(listOf(opt("eac3", 384_000, codec = "ec-3", channels = 6)))?.url)
        assertNull(bestAudio(emptyList()))
    }

    @Test fun tagsAreReadFromEncodedAndPlainUrls() {
        assertEquals(true, urlHasTag("https://x/?xtags=acont%3Doriginal%3Alang%3Den", "acont", "original"))
        assertEquals(true, urlHasTag("https://x/?xtags=drc=1", "drc", "1"))
        assertEquals(false, urlHasTag("https://x/?xtags=acont%3Ddubbed", "acont", "original"))
    }
}
