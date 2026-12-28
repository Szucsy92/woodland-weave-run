/*
 * Woodland Weave Run - world/CourseSpec.kt
 * What a course IS: plain data. A course is a list of knots (the line in space), the features laid along it, the shape of the country round it and
 * its look. Everything else (the ground, the caves, the bridges, the loops, the collision, the trees, the light) is made from this by the shared
 * systems of this package, the same way for every course. Positions of features are given in KNOT numbers (3.5 = half way from knot 3 to
 * knot 4), so a feature stays on its corner when a knot is moved.
 */
package com.woodlandweave.run.world

/** What carries the orb on a stretch of the line. */
enum class Way {
    /** The ground itself: the terrain is brought to the line. */
    GROUND,
    /** A cave: the ground is dug down to the line, and a vault and the mountain go over it. */
    CAVE,
    /** A rock deck over a drop (a bridge, a ledge, the upper level). The ground under it is left alone. */
    DECK,
    /** Nothing: a jump. The ground under it is left alone. */
    AIR,
    /** A guided ribbon the orb holds on to whichever way is up (a loop, a corkscrew, a wall). */
    RIBBON,
    /** A glass pipe the orb may roll round in, all the way. */
    PIPE,
}

/** A point the line is drawn towards (a cubic B-spline: smooth in its direction and its curvature): x, z on the map, height, half width (0: the course's). */
class Knot(val x: Double, val z: Double, val y: Double, val half: Double = 0.0)

/** From knot [from] to knot [to] the way is [way]. */
class Stretch(val from: Double, val to: Double, val way: Way)

/** A cave: half width and height of its middle size (m); both breathe along it by [vary] (halls and narrows); openings in the roof at the knot numbers [holes]. */
class CaveSpec(val from: Double, val to: Double, val half: Double, val high: Double, val vary: Double = 0.30, val holes: List<Double> = emptyList(), val cover: Double = 14.0)

/**
 * A hill to fly from; its crest at [at]: the ground rises [rise] m over [run] m up to it. Across, it is centred [lane] m right of the line and [half] m wide each way (0: the full width).
 * [tilt] (8.0.5): it leans, its right edge higher by this share of the rise and its left edge lower by as much (less than 0: the other way round); who takes it on the high side flies farther, and all are thrown a little to the low one.
 */
class KickSpec(val at: Double, val rise: Double, val run: Double, val lane: Double = 0.0, val half: Double = 0.0, val tilt: Double = 0.0)

/**
 * A leap: at knot [at] the ground rises [rise] m over [run] m to a lip and is gone for [gap] m; beyond, the way goes on [drop] m lower than the line and comes back to it within a
 * couple of hundred metres. A ravine [depth] m deep, reaching [reach] m to each side, is cut under it (depth 0: none). In a cave it is a pit from wall to wall.
 */
class JumpSpec(
    val at: Double, val gap: Double, val rise: Double = 4.5, val run: Double = 28.0, val drop: Double = 5.0, val depth: Double = 50.0, val reach: Double = 120.0,
    /** What stands at the bottom of the ravine, and how deep (m). (Lava also stands in every chasm of a course whose lava is [LavaSpec.everywhere].) */
    val flood: Flood = Flood.NONE, val deep: Double = 0.0,
)
enum class Flood { NONE, WATER, LAVA }

/** A ravine across the line from knot [from] to knot [to] (a bridge or a ribbon goes over it): [depth] m deep, reaching [reach] m to each side. */
class RavineSpec(val from: Double, val to: Double, val depth: Double, val reach: Double)

/** A full loop at [at] (the line should be straight and level there): its radius, and how far the way out lies beside the way in (m). */
class LoopSpec(val at: Double, val radius: Double, val shift: Double = 17.0, val half: Double = 7.0)

/** The ribbon turns [turns] whole times about its own line between the two knots. */
class RollSpec(val from: Double, val to: Double, val turns: Double = 1.0)

/** The walls stand close and steep from [from] to [to]: the banks rise to the country within [shoulder] m (a canyon), or slowly (a wide valley). */
class ShoulderSpec(val from: Double, val to: Double, val shoulder: Double)

/** A lake round (x, z): its radius, the height of its water and how deep it is. */
class LakeSpec(val x: Double, val z: Double, val radius: Double, val level: Double, val depth: Double)

/** Land added to (or taken from, height < 0) the country: a massif, a peak, a hollow. */
class LandSpec(val x: Double, val z: Double, val radius: Double, val height: Double, val sharp: Double = 1.0)

/** The mouth of a volcano round (x, z): how wide it is and how high the lava stands in it. */
class CraterSpec(val x: Double, val z: Double, val radius: Double, val level: Double)

/** A river of lava through [points] (x, z), [half] m to each side: it starts at the height [level] (where it comes from) and runs down, no lower than [end] (where it goes). */
class RiverSpec(val points: List<Pair<Double, Double>>, val half: Double, val level: Double, val end: Double)

/** A stream of lava in a cave: it breaks out of the wall at knot [from], runs beside the way ([side] 1 right, -1 left) and falls into the pit at knot [to] ([shaft]: into a shaft of its own, dug there). */
class StreamSpec(val from: Double, val to: Double, val side: Int, val shaft: Boolean = false)

/** The lava of a course (world/Lava.kt): the craters, what runs out of them, the streams in the caves; and lava stands in every chasm of its leaps and bridges, up to [fill] m deep. */
class LavaSpec(val craters: List<CraterSpec>, val rivers: List<RiverSpec> = emptyList(), val streams: List<StreamSpec> = emptyList(), val fill: Double = 9.0, val everywhere: Boolean = true)

enum class Level { HIGH, LOW, COVERED }

/** A way that leaves the line at knot [from] and joins it again at knot [to]: its own knots, half width and stretches (its knots count from 0 = the first of [knots]). */
class BranchSpec(
    val name: String, val from: Double, val to: Double, val level: Level, val knots: List<Knot>, val half: Double,
    val stretches: List<Stretch> = emptyList(), val caves: List<CaveSpec> = emptyList(), val kicks: List<KickSpec> = emptyList(), val shoulders: List<ShoulderSpec> = emptyList(),
)

/** The country round the line: how much it rolls away from it (m) and how fine, how craggy (0 round hills, 1 ridges), how it climbs to the rim of the map. */
class CountrySpec(val relief: Double, val scale: Double, val crag: Double, val rim: Double, val shoulder: Double = 26.0, val seed: Int = 1)

/**
 * How a course looks. Colours are sRGB hex. [soil] is the texture of its ground; fog starts at [fogNear] m and is full at [fogFar] m (less in a cave); [trees] is
 * the share of the lattice with a tree beside the way and [treesOn] on it; snow lies above [snow] m.
 */
class LookSpec(
    val soil: String, val ground: Int, val growth: Int, val path: Int, val rock: Int, val rockDark: Int,
    val sky: Int, val horizon: Int, val fogNear: Double, val fogFar: Double, val sun: Int = 0xfff0d8, val crystal: Int = 0x8f5bff,
    /** What the light finds in the leaves of its trees. */
    val leaf: Int = 0x5f8a3a,
    /** The hour that brings its colours out (0 night, .25 dawn, .5 noon, .75 dusk): the course is raced at it, and in the running modes it is that of its land (7.8.0). Only "Auto" goes by the clock instead. */
    val hour: Double,
    val trees: Double = 0.2, val treesOn: Double = 0.0, val snow: Double = 1e9, val boulders: Double = 0.5, val soilScale: Double = 5.0,
)

/**
 * A passage in the rock from one stage of a race into the next (8.2.0, world/Infinity.kt): number [no], a cave from knot [from] to knot [to], in the middle of which ([mid]) the one stage is left and the next is entered.
 * It is there in both worlds, at the same place in space and the same to the stone; [with]: how it looks on the other side of its middle.
 */
class PassSpec(val no: Int, val from: Double, val mid: Double, val to: Double, val with: LookSpec)

/** A black hole that hangs beside the way at knot [at], [side] m right of it and [up] m over it, [radius] m big (a sight: nobody goes through it). */
class HoleSpec(val at: Double, val side: Double, val up: Double, val radius: Double)

class CourseSpec(
    val id: String, val name: String, val line: String,
    /** A ring raced in laps, or a run from a start to a finish. */
    val closed: Boolean, val laps: Int,
    val half: Double, val knots: List<Knot>,
    val country: CountrySpec, val look: LookSpec,
    val stretches: List<Stretch> = emptyList(), val caves: List<CaveSpec> = emptyList(), val kicks: List<KickSpec> = emptyList(),
    val jumps: List<JumpSpec> = emptyList(), val ravines: List<RavineSpec> = emptyList(), val loops: List<LoopSpec> = emptyList(), val rolls: List<RollSpec> = emptyList(),
    val shoulders: List<ShoulderSpec> = emptyList(), val lakes: List<LakeSpec> = emptyList(), val lands: List<LandSpec> = emptyList(),
    val branches: List<BranchSpec> = emptyList(),
    /** Waterfalls across the way (knot numbers): sheets of water the orb goes through. */
    val falls: List<Double> = emptyList(),
    val lava: LavaSpec? = null,
    /** How strongly the corners are banked (1 as the speed asks). */
    val bank: Double = 0.7,
    /** What the card says is on it. */
    val tags: List<String> = emptyList(),
    /** Its one great leap (the knot of the lip), where the Action camera makes its scene; not said: the widest and deepest of its [jumps]. */
    private val great: Double = Double.NaN,
    /** How long it is (m; a lap, or from the start to the finish), so that its card can say it without building it (CourseWorldTest compares). */
    val metres: Int = 0,
    /** How far (m) behind its crest a hill of this country falls away again ([kicks], world/Line.kt, Kick.lee): long and soft in the dunes, short and steep where it is rock. */
    val lee: Double = 5.0,
    /** The lands it goes through, one after the other (none: it is one land all the way, that of [look] and [country]). */
    val regions: List<RegionSpec> = emptyList(),
    /** Nothing made by hand on it (8.1.0): no violet edge, no lights beside the way, no signs; only the lines at its start and its finish. */
    val wild: Boolean = false,
    /** It is made of other courses, raced one after the other as one (8.1.0): their numbers in the catalogue (sim/Race.kt, RaceTrack). */
    val legs: List<Int> = emptyList(),
    /** The leaps (their knots) the look before the race shows, and what is written under each; none said: the finest three things of the course (sim/CourseTour.kt). */
    val show: List<Pair<Double, String>> = emptyList(),
    /** It is a stage of a longer race: the passages it is come into and left by (none: it begins at the start line, it ends at the finish), and how far along its line (m) it begins to count. */
    val into: PassSpec? = null, val out: PassSpec? = null, val counts: Double = 0.0,
    val hole: HoleSpec? = null,
    /** Under what its best times are written down: another name when the way has become another one. */
    val book: String = id,
) {
    /** How it is raced, in words. */
    val goes: String get() = if (legs.isNotEmpty()) "${legs.size} stages" else if (laps > 1) "$laps laps" else "one long run"
    val greatLeap: Double get() = if (!great.isNaN()) great else jumps.maxByOrNull { it.gap + it.drop }?.at ?: Double.NaN
}
