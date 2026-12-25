/*
 * Woodland Weave Run - ui/LessonUi.kt
 * What a new player is shown, once (sim/Lesson.kt), one thing at a time (6.8.0): no window, only the game a good deal darker and slower, and on it one line and one small moving picture, where the thing
 * itself is on the screen: the ring at the pause button, the brake on the left half, the gas and the boost on the right half. It takes no touch away from the game: what it shows can be done at once, and that ends it.
 */
package com.woodlandweave.run.ui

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.woodlandweave.run.RaceHud
import com.woodlandweave.run.sim.Card
import com.woodlandweave.run.sim.Lesson
import com.woodlandweave.run.sim.MAX_IMPACTS
import com.woodlandweave.run.sim.ringAt
import com.woodlandweave.run.sim.ringBack
import kotlin.math.PI
import kotlin.math.sin

/** How dark the game gets behind it: a quarter of its light is left (.53 of its values, as a screen shows them). Over a race with friends, which does not wait, much less. */
private const val VEIL = .47f; private const val VEIL_LIVE = .18f
private val Line = Color(0xFFF4F2FA); private val BoostC = Color(0xFFA6ECFF); private val DoneC = Color(0xFF8CF5AE); private val HitC = Color(0xFFFF9A94); private val Words = TextStyle(shadow = Shadow(Color(0xCC030306), Offset(0f, 1f), 10f))

/** One thing at a time ([l]). [leave]: there is a leave button in the corner, no pause button (with friends). */
@Composable
internal fun LessonOverlay(l: Lesson, leave: Boolean, onPause: () -> Unit) {
    // one clock for the picture (s): what the finger or the phone does
    val clock = rememberInfiniteTransition(label = "lesson").animateFloat(0f, CYCLE, infiniteRepeatable(tween((CYCLE * 1000).toInt(), easing = LinearEasing), RepeatMode.Restart), label = "clock")
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (l.held) VEIL else VEIL_LIVE))) {
        when (l.card) {
            Card.TILT -> Middle("Tilt to steer", l.done) { tilting(sway(clock.value)) }
            Card.TOUCH -> Middle("Hold and drag to steer", l.done) { dragging(sway(clock.value)) }
            Card.DRAG -> Middle("Drag the same finger to steer", l.done) { dragging(sway(clock.value)) }
            Card.HIT -> HitCorner(l, onPause)
            Card.BOOST -> {
                if (!leave) Corner(onPause, { EnergyRing(FullRing, 10f, it) }) { Text("Full: boost ready", color = BoostC, fontSize = 14.sp, style = Words) }
                Half(true, if (l.start) "Double tap: boost start" else "Double tap: boost", BoostC, l.done) { val c = clock.value % 2.5f; finger(maxOf(press(c, .3f, .52f), press(c, .65f, .87f)), if (c >= .75f) (1 - (c - .75f) / .9f).coerceIn(0f, 1f) else 0f, BoostC) }
            }
            Card.GAS -> Half(true, "Hold right: gas", Line, l.done) { finger(press(clock.value % 2.5f, .3f, 2.1f), 0f, Line) }
            Card.BRAKE -> Half(false, "Hold left: brake", Line, l.done) { finger(press(clock.value % 2.5f, .3f, 2.1f), 0f, Line) }
        }
    }
}

/** How he steers: in the middle. */
@Composable
private fun BoxScope.Middle(words: String, done: Boolean, picture: DrawScope.() -> Unit) = Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Canvas(Modifier.size(190.dp, 112.dp)) { picture() }
    Said(words, Line, done)
}

/** What a finger does on one half of the screen: there, and that half a little lighter. */
@Composable
private fun BoxScope.Half(right: Boolean, words: String, colour: Color, done: Boolean, picture: DrawScope.() -> Unit) {
    val light = listOf(Color.Transparent, colour.copy(alpha = .10f))
    Box(Modifier.align(if (right) Alignment.CenterEnd else Alignment.CenterStart).fillMaxHeight().fillMaxWidth(.5f).background(Brush.horizontalGradient(if (right) light else light.reversed())).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Canvas(Modifier.size(128.dp, 112.dp)) { picture() }
            Said(words, colour, done)
        }
    }
}

@Composable
private fun Said(words: String, colour: Color, done: Boolean) = Text(words + (if (done) "  ✓" else ""), color = if (done) DoneC else colour, fontSize = 22.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, style = Words)

/** The first hit: the ring round the pause button fills up, stays full, and goes back to the one hit it is; the words say what is seen at that moment. */
@Composable
private fun BoxScope.HitCorner(l: Lesson, onPause: () -> Unit) {
    var t by remember { mutableStateOf(0.0) }
    LaunchedEffect(Unit) { var from = -1L; while (true) withFrameNanos { if (from < 0) from = it; t = (it - from) / 1e9 } }
    val shown by remember { derivedStateOf { ringAt(t, l.hits) } }; val back by remember { derivedStateOf { t >= ringBack(l.hits) } }
    Corner(onPause, { HitOutline(shown, it) }) {
        val full = shown == MAX_IMPACTS - 1 && !back
        Text(if (back) (if (l.hits == 1) "This was your first" else "You have had ${l.hits}") else if (full) "Full: the next hit ends the run" else "Every hit fills the red ring", color = if (full) HitC else Line, fontSize = 20.sp, fontWeight = FontWeight.Medium, style = Words)
    }
}

/** The pause button at its own place, in full light, with its [ring] round it and the words beside it. */
@Composable
private fun BoxScope.Corner(onPause: () -> Unit, ring: @Composable (Modifier) -> Unit, words: @Composable () -> Unit) {
    Row(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(start = 12.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).border(1.dp, Line.copy(alpha = .5f), RoundedCornerShape(10.dp)).clickable(onClick = onPause))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(2) { Box(Modifier.size(width = 4.dp, height = 15.dp).clip(RoundedCornerShape(1.dp)).background(Line)) } }
            ring(Modifier.fillMaxSize())
        }
        words()
    }
}

private const val CYCLE = 5f
private val FullRing = RaceHud(energy = 1f, ready = true)
private fun sway(c: Float) = sin(c / CYCLE * 4 * PI).toFloat()
/** 0..1: how far the finger is down between [from] and [to]. */
private fun press(c: Float, from: Float, to: Float): Float = (minOf(c - from, to - c) / .1f).coerceIn(0f, 1f)

/** A fingertip on the glass: [down] 0..1; rings go out from where it presses, and [burst] 1..0 a wide one as the boost goes off. */
private fun DrawScope.finger(down: Float, burst: Float, colour: Color) {
    val u = size.height / 84f; val tip = Offset(size.width / 2, 30 * u); val lift = (1 - down) * 9 * u; val w = 21 * u
    if (down > 0f) { drawCircle(colour.copy(alpha = .22f * down), 25 * u * (.6f + .4f * down), tip); drawCircle(colour.copy(alpha = .85f * down), 25 * u * (.6f + .4f * down), tip, style = Stroke(1.8f * u)) }
    if (burst > 0f) drawCircle(colour.copy(alpha = burst), (25 + 24 * (1 - burst)) * u, tip, style = Stroke(2.4f * u))
    rotate(-14f, tip) {
        val at = Offset(tip.x - w / 2, tip.y - w / 2 + lift); val box = Size(w, 47 * u)
        drawRoundRect(Color(0xFF14121C).copy(alpha = .55f), at, box, CornerRadius(w / 2)); drawRoundRect(Line, at, box, CornerRadius(w / 2), style = Stroke(2.2f * u))
        drawRoundRect(Line.copy(alpha = .55f), Offset(at.x + w * .25f, at.y + 3.5f * u), Size(w * .5f, 9 * u), CornerRadius(w * .25f), style = Stroke(1.5f * u))   // (the nail)
    }
}

/** The phone on its side, leaning to and fro ([turn] -1..1); the orb in it goes where it leans. */
private fun DrawScope.tilting(turn: Float) {
    val u = size.height / 112f; val m = Offset(size.width / 2, size.height / 2)
    for (side in intArrayOf(-1, 1)) arrow(m, 84 * u, side, u, .25f + .75f * (turn * side).coerceAtLeast(0f))
    rotate(turn * 20f, m) { phone(m, u); drawCircle(Line, 7 * u, Offset(m.x + turn * 32 * u, m.y)) }
}
/** The finger held on the glass and drawn aside; the orb goes with it. */
private fun DrawScope.dragging(turn: Float) {
    val u = size.height / 112f; val m = Offset(size.width / 2, size.height / 2); phone(m, u)
    val x = m.x + turn * 30 * u; drawLine(Line.copy(alpha = .35f), Offset(m.x - 38 * u, m.y + 8 * u), Offset(m.x + 38 * u, m.y + 8 * u), 2 * u, StrokeCap.Round)
    drawCircle(Line, 6 * u, Offset(m.x + turn * 32 * u, m.y - 16 * u))
    drawCircle(BoostC.copy(alpha = .30f), 13 * u, Offset(x, m.y + 8 * u)); drawCircle(BoostC, 13 * u, Offset(x, m.y + 8 * u), style = Stroke(2 * u))
    for (side in intArrayOf(-1, 1)) { val a = .25f + .75f * (turn * side).coerceAtLeast(0f); val ax = m.x + side * 74 * u; for (k in intArrayOf(-1, 1)) drawLine(Line.copy(alpha = a), Offset(ax + side * 7 * u, m.y), Offset(ax, m.y + k * 8 * u), 2.4f * u, StrokeCap.Round) }
}
private fun DrawScope.phone(m: Offset, u: Float) {
    val s = Size(112 * u, 62 * u); val at = Offset(m.x - s.width / 2, m.y - s.height / 2)
    drawRoundRect(Color(0xFF14121C).copy(alpha = .45f), at, s, CornerRadius(10 * u)); drawRoundRect(Line, at, s, CornerRadius(10 * u), style = Stroke(2.4f * u))
}
/** A bent arrow at the phone's side, the way it leans. */
private fun DrawScope.arrow(m: Offset, r: Float, side: Int, u: Float, a: Float) {
    val c = Line.copy(alpha = a); val from = if (side > 0) -24f else 204f; val sweep = 48f * side
    drawArc(c, from, sweep, false, Offset(m.x - r, m.y - r), Size(2 * r, 2 * r), style = Stroke(2.4f * u, cap = StrokeCap.Round))
    val end = (from + sweep) * PI / 180; val e = Offset(m.x + r * kotlin.math.cos(end).toFloat(), m.y + r * sin(end).toFloat())
    rotate(from + sweep + (if (side > 0) 90f else -90f), e) { for (k in intArrayOf(-1, 1)) drawLine(c, e, Offset(e.x - 8 * u, e.y + k * 6 * u), 2.4f * u, StrokeCap.Round) }
}
