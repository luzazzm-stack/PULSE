package app.pulse.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.media3.common.Player
import app.pulse.core.StreamItem
import app.pulse.core.msToClock
import app.pulse.core.sharpCover
import app.pulse.playback.PlayerUi
import app.pulse.ui.components.AnimSpecs
import app.pulse.ui.components.CoverBackdrop
import app.pulse.ui.components.PlayPauseIcon
import app.pulse.ui.components.PlayerSheetState
import app.pulse.ui.components.WaveSeekBar
import app.pulse.ui.components.bouncyClick
import app.pulse.ui.components.slide
import app.pulse.ui.theme.Bg3
import app.pulse.ui.theme.OnRed
import app.pulse.ui.theme.Red
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx1
import app.pulse.ui.theme.Tx2
import app.pulse.ui.theme.Tx4
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Slight-overshoot pop shared by the like heart and toggle icons. */
private val PopSpring: SpringSpec<Float> = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)

private val Side = 24.dp   // the screen's side padding; the cover strip reaches past it to the screen's edge

/** The full player. [sheet] says how far it is open; everything here fades and moves with it. */
@Composable
fun NowPlayingScreen(
    sheet: PlayerSheetState,
    ui: PlayerUi,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onPrevTrack: () -> Unit,
    onSeek: (Long) -> Unit,
    onDownload: () -> Unit,
    onLyrics: () -> Unit,
    onQueue: () -> Unit,
    onMore: () -> Unit,
    player: Player?,
    onToggleVideo: () -> Unit,
    source: String,
    liked: Boolean,
    onToggleLike: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    /** The video is shown full screen or floating: the player can only draw in one place. */
    videoElsewhere: Boolean,
    onFullScreen: () -> Unit,
) {
    // Keep the last track so the screen stays drawn while it slides away after playback was cleared.
    var lastItem by remember { mutableStateOf(ui.current) }
    SideEffect { if (ui.current != null) lastItem = ui.current }
    val item = ui.current ?: lastItem ?: return
    DisposableEffect(Unit) { onDispose { sheet.fullArt = null } }

    val tint = remember { AnimSpecs.fast<Color>() }
    val shuffleTint by animateColorAsState(if (ui.shuffle) Red else Tx1, tint, label = "shuffleTint")
    val shuffleScale by animateFloatAsState(if (ui.shuffle) 1.12f else 1f, PopSpring, label = "shuffleScale")
    val repeatTint by animateColorAsState(if (ui.repeat > 0) Red else Tx1, tint, label = "repeatTint")
    val repeatScale by animateFloatAsState(if (ui.repeat > 0) 1.12f else 1f, PopSpring, label = "repeatScale")
    var scrubTo by remember { mutableStateOf<Long?>(null) }
    // Everything but the cover appears in the last two thirds of the way up.
    val rest = Modifier.graphicsLayer { alpha = ((sheet.progress.value - 0.35f) / 0.65f).coerceIn(0f, 1f) }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = (1f - sheet.progress.value) * sheet.travel }
            // Taps nobody claims stop here instead of reaching what is behind.
            .pointerInput(Unit) { detectTapGestures { } }
            .draggable(rememberDraggableState { sheet.dragBy(it) }, Orientation.Vertical, onDragStopped = { sheet.settle(it) }),
    ) {
        // Coordinates in here don't change while the sheet moves: the covers' resting places are measured against it.
        var inner by remember { mutableStateOf<LayoutCoordinates?>(null) }
        CoverBackdrop(
            item.thumbnailUrl, moving = sheet.settled && ui.isPlaying && !ui.loading,
            Modifier.matchParentSize().onGloballyPositioned { inner = it }.graphicsLayer { alpha = (sheet.progress.value / 0.2f).coerceIn(0f, 1f) },
        )

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(rest.fillMaxWidth().padding(horizontal = Side, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).bouncyClick(CircleShape) { sheet.collapse() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "close", tint = Tx0, modifier = Modifier.size(30.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAYING FROM", color = Tx1, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
                    Text(source, color = Tx0, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(44.dp).bouncyClick(CircleShape) { onMore() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.MoreHoriz, "more", tint = Tx0, modifier = Modifier.size(24.dp))
                }
            }

            Spacer(Modifier.weight(1f))
            CoverStrip(sheet, ui, item, player, { inner }, onNext, onPrevTrack, videoElsewhere, onFullScreen)
            Spacer(Modifier.height(18.dp))
            ModeSwitch(ui.videoMode, rest, onToggleVideo)
            Spacer(Modifier.weight(1f))

            Column(rest.padding(horizontal = Side), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(
                        targetState = Triple(ui.turn, item.title, item.uploader), modifier = Modifier.weight(1f), label = "title",
                        transitionSpec = {
                            val dir = if (ui.step < 0) -1 else 1
                            (fadeIn(AnimSpecs.normal()) + slideInHorizontally(AnimSpecs.normal()) { dir * it / 6 }) togetherWith
                                (fadeOut(AnimSpecs.fast()) + slideOutHorizontally(AnimSpecs.normal()) { -dir * it / 6 })
                        },
                    ) { (_, title, uploader) ->
                        Column(Modifier.fillMaxWidth()) {
                            Text(title, color = Tx0, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(uploader, color = Tx1, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    LikeButton(liked, item.url, onToggleLike)
                }
                Spacer(Modifier.height(8.dp))
                WaveSeekBar(
                    ui.positionMs, ui.durationMs, playing = ui.isPlaying && !ui.loading, live = sheet.settled,
                    onScrub = { scrubTo = it }, onSeek = onSeek, speed = ui.speed,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text((scrubTo ?: ui.positionMs).msToClock(), color = if (scrubTo != null) Tx0 else Tx1, fontSize = 11.sp)
                    val extras = listOfNotNull(sleepText(ui), if (ui.speed != 1f) "${speedText(ui.speed)} speed" else null)
                    if (extras.isNotEmpty()) Text(extras.joinToString(" · "), color = Tx1, fontSize = 11.sp)
                    Text(ui.durationMs.msToClock(), color = Tx1, fontSize = 11.sp)
                }

                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).bouncyClick(CircleShape, 0.85f, haptic = true) { onShuffle() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Shuffle, "shuffle", tint = shuffleTint, modifier = Modifier.size(24.dp).graphicsLayer { scaleX = shuffleScale; scaleY = shuffleScale })
                    }
                    Box(Modifier.size(56.dp).bouncyClick(CircleShape, 0.82f, haptic = true) { onPrev() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipPrevious, "previous", tint = Tx0, modifier = Modifier.size(38.dp))
                    }
                    PlayButton(ui.isPlaying, ui.loading, onPlayPause)
                    Box(Modifier.size(56.dp).bouncyClick(CircleShape, 0.82f, haptic = true) { onNext() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SkipNext, "next", tint = Tx0, modifier = Modifier.size(38.dp))
                    }
                    Box(Modifier.size(48.dp).bouncyClick(CircleShape, 0.85f, haptic = true) { onRepeat() }, contentAlignment = Alignment.Center) {
                        Icon(if (ui.repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "repeat", tint = repeatTint,
                            modifier = Modifier.size(24.dp).graphicsLayer { scaleX = repeatScale; scaleY = repeatScale })
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    SmallButton(Icons.Rounded.Article, "lyrics", onLyrics)
                    SmallButton(Icons.Rounded.Download, "download", onDownload)
                    SmallButton(Icons.Rounded.QueueMusic, "queue", onQueue)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

fun speedText(v: Float): String = v.toString().removeSuffix(".0") + "x"

/** "Sleeps in 12 min"; recomposed along with the position, so it counts down by itself. */
private fun sleepText(ui: PlayerUi): String? = when {
    ui.sleepAtEnd -> "Sleeps after this song"
    ui.sleepAt > 0 -> ((ui.sleepAt - android.os.SystemClock.elapsedRealtime()) / 60_000L).let { if (it < 1) "Sleeps in under a minute" else "Sleeps in $it min" }
    else -> null
}

/**
 * The cover (or the video) with the neighbours waiting off screen on either side. A swipe carries it over to the next
 * track; a track that changes by itself or by a button slides the same way.
 */
@Composable
private fun CoverStrip(
    sheet: PlayerSheetState, ui: PlayerUi, item: StreamItem, player: Player?, inner: () -> LayoutCoordinates?,
    onNext: () -> Unit, onPrevTrack: () -> Unit, videoElsewhere: Boolean, onFullScreen: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val now by rememberUpdatedState(ui)
    val wide by animateFloatAsState(if (ui.videoMode) 1f else 0f, spring(0.9f, 300f), label = "wide")
    // The first picture of the video takes a moment: until then the cover shows through.
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val page = constraints.maxWidth.toFloat()
        val artWidth = lerp(maxWidth.value * 0.8f, (maxWidth - Side * 2).value, wide).dp
        val artHeight = artWidth / lerp(1f, 16f / 9f, wide)
        val swiped = remember { intArrayOf(0) }         // the direction a swipe has just carried out
        val seen = remember { intArrayOf(ui.turn) }
        // A new one for each track, already standing where the new cover comes from, so no frame shows it elsewhere.
        val shift = remember(ui.turn) {
            val from = if (seen[0] == ui.turn || swiped[0] != 0 || !sheet.settled) 0f else ui.step * page
            seen[0] = ui.turn; swiped[0] = 0
            Animatable(from)
        }
        LaunchedEffect(shift) { shift.animateTo(0f, slide(0.9f, 260f)) }

        val strip = Modifier.size(artWidth, artHeight)
        @Composable
        fun neighbour(track: StreamItem?, side: Int) {
            if (track == null || !sheet.settled) return
            Cover(track.thumbnailUrl, strip.graphicsLayer {
                translationX = shift.value + side * page
                val away = (abs(shift.value + side * page) / page).coerceIn(0f, 1f)
                scaleX = 1f - 0.1f * away; scaleY = scaleX
            }.clip(RoundedCornerShape(16.dp)))
        }
        neighbour(ui.before, -1)
        neighbour(ui.after, 1)

        Box(
            strip.onGloballyPositioned { c ->
                val root = inner()
                if (root != null && root.isAttached) sheet.fullArt = Rect(root.localPositionOf(c, Offset.Zero), c.size.toSize())
            }.draggable(
                rememberDraggableState { dx ->
                    val towards = shift.value + dx
                    val free = if (towards < 0) now.after != null else now.before != null
                    scope.launch { shift.snapTo(shift.value + if (free) dx else dx * 0.25f) }   // nothing there: it resists
                },
                Orientation.Horizontal,
                onDragStopped = { v ->
                    val next = (shift.value < -page * 0.28f || v < -1000f) && shift.value < 0 && now.after != null
                    val prev = (shift.value > page * 0.28f || v > 1000f) && shift.value > 0 && now.before != null
                    if (!next && !prev) { shift.animateTo(0f, slide(0.8f), v); return@draggable }
                    val turn = now.turn
                    shift.animateTo(if (next) -page else page, slide(stiffness = 500f), v)
                    swiped[0] = if (next) 1 else -1
                    if (next) onNext() else onPrevTrack()
                    delay(1200)
                    if (now.turn == turn) { swiped[0] = 0; shift.animateTo(0f, slide()) }   // the track didn't change after all
                },
            ).graphicsLayer {
                val p = sheet.progress.value
                val full = sheet.fullArt; val mini = sheet.miniArt
                transformOrigin = TransformOrigin(0f, 0f)
                clip = true
                if (p >= 1f || full == null || mini == null) {
                    val s = 1f - 0.1f * (abs(shift.value) / page).coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin.Center
                    scaleX = s; scaleY = s
                    translationX = shift.value
                    shape = RoundedCornerShape(16.dp)
                    if (full == null && p < 1f) alpha = 0f
                } else {
                    // On the way: between the mini player's cover and its own place. The sheet has already moved it down
                    // by its own shift, so that part comes off again.
                    val s = lerp(mini.height / full.height, 1f, p)
                    scaleX = s; scaleY = s
                    // A wide video narrows to the mini cover's square on its way down.
                    val side = (full.width - lerp(full.height, full.width, p)).coerceAtLeast(0f) / 2f
                    translationX = lerp(mini.left, full.left, p) - full.left - side * s
                    translationY = lerp(mini.top, full.top, p) - full.top - (1f - p) * sheet.travel
                    shape = InsetShape(side, lerp(8f, 16f, p).dp.toPx() / s)
                }
            },
        ) {
            Cover(item.thumbnailUrl, Modifier.matchParentSize())
            if (ui.videoMode && player != null && !videoElsewhere) {
                VideoSurface(player, Modifier.matchParentSize())
                Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(40.dp).graphicsLayer { alpha = ((sheet.progress.value - 0.7f) / 0.3f).coerceIn(0f, 1f) }.bouncyClick(CircleShape) { onFullScreen() }.background(Color(0x73000000)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Fullscreen, "full screen", tint = Tx0, modifier = Modifier.size(24.dp))
                }
            }
        }
        // Keep the strip's own height even while both neighbours are absent.
        Spacer(Modifier.size(with(density) { 1.toDp() }, artHeight))
    }
}

/** A rounded box with [side] pixels cut off left and right. */
private class InsetShape(private val side: Float, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(side, 0f, size.width - side, size.height, CornerRadius(radius)))
}

@Composable
private fun Cover(url: String?, modifier: Modifier) {
    val context = LocalContext.current
    val sharp = remember(url) { ImageRequest.Builder(context).data(sharpCover(url)).crossfade(AnimSpecs.NormalMs).build() }
    Box(modifier.background(Bg3), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Tx4, modifier = Modifier.size(20.dp))
        // The small one from the list is there at once; the sharp one fades in over it.
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        if (sharpCover(url) != url) AsyncImage(model = sharp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
    }
}

@Composable
private fun PlayButton(playing: Boolean, loading: Boolean, onClick: () -> Unit) {
    // Round while it plays, a softer square while it waits.
    val corner by animateFloatAsState(if (playing) 36f else 24f, spring(0.6f, 400f), label = "playCorner")
    Box(
        Modifier.size(72.dp).bouncyClick(RoundedCornerShape(corner.dp), 0.9f, haptic = true, enabled = !loading, onClick = onClick).background(Red),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) CircularProgressIndicator(color = OnRed, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
        else PlayPauseIcon(playing, OnRed, 38.dp)
    }
}

@Composable
private fun LikeButton(liked: Boolean, url: String, onClick: () -> Unit) {
    val scale = remember { Animatable(1f) }
    var armed by remember { mutableStateOf(false) }
    var popUrl by remember { mutableStateOf(url) }
    // The pop answers a tap: when `liked` flips because the track changed, or on first show, it settles silently.
    LaunchedEffect(liked, url) {
        if (url != popUrl) popUrl = url
        else if (armed) { scale.snapTo(if (liked) 0.6f else 0.85f); scale.animateTo(1f, PopSpring) }
        armed = true
    }
    Box(Modifier.size(48.dp).bouncyClick(CircleShape, 0.85f, haptic = true) { onClick() }, contentAlignment = Alignment.Center) {
        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "like", tint = if (liked) Red else Tx1,
            modifier = Modifier.size(27.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value })
    }
}

@Composable
private fun SmallButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).bouncyClick(CircleShape, 0.85f) { onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Tx1, modifier = Modifier.size(22.dp))
    }
}

/** Audio | Video, with a red pill that slides to the chosen side. */
@Composable
private fun ModeSwitch(video: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val side by animateFloatAsState(if (video) 1f else 0f, spring(0.75f, 420f), label = "mode")
    Box(modifier.clip(RoundedCornerShape(99.dp)).background(Color(0x59000000)).padding(3.dp)) {
        Box(Modifier.size(76.dp, 32.dp).graphicsLayer { translationX = side * size.width }.clip(RoundedCornerShape(99.dp)).background(Red))
        Row {
            for ((label, on) in listOf("Audio" to !video, "Video" to video)) {
                Box(Modifier.size(76.dp, 32.dp).bouncyClick(RoundedCornerShape(99.dp), haptic = !on) { if (!on) onToggle() }, contentAlignment = Alignment.Center) {
                    Text(label, color = if (on) OnRed else Tx1, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
