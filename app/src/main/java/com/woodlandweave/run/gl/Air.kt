/*
 * Woodland Weave Run - gl/Air.kt
 * The colours of the air (5.2.0): what an hour of the day makes of a land's own sky, horizon and ground. The Racer's courses stand wholly in it; the wilds take as much of their land's as is
 * open there and keep the old wood's glowing fog for the rest, so the two are one world seen from two places. The shader's side is gl/Light.kt.
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.world.LookSpec

object Air {
    /** [fog]: the horizon's colour, [sky]: overhead, [shade]: what the open sky throws into a shadow (paler than the sky itself: snow in the shade is blue, not ink), [ground]: what comes up from below. */
    class Tone(val fog: FloatArray, val sky: FloatArray, val shade: FloatArray, val ground: FloatArray)
    private val NIGHT = floatArrayOf(.012f, .018f, .040f); private val WARM = floatArrayOf(.95f, .34f, .20f)

    /** The open air over a land. [k]: how light it is (0 night .. 1 day), [tw]: twilight. */
    fun open(look: LookSpec, k: Float, tw: Float): Tone {
        val lit = .055f + .60f * k * k * (3f - 2f * k) + .10f * tw
        val hz = Palette.linear(look.horizon); val sk = Palette.linear(look.sky); val sun = Palette.linear(look.sun); val gr = Palette.linear(look.ground); val grey = lum(sk)
        return Tone(
            FloatArray(3) { hz[it] * lit * (1f - .45f * tw) + NIGHT[it] * (1f - k) + WARM[it] * tw * .16f },
            FloatArray(3) { sk[it] * (lit * 1.05f) + NIGHT[it] * .7f * (1f - k) + WARM[it] * tw * .03f },
            FloatArray(3) { (sk[it] * .55f + (grey * .72f + sun[it] * .10f) * .62f) * (lit * 1.12f) + NIGHT[it] * 2.6f * (1f - k) },
            FloatArray(3) { (hz[it] * .35f + gr[it] * .55f) * lit + NIGHT[it] * 1.3f * (1f - k) })
    }

    /**
     * The daylight that gets into a shade where the sun itself does not (8.8.0): thrown back by all that lies in the light round about, so nearly white, and only while it is day ([k], as above). Without it what lay behind a
     * cliff at noon was as dark and as blue as in the evening. [sun]: the sun's light as it is.
     */
    fun fill(k: Float, sun: FloatArray): FloatArray { val l = lum(sun) * FILL * day(k); return FloatArray(3) { (sun[it] / lum(sun).coerceAtLeast(1e-4f) * .45f + .55f) * l } }
    private const val FILL = .055f
    /** How much of a day it is: nothing till well after dawn, all of it at noon. */
    fun day(k: Float): Float { val d = ((k - .38f) / .62f).coerceIn(0f, 1f); return d * d * (3f - 2f * d) }

    fun lum(c: FloatArray) = .2126f * c[0] + .7152f * c[1] + .0722f * c[2]
    /** [a] taken towards the hue of [b] by [w], as light as it was. */
    fun tint(a: FloatArray, b: FloatArray, w: Float): FloatArray { val s = lum(a) / lum(b).coerceAtLeast(1e-4f); return FloatArray(3) { a[it] + (b[it] * s - a[it]) * w } }

    /** The same colour, [k] times as deep. */
    fun deepen(c: FloatArray, k: Float): FloatArray { val l = lum(c); return FloatArray(3) { (l + (c[it] - l) * k).coerceAtLeast(l * .08f) } }

    /** The silhouettes' colours, near to far (nine numbers): the land in the air's own colour, darker and with a little of the sky in it, the farther the paler. */
    fun ridges(fog: FloatArray, sky: FloatArray, depth: Float, out: FloatArray) {
        for (b in 0..2) { val s = RIDGE[b] * depth; for (c in 0..2) out[b * 3 + c] = fog[c] * (1f - s) + (fog[c] * .30f + sky[c] * .10f) * s }
    }
    private val RIDGE = floatArrayOf(.30f, .42f, .36f)
}
