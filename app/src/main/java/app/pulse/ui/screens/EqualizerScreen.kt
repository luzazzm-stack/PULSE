package app.pulse.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pulse.playback.EQ_PRESETS
import app.pulse.playback.SoundEq
import app.pulse.ui.components.bouncyClick
import app.pulse.ui.components.tick
import app.pulse.ui.theme.Bg0
import app.pulse.ui.theme.Bg3
import app.pulse.ui.theme.Line08
import app.pulse.ui.theme.OnRed
import app.pulse.ui.theme.Red
import app.pulse.ui.theme.Tx0
import app.pulse.ui.theme.Tx1
import app.pulse.ui.theme.Tx2
import app.pulse.ui.theme.Tx3
import app.pulse.ui.theme.Tx4

@Composable
fun EqualizerScreen(onBack: () -> Unit) {
    val s by SoundEq.state.collectAsStateWithLifecycle()
    val bands by SoundEq.bands.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Bg0).pointerInput(Unit) { detectTapGestures { } }.statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).bouncyClick(CircleShape) { onBack() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ArrowBackIosNew, "back", tint = Tx0, modifier = Modifier.size(20.dp))
            }
            Text("Equalizer", color = Tx0, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 4.dp))
        }
        val b = bands
        if (b == null) {
            Text("This phone has no equalizer for apps, or the player isn't ready yet. Play a song and come back.", color = Tx3, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(40.dp))
            return@Column
        }
        ToggleRow("Use equalizer", s.on) { SoundEq.setOn(it) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EQ_PRESETS.keys.forEach { name ->
                val on = s.on && s.preset == name
                Text(
                    name, color = if (on) OnRed else Tx0, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.height(34.dp).bouncyClick(RoundedCornerShape(99.dp), haptic = true) { SoundEq.pick(name) }.background(if (on) Red else Bg3).padding(horizontal = 16.dp, vertical = 7.dp),
                )
            }
        }
        val shown = s.levels.mapIndexed { i, v -> animateFloatAsState(v / b.maxDb, spring(0.7f, 320f), label = "band$i").value }
        val strength by animateFloatAsState(if (s.on) 1f else 0f, label = "eqOn")
        val color = androidx.compose.ui.graphics.lerp(Tx4, Red, strength)
        val view = LocalView.current
        var held by remember { mutableIntStateOf(-1) }
        val path = remember { Path() }
        Canvas(
            Modifier.fillMaxWidth().height(300.dp).padding(horizontal = 16.dp, vertical = 20.dp).pointerInput(b) {
                val n = b.hertz.size
                fun set(p: Offset) { SoundEq.setLevel(held, (1f - p.y / size.height * 2f).coerceIn(-1f, 1f) * b.maxDb) }
                detectDragGestures(
                    onDragStart = { held = (it.x / size.width * n).toInt().coerceIn(0, n - 1); view.tick(); set(it) },
                    onDragEnd = { held = -1 }, onDragCancel = { held = -1 },
                ) { change, _ -> change.consume(); set(change.position) }
            },
        ) {
            if (shown.isEmpty()) return@Canvas
            val cell = size.width / shown.size; val mid = size.height / 2
            val points = shown.mapIndexed { i, v -> Offset(cell * (i + 0.5f), mid - v * mid) }
            drawLine(Line08, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
            points.forEach { drawLine(Line08, Offset(it.x, 0f), Offset(it.x, size.height), 3.dp.toPx(), StrokeCap.Round) }
            path.reset(); path.moveTo(0f, points.first().y); path.lineTo(points.first().x, points.first().y)
            points.zipWithNext { a, c -> val mx = (a.x + c.x) / 2; path.cubicTo(mx, a.y, mx, c.y, c.x, c.y) }
            path.lineTo(size.width, points.last().y)
            drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            path.lineTo(size.width, size.height); path.lineTo(0f, size.height); path.close()
            drawPath(path, Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent)))
            points.forEachIndexed { i, p -> drawCircle(color, (if (i == held) 13.dp else 9.dp).toPx(), p); drawCircle(Color.White, (if (i == held) 5.dp else 3.dp).toPx(), p) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            b.hertz.forEachIndexed { i, hz ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%+.0f".format(s.levels.getOrElse(i) { 0f }), color = Tx1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (hz >= 1000) "%.1f".format(hz / 1000f).removeSuffix(".0") + "k" else "$hz", color = Tx2, fontSize = 11.sp)
                }
            }
        }
    }
}
