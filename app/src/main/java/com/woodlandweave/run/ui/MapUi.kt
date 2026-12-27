/*
 * Woodland Weave Run - ui/MapUi.kt
 * What lies over the map one picks a place on (sim/WorldMap.kt draws nothing of it itself): the fingers' ways (one moves it, or looks round near the ground; two zoom, turn and tilt it), the names of the
 * lands and of what is to be seen there, and one's own orb at the foot of the screen, to be picked up and put where the run is to begin.
 */
package com.woodlandweave.run.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.woodlandweave.run.GameEngine
import com.woodlandweave.run.UiState
import com.woodlandweave.run.input.TwoFingers
import com.woodlandweave.run.sim.StartPlace
import com.woodlandweave.run.sim.WorldMap
import com.woodlandweave.run.world.SightKind
import com.woodlandweave.run.world.Sights
import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Wilds
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

private val Ink = Color(0xFFF2F0F6)
private val Quiet = Color(0xFFC9C5D4)

@Composable
fun MapOverlay(ui: UiState, engine: GameEngine) {
    val density = LocalDensity.current.density; var size by remember { mutableStateOf(IntSize(1, 1)) }
    fun u(x: Float) = ((x - size.width / 2f) / size.height).toDouble()
    fun v(y: Float) = ((size.height / 2f - y) / size.height).toDouble()
    var frame by remember { mutableLongStateOf(0L) }; LaunchedEffect(Unit) { while (true) withFrameNanos { frame = it } }
    var tried by remember { mutableStateOf(false) }   // (he has moved it: the first hint goes)
    Box(
        Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInput(Unit) {
            val two = TwoFingers(9f * density); var lastTap = 0L; var lastAt = Offset.Zero
            awaitEachGesture {
                val first = awaitFirstDown(requireUnconsumed = false); first.consume(); val began = first.uptimeMillis; val from = first.position; var most = 1; var moved = false; var one = first.position; var pair: Pair<PointerId, PointerId>? = null; var upAt = began
                while (true) {
                    val ev = awaitPointerEvent(); val on = ev.changes.filter { it.pressed }; ev.changes.forEach { it.consume(); upAt = it.uptimeMillis }; if (on.isEmpty()) break; if (on.size > most) most = on.size
                    if (on.size >= 2) {
                        val a = on[0]; val b = on[1]; if (pair != a.id to b.id) { pair = a.id to b.id; two.begin(a.position.x, a.position.y, b.position.x, b.position.y); continue }
                        val m = two.move(a.position.x, a.position.y, b.position.x, b.position.y); moved = true; tried = true; val h = size.height.toFloat()
                        engine.onMap { q ->
                            when (m.way) {
                                // both up: level; both down: from above. And sideways it turns round the place
                                TwoFingers.Way.TILT -> { q.lean(-(m.dy / h).toDouble()); q.twist((m.dx / h) * 1.6) }
                                TwoFingers.Way.PINCH -> { if (m.zoom != 1f) q.zoom(m.zoom.toDouble(), u(m.x), v(m.y)); if (m.twist != 0f) q.twist(m.twist.toDouble()); if (!q.looks && (m.dx != 0f || m.dy != 0f)) q.drag(u(m.x - m.dx), v(m.y - m.dy), u(m.x), v(m.y)) }
                                TwoFingers.Way.NONE -> {}
                            }
                        }
                        one = a.position
                    } else {
                        val a = on[0]; if (pair != null) { pair = null; one = a.position; continue }   // (one of two was lifted: the other one does not jump)
                        if (!moved && hypot(a.position.x - from.x, a.position.y - from.y) < 8f * density) continue
                        if (!moved) { moved = true; tried = true }; val p = one; val n = a.position; one = n; if (p != n) engine.onMap { it.drag(u(p.x), v(p.y), u(n.x), v(n.y)) }
                    }
                }
                if (!moved && most == 1 && upAt - began < 320) {
                    // a tap near the ground: there he goes; two of them from above: nearer
                    val twice = began - lastTap < 330 && hypot(from.x - lastAt.x, from.y - lastAt.y) < 40f * density; lastTap = if (twice) 0L else upAt; lastAt = from
                    engine.onMap { if (it.looks) it.walk(u(from.x), v(from.y)) else if (twice) it.nearer(u(from.x), v(from.y)) }
                }
            }
        },
    ) {
        val m = engine.map; if (m != null && ui.mapReady && frame >= 0) Names(m, size, frame)
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            if (!ui.mapBusy) {
                Row(Modifier.align(Alignment.TopStart), verticalAlignment = Alignment.CenterVertically) {
                    MapButton("‹") { engine.closeMap() }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(if (ui.mapReady) "Choose a place" else "Drawing the map…", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Medium, style = Shade)
                        Text(ui.mapSays.ifEmpty { if (m?.looks == true) "Drag to look round, tap to walk" else "Drag your orb to where you want to run" }, color = if (ui.mapSays.isEmpty()) Quiet else Color(0xFFFFC477), fontSize = 12.sp, style = Shade)
                    }
                }
                Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
                    // which way is north; a tap turns it up again
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x99101A2C)).border(1.dp, Color(0x33D4D3DA), RoundedCornerShape(22.dp)).clickable { engine.onMap { it.north() } }, contentAlignment = Alignment.Center) {
                        Canvas(Modifier.size(26.dp).graphicsLayer { rotationZ = if (frame >= 0) ((m?.turn ?: 0.0) * 180 / PI).toFloat() else 0f }) {
                            val c = center; val r = this.size.minDimension / 2; val n = androidx.compose.ui.graphics.Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r * .38f, c.y); lineTo(c.x - r * .38f, c.y); close() }; val s = androidx.compose.ui.graphics.Path().apply { moveTo(c.x, c.y + r); lineTo(c.x + r * .38f, c.y); lineTo(c.x - r * .38f, c.y); close() }
                            drawPath(n, Color(0xFFFF6A5E)); drawPath(s, Color(0xCCF2F0F6))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (m != null && frame >= 0 && m.dist < 700) MapButton("⤒") { engine.onMap { it.away() } }
                }
                if (ui.mapReady && !tried) Text("One finger moves the map  ·  two zoom and turn it  ·  two up or down tilt it", color = Quiet, fontSize = 11.sp, style = Shade, modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 4.dp))
            }
        }
        if (ui.mapReady && !ui.mapBusy) OwnOrb(ui, engine, size, ::u, ::v)
    }
}

private val Shade = TextStyle(shadow = Shadow(Color(0xB3030306), Offset(0f, 2f), 14f))

@Composable
private fun MapButton(t: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(Color(0x99101A2C)).border(1.dp, Color(0x33D4D3DA), RoundedCornerShape(22.dp)).clickable(onClick = onClick), contentAlignment = Alignment.Center) { Text(t, color = Ink, fontSize = 20.sp) }
}

/** His orb, waiting at the foot of the screen; it is picked up, hangs a little over the finger so that one sees where it goes, and is put down. */
@Composable
private fun OwnOrb(ui: UiState, engine: GameEngine, size: IntSize, u: (Float) -> Double, v: (Float) -> Double) {
    val density = LocalDensity.current.density; val scope = rememberCoroutineScope(); var held by remember { mutableStateOf<Offset?>(null) }; val back = remember { Animatable(0f) }; var left by remember { mutableStateOf(Offset.Zero) }
    val home = Offset(size.width / 2f, size.height - 62f * density); val lift = 58f * density; val c = podColour(ui.settings.orbColour)
    val beat by rememberInfiniteTransition(label = "orb").animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart), label = "beat")
    val at = held?.let { Offset(it.x, it.y - lift) } ?: (left + (home - left) * back.value).let { if (left == Offset.Zero) home else it }; val r = 34f * density
    Box(Modifier.offset { IntOffset((at.x - r * 2).roundToInt(), (at.y - r * 2).roundToInt()) }.size((r * 4 / density).dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val m = center; val q = r * .62f
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .55f), c.copy(alpha = 0f)), m, r * 1.7f), r * 1.7f, m)
            if (held == null) drawCircle(c.copy(alpha = .5f * (1 - beat)), q * (1f + beat * .9f), m, style = androidx.compose.ui.graphics.drawscope.Stroke(2f * density))
            drawCircle(Brush.radialGradient(listOf(Color.White, c, c.copy(red = c.red * .45f, green = c.green * .45f, blue = c.blue * .45f)), m - Offset(q * .32f, q * .36f), q * 1.7f), q, m)
        }
    }
    // the place one takes hold of it (a little larger than it looks)
    Box(Modifier.offset { IntOffset((home.x - r * 1.3f).roundToInt(), (home.y - r * 1.3f).roundToInt()) }.size((r * 2.6f / density).dp).pointerInput(size) {
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false); d.consume(); val o = Offset(home.x - r * 1.3f, home.y - r * 1.3f); var p = d.position + o; held = p; val from = p
            while (true) { val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull { it.id == d.id }; ev.changes.forEach { it.consume() }; if (ch == null || !ch.pressed) break; p = ch.position + o; held = p; engine.mapHover(u(p.x), v(p.y - lift), hypot(p.x - from.x, p.y - from.y) > 40 * density) }
            // (a mere touch, or put back where it was: nothing)
            if (hypot(p.x - from.x, p.y - from.y) > 40 * density) engine.mapDrop(u(p.x), v(p.y - lift)) else engine.mapHover(0.0, 0.0, false)
            left = Offset(p.x, p.y - lift); held = null; scope.launch { back.snapTo(0f); back.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        }
    })
}

/** The names of the lands from afar; nearer, what is to be seen in them. [frame] makes them follow the map: without it Compose would leave them where they are, the map itself being the same one. */
@Composable
private fun Names(m: WorldMap, size: IntSize, @Suppress("UNUSED_PARAMETER") frame: Long) {
    val lands = remember { landNames() }; val p = remember { V3() }; val sights = remember { Sights.all.filter { it.kind != SightKind.GORGE && it.kind != SightKind.SUMMIT } }; if (m.live) return
    val far = ((m.dist - 420) / 500).coerceIn(0.0, 1.0).toFloat(); val near = (1 - (m.dist - 620) / 500).coerceIn(0.0, 1.0).toFloat() * ((m.dist - 30) / 60).coerceIn(0.0, 1.0).toFloat()
    @Composable fun name(x: Double, z: Double, up: Double, t: String, a: Float, big: Boolean, reach: Double) {
        if (a < .02f) return; m.project(x, Wilds.land(x, z) + up, z, p); if (p.z <= 1) return; val px = size.width / 2f + p.x * size.height; val py = size.height / 2f - p.y * size.height; if (px < -200 || px > size.width + 200 || py < 0 || py > size.height) return
        val d = hypot(Wilds.near(x - m.x), Wilds.near(z - m.z)); val k = a * (1 - ((d - reach * .8) / (reach * .2)).coerceIn(0.0, 1.0)).toFloat(); if (k < .02f) return
        Text(t, color = if (big) Ink else Quiet, fontSize = if (big) 15.sp else 11.sp, letterSpacing = if (big) 2.4.sp else .4.sp, fontWeight = if (big) FontWeight.Light else FontWeight.Normal, maxLines = 1, textAlign = TextAlign.Center, style = Shade,
            modifier = Modifier.graphicsLayer { alpha = k; translationX = px.toFloat() - this.size.width / 2; translationY = py.toFloat() - this.size.height })
    }
    for (l in lands) name(l.x, l.z, 30.0, l.name.uppercase(), far, true, 1700.0)
    for (s in sights) name(s.x, s.z, 12.0, when (s.kind) { SightKind.CAVE -> "cave"; SightKind.FALL -> "waterfall"; SightKind.WATER -> "lake"; SightKind.CRATER -> "crater"; else -> "" }, near, false, 900.0)
}
private class LandName(val name: String, val x: Double, val z: Double)
/** Every land's name in the middle of its largest piece: the place in it that is farthest from any other land. */
private fun landNames(): List<LandName> {
    val n = 64; val s = Wilds.SIZE / n; val kind = IntArray(n * n) { Wilds.kind((it % n - n / 2 + .5) * s, (it / n - n / 2 + .5) * s) }
    return StartPlace.entries.filter { it.land >= 0 }.map { l ->
        var best = 0; var most = -1.0
        for (k in kind.indices) if (kind[k] == l.land) { var r = 1; while (r < 14 && (0 until 16).all { val a = it * PI / 8; kind[Math.floorMod(k / n + (sin(a) * r).roundToInt(), n) * n + Math.floorMod(k % n + (cos(a) * r).roundToInt(), n)] == l.land }) r++; if (r > most) { most = r.toDouble(); best = k } }
        LandName(l.label, (best % n - n / 2 + .5) * s, (best / n - n / 2 + .5) * s)
    }
}
