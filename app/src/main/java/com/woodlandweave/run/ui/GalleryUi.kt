/*
 * Woodland Weave Run - ui/GalleryUi.kt
 * The element viewer's screen (developer settings, bottom tab): the element chips and the back button.
 */
package com.woodlandweave.run.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.woodlandweave.run.GameEngine
import com.woodlandweave.run.gallery.Gallery
import com.woodlandweave.run.gallery.GalleryGroup
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The game's own button look (the settings' chips): a thin frosted frame, the chosen one lit.
private val GTextC = Color(0xFFEBEBEE)
private val GMuted = Color(0xFFB4B3BD)
private val GEdge = Color(0x33D4D3DA)
private val GLit = Color(0x26FFFFFF)
private val GChipEdge = Color(0x66FFFFFF)
private val GBar = Color(0x8C0B1220)

private val Ember = Color(0xFFFF2A1A)
private val Portal = Color(0xFFA58CFF)
private val Boost = Color(0xFFFFE81A)
private val Freezer = Color(0xFF1650FF)
private val Ghost = Color(0xFF1EEA4A)
private val Shock = Color(0xFFA818FF)
private val Red = Color(0xFFFF1A10)   // the Follow orb
private val Lemon = Color(0xFFF6FF4F)
private val Leaf = Color(0xFF24D975)
private val Bark = Color(0xFF8A6A4A)

/**
 * The element viewer's screen (developer settings, bottom tab): nothing but the picture and the elements to pick at the bottom. One finger turns the
 * camera round the element or the area, to every side, up and down; two fingers zoom and push the view, a tap on the screen touches it (the game's own pickup sounds). No settings, nothing to tune.
 * 5.9.1: one row again. The groups of 5.8.0 are its first button, there is no text over the picture, and the small tab puts the row away altogether.
 */
@Composable
fun GalleryOverlay(engine: GameEngine, selected: String, onClose: () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { engine.galleryTap() }) }
            .pointerInput(Unit) {
                // one finger turns the camera, two zoom and push the view; nothing happens before the finger has gone a little way (that is a tap)
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false); var gone = Offset.Zero; var grown = 1f; var on = false
                    while (true) {
                        val ev = awaitPointerEvent(); if (ev.changes.any { it.isConsumed } || ev.changes.none { it.pressed }) break
                        val pan = ev.calculatePan(); val zoom = ev.calculateZoom(); val two = ev.changes.count { it.pressed } > 1
                        if (!on) { gone += pan; grown *= zoom; on = gone.getDistance() > viewConfiguration.touchSlop || two && kotlin.math.abs(1 - grown) > .03f }
                        if (on) { if (two) { engine.galleryOrbit(0f, 0f, zoom); engine.galleryShift(pan.x, pan.y) } else engine.galleryOrbit(pan.x, pan.y, 1f); ev.changes.forEach { if (it.positionChanged()) it.consume() } }
                    }
                }
            },
    ) {
        var open by remember { mutableStateOf(true) }        // the row; put away, nothing but the picture and the small tab is left
        if (open) Box(
            Modifier.align(Alignment.TopStart).displayCutoutPadding().padding(12.dp).size(38.dp).clip(RoundedCornerShape(8.dp)).background(GBar)
                .border(1.dp, GEdge, RoundedCornerShape(8.dp)).clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { Text("✕", color = GMuted, fontSize = 16.sp) }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            RowTab(open) { open = !open }
            AnimatedVisibility(visible = open, enter = expandVertically(tween(240)), exit = shrinkVertically(tween(200))) { ElementRow(engine, selected) }
        }
    }
}

/** The small tab over the row: it puts the row away and brings it back. (The touch it takes is larger than the tab.) */
@Composable
private fun RowTab(open: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp)
    Box(Modifier.clickable(onClick = onClick).padding(start = 14.dp, top = 12.dp, end = 14.dp)) {
        Box(Modifier.width(46.dp).height(17.dp).clip(shape).background(GBar), contentAlignment = Alignment.Center) {
            Canvas(Modifier.width(14.dp).height(6.dp)) {
                val tip = if (open) size.height else 0f; val foot = size.height - tip
                drawPath(Path().apply { moveTo(0f, foot); lineTo(size.width / 2, tip); lineTo(size.width, foot) }, GTextC.copy(alpha = .8f), style = Stroke(width = 1.6.dp.toPx()))
            }
        }
    }
}

/** One row, as it always was. Its first place is the group on show; a tap on it lays the groups out in the row, a tap on one of those its elements. */
@Composable
private fun ElementRow(engine: GameEngine, selected: String) {
    val shown = Gallery.byId(selected)
    var group by remember { mutableStateOf(shown?.group ?: GalleryGroup.WOOD) }
    var choosing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().background(GBar).navigationBarsPadding().displayCutoutPadding().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (choosing) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (g in GalleryGroup.values()) GalleryButton(g.label, glyphFor(g), g == group) { group = g; choosing = false }
            }
        } else {
            GalleryButton("‹ ${group.label}", glyphFor(group), false) { choosing = true }
            Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(44.dp).background(GChipEdge))
            // (every group scrolls from its own beginning, or from the element on show)
            key(group) {
                val at = with(LocalDensity.current) { (74.dp * (Gallery.of(group).indexOfFirst { it.id == selected } - 1).coerceAtLeast(0)).roundToPx() }
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState(at)), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (item in Gallery.of(group)) GalleryButton(item.label, item.glyph, item.id == selected) { engine.galleryOpen(item.id) }
                }
            }
        }
    }
}

private fun glyphFor(g: GalleryGroup) = when (g) { GalleryGroup.WOOD -> "forest"; GalleryGroup.ORBS -> "follow"; GalleryGroup.SECRETS -> "gate"; GalleryGroup.WORLD -> "mountain"; GalleryGroup.RACER -> "racers" }

@Composable
private fun GalleryButton(label: String, glyph: String, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier.width(68.dp).clip(shape).background(if (on) GLit else Color.Transparent)
            .border(1.dp, if (on) GChipEdge else GEdge, shape).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(34.dp)) { glyphOf(glyph, size.minDimension) }
        Text(label, color = if (on) GTextC else GMuted, fontSize = 9.sp, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
    }
}

/** The small picture on a button: drawn from the game's own colours and shapes (an orb is its glass sphere, a gate is its ring, ...). */
private fun DrawScope.glyphOf(id: String, s: Float) {
    val c = Offset(s / 2, s / 2)
    fun orb(color: Color, r: Float, at: Offset = c) {
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .95f), color.copy(alpha = .55f), color.copy(alpha = 0f)), center = at, radius = r * 1.7f), r * 1.7f, at)
        drawCircle(color.copy(alpha = .85f), r, at, style = Stroke(width = s * .05f))
        drawCircle(Color.White.copy(alpha = .75f), r * .22f, Offset(at.x - r * .3f, at.y - r * .32f))
    }
    fun tri(cx: Float, top: Float, bottom: Float, half: Float, color: Color) {
        val p = Path().apply { moveTo(cx, top); lineTo(cx + half, bottom); lineTo(cx - half, bottom); close() }
        drawPath(p, color)
    }
    when (id) {
        "forest" -> {
            tri(s * .30f, s * .22f, s * .78f, s * .22f, Leaf.copy(alpha = .65f)); tri(s * .70f, s * .18f, s * .76f, s * .22f, Leaf.copy(alpha = .8f)); tri(s * .50f, s * .08f, s * .86f, s * .26f, Leaf)
            drawRect(Bark, Offset(s * .47f, s * .84f), Size(s * .06f, s * .12f))
        }
        "tree0" -> { drawRect(Bark, Offset(s * .45f, s * .55f), Size(s * .10f, s * .38f)); drawCircle(Leaf, s * .30f, Offset(s * .5f, s * .36f)) }
        "tree1" -> {
            drawRect(Bark, Offset(s * .46f, s * .78f), Size(s * .08f, s * .18f))
            tri(s * .5f, s * .06f, s * .46f, s * .22f, Leaf); tri(s * .5f, s * .26f, s * .64f, s * .27f, Leaf); tri(s * .5f, s * .42f, s * .82f, s * .33f, Leaf)
        }
        "tree2" -> { drawRect(Bark, Offset(s * .40f, s * .50f), Size(s * .20f, s * .44f)); drawOval(Leaf, Offset(s * .08f, s * .06f), Size(s * .84f, s * .50f)) }
        "orb-boost" -> orb(Boost, s * .26f)
        "orb-freezer" -> orb(Freezer, s * .26f)
        "orb-ghost" -> orb(Ghost, s * .26f)
        "orb-shock" -> orb(Shock, s * .26f)
        "follow" -> {
            val trail = Path().apply { moveTo(s * .06f, s * .86f); cubicTo(s * .24f, s * .36f, s * .46f, s * .96f, s * .64f, s * .46f) }
            drawPath(trail, Red.copy(alpha = .45f), style = Stroke(width = s * .05f))
            orb(Red, s * .20f, Offset(s * .70f, s * .40f))
        }
        "gate" -> { drawOval(Ember, Offset(s * .22f, s * .08f), Size(s * .56f, s * .84f), style = Stroke(width = s * .08f)); drawLine(Ember.copy(alpha = .4f), Offset(s * .1f, s * .94f), Offset(s * .9f, s * .94f), s * .03f) }
        "daygate" -> {
            drawOval(Portal.copy(alpha = .25f), Offset(s * .10f, s * .38f), Size(s * .80f, s * .34f))
            drawOval(Portal, Offset(s * .10f, s * .38f), Size(s * .80f, s * .34f), style = Stroke(width = s * .07f))
        }
        "relic-spiral" -> {
            for (i in 0 until 26) {
                val a = i * .62f; val r = s * (.05f + i * .0165f)
                drawCircle(Lemon.copy(alpha = .35f + i * .025f), s * .028f, Offset(c.x + cos(a) * r, c.y + sin(a) * r))
            }
        }
        "relic-ring" -> {
            val cols = listOf(Freezer, Ghost, Shock, Color(0xFFFF7A3D), Lemon, Color(0xFFFF6BD6))
            for (i in 0 until 6) {
                val a = (i * 2 * PI / 6).toFloat()
                orb(cols[i], s * .09f, Offset(c.x + cos(a) * s * .32f, c.y + sin(a) * s * .32f))
            }
        }
        "hole" -> {
            drawOval(Portal.copy(alpha = .8f), Offset(s * .04f, s * .34f), Size(s * .92f, s * .32f), style = Stroke(width = s * .05f))
            drawOval(Color(0xFFFF8A3D).copy(alpha = .6f), Offset(s * .14f, s * .40f), Size(s * .72f, s * .20f), style = Stroke(width = s * .03f))
            drawCircle(Color.Black, s * .20f, c)
            drawCircle(Color.White.copy(alpha = .35f), s * .20f, c, style = Stroke(width = s * .015f))
        }
        "xmas" -> {
            tri(s * .5f, s * .08f, s * .48f, s * .20f, Leaf); tri(s * .5f, s * .30f, s * .84f, s * .30f, Leaf); drawRect(Bark, Offset(s * .47f, s * .84f), Size(s * .06f, s * .10f))
            for ((x, y, c1) in listOf(Triple(.42f, .40f, Red), Triple(.58f, .56f, Lemon), Triple(.38f, .72f, Freezer), Triple(.62f, .76f, Red))) drawCircle(c1, s * .035f, Offset(s * x, s * y))
            for (k in 0 until 7) drawCircle(Color.White.copy(alpha = .8f), s * .02f, Offset(s * (.08f + k * .14f), s * (.12f + (k * 37 % 10) * .06f)))
        }
        "pursuer" -> { drawCircle(Brush.radialGradient(listOf(Ember.copy(alpha = .9f), Ember.copy(alpha = 0f)), center = Offset(s * .5f, s * .9f), radius = s * .85f), s * .85f, Offset(s * .5f, s * .9f)); for (x in listOf(.22f, .5f, .8f)) drawRect(Color(0xFF14080A), Offset(s * x - s * .05f, s * .1f), Size(s * .1f, s * .8f)) }
        "stone" -> { drawPath(blob(s, .34f, .10f, .66f, .92f), Color(0xFF8C8B92)); drawPath(blob(s, .12f, .52f, .32f, .92f), Color(0xFF66656E)) }
        "cave", "firecave", "cavern", "fire" -> {
            val hot = id == "firecave" || id == "fire"
            drawArc(if (hot) Color(0xFF5A2A1E) else Color(0xFF6E6A74), 180f, 180f, true, Offset(s * .04f, s * .14f), Size(s * .92f, s * 1.5f)); drawArc(Color(0xFF0A0A12), 180f, 180f, true, Offset(s * .26f, s * .38f), Size(s * .48f, s * 1.04f))
            if (hot) wave(s, .80f, Fire, .07f) else drawCircle(Freezer.copy(alpha = .9f), s * .05f, Offset(s * .72f, s * .78f))
            if (id == "cavern" || id == "fire") orb(Red, s * .09f, Offset(s * .5f, s * .74f))
        }
        "crystal" -> for ((x, h, w) in listOf(Triple(.30f, .46f, .09f), Triple(.50f, .74f, .11f), Triple(.70f, .54f, .09f))) {
            val p = Path().apply { moveTo(s * x, s * (.90f - h)); lineTo(s * (x + w), s * (1.02f - h)); lineTo(s * (x + w * .8f), s * .90f); lineTo(s * (x - w * .8f), s * .90f); lineTo(s * (x - w), s * (1.02f - h)); close() }
            drawPath(p, Brush.verticalGradient(listOf(Color(0xFFBDF3FF), Color(0xFF2E9BE0)), 0f, s))
        }
        "fall", "racefall" -> {
            for (k in 0 until 5) drawLine(Water.copy(alpha = .55f + .1f * (k % 3)), Offset(s * (.26f + k * .12f), s * .10f), Offset(s * (.26f + k * .12f), s * (.74f + .05f * (k % 2))), s * .055f)
            drawOval(Water.copy(alpha = .45f), Offset(s * .10f, s * .72f), Size(s * .80f, s * .20f)); if (id == "racefall") orb(Red, s * .10f, Offset(s * .5f, s * .76f))
        }
        "lake" -> { drawOval(Water, Offset(s * .06f, s * .36f), Size(s * .88f, s * .44f)); drawOval(Color(0xFF0C4F86), Offset(s * .26f, s * .46f), Size(s * .48f, s * .24f)) }
        "deep" -> { drawRect(Brush.verticalGradient(listOf(Water, Color(0xFF062C52)), s * .16f, s), Offset(s * .06f, s * .22f), Size(s * .88f, s * .70f)); wave(s, .22f, Color(0xFFBDEBFF), .05f); for ((x, y) in listOf(.40f to .70f, .52f to .54f, .46f to .40f)) drawCircle(Color.White.copy(alpha = .6f), s * .045f, Offset(s * x, s * y), style = Stroke(width = s * .02f)) }
        "volcano", "rim" -> {
            val p = Path().apply { moveTo(s * .04f, s * .90f); lineTo(s * .36f, s * .34f); lineTo(s * .64f, s * .34f); lineTo(s * .96f, s * .90f); close() }
            drawPath(p, Color(0xFF4E4348)); drawOval(Fire, Offset(s * .35f, s * .27f), Size(s * .30f, s * .13f)); drawLine(Fire, Offset(s * .54f, s * .38f), Offset(s * .64f, s * .88f), s * .05f)
            if (id == "rim") orb(Red, s * .09f, Offset(s * .30f, s * .26f))
        }
        "lava" -> { for ((y, a) in listOf(.34f to .6f, .52f to 1f, .70f to .8f)) wave(s, y, Fire.copy(alpha = a), .10f) }
        "dunes" -> { wave(s, .50f, Color(0xFFE3C07C), .10f); wave(s, .68f, Color(0xFFC79D58), .12f); drawCircle(Color(0xFFFFE2A6), s * .10f, Offset(s * .74f, s * .24f)) }
        "gorge" -> { drawPath(poly(s, .04f, .16f, .34f, .16f, .44f, .92f, .04f, .92f), Color(0xFFA4502E)); drawPath(poly(s, .96f, .10f, .64f, .10f, .56f, .92f, .96f, .92f), Color(0xFF7E3A22)) }
        "canyon" -> { drawPath(poly(s, .04f, .30f, .34f, .30f, .42f, .92f, .04f, .92f), Color(0xFFB0713E)); drawPath(poly(s, .96f, .30f, .66f, .30f, .58f, .92f, .96f, .92f), Color(0xFF8E552C)); drawPath(poly(s, .40f, .76f, .60f, .76f, .58f, .92f, .42f, .92f), Water) }
        "mountain", "snow" -> { tri(s * .5f, s * .12f, s * .90f, s * .44f, Color(0xFF5C6680)); drawPath(poly(s, .50f, .12f, .66f, .40f, .56f, .36f, .49f, .46f, .42f, .37f, .34f, .40f), Color.White); if (id == "snow") orb(Red, s * .09f, Offset(s * .72f, s * .60f)) }
        "highland" -> { tri(s * .30f, s * .34f, s * .90f, s * .28f, Color(0xFF6A7C8C)); tri(s * .66f, s * .20f, s * .90f, s * .34f, Color(0xFF50606E)); drawLine(Color.White.copy(alpha = .5f), Offset(s * .06f, s * .56f), Offset(s * .94f, s * .56f), s * .04f) }
        "dusk" -> { drawCircle(Brush.verticalGradient(listOf(Color(0xFFFF9A5C), Color(0xFF8A4DFF)), s * .2f, s * .8f), s * .24f, Offset(s * .5f, s * .48f)); drawRect(Color(0xFF2A1E3C), Offset(s * .06f, s * .62f), Size(s * .88f, s * .26f)) }
        "racers" -> for ((k, c1) in listOf(Shock, Ghost, Red, Freezer, Boost).withIndex()) orb(c1, s * .085f, Offset(s * (.12f + k * .19f), s * (.50f + (if (k % 2 == 0) .08f else -.08f))))
        "loop" -> { drawCircle(Violet, s * .30f, Offset(s * .5f, s * .46f), style = Stroke(width = s * .07f)); drawLine(Violet, Offset(s * .04f, s * .78f), Offset(s * .96f, s * .78f), s * .06f); orb(Red, s * .08f, Offset(s * .5f, s * .22f)) }
        "corkscrew" -> { for (k in 0 until 3) drawOval(Violet.copy(alpha = .6f + .2f * k), Offset(s * (.08f + k * .24f), s * .26f), Size(s * .34f, s * .48f), style = Stroke(width = s * .05f)); orb(Red, s * .08f, Offset(s * .5f, s * .30f)) }
        "pipe" -> { for ((r1, a) in listOf(.42f to .9f, .28f to .6f, .16f to .4f)) drawCircle(Color(0xFFBFE8FF).copy(alpha = a), s * r1, c, style = Stroke(width = s * .04f)); orb(Red, s * .08f, Offset(s * .5f, s * .80f)) }
        "leap" -> { drawPath(poly(s, .02f, .56f, .34f, .46f, .34f, .92f, .02f, .92f), Color(0xFFB99A69)); drawPath(poly(s, .70f, .62f, .98f, .62f, .98f, .92f, .70f, .92f), Color(0xFFB99A69)); orb(Red, s * .10f, Offset(s * .54f, s * .28f)) }
        "bridge" -> { drawRect(Color(0xFF8C8B92), Offset(s * .02f, s * .46f), Size(s * .96f, s * .10f)); drawPath(poly(s, .02f, .56f, .20f, .56f, .10f, .92f, .02f, .92f), Color(0xFF5E5D66)); drawPath(poly(s, .98f, .56f, .80f, .56f, .90f, .92f, .98f, .92f), Color(0xFF5E5D66)); orb(Red, s * .09f, Offset(s * .5f, s * .34f)) }
    }
}

private val Fire = Color(0xFFFF7A1A)
private val Water = Color(0xFF3FA9E0)
private val Violet = Color(0xFFB03DFF)

/** A closed shape through the points (x, y by turns, 0..1 of the picture). */
private fun poly(s: Float, vararg q: Float) = Path().apply { for (k in 0 until q.size / 2) { val x = q[2 * k] * s; val y = q[2 * k + 1] * s; if (k == 0) moveTo(x, y) else lineTo(x, y) }; close() }
/** A stone: round at the top, broad at its foot. */
private fun blob(s: Float, l: Float, t: Float, r: Float, b: Float) = Path().apply { moveTo(l * s, b * s); cubicTo(l * s, t * s, (l + r) / 2 * s, t * s, (l + r) / 2 * s, t * s); cubicTo((l + r) / 2 * s, t * s, r * s, t * s, r * s, b * s); close() }
/** A wavy line across the picture at the height [y]. */
private fun DrawScope.wave(s: Float, y: Float, color: Color, thick: Float) {
    val p = Path().apply { moveTo(s * .04f, s * y); cubicTo(s * .20f, s * (y - .10f), s * .34f, s * (y - .10f), s * .50f, s * y); cubicTo(s * .66f, s * (y + .10f), s * .80f, s * (y + .10f), s * .96f, s * y) }
    drawPath(p, color, style = Stroke(width = s * thick))
}
