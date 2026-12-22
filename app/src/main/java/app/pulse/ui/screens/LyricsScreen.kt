package app.pulse.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pulse.core.LyricLine
import app.pulse.core.Lyrics
import app.pulse.core.lineAt
import app.pulse.ui.components.AnimSpecs
import app.pulse.ui.components.CoverBackdrop
import app.pulse.ui.components.ShimmerHost
import app.pulse.ui.components.SkeletonLines
import app.pulse.ui.components.bouncyClick
import app.pulse.ui.components.slide
import app.pulse.ui.theme.Bg0
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx1
import kotlinx.coroutines.delay

/** The words of the playing song. With times they follow the music, and a tap on a line jumps there. */
@Composable
fun LyricsScreen(title: String, coverUrl: String?, lyrics: Lyrics?, loading: Boolean, playing: Boolean, position: () -> Long, onSeek: (Long) -> Unit, onClose: () -> Unit) {
    // Keep the last title so the header stays drawn while the screen leaves after playback was cleared.
    var lastTitle by remember { mutableStateOf(title) }
    SideEffect { if (title.isNotBlank()) lastTitle = title }
    Box(Modifier.fillMaxSize().background(Bg0).pointerInput(Unit) { detectTapGestures { } }) {
        CoverBackdrop(coverUrl, moving = playing, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).bouncyClick(CircleShape) { onClose() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "close", tint = Tx0, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text("LYRICS", color = Tx1, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
                    Text(title.ifBlank { lastTitle }, color = Tx0, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            val pane = if (loading) 0 else if (lyrics == null) 1 else if (lyrics.lines.isEmpty()) 2 else 3
            var shown by remember { mutableStateOf(lyrics) }
            SideEffect { if (lyrics != null) shown = lyrics }
            Crossfade(pane, animationSpec = AnimSpecs.normal(), label = "lyricsPane") { p ->
                val words = lyrics ?: shown
                when (p) {
                    0 -> ShimmerHost(Modifier.fillMaxSize()) { SkeletonLines(12, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp)) }
                    1 -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) { Text("No lyrics for this song.", color = Tx1, fontSize = 14.sp) }
                    2 -> Text(
                        words?.plain.orEmpty(), color = Tx0, fontSize = 18.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 150.dp),
                    )
                    else -> TimedLines(words?.lines.orEmpty(), position, onSeek)
                }
            }
        }
    }
}

@Composable
private fun TimedLines(lines: List<LyricLine>, position: () -> Long, onSeek: (Long) -> Unit) {
    val state = rememberLazyListState()
    val now by rememberUpdatedState(position)
    var at by remember(lines) { mutableIntStateOf(lines.lineAt(position())) }
    var heldUntil by remember { mutableLongStateOf(0L) }   // the list was scrolled by hand: leave it there for a moment
    LaunchedEffect(lines) { while (true) { at = lines.lineAt(now() + 150); delay(80) } }
    LaunchedEffect(state) {
        state.interactionSource.interactions.collect { if (it is DragInteraction.Start || it is DragInteraction.Stop) heldUntil = System.currentTimeMillis() + 3000 }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val anchor = constraints.maxHeight * 0.32f   // the sung line rests here
        LaunchedEffect(at, heldUntil) {
            val wait = heldUntil - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            val i = at.coerceAtLeast(0)
            val seen = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }
            if (seen == null) state.animateScrollToItem(i, -anchor.toInt())
            else state.animateScrollBy(seen.offset + state.layoutInfo.beforeContentPadding * 0 - anchor, slide(0.95f, 120f))
        }
        LazyColumn(
            Modifier.fillMaxSize()
                // Lines fade away at the top and bottom edge.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.1f to Color.Black, 0.75f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                },
            state, contentPadding = PaddingValues(top = 24.dp, bottom = maxHeight * 0.6f),
        ) {
            itemsIndexed(lines, key = { i, _ -> i }) { i, line ->
                val on = i == at
                val lit by animateFloatAsState(if (on) 1f else 0f, spring(0.9f, 220f), label = "line")
                Text(
                    line.text.ifEmpty { "♪" }, color = Color.White, fontSize = 25.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth()
                        .clickable(remember { MutableInteractionSource() }, null) { heldUntil = 0L; onSeek(line.atMs) }
                        .padding(horizontal = 22.dp, vertical = 9.dp)
                        .graphicsLayer {
                            alpha = 0.34f + 0.66f * lit
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = 0.94f + 0.06f * lit; scaleY = scaleX
                        },
                )
            }
        }
    }
}
