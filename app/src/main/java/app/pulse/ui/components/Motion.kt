package app.pulse.ui.components

import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.pulse.core.coverColors
import app.pulse.ui.theme.Line20
import app.pulse.ui.theme.Red
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** For anything that follows the finger and then settles: no bounce, quick. For values that run from 0 to 1. */
val SettleSpring: SpringSpec<Float> = spring(Spring.DampingRatioNoBouncy, 380f, 0.0005f)
/** The same for distances in pixels: done at half a pixel, not after an invisible crawl. */
fun slide(damping: Float = Spring.DampingRatioNoBouncy, stiffness: Float = 380f): SpringSpec<Float> = spring(damping, stiffness, 0.5f)
private val PressSpring: SpringSpec<Float> = spring(0.5f, 700f)

/** The short tick the phone gives for a key press. It follows the phone's own touch-feedback setting. */
fun View.tick() { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

/** clickable that shrinks a little while pressed and springs back. Goes before background(), so all of it moves. */
fun Modifier.bouncyClick(shape: Shape = RectangleShape, to: Float = 0.94f, haptic: Boolean = false, enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) to else 1f, PressSpring, label = "press")
    val view = LocalView.current
    graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(shape)
        .clickable(source, LocalIndication.current, enabled = enabled) { if (haptic) view.tick(); onClick() }
}

// ---- play <-> pause ----

private val PlayLeft = listOf(Offset(.30f, .18f), Offset(.57f, .345f), Offset(.57f, .655f), Offset(.30f, .82f))
private val PlayRight = listOf(Offset(.57f, .345f), Offset(.83f, .5f), Offset(.83f, .5f), Offset(.57f, .655f))
private val PauseLeft = listOf(Offset(.26f, .22f), Offset(.41f, .22f), Offset(.41f, .78f), Offset(.26f, .78f))
private val PauseRight = listOf(Offset(.59f, .22f), Offset(.74f, .22f), Offset(.74f, .78f), Offset(.59f, .78f))

/** One shape that folds between a triangle and two bars. */
@Composable
fun PlayPauseIcon(playing: Boolean, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    val t by animateFloatAsState(if (playing) 1f else 0f, spring(0.8f, 500f), label = "playPause")
    val path = remember { Path() }
    Canvas(modifier.size(size).semantics { contentDescription = "play/pause" }) {
        path.reset()
        for ((a, b) in listOf(PlayLeft to PauseLeft, PlayRight to PauseRight)) {
            a.indices.forEach { i ->
                val x = lerp(a[i].x, b[i].x, t) * this.size.width
                val y = lerp(a[i].y, b[i].y, t) * this.size.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
        drawPath(path, tint)
        drawPath(path, tint, style = Stroke(this.size.width * 0.07f, join = StrokeJoin.Round))   // rounds the corners
    }
}

// ---- seek bar ----

/**
 * The played part is a wave that runs while music plays, lies flat when it stops, and swells under the finger.
 * [positionMs] arrives twice a second; in between the bar moves on by itself. [live] = false stops all drawing work.
 */
@Composable
fun WaveSeekBar(positionMs: Long, durationMs: Long, playing: Boolean, live: Boolean, onScrub: (Long?) -> Unit, onSeek: (Long) -> Unit, modifier: Modifier = Modifier, speed: Float = 1f) {
    val dur by rememberUpdatedState(durationMs)
    val scrub by rememberUpdatedState(onScrub)
    val seek by rememberUpdatedState(onSeek)
    var drag by remember { mutableStateOf<Float?>(null) }
    var shown by remember { mutableFloatStateOf(positionMs.toFloat()) }
    var phase by remember { mutableFloatStateOf(0f) }
    val anchor = remember { LongArray(2) }   // the last reported position, and when it came
    remember(positionMs) { anchor[0] = positionMs; anchor[1] = System.nanoTime(); positionMs }
    val moving = playing && live
    LaunchedEffect(moving, speed, positionMs.takeIf { !moving }) {
        if (!moving) { shown = positionMs.toFloat(); return@LaunchedEffect }
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            val dt = (now - last) / 1e9f; last = now
            phase = (phase + dt * 5f) % (2 * PI.toFloat())
            // At most 0.7 s past the last report: if the reports stop, the song has too (buffering).
            val want = anchor[0] + (((System.nanoTime() - anchor[1]) / 1_000_000L).coerceIn(0, 700) * speed).toLong()
            shown = if (abs(want - shown) > 1500f) want.toFloat() else shown + (want - shown) * 0.2f
        }
    }
    val wave by animateFloatAsState(if (playing) 1f else 0f, tween(450), label = "wave")
    val grip by animateFloatAsState(if (drag != null) 1f else 0f, spring(0.6f, 500f), label = "grip")
    val path = remember { Path() }
    Canvas(
        modifier.fillMaxWidth().height(40.dp)
            .semantics {
                contentDescription = "seek bar"
                progressBarRangeInfo = ProgressBarRangeInfo(if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f, 0f..1f)
                setProgress { f -> if (dur > 0) seek((f * dur).toLong()); dur > 0 }
            }
            .pointerInput(Unit) { detectTapGestures { if (dur > 0) seek((it.x / size.width * dur).toLong()) } }
            .pointerInput(Unit) {
                fun at(x: Float) { (x / size.width).coerceIn(0f, 1f).let { drag = it; scrub((it * dur).toLong()) } }
                detectHorizontalDragGestures(
                    onDragStart = { if (dur > 0) at(it.x) },
                    onDragEnd = { drag?.let { shown = it * dur; anchor[0] = shown.toLong(); anchor[1] = System.nanoTime(); seek(shown.toLong()) }; drag = null; scrub(null) },
                    onDragCancel = { drag = null; scrub(null) },
                ) { change, _ -> if (drag != null) { change.consume(); at(change.position.x) } }
            },
    ) {
        val mid = size.height / 2
        val line = lerp(3.dp.toPx(), 5.dp.toPx(), grip)
        val x = size.width * (drag ?: if (dur > 0) (shown / dur).coerceIn(0f, 1f) else 0f)
        val amp = lerp(3.5.dp.toPx(), 6.dp.toPx(), grip) * wave
        val gap = 7.dp.toPx()
        if (x + gap < size.width) drawLine(Line20, Offset(x + gap, mid), Offset(size.width, mid), line, StrokeCap.Round)
        path.reset(); path.moveTo(0f, mid + amp * sin(-phase))
        val length = 26.dp.toPx(); val step = 2.dp.toPx()
        var px = 0f
        while (px < x - gap) {
            px += step
            val calm = ((x - px) / (length * 0.8f)).coerceIn(0f, 1f)   // settles flat where it meets the handle
            path.lineTo(px, mid + amp * calm * sin(px / length * 2 * PI.toFloat() - phase))
        }
        if (px > 0f) drawPath(path, Red, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val h = lerp(18.dp.toPx(), 28.dp.toPx(), grip); val w = lerp(4.dp.toPx(), 6.dp.toPx(), grip)
        drawRoundRect(Red, Offset(x - w / 2, mid - h / 2), Size(w, h), CornerRadius(w / 2))
    }
}

// ---- background in the cover's colours ----

private val NoCover = intArrayOf(0xFF2A2A2A.toInt(), 0xFF1C1C1C.toInt(), 0xFF141414.toInt())
private val colorCache = LruCache<String, IntArray>(100)

@Composable
fun rememberCoverColors(url: String?): IntArray {
    val context = LocalContext.current
    val colors by produceState(url?.let(colorCache::get) ?: NoCover, url) {
        if (url == null) { value = NoCover; return@produceState }
        colorCache[url]?.let { value = it; return@produceState }
        val r = context.imageLoader.execute(ImageRequest.Builder(context).data(url).size(48).allowHardware(false).build())
        val bmp = ((r as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return@produceState
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        value = coverColors(px).also { colorCache.put(url, it) }
    }
    return colors
}

/** Three soft lights in the cover's colours, drifting slowly while [moving]; the colours melt into the next cover's. */
@Composable
fun CoverBackdrop(url: String?, moving: Boolean, modifier: Modifier = Modifier) {
    val c = rememberCoverColors(url)
    val a by animateColorAsState(Color(c[0]), tween(900), label = "c0")
    val b by animateColorAsState(Color(c[1]), tween(900), label = "c1")
    val d by animateColorAsState(Color(c[2]), tween(900), label = "c2")
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(moving) {
        if (!moving) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            // A slow drift needs no more than 30 steps a second.
            if (now - last >= 32_000_000L) { time += ((now - last) / 1e9f).coerceAtMost(0.1f); last = now }
        }
    }
    Canvas(modifier) {
        drawRect(Color(0xFF070707))
        fun light(color: Color, x: Float, y: Float, r: Float) {
            val at = Offset(x * size.width, y * size.height)
            val radius = r * size.height
            drawRect(Brush.radialGradient(0f to color.copy(alpha = 0.95f), 0.5f to color.copy(alpha = 0.45f), 1f to Color.Transparent, center = at, radius = radius))
        }
        light(d, 0.5f + 0.35f * cos(time * 0.13f), 0.75f + 0.12f * sin(time * 0.17f), 0.55f)
        light(b, 0.85f + 0.25f * sin(time * 0.19f + 1f), 0.35f + 0.15f * cos(time * 0.15f), 0.55f)
        light(a, 0.2f + 0.25f * cos(time * 0.21f), 0.12f + 0.12f * sin(time * 0.16f + 2f), 0.65f)
        drawRect(Brush.verticalGradient(0f to Color(0x33000000), 0.55f to Color(0x40000000), 1f to Color(0xB3000000)))
    }
}
