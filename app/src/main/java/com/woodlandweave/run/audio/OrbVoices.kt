/*
 * Woodland Weave Run - audio/OrbVoices.kt
 * The orbs' voices in the race. Each is two things (7.7.0). Below, the Follow orb's own hum (OrbDrone: a low drone of a few sines through a soft clip, with its slow beat), louder than ever and all but
 * still: it is the weight of the orb. Over it a blade: a clear, humming tone rich in overtones, in the timbre of the make, that sings upwards as the orb gathers speed, opens while it pulls and closes
 * as it slows. And whenever the orb is thrown into another direction the blade is swung ([Pull.swing]): it swells and sinks a little, a dark rush of air goes through it, it goes over to the side it is
 * thrown to, and is gone in half a second. With every leap it growls, off the ground and down again ([Pull.growl]). No gears, no revs, no throb: nothing in it goes round. Mixed into the music's stream by ForestAudio's loop thread; pure arithmetic, no Android.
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

/** What one orb should sound like now: whose make ([kind]), how loud on each side, how dull (the low-pass, Hz), and how much higher or lower than its own pitch; how much it rumbles ([rumble], 0..1) and how often a second it breathes;
 * how much of its blade is out ([edge], 0..1), how hard it is swung ([swing], 0..1), and to which side ([sweep], -1 left .. 1 right); how much it growls ([growl], 0..1). */
class VoiceCue(val kind: Int, val left: Double, val right: Double, val cut: Double, val pitch: Double = 1.0, val rumble: Double = 0.0, val throb: Double = 0.0, val edge: Double = 0.0, val swing: Double = 0.0, val sweep: Double = 0.0, val growl: Double = 0.0)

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
    /**
     * How hard it is being swung (0..1) and to which side (-1 left .. 1 right): not how tight the bend is but how suddenly another one begins, so holding a bend is silent and a flick of the hand is
     * not. [sting]: the first moment of it, in which the tone is caught; then it sinks under its own until the swing runs out.
     */
    var swing = 0.0; private set
    var sweep = 0.0; private set
    /** How it growls (0..1): with every leap, as it leaves the ground ([OFF] s) and once more, half as long, as it comes down ([DOWN] s): a quick swell and a
     * round end, then nothing. Not over a mere bump. */
    var growl = 0.0; private set
    private var roar = 0.0; private var since = 9.0; private var long = OFF; private var flown = 0.0; private var left = 0.0; private var fell = 0.0; private var told = true
    private var early = 0.0; private var down = false
    /**
     * [air]: for how long it has been off the ground (s), [vy]: how fast it climbs; [lip], [land]: it is about to leave the ground, to come down (sim/Leaps.kt: so the growl is heard as it happens and
     * not after it, 7.7.3). What was not foreseen growls when it is there.
     */
    private fun leap(air: Double, vy: Double, dt: Double, lip: Boolean, land: Boolean) {
        fun off(v: Double) { told = true; roar = .72 + .28 * (v / 14).coerceIn(0.0, 1.0); long = OFF; since = 0.0 }
        fun down(v: Double) { down = true; roar = .75 + .25 * (-v / 20).coerceIn(0.0, 1.0); long = DOWN; since = 0.0 }
        early = max(0.0, early - dt)
        if (air > 0) {
            if (flown <= 0) { left = vy; told = early > 0; down = false }
            if (!told && (air >= .08 && left > 3.5 || air > .32)) off(left)
            flown = air; fell = min(0.0, vy); if (land && !down) down(vy - 3)
        } else { if (flown > .30 && !down) down(fell); flown = 0.0; if (lip && early <= 0) { early = .5; off(max(vy, 6.0)) } }
        since += dt; val q = since / long; val up = .22; growl = if (q >= 1) 0.0 else roar * (if (q < up) sin(PI / 2 * q / up) else .5 + .5 * cos(PI * (q - up) / (1 - up)))
    }
    private var sting = 0.0;  private var lean = 0.0; private var held = 0.0; private var late = 0.0
    private var last = -1.0; private var jolt = 0.0; private var lx = 0.0; private var ly = 0.0; private var lz = 0.0; private var time = 0.0
    /** [speed] (m/s) after [dt] s; [top]: its top speed; ([vx], [vy], [vz]): which way it goes; [air]: for how long it has been off the ground (s); [lip], [land]: whether it is just about to leave it, to come down. */
    fun step(speed: Double, top: Double, dt: Double, vx: Double = 0.0, vy: Double = 0.0, vz: Double = 0.0, air: Double = 0.0, lip: Boolean = false, land: Boolean = false) {
        if (dt <= 0) return
        leap(air, vy, dt, lip, land)
        val a = if (last < 0 || abs(speed - last) > 25) 0.0 else (speed - last) / dt; if (last < 0) k = speed / top; last = speed
        k += (speed / top - k) * (1 - exp(-dt / LATE)); pull += ((a / HARD).coerceIn(-1.0, 1.0) - pull) * (1 - exp(-dt / ROUND))
        // a leap and a hill are an arc of their own; a hard landing and a tight bend are work
        val cut = speed < 1 || hypot(vx - lx, vz - lz) > 25; val turn = if (cut) 0.0 else (vz * lx - vx * lz) / max(1.0, hypot(vx, vz)) / dt; val side = abs(turn)
        if (!cut && vy - ly > 5) jolt = min(1.0, max(jolt, (vy - ly) / 16)); jolt *= exp(-dt / .45)
        climb += ((vy / 9).coerceIn(-1.0, 1.0) - climb) * (1 - exp(-dt / .30))
        bend += (min(1.0, side / 40) - bend) * (1 - exp(-dt / .35))
        load += ((.55 * abs(pull) + .75 * min(1.0, side / 45) + jolt).coerceIn(0.0, 1.0) - load) * (1 - exp(-dt / (if (jolt > load) .05 else .30)))
        lean += (turn.coerceIn(-90.0, 90.0) - lean) * (1 - exp(-dt / .045)); held += (lean - held) * (1 - exp(-dt / .32))
        val thrown = lean - held; val hit = ((abs(thrown) - 5) / FLICK).coerceIn(0.0, 1.0)
        swing += (hit - swing) * (1 - exp(-dt / (if (hit > swing) .065 else .24))); late += (swing - late) * (1 - exp(-dt / .15)); sting = swing - late
        sweep += ((thrown / FLICK).coerceIn(-1.0, 1.0) - sweep) * (1 - exp(-dt / .07))
        lx = vx; ly = vy; lz = vz; time += dt
    }
    // (two slow swells that never come together the same way: at an even pace the hum still rises and sinks, in phrases of three to six seconds)
    private val wander get() = (.75 * sin(2 * PI * .17 * time) + .55 * sin(2 * PI * .29 * time + 1.0)) * k.coerceIn(.35, 1.0)
    /** The blade's pitch against its own: low at rest, an octave higher at full speed, over it the arcs of the pull and of the climb; and a swing, which hardly bends it up and then lets it sink. */
    val pitch get() = 2.0.pow((-5.0 + 11.0 * k.coerceIn(0.0, 1.35).pow(.85) + 5.0 * tanh(2 * pull) + 2.4 * climb - 1.2 * bend + .8 * wander + 3.5 * sting - 2.5 * swing) / 12)
    /** How far the blade is out: a little at rest, more with the speed, most of all while it pulls. */
    val edge get() = (.26 + .34 * k.coerceIn(0.0, 1.0) + .42 * max(0.0, pull) + .22 * min(0.0, pull) + .20 * swing).coerceIn(.05, 1.0)
    /** How much it rolls, and how often a second it breathes: slowly, whatever the speed. */
    val rumble get() = (.42 + .20 * k.coerceIn(0.0, 1.0) + .50 * load).coerceIn(0.0, 1.0)
    val throb get() = .8 + .5 * k.coerceIn(0.0, 1.35) + .3 * pull
    /** Fuller while it pulls, softer as it slows; and a little more open, or duller. */
    val body get() = 1 + (if (pull > 0) .45 else .35) * pull + .20 * jolt + .22 * bend + .06 * sin(2 * PI * .23 * time)
    val open get() = 1 + .55 * pull + .20 * climb + .35 * swing
    fun reset() { last = -1.0; k = 0.0; pull = 0.0; climb = 0.0; load = 0.0; jolt = 0.0; bend = 0.0; swing = 0.0; sweep = 0.0; sting = 0.0; growl = 0.0; roar = 0.0; since = 9.0; early = 0.0; down = false; flown = 0.0; told = true; lean = 0.0; held = 0.0; late = 0.0; lx = 0.0; ly = 0.0; lz = 0.0 }
    companion object { /** (s) */ const val LATE = .40; const val ROUND = .24; /** This much (m/s2) is all of it. */ const val HARD = 13.0; /** So sudden a push to the side (m/s2) is a full swing. */ const val FLICK = 34.0; /** How long (s) it growls off the ground, and coming down. */ const val OFF = .46; const val DOWN = .24 }
}

/** How the ear hears an orb: pure arithmetic from where it is. */
object OrbEar {
    /** The farthest an orb is heard (m). */
    const val REACH = 95.0
    /** The own hum: full at rest and in the first pull away, a quarter less at speed (down to a third until 7.3.0); a boost lets it through for a moment. */
    fun ownLevel(k: Double, boost: Boolean): Double { val c = k.coerceIn(0.0, 1.0); val s = c * c * (3 - 2 * c); return (0.62 - 0.15 * s) * (if (boost) 1.35 else 1.0) }
    fun own(kind: Int, k: Double, boost: Boolean, p: Pull? = null): VoiceCue { val l = ownLevel(k, boost) * (p?.body ?: 1.0); return VoiceCue(kind, l, l, OWN_CUT * (p?.open ?: 1.0), p?.pitch ?: 1.0, p?.rumble ?: 0.0, p?.throb ?: 0.0, p?.edge ?: .4, p?.swing ?: 0.0, p?.sweep ?: 0.0, p?.growl ?: 0.0) }
    /** The own voice is a dull one (Hz) until it is swung. */
    const val OWN_CUT = 900.0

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
        val cut = (1600.0 * (1 - 0.55 * behind) / (1 + d / 60.0)).coerceIn(220.0, 1600.0)
        return VoiceCue(kind, level * sqrt(2.0) * cos(a), level * sqrt(2.0) * sin(a), cut * (p?.open ?: 1.0), p?.pitch ?: 1.0, p?.rumble ?: 0.0, p?.throb ?: 0.0, p?.edge ?: .4, p?.swing ?: 0.0, p?.sweep ?: 0.0, p?.growl ?: 0.0)
    }
}

class OrbVoices(private val rate: Int) {
    companion object {
        /** How many makes there are: one for each orb colour (ui.OrbChoice). */
        const val KINDS = 6
        const val VOICES = 8
        private const val SECONDS = 2
        private const val GAIN = 14000.0
        /** How strong the deep hum and the blade are, and how little of the blade's pitch the deep goes along with: it is the weight, it stays down. */
        private const val DEEP = 1.5f; private const val BLADE = 1.9f; private const val FOLLOWS = .22
        /** Of the hum only what lies under this (Hz): over it the blade sings, and there is to be nothing that stands still beside it. */
        private const val UNDER = 165.0
        /** How much a swing swells the blade and the whole. */
        private const val SWELLS = .30f; /** and how much rushing air is in it */ private const val AIR = 2.9f
        /** The growl: how many times a second it catches (Hz; it sinks as it dies away), how loud it is, and where its throat lies (Hz). */
        private const val RASP = 34.0; private const val GROWL = 4.1f; private const val THROAT = 205.0; /** What lies under this (Hz) is left to the hum. */ private const val TRIM = 95.0; private const val HOLLOW = 400
        /** The roll under the hum: up to about where (Hz: high enough for a phone's little speaker to let it through), and how strong. */
        private const val ROLL_HZ = 150.0; private const val ROLL = 5f
        /** cos(2 pi [p]) for p in 0..1, near enough for a swell. */
        private fun cosine(p: Float): Float { val u = abs(2 * p - 1); return u * u * (3 - 2 * u) * 2 - 1 }
        /** Its slow beat (Hz) and how much it swells, once a loop: the Follow orb's, the same for every make. */
        private const val BEAT = 2.0; private const val SWELL = .15; private const val DRIVE = 3.0
        /** The Follow orb's partials (Hz); the second is the first one's beat. */
        private val HUM = doubleArrayOf(34.0, 34.0 + BEAT, 52.0, 70.0, 104.0, 140.0, 208.0, 280.0)
        /** One make: how much higher than the Follow orb it hums, how strong each of the partials is (its timbre), and what brings it to the others' loudness;
         *  of its blade: where its vowel lies (Hz), how much of the even overtones it has, how quickly they fall off. */
        private class Make(val up: Double, val gain: Double, val vowel: Double, val odd: Double, val fall: Double, vararg val amp: Double)
        private val MAKES = arrayOf(
            Make(1.0, 1.0, 205.0, 1.0, 1.25, .80, .76, .50, .70, .80, .60, .50, .30),      // the Follow orb's own
            Make(.88, 1.1, 160.0, .8, 1.35, .74, .70, .60, .84, .74, .45, .32, .20),      // deep and round
            Make(1.14, .95, 250.0, 1.0, 1.05, .66, .63, .36, .62, .85, .60, .46, .20),     // bright
            Make(1.06, 1.0, 225.0, .10, 1.10, .76, .72, .12, .92, .14, .62, .08, .28),     // hollow: every other one is hardly there
            Make(.94, 1.05, 285.0, .55, 1.15, .66, .62, .78, .35, .90, .25, .56, .14),      // warm, nasal
            Make(1.24, 1.0, 265.0, .35, 1.35, .62, .59, .26, .88, .42, .35, .14, .06))     // the pale one: clear
        private val tables = arrayOfNulls<FloatArray>(KINDS)
        private val blades = arrayOfNulls<FloatArray>(KINDS)
        private var tablesRate = 0
        /** One make's loop, [SECONDS] long, with no seam. */
        @Synchronized fun table(kind: Int, rate: Int): FloatArray {
            if (tablesRate != rate) { tables.fill(null); blades.fill(null); tablesRate = rate }
            return tables[kind] ?: make(kind, rate).also { tables[kind] = it }
        }
        /** One make's blade, as long and as seamless: two tones a fifth apart, each with a row of overtones, as even as a table can be; what lives in it comes from how it is played. */
        @Synchronized fun blade(kind: Int, rate: Int): FloatArray {
            if (tablesRate != rate) { tables.fill(null); blades.fill(null); tablesRate = rate }
            return blades[kind] ?: whet(kind, rate).also { blades[kind] = it }
        }
        private fun whet(kind: Int, rate: Int): FloatArray {
            val q = MAKES[kind]; val n = rate * SECONDS; val out = FloatArray(n + 1); val a = round(48.0 * q.up); val b = round(72.0 * q.up)
            for ((f, loud) in listOf(a to 1.0, b to .62)) for (h in 1..16) {
                val hz = f * h; if (hz > rate * .22) break; val amp = loud * (if (h % 2 == 0) q.odd else 1.0) / h.toDouble().pow(q.fall); val w = 2 * PI * hz / rate; val dc = cos(w); val ds = sin(w); val p = h * h * .7; var c = cos(p); var s = sin(p)
                for (i in 0 until n) { out[i] += (amp * s).toFloat(); val e = c * dc - s * ds; s = s * dc + c * ds; c = e }
            }
            var e = 0.0; for (i in 0 until n) e += out[i] * out[i]; val k = (.42 / sqrt(e / n)).toFloat(); for (i in 0 until n) out[i] = out[i] * k; out[n] = out[0]
            return out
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
    private class Voice(var at: Double) { var hum = 1.0; var rum = 0.0; var beat = 0.0; var ph = 0.0; var n1 = 0f; var n2 = 0f; var seed = 7919; var kind = 0; var l = 0.0; var r = 0.0; var cut = 2000.0; var lp = 0f; var cue: VoiceCue? = null
        var b1 = at; var b2 = at * .61; var deep = 1.0; var edge = 0.0; var sw = 0.0; var side = 0.0; var hz = 400.0; var low = 0f; var band = 0f; var air = 0f; var gr = 0.0; var gp = 0.0; var g1 = 0f; var g2 = 0f; var gn = 0f; var gt = 0f; var catchAt = 1f; var u1 = 0f; var u2 = 0f; val line = FloatArray(512); var w = 0; var d = 40.0 }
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
            if (c != null && v.l + v.r < 1e-4) { v.cut = c.cut; v.hum = c.pitch; v.deep = c.pitch.pow(FOLLOWS); v.edge = c.edge }
            val t = table(v.kind, rate); val b = blade(v.kind, rate); val size = t.size - 1; val mine = c == null || c.kind.mod(KINDS) != v.kind
            val toL = if (mine) 0.0 else c!!.left; val toR = if (mine) 0.0 else c!!.right
            val toC = c?.cut ?: v.cut
            v.cut += (toC - v.cut) * min(1.0, n * 12.0 / rate); val a = (1 - exp(-2 * PI * min(v.cut, rate * .3) / rate)).toFloat()
            // (everything glides along the whole chunk: no steps in it)
            val per = 1.0 / n; fun glide(from: Double, to: Double, quick: Double) = (to - from) * min(1.0, n * quick / rate) * per
            val dh = glide(v.hum, c?.pitch ?: v.hum, 22.0); val dDeep = glide(v.deep, (c?.pitch ?: v.hum).pow(FOLLOWS), 9.0); val dEdge = glide(v.edge, c?.edge ?: v.edge, 12.0)
            val dSwing = glide(v.sw, c?.swing ?: 0.0, 26.0); val dSide = glide(v.side, c?.sweep ?: 0.0, 16.0); val dGrowl = glide(v.gr, c?.growl ?: 0.0, 40.0)
            // the vowel that runs through the blade as it is swung, and the hollow of a second voice a hair behind the first, which closes and opens again
            val q = MAKES[v.kind]; val dHz = glide(v.hz, min(rate * .12, q.vowel * (.72 + .34 * (c?.swing ?: 0.0)) * (.75 + .5 * (c?.edge ?: 0.0))), 20.0); val dD = glide(v.d, HOLLOW * rate / 44100.0 * (.62 - .52 * (c?.swing ?: 0.0)), 14.0)
            // the deep breathes, slowly and only a little, and a soft roll of noise goes with it. Every make at a rate of its own, so two orbs never march in step
            val on = c?.rumble ?: v.rum; val dr = glide(v.rum, on, 8.0); val every = (c?.throb ?: 0.0) * (0.9 + 0.05 * v.kind); if (c != null) v.beat += (every - v.beat) * min(1.0, n * 6.0 / rate)
            val low = (1 - exp(-2 * PI * ROLL_HZ / rate)).toFloat(); val mask = v.line.size - 1; val th = (2 * PI * THROAT * sqrt(q.up) / rate).toFloat(); val trim = (1 - exp(-2 * PI * TRIM / rate)).toFloat(); val soft = (1 - exp(-2 * PI * 200.0 / rate)).toFloat(); val under = (1 - exp(-2 * PI * UNDER / rate)).toFloat()
            for (i in 0 until n) {
                v.l += (toL - v.l) * fade; v.r += (toR - v.r) * fade
                v.hum += dh; v.deep += dDeep; v.edge += dEdge; v.sw += dSwing; v.side += dSide; v.hz += dHz; v.d += dD; v.rum += dr; v.gr += dGrowl
                v.at += v.deep; if (v.at >= size) v.at -= size
                var j = v.at.toInt(); var f = (v.at - j).toFloat()
                var x = t[j] + (t[j + 1] - t[j]) * f
                if (v.rum > 1e-4) {
                    v.ph += v.beat / rate; if (v.ph >= 1) v.ph -= 1.0
                    val e = .5f - .5f * cosine(v.ph.toFloat()); val k = v.rum.toFloat()
                    v.seed = v.seed * 1664525 + 1013904223; v.n1 += low * (v.seed * 4.656613e-10f - v.n1); v.n2 += low * (v.n1 - v.n2)
                    x = x * (1 + k * .14f * (e - .5f)) + v.n2 * ROLL * k * (.7f + .6f * e)
                }
                v.u1 += under * (x - v.u1); v.u2 += under * (v.u1 - v.u2); var y = v.u2 * DEEP
                if (v.edge > 1e-4) {
                    v.b1 += v.hum; if (v.b1 >= size) v.b1 -= size; v.b2 += v.hum * 1.0045; if (v.b2 >= size) v.b2 -= size
                    val s = v.sw.toFloat(); j = v.b1.toInt(); f = (v.b1 - j).toFloat(); var z = b[j] + (b[j + 1] - b[j]) * f; j = v.b2.toInt(); f = (v.b2 - j).toFloat(); z += .7f * (b[j] + (b[j + 1] - b[j]) * f)
                    if (s > 1e-3f) { v.seed = v.seed * 1664525 + 1013904223; v.air += soft * (v.seed * 4.656613e-10f - v.air); z += v.air * AIR * s }
                    v.line[v.w and mask] = z; val back = v.w - v.d.toInt(); val g = (v.d - v.d.toInt()).toFloat(); val old = v.line[back and mask]; z += .55f * (old + (v.line[(back - 1) and mask] - old) * g); v.w++
                    val h = (2 * PI * v.hz / rate).toFloat(); v.low += h * v.band; v.band += h * (z - v.low - (.95f - .35f * s) * v.band)
                    y += BLADE * v.edge.toFloat() * (1 + SWELLS * s) * (.50f * v.low + (.55f + .45f * s) * v.band)
                }
                if (v.gr > 1e-3) {
                    // a throat: the hum's own tone and rough air, let through in catches that are never quite alike, each one falling off
                    val s = v.gr.toFloat(); v.gp += RASP * q.up * (.75 + .45 * v.gr) * v.catchAt / rate
                    v.seed = v.seed * 1664525 + 1013904223; val w = v.seed * 4.656613e-10f; if (v.gp >= 1) { v.gp -= 1.0; v.catchAt = 1 + .22f * w }
                    v.gn += soft * (w - v.gn); val p = v.gp.toFloat(); val open = if (p < .12f) p / .12f else (1 - p) / .88f; val gate = .36f + .76f * open * (.55f + .45f * open)
                    val e = (1.1f * v.u2 + .9f * x + 5.0f * v.gn) * gate
                    v.g1 += th * v.g2; v.g2 += th * (e - v.g1 - .80f * v.g2); val u = .30f * v.g1 + .85f * v.g2; v.gt += trim * (u - v.gt); y += GROWL * s * (u - v.gt)
                }
                v.lp += a * (y - v.lp)
                val o = OrbDrone.fastTanh(v.lp * .62f) * 1.45f; val p = (v.side * .30).toFloat()
                l[i] += (o * v.l * GAIN).toFloat() * (1 - p); r[i] += (o * v.r * GAIN).toFloat() * (1 + p)
            }
        }
    }
    /** How loud a voice is now (for the tests). */
    fun level(i: Int) = abs(voices[i].l) + abs(voices[i].r)
}
