package app.pulse.playback

import android.content.Context
import android.media.audiofx.Equalizer
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ln
import kotlin.math.roundToInt

/** [levels] in decibels, one per band of this phone's equalizer. */
@Immutable
data class EqState(val on: Boolean = false, val levels: List<Float> = emptyList(), val preset: String? = "Flat")

/** What this phone's equalizer offers: the middle of each band in hertz, and how far a band can go up or down. */
@Immutable
data class EqBands(val hertz: List<Int>, val maxDb: Float)

/** Curves as gains (share of the most a band can do) at these frequencies; a phone's own bands are read off in between. */
private val AT = listOf(60, 230, 910, 3600, 14000)
val EQ_PRESETS: Map<String, List<Float>> = linkedMapOf(
    "Flat" to listOf(0f, 0f, 0f, 0f, 0f),
    "Bass" to listOf(.55f, .35f, 0f, 0f, .05f),
    "Vocal" to listOf(-.15f, 0f, .3f, .3f, .05f),
    "Bright" to listOf(0f, -.05f, 0f, .3f, .45f),
    "Party" to listOf(.4f, .15f, -.1f, .2f, .35f),
    "Soft" to listOf(.15f, .1f, 0f, -.15f, -.3f),
)

fun presetLevels(preset: String, bands: EqBands): List<Float> {
    val curve = EQ_PRESETS[preset] ?: return bands.hertz.map { 0f }
    return bands.hertz.map { hz ->
        val i = AT.indexOfLast { it <= hz }
        val share = when {
            i < 0 -> curve.first()
            i == AT.lastIndex -> curve.last()
            else -> { val t = ln(hz.toFloat() / AT[i]) / ln(AT[i + 1].toFloat() / AT[i]); curve[i] + (curve[i + 1] - curve[i]) * t }
        }
        share * bands.maxDb
    }
}

/** The phone's own equalizer, attached to the player's sound. The settings outlive the player. */
object SoundEq {
    private val _state = MutableStateFlow(EqState())
    val state = _state.asStateFlow()
    private val _bands = MutableStateFlow<EqBands?>(null)
    /** Null until the player runs, or when this phone has no equalizer. */
    val bands = _bands.asStateFlow()
    private var fx: Equalizer? = null
    private var app: Context? = null

    fun attach(context: Context, session: Int) {
        app = context.applicationContext
        val prefs = app!!.getSharedPreferences("equalizer", Context.MODE_PRIVATE)
        release()
        val e = runCatching { Equalizer(0, session) }.onFailure { Log.w("PULSE", "no equalizer on this phone", it) }.getOrNull() ?: return
        fx = e
        val b = EqBands((0 until e.numberOfBands).map { e.getCenterFreq(it.toShort()) / 1000 }, e.bandLevelRange[1] / 100f)
        _bands.value = b
        val saved = prefs.getString("levels", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == b.hertz.size }
        _state.value = EqState(prefs.getBoolean("on", false), saved ?: b.hertz.map { 0f }, prefs.getString("preset", "Flat")?.ifEmpty { null })
        apply()
    }

    fun release() { runCatching { fx?.release() }; fx = null }

    fun setOn(on: Boolean) = change(_state.value.copy(on = on))
    fun pick(preset: String) { _bands.value?.let { change(EqState(true, presetLevels(preset, it), preset)) } }
    fun setLevel(band: Int, db: Float) {
        val max = _bands.value?.maxDb ?: return
        change(EqState(true, _state.value.levels.mapIndexed { i, v -> if (i == band) db.coerceIn(-max, max) else v }, null))
    }

    private fun change(s: EqState) {
        _state.value = s
        apply()
        app?.getSharedPreferences("equalizer", Context.MODE_PRIVATE)?.edit()
            ?.putBoolean("on", s.on)?.putString("levels", s.levels.joinToString(","))?.putString("preset", s.preset.orEmpty())?.apply()
    }

    private fun apply() {
        val e = fx ?: return; val s = _state.value
        runCatching {
            s.levels.forEachIndexed { i, db -> e.setBandLevel(i.toShort(), (db * 100).roundToInt().toShort()) }
            e.setEnabled(s.on)
        }.onFailure { Log.w("PULSE", "equalizer refused", it) }
    }
}

/** How loud a song is at [atMs] of [lengthMs] when songs fade out and in over [fadeMs]. */
fun fadeGain(atMs: Long, lengthMs: Long, fadeMs: Long): Float {
    if (fadeMs <= 0 || lengthMs < fadeMs * 4) return 1f   // off, or too short to fade
    val out = (lengthMs - atMs).toFloat() / fadeMs
    val into = (atMs + 150f) / (fadeMs / 2f)              // coming in is quicker than going out
    return minOf(out, into, 1f).coerceIn(0f, 1f)
}

/** Fades each song out and the next one in. Works on [inner]'s volume; the volume the app asks for comes on top. */
class SongFader(private val inner: Player) {
    companion object { @Volatile var fadeMs = 0L }

    private val handler = Handler(Looper.getMainLooper())
    private var wanted = 1f
    private var gain = 1f

    fun setVolume(v: Float) { wanted = v; push() }
    fun volume() = wanted
    private fun push() { inner.volume = wanted * gain }

    private val step = object : Runnable {
        override fun run() {
            val length = inner.duration; val at = inner.currentPosition
            // Repeat-one loops the same song: no fading there.
            val g = if (length <= 0 || inner.repeatMode == Player.REPEAT_MODE_ONE) 1f else fadeGain(at, length, fadeMs)
            if (g != gain) { gain = g; push() }
            if (inner.isPlaying) handler.postDelayed(this, if (fadeMs == 0L) 1000 else if (g < 1f || length - at < fadeMs + 600) 40 else 250)
        }
    }

    fun start() {
        inner.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_TIMELINE_CHANGED)) {
                    handler.removeCallbacks(step); step.run()
                }
            }
        })
    }

    fun stop() = handler.removeCallbacks(step)
}
