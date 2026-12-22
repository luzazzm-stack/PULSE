package app.pulse.playback

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.media3.common.Player
import app.pulse.core.StreamItem

/** The UI's handle on [PlayQueue]. The queue outlives it, so finishing the activity loses nothing. */
class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val queue = PlayQueue.get(app)
    val ui = queue.ui

    init { queue.attach() }

    fun playList(list: List<StreamItem>, startIndex: Int, source: String = "Emma") = queue.playList(list, startIndex, source)
    fun playOne(item: StreamItem) = queue.playList(listOf(item), 0)
    fun shuffleAll(list: List<StreamItem>, source: String) = queue.shuffleAll(list, source)
    fun addToQueue(item: StreamItem) = queue.addToQueue(item)
    fun moveInQueue(from: Int, to: Int) = queue.move(from, to)
    fun removeFromQueue(at: Int) = queue.removeAt(at)
    fun jumpTo(pos: Int) = queue.jumpTo(pos)
    fun prevTrack() = queue.prevTrack()
    fun setSpeed(v: Float) = queue.setSpeed(v)
    fun setSleep(minutes: Int) = queue.setSleep(minutes)
    fun next() = queue.next()
    fun prev() = queue.prev()
    fun toggleShuffle() = queue.toggleShuffle()
    fun cycleRepeat() = queue.cycleRepeat()
    fun togglePlay() = queue.togglePlay()
    fun toggleVideoMode() = queue.toggleVideoMode()
    fun seekTo(ms: Long) = queue.seekTo(ms)
    fun exoPlayer(): Player? = queue.player()

    override fun onCleared() {
        queue.detach()
        super.onCleared()
    }
}
