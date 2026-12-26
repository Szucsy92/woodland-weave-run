/*
 * Woodland Weave Run - audio/Surround.kt
 * What the place itself sounds like (7.0.0), rendered into the loop's own stream and over it:
 *  - a waterfall, from where it is: a far rush first, the nearer the brighter and the louder, a roar right under it, and it fades behind;
 *  - lava: a deep, slow gurgle with bubbles that rise and burst, and a hiss over it;
 *  - in the glass pipe everything rings, dully; under water everything is dull, as when one dives; in the slow motion of the Action camera everything sinks a little.
 * A cave does a very little of both: the highs a touch softer, a breath of an echo.
 * The music is none of the place's: in the pipe and in a cave it goes on as clear and as dry as anywhere (7.7.2); only the water and the slow motion dull it.
 * All of it comes and goes along glides, nothing is switched. Pure Kotlin (SurroundTest); sim/Surroundings.kt says what is near, ForestAudio runs it a chunk at a time.
 */
package com.woodlandweave.run.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** What is round the ear: how near a waterfall and the lava are (0: out of hearing, 1: in it) and on which side (-1 left .. 1 right), and whether it is in a glass pipe, under water, in slow motion (0..1); and how deep in a cave it is ([cave]). */
class Around(val fall: Float = 0f, val fallPan: Float = 0f, val lava: Float = 0f, val lavaPan: Float = 0f, val pipe: Float = 0f, val under: Float = 0f, val slow: Float = 0f, val cave: Float = 0f) { companion object { val NONE = Around() } }

class Surround(private val rate: Int) {
    /** How loud (of full scale) the fall is right under it, and the lava at its shore. */
    companion object {
        const val FALL_PEAK = 0.34f; const val LAVA_PEAK = 0.30f
        /** The dullest it gets under water, and in slow motion (Hz); and how much of the ring there is in the pipe. */
        const val UNDER_HZ = 360f; const val SLOW_HZ = 1500f; const val RING = 0.85f
        private const val OPEN_HZ = 18000f
        /** A cave: hardly anything. */
        const val CAVE_HZ = 4600f; const val CAVE_RING = .17f
        private const val BUBBLES = 9

        /** One pole's share for [hz]. */
        private fun pole(hz: Float, rate: Int) = 1f - exp(-2f * PI.toFloat() * hz / rate)
        /** The sound of going under: a dull rush that closes over one, and bubbles after it. And of coming up again: it opens. */
        fun dive(rate: Int): ShortArray = water(rate, .95f, 2300f, 210f, .05f, 1.5f, 7, 150f, 330f, .30f)
        fun rise(rate: Int): ShortArray = water(rate, .75f, 260f, 3000f, .20f, 1.3f, 5, 380f, 760f, .30f)

        private fun water(rate: Int, long: Float, from: Float, to: Float, swell: Float, fade: Float, bubbles: Int, low: Float, high: Float, loud: Float): ShortArray {
            val n = (long * 1.25f * rate).toInt(); val out = FloatArray(n); val r = java.util.Random(11); var l = 0f; var b = 0f; var l2 = 0f
            for (i in 0 until n) {
                val t = i.toFloat() / rate; val u = min(1f, t / long); val hz = from * (to / from).pow(min(1f, u * 1.7f)); val f = 2f * sin(PI.toFloat() * hz / rate)
                l += f * b; val h = (r.nextFloat() * 2 - 1) - l - 1.15f * b; b += f * h
                val env = min(1f, t / swell).let { it * it * (3 - 2 * it) } * (1 - u).pow(fade)
                l2 += .5f * (l - l2); out[i] = l2 * env * loud
            }
            for (k in 0 until bubbles) { val at = (.12f + .62f * (k + r.nextFloat() * .7f) / bubbles) * long; val hz = low + (high - low) * r.nextFloat(); val d = .05f + .07f * r.nextFloat(); val g = loud * (.16f + .16f * r.nextFloat()); var ph = 0f; val s0 = (at * rate).toInt(); val m = (d * rate).toInt()
                for (i in 0 until m) { if (s0 + i >= n) break; val u = i.toFloat() / m; ph += hz * (1 + 1.1f * u * u) / rate; out[s0 + i] += sin(2 * PI.toFloat() * ph) * g * min(1f, u * 9) * (1 - u) * (1 - u) } }
            return ShortArray(n) { (out[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
        }
        /** The same cue as heard under water. */
        fun dulled(d: ShortArray, channels: Int, rate: Int): ShortArray { val a = pole(UNDER_HZ * 1.2f, rate); val x = FloatArray(channels); val y = FloatArray(channels); return ShortArray(d.size) { val c = it % channels; x[c] += a * (d[it] - x[c]); y[c] += a * (x[c] - y[c]); (y[c] * 1.25f).toInt().coerceIn(-32768, 32767).toShort() } }
    }

    private var want = Around.NONE
    private var fall = 0f; private var fallPan = 0f; private var lava = 0f; private var lavaPan = 0f; private var pipe = 0f; private var under = 0f; private var slow = 0f; private var cave = 0f; private var send = 0f
    private var seed = 0x2545F491
    private fun noise(): Float { seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5); return seed * 4.656613e-10f }

    // the fall: a body for each ear, a roar for both, a spray
    private val fb = FloatArray(6); private var roar = 0f; private var roar2 = 0f; private val sp = FloatArray(4); private var wob = 0f; private var wob2 = 0f
    // the lava
    private var deep = 0f; private var deep2 = 0f; private var hissL = 0f; private var hissEnv = 0f; private var swell = 0.0
    private val bPh = FloatArray(BUBBLES); private val bHz = FloatArray(BUBBLES); private val bT = FloatArray(BUBBLES) { 9f }; private val bLen = FloatArray(BUBBLES) { 1f }; private val bAmp = FloatArray(BUBBLES); private val bPan = FloatArray(BUBBLES)
    // the music's own way under water
    private val cutM = FloatArray(4); private var cuttingM = false
    // the pipe's ring, the water over the ear
    private val verb = DazeReverb(); private var ringing = 0; private val ring = FloatArray(4); private val cut = FloatArray(4); private var cutting = false; private var gurgle = 0f; private var gurgle2 = 0f

    fun set(a: Around) { want = a }
    /** Nothing sounds and nothing is changed: the chunk can go as it is. */
    val idle get() = want.fall <= 0f && fall < 1e-4f && want.lava <= 0f && lava < 1e-4f && want.pipe <= 0f && pipe < 1e-3f && ringing <= 0 && want.under <= 0f && under < 1e-3f && want.slow <= 0f && slow < 1e-3f && want.cave <= 0f && cave < 1e-3f
    fun clear() { want = Around.NONE; fall = 0f; lava = 0f; pipe = 0f; under = 0f; slow = 0f; cave = 0f; send = 0f; ringing = 0; verb.clear(); ring.fill(0f); cut.fill(0f); cutting = false; cuttingM = false }

    /** [n] samples of the mix ([l], [r], as 16 bit numbers), in place. [effects]: whether the place's own sounds are wanted (the switch), or only what it does to the rest.
     * The music comes by itself ([ml], [mr]) and is added to it: no pipe and no cave touches it. */
    fun process(l: FloatArray, r: FloatArray, n: Int, effects: Boolean, ml: FloatArray, mr: FloatArray) {
        val c0 = hz(0f, under, slow, 0f); process(l, r, n, effects); val c1 = hz(0f, under, slow, 0f)
        if (c0 >= OPEN_HZ * .97f && c1 >= OPEN_HZ * .97f) { cuttingM = false; for (i in 0 until n) { l[i] += ml[i]; r[i] += mr[i] }; return }
        if (!cuttingM) { cutM[0] = ml[0]; cutM[1] = mr[0]; cutM[2] = ml[0]; cutM[3] = mr[0]; cuttingM = true }
        var a = pole(c0, rate); val da = (pole(c1, rate) - a) / n
        for (i in 0 until n) { cutM[0] += a * (ml[i] - cutM[0]); cutM[1] += a * (mr[i] - cutM[1]); cutM[2] += a * (cutM[0] - cutM[2]); cutM[3] += a * (cutM[1] - cutM[3]); l[i] += cutM[2]; r[i] += cutM[3]; a += da }
    }
    /** The same without any music: [l], [r] is all there is. */
    fun process(l: FloatArray, r: FloatArray, n: Int, effects: Boolean) {
        if (idle) { if (cutting) { cut.fill(0f); cutting = false }; return }
        val w = want; val dt = n.toFloat() / rate
        fun glide(v: Float, to: Float, up: Float, down: Float) = v + (to - v) * (1 - exp(-dt / (if (to > v) up else down)))
        val fall1 = glide(fall, if (effects) w.fall else 0f, .10f, .22f); val fp1 = glide(fallPan, w.fallPan, .12f, .12f); val lava1 = glide(lava, if (effects) w.lava else 0f, .25f, .40f); val lp1 = glide(lavaPan, w.lavaPan, .2f, .2f)
        val pipe1 = glide(pipe, w.pipe, .22f, .45f); val under1 = glide(under, w.under, .10f, .20f); val slow1 = glide(slow, w.slow, .15f, .25f); val cave1 = glide(cave, w.cave, .5f, .5f)
        val send1 = max(pipe1, cave1 * CAVE_RING)
        if (fall1 > 1e-4f || fall > 1e-4f) water(l, r, n, fall, fall1, fp1)
        if (lava1 > 1e-4f || lava > 1e-4f) fire(l, r, n, lava, lava1, lp1)
        if (send1 > 1e-3f || send > 1e-3f) { if (ringing <= 0) { verb.clear(); ring.fill(0f) }; ringing = (rate * 2.4f).toInt() }
        if (ringing > 0) {
            // what goes into the ring fades with the way in and out; what already rings dies away by itself
            val a = pole(1050f, rate); val d = (send1 - send) / n; var k = send
            for (i in 0 until n) { verb.process(l[i] * k, r[i] * k); ring[0] += a * (verb.outL - ring[0]); ring[1] += a * (verb.outR - ring[1]); val dry = 1 - .30f * k; l[i] = l[i] * dry + ring[0] * RING * 1.6f; r[i] = r[i] * dry + ring[1] * RING * 1.6f; k += d }
            ringing -= n
        }
        val c0 = hz(pipe, under, slow, cave); val c1 = hz(pipe1, under1, slow1, cave1)
        if (c0 < OPEN_HZ * .97f || c1 < OPEN_HZ * .97f) {
            if (!cutting) { cut[0] = l[0]; cut[1] = r[0]; cut[2] = l[0]; cut[3] = r[0]; cutting = true }
            var a = pole(c0, rate); val da = (pole(c1, rate) - a) / n; val gu = pole(120f, rate); val g0 = under * (if (effects) 1f else 0f); val dg = (under1 * (if (effects) 1f else 0f) - g0) / n; var g = g0
            for (i in 0 until n) {
                cut[0] += a * (l[i] - cut[0]); cut[1] += a * (r[i] - cut[1]); cut[2] += a * (cut[0] - cut[2]); cut[3] += a * (cut[1] - cut[3])
                // (the water's own weight on the ears: hardly there)
                gurgle += gu * (noise() - gurgle); gurgle2 += gu * (gurgle - gurgle2); val h = gurgle2 * 32767f * 1.1f * g
                l[i] = cut[2] + h; r[i] = cut[3] + h; a += da; g += dg
            }
        } else cutting = false
        fall = fall1; fallPan = fp1; lava = lava1; lavaPan = lp1; pipe = pipe1; under = under1; slow = slow1; cave = cave1; send = send1
    }

    /** How open (Hz) it is: as the ear hears it, on a log scale. */
    private fun hz(p: Float, u: Float, s: Float, c: Float): Float = exp(ln(OPEN_HZ) + (ln(5200f) - ln(OPEN_HZ)) * p + (ln(UNDER_HZ) - ln(OPEN_HZ)) * u + (ln(SLOW_HZ) - ln(OPEN_HZ)) * s + (ln(CAVE_HZ) - ln(OPEN_HZ)) * c * (1 - max(p, u))).coerceAtLeast(UNDER_HZ * .8f)

    private fun water(l: FloatArray, r: FloatArray, n: Int, v0: Float, v1: Float, pan: Float) {
        // near by it is all round one; from afar it is from its side
        val near = v1.coerceIn(0f, 1f); val gl = OrbDrone.leftGain(pan * (1 - .6f * near)); val gr = OrbDrone.rightGain(pan * (1 - .6f * near))
        // (deep: a weight of water, not a hiss, 7.7.2; until then its middle lay two octaves higher)
        val body = pole(330f + 420f * near, rate); val low = pole(38f, rate); val ro = pole(105f, rate); val s1 = pole(900f, rate); val s2 = pole(1900f, rate); val wo = pole(5f, rate)
        var v = v0; val d = (v1 - v0) / n; val full = 32767f * FALL_PEAK
        for (i in 0 until n) {
            val a = noise(); val b = noise(); val c = noise(); wob += wo * (c - wob); wob2 += wo * (wob - wob2); val m = 1f + (wob2 * 26f).coerceIn(-.3f, .3f)
            fb[0] += body * (a - fb[0]); fb[1] += body * (b - fb[1]); fb[4] += body * (fb[0] - fb[4]); fb[5] += body * (fb[1] - fb[5]); fb[2] += low * (fb[4] - fb[2]); fb[3] += low * (fb[5] - fb[3])
            roar += ro * (c - roar); roar2 += ro * (roar - roar2)
            sp[0] += s1 * (a - sp[0]); sp[1] += s1 * (b - sp[1]); sp[2] += s2 * (a - sp[0] - sp[2]); sp[3] += s2 * (b - sp[1] - sp[3])
            val bed = roar2 * 10.5f * (.35f + .65f * near); val fine = .13f * near * near; val g = v * full * m
            l[i] += ((fb[4] - fb[2]) * 3.3f + bed + sp[2] * fine) * g * gl; r[i] += ((fb[5] - fb[3]) * 3.3f + bed + sp[3] * fine) * g * gr; v += d
        }
    }

    private fun fire(l: FloatArray, r: FloatArray, n: Int, v0: Float, v1: Float, pan: Float) {
        val near = v1.coerceIn(0f, 1f); val gl = OrbDrone.leftGain(pan * .8f); val gr = OrbDrone.rightGain(pan * .8f); val lo = pole(75f, rate); val hi = pole(3200f, rate); val fade = exp(-1f / (.045f * rate))
        var v = v0; val d = (v1 - v0) / n; val full = 32767f * LAVA_PEAK; val dt = 1f / rate
        // a bubble now and then: many small ones by the shore, only the big ones from afar
        val often = (2.5f + 8f * near) * n / rate
        if ((noise() + 1) * .5f < often) for (k in 0 until BUBBLES) if (bT[k] >= bLen[k]) {
            val big = (noise() + 1) * .5f < .42f; bT[k] = 0f; bPh[k] = 0f; bHz[k] = if (big) 48f + 34f * (noise() + 1) else 120f + 80f * (noise() + 1); bLen[k] = if (big) .16f + .09f * (noise() + 1) else .05f + .04f * (noise() + 1)
            bAmp[k] = (if (big) .62f else .26f * near) * (.6f + .2f * (noise() + 1)); bPan[k] = (pan + noise() * .5f).coerceIn(-1f, 1f); break
        }
        swell += 2 * PI * .37 * n / rate; val sw = .8f + .2f * sin(swell).toFloat()
        for (i in 0 until n) {
            val a = noise(); deep += lo * (a - deep); deep2 += lo * (deep - deep2); hissL += hi * (a - hissL)
            if (noise() > .99972f) hissEnv = min(1.5f, hissEnv + .5f + .5f * noise()); hissEnv *= fade
            val bed = deep2 * 7.5f * sw; val hiss = (a - hissL) * (.030f + .085f * hissEnv) * near; val g = v * full
            l[i] += (bed + hiss) * g * gl; r[i] += (bed + hiss) * g * gr; v += d
        }
        for (k in 0 until BUBBLES) if (bT[k] < bLen[k]) {
            // it swells up out of the deep, the tone rising as it does, and bursts
            val kl = OrbDrone.leftGain(bPan[k]) * full * v1 * bAmp[k]; val kr = OrbDrone.rightGain(bPan[k]) * full * v1 * bAmp[k]; var t = bT[k]; val len = bLen[k]; val hz = bHz[k]; var ph = bPh[k]
            for (i in 0 until n) { if (t >= len) break; val u = t / len; ph += hz * (1f + 1.5f * u * u * u) * dt; if (ph > 1f) ph -= 1f; val env = min(1f, u * 5f) * (if (u > .86f) (1 - u) / .14f else 1f) * (.55f + .45f * u); val x = sin(2 * PI.toFloat() * ph); val y = (x + .22f * x * x * x) * env; l[i] += y * kl; r[i] += y * kr; t += dt }
            bT[k] = t; bPh[k] = ph
        }
    }
}
