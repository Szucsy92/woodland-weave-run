/*
 * Woodland Weave Run - ui/CountLetters.kt
 * The countdown before a race: 3, 2, 1 and GO! in the phone's own plain typeface at its boldest (6.5.0; from 6.4.2 to 6.4.3 they were letters drawn for the game), with the electric violet edge of the
 * Racer's way glowing round them.
 */
package com.woodlandweave.run.ui

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/** What is written in them. */
internal fun isCount(text: String) = text == "GO!" || text.length == 1 && text[0].isDigit()

/** [text] in letters [high] tall. */
@Composable
internal fun CountText(text: String, high: Dp, modifier: Modifier = Modifier) {
    val h = with(LocalDensity.current) { high.toPx() }; val room = h * .24f   // (for the light round it)
    // its outline, as high as asked for whatever the phone's typeface is, its left upper corner at ([room], [room])
    val box = remember { RectF() }
    val path = remember(text, h) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.create("sans-serif-black", Typeface.NORMAL), Typeface.BOLD); textSize = 200f }
        val p = android.graphics.Path(); pen.getTextPath("0", 0, 1, 0f, 0f, p); p.computeBounds(box, true); pen.textSize = 200f * h / box.height().coerceAtLeast(1f)
        p.reset(); pen.getTextPath(text, 0, text.length, 0f, 0f, p); p.computeBounds(box, true); p.offset(room - box.left, room - box.top); p.computeBounds(box, true); p.asComposePath()
    }
    val size = with(LocalDensity.current) { (box.right + room).toDp() to (box.bottom + room).toDp() }
    Canvas(modifier.size(size.first, size.second)) {
        // the light: a few wide, faint strokes over each other (a blur is not to be had in the picture of every phone)
        for (k in GLOW.indices step 2) drawPath(path, EdgeLight.copy(alpha = GLOW[k + 1]), style = Stroke(GLOW[k] * h, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, EdgeLine, style = Stroke(.056f * h, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, Brush.verticalGradient(listOf(Color.White, Color(0xFFEAD6FF)), startY = room, endY = room + h))
    }
}
private val EdgeLine = Color(0xFFC81EFF); private val EdgeLight = Color(0xFF9A10FF)
private val GLOW = floatArrayOf(.36f, .045f, .28f, .06f, .20f, .09f, .135f, .14f, .09f, .26f)
