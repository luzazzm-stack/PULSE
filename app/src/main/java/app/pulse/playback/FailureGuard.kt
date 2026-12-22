package app.pulse.playback

import kotlin.math.abs

private const val MAX_CONSECUTIVE_FAILURES = 3
// A second error this close to the first — in the track, and in time — means the fresh URL didn't get past it.
private const val SAME_SPOT_MS = 10_000L
private const val SAME_SPOT_WINDOW_MS = 5 * 60_000L   // a fresh stream URL can't expire this soon

/**
 * What a playback failure means: retry, skip the track, or stop. Without the limit an expired URL or a dead
 * network death-spirals (resolve -> error -> advance, forever with repeat-all); without the "same spot" rule a
 * file damaged part-way through loops on that spot, because it reaches READY again before every failure.
 * Kept apart from the queue so it can be tested without a device.
 */
class FailureGuard {
    enum class Action { Retry, Skip, Stop }

    private var streak = 0
    private var failPos: Long? = null   // where the current track last errored; null = it hasn't
    private var failAt = 0L

    /** The loaded track errored at [positionMs]; [nowMs] is a monotonic clock. */
    fun onPlayerError(positionMs: Long, nowMs: Long): Action {
        val last = failPos
        val again = last != null && abs(positionMs - last) < SAME_SPOT_MS && nowMs - failAt < SAME_SPOT_WINDOW_MS
        if (last != null && !again) streak = 0   // the earlier recovery did work
        streak++
        failPos = positionMs
        failAt = nowMs
        return when {
            streak >= MAX_CONSECUTIVE_FAILURES -> Action.Stop
            again -> Action.Skip
            else -> Action.Retry
        }
    }

    /** A track couldn't be resolved at all. True = move on to the next one, false = stop. */
    fun onLoadFailed(): Boolean = ++streak < MAX_CONSECUTIVE_FAILURES

    /** The loaded track is ready. After an error that alone proves nothing: it may fail at the same spot again. */
    fun onReady() { if (failPos == null) streak = 0 }

    fun onTrackFinished() { streak = 0; failPos = null }

    /** An automatic move to another track: the failure streak carries over, the spot doesn't. */
    fun onTrackChanged() { failPos = null }

    /** The user asked for something: whatever failed before is history. */
    fun reset() { streak = 0; failPos = null }
}
