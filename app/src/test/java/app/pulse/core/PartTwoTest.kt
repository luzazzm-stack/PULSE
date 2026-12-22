package app.pulse.core

import app.pulse.playback.EqBands
import app.pulse.playback.fadeGain
import app.pulse.playback.presetLevels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartTwoTest {
    @Test fun `timed lyrics`() {
        val l = parseLrc("[ar:x]\n[00:10.5]two\n[00:01.00][01:00:25] one \nno time\n[00:12]")
        assertEquals(listOf(1000L to "one", 10500L to "two", 12000L to "", 60250L to "one"), l.map { it.atMs to it.text })
        assertEquals(-1, l.lineAt(0)); assertEquals(0, l.lineAt(1000)); assertEquals(0, l.lineAt(10499)); assertEquals(1, l.lineAt(10500)); assertEquals(3, l.lineAt(999999))
        assertEquals(-1, emptyList<LyricLine>().lineAt(5))
    }

    @Test fun `names to look lyrics up by`() {
        assertEquals("Tere Liye", songName("Tere Liye - Lyrical - Prince | Vivek Oberoi"))
        assertEquals("Resham", songName("Resham (Official Music Video)"))
        assertEquals("Bailando", songName("Bailando (feat. Sean Paul)"))
        assertEquals("Hello (Goodbye)", songName("Hello (Goodbye)"))
        assertEquals("Luis Fonsi", firstArtist("Luis Fonsi & Daddy Yankee • Despacito • 3:49"))
        assertNull(firstArtist(""))
    }

    private fun s(n: String) = StreamItem("https://y/watch?v=$n", n, "a", 60, null)

    @Test fun `queue comes back as it was`() {
        val q = SavedQueue(listOf(s("a"), s("b"), s("c")), listOf(2, 0, 1), 1, true, 1, "Mix")
        assertEquals(q, SavedQueue.parse(q.toJson()))
    }

    @Test fun `a damaged order falls back to the plain one`() {
        val q = SavedQueue(listOf(s("a"), s("b")), listOf(0, 0, 7), 9, true, 5, "Mix").toJson()
        val r = SavedQueue.parse(q)!!
        assertEquals(listOf(0, 1), r.order); assertEquals(1, r.pos); assertEquals(false, r.shuffle); assertEquals(2, r.repeat)
        assertNull(SavedQueue.parse(SavedQueue(emptyList(), emptyList(), 0, false, 0, "x").toJson()))
    }

    @Test fun `fade goes out at the end, in at the start, and never for short songs`() {
        assertEquals(1f, fadeGain(60_000, 180_000, 4000)); assertEquals(0.5f, fadeGain(178_000, 180_000, 4000))
        assertTrue(fadeGain(0, 180_000, 4000) < 0.1f); assertEquals(1f, fadeGain(0, 180_000, 0)); assertEquals(1f, fadeGain(0, 10_000, 4000))
        assertEquals(0f, fadeGain(181_000, 180_000, 4000))
    }

    @Test fun `presets fit any phone's bands`() {
        val b = EqBands(listOf(60, 230, 910, 3600, 14000), 15f)
        assertEquals(List(5) { 0f }, presetLevels("Flat", b))
        assertEquals(8.25f, presetLevels("Bass", b)[0], 0.01f)
        val ten = presetLevels("Bass", EqBands(listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000), 12f))
        assertEquals(10, ten.size); assertTrue(ten[0] > ten[3] && ten.all { it in -12f..12f })
    }

    @Test fun `most played`() {
        val h = listOf(Played(s("a"), 9, 1), Played(s("b"), 8, 3), Played(s("c"), 7, 5), Played(s("d"), 10, 3))
        assertEquals(listOf("c", "d", "b"), h.mostPlayed().map { it.track.title })
    }
}
