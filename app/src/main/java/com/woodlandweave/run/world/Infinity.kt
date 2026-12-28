/*
 * Woodland Weave Run - world/Infinity.kt
 * Infinity (8.2.0): the eight courses as ONE way, from a start to a finish. Every course is cut open where nothing is on it and turned and moved so that it goes on where the one before it ends; between two of them lies
 * a passage in the rock. The passage stands in both worlds, at the same place in space and the same to the stone (PassSpec), so in the middle of it, where neither of its mouths can be seen, the one world
 * takes the other's place and nobody notices: whoever rides there, the camera and the other orbs stay exactly where they are (sim/Race.kt). Only data and how it is put together; InfinityTest rides it.
 */
package com.woodlandweave.run.world

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

object Infinity {
    /** What the stages share: the seed of all that is made by chance on them (a passage has to be the same on both sides). */
    private const val SEED = 811
    /** The way out of a course and into the next bends off it over so many points of so many metres; a passage has [ROCK] points of its own, its cave goes from the one number to the other. */
    private const val LEAD = 3; private const val STEP = 40.0
    private const val ROCK = 10; private const val MOUTH = 1.5; private const val MIDDLE = 4.5
    private const val WIDE = 13.0; private const val HIGH = 15.0

    /** A stage: its course, the knots of it that are ridden, which way (deg a point) the way bends into it and out of it, how much lower it lies than on its own, and how the passage behind it bends. */
    private class Part(val course: CourseSpec, val from: Int, val to: Int, val into: Double, val out: Double, val lower: Double, val bend: Double, val counts: Double, val metres: Int, val hole: HoleSpec? = null)
    private class Pose(val x: Double, val z: Double, val h: Double) { fun on(step: Double, deg: Double): Pose { val a = h + deg * PI / 360; return Pose(x + step * cos(a), z + step * sin(a), h + deg * PI / 180) } }

    fun stages(forest: CourseSpec, waves: CourseSpec, gorge: CourseSpec, canyon: CourseSpec, ascent: CourseSpec, mountains: CourseSpec, volcano: CourseSpec, coaster: CourseSpec): List<CourseSpec> {
        val parts = listOf(
            Part(forest, 0, 17, 0.0, -21.0, 0.0, -20.0, 46.0, 2292),
            Part(waves, 1, 30, -21.0, -21.0, 0.0, -20.0, 177.65, 2753),
            Part(gorge, 1, 19, -21.0, -21.0, 0.0, -20.0, 177.63, 2607),
            Part(canyon, 1, canyon.knots.size - 2, -21.0, -21.0, 0.0, -20.0, 177.7, 3799),
            Part(ascent, 0, 46, 21.0, 21.0, 0.0, 22.0, 177.71, 5450),
            Part(mountains, 0, 46, 21.0, -21.0, 50.0, -20.0, 178.52, 6350),
            Part(volcano, 1, 35, -21.0, -21.0, 0.0, -20.0, 178.09, 3942),
            Part(coaster, 1, 45, 21.0, 0.0, 0.0, 0.0, 177.63, 5079, HoleSpec(25.2, 240.0, 105.0, 27.0)))
        val out = ArrayList<CourseSpec>(); var rock: List<Knot> = emptyList(); var end = Pose(0.0, 0.0, 0.0); var y0 = 0.0
        for ((k, p) in parts.withIndex()) {
            val c = p.course; val n = c.knots.size; fun kn(i: Int) = c.knots[((i % n) + n) % n]
            fun way(i: Int): Double { val a = if (c.closed || i > 0) kn(i - 1) else kn(i); val b = if (c.closed || i < n - 1) kn(i + 1) else kn(i); return atan2(b.z - a.z, b.x - a.x) }
            // in: on from the passage, in a bend, to the course's first point
            val pre = ArrayList<Knot>(rock); var turn = 0.0; var mx = 0.0; var mz = 0.0; val first = kn(p.from); val yIn = first.y - p.lower
            if (k > 0) { var q = end; for (i in 1..LEAD) { q = q.on(STEP, p.into); pre += Knot(q.x, q.z, mix(y0, yIn, (ROCK + i - .5) / (ROCK + 2 * LEAD))) }; q = q.on(STEP, 0.0); turn = q.h - way(p.from); mx = q.x - (first.x * cos(turn) - first.z * sin(turn)); mz = q.z - (first.x * sin(turn) + first.z * cos(turn)) }
            val ct = cos(turn); val st = sin(turn); fun gx(x: Double, z: Double) = x * ct - z * st + mx
            fun gz(x: Double, z: Double) = x * st + z * ct + mz
            fun move(q: Knot) = Knot(gx(q.x, q.z), gz(q.x, q.z), q.y - p.lower, q.half)
            val knots = ArrayList(pre); for (i in p.from..p.to) knots += move(kn(i))
            // out: a bend away from it, and the passage to the next
            val last = knots.last(); val next = parts.getOrNull(k + 1); val passAt = knots.size + LEAD
            if (next != null) {
                val yOut = last.y; val yNext = next.course.knots[next.from].y - next.lower; var q = Pose(last.x, last.z, way(p.to) + turn); val all = ROCK + 2.0 * LEAD
                for (i in 1..LEAD) { q = q.on(STEP, p.out); knots += Knot(q.x, q.z, mix(yOut, yNext, (i - .5) / all)) }
                val r = ArrayList<Knot>(); for (i in 0 until ROCK) { q = q.on(STEP, if (i in 1 until ROCK - 1) p.bend else 0.0); r += Knot(q.x, q.z, mix(yOut, yNext, (LEAD + i + .5) / all), WIDE) }
                knots += r; rock = r; end = q; y0 = yOut
            }
            // its features, by their knots
            val by = pre.size - p.from; fun u(a: Double) = a + by
            fun on(a: Double, b: Double = a) = a >= p.from && b <= p.to + .5
            fun pass(no: Int, at: Int, with: CourseSpec) = PassSpec(no, at + MOUTH, at + MIDDLE, at + ROCK - 1 - MOUTH, with.look)
            val into = if (k > 0) pass(k - 1, 0, parts[k - 1].course) else null; val leave = if (next != null) pass(k, passAt, next.course) else null; val l = c.look
            out += CourseSpec(
                c.id, c.name, c.line, closed = false, laps = 1, half = c.half, knots = knots,
                country = c.country.let { CountrySpec(it.relief, it.scale, it.crag, it.rim, it.shoulder, SEED) },
                look = LookSpec(l.soil, l.ground, l.growth, l.path, l.rock, l.rockDark, l.sky, l.horizon, l.fogNear, l.fogFar, l.sun, l.crystal, l.leaf, l.hour, l.trees, l.treesOn, l.snow - p.lower, l.boulders, l.soilScale),
                stretches = c.stretches.filter { on(it.from, it.to) }.map { Stretch(u(it.from), u(it.to), it.way) },
                caves = c.caves.filter { on(it.from, it.to) }.map { CaveSpec(u(it.from), u(it.to), it.half, it.high, it.vary, it.holes.map { h -> u(h) }, it.cover) } + listOfNotNull(into, leave).map { CaveSpec(it.from, it.to, WIDE, HIGH, .22, emptyList(), 16.0) },
                kicks = c.kicks.filter { on(it.at) }.map { KickSpec(u(it.at), it.rise, it.run, it.lane, it.half, it.tilt) },
                jumps = c.jumps.filter { on(it.at) }.map { JumpSpec(u(it.at), it.gap, it.rise, it.run, it.drop, it.depth, it.reach, it.flood, it.deep) },
                ravines = c.ravines.filter { on(it.from, it.to) }.map { RavineSpec(u(it.from), u(it.to), it.depth, it.reach) },
                loops = c.loops.filter { on(it.at) }.map { LoopSpec(u(it.at), it.radius, it.shift, it.half) }, rolls = c.rolls.filter { on(it.from, it.to) }.map { RollSpec(u(it.from), u(it.to), it.turns) },
                shoulders = c.shoulders.map { ShoulderSpec(u(it.from), u(it.to), it.shoulder) },
                lakes = c.lakes.map { LakeSpec(gx(it.x, it.z), gz(it.x, it.z), it.radius, it.level - p.lower, it.depth) }, lands = c.lands.map { LandSpec(gx(it.x, it.z), gz(it.x, it.z), it.radius, it.height, it.sharp) },
                branches = c.branches.filter { on(it.from, it.to) }.map { BranchSpec(it.name, u(it.from), u(it.to), it.level, it.knots.map(::move), it.half, it.stretches, it.caves, it.kicks, it.shoulders) },
                falls = c.falls.filter { on(it) }.map { u(it) },
                lava = c.lava?.let { v -> LavaSpec(v.craters.map { CraterSpec(gx(it.x, it.z), gz(it.x, it.z), it.radius, it.level - p.lower) }, v.rivers.map { r -> RiverSpec(r.points.map { gx(it.first, it.second) to gz(it.first, it.second) }, r.half, r.level - p.lower, r.end - p.lower) },
                    v.streams.filter { on(it.from, it.to) }.map { StreamSpec(u(it.from), u(it.to), it.side, it.shaft) }, v.fill, v.everywhere) },
                bank = c.bank, tags = c.tags, great = c.greatLeap.let { if (it.isNaN()) it else u(it) }, metres = p.metres, lee = c.lee, into = into, out = leave, counts = p.counts, hole = p.hole?.let { HoleSpec(u(it.at), it.side, it.up, it.radius) })
        }
        return out
    }
}
