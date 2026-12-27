/*
 * Woodland Weave Run - sim/Leaps.kt
 * When an orb is about to leave the ground, and when it is about to come down (7.7.3): a sound takes a sixth of a second and more through the mixer, so what is to be heard at the lip has to be known
 * before it. Reckoned along the way, from its heights and its kickers, as the orb goes now.
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.Line
import com.woodlandweave.run.world.Way
import kotlin.math.abs
import kotlin.math.max

object Leaps {
    const val NEVER = 99.0
    private const val STEP = .02
    /** A leap worth a sound: it leaves at so many m/s upwards and flies for so long (s), or flies for so much longer however it leaves. */
    const val UP = 3.5; const val SHORT = .24; const val LONG = .36; private const val CLEAR = .45; /** What it bounces for less than this (s) is no leap. */ private const val HOP = .30

    /**
     * The way ahead of sample [from], a few dozen metres of it: heights by the distance from there. (Counted from sample to sample: [Line.at] takes them for evenly spaced on a round course and may be
     * ten metres off, which is nothing to an eye and all the difference here.)
     */
    private class Ahead(val l: Line, val from: Int, val side: Double) {
        private var j = from; private var d = 0.0
        private fun step(a: Int, b: Int): Double { var q = l.s[b] - l.s[a]; if (l.closed) { if (q > l.length / 2) q -= l.length else if (q < -l.length / 2) q += l.length }; return q }
        /** The sample at or before [a] metres on, and how far on it is itself ([d]). */
        private fun go(a: Double): Int {
            while (true) { val e = l.wrap(j + 1); if (e == j) break; val q = step(j, e); if (d + q > a) break; d += q; j = e }
            while (d > a) { val e = l.wrap(j - 1); if (e == j) break; d += step(j, e); j = e }
            return j
        }
        fun air(a: Double): Boolean { val i = go(a); return l.way[i] == Way.AIR || l.way[l.wrap(i + 1)] == Way.AIR && a - d > .5 * step(i, l.wrap(i + 1)) }
        fun shut(a: Double): Boolean { val i = go(a); return l.way[i] == Way.PIPE || l.way[i] == Way.RIBBON || l.ring[i] }
        /** How high the way is there: between its samples, its kickers to the very lip. */
        fun high(a: Double): Double {
            val i = go(a); val e = l.wrap(i + 1); val far = step(i, e); val y = if (far < .1 || far > 5 || (l.way[e] == Way.AIR) != (l.way[i] == Way.AIR)) l.y[i] else l.y[i] + (l.y[e] - l.y[i]) * ((a - d) / far).coerceIn(0.0, 1.0)
            var s = l.s[from] + a; if (l.closed) { if (s >= l.length) s -= l.length else if (s < 0) s += l.length }
            return y + l.kick(s, side)
        }
    }
    /** How far past its sample the orb is; and how fast it goes along the way. */
    private fun past(b: PodBody, l: Line): Double { val i = b.race.orb.spot.i; return ((b.x - l.x[i]) * l.tx[i] + (b.z - l.z[i]) * l.tz[i]).coerceIn(-2.0, 2.0) }
    private fun pace(b: PodBody, l: Line): Double { val o = b.race.orb; val i = o.spot.i; return o.v.x * l.tx[i] + o.v.y * l.ty[i] + o.v.z * l.tz[i] }

    /** In how many seconds (at the most [within]) it leaves the ground for a leap, or [NEVER]. */
    fun off(b: PodBody, within: Double): Double {
        val o = b.race.orb; if (o.air > 0 || o.held) return NEVER
        val l = RaceTrack.world.route.lines[o.spot.line]; val i = o.spot.i; if (abs(o.spot.side) > l.half[i] || l.way[i] == Way.PIPE || l.way[i] == Way.RIBBON || l.ring[i]) return NEVER
        val v = pace(b, l); if (v < 8) return NEVER
        val w = Ahead(l, i, o.spot.side); val s = past(b, l); var q = 0.0; if (abs(o.y - w.high(s)) > 3) return NEVER   // (on the hill over a cave: this is not the way he is on)
        while (q < within) {
            // the climb over the last metre and a half, and from here on the ground falls away: does it fly?
            val a = s + v * q; if (w.shut(a)) return NEVER
            val here = w.high(a); val up = (here - w.high(a - 1.5)) / 1.5 * v; val on = a + v * STEP
            if (w.air(on) || w.high(on) < here + up * STEP - .03) { val t = flies(w, a, here, up, v); if (up > UP && t > SHORT || t > LONG) return q }
            q += STEP
        }
        return NEVER
    }
    /** How long it would fly from there; 0 when it hardly gets off the ground ([CLEAR]: where the way merely falls away under it as fast as it falls itself, it rolls on). */
    private fun flies(w: Ahead, from: Double, y: Double, up: Double, v: Double): Double {
        var t = .06; var most = 0.0
        while (t < .6) { val a = from + v * t; val over = if (w.air(a)) 9.0 else y + up * t - ORB_GRAVITY / 2 * t * t - w.high(a); if (over < .04) break; most = max(most, over); t += .03 }
        return if (most < CLEAR) 0.0 else t
    }

    /** In how many seconds (at the most [within]) it comes down on the way, or [NEVER]. */
    fun down(b: PodBody, within: Double): Double {
        val o = b.race.orb; if (o.air < .10 || o.held) return NEVER
        val l = RaceTrack.world.route.lines[o.spot.line]; val v = o.v.x * l.tx[o.spot.i] + o.v.z * l.tz[o.spot.i]; val w = Ahead(l, o.spot.i, o.spot.side); val s = past(b, l); var q = STEP
        while (q <= within) { val a = s + v * q; if (!w.air(a) && o.y + o.v.y * q - ORB_GRAVITY / 2 * q * q <= w.high(a) + .02) return if (o.air + q > HOP) q else NEVER; q += STEP }
        return NEVER
    }
}
