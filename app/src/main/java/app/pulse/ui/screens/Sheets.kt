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
