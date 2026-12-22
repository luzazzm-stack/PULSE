package app.pulse.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pulse.core.StreamItem
import app.pulse.core.sharpCover
import app.pulse.ui.components.PlayingBars
import app.pulse.ui.components.ReorderList
import app.pulse.ui.components.Thumb
import app.pulse.ui.components.bouncyClick
import app.pulse.ui.components.rememberCoverColors
import app.pulse.ui.theme.Bg0
import app.pulse.ui.theme.Bg3
import app.pulse.ui.theme.OnRed
import app.pulse.ui.theme.Red
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx1
import app.pulse.ui.theme.Tx2
import app.pulse.ui.theme.Tx3

/** What can be changed on a [CollectionScreen]; null = the page is read-only. */
class CollectionEdit(val onRename: () -> Unit, val onDelete: () -> Unit, val onRemove: (Int) -> Unit, val onMove: (Int, Int) -> Unit)

/** A page of songs that live in the app: a playlist, one artist or album of the library, or what was played lately. */
@Composable
fun CollectionScreen(
    title: String, subtitle: String, tracks: List<StreamItem>, emptyText: String,
    currentUrl: String?, isPlaying: Boolean,
    onBack: () -> Unit, onPlay: (Int) -> Unit, onShuffle: () -> Unit, onMore: (StreamItem) -> Unit,
    edit: CollectionEdit? = null,
    /** An extra action at the top right, e.g. clearing the history. */
    extra: Pair<ImageVector, () -> Unit>? = null,
    /** Different views of the page, e.g. recent and most played. */
    tabs: List<String> = emptyList(), tab: Int = 0, onTab: (Int) -> Unit = {},
) {
    val tint = Color(rememberCoverColors(tracks.firstOrNull()?.thumbnailUrl)[0])
    Box(Modifier.fillMaxSize().background(Bg0).pointerInput(Unit) { detectTapGestures { } }) {
        ReorderList(
            items = tracks, id = { it.url }, onMove = { a, b -> edit?.onMove?.invoke(a, b) },
            modifier = Modifier.fillMaxSize(), padding = PaddingValues(bottom = 150.dp),
            header = {
                Column(
                    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(tint, Bg0))).statusBarsPadding().padding(top = 52.dp, bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Collage(tracks)
                    Spacer(Modifier.height(14.dp))
                    Text(title, color = Tx0, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                    Text(subtitle, color = Tx1, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (edit != null) RoundButton(Icons.Rounded.Edit, "rename", edit.onRename)
                        if (edit != null) RoundButton(Icons.Rounded.DeleteOutline, "delete playlist", edit.onDelete)
                        if (tracks.isNotEmpty()) {
                            RoundButton(Icons.Rounded.Shuffle, "shuffle", onShuffle)
                            Box(Modifier.size(56.dp).bouncyClick(CircleShape, haptic = true) { onPlay(0) }.background(Red), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.PlayArrow, "play", tint = OnRed, modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                    if (tabs.isNotEmpty()) Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabs.forEachIndexed { i, label ->
                            Text(
                                label, color = if (i == tab) Color.Black else Tx0, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.height(32.dp).bouncyClick(RoundedCornerShape(99.dp)) { onTab(i) }.background(if (i == tab) Color.White else Bg3).padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (tracks.isEmpty()) Text(emptyText, color = Tx3, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
                }
            },
        ) { i, t, handle ->
            val current = t.url == currentUrl
            Row(
                Modifier.fillMaxWidth().height(60.dp).background(if (current) Color(0xFF130203) else Bg0).clickable { onPlay(i) }.padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    Thumb(t.thumbnailUrl, Modifier.size(46.dp), 6.dp)
                    if (current) Box(Modifier.size(46.dp).background(Color(0xB3000000), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) { PlayingBars(playing = isPlaying) }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = if (current) Red else Tx0, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (t.uploader.isNotBlank()) Text(t.uploader, color = Tx2, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (edit != null) {
                    RowButton(Icons.Rounded.Close, "remove") { edit.onRemove(i) }
                    Box(handle.size(40.dp), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.DragHandle, "move", tint = Tx2, modifier = Modifier.size(22.dp)) }
                } else RowButton(Icons.Rounded.MoreVert, "more") { onMore(t) }
            }
        }
        Box(Modifier.statusBarsPadding().padding(8.dp).size(40.dp).bouncyClick(CircleShape) { onBack() }.background(Color(0x8C000000)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.ArrowBackIosNew, "back", tint = Tx0, modifier = Modifier.size(18.dp))
        }
        if (extra != null && tracks.isNotEmpty()) {
            Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp).size(40.dp).bouncyClick(CircleShape) { extra.second() }.background(Color(0x8C000000)), contentAlignment = Alignment.Center) {
                Icon(extra.first, "clear", tint = Tx0, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).bouncyClick(CircleShape) { onClick() }.background(Bg3), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Tx0, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun RowButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).bouncyClick(CircleShape, 0.85f) { onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Tx2, modifier = Modifier.size(20.dp))
    }
}

/** The first four different covers as one; a single cover when there are fewer. */
@Composable
internal fun Collage(tracks: List<StreamItem>, size: androidx.compose.ui.unit.Dp = 168.dp, corner: androidx.compose.ui.unit.Dp = 12.dp) {
    val covers = remember(tracks, size) { tracks.mapNotNull { sharpCover(it.thumbnailUrl, if (size > 100.dp) 480 else 120) }.distinct().take(4) }
    if (covers.size < 4) { Thumb(covers.firstOrNull(), Modifier.size(size), corner); return }
    Column(Modifier.size(size).clip(RoundedCornerShape(corner))) {
        covers.chunked(2).forEach { pair -> Row { pair.forEach { Thumb(it, Modifier.size(size / 2), 0.dp) } } }
    }
}
