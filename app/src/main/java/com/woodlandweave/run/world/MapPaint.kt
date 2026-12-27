/*
 * Woodland Weave Run - world/MapPaint.kt
 * The whole world as it is seen from above, worked out from what it is made of (world/Wilds.kt) and nothing else, so the map (gl/MapRenderer.kt) always shows the world one runs in: how high it is, the
 * colours of its lands with their rock, snow and water, each in the light of its own hour (LookSpec.hour), the lava, and how thick the wood stands. Half a second or so, off the game's thread, once.
 * Pure Kotlin (WorldMapTest).
 */
package com.woodlandweave.run.world

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** [quiet]: on one thread only, so that it takes nothing from what is on the screen meanwhile. [stored]: not worked out, but read ([write]). */
class MapPaint(private val quiet: Boolean = false, stored: java.io.InputStream? = null) {
    companion object {
        const val N = 1024
        /** Where it is kept (GameRenderer says so: a file of this very version of the app); null: nowhere. */
        @Volatile var store: java.io.File? = null
        /** The one that is kept, or a new one, which is kept then. Takes a while: not on the game's thread. */
        fun get(quiet: Boolean): MapPaint {
            val f = store; if (f != null && f.exists()) runCatching { return MapPaint(stored = f.inputStream()) }
            return MapPaint(quiet).also { p -> if (f != null) runCatching { f.parentFile?.listFiles { q -> q.name.startsWith("map-") }?.forEach { it.delete() }; val t = java.io.File(f.path + (if (quiet) ".a" else ".b")); p.write(t.outputStream()); t.renameTo(f) } }
        }
        private const val SOFT = 5
        /** Where the map's sun stands (to it): every land's own hour is in its colours, not in where the light comes from. */
        val SUN = floatArrayOf(-.52f, .66f, -.54f)
        private fun lin(hex: Int, c: Int): Float { val v = ((hex shr (16 - 8 * c)) and 255) / 255f; return if (v <= .04045f) v / 12.92f else ((v + .055f) / 1.055f).pow(2.4f) }
        fun srgb(v: Float): Int { val c = v.coerceIn(0f, 1f); return ((if (c <= .0031308f) 12.92f * c else 1.055f * c.pow(1 / 2.4f) - .055f) * 255 + .5f).toInt() }
        /** The light at an [hour] (0 night, .25 dawn, .5 noon, .75 dusk): of the sun or the moon (r, g, b), and of the sky. */
        fun light(hour: Double): FloatArray {
            val k = (.5 - .5 * cos(2 * PI * hour)).toFloat(); val low = (1 - abs(2 * k - 1)).coerceIn(0f, 1f); val late = hour > .5
            val sun = floatArrayOf(.16f + 1.05f * k, .20f + .94f * k, .42f + .50f * k); val sky = floatArrayOf(.10f + .30f * k, .11f + .37f * k, .22f + .30f * k)
            val a = if (late) floatArrayOf(1.55f, .74f, .56f) else floatArrayOf(1.30f, .98f, .74f); val b = if (late) floatArrayOf(1.30f, .72f, 1.12f) else floatArrayOf(1.0f, 1.0f, 1.02f)
            return FloatArray(6) { i -> if (i < 3) sun[i] * (1 + (a[i] - 1) * low) else sky[i - 3] * (1 + (b[i - 3] - 1) * low) }
        }
    }

    /** What is seen of the height (m) on the world's own grid (Wilds.N, a value every 8 m): the land, or the water that stands on it. */
    val height = FloatArray(Wilds.N * Wilds.N)
    /** N x N: the lit ground (sRGB) and how much water there is. */
    val colour: ByteBuffer = ByteBuffer.allocateDirect(N * N * 4)
    /** N x N: how the ground leans (x, z), lava, how thick the wood is. */
    val shape: ByteBuffer = ByteBuffer.allocateDirect(N * N * 4)
    /** Wilds.N / 2 squared: the lit colour of the leaves (sRGB), and how dark it is there (what glows, glows more). */
    val leaves: ByteBuffer = ByteBuffer.allocateDirect((Wilds.N / 2) * (Wilds.N / 2) * 4)

    init { if (stored != null) read(stored) else {
        val n = Wilds.N; val cell = Wilds.CELL; val land = FloatArray(n * n); val wet = FloatArray(n * n)
        fun at(i: Int) = (i - n / 2) * cell
        rows(n) { j -> for (i in 0 until n) { val k = j * n + i; val y = Wilds.land(at(i), at(j)); land[k] = y.toFloat(); val p = Wilds.pondAt(at(i), at(j))
            if (p != null) wet[k] = ((p.level - y) / 1.2 + .5).coerceIn(0.0, 1.0).toFloat(); height[k] = if (p != null && y < p.level) p.level.toFloat() else y.toFloat() } }
        // the light of every land's hour, going over into the next one's over some hundred metres
        val m = n / 2; val lights = Array(Wilds.LANDS) { light(CourseCatalog.specs[it].look.hour) }; var glow = FloatArray(m * m * 7)
        for (j in 0 until m) for (i in 0 until m) { val l = lights[Wilds.kind(at(i * 2), at(j * 2))]; val o = (j * m + i) * 7; for (c in 0..5) glow[o + c] = l[c]; glow[o + 6] = 1 - (.5 - .5 * cos(2 * PI * CourseCatalog.specs[Wilds.kind(at(i * 2), at(j * 2))].look.hour)).toFloat() }
        repeat(2) { for (side in 0..1) { val q = FloatArray(glow.size); for (j in 0 until m) for (c in 0..6) { var sum = 0f; fun v(i: Int) = glow[(if (side == 0) j * m + (i and (m - 1)) else (i and (m - 1)) * m + j) * 7 + c]
            for (i in -SOFT..SOFT) sum += v(i); for (i in 0 until m) { q[(if (side == 0) j * m + i else i * m + j) * 7 + c] = sum / (2 * SOFT + 1); sum += v(i + SOFT + 1) - v(i - SOFT) } }; glow = q } }
        // how far a place lies over or under what is round it: hollows are darker, crests lighter
        val mean = FloatArray(n * n).also { a -> for (j in 0 until n) { var sum = 0f; for (i in -6..6) sum += land[j * n + (i and (n - 1))]; for (i in 0 until n) { a[j * n + i] = sum / 13; sum += land[j * n + ((i + 7) and (n - 1))] - land[j * n + ((i - 6) and (n - 1))] } } }
        val round = FloatArray(n * n).also { a -> for (i in 0 until n) { var sum = 0f; for (j in -6..6) sum += mean[(j and (n - 1)) * n + i]; for (j in 0 until n) { a[j * n + i] = sum / 13; sum += mean[((j + 7) and (n - 1)) * n + i] - mean[((j - 6) and (n - 1)) * n + i] } } }

        val looks = Array(Wilds.LANDS) { CourseCatalog.specs[it].look }; fun table(f: (LookSpec) -> Int) = FloatArray(Wilds.LANDS * 3) { lin(f(looks[it / 3]), it % 3) }
        val ground = table { it.ground }; val growth = table { it.growth }; val rock = table { it.rock }; val dark = table { it.rockDark }; val leaf = table { it.leaf }
        val stones = FloatArray(Wilds.LANDS) { Wilds.stones(it).toFloat() }; val o = N / n.toDouble(); val spots = FloatArray(n * n); rows(n) { j -> for (i in 0 until n) spots[j * n + i] = Noise.fbm(at(i) / 46, at(j) / 46, 211, 3).toFloat() }
        rows(N) { j -> val s = FloatArray(Wilds.LANDS); val rgb = FloatArray(3); for (i in 0 until N) {
            val u = i / o; val v = j / o; val a = u.toInt(); val b = v.toInt(); val fx = (u - a).toFloat(); val fz = (v - b).toFloat(); val a1 = (a + 1) and (n - 1); val b1 = (b + 1) and (n - 1)
            fun mix4(q: FloatArray) = (q[b * n + a] * (1 - fx) + q[b * n + a1] * fx) * (1 - fz) + (q[b1 * n + a] * (1 - fx) + q[b1 * n + a1] * fx) * fz
            val x = (u - n / 2) * cell; val z = (v - n / 2) * cell; val y = mix4(land); Wilds.shares(x, z, s)
            val am = (a - 1) and (n - 1); val bm = (b - 1) and (n - 1); val a2 = (a + 2) and (n - 1); val b2 = (b + 2) and (n - 1)
            val gx = ((land[b * n + a1] - land[b * n + am]) * (1 - fx) + (land[b * n + a2] - land[b * n + a]) * fx) / 16f; val gz = ((land[b1 * n + a] - land[bm * n + a]) * (1 - fz) + (land[b2 * n + a] - land[b * n + a]) * fz) / 16f
            val steep = sqrt(gx * gx + gz * gz); val patchy = mix4(spots); val fine = Noise.value(x / 13, z / 13, 219).toFloat()
            val bare = ramp(.42, .95, steep + .16 * patchy).toFloat(); val green = (.5f + .55f * patchy).coerceIn(0f, 1f); var thick = 0f
            for (c in 0..2) { var g = 0f; for (q in 0 until Wilds.LANDS) { val w = s[q]; if (w <= 0f) continue; val k = q * 3 + c; val r = rock[k] * (.62f + .38f * fine) + dark[k] * .38f * (1 - fine); val soil = ground[k] * (1 - green * .75f) + growth[k] * green * .75f; g += w * (soil + (r - soil) * bare) }; rgb[c] = g }
            for (q in 0 until Wilds.LANDS) if (s[q] > 0f) thick += s[q] * (if (q == Wilds.VOLCANIC) 0f else 1 - stones[q])
            val snow = Wilds.snow(y.toDouble(), s, x, z).toFloat() * (1 - .45f * bare); rgb[0] += (.82f - rgb[0]) * snow; rgb[1] += (.88f - rgb[1]) * snow; rgb[2] += (.95f - rgb[2]) * snow
            val nl = 1 / sqrt(1 + gx * gx + gz * gz); val sun = max(0f, (-gx * SUN[0] + SUN[1] - gz * SUN[2]) * nl); val over = ((y - mix4(round)) / 26f).coerceIn(-1f, 1f); val open = 1 + (if (over < 0) .42f else .16f) * over
            val w = mix4(wet); val e = ((min(j / 4, m - 1)) * m + min(i / 4, m - 1)) * 7; val at = (j * N + i) * 4
            for (c in 0..2) colour.put(at + c, srgb(rgb[c] * (glow[e + c] * sun * 1.12f + glow[e + 3 + c]) * open).toByte()); colour.put(at + 3, (w * 255).toInt().toByte())
            shape.put(at, ((-gx * nl * .5f + .5f) * 255).toInt().coerceIn(0, 255).toByte()); shape.put(at + 1, ((-gz * nl * .5f + .5f) * 255).toInt().coerceIn(0, 255).toByte())
            val hot = if (Volcano.near(x, z)) ramp(1.6, -1.6, Volcano.gap(x, z)) else 0.0; shape.put(at + 2, (hot * 255).toInt().toByte())
            shape.put(at + 3, ((thick * (1 - ramp(.8, 1.3, steep.toDouble()).toFloat()) * (1 - ramp(.25, .5, w.toDouble()).toFloat()) * (if (Volcano.near(x, z)) ramp(5.0, 14.0, Volcano.gap(x, z)).toFloat() else 1f)).coerceIn(0f, 1f) * 255).toInt().toByte())
            if (i and 3 == 0 && j and 3 == 0) { val t = (j / 4 * m + i / 4) * 4; for (c in 0..2) { var l = 0f; for (q in 0 until Wilds.LANDS) l += s[q] * leaf[q * 3 + c]; l = l * .85f; l += (.55f - l) * snow * .30f; leaves.put(t + c, srgb(l * (glow[e + c] * .92f + glow[e + 3 + c])).toByte()) }; leaves.put(t + 3, (glow[e + 6].coerceIn(0f, 1f) * 255).toInt().toByte()) }
        } }
    } }
    /** As it is kept on the phone, so that it is worked out once only (about 3 MB). */
    fun write(o: java.io.OutputStream) { val z = java.io.DataOutputStream(java.io.BufferedOutputStream(object : java.util.zip.GZIPOutputStream(o, 65536) { init { def.setLevel(1) } }, 65536)); for (v in height) z.writeFloat(v); for (b in arrayOf(colour, shape, leaves)) { val a = ByteArray(b.capacity()); val d = b.duplicate(); d.clear(); d.get(a); z.write(a) }; z.close() }
    private fun read(i: java.io.InputStream) { val z = java.io.DataInputStream(java.io.BufferedInputStream(java.util.zip.GZIPInputStream(i, 65536), 65536)); val h = ByteArray(height.size * 4); z.readFully(h); ByteBuffer.wrap(h).asFloatBuffer().get(height); for (b in arrayOf(colour, shape, leaves)) { val a = ByteArray(b.capacity()); z.readFully(a); val d = b.duplicate(); d.clear(); d.put(a) }; z.close() }
    /** Row by row, on as many threads as the phone has to spare. */
    private fun rows(n: Int, f: (Int) -> Unit) { if (quiet) { for (k in 0 until n) f(k); return }; if (n > 0) spread(n, f) }
    private fun spread(n: Int, f: (Int) -> Unit) { java.util.stream.IntStream.range(0, n).parallel().forEach { f(it) } }

    /** The lit colour of the leaves at (x, z), linear. */
    fun leafAt(x: Double, z: Double, out: FloatArray) { val m = Wilds.N / 2; val i = Math.floorMod(Math.floor(x / Wilds.CELL / 2 + m / 2).toInt(), m); val j = Math.floorMod(Math.floor(z / Wilds.CELL / 2 + m / 2).toInt(), m); val t = (j * m + i) * 4; for (c in 0..2) { val v = (leaves.get(t + c).toInt() and 255) / 255f; out[c] = v * v } }
    /** ...and of the ground there. */
    fun groundAt(x: Double, z: Double, out: FloatArray) { val q = Wilds.SIZE / N; val i = Math.floorMod(Math.floor(x / q + N / 2).toInt(), N); val j = Math.floorMod(Math.floor(z / q + N / 2).toInt(), N); val t = (j * N + i) * 4; for (c in 0..2) { val v = (colour.get(t + c).toInt() and 255) / 255f; out[c] = v * v } }
}
