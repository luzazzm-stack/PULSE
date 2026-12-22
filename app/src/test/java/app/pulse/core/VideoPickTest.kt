package app.pulse.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoPickTest {
    private fun v(h: Int, codec: String = "avc1.64001f", fps: Int = 30, rate: Int = h * 1000) = VideoOption("$codec-$h-$fps", codec, h, fps, rate)

    @Test fun `sharpest h264 up to 720p`() =
        assertEquals(v(720).url, bestVideoOnly(listOf(v(360), v(720), v(1080), v(720, "vp9"), v(480)))?.url)

    @Test fun `normal frame rate before 60`() = assertEquals(v(720).url, bestVideoOnly(listOf(v(720, fps = 60), v(720)))?.url)

    @Test fun `the chosen quality is the ceiling, or the nearest above it`() {
        val all = listOf(v(360), v(720), v(1080))
        assertEquals(v(1080).url, bestVideoOnly(all, 1080)?.url)
        assertEquals(v(360).url, bestVideoOnly(all, 480)?.url)
        assertEquals(v(720).url, bestVideoOnly(listOf(v(720), v(1080)), 480)?.url)
    }

    @Test fun `nothing usable`() = assertNull(bestVideoOnly(listOf(v(720, "av01.0.08M.08"), v(720).copy(url = ""))))
}
