package app.pulse.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pulse.core.StreamItem
import app.pulse.core.secToClock
import app.pulse.playback.PlayerUi
import app.pulse.ui.theme.Bg2
import app.pulse.ui.theme.Bg3
import app.pulse.ui.theme.Line08
import app.pulse.ui.theme.Nav
import app.pulse.ui.theme.Red
import app.pulse.ui.theme.RedW06
import app.pulse.ui.theme.RedW16
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx1
import app.pulse.ui.theme.Tx2
import app.pulse.ui.theme.Tx4
import coil.compose.AsyncImage
import coil.request.ImageRequest

@Composable
fun Thumb(url: String?, modifier: Modifier = Modifier, corner: Dp = 8.dp) {
    // 200 ms Coil crossfade — the same spec Detail/Category/Downloads/GenreTiles art already
    // uses, so every art surface resolves in with one consistent fade instead of popping.
    val context = LocalContext.current
    val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(200).build() }
    Box(modifier.clip(RoundedCornerShape(corner)).background(Bg3), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Tx4, modifier = Modifier.size(20.dp))
        AsyncImage(model = request, contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun PlayingBars(modifier: Modifier = Modifier, playing: Boolean = true, color: Color = Red) {
    // NOTE: the composable animation calls MUST run unconditionally on every recomposition.
    // Calling them inside only one branch of an `if (playing)` changes the group count when
    // `playing` flips (pause/resume) and corrupts Compose's slot table (Stack.pop crash).
    val t = rememberInfiniteTransition(label = "eq")
    val h1 by t.animateFloat(0.35f, if (playing) 1f else 0.4f, infiniteRepeatable(tween(340), RepeatMode.Reverse), label = "b1")
    val h2 by t.animateFloat(0.35f, if (playing) 1f else 0.4f, infiniteRepeatable(tween(220), RepeatMode.Reverse), label = "b2")
    val h3 by t.animateFloat(0.35f, if (playing) 1f else 0.4f, infiniteRepeatable(tween(460), RepeatMode.Reverse), label = "b3")
    Row(modifier.height(16.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(h1, h2, h3).forEach { hv ->
            Box(Modifier.width(3.dp).fillMaxHeight(hv).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

@Composable
fun StreamRow(item: StreamItem, isCurrent: Boolean, isPlaying: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (isCurrent) RedW06 else Color.Transparent)
            .clickable { onClick() }.padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Thumb(item.thumbnailUrl, Modifier.size(48.dp), 8.dp)
            if (isCurrent) {
                Box(Modifier.matchParentSize().background(Color(0xB3000000), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                    PlayingBars(playing = isPlaying)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = if (isCurrent) Red else Tx0, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.uploader, color = Tx1, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(item.durationSec.secToClock(), color = Tx2, fontSize = 11.sp)
    }
}

/** The bar above the tabs. Tap it or pull it up: it grows into the full player ([sheet]). */
@Composable
fun MiniPlayer(ui: PlayerUi, sheet: PlayerSheetState, onPlayPause: () -> Unit, onNext: () -> Unit, modifier: Modifier = Modifier) {
    // Remember the last non-null track so the bar can still draw itself while its exit animation
    // runs after playback is cleared (ui.current -> null). Contract unchanged: renders nothing if
    // no track was ever set. Display always prefers the live ui.current when present.
    val current = ui.current
    var lastItem by remember { mutableStateOf(current) }
    SideEffect { if (current != null && current != lastItem) lastItem = current }
    val item = current ?: lastItem ?: return
    val progress = if (ui.durationMs > 0) (ui.positionMs.toFloat() / ui.durationMs).coerceIn(0f, 1f) else 0f
    Column(
        modifier.fillMaxWidth().background(Bg2)
            .onGloballyPositioned { sheet.travel = it.positionInRoot().y.coerceAtLeast(1f) }
            .draggable(rememberDraggableState { if (current != null) sheet.dragBy(it) }, Orientation.Vertical, onDragStopped = { if (current != null) sheet.settle(it) }),
    ) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(Line08)) {
            Box(Modifier.fillMaxWidth(progress).height(2.dp).background(Red))
        }
        // The dying bar is still tappable while it shrinks away: without a current track it opens nothing.
        Row(Modifier.fillMaxWidth().height(62.dp).clickable { if (current != null) sheet.expand() }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(item.thumbnailUrl, Modifier.size(46.dp).onGloballyPositioned { sheet.miniArt = it.rectInRoot() }.graphicsLayer { alpha = if (sheet.coverAway) 0f else 1f }, 8.dp)
            Spacer(Modifier.width(12.dp))
            AnimatedContent(
                targetState = Triple(ui.turn, item.title, item.uploader), modifier = Modifier.weight(1f), label = "miniTitle",
                transitionSpec = { (fadeIn(AnimSpecs.normal()) + slideInVertically(AnimSpecs.normal()) { it / 3 }) togetherWith (fadeOut(AnimSpecs.fast()) + slideOutVertically(AnimSpecs.fast()) { -it / 3 }) },
            ) { (_, title, uploader) ->
                Column(Modifier.fillMaxWidth()) {
                    Text(title, color = Tx0, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(uploader, color = Tx1, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.size(48.dp).bouncyClick(CircleShape, 0.85f, haptic = true, enabled = !ui.loading) { onPlayPause() }, contentAlignment = Alignment.Center) {
                if (ui.loading) CircularProgressIndicator(color = Red, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                else PlayPauseIcon(ui.isPlaying, Red, 27.dp)
            }
            Box(Modifier.size(48.dp).bouncyClick(CircleShape, 0.85f, haptic = true) { onNext() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SkipNext, "next", tint = Tx0, modifier = Modifier.size(24.dp))
            }
        }
    }
}

enum class PulseTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Search("Search", Icons.Rounded.Search),
    Library("Library", Icons.Rounded.LibraryMusic),
    Downloads("Downloads", Icons.Rounded.Download),
}

@Composable
fun BottomBar(current: PulseTab, modifier: Modifier = Modifier, onSelect: (PulseTab) -> Unit) {
    // One marker that slides (and stretches a little on the way) instead of four that switch on and off.
    val at by animateFloatAsState(current.ordinal.toFloat(), spring(0.72f, 340f), label = "tab")
    Row(
        modifier.fillMaxWidth().background(Nav).navigationBarsPadding().padding(vertical = 7.dp).drawBehind {
            val cell = size.width / PulseTab.entries.size
            val w = 58.dp.toPx() + (kotlin.math.abs(at - current.ordinal) * 26.dp.toPx()).coerceAtMost(40.dp.toPx())
            drawRoundRect(RedW16, Offset(cell * (at + 0.5f) - w / 2, 0f), Size(w, 30.dp.toPx()), CornerRadius(15.dp.toPx()))
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulseTab.entries.forEach { tab ->
            val active = tab == current
            val color by animateColorAsState(if (active) Red else Tx2, AnimSpecs.normal(), label = "tabColor")
            Column(Modifier.weight(1f).bouncyClick(RoundedCornerShape(16.dp), 0.9f) { onSelect(tab) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) { Icon(tab.icon, tab.label, tint = color, modifier = Modifier.size(23.dp)) }
                Text(tab.label, color = color, fontSize = 10.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}
