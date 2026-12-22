package app.pulse.playback

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import app.pulse.core.SettingsStore
import app.pulse.core.StreamData
import app.pulse.core.HistoryStore
import app.pulse.core.QueueState
import app.pulse.core.QueueStore
import app.pulse.core.SavedQueue
import app.pulse.core.YtMusic
import app.pulse.core.StreamItem
import app.pulse.core.StreamResolver
import app.pulse.download.DownloadManager
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Future
import kotlin.random.Random

@Immutable
data class PlayerUi(
    val items: List<StreamItem> = emptyList(),
    val index: Int = 0,
    val isPlaying: Boolean = false,
    val loading: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val hasCurrent: Boolean = false,
    val error: String? = null,
    val videoMode: Boolean = false,
    val source: String = "Emma",
    val shuffle: Boolean = false,
    val repeat: Int = 0,   // 0 = off, 1 = repeat all, 2 = repeat one
    val order: List<Int> = emptyList(),   // play order over items
    val orderPos: Int = 0,
    val turn: Int = 0,     // goes up each time another track becomes current
    val step: Int = 0,     // how it got there: 1 = forward, -1 = back, 0 = picked from somewhere else
    val speed: Float = 1f,
    val sleepAt: Long = 0L,          // SystemClock.elapsedRealtime() at which playback stops; 0 = no timer
    val sleepAtEnd: Boolean = false, // stops when this song ends
) {
    val current: StreamItem? get() = items.getOrNull(index)
    val before: StreamItem? get() = order.getOrNull(orderPos - 1)?.let(items::getOrNull)
    val after: StreamItem? get() = order.getOrNull(orderPos + 1)?.let(items::getOrNull)
        ?: if (repeat == 1 && !shuffle && items.size > 1) items.first() else null
}

/**
 * The one owner of the play queue. It lives as long as the process — not the activity — so PlaybackService keeps
 * getting next tracks after the app is swiped away or finished, and a reopened app finds the same queue.
 * Main thread only.
 *
 * Three facts, one owner each:
 *  - the current track: items[index], changed by [switchTo] and by the gapless transition;
 *  - whether the user wants playback: the player's playWhenReady. User actions set it, pause buttons clear it,
 *    and resolving or recovering never touches it;
 *  - what is loaded: the current track when the player's media id is [loadedId]. Otherwise the player holds
 *    nothing, or the outgoing track, muted, until the current one arrives.
 */
class PlayQueue private constructor(private val app: Application) {

    companion object {
        @Volatile private var instance: PlayQueue? = null
        private const val SLEEP_FADE_MS = 8000L
        fun get(app: Application): PlayQueue =
            instance ?: synchronized(this) { instance ?: PlayQueue(app).also { instance = it } }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var future: Future<MediaController>? = null
    private var viewers = 0   // live PlayerViewModels
    private var ticker: Job? = null
    private var items: List<StreamItem> = emptyList()
    private var index = 0
    private var shuffle = false
    private var repeat = 0
    private var order: List<Int> = emptyList()   // play order over `items`; the prefix before orderPos is the actually-played history
    private var orderPos = 0                     // position of the current track within `order` (never trust indexOf: queues can hold duplicates)
    private var resolveJob: Job? = null
    private val resolving get() = resolveJob?.isActive == true
    // The media id under which the current track is in the player; null while it isn't (resolving, gave up).
    private var loadedId: String? = null
    private var loadSeq = 0
    // The Audio/Video pill; null = follow the "Prefer video when streaming" setting.
    private var videoChoice: Boolean? = null
    private var preferVideo = false
    // The current track turned out to have no picture: play its sound and show the cover.
    private var noVideoUrl: String? = null
    /** What to hand the player: [uri], plus the [picture] to join with it when that is a separate stream. */
    private class Source(val uri: Uri, val picture: String? = null)
    // A tap in the first moments after launch used to silently no-op because the MediaController future
    // hadn't connected yet. Park the requested action here and replay it the moment the connection lands.
    private var pendingOnConnect: (() -> Unit)? = null
    // Set around our own play() calls, so the listener can tell them from a play button outside the app.
    private var ownPlay = false
    private val failures = FailureGuard()
    // Warms StreamResolver's cache with the upcoming tracks' streams while the current one plays, so
    // advancing usually swaps straight to a ready URL instead of idling on the network — that idle gap
    // (player IDLE, radio quiet, screen off) is exactly where Doze liked to kill playback after a few songs.
    private var prefetchJob: Job? = null
    // The upcoming track, already handed to the player as a SECOND media item so ExoPlayer rolls straight
    // into it. Without this every song ended in STATE_ENDED, Media3 dropped the service out of the
    // foreground, and the next track then had to restart foreground from the background while the network
    // resolve ran — with the screen off the system refused or froze the app, and playback died after a
    // few songs. [pos] is the track's position in `order` (or in [wrapOrder] when it opens a repeat-all cycle).
    private class Queued(val token: String, val pos: Int, val wrapOrder: List<Int>?)
    private var queued: Queued? = null
    private var queueJob: Job? = null
    private var queueSeq = 0

    private val store = QueueStore(app)
    private val restored: Job
    private var playOnceLoaded = false
    private var resumeAt = 0L        // where to start the current track while it isn't in the player yet
    private var similarSongs = true
    private var similarJob: Job? = null
    private var similarFor: String? = null   // the last song similar ones were asked for: once each
    private var sleepJob: Job? = null
    private var sleepAtEnd = false
    private var speed = 1f

    private val _ui = MutableStateFlow(PlayerUi())
    val ui = _ui.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = pushState()

        override fun onPlaybackStateChanged(state: Int) {
            // Anything about a track that is on its way out says nothing about the current one.
            if (!isCurrentLoaded()) return
            when (state) {
                Player.STATE_READY -> {
                    failures.onReady()
                    prefetchNext()
                    queueNext()
                    items.getOrNull(index)?.let(HistoryStore::record)
                    extendQueue()
                }
                Player.STATE_ENDED -> {
                    if (resolving) return
                    failures.onTrackFinished()
                    if (sleepAtEnd) {
                        setSleep(0)
                        controller?.pause()     // first, so the next track is only made ready
                        advance(auto = true)
                        return
                    }
                    // repeat-one: loop the already-buffered track (seek), never re-fetch over the network.
                    // If the URL expired mid-loop the seek errors out and onPlayerError re-resolves it fresh.
                    if (repeat == 2) controller?.let { it.seekTo(0); wantPlay(it) } else advance(auto = true)
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) savePlace()
            // Play pressed outside the app (notification, headset) while the current track isn't ready to play.
            if (!playWhenReady || ownPlay || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) return
            val c = controller ?: return
            if (resolving || items.isEmpty()) return
            failures.reset()
            if (!isCurrentLoaded() || c.playbackState == Player.STATE_IDLE) load(position())
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // The player moved onto the queued next track by itself (AUTO) or via advance()'s seek (SEEK):
            // adopt it as the current track. REPEAT (repeat-one looping) and PLAYLIST_CHANGED (our own
            // setMediaItem) are not moves to the queued track.
            val q = queued ?: return
            if (mediaItem?.mediaId != q.token) return
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) return
            queued = null
            q.wrapOrder?.let { order = it }
            orderPos = q.pos.coerceIn(0, order.lastIndex)
            index = order[orderPos]
            loadedId = q.token
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) failures.onTrackFinished() else failures.onTrackChanged()
            Log.i("PULSE", "gapless -> orderPos=$orderPos/${order.lastIndex}")
            // Drop the finished track so the player holds just [current] again, ready for the next queueNext().
            controller?.let { c -> if (c.currentMediaItemIndex > 0) c.removeMediaItems(0, c.currentMediaItemIndex) }
            _ui.update { it.copy(index = index, order = order, orderPos = orderPos, turn = it.turn + 1, step = 1, loading = false, error = null) }
            items.getOrNull(index)?.let(HistoryStore::record)
            // A gapless move never passes through STATE_READY again, so line up the following track here.
            prefetchNext()
            queueNext()
            extendQueue()
        }

        override fun onPlayerError(error: PlaybackException) {
            // An active resolve means the user already navigated AWAY from the item that errored (track A
            // stalls on an expired URL, the user presses next, A's deferred error surfaces while B resolves).
            // Neither that nor an error from an outgoing track says anything about the current one.
            if (resolving || !isCurrentLoaded()) return
            Log.e("PULSE", "player error for ${items.getOrNull(index)?.url}", error)
            val at = position()
            when (failures.onPlayerError(at, SystemClock.elapsedRealtime())) {
                // Several failures in a row: that's a dead network / dead session, not one bad track.
                FailureGuard.Action.Stop -> giveUp()
                // Classic cause: an expired googlevideo URL. Re-resolve THIS track with a fresh URL and pick up
                // where playback stopped. (MediaController masks seeks, so after repeat-one's seekTo(0) this
                // correctly resumes at 0, not at the end of the track.)
                FailureGuard.Action.Retry -> load(at, forceRefresh = true)
                // A fresh URL didn't get past it -> the track itself is bad; tell the user and move on.
                FailureGuard.Action.Skip -> {
                    _ui.update { it.copy(error = "Couldn't play this track") }
                    advance(auto = true)
                }
            }
        }
    }

    /**
     * Receives the service's broadcasts fired when a lock-screen / Bluetooth / notification button is
     * pressed: the ForwardingPlayer in PlaybackService can't navigate the (single-item) timeline itself,
     * so it delegates skip + stop back here to the real manual queue.
     */
    private val commandListener = object : MediaController.Listener {
        override fun onCustomCommand(controller: MediaController, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            when (command.customAction) {
                CMD_ADVANCE -> next()
                CMD_PREV -> prev()
                CMD_STOP -> clearAll()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onDisconnected(controller: MediaController) {
            if (controller !== this@PlayQueue.controller) return   // our own release
            // The service died under us (system kill, or a full teardown while we were alive): a
            // disconnected MediaController is released and silently no-ops every call, so keeping it
            // would make every future play tap do nothing forever. Drop it, and reconnect while there is a
            // UI — binding restarts PlaybackService, and pendingOnConnect replays any request that raced in.
            disconnect()
            if (viewers > 0) connect() else { resolveJob?.cancel(); pendingOnConnect = null }
        }
    }

    init {
        scope.launch {
            SettingsStore.flow(app).map { it.preferVideoStreaming }.distinctUntilChanged().collect { prefer ->
                val item = items.getOrNull(index)
                val was = item?.let(::videoFor)
                preferVideo = prefer
                videoChoice = null   // the switch the user just flipped beats an older pill tap
                _ui.update { it.copy(videoMode = videoNow()) }
                if (item != null && was != videoFor(item) && (isCurrentLoaded() || resolving)) load(position())
            }
        }
        scope.launch { SettingsStore.flow(app).map { it.similarSongs }.distinctUntilChanged().collect { similarSongs = it; extendQueue() } }
        restored = scope.launch { restore() }
        scope.launch {
            restored.join()
            // The songs are written when they change; collectLatest makes a burst of changes one write.
            _ui.map { SavedQueue(it.items, it.order, it.orderPos, it.shuffle, it.repeat, it.source) }.distinctUntilChanged().collectLatest { q ->
                if (q.items.isEmpty()) return@collectLatest   // closing the player keeps the saved queue
                delay(800)
                withContext(Dispatchers.IO) { store.save(q) }
            }
        }
        scope.launch {
            while (true) {
                delay(5000)
                if (controller?.isPlaying == true) savePlace()
            }
        }
        scope.launch {
            _ui.map { Triple(it.current, it.isPlaying, it.hasCurrent) }.distinctUntilChanged().collectLatest { (track, playing, _) -> PlayerWidget.show(app, track, playing) }
        }
    }

    fun redrawWidget() { scope.launch { restored.join(); PlayerWidget.show(app, items.getOrNull(index), _ui.value.isPlaying) } }

    private fun savePlace() {
        val url = items.getOrNull(index)?.url ?: return
        val at = position()
        scope.launch(Dispatchers.IO) { store.savePlace(url, at) }
    }

    /** Bring back the queue of last time, ready to go on where it stopped but not playing. */
    private suspend fun restore() {
        val q = withContext(Dispatchers.IO) { store.load() } ?: return
        if (items.isNotEmpty() || pendingOnConnect != null) return   // something was started in the meantime
        items = q.items; order = q.order; orderPos = q.pos; index = order[orderPos]; shuffle = q.shuffle; repeat = q.repeat; resumeAt = q.atMs
        controller?.repeatMode = if (repeat == 2) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        _ui.update {
            it.copy(
                items = items, order = order, orderPos = orderPos, index = index, shuffle = shuffle, repeat = repeat, source = q.source, hasCurrent = true,
                positionMs = resumeAt, durationMs = items[index].durationSec * 1000, videoMode = videoNow(), turn = it.turn + 1, step = 0,
            )
        }
    }

    /** For the widget: works without the app open, also when its process has only just started. */
    fun outside(action: PlayQueue.() -> Unit) {
        scope.launch {
            restored.join()
            if (controller != null) action() else { pendingOnConnect = { action() }; connect() }
        }
    }

    // ---- lifetime ----

    fun attach() {
        if (viewers++ == 0) {
            if (!resolving) _ui.update { it.copy(error = null) }   // don't re-toast an error from before
            ticker = scope.launch {
                while (true) {
                    val c = controller
                    if (c != null && c.isPlaying && isCurrentLoaded()) {
                        _ui.update { it.copy(positionMs = c.currentPosition.coerceAtLeast(0L), durationMs = if (c.duration > 0) c.duration else it.durationMs) }
                        delay(500)
                    } else delay(1000)
                }
            }
        }
        connect()
        pushState()
        if (items.isEmpty()) scope.launch { restored.join(); if (items.isEmpty()) restore() }   // reopened after it was closed
    }

    fun detach() {
        if (--viewers > 0) return
        ticker?.cancel(); ticker = null
        releaseIfIdle()
    }

    /** With no UI and nothing loaded, let go of PlaybackService so it can stop. */
    private fun releaseIfIdle() {
        if (viewers == 0 && (items.isEmpty() || (!isCurrentLoaded() && !resolving))) disconnect()
    }

    private fun connect() {
        if (future != null) return
        PlaybackService.queueOwnerAlive = true
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).setListener(commandListener).buildAsync()
        future = f
        f.addListener({
            // `future === f` guards against a stale connect landing after a disconnect already
            // swapped in a newer attempt (the stale controller would be a dead one).
            if (future === f) {
                controller = f.get().also {
                    it.addListener(listener)
                    it.repeatMode = if (repeat == 2) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF   // a restarted service starts at OFF
                    if (speed != 1f) it.setPlaybackSpeed(speed)
                }
                pushState()
                // Replay a play request that raced the connection (first tap after a cold launch,
                // or one that arrived while we were rebuilding after a service death).
                pendingOnConnect?.let { pending -> pendingOnConnect = null; pending() }
            }
        }, ContextCompat.getMainExecutor(app))
    }

    private fun disconnect() {
        PlaybackService.queueOwnerAlive = false
        val c = controller
        val f = future
        controller = null
        future = null
        loadedId = null
        queued = null
        c?.removeListener(listener)
        f?.let { MediaController.releaseFuture(it) }
    }

    // ---- what the UI and the media buttons ask for ----

    fun playList(list: List<StreamItem>, startIndex: Int, source: String = "Emma") {
        if (list.isEmpty()) return
        invalidatePrefetch()
        items = list
        index = startIndex.coerceIn(0, list.lastIndex)
        startCycle()
        _ui.update { it.copy(source = source) }
        switchTo(userPlay = true, step = 0)
    }

    /** "Shuffle all": play [list] in shuffle mode, starting from a random track. */
    fun shuffleAll(list: List<StreamItem>, source: String) {
        if (list.isEmpty()) return
        if (!shuffle) {
            shuffle = true
            _ui.update { it.copy(shuffle = true) }
        }
        playList(list, Random.nextInt(list.size), source)
    }

    fun addToQueue(item: StreamItem) {
        if (items.isEmpty()) { playList(listOf(item), 0); return }
        items = items + item
        val newIdx = items.lastIndex
        // Splice the newcomer into the REMAINING portion of the existing order only. The old full
        // rebuild re-shuffled everything on every add: already-played tracks re-entered the upcoming
        // order and the queue the user was looking at visibly re-scrambled.
        order = if (shuffle) {
            val at = orderPos + 1 + Random.nextInt(order.size - orderPos)   // anywhere strictly after the current pointer
            order.toMutableList().apply { add(at, newIdx) }
        } else {
            order + newIdx   // sequential order stays the identity
        }
        invalidatePrefetch()   // the upcoming-next may just have changed
        dropQueued()
        prefetchNext()
        queueNext()
        _ui.update { it.copy(items = items, order = order, orderPos = orderPos) }
    }

    /** Move the queue entry at play position [from] to [to]. */
    fun move(from: Int, to: Int) = edit(QueueState(items, order, orderPos).moved(from, to, shuffle))

    /** Take the entry at play position [at] out of the queue; the current track stays. */
    fun removeAt(at: Int) = edit(QueueState(items, order, orderPos).removed(at))

    private fun edit(q: QueueState<StreamItem>) {
        if (q == QueueState(items, order, orderPos)) return
        items = q.items; order = q.order; orderPos = q.pos; index = order[orderPos]
        invalidatePrefetch()
        dropQueued()
        prefetchNext()
        queueNext()
        _ui.update { it.copy(items = items, index = index, order = order, orderPos = orderPos) }
    }

    /** Play the entry at play position [pos] of the queue as it is. */
    fun jumpTo(pos: Int) { if (pos in order.indices) playAt(pos, userPlay = true, step = 0) }

    /** When the end of the queue is near, add songs like the last one, so the music goes on. */
    private fun extendQueue() {
        if (!similarSongs || repeat != 0 || order.isEmpty() || orderPos < order.lastIndex - 1 || similarJob?.isActive == true) return
        val seed = order.asReversed().firstNotNullOfOrNull { i -> videoIdOf(items[i]) } ?: return   // only the phone's own songs: nothing to go by
        if (seed == similarFor) return
        similarFor = seed
        similarJob = scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { YtMusic.similar(seed) }.getOrDefault(emptyList()) }
            // The queue may have changed while asking.
            if (items.isEmpty() || repeat != 0 || orderPos < order.lastIndex - 1) return@launch
            val have = items.mapNotNullTo(HashSet()) { videoIdOf(it) }
            val new = found.filter { videoIdOf(it) !in have }.take(25)
            if (new.isEmpty()) return@launch
            val from = items.size
            items = items + new
            order = order + new.indices.map { from + it }
            Log.i("PULSE", "queue goes on with ${new.size} similar songs")
            prefetchNext()
            queueNext()
            _ui.update { it.copy(items = items, order = order) }
        }
    }

    /** The YouTube video behind a track; a download knows where it came from. */
    private fun videoIdOf(item: StreamItem): String? {
        val url = if (item.url.startsWith("http")) item.url else DownloadManager.items.value.firstOrNull { it.filePath == item.url }?.url ?: return null
        return runCatching { Uri.parse(url).getQueryParameter("v") }.getOrNull()
    }

    fun setSpeed(v: Float) {
        speed = v
        controller?.setPlaybackSpeed(v)
        _ui.update { it.copy(speed = v) }
    }

    /** Stop playing in [minutes], softly; -1 = when this song ends, 0 = no timer. */
    fun setSleep(minutes: Int) {
        sleepJob?.cancel(); sleepJob = null
        val wasAtEnd = sleepAtEnd
        sleepAtEnd = minutes == -1
        if (isCurrentLoaded()) controller?.volume = 1f   // a fade that was under way
        if (sleepAtEnd) { dropQueued(); controller?.repeatMode = Player.REPEAT_MODE_OFF }
        else if (wasAtEnd) { controller?.repeatMode = if (repeat == 2) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF; queueNext() }
        val at = if (minutes > 0) SystemClock.elapsedRealtime() + minutes * 60_000L else 0L
        _ui.update { it.copy(sleepAt = at, sleepAtEnd = sleepAtEnd) }
        if (at == 0L) return
        sleepJob = scope.launch {
            delay(at - SystemClock.elapsedRealtime() - SLEEP_FADE_MS)
            for (i in 99 downTo 0) { if (isCurrentLoaded()) controller?.volume = i / 100f; delay(SLEEP_FADE_MS / 100) }
            controller?.pause()
            controller?.volume = 1f
            _ui.update { it.copy(sleepAt = 0L) }
        }
    }

    fun next() = advance(auto = false)

    /** The track before this one, however far this one has played (the cover was swiped, not the button pressed). */
    fun prevTrack() { if (orderPos > 0) playAt(orderPos - 1, userPlay = true, step = -1) }

    fun prev() {
        if (items.isEmpty()) return
        // Media convention: more than 3s into the track, "previous" restarts the current track instead of skipping.
        if (position() > 3000L) { seekTo(0); return }
        when {
            orderPos > 0 -> playAt(orderPos - 1, userPlay = true, step = -1)   // the order prefix IS the played history, so shuffle-prev retraces actual plays
            repeat == 1 -> playAt(order.lastIndex, userPlay = true, step = -1)
            else -> controller?.seekTo(0)          // at the first track: restart it rather than a dead no-op
        }
    }

    fun toggleShuffle() {
        shuffle = !shuffle
        if (items.isNotEmpty() && order.isNotEmpty()) {
            if (shuffle) {
                // Shuffle ON: history + current stay exactly where they are; only the not-yet-played
                // remainder is shuffled, so nothing already heard re-enters this cycle.
                order = order.take(orderPos + 1) + order.drop(orderPos + 1).shuffled()
            } else {
                // Shuffle OFF: back to the natural queue order, pointer on the current track.
                order = items.indices.toList()
                orderPos = index
            }
        }
        invalidatePrefetch()   // the upcoming-next likely changed
        dropQueued()
        prefetchNext()
        queueNext()
        _ui.update { it.copy(shuffle = shuffle, order = order, orderPos = orderPos) }
    }

    fun cycleRepeat() {
        repeat = (repeat + 1) % 3
        // Repeat-one loops inside the player itself, so a finished track never passes through STATE_ENDED
        // (the gap that knocked playback out of the foreground). The queued next track has to go: with
        // repeat-one it isn't next, and leaving repeat-one (or entering repeat-all) changes what is.
        controller?.repeatMode = if (repeat == 2 && !sleepAtEnd) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        dropQueued()
        queueNext()
        extendQueue()
        _ui.update { it.copy(repeat = repeat) }
    }

    fun togglePlay() {
        val c = controller ?: return
        if (items.isEmpty()) return
        // Decide on playback INTENT (playWhenReady), not c.isPlaying: while the next track resolves or buffers,
        // isPlaying is false even though playback will start — pausing must still work in that window.
        val live = c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED
        when {
            c.playWhenReady && (live || resolving) -> c.pause()
            resolving -> wantPlay(c)   // it starts when the stream arrives
            // Nothing of the current track is playable (we gave up, or the service restarted): load it.
            // An empty player asked to play answers a moment later by jumping to the start: fill it first, then play.
            !isCurrentLoaded() -> { failures.reset(); if (c.mediaItemCount == 0) playOnceLoaded = true else wantPlay(c); load(position()) }
            // ENDED keeps playWhenReady, so play() alone is a dead no-op there — restart the track instead.
            c.playbackState == Player.STATE_ENDED -> { c.seekTo(0); wantPlay(c) }
            // After a fatal error the player sits in IDLE, where play() can't do anything without a prepare —
            // resolve the track again and resume where it stopped.
            c.playbackState == Player.STATE_IDLE -> { val at = position(); failures.reset(); wantPlay(c); load(at) }
            else -> wantPlay(c)
        }
    }

    /** Fully stop and clear the queue (fired by the notification Close button). Resets the UI so the mini-player disappears. */
    fun clearAll() {
        savePlace()
        similarJob?.cancel(); similarFor = null
        setSleep(0)
        resumeAt = 0L
        playOnceLoaded = false
        resolveJob?.cancel()
        invalidatePrefetch()
        dropQueued()
        pendingOnConnect = null
        failures.reset()
        loadedId = null
        // Emptied BEFORE the player is: nothing the clearing emits can find a track to advance to.
        items = emptyList(); index = 0; order = emptyList(); orderPos = 0; videoChoice = null; shuffle = false; repeat = 0
        controller?.let { it.repeatMode = Player.REPEAT_MODE_OFF; it.stop(); it.clearMediaItems(); it.volume = 1f }   // stops playback + removes the media notification
        _ui.update { PlayerUi(videoMode = videoNow(), turn = it.turn, speed = speed) }
        scope.launch(Dispatchers.Main) { releaseIfIdle() }   // posted: we may be inside a controller callback
    }

    fun toggleVideoMode() {
        val item = items.getOrNull(index) ?: return
        videoChoice = !videoFor(item)
        noVideoUrl = null   // asked again: look again
        _ui.update { it.copy(videoMode = videoNow()) }
        // No prefetch invalidation needed: cached StreamData carries BOTH audio and video URLs, and
        // the re-resolve below is a cache hit — so an audio<->video switch is near-instant.
        load(position())
    }

    fun player(): Player? = controller
    fun seekTo(ms: Long) {
        if (isCurrentLoaded()) controller?.seekTo(ms.coerceAtLeast(0L))
        else if (items.isNotEmpty() && !resolving) { resumeAt = ms.coerceAtLeast(0L); _ui.update { it.copy(positionMs = resumeAt) } }
    }

    // ---- moving through the queue ----

    /**
     * Start a play cycle at `index`. Sequential: identity order with the pointer on `index` (tracks
     * before it count as played, so prev walks into them). Shuffle: `index` pinned first, the rest
     * shuffled ONCE — the upcoming order then stays fixed for the whole cycle.
     */
    private fun startCycle() {
        if (shuffle && items.size > 1) {
            order = listOf(index) + items.indices.filter { it != index }.shuffled()
            orderPos = 0
        } else {
            order = items.indices.toList()
            orderPos = index
        }
    }

    private fun playAt(pos: Int, userPlay: Boolean, step: Int) {
        if (order.isEmpty()) return
        orderPos = pos.coerceIn(0, order.lastIndex)
        index = order[orderPos]
        switchTo(userPlay, step)
    }

    /** Step forward through the play order, honoring shuffle + repeat. auto=true means nobody pressed Next. */
    private fun advance(auto: Boolean) {
        Log.i("PULSE", "advance(auto=$auto): orderPos=$orderPos/${order.lastIndex} items=${items.size} shuffle=$shuffle repeat=$repeat")
        if (items.isEmpty()) return
        // The next track is already loaded in the player: jump onto it (instant, no network). seekTo(index, pos)
        // is used because the service's QueuePlayer turns seekToNext* into another ADVANCE broadcast.
        val c = controller
        if (queued != null && c != null && c.mediaItemCount > 1 && c.playbackState != Player.STATE_IDLE) {
            c.seekTo(c.currentMediaItemIndex + 1, 0L)
            if (!auto) { failures.reset(); wantPlay(c) }
            return
        }
        when {
            orderPos < order.lastIndex -> playAt(orderPos + 1, userPlay = !auto, step = 1)
            repeat == 1 -> {
                // Repeat-all wrap-around starts a FRESH cycle: under shuffle that's a full reshuffle
                // (this is the one moment re-shuffling is correct); sequential just starts over on top.
                order = if (shuffle && items.size > 1) {
                    items.indices.shuffled().toMutableList().apply {
                        if (first() == index) add(removeAt(0))   // don't open the new cycle with the track that just closed the old one
                    }
                } else items.indices.toList()
                playAt(0, userPlay = !auto, step = 1)
            }
            // End of order, no repeat: stop (manual next is a no-op, not a restart). When the queue ran out on
            // its own, pause so PlaybackService's foreground hold lets go; togglePlay's ENDED branch still restarts.
            else -> if (auto) c?.pause()
        }
    }

    /**
     * The current track changed (items/order/index already say which): silence the old one and load the new one.
     * [userPlay] = the user asked for this track, so it should start; an automatic move keeps whatever the user
     * last chose.
     */
    private fun switchTo(userPlay: Boolean, step: Int) {
        val item = items.getOrNull(index) ?: return
        resolveJob?.cancel()
        dropQueued()
        loadedId = null
        resumeAt = 0L
        if (userPlay) playOnceLoaded = false   // else: the wish to play goes over to the next track
        if (userPlay) failures.reset() else failures.onTrackChanged()
        _ui.update {
            it.copy(
                items = items, index = index, hasCurrent = true, videoMode = videoNow(),
                positionMs = 0L, durationMs = item.durationSec * 1000,
                order = order, orderPos = orderPos, turn = it.turn + 1, step = step,
            )
        }
        val c = controller
        if (c == null) {
            // Controller still connecting (cold start): park the whole request — the old silent `return`
            // here was why the first tap after launch sometimes never started anything.
            _ui.update { it.copy(loading = true, error = null) }
            pendingOnConnect = { switchTo(userPlay, step) }
            connect()
            return
        }
        // Muted, not paused: pause is the user's "don't play" and must stay theirs, and a player that stays
        // ready keeps PlaybackService in the foreground and its pause button working while the stream resolves.
        // setCurrent() turns the sound back on.
        c.volume = 0f
        if (userPlay) wantPlay(c)
        load()
    }

    /** Resolve the current track and put it in the player. Never starts or stops playback by itself. */
    private fun load(resumePositionMs: Long = 0L, forceRefresh: Boolean = false) {
        val item = items.getOrNull(index) ?: return
        resolveJob?.cancel()
        dropQueued()   // setMediaItem below replaces the whole playlist; a queued next would be stale anyway
        val c = controller
        if (c == null) {
            _ui.update { it.copy(loading = true, error = null) }
            pendingOnConnect = { load(resumePositionMs, forceRefresh) }
            connect()
            return
        }
        // Offline sources play directly, never via the network extractor: downloads and device-library
        // tracks store a MediaStore content:// uri in `url` (pre-Q or not-yet-published downloads, a raw path).
        // A download moved to shared storage while it sat in this queue plays from where it went.
        val directUri = localUri(item)
        if (directUri != null) {
            _ui.update { it.copy(loading = false, error = null) }
            setCurrent(c, item, Source(directUri), resumePositionMs)
            return
        }
        _ui.update { it.copy(loading = true, error = null) }
        resolveJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                // After a player error the cached URL is exactly what died — drop it so the resolver
                // can't hand it straight back.
                if (forceRefresh) StreamResolver.evict(item.url)
                // Cache hit returns instantly (prefetch warmed it); a miss takes the fast iOS path with
                // NewPipe as fallback. One retry after a short pause: network hiccups are routinely
                // transient, and a raw first-try exception used to leave the tap looking like it did nothing.
                runCatching { StreamResolver.resolve(item.url) }
                    .recoverCatching { delay(750); StreamResolver.resolve(item.url) }
            }
            result.onSuccess { data ->
                startResolved(item, data, resumePositionMs)
            }.onFailure { e ->
                Log.e("PULSE", "streamInfo failed for ${item.url}", e)
                skipUnloadable("Couldn't load this track")
            }
        }
        pushState()
    }

    /** Hand a resolved stream to the player. Whether it then plays is the player's playWhenReady. */
    private fun startResolved(item: StreamItem, data: StreamData, resumePositionMs: Long) {
        // Staleness guard: this can run LATE — as a queued coroutine continuation that slipped past
        // resolveJob.cancel() (the cancel only bites at suspension points), or as a pendingOnConnect
        // replay. If the notification's Close (clearAll) emptied the queue, or the user jumped to a
        // different track, in the meantime, a stale setMediaItem here would resurrect playback —
        // and re-post the just-dismissed notification — after teardown.
        if (items.getOrNull(index) !== item) return
        if (videoFor(item) && data.videoUrl == null && data.videoOnlyUrl == null) {
            noVideoUrl = item.url   // before the source is picked: show the cover, not a black box
            if (videoChoice == true) _ui.update { it.copy(error = "This track has no video") }
        }
        val source = sourceFor(data, videoFor(item))
        if (source == null) {
            // Genuinely no stream in the resolved data — distinct from "controller missing" (below),
            // which used to be collapsed into this same misleading message.
            Log.e("PULSE", "No playable stream for ${item.url}")
            skipUnloadable("No playable stream for this track")
            return
        }
        val c = controller
        if (c == null) {
            // Controller not connected (resolution outran the cold-start connection): park the already-
            // resolved stream and load it the moment the connection lands — no re-resolve, no fake error.
            pendingOnConnect = { startResolved(item, data, resumePositionMs) }
            return
        }
        setCurrent(c, item, source, resumePositionMs)
        _ui.update { it.copy(loading = false, error = if (noVideoUrl == item.url) it.error else null, videoMode = videoNow()) }
    }

    private fun setCurrent(c: MediaController, item: StreamItem, source: Source, resumePositionMs: Long) {
        val id = "t${++loadSeq}"
        loadedId = id
        c.setMediaItem(mediaItemFor(item, source, id), resumePositionMs)
        c.volume = 1f
        c.prepare()
        resumeAt = 0L
        if (playOnceLoaded) { playOnceLoaded = false; wantPlay(c) }
    }

    /** The current track can't be had: move on, or give up once too many have failed in a row. */
    private fun skipUnloadable(message: String) {
        if (!failures.onLoadFailed()) { giveUp(); return }
        // Bad track (or a deleted local file whose retry fell through here): surface it and move on.
        _ui.update { it.copy(loading = false, error = message) }
        advance(auto = true)
    }

    private fun giveUp() {
        playOnceLoaded = false
        controller?.pause()   // releases PlaybackService's between-tracks foreground hold
        _ui.update { it.copy(loading = false, error = "Playback stopped — check your connection") }
    }

    private fun wantPlay(c: MediaController) {
        ownPlay = true
        c.play()
        ownPlay = false
    }

    private fun isCurrentLoaded(): Boolean = loadedId != null && controller?.currentMediaItem?.mediaId == loadedId

    /** Where the CURRENT track is: where it will start unless it is the one in the player (never another song's position). */
    private fun position(): Long =
        controller?.takeIf { isCurrentLoaded() }?.currentPosition?.coerceAtLeast(0L) ?: resumeAt

    private fun videoFor(item: StreamItem): Boolean =
        item.url != noVideoUrl && (videoChoice ?: (preferVideo && item.url.startsWith("http")))
    private fun videoNow(): Boolean = items.getOrNull(index)?.let(::videoFor) ?: (videoChoice ?: false)

    // ---- the upcoming track ----

    /**
     * Warm StreamResolver's cache with the next TWO upcoming tracks while the current one plays.
     * Best-effort and invisible on failure — the normal resolve path just does the work later.
     * StreamData carries both the audio and video URLs, so a videoMode toggle can't stale the cache;
     * invalidation triggers (queue mutation / shuffle toggle) only cancel in-flight warming, because
     * cache entries are keyed by watch URL and stay valid no matter how the order changes around them.
     */
    private fun prefetchNext() {
        if (order.isEmpty()) return
        val targets = (1..2).mapNotNull { step ->
            val pos = orderPos + step
            when {
                pos <= order.lastIndex -> order[pos]
                // Sequential repeat-all wraps predictably; a shuffle wrap reshuffles first, so there
                // is no knowable "next" to warm there.
                repeat == 1 && !shuffle -> order[pos % order.size]
                else -> null
            }
        }
            .mapNotNull { items.getOrNull(it) }
            .filter { it.url.startsWith("http") }   // local files / content uris: nothing to resolve
            .distinctBy { it.url }
        if (targets.isEmpty()) return
        if (prefetchJob?.isActive == true) return
        prefetchJob = scope.launch {
            withContext(Dispatchers.IO) {
                for (t in targets) {
                    if (!isActive) break
                    runCatching { StreamResolver.resolve(t.url) }   // warms the shared cache; failure just means the live resolve pays later
                }
            }
        }
    }

    private fun invalidatePrefetch() {
        prefetchJob?.cancel(); prefetchJob = null
    }

    /**
     * Hand the upcoming track to the player as a second media item (see [queued]). Uses the same
     * resolver cache prefetchNext() warms, so this is usually instant. Best-effort: when it can't
     * (resolve failed, repeat-one, end of the queue), the old ENDED -> advance() path still works.
     */
    private fun queueNext() {
        val c = controller ?: return
        if (queued != null || queueJob?.isActive == true) return
        if (resolving || repeat == 2 || sleepAtEnd || items.isEmpty() || order.isEmpty() || !isCurrentLoaded()) return
        if (c.mediaItemCount != 1 || c.playbackState == Player.STATE_IDLE || c.playbackState == Player.STATE_ENDED) return
        val pos: Int
        var wrap: List<Int>? = null
        when {
            orderPos < order.lastIndex -> pos = orderPos + 1
            repeat == 1 -> {
                // Opening the next repeat-all cycle: build its order now (same rule as advance()) so the
                // first track of the new cycle can be queued too.
                wrap = if (shuffle && items.size > 1) {
                    items.indices.shuffled().toMutableList().apply { if (first() == index) add(removeAt(0)) }
                } else items.indices.toList()
                pos = 0
            }
            else -> return
        }
        val item = items.getOrNull((wrap ?: order)[pos]) ?: return
        val seq = ++queueSeq
        val curIndex = index
        val curPos = orderPos
        val token = "q$seq"
        val video = videoFor(item)
        queueJob = scope.launch {
            val source: Source = localUri(item)?.let { Source(it) } ?: withContext(Dispatchers.IO) {
                    fun pick() = runCatching { StreamResolver.resolve(item.url) }.getOrNull()?.let { sourceFor(it, video) }
                    val first = pick() ?: return@withContext null
                    if (StreamResolver.isServed(first.uri.toString())) return@withContext first
                    // Refused (403): fetch a fresh URL once now, instead of a silent gap + error-retry at the switch.
                    Log.i("PULSE", "queued url refused, re-resolving ${item.title}")
                    StreamResolver.evict(item.url)
                    pick() ?: first
            } ?: return@launch
            val cc = controller ?: return@launch
            // Anything that moved (skip, new queue, shuffle, close) since this started makes the pick stale.
            if (seq != queueSeq || index != curIndex || orderPos != curPos || cc.mediaItemCount != 1) return@launch
            if (cc.playbackState == Player.STATE_IDLE || cc.playbackState == Player.STATE_ENDED) return@launch
            cc.addMediaItem(mediaItemFor(item, source, token))
            queued = Queued(token, pos, wrap)
            Log.i("PULSE", "queued next: pos=$pos ${item.title}")
        }
    }

    /** Take the queued next track back out of the player (the order or repeat mode changed under it). */
    private fun dropQueued() {
        queueSeq++
        queueJob?.cancel(); queueJob = null
        if (queued == null) return
        queued = null
        controller?.let { c ->
            val from = c.currentMediaItemIndex + 1
            if (c.mediaItemCount > from) c.removeMediaItems(from, c.mediaItemCount)
        }
    }

    /** Downloads and on-device tracks play straight from storage; null for anything that needs resolving. */
    private fun localUri(item: StreamItem): Uri? {
        val location = DownloadManager.currentLocation(item.url)
        return when {
            location.startsWith("content://") -> Uri.parse(location)
            else -> runCatching { File(location) }.getOrNull()?.takeIf { it.exists() }?.let { Uri.fromFile(it) }
        }
    }

    /** Sound only, or picture and sound: one file when YouTube has it, else the two streams to join. Null = nothing playable. */
    private fun sourceFor(data: StreamData, video: Boolean): Source? = when {
        video && data.videoUrl != null -> Source(Uri.parse(data.videoUrl))
        data.audioUrl == null -> null
        else -> Source(Uri.parse(data.audioUrl), if (video) data.videoOnlyUrl else null)
    }

    private fun mediaItemFor(item: StreamItem, source: Source, mediaId: String): MediaItem =
        MediaItem.Builder()
            .setUri(source.uri)
            .setMediaId(mediaId)
            .setCustomCacheKey(SongCache.keyFor(item.url, source.uri))
            .setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    // Needed for the extras: on its way to the service, Media3 1.2.1 drops request metadata that has
                    // no media URI or search query (it counts as empty), and the picture was lost with it.
                    .setMediaUri(source.uri)
                    .setExtras(source.picture?.let { Bundle().apply { putString(EXTRA_PICTURE_URL, it); putString(EXTRA_PICTURE_KEY, SongCache.keyFor(item.url, Uri.parse(it))) } })
                    .build()
            )
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.uploader)
                    .setArtworkUri(item.thumbnailUrl?.let { Uri.parse(it) })
                    .build()
            )
            .build()

    private fun pushState() {
        val c = controller ?: return
        val live = c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED
        val loaded = isCurrentLoaded()
        _ui.update {
            it.copy(
                items = items,
                index = index,
                // Playback INTENT, not c.isPlaying: raw isPlaying is false for the whole resolve/buffering window
                // after a skip, which made every advanced-to track look like it arrived paused (and a tap
                // on the seemingly-paused button then couldn't pause it).
                isPlaying = c.playWhenReady && (live || resolving),
                positionMs = position(),
                durationMs = if (loaded && c.duration > 0) c.duration else (items.getOrNull(index)?.durationSec?.times(1000) ?: 0L),
                hasCurrent = items.getOrNull(index) != null,
                videoMode = videoNow(),
            )
        }
    }
}
