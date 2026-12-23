/*
 * Woodland Weave Run - gallery/Gallery.kt
 * The element viewer (developer settings, bottom tab): which elements it shows, where the camera stands, what each
 * layer of the renderer draws while one is chosen (GalleryTest).
 */
package com.woodlandweave.run.gallery

import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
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
    val group: GalleryGroup = GalleryGroup.WOOD,
    /** One line on it, shown over the buttons. */
    val about: String = "",
    val view: GalleryView = GalleryView.ELEMENT,
    /** The Racer's: the course, the knot a little before what is to be seen, and how long the orbs run from there (s). */
    val course: Int = -1, val from: Double = 0.0, val secs: Double = 0.0,
    val xmas: Boolean = false, val red: Boolean = false,
) {
    /** A piece of the world as it lies there, sky, water, lava and all. */
    val scenic get() = view == GalleryView.PLACE || view == GalleryView.CAVE
}

/** The tabs over the buttons. */
enum class GalleryGroup(val label: String) { WOOD("Forest"), ORBS("Orbs"), SECRETS("Secrets"), WORLD("World"), RACER("Racer") }

/**
 * How an element is shown. ELEMENT: on its own in the wood, the camera turns round it. PLACE: a place of the wilds as it is, the camera turns round it. CAVE: the camera goes through a cave and
 * back by itself, a finger looks round. RACE: orbs race through a piece of a course, over and over, the camera behind one of them. GRID: they stand on the start line.
 */
enum class GalleryView { ELEMENT, PLACE, CAVE, RACE, GRID }

object Gallery {
    private val EVERYTHING = setOf("trees", "shadows", "orbs", "gates", "relics", "daygates", "holes", "lights", "atmos")
    private val PLACE = setOf("trees", "shadows", "lights", "atmos")
    private fun place(id: String, label: String, about: String, dist: Double, pitch: Double, lookY: Double, view: GalleryView = GalleryView.PLACE) =
        GalleryItem(id, label, id, PLACE, GameMode.FREEROAM, dist, pitch, lookY, group = GalleryGroup.WORLD, about = about, view = view)
    private fun race(id: String, label: String, course: Int, from: Double, secs: Double, about: String) =
        GalleryItem(id, label, id, EVERYTHING, GameMode.RACE, 9.0, 0.2, 1.0, group = GalleryGroup.RACER, about = about, view = GalleryView.RACE, course = course, from = from, secs = secs)
    private fun element(id: String, label: String, group: GalleryGroup, dist: Double, pitch: Double, lookY: Double, layer: String?, about: String, power: PowerUpType? = null, mode: GameMode = GameMode.FREEROAM) =
        GalleryItem(id, label, id, setOf("trees", "shadows") + setOfNotNull(layer), mode, dist, pitch, lookY, power, group, about)

    val items: List<GalleryItem> = listOf(
        // (where the camera stands: as the GameStudio game view frames each element)
        GalleryItem("forest", "Forest", "forest", EVERYTHING, GameMode.FREEROAM, 24.0, 0.32, 4.0, about = "The old wood, where every run used to begin."),
        GalleryItem("oak", "Oak", "tree0", setOf("trees", "shadows"), GameMode.FREEROAM, 32.0, 0.06, 10.0, about = "A broad crown on a straight trunk."),
        GalleryItem("pine", "Pine", "tree1", setOf("trees", "shadows"), GameMode.FREEROAM, 32.0, 0.06, 10.0, about = "Branches in rings, almost down to the ground."),
        GalleryItem("ancient", "Ancient", "tree2", setOf("trees", "shadows"), GameMode.FREEROAM, 36.8, 0.06, 11.5, about = "The oldest and the widest: leave it room."),
        GalleryItem("xmas", "Christmas", "xmas", EVERYTHING, GameMode.FREEROAM, 20.0, 0.20, 3.5, about = "Snow and lights: 24-31 December, or whenever you switch it on.", xmas = true),

        element("orb-boost", "Boost", GalleryGroup.ORBS, 3.6, 0.12, 1.2, "orbs", "30% faster for five seconds. With it you can catch the Follow orb.", PowerUpType.BOOST),
        element("orb-freezer", "Freezer", GalleryGroup.ORBS, 3.6, 0.12, 1.2, "orbs", "Slows you down for five seconds.", PowerUpType.FREEZER),
        element("orb-ghost", "Ghost", GalleryGroup.ORBS, 3.6, 0.12, 1.2, "orbs", "Straight through the trunks. Lava and water leave you alone too.", PowerUpType.GHOST),
        element("orb-shock", "Shockwave", GalleryGroup.ORBS, 3.6, 0.12, 1.2, "orbs", "Its rings sweep the trunks out of your way.", PowerUpType.SHOCKWAVE),
        element("follow", "Follow orb", GalleryGroup.ORBS, 4.2, 0.12, 1.2, "orbs", "Stay after it. Tap it: it slips away round a trunk and comes back.", mode = GameMode.FOLLOW),
        GalleryItem("pursuer", "Pursuer", "pursuer", setOf("trees", "shadows", "atmos"), GameMode.FREEROAM, 9.0, 0.10, 2.2, group = GalleryGroup.ORBS, about = "Survive: when the lights die, this is the light behind you.", red = true),

        element("gate", "Gate", GalleryGroup.SECRETS, 15.0, 0.10, 4.6, "gates", "Run through it: into Survive, and out again."),
        element("daygate", "Day gate", GalleryGroup.SECRETS, 15.0, 0.62, 0.5, "daygates", "Dive in: on the other side it is another time of day."),
        element("relic-spiral", "Spore spiral", GalleryGroup.SECRETS, 12.0, 0.30, 1.5, "relics", "A secret of the forest."),
        element("relic-ring", "Fairy ring", GalleryGroup.SECRETS, 12.0, 0.30, 1.5, "relics", "Six lights, each with its own colour."),
        element("hole", "Black hole", GalleryGroup.SECRETS, 24.0, 0.12, 1.6, "holes", "It throws you to two other places of the world."),

        place("stone", "Standing stone", "Many a tree is a stone in the other lands. The Follow orb goes round it.", 7.0, 0.12, 1.8),
        place("cave", "Cave", "Through a hill, from mouth to mouth. Turn your head with a finger.", 1.0, 0.0, 1.8, GalleryView.CAVE),
        place("crystal", "Crystals", "They grow along the walls of the caves and light them.", 5.0, 0.16, 1.1),
        place("fall", "Waterfall", "It hides the mouth of a cave.", 27.0, 0.16, 5.0),
        place("lake", "Lake", "You can wade along the shore. The middle is deep.", 46.0, 0.20, 1.0),
        place("deep", "Under water", "Over your head: it hurts at once, and then every three seconds.", 5.5, 0.05, 1.3),
        place("volcano", "Volcano", "The lake of lava in its mouth. The rim is wide enough to run on.", 118.0, 0.40, 0.0),
        place("lava", "Lava river", "It burns at the first touch, and then every three seconds. Look for the crusts.", 19.0, 0.55, 0.8),
        place("firecave", "Lava cave", "A stream of lava runs down one side.", 1.0, 0.0, 1.8, GalleryView.CAVE),
        place("dunes", "Dunes", "Sand in long waves, few trees.", 20.0, 0.20, 2.5),
        place("gorge", "Red gorge", "Red walls and more stones than trees.", 20.0, 0.20, 2.5),
        place("canyon", "Canyon", "The widest lake lies here.", 20.0, 0.20, 2.5),
        place("mountain", "Mountain", "Snow over the tree line.", 20.0, 0.20, 2.5),
        place("highland", "Highland", "The roof of the world.", 20.0, 0.20, 2.5),
        place("dusk", "Dusk land", "It always looks a little late here.", 20.0, 0.20, 2.5),

        GalleryItem("racers", "The five orbs", "racers", EVERYTHING, GameMode.RACE, 11.0, 0.24, 0.9, group = GalleryGroup.RACER, about = "Red, blue, green, gold, violet: yours is set in the settings.", view = GalleryView.GRID, course = 0),
        race("loop", "Loop", 6, 8.95, 7.0, "Rollercoaster: over the top, head down."),
        race("corkscrew", "Corkscrew", 6, 19.5, 7.0, "Rollercoaster: once round over the void."),
        race("pipe", "Glass pipe", 3, 11.0, 10.0, "Canyon Run: under the lake, all the way round is road."),
        race("leap", "Canyon leap", 1, 15.0, 6.0, "Wave Hopper: 40 metres of nothing."),
        race("bridge", "Bridge", 4, 16.4, 6.0, "Mountains: a rock deck over the drop."),
        race("snow", "Summit", 4, 1.0, 8.0, "Mountains: from the snow down to the valley."),
        race("cavern", "Cavern", 5, 1.9, 11.0, "Underground Ascent: the biggest hall in the mountain."),
        race("racefall", "Through a fall", 2, 6.9, 7.0, "Gorge Run: the water stays on the glass for a moment."),
        race("rim", "Crater rim", 7, 18.9, 9.0, "Volcano: round the lake of lava."),
        race("fire", "Fire cave", 7, 28.0, 9.0, "Volcano: a leap over the fire, inside the mountain."),
    )

    fun of(group: GalleryGroup) = items.filter { it.group == group }

    @Volatile var item: GalleryItem? = null
    /** The element is a piece of the world as it lies there: its sky, water and lava are drawn too. */
    val scenic: Boolean get() = item?.scenic == true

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
            "hole" -> rings(HOLE_CELL.toDouble(), 14) { x, z -> holesAround(x, z).minByOrNull { hypot(it.x, it.z) }?.let { Spot(it.x, it.z) } }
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
            else -> locatePlace(id) ?: Spot(0.0, 0.0)
        }
    }

    /** The places of the wilds that are shown as they are (it looks through the world for some of them: not on the game's thread). */
    private fun locatePlace(id: String): Spot? {
        fun land(k: StartPlace) = Starts.pick(k, -1, kotlin.random.Random(11 + k.ordinal)).let { Spot(it.x, it.z, it.heading) }
        return when (id) {
            "stone" -> {
                // a stone that stands by itself on level ground
                for (k in 0 until 400) {
                    val c = land3(k) ?: continue; val near = Footing.stand(treesAround(floor(c.x / CELL).toInt(), floor(c.z / CELL).toInt(), .57, 3)).round
                    val t = near.filter { it.standsAsStone && it.scale > 1.35 && Wilds.free(it.x, it.z) && abs(Wilds.floor(it.x + 5, it.z) - Wilds.floor(it.x - 5, it.z)) < 1.6 }.minByOrNull { hypot(it.x - c.x, it.z - c.z) } ?: continue
                    return Spot(t.x, t.z)
                }
                null
            }
            "cave", "firecave", "crystal", "fall" -> {
                val c = caveOf(id); val l = c.built.line
                when (id) {
                    // (the camera stands on the way, the crystals by the wall before it)
                    "crystal" -> c.built.placed.rocks.filter { it.crystal }.maxByOrNull { r -> val i = c.place(r.x, r.z, 6.0); if (i < 0 || !c.roofed(i)) -1.0 else r.r }?.let { Spot(it.x, it.z) }
                    "fall" -> c.built.placed.falls.firstOrNull()?.let { Spot(it.x, it.z, atan2(-it.dx, -it.dz)) }
                    else -> Spot(l.x[c.built.first], l.z[c.built.first])
                }
            }
            "lake" -> Wilds.ponds.filter { it.reach < 100 && Wilds.kind(it.x, it.z) != Wilds.HIGHLAND }.maxByOrNull { it.reach }?.let { Spot(it.x, it.z) }
            "deep" -> Wilds.ponds.filter { it.reach < 100 }.minByOrNull { it.reach }?.let { Spot(it.x, it.z) }
            "volcano" -> Spot(Volcano.X, Volcano.Z)
            "lava" -> Volcano.course.let { it[it.size / 6] }.let { Spot(it.first, it.second) }
            "dunes" -> land(StartPlace.DUNES); "gorge" -> land(StartPlace.GORGE); "canyon" -> land(StartPlace.CANYON)
            // (over the tree line's snow)
            "mountain" -> (0 until 60).map { Starts.pick(StartPlace.MOUNTAIN, -1, kotlin.random.Random(40 + it)) }.maxBy { Wilds.land(it.x, it.z) }.let { Spot(it.x, it.z, it.heading) }
            "highland" -> land(StartPlace.HIGHLAND); "dusk" -> land(StartPlace.DUSK)
            else -> null
        }
    }
    private fun land3(k: Int): Spot? { val x = (hash(k, 3, 901) - .5) * Wilds.SIZE; val z = (hash(k, 5, 902) - .5) * Wilds.SIZE; return if (Wilds.kind(x, z).let { it == Wilds.GORGE || it == Wilds.CANYON } && Wilds.free(x, z)) Spot(x, z) else null }
    /** The cave an element is shown in: the longest, the one with the volcano's stream, one with water over its mouth. */
    fun caveOf(id: String): WildCave = when (id) {
        "firecave" -> Wilds.caves.filter { Wilds.kind(it.x, it.z) == Wilds.VOLCANIC }.maxBy { it.len }
        "crystal" -> Wilds.caves.filter { Wilds.kind(it.x, it.z) == Wilds.MOUNTAIN || Wilds.kind(it.x, it.z) == Wilds.HIGHLAND }.maxBy { it.len }
        "fall" -> Wilds.caves.filter { it.number % 2 == 0 && Wilds.kind(it.x, it.z) != Wilds.VOLCANIC }.maxBy { it.len }
        else -> Wilds.caves.filter { it.number % 2 == 1 && Wilds.kind(it.x, it.z) != Wilds.VOLCANIC }.maxBy { it.len }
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


}
