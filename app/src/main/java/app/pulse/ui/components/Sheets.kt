package app.pulse.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import app.pulse.ui.theme.Bg1
import app.pulse.ui.theme.Tx4
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Where this really is on screen, also when part of it is cut off (boundsInRoot would report only the visible part). */
fun LayoutCoordinates.rectInRoot(): Rect = Rect(positionInRoot(), size.toSize())

private const val FLING = 900f   // px/s: faster than this decides by itself

/**
 * The full player as one movement: [progress] 0 = the mini player, 1 = full screen, and everything in between
 * follows the finger. The mini player and the player report where their covers are, so the cover can travel.
 */
@Stable
class PlayerSheetState(private val scope: CoroutineScope) {
    val progress = Animatable(0f).apply { updateBounds(0f, 1f) }
    /** Where it is, or is heading. */
    var open by mutableStateOf(false)
        private set
    /** How far the sheet's top edge travels: the mini player's distance from the top of the screen. */
    var travel by mutableFloatStateOf(1f)
    var miniArt by mutableStateOf<Rect?>(null)
    var fullArt by mutableStateOf<Rect?>(null)
    val shown by derivedStateOf { open || progress.value > 0f }
    val settled by derivedStateOf { progress.value >= 1f }
    /** The cover is on its way (or up): the mini player's own copy hides. */
    val coverAway by derivedStateOf { progress.value > 0f && fullArt != null }

    fun expand(velocity: Float = 0f) = go(true, velocity)
    fun collapse(velocity: Float = 0f) = go(false, velocity)

    private fun go(toOpen: Boolean, velocity: Float) {
        open = toOpen
        scope.launch { progress.animateTo(if (toOpen) 1f else 0f, SettleSpring, -velocity / travel) }
    }

    fun dragBy(dy: Float) { scope.launch { progress.snapTo((progress.value - dy / travel).coerceIn(0f, 1f)) } }

    fun settle(velocity: Float) = when {
        velocity < -FLING -> expand(velocity)
        velocity > FLING -> collapse(velocity)
        else -> go(if (open) progress.value > 0.82f else progress.value > 0.18f, velocity)
    }
}

/** A cover that flies from the card that was tapped to the top of the page it opens, and back again. */
@Stable
class CoverFlight(private val scope: CoroutineScope) {
    var url by mutableStateOf<String?>(null)
        private set
    var flying by mutableStateOf(false)
        private set
    internal val t = Animatable(0f)
    internal var from by mutableStateOf<Rect?>(null)
    internal var to by mutableStateOf<Rect?>(null)
    private var job: Job? = null
    private var returning = false

    /** Call right before opening the page. [cover] = the tapped cover, null when there is none to fly. */
    fun launch(coverUrl: String?, cover: Rect?) {
        job?.cancel()
        url = coverUrl; from = cover; to = null; returning = false
        flying = cover != null && coverUrl != null
        if (!flying) return
        job = scope.launch {
            t.snapTo(0f)
            if (withTimeoutOrNull(600) { snapshotFlow { to }.first { it != null } } != null) t.animateTo(1f, spring(0.82f, 260f, 0.001f))
            flying = false
        }
    }

    /** The page's own cover says where it is. */
    fun landAt(rect: Rect) { if (!returning) to = rect }

    /** Call right after closing the page. */
    fun goBack() {
        job?.cancel()
        val there = to
        if (from == null || url == null || there == null || there.top < 0f) { reset(); return }   // scrolled away: nothing to fly
        returning = true; flying = true
        job = scope.launch {
            t.snapTo(1f)
            t.animateTo(0f, SettleSpring)
            reset()
        }
    }

    private fun reset() { flying = false; url = null; from = null; to = null; returning = false }
}

val LocalCoverFlight = staticCompositionLocalOf<CoverFlight?> { null }

/** Draws the cover in the air. Goes above the pages. */
@Composable
fun CoverFlightLayer(flight: CoverFlight) {
    val from = flight.from
    if (!flight.flying || from == null) return
    val to = flight.to ?: from
    val density = LocalDensity.current
    AsyncImage(
        model = flight.url, contentDescription = null, contentScale = ContentScale.Crop,
        modifier = Modifier.size(with(density) { to.width.toDp() }, with(density) { to.height.toDp() }).graphicsLayer {
            val r = lerp(from, to, flight.t.value)
            transformOrigin = TransformOrigin(0f, 0f)
            translationX = r.left; translationY = r.top
            scaleX = r.width / to.width; scaleY = r.height / to.height
            shape = RoundedCornerShape(10.dp); clip = true
            shadowElevation = 12.dp.toPx() * (1f - kotlin.math.abs(flight.t.value * 2 - 1f))
        },
    )
}

/**
 * Bottom sheet that slides up with a spring and can be pulled down to close, by its handle or, once its list is at
 * the top, by the list itself.
 */
@Composable
fun DragSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val down = remember { Animatable(1f) }   // 0 = up, 1 = out of sight, as a share of its own height
    var height by remember { mutableFloatStateOf(1f) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { down.animateTo(0f, spring(0.86f, 380f, 0.001f)) }
    fun drag(dy: Float) { if (!closing) scope.launch { down.snapTo((down.value + dy / height).coerceIn(0f, 1f)) } }
    fun settle(v: Float) {
        if (closing) return
        val close = v > FLING || (v > -FLING && down.value > 0.3f)
        if (close) closing = true
        scope.launch {
            down.animateTo(if (close) 1f else 0f, SettleSpring, v / height)
            if (close) dismiss()
        }
    }
    val nested = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (down.value <= 0f || available.y >= 0f) return Offset.Zero
                drag(available.y); return Offset(0f, available.y)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.Drag || available.y <= 0f) return Offset.Zero
                drag(available.y); return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (down.value <= 0f) return Velocity.Zero
                settle(available.y); return available
            }
        }
    }
    Column(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.8f * (1f - down.value.coerceIn(0f, 1f))) }) {
        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) { detectTapGestures { if (!closing) { closing = true; scope.launch { down.animateTo(1f, SettleSpring); dismiss() } } } })
        // The panel swallows taps on its own empty parts: they must reach neither the dark area nor what is behind.
        Column(
            Modifier.fillMaxWidth()
                .onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
                .graphicsLayer { translationY = down.value * size.height }
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Bg1)
                .pointerInput(Unit) { detectTapGestures { } }
                .draggable(rememberDraggableState { drag(it) }, Orientation.Vertical, onDragStopped = { settle(it) })
                .nestedScroll(nested)
                .navigationBarsPadding().padding(bottom = 8.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp, bottom = 2.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Tx4))
            content()
        }
    }
}
