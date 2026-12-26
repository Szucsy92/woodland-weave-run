/*
 * Woodland Weave Run - audio/OrbVoices.kt
 * The Audio System of the race: every orb hums the Follow orb's hum (OrbDrone: a low drone of a few sines through a soft clip, with its slow beat and its slow swell), each in a timbre and at a pitch of
 * its own. It is a hum, not an engine (7.0.0): it does not wail as one passes by, and it does not rev up. But it follows, dully and late, how the orb goes (7.1.0, [Pull]): in low arcs, higher and
 * fuller while it gathers speed, sinking as it slows down, up and over with every leap and hill; and since 7.4.0 what is heard above all is the deep hum itself, as loud as the Follow orb's when that one is near, with
 * no more than a slow breathing on it (7.3.0 chopped it with a quick throb) and a soft roll under it that swells when the orb pulls, leans into a bend or comes down hard. The player's own hum steps back as he speeds up (the rush is in the picture, the ear is free for the others); the others are heard where they are: from their side, louder as they come near, duller behind. Pure Kotlin, tested on the JVM (OrbVoicesTest).
 */
package com.woodlandweave.run.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** What one orb should sound like now: whose make ([kind]), how loud on each side, how dull (the low-pass, Hz), and how much higher or lower than its own pitch; how much it rumbles ([rumble], 0..1) and how often a second it throbs. */
class VoiceCue(val kind: Int, val left: Double, val right: Double, val cut: Double, val pitch: Double = 1.0, val rumble: Double = 0.0, val throb: Double = 0.0)

/**
 * How an orb goes, as its hum follows it (7.1.0): its share of the top speed ([k]) and how hard it gathers speed or loses it ([pull], -1..1), both late and round, so what is heard is an arc and never a
 * step: no gears, no revs.
 */
class Pull {
    var k = 0.0; private set
    var pull = 0.0; private set
    /** How steeply it climbs or falls (-1..1), how hard it is worked (0..1: pulling, leaning, landing), and a slow wander of its own, so that it never stands quite still. */
    var climb = 0.0; private set
    var load = 0.0; private set
    /** How tight a bend it leans into (0..1). */
    var bend = 0.0; private set
    private var last = -1.0; private var jolt = 0.0; private var lx = 0.0; private var ly = 0.0; private var lz = 0.0; private var time = 0.0
    /** [speed] (m/s) after [dt] s; [top]: its top speed; ([vx], [vy], [vz]): which way it goes. */
    fun step(speed: Double, top: Double, dt: Double, vx: Double = 0.0, vy: Double = 0.0, vz: Double = 0.0) {
        if (dt <= 0) return
        val a = if (last < 0 || abs(speed - last) > 25) 0.0 else (speed - last) / dt; if (last < 0) k = speed / top; last = speed
        k += (speed / top - k) * (1 - exp(-dt / LATE)); pull += ((a / HARD).coerceIn(-1.0, 1.0) - pull) * (1 - exp(-dt / ROUND))
        // a leap and a hill are an arc of their own; a hard landing and a tight bend are work
        val cut = speed < 1 || hypot(vx - lx, vz - lz) > 25; val side = if (cut) 0.0 else abs(vx * lz - vz * lx) / max(1.0, hypot(vx, vz)) / dt
        if (!cut && vy - ly > 5) jolt = min(1.0, max(jolt, (vy - ly) / 16)); jolt *= exp(-dt / .45)
        climb += ((vy / 9).coerceIn(-1.0, 1.0) - climb) * (1 - exp(-dt / .30))
        bend += (min(1.0, side / 40) - bend) * (1 - exp(-dt / .35))
        load += ((.55 * abs(pull) + .75 * min(1.0, side / 45) + jolt).coerceIn(0.0, 1.0) - load) * (1 - exp(-dt / (if (jolt > load) .05 else .30)))
        lx = vx; ly = vy; lz = vz; time += dt
    }
    // (two slow swells that never come together the same way: at an even pace the hum still rises and sinks, in phrases of three to six seconds)
    private val wander get() = (.75 * sin(2 * PI * .17 * time) + .55 * sin(2 * PI * .29 * time + 1.0)) * k.coerceIn(.35, 1.0)
    /** Its pitch against its own: down at rest, up at speed, and the arcs of the pull and of the climb over it. */
    val pitch get() = 2.0.pow((-3.0 + 4.2 * k.coerceIn(0.0, 1.35) + 2.4 * pull + 2.8 * climb - 1.6 * bend + wander) / 12)
    /** How much it rolls, and how often a second it breathes: slowly, whatever the speed. */
    val rumble get() = (.42 + .20 * k.coerceIn(0.0, 1.0) + .50 * load).coerceIn(0.0, 1.0)
    val throb get() = .8 + .5 * k.coerceIn(0.0, 1.35) + .3 * pull
    /** Fuller while it pulls, softer as it slows; and a little more open, or duller. */
    val body get() = 1 + (if (pull > 0) .55 else .30) * pull + .20 * jolt + .22 * bend + .10 * sin(2 * PI * .23 * time)
    val open get() = 1 + .45 * pull + .20 * climb
    fun reset() { last = -1.0; k = 0.0; pull = 0.0; climb = 0.0; load = 0.0; jolt = 0.0; bend = 0.0; lx = 0.0; ly = 0.0; lz = 0.0 }
    companion object { /** (s) */ const val LATE = .55; const val ROUND = .38; /** This much (m/s2) is all of it. */ const val HARD = 13.0 }
}

/** How the ear hears an orb: pure arithmetic from where it is. */
object OrbEar {
    /** The farthest an orb is heard (m). */
    const val REACH = 95.0
    /** The own hum: full at rest and in the first pull away, a quarter less at speed (down to a third until 7.3.0); a boost lets it through for a moment. */
    fun ownLevel(k: Double, boost: Boolean): Double { val c = k.coerceIn(0.0, 1.0); val s = c * c * (3 - 2 * c); return (0.62 - 0.15 * s) * (if (boost) 1.35 else 1.0) }
    fun own(kind: Int, k: Double, boost: Boolean, p: Pull? = null): VoiceCue { val l = ownLevel(k, boost) * (p?.body ?: 1.0); return VoiceCue(kind, l, l, OWN_CUT * (p?.open ?: 1.0), p?.pitch ?: 1.0, p?.rumble ?: 0.0, p?.throb ?: 0.0) }
    /** The own hum is a dull one (Hz). */
    const val OWN_CUT = 1500.0

    /**
     * Another orb: [right], [ahead], [up] where it is from the listener's nose (m), [k] its share of the top speed.
     */
    fun other(kind: Int, right: Double, ahead: Double, up: Double, k: Double, boost: Boolean, p: Pull? = null): VoiceCue? {
        val d = sqrt(right * right + ahead * ahead + up * up)
        if (d >= REACH) return null
        val far = (1 - d / REACH).let { it * it }
        val near = 1 / (1 + (d / 9.0) * (d / 9.0))
        val level = (0.16 * far + 0.95 * near) * (0.75 + 0.25 * min(k, 1.0)) * (if (boost) 1.25 else 1.0) * (p?.body ?: 1.0)
        // the side it is on; beside the ear it is all on that side, right on top of the listener in the middle
        val pan = (right / max(d, 0.5)).coerceIn(-1.0, 1.0) * min(1.0, d / 2.5)
        val a = (pan * 0.92 + 1) * PI / 4
        val behind = max(0.0, -ahead / max(d, 0.5))
        val cut = (3400.0 * (1 - 0.55 * behind) / (1 + d / 60.0)).coerceIn(300.0, 3400.0)
        return VoiceCue(kind, level * sqrt(2.0) * cos(a), level * sqrt(2.0) * sin(a), cut * (p?.open ?: 1.0), p?.pitch ?: 1.0, p?.rumble ?: 0.0, p?.throb ?: 0.0)
    }
}

class OrbVoices(private val rate: Int) {
    companion object {
        /** How many makes there are: one for each orb colour (ui.OrbChoice). */
        const val KINDS = 6
        const val VOICES = 8
        private const val SECONDS = 2
        private const val GAIN = 14000.0   // (5200 until 7.4.0: a sixth of the Follow orb near by, the deep of it was not to be heard)
        /** The roll under the hum: up to about where (Hz: high enough for a phone's little speaker to let it through), and how strong. */
        private const val ROLL_HZ = 150.0; private const val ROLL = 5f
        /** cos(2 pi [p]) for p in 0..1, near enough for a swell. */
        private fun cosine(p: Float): Float { val u = abs(2 * p - 1); return u * u * (3 - 2 * u) * 2 - 1 }
        /** Its slow beat (Hz) and how much it swells, once a loop: the Follow orb's, the same for every make. */
        private const val BEAT = 2.0; private const val SWELL = .15; private const val DRIVE = 3.0
        /** The Follow orb's partials (Hz); the second is the first one's beat. */
        private val HUM = doubleArrayOf(34.0, 34.0 + BEAT, 52.0, 70.0, 104.0, 140.0, 208.0, 280.0)
        /** One make: how much higher than the Follow orb it hums, how strong each of the partials is (its timbre), and what brings it to the others' loudness. */
        private class Make(val up: Double, val gain: Double, vararg val amp: Double)
        private val MAKES = arrayOf(
            Make(1.0, 1.0, .80, .76, .50, .70, .80, .60, .50, .30),      // the Follow orb's own
            Make(.88, 1.1, .74, .70, .60, .84, .74, .45, .32, .20),      // deep and round
            Make(1.14, .95, .66, .63, .36, .62, .85, .60, .46, .20),     // bright
            Make(1.06, 1.0, .76, .72, .12, .92, .14, .62, .08, .28),     // hollow: every other one is hardly there
            Make(.94, 1.05, .66, .62, .78, .35, .90, .25, .56, .14),      // warm, nasal
            Make(1.24, 1.0, .62, .59, .26, .88, .42, .35, .14, .06))     // the pale one: clear
        private val tables = arrayOfNulls<FloatArray>(KINDS)
        private var tablesRate = 0
        /** One make's loop, [SECONDS] long, with no seam. */
        @Synchronized fun table(kind: Int, rate: Int): FloatArray {
            if (tablesRate != rate) { tables.fill(null); tablesRate = rate }
            return tables[kind] ?: make(kind, rate).also { tables[kind] = it }
        }
        private fun make(kind: Int, rate: Int): FloatArray {
            val q = MAKES[kind]; val n = rate * SECONDS; val out = FloatArray(n + 1); val m = HUM.size; val sum = q.amp.sum()
            // (whole numbers of half hertz, so the loop closes; the beat stays as slow however high it hums)
            val hz = DoubleArray(m) { round(HUM[it] * q.up * SECONDS) / SECONDS }; hz[1] = hz[0] + BEAT
            val c = DoubleArray(m + 1) { 1.0 }; val s = DoubleArray(m + 1); val f = { j: Int -> 2 * PI * (if (j < m) hz[j] else 1.0 / SECONDS) / rate }; val dc = DoubleArray(m + 1) { cos(f(it)) }; val ds = DoubleArray(m + 1) { sin(f(it)) }
            for (i in 0 until n) {
                var v = 0.0; for (j in 0 until m) v += q.amp[j] * s[j]
                out[i] = (tanh(DRIVE * v / sum * (1 - SWELL + SWELL * s[m])) / tanh(DRIVE) * q.gain).toFloat()
                for (j in 0..m) { val e = c[j] * dc[j] - s[j] * ds[j]; s[j] = s[j] * dc[j] + c[j] * ds[j]; c[j] = e }
            }
            out[n] = out[0]
            return out
        }
    }
    private class Voice(var at: Double) { var hum = 1.0; var rum = 0.0; var beat = 0.0; var ph = 0.0; var n1 = 0f; var n2 = 0f; var seed = 7919; var kind = 0; var l = 0.0; var r = 0.0; var cut = 2000.0; var lp = 0f; var cue: VoiceCue? = null }
    private val voices = Array(VOICES) { Voice((rate * SECONDS / VOICES * it).toDouble()) }   // (each at another place of its swell and beat)
    private val fade = 1 - exp(-1.0 / (0.12 * rate))

    /** The orbs heard now, each always in its own slot (null: not heard). The voices glide there. */
    fun set(cues: Array<VoiceCue?>) { for (i in voices.indices) voices[i].cue = cues.getOrNull(i) }
    val silent get() = voices.all { it.cue == null && it.l < 1e-4 && it.r < 1e-4 }

    /** Adds [n] stereo samples to [l] / [r] (16-bit scale). */
    fun render(n: Int, l: FloatArray, r: FloatArray) {
        for (v in voices) {
            val c = v.cue
            if (c == null && v.l < 1e-4 && v.r < 1e-4) { v.l = 0.0; v.r = 0.0; continue }
            if (c != null && c.kind != v.kind && v.l + v.r < 1e-3) v.kind = c.kind.mod(KINDS)   // (a new make only while it is silent)
            if (c != null && v.l + v.r < 1e-4) { v.cut = c.cut; v.hum = c.pitch }
            val t = table(v.kind, rate); val size = t.size - 1
            val toL = if (c == null || c.kind.mod(KINDS) != v.kind) 0.0 else c.left; val toR = if (c == null || c.kind.mod(KINDS) != v.kind) 0.0 else c.right
            val toC = c?.cut ?: v.cut
            v.cut += (toC - v.cut) * min(1.0, n * 6.0 / rate); val a = (1 - exp(-2 * PI * v.cut / rate)).toFloat()
            // (the pitch glides along the whole chunk: no steps in it)
            val to = v.hum + ((c?.pitch ?: v.hum) - v.hum) * min(1.0, n * 9.0 / rate); val dh = (to - v.hum) / n
            // the hum breathes, slowly and only a little, and a soft roll of noise goes with it. Every make at a rate of its own, so two orbs never march in step
            val on = c?.rumble ?: v.rum; val dr = (on - v.rum) * min(1.0, n * 8.0 / rate) / n; val every = (c?.throb ?: 0.0) * (0.9 + 0.05 * v.kind); if (c != null) v.beat += (every - v.beat) * min(1.0, n * 6.0 / rate)
            val low = (1 - exp(-2 * PI * ROLL_HZ * v.hum / rate)).toFloat()
            for (i in 0 until n) {
                v.l += (toL - v.l) * fade; v.r += (toR - v.r) * fade
                v.hum += dh; v.at += v.hum; if (v.at >= size) v.at -= size
                val j = v.at.toInt(); val f = (v.at - j).toFloat()
                var x = t[j] + (t[j + 1] - t[j]) * f
                v.rum += dr
                if (v.rum > 1e-4) {
                    v.ph += v.beat / rate; if (v.ph >= 1) v.ph -= 1.0
                    val e = .5f - .5f * cosine(v.ph.toFloat()); val k = v.rum.toFloat()
                    v.seed = v.seed * 1664525 + 1013904223; v.n1 += low * (v.seed * 4.656613e-10f - v.n1); v.n2 += low * (v.n1 - v.n2)
                    x = x * (1 + k * .18f * (e - .5f)) + v.n2 * ROLL * k * (.7f + .6f * e)
                }
                v.lp += a * (x - v.lp)
                l[i] += (v.lp * v.l * GAIN).toFloat(); r[i] += (v.lp * v.r * GAIN).toFloat()
            }
        }
    }
    /** How loud a voice is now (for the tests). */
    fun level(i: Int) = abs(voices[i].l) + abs(voices[i].r)
}
