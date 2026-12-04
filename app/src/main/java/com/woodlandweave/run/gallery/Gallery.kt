package com.woodlandweave.run.gallery

import com.woodlandweave.run.sim.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The element viewer (developer settings, bottom tab): every element of the game on its own, drawn by the game's own renderer and shaders (the same
 * way the GameStudio repo's game view shows them), with a camera that turns round it. Nothing can be tuned here: the screen, and the elements to pick
 * at the bottom.
 *
 * The renderer asks [shows] for every layer it draws (ground, trees, orbs, gates, relics, day gates, black holes, lights, atmosphere); outside the
 * viewer everything is shown, so the game itself is untouched. The engine puts the simulation at the element (see [place]) and does not step it.
 */
class GalleryItem(
    val id: String,
    val label: String,
    /** Which glyph the button draws (see GalleryUi). */
    val glyph: String,
    /** The layers drawn besides the ground. */
    val layers: Set<String>,
    val mode: GameMode,
    /** Where the camera starts: distance (m), pitch (rad), the height of the point it looks at above the ground (m). */
    val dist: Double,
    val pitch: Double,
    val lookY: Double,
    val power: PowerUpType? = null,
)

object Gallery {
    val items: List<GalleryItem> = listOf(
        // (where the camera stands: as the GameStudio game view frames each element)
        GalleryItem("forest", "Forest", "forest", setOf("trees", "shadows", "orbs", "gates", "relics", "daygates", "holes", "lights", "atmos"), GameMode.FREEROAM, 24.0, 0.32, 4.0),
        GalleryItem("oak", "Oak", "tree0", setOf("trees", "shadows"), GameMode.FREEROAM, 32.0, 0.06, 10.0),
        GalleryItem("pine", "Pine", "tree1", setOf("trees", "shadows"), GameMode.FREEROAM, 32.0, 0.06, 10.0),
        GalleryItem("ancient", "Ancient", "tree2", setOf("trees", "shadows"), GameMode.FREEROAM, 36.8, 0.06, 11.5),
        GalleryItem("orb-boost", "Boost", "orb-boost", setOf("trees", "shadows", "orbs"), GameMode.FREEROAM, 3.6, 0.12, 1.2, PowerUpType.BOOST),
        GalleryItem("orb-freezer", "Freezer", "orb-freezer", setOf("trees", "shadows", "orbs"), GameMode.FREEROAM, 3.6, 0.12, 1.2, PowerUpType.FREEZER),
        GalleryItem("orb-ghost", "Ghost", "orb-ghost", setOf("trees", "shadows", "orbs"), GameMode.FREEROAM, 3.6, 0.12, 1.2, PowerUpType.GHOST),
        GalleryItem("orb-shock", "Shockwave", "orb-shock", setOf("trees", "shadows", "orbs"), GameMode.FREEROAM, 3.6, 0.12, 1.2, PowerUpType.SHOCKWAVE),
        GalleryItem("follow", "Follow orb", "follow", setOf("trees", "shadows", "orbs"), GameMode.FOLLOW, 4.2, 0.12, 1.2),
        GalleryItem("gate", "Gate", "gate", setOf("trees", "shadows", "gates"), GameMode.FREEROAM, 15.0, 0.10, 4.6),
        GalleryItem("daygate", "Day gate", "daygate", setOf("trees", "shadows", "daygates"), GameMode.FREEROAM, 15.0, 0.62, 0.5),
        GalleryItem("relic-spiral", "Spore spiral", "relic-spiral", setOf("trees", "shadows", "relics"), GameMode.FREEROAM, 12.0, 0.30, 1.5),
        GalleryItem("relic-ring", "Fairy ring", "relic-ring", setOf("trees", "shadows", "relics"), GameMode.FREEROAM, 12.0, 0.30, 1.5),
        GalleryItem("hole", "Black hole", "hole", setOf("trees", "shadows", "holes"), GameMode.FREEROAM, 24.0, 0.12, 1.6),
    )

    @Volatile var item: GalleryItem? = null

    /**
     * How much farther the fog starts and ends (and the trees are drawn) while the viewer is open: the camera's distance from the element, less 8 m,
     * so the element is as clear at any distance as near (the GameStudio game view does the same). 0 outside the viewer.
     */
    @Volatile var fogPush = 0f
    val active: Boolean get() = item != null

    /** Does the renderer draw this layer? Always yes outside the viewer; inside it only the layers of the element on show. */
    fun shows(layer: String): Boolean { val it = item ?: return true; return layer in it.layers }

    fun byId(id: String): GalleryItem? = items.firstOrNull { it.id == id }

    /** Where an element is: the point the camera looks at (x, z) and which relic type to keep; null when none is found near the origin. */
    class Spot(val x: Double, val z: Double, val angle: Double = 0.0)

    /** The nearest instance the world has (deterministic, found by walking rings of the lattice round the origin). */
    fun locate(id: String): Spot? {
        fun rings(step: Double, maxRing: Int, probe: (Double, Double) -> Spot?): Spot? {
            for (r in 0..maxRing) for (i in -r..r) for (j in -r..r) {
                if (max(abs(i), abs(j)) != r) continue
                val spot = probe(i * step, j * step)
                if (spot != null) return spot
            }
            return null
        }
        return when (id) {
            "gate" -> rings(GATE_CELL.toDouble(), 12) { x, z -> gatesAround(x, z).minByOrNull { hypot(it.x, it.z) }?.let { Spot(it.x, it.z, it.angle) } }
            "daygate" -> rings(80.0, 40) { x, z -> dayGatesAround(x, z).minByOrNull { hypot(it.x, it.z) }?.let { Spot(it.x, it.z) } }
            "relic-spiral" -> rings(SECRET_CELL.toDouble(), 20) { x, z -> secretsAround(x, z).filter { it.type == SecretType.SPIRAL }.minByOrNull { hypot(it.x, it.z) }?.let { Spot(it.x, it.z) } }
            "relic-ring" -> rings(SECRET_CELL.toDouble(), 20) { x, z -> secretsAround(x, z).filter { it.type == SecretType.RING }.minByOrNull { hypot(it.x, it.z) }?.let { Spot(it.x, it.z) } }
            "hole" -> rings(HOLE_CELL.toDouble(), 14) { x, z -> holesAround(x, z, 0).minByOrNull { hypot(it.x, it.z) }?.let { Spot(it.x, it.z) } }
            "oak", "pine", "ancient" -> {
                val species = when (id) { "oak" -> 0; "pine" -> 1; else -> 2 }
                // a spot whose integer cell gives this species (the renderer picks it from the hash of the cell): the tree stands there alone
                var found: Spot? = null
                loop@ for (i in 0 until 200) for (j in 0 until 200) {
                    val x = 40.0 + i; val z = 40.0 + j
                    if (min(2, floor(hash(floor(x).toInt(), floor(z).toInt(), 200) * 3).toInt()) == species) { found = Spot(x + 0.5, z + 0.5); break@loop }
                }
                found
            }
            else -> Spot(0.0, 0.0)
        }
    }

    /**
     * The route of the Follow orb in the viewer: a closed, smooth curve that weaves in between the trunks of a grove, round one tree on its left,
     * the next on its right, and back to where it began (a loop, so it keeps coming back). Built from the trees near the focus; every point of the
     * curve keeps a clear margin from every trunk. [pointAt] gives the position and heading at a distance along the curve.
     */
    class Route(val xs: DoubleArray, val zs: DoubleArray) {
        private val n = xs.size
        private val cum = DoubleArray(n + 1)
        init { for (i in 0 until n) cum[i + 1] = cum[i] + hypot(xs[(i + 1) % n] - xs[i], zs[(i + 1) % n] - zs[i]) }
        val length: Double get() = cum[n]
        /** Writes x, z, heading (the game's convention: forward = (-sin h, -cos h)) into [out]. */
        fun pointAt(d: Double, out: DoubleArray) {
            var dd = d % length; if (dd < 0) dd += length
            var i = 0
            while (i < n - 1 && cum[i + 1] < dd) i++
            val seg = cum[i + 1] - cum[i]
            val u = if (seg > 1e-9) (dd - cum[i]) / seg else 0.0
            val j = (i + 1) % n
            out[0] = xs[i] + (xs[j] - xs[i]) * u; out[1] = zs[i] + (zs[j] - zs[i]) * u
            val dx = xs[j] - xs[i]; val dz = zs[j] - zs[i]
            out[2] = atan2(-dx, -dz)
        }
    }

    /** The densest open spot near (cx, cz): most trunks within 14 m, none within 4 m of it. */
    fun groveCentre(trees: List<Tree>, cx: Double, cz: Double): Pair<Double, Double> {
        var best = Pair(cx, cz); var bestN = -1
        var gx = -40.0
        while (gx <= 40.0) {
            var gz = -40.0
            while (gz <= 40.0) {
                val px = cx + gx; val pz = cz + gz
                var near = 0; var tooNear = false
                for (t in trees) {
                    val d = hypot(t.x - px, t.z - pz)
                    if (d < 4.0) { tooNear = true; break }
                    if (d < 14.0) near++
                }
                if (!tooNear && near > bestN) { bestN = near; best = Pair(px, pz) }
                gz += 4.0
            }
            gx += 4.0
        }
        return best
    }

    fun buildRoute(trees: List<Tree>, fx: Double, fz: Double): Route {
        // trunks round the focus, by the angle they are at
        val near = trees.filter { val d = hypot(it.x - fx, it.z - fz); d in 3.5..14.0 }.sortedBy { atan2(it.z - fz, it.x - fx) }
        val wx = ArrayList<Double>(); val wz = ArrayList<Double>()
        if (near.size >= 4) {
            // thin the trunks to about eight, spread over the angle
            val step = max(1, near.size / 8)
            val pick = near.filterIndexed { i, _ -> i % step == 0 }
            for ((i, t) in pick.withIndex()) {
                val a = atan2(t.z - fz, t.x - fx); val r = hypot(t.x - fx, t.z - fz)
                // alternately on the inner and on the outer side of the trunk: the curve weaves between them
                val side = if (i % 2 == 0) -1.0 else 1.0
                val rr = max(2.5, r + side * (0.45 * t.scale + 1.9))
                wx += fx + cos(a) * rr; wz += fz + sin(a) * rr
            }
        } else {
            for (i in 0 until 6) { val a = i * PI / 3; val rr = 6.0 + (if (i % 2 == 0) 1.5 else -1.5); wx += fx + cos(a) * rr; wz += fz + sin(a) * rr }
        }
        val m = wx.size
        val xs = wx.toDoubleArray(); val zs = wz.toDoubleArray()
        val ts = trees
        // relax: wherever the curve passes too close to a trunk, push the waypoints beside that stretch away from it
        repeat(10) {
            val sx = DoubleArray(m * 12); val sz = DoubleArray(m * 12)
            sample(xs, zs, 12, sx, sz)
            var moved = false
            for (k in sx.indices) {
                for (t in ts) {
                    val dx = sx[k] - t.x; val dz = sz[k] - t.z
                    val d = hypot(dx, dz)
                    val need = 0.45 * t.scale + 1.35
                    if (d >= need || d < 1e-6) continue
                    val seg = k / 12
                    val push = (need - d) * 0.9
                    for (w in intArrayOf(seg % m, (seg + 1) % m)) { xs[w] += dx / d * push; zs[w] += dz / d * push }
                    moved = true
                }
            }
            if (!moved) return@repeat
        }
        // the final curve, dense
        val ox = DoubleArray(m * 24); val oz = DoubleArray(m * 24)
        sample(xs, zs, 24, ox, oz)
        return Route(ox, oz)
    }

    /** A closed centripetal-free Catmull-Rom curve through the waypoints: [per] samples between every two. */
    private fun sample(xs: DoubleArray, zs: DoubleArray, per: Int, ox: DoubleArray, oz: DoubleArray) {
        val m = xs.size
        for (i in 0 until m) {
            val p0 = (i + m - 1) % m; val p1 = i; val p2 = (i + 1) % m; val p3 = (i + 2) % m
            for (k in 0 until per) {
                val u = k.toDouble() / per; val u2 = u * u; val u3 = u2 * u
                ox[i * per + k] = 0.5 * ((2 * xs[p1]) + (-xs[p0] + xs[p2]) * u + (2 * xs[p0] - 5 * xs[p1] + 4 * xs[p2] - xs[p3]) * u2 + (-xs[p0] + 3 * xs[p1] - 3 * xs[p2] + xs[p3]) * u3)
                oz[i * per + k] = 0.5 * ((2 * zs[p1]) + (-zs[p0] + zs[p2]) * u + (2 * zs[p0] - 5 * zs[p1] + 4 * zs[p2] - zs[p3]) * u2 + (-zs[p0] + 3 * zs[p1] - 3 * zs[p2] + zs[p3]) * u3)
            }
        }
    }

    /**
     * The Follow orb's run-off in the viewer (and in the GameStudio game view): it hovers in place; a tap makes it slide apart and together as on a
     * catch ([FOLLOW_CATCH_FX]), then the lens kicks and it dashes off to a trunk ahead (away from the camera), runs round it once, close and fast,
     * and comes back to where it hovered. [at] gives the place at a time since the tap; false once it is back.
     * The way is a dense polyline that ends where it began; it is run with a speed that rises from 0 and falls back to 0 (no jolt at either end).
     */
    class Flee(private val xs: DoubleArray, private val zs: DoubleArray, top: Double, val round: Tree? = null) {
        // [round]: the trunk it runs round (null: round open ground); the viewers keep it on show while the orb runs
        private val cum = DoubleArray(xs.size).also { c -> for (k in 1 until xs.size) c[k] = c[k - 1] + hypot(xs[k] - xs[k - 1], zs[k] - zs[k - 1]) }
        val length: Double get() = cum[cum.size - 1]
        /** The time of the run: its top speed [top] in the middle, half of it on average. */
        private val runT = max(0.6, 2.0 * length / top)
        /** Has the lens kick (the orb formed again and set off) happened by [t]? */
        fun kicked(t: Double) = t >= FOLLOW_CATCH_FX
        fun at(t: Double, out: DoubleArray): Boolean {
            val u = t - FOLLOW_CATCH_FX
            if (u >= runT) { out[0] = xs[0]; out[1] = zs[0]; return false }
            val p = (u / runT).coerceIn(0.0, 1.0)
            val d = length * (p - sin(2 * PI * p) / (2 * PI))
            var k = 1
            while (k < cum.size - 1 && cum[k] < d) k++
            val seg = cum[k] - cum[k - 1]
            val w = if (seg > 1e-9) ((d - cum[k - 1]) / seg).coerceIn(0.0, 1.0) else 0.0
            out[0] = xs[k - 1] + (xs[k] - xs[k - 1]) * w; out[1] = zs[k - 1] + (zs[k] - zs[k - 1]) * w
            return true
        }
    }

    /**
     * The way the orb runs off from (x0, z0), roughly along (dx, dz) (away from the camera): ONE loop that ends where it began, ALWAYS round a trunk.
     * Out to a trunk (4..14 m away; the ones ahead first, then the ones to the side, then any), round it close to the bark and back. Every point of
     * the way keeps clear of the other trunks ([trees]: the ones that can be seen); the loop round the trunk tries a few radii for that. Only with no
     * trunk at all within reach does it run round a point [FLEE_REACH] m ahead on a circle of [FLEE_LOOP] m.
     */
    fun fleePath(trees: List<Tree>, x0: Double, z0: Double, dx: Double, dz: Double): Flee {
        val dl = hypot(dx, dz).takeIf { it > 1e-6 } ?: 1.0
        val ax = dx / dl; val az = dz / dl
        class C(val t: Tree, val score: Double)
        val cands = ArrayList<C>()
        for (t in trees) {
            val rx = t.x - x0; val rz = t.z - z0; val d = hypot(rx, rz)
            if (d < 4.0 || d > 14.0) continue
            val cosA = (rx * ax + rz * az) / d
            // ahead and about 8 m off is best; to the side is fine; behind (towards the camera) only if nothing else will do
            cands += C(t, (1.0 - cosA) * 4.0 + abs(d - 8.0) * 0.3 + (if (cosA < -0.2) 20.0 else 0.0))
        }
        cands.sortBy { it.score }
        var best: Pair<DoubleArray, DoubleArray>? = null; var bestClear = -Double.MAX_VALUE; var bestTree: Tree? = null
        search@ for (c in cands.take(40)) for (r in doubleArrayOf(FLEE_ROUND, FLEE_ROUND - 0.45, FLEE_ROUND + 0.7)) {
            val path = loopRound(trees, x0, z0, c.t.x, c.t.z, 0.45 * c.t.scale + r, c.t)
            if (barkGap(path, c.t) < 0.5) continue   // the way out or back would cut through the very trunk it runs round
            val clear = clearance(path, trees, c.t)
            if (clear >= FLEE_CLEAR - 0.6) { best = path; bestTree = c.t; bestClear = clear; break@search }
            if (clear > bestClear) { bestClear = clear; best = path; bestTree = c.t }
        }
        // a trunk it only scrapes past is still better than an empty circle; one it would run through is not: then open ground ahead, as before
        if (bestClear < 0.35) {
            best = null; bestTree = null
            var openClear = -Double.MAX_VALUE
            for (deg in intArrayOf(0, 25, -25, 50, -50)) for (reach in doubleArrayOf(FLEE_REACH, FLEE_REACH - 1.5, FLEE_REACH + 1.5)) {
                val an = deg * PI / 180.0
                val ux = ax * cos(an) - az * sin(an); val uz = ax * sin(an) + az * cos(an)
                val path = loopRound(trees, x0, z0, x0 + ux * reach, z0 + uz * reach, FLEE_LOOP, null)
                val clear = clearance(path, trees, null)
                if (clear > openClear) { openClear = clear; best = path }
            }
        }
        val (ox, oz) = best!!
        return Flee(ox, oz, FLEE_SPEED, bestTree)
    }

    /** One loop from (x0, z0) round (cx, cz) at [r] and back: the start, a full turn round the centre, the start again (a dense polyline). */
    private fun loopRound(trees: List<Tree>, x0: Double, z0: Double, cx: Double, cz: Double, r: Double, round: Tree?): Pair<DoubleArray, DoubleArray> {
        val a0 = atan2(z0 - cz, x0 - cx)
        val side = if (hash(floor(cx).toInt(), floor(cz).toInt(), 77) < 0.5) 1.0 else -1.0
        val m = 8
        val xs = DoubleArray(m); val zs = DoubleArray(m)
        xs[0] = x0; zs[0] = z0
        for (k in 1 until m) {
            val a = a0 + side * (50.0 + (k - 1) * (260.0 / (m - 2))) * PI / 180.0
            xs[k] = cx + cos(a) * r; zs[k] = cz + sin(a) * r
        }
        val per = 16
        val ox = DoubleArray(m * per + 1); val oz = DoubleArray(m * per + 1)
        sample(xs, zs, per, ox, oz)
        ox[m * per] = x0; oz[m * per] = z0
        return Pair(ox, oz)
    }

    /** The least room (m) between the way and the bark of the trunk it runs round. */
    private fun barkGap(path: Pair<DoubleArray, DoubleArray>, round: Tree): Double {
        val (xs, zs) = path
        var worst = Double.MAX_VALUE
        for (k in xs.indices) worst = min(worst, hypot(xs[k] - round.x, zs[k] - round.z) - 0.45 * round.scale)
        return worst
    }

    /** The least room (m) between the way and a bark of the other trunks (the one it runs round is at its own radius, see [barkGap]). */
    private fun clearance(path: Pair<DoubleArray, DoubleArray>, trees: List<Tree>, round: Tree?): Double {
        val (xs, zs) = path
        var worst = Double.MAX_VALUE
        for (k in xs.indices) for (o in trees) {
            if (o === round) continue
            val d = hypot(xs[k] - o.x, zs[k] - o.z) - 0.45 * o.scale
            if (d < worst) worst = d
        }
        return worst
    }

    const val FLEE_REACH = 7.0     // with no trunk to run round: the loop's centre is this far ahead (m)...
    const val FLEE_LOOP = 3.5      // ...and its radius (m)
    const val FLEE_SPEED = 15.0    // its top speed (m/s), in the middle of the run; half of it on average
    const val FLEE_ROUND = 1.3     // how near the bark it runs round the trunk (m)
    const val FLEE_CLEAR = 1.2     // the room it keeps from a bark (m)

    /** The smallest distance (in trunk radii units used above: centre distance minus the clear margin) from any trunk to the curve; negative = through one. */
    fun routeClearance(route: Route, trees: List<Tree>): Double {
        var worst = Double.MAX_VALUE
        val o = DoubleArray(3)
        var d = 0.0
        while (d < route.length) {
            route.pointAt(d, o)
            for (t in trees) worst = min(worst, hypot(o[0] - t.x, o[1] - t.z) - 0.45 * t.scale)
            d += 0.25
        }
        return worst
    }

}
