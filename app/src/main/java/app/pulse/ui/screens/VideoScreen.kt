package app.pulse.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.LayoutInflater
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import app.pulse.R
import app.pulse.core.msToClock
import app.pulse.playback.PlayerUi
import app.pulse.ui.components.PlayPauseIcon
import app.pulse.ui.components.WaveSeekBar
import app.pulse.ui.components.bouncyClick
import app.pulse.ui.components.tick
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx1
import kotlinx.coroutines.delay

/** The player's picture. Only one of these may be on screen at a time: they share the one player. */
@Composable
fun VideoSurface(player: Player, modifier: Modifier) {
    AndroidView(
        // Drawn as part of the screen (a TextureView), so it can move, scale and round its corners.
        factory = { ctx -> (LayoutInflater.from(ctx).inflate(R.layout.video_view, null) as PlayerView).apply { setPlayer(player) } },
        update = { it.player = player },
        // The controller outlives this screen: don't let it keep a listener on a dead view.
        onRelease = { it.player = null },
        modifier = modifier,
    )
}

/**
 * The video over the whole screen, sideways. Tap for the buttons, tap twice left or right to jump 10 seconds.
 * [floating] = Android shows the app as a small window over others: the picture only.
 */
@Composable
fun VideoScreen(
    ui: PlayerUi, player: Player, floating: Boolean, position: () -> Long,
    onExit: () -> Unit, onFloat: (() -> Unit)?, onPlayPause: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onSeek: (Long) -> Unit,
) {
    val activity = LocalContext.current as? Activity
    if (!floating) DisposableEffect(activity) {
        val window = activity?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        window?.decorView?.keepScreenOn = true
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars?.show(WindowInsetsCompat.Type.systemBars())
            window?.decorView?.keepScreenOn = false
        }
    }
    var buttons by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }     // any use of the buttons keeps them up a little longer
    var jump by remember { mutableIntStateOf(0) }        // -10 or 10 while its label shows
    var scrub by remember { mutableStateOf<Long?>(null) }
    val now by rememberUpdatedState(position)
    val seek by rememberUpdatedState(onSeek)
    LaunchedEffect(buttons, touches, scrub != null, ui.isPlaying) { if (buttons && scrub == null && ui.isPlaying) { delay(3200); buttons = false } }
    LaunchedEffect(jump, touches) { if (jump != 0) { delay(650); jump = 0 } }

    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            detectTapGestures(
                onDoubleTap = { val by = if (it.x < size.width / 2) -10 else 10; jump = by; touches++; seek((now() + by * 1000L).coerceAtLeast(0L)) },
                onTap = { buttons = !buttons },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        VideoSurface(player, Modifier.fillMaxSize())
        if (floating) return@Box
        AnimatedVisibility(jump != 0, Modifier.align(if (jump < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 72.dp), fadeIn(), fadeOut()) {
            Text(if (jump < 0) "−10 s" else "+10 s", color = Tx0, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        AnimatedVisibility(buttons, Modifier.fillMaxSize(), fadeIn(), fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0x73000000)).padding(horizontal = 36.dp, vertical = 18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ui.current?.title.orEmpty(), color = Tx0, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ui.current?.uploader.orEmpty(), color = Tx1, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (onFloat != null) Box(Modifier.size(48.dp).bouncyClick(CircleShape) { onFloat() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PictureInPictureAlt, "floating window", tint = Tx0, modifier = Modifier.size(24.dp))
                    }
                    Box(Modifier.size(48.dp).bouncyClick(CircleShape) { onExit() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.FullscreenExit, "leave full screen", tint = Tx0, modifier = Modifier.size(30.dp))
                    }
                }
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).bouncyClick(CircleShape, 0.82f, haptic = true) { touches++; onPrev() }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.SkipPrevious, "previous", tint = Tx0, modifier = Modifier.size(40.dp)) }
                    Box(Modifier.size(76.dp).bouncyClick(CircleShape, 0.88f, haptic = true) { touches++; onPlayPause() }.background(Color(0x40FFFFFF)), contentAlignment = Alignment.Center) { PlayPauseIcon(ui.isPlaying, Tx0, 44.dp) }
                    Box(Modifier.size(56.dp).bouncyClick(CircleShape, 0.82f, haptic = true) { touches++; onNext() }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.SkipNext, "next", tint = Tx0, modifier = Modifier.size(40.dp)) }
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text((scrub ?: ui.positionMs).msToClock(), color = Tx0, fontSize = 12.sp)
                    Spacer(Modifier.width(12.dp))
                    WaveSeekBar(ui.positionMs, ui.durationMs, ui.isPlaying && !ui.loading, live = true, onScrub = { scrub = it }, onSeek = { touches++; onSeek(it) }, modifier = Modifier.weight(1f), speed = ui.speed)
                    Spacer(Modifier.width(12.dp))
                    Text(ui.durationMs.msToClock(), color = Tx0, fontSize = 12.sp)
                }
            }
        }
    }
}
