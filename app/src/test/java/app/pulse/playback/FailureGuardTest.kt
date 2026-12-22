package app.pulse.playback

import app.pulse.playback.FailureGuard.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailureGuardTest {

    @Test fun damagedSpotIsSkippedEvenThoughTheTrackBecomesReadyFirst() {
        val g = FailureGuard()
        g.onReady()
        assertEquals(Action.Retry, g.onPlayerError(60_000, 1_000))
        g.onReady()   // the fresh load reaches READY before failing again
        assertEquals(Action.Skip, g.onPlayerError(60_400, 3_000))
    }

    @Test fun errorFurtherOnIsRetriedAgainAndStartsACleanStreak() {
        val g = FailureGuard()
        assertEquals(Action.Retry, g.onPlayerError(30_000, 0))
        assertEquals(Action.Retry, g.onPlayerError(120_000, 90_000))
        assertEquals(Action.Retry, g.onPlayerError(200_000, 180_000))
    }

    @Test fun sameSpotHoursLaterIsAnExpiredUrlNotADamagedFile() {
        val g = FailureGuard()
        assertEquals(Action.Retry, g.onPlayerError(30_000, 0))
        assertEquals(Action.Retry, g.onPlayerError(31_000, 7 * 3600_000L))
    }

    @Test fun threeTracksInARowThatCannotLoadStopPlayback() {
        val g = FailureGuard()
        assertTrue(g.onLoadFailed())
        g.onTrackChanged()
        assertTrue(g.onLoadFailed())
        g.onTrackChanged()
        assertFalse(g.onLoadFailed())
    }

    @Test fun aTrackThatPlaysClearsTheStreak() {
        val g = FailureGuard()
        g.onLoadFailed(); g.onLoadFailed()
        g.onTrackChanged(); g.onReady()
        assertTrue(g.onLoadFailed())
    }

    @Test fun userRequestClearsTheStreak() {
        val g = FailureGuard()
        g.onLoadFailed(); g.onLoadFailed()
        g.reset()
        assertTrue(g.onLoadFailed())
    }
}
