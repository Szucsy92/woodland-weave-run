/*
 * Woodland Weave Run - ui/TaleLetters.kt
 * The countdown's own letters (6.4.2): 3, 2, 1 and GO!, bold and round, as out of a book of tales, with the electric violet edge of the Racer's way glowing round them. They are drawn for the game,
 * so no font has to come with it: each is a closed outline of a few dozen points, 1000 high, rounded between them.
 */
package com.woodlandweave.run.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object TaleLetters {
    /** [wide]: how wide it is for a height of 1; [line]: its outlines, "x,y x,y ... / x,y ..." in thousandths of its height. */
    class Letter(val wide: Float, line: String) {
        val outlines: List<FloatArray> = line.split(" / ").map { o -> val p = o.trim().split(" "); FloatArray(p.size * 2) { i -> p[i / 2].split(",")[i % 2].toInt() / 1000f } }
    }
    val all: Map<Char, Letter> = mapOf(
        '3' to Letter(0.658f, "345,-6 296,-5 247,4 193,26 146,55 105,94 64,160 36,188 25,208 21,230 27,266 48,296 79,313 116,315 149,301 173,274 181,254 183,231 169,179 189,153 221,129 266,114 307,115 " +
            "355,136 370,151 380,171 385,201 382,234 372,268 354,301 328,333 299,359 210,410 200,424 197,443 205,465 225,478 306,481 378,502 417,525 448,558 468,599 474,647 461,708 " +
            "434,759 391,809 358,833 307,853 249,859 188,848 147,824 147,815 174,774 178,736 173,715 162,694 129,665 86,656 46,667 15,695 0,736 4,773 23,809 41,858 65,896 92,924 " +
            "131,952 179,976 229,990 289,998 356,996 421,981 479,957 540,917 588,869 622,818 648,753 658,694 656,647 647,600 632,562 607,519 583,488 545,453 506,429 453,407 447,401 " +
            "505,336 525,302 539,266 547,231 548,186 532,121 501,71 455,30 401,5"),
        '2' to Letter(0.648f, "258,-7 204,11 164,32 125,62 91,99 62,146 35,224 12,262 6,289 9,320 31,358 67,381 111,385 151,368 178,338 188,298 179,255 148,216 153,196 178,160 209,135 248,120 285,118 " +
            "304,123 349,146 368,164 381,189 388,224 389,269 372,371 339,464 300,536 239,618 110,758 59,821 6,906 0,924 1,939 16,963 44,970 62,964 86,939 112,926 143,918 175,920 " +
            "248,942 351,993 394,1010 452,1019 501,1014 537,1002 574,980 606,949 627,917 642,878 648,829 645,772 634,753 614,746 596,753 587,767 575,814 559,841 530,866 497,876 " +
            "468,875 436,867 331,820 286,804 238,794 233,788 410,627 468,556 519,476 556,394 573,328 579,237 571,186 556,144 530,98 500,63 454,27 410,5 358,-10 305,-13"),
        '1' to Letter(0.553f, "289,5 259,12 234,32 223,54 217,88 173,161 136,204 96,237 56,236 28,247 8,269 0,300 6,331 17,349 36,363 61,366 87,361 124,343 167,315 208,280 216,282 187,664 184,876 " +
            "169,886 126,889 105,882 78,860 62,858 43,868 38,889 45,908 68,936 109,967 151,980 211,984 253,1009 293,1016 323,1011 358,994 426,994 475,979 500,961 522,938 547,899 " +
            "553,880 544,860 524,852 509,857 479,885 454,896 407,893 394,889 388,881 374,723 381,302 370,140 359,63 350,39 324,14"),
        'G' to Letter(0.831f, "379,5 289,21 221,55 149,112 91,179 46,260 15,348 0,447 0,538 16,640 45,730 93,824 146,891 200,938 284,982 356,1003 397,1009 447,1009 517,998 578,975 628,944 680,894 " +
            "722,829 752,749 765,659 750,610 816,585 827,571 831,553 820,529 794,519 726,526 569,523 517,529 467,544 427,566 412,584 410,612 427,632 451,636 484,623 509,619 619,626 " +
            "628,631 611,724 595,761 577,789 547,820 514,840 473,853 426,856 381,849 343,835 304,812 274,782 244,736 215,662 201,582 199,494 210,399 228,326 257,255 295,199 331,167 " +
            "381,136 434,123 486,123 547,141 576,158 599,179 602,189 583,228 582,259 596,292 624,316 658,324 695,316 734,283 746,256 735,204 711,154 678,110 631,70 576,39 515,18 447,6"),
        'O' to Letter(0.941f, "326,24 282,37 242,55 165,107 102,177 74,221 50,268 14,376 0,477 3,561 14,621 27,668 65,754 116,829 178,889 218,918 259,939 348,969 448,982 553,977 640,956 721,916 794,857 " +
            "852,787 900,699 919,648 932,595 941,511 935,414 909,314 869,222 818,147 762,94 700,55 638,32 552,17 412,12 / 480,116 540,126 596,148 642,178 678,218 703,266 721,328 " +
            "731,396 735,488 727,589 715,646 697,698 666,751 627,794 585,825 530,848 468,857 408,849 355,827 307,792 267,746 239,691 220,624 208,538 205,443 211,365 225,301 248,247 " +
            "279,202 319,164 364,138 410,123"),
        '!' to Letter(0.286f, "134,731 119,737 107,754 101,776 98,813 93,824 82,829 45,832 23,838 6,849 0,864 6,879 23,891 45,898 82,900 93,906 98,916 101,954 107,976 119,993 133,999 148,993 160,975 " +
            "167,954 169,916 175,906 185,900 223,898 245,891 262,879 268,865 262,850 245,838 223,832 185,829 175,824 169,813 167,776 160,754 149,737 / 193,2 155,5 120,24 97,53 86,91 " +
            "95,629 106,656 132,668 155,662 170,642 190,563 261,356 284,236 286,141 282,88 276,64 263,41 243,20 220,8"),
    )
    /** Between two letters (of their height). */
    const val GAP = .11f
    fun knows(text: String) = text.isNotEmpty() && text.all { it in all }
    fun width(text: String): Float { var w = -GAP; for (c in text) w += all.getValue(c).wide + GAP; return w }
}

/** The violet of the way's edge as it glows on the screen: its line, and its light round it. */
private val EdgeLine = Color(0xFFC81EFF)
private val EdgeLight = Color(0xFF9A10FF)

/**
 * [text] (of the letters above only) in the tale's letters, [high] tall. (A hole goes round the other way than its outline, so it stays open.)
 */
@Composable
fun TaleText(text: String, high: Dp, modifier: Modifier = Modifier) {
    val room = high * .24f   // (for the light round it)
    Canvas(modifier.size(high * TaleLetters.width(text) + room * 2, high + room * 2)) {
        val h = high.toPx(); val at = room.toPx()
        val path = Path().apply {
            var x = 0f
            for (c in text) {
                val l = TaleLetters.all.getValue(c)
                for (o in l.outlines) {
                    val n = o.size / 2
                    fun px(i: Int) = at + (x + o[(i % n) * 2]) * h
                    fun py(i: Int) = at + o[(i % n) * 2 + 1] * h
                    var ax = (px(n - 1) + px(0)) / 2; var ay = (py(n - 1) + py(0)) / 2; moveTo(ax, ay)
                    for (i in 0 until n) {   // (from the middle of one side to the middle of the next, round the corner between them)
                        val bx = (px(i) + px(i + 1)) / 2; val by = (py(i) + py(i + 1)) / 2
                        cubicTo(ax + (px(i) - ax) * 2 / 3, ay + (py(i) - ay) * 2 / 3, bx + (px(i) - bx) * 2 / 3, by + (py(i) - by) * 2 / 3, bx, by); ax = bx; ay = by
                    }
                    close()
                }
                x += l.wide + TaleLetters.GAP
            }
        }
        // the light: a few wide, faint strokes over each other (a blur is not to be had in the picture of every phone)
        for (k in GLOW.indices step 2) drawPath(path, EdgeLight.copy(alpha = GLOW[k + 1]), style = Stroke(GLOW[k] * h, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, EdgeLine, style = Stroke(.056f * h, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, Brush.verticalGradient(listOf(Color.White, Color(0xFFEAD6FF)), startY = at, endY = at + h))
    }
}
private val GLOW = floatArrayOf(.36f, .045f, .28f, .06f, .20f, .09f, .135f, .14f, .09f, .26f)
