package app.pulse.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pulse.core.StreamItem
import app.pulse.core.songCount
import app.pulse.playback.PlayerUi
import app.pulse.ui.components.AnimSpecs
import app.pulse.ui.components.DragSheet
import app.pulse.ui.components.PlayingBars
import app.pulse.ui.components.ReorderList
import app.pulse.ui.components.ShimmerHost
import app.pulse.ui.components.SkeletonLines
import app.pulse.ui.components.Thumb
import app.pulse.ui.theme.Bg0
import app.pulse.ui.theme.Bg1
import app.pulse.ui.theme.Red
import app.pulse.ui.theme.RedW06
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx1
import app.pulse.ui.theme.Tx2
import app.pulse.ui.theme.Tx3

/** The queue in the order it will play. Songs can be moved by their handle and taken out, all but the current one. */
@Composable
fun QueueSheet(ui: PlayerUi, onDismiss: () -> Unit, onJump: (Int) -> Unit, onMove: (Int, Int) -> Unit, onRemove: (Int) -> Unit) {
    // Keep the last queue so the rows stay drawn while the sheet leaves after playback was cleared.
    var last by remember { mutableStateOf(ui) }
    SideEffect { if (ui.items.isNotEmpty()) last = ui }
    val q = if (ui.items.isNotEmpty()) ui else last
    val rows = remember(q.items, q.order) { q.order.mapNotNull(q.items::getOrNull) }
    // Opens at the current song, with the one before it still visible.
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (q.orderPos - 1).coerceAtLeast(0))
    DragSheet(onDismiss) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Queue", color = Tx0, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            val left = (rows.size - 1 - q.orderPos).coerceAtLeast(0)
            Text(if (left == 0) "Last song" else "${songCount(left)} to go", color = Tx2, fontSize = 12.sp)
        }
        ReorderList(rows, { it.url }, onMove, Modifier.heightIn(max = 460.dp), state, PaddingValues(bottom = 12.dp)) { i, t, handle ->
            val current = i == q.orderPos
            Row(
                Modifier.fillMaxWidth().height(60.dp).background(if (current) Color(0xFF1C0D0E) else Bg1).clickable { onJump(i) }.padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp).graphicsLayer { alpha = if (i < q.orderPos) 0.45f else 1f }, contentAlignment = Alignment.Center) {
                    Thumb(t.thumbnailUrl, Modifier.size(44.dp), 6.dp)
                    if (current) Box(Modifier.size(44.dp).background(Color(0xB3000000), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) { PlayingBars(playing = q.isPlaying) }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = if (current) Red else if (i < q.orderPos) Tx2 else Tx0, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.uploader, color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!current) RowButton(Icons.Rounded.Close, "remove") { onRemove(i) }
                Box(handle.size(44.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.DragHandle, "move", tint = Tx2, modifier = Modifier.size(22.dp)) }
            }
        }
    }
}

@Composable
fun LyricsScreen(title: String, artist: String, lyrics: String?, loading: Boolean, onClose: () -> Unit) {
    // Keep the last non-blank title so the header doesn't collapse to "" during the overlay's
    // exit after playback is cleared (current -> null mid-exit) — same pattern as QueueSheet above.
    var lastTitle by remember { mutableStateOf(title) }
    SideEffect { if (title.isNotBlank()) lastTitle = title }
    val shownTitle = if (title.isNotBlank()) title else lastTitle
    // Root tap consumer: header dead areas and the empty/loading panes must not let taps fall
    // through to the NowPlaying screen (or anything else) stacked behind this overlay.
    Column(Modifier.fillMaxSize().background(Bg0).pointerInput(Unit) { detectTapGestures { } }.statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clickable { onClose() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.KeyboardArrowDown, "close", tint = Tx0, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Text("LYRICS", color = Tx2, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
                Text(shownTitle, color = Tx0, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.fillMaxSize()) {
            // Tiny state key (0 loading / 1 empty / 2 lyrics) so the three panes fade into each other.
            val pane = if (loading) 0 else if (lyrics.isNullOrBlank()) 1 else 2
            Crossfade(pane, animationSpec = AnimSpecs.fast(), label = "lyricsPane") { p ->
                when (p) {
                    0 -> ShimmerHost(Modifier.fillMaxSize()) {
                        SkeletonLines(12, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp))
                    }
                    1 -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text("Lyrics not available for this track.", color = Tx3, fontSize = 13.sp) }
                    else -> Text(lyrics.orEmpty(), color = Tx0, fontSize = 16.sp, lineHeight = 26.sp, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 150.dp))
                }
            }
        }
    }
}
