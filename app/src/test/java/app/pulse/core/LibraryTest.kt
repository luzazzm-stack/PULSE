package app.pulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    private fun s(url: String, by: String) = StreamItem(url, url, by, 0, null)

    @Test fun `names from YouTube's byline`() {
        assertEquals("Luis Fonsi & Daddy Yankee", artistOf("Song • Luis Fonsi & Daddy Yankee • Despacito • 3:49"))
        assertEquals("VIDA", albumOf("Luis Fonsi & Daddy Yankee • VIDA • 3:51"))
        assertNull(albumOf("Uiia Cat • 1.2B views • 3:17"))
        assertNull(albumOf("Art Remix • 5.9M views • 95K likes"))
        assertEquals("Adele", artistOf("Adele"))
        assertNull(artistOf(""))
    }

    @Test fun `groups ignore case and keep same-named albums apart`() {
        val songs = listOf(s("1", "Adele • 25 • 4:55"), s("2", "adele • 25 • 3:00"), s("3", "Other • 25 • 3:00"), s("4", ""))
        assertEquals(listOf("Adele" to 2, "Other" to 1), groupByArtist(songs).map { it.name to it.tracks.size })
        assertEquals(listOf(2, 1), groupByAlbum(songs).map { it.tracks.size })
    }

    @Test fun `history counts plays, not resumes`() {
        val a = s("a", ""); val b = s("b", "")
        val h = emptyList<Played>().withPlay(a, 1, 2).withPlay(a, 2, 2).withPlay(b, 3, 2).withPlay(a, 4, 2)
        assertEquals(listOf("a" to 2, "b" to 1), h.map { it.track.url to it.count })
        assertEquals(2, h.withPlay(s("c", ""), 5, 2).size)
    }

    @Test fun `sharper covers only where the address says a size`() {
        assertEquals("https://x/a=w720-h720-l90-rj", sharpCover("https://x/a=w120-h120-l90-rj"))
        assertEquals("https://i.ytimg.com/vi/a/hq.jpg", sharpCover("https://i.ytimg.com/vi/a/hq.jpg"))
        assertNull(sharpCover(null))
    }

    @Test fun `sound quality is a ceiling`() {
        fun o(k: Int) = AudioOption("u$k", k, "opus", false, 2, false, true, false)
        val all = listOf(o(50), o(70), o(160))
        assertEquals("u160", bestAudio(all)?.url)
        assertEquals("u70", bestAudio(all, 130)?.url)
        assertEquals("u50", bestAudio(all, 20)?.url)
    }

    @Test fun `cover colours are dark, distinct and follow the cover`() {
        val red = IntArray(100) { 0xFFE01020.toInt() }
        val c = coverColors(red)
        assertEquals(3, c.size)
        assertTrue((c[0] shr 16 and 0xFF) > 3 * (c[0] and 0xFF))
        for (x in c) assertTrue(listOf(x shr 16 and 0xFF, x shr 8 and 0xFF, x and 0xFF).max() <= 128)
        assertNotEquals(c[0], c[1])
        val grey = coverColors(IntArray(50) { 0xFF808080.toInt() })
        assertEquals(grey[0] and 0xFF, grey[0] shr 16 and 0xFF)
        assertEquals(3, coverColors(IntArray(0)).size)
    }
}
