/*
 * Woodland Weave Run - world/CourseCatalog.kt
 * The eight courses: only data (see CourseSpec). To make a new one, add a spec here; nothing else has to know about it. CourseWorldTest rides
 * every one of them from start to finish and checks that the ground is whole, so a bad line shows up there and not on the phone.
 */
package com.woodlandweave.run.world

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

object CourseCatalog {
    private fun k(x: Double, z: Double, y: Double, half: Double = 0.0) = Knot(x, z, y, half)
    /** Heights between given ones, by knot number (straight in between; the spline rounds them). */
    private fun heights(vararg p: Pair<Double, Double>): (Double) -> Double = { u ->
        val i = p.indexOfLast { it.first <= u }.coerceIn(0, p.size - 2)
        mix(p[i].second, p[i + 1].second, ((u - p[i].first) / (p[i + 1].first - p[i].first)).coerceIn(0.0, 1.0))
    }
    /** A closed ring of [n] knots, r(angle) round the origin. */
    private fun ring(n: Int, y: (Double) -> Double, r: (Double) -> Double) = List(n) { val a = 2 * PI * it / n; k(r(a) * cos(a), r(a) * sin(a), y(it.toDouble())) }
    /** A closed polygon with its corners rounded: knots every [step] m or so along its sides. */
    private fun rounded(step: Double, y: (Double) -> Double, vararg c: Pair<Double, Double>): List<Knot> {
        val out = ArrayList<Pair<Double, Double>>()
        for (i in c.indices) { val a = c[i]; val b = c[(i + 1) % c.size]; val m = max(2, (hypot(b.first - a.first, b.second - a.second) / step).roundToInt()); for (j in 0 until m) { val t = (j + 0.5) / m; out += mix(a.first, b.first, t) to mix(a.second, b.second, t) } }
        return out.mapIndexed { i, p -> k(p.first, p.second, y(i.toDouble())) }
    }

    // ───────── 1: a round through the old wood ─────────
    private val forest = CourseSpec(
        "forest", "Forest Loop", "Rolling woodland, a hollow hill and a high way over the ridge.", closed = true, laps = 3, half = 17.0,
        knots = ring(18, heights(0.0 to 10.0, 2.0 to 12.0, 4.0 to 34.0, 5.5 to 36.0, 7.0 to 14.0, 9.0 to 20.0, 11.0 to 42.0, 12.5 to 40.0, 14.0 to 16.0, 16.0 to 8.0, 18.0 to 10.0)) { a -> 330.0 * (1 + 0.17 * sin(2 * a + 0.6) + 0.10 * sin(3 * a + 2.1) + 0.045 * sin(5 * a + 4.0)) },
        country = CountrySpec(26.0, 150.0, 0.12, 60.0, 30.0, 11),
        look = LookSpec("soil_forest", 0x4a4433, 0x3f5b2c, 0x5e5140, 0x6d6f68, 0x34382f, 0x7fb0cf, 0xa9c4b4, 110.0, 620.0, crystal = 0x6bffb0, leaf = 0x5c9440, hour = 0.30, trees = 0.42, treesOn = 0.05, boulders = 0.4),
        caves = listOf(CaveSpec(9.7, 12.4, 15.0, 15.0, 0.30, listOf(11.1), 13.0)),
        kicks = listOf(KickSpec(2.6, 3.8, 23.0, -8.0, 6.5), KickSpec(6.2, 4.6, 25.0), KickSpec(13.6, 4.1, 23.0, 8.0, 6.5), KickSpec(15.6, 3.8, 23.0), KickSpec(4.35, 4.3, 25.0, 7.1, 9.2), KickSpec(8.2, 2.7, 26.0, tilt = -0.95)),
        shoulders = listOf(ShoulderSpec(7.4, 9.2, 15.0)),
        branches = listOf(BranchSpec("The ridge", 3.2, 6.6, Level.HIGH, half = 8.0,
            knots = listOf(k(85.0, 262.0, 38.0), k(20.0, 238.0, 53.0), k(-55.0, 228.0, 58.0), k(-125.0, 214.0, 42.0)), kicks = listOf(KickSpec(2.6, 2.9, 17.6)))),
        tags = listOf("hollow hill", "high way", "jumps"), great = 6.2, metres = 2119, lee = 8.0)

    // ───────── 2: the dunes ─────────
    private val waves = CourseSpec(
        "waves", "Wave Hopper", "Crest after crest of open ground: carry your speed and fly.", closed = true, laps = 3, half = 18.0,
        knots = ring(32, { u -> 24.0 + (if (u < 1.6 || u > 30.4) 0.0 else 1.0) * (8.5 * sin(u * PI + PI / 2) + 7.0 * sin(u * 2 * PI / 16)) }) { a -> 345.0 * (1 + 0.12 * sin(4 * a + 0.9) + 0.17 * sin(2 * a + 2.4)) },
        country = CountrySpec(17.0, 95.0, 0.0, 46.0, 42.0, 23),
        look = LookSpec("soil_dune", 0xa8885a, 0x7e8a52, 0xb99a69, 0xa07a55, 0x5b4636, 0x5fb4d8, 0xe9d3a8, 170.0, 900.0, sun = 0xffe2b0, crystal = 0x5fe0ff, leaf = 0x8f9a48, hour = 0.67, trees = 0.07, treesOn = 0.0, boulders = 0.35, soilScale = 7.0),
        kicks = listOf(KickSpec(4.0, 4.3, 28.0), KickSpec(10.0, 4.9, 28.0, -7.0, 8.0), KickSpec(14.0, 4.3, 28.0), KickSpec(20.0, 4.9, 28.0, 7.0, 8.0), KickSpec(26.0, 4.6, 28.0), KickSpec(7.2, 2.7, 28.0, tilt = -0.95), KickSpec(28.95, 4.6, 28.0, -7.6, 9.7)),
        jumps = listOf(JumpSpec(16.05, 42.0, 5.8, 30.0, 3.6, 26.0, 100.0)),
        branches = listOf(BranchSpec("The rock bridge", 15.0, 17.6, Level.HIGH, half = 6.5, knots = listOf(k(-372.0, 30.0, 25.0), k(-358.0, -2.0, 31.0), k(-352.0, -42.0, 33.0), k(-350.0, -82.0, 30.0)), stretches = listOf(Stretch(0.55, 2.55, Way.DECK)))),
        bank = 0.9, tags = listOf("32 crests", "canyon leap", "rock bridge"), metres = 2317, lee = 11.0)

    // ───────── 3: the gorge ─────────
    private val gorge = CourseSpec(
        "gorge", "Gorge Run", "Down between red walls, through the cave and over the bridge.", closed = true, laps = 3, half = 14.0,
        knots = ring(20, heights(0.0 to 40.0, 2.0 to 38.0, 5.0 to 12.0, 8.0 to 4.0, 11.0 to 6.0, 13.0 to 20.0, 15.0 to 38.0, 17.0 to 46.0, 20.0 to 40.0)) { a -> 335.0 * (1 + 0.17 * sin(3 * a + 0.4) + 0.10 * sin(2 * a + 1.3)) },
        country = CountrySpec(34.0, 120.0, 0.55, 70.0, 26.0, 37),
        look = LookSpec("soil_clay", 0x8a4a30, 0x7d6a3a, 0x9c5a3a, 0x9a5236, 0x4a241c, 0x6aa7d6, 0xe3b79a, 120.0, 700.0, sun = 0xffd8a8, crystal = 0xff8a4a, leaf = 0xa8803a, hour = 0.70, trees = 0.10, boulders = 0.75, soilScale = 6.0),
        shoulders = listOf(ShoulderSpec(3.0, 7.6, 11.0), ShoulderSpec(10.6, 13.6, 10.0)),
        lands = listOf(LandSpec(-70.0, 330.0, 190.0, 46.0), LandSpec(-330.0, 40.0, 180.0, 44.0), LandSpec(-60.0, -300.0, 190.0, 40.0)),
        caves = listOf(CaveSpec(7.9, 10.3, 13.0, 16.0, 0.38, listOf(9.1), 14.0)),
        ravines = listOf(RavineSpec(15.75, 16.45, 38.0, 170.0)), stretches = listOf(Stretch(15.75, 16.45, Way.DECK)),
        kicks = listOf(KickSpec(2.5, 4.3, 25.0), KickSpec(6.4, 3.8, 21.0, 6.0, 6.0), KickSpec(14.0, 4.3, 25.0), KickSpec(18.2, 4.3, 25.0), KickSpec(4.35, 2.5, 25.0, tilt = 0.95), KickSpec(11.6, 2.7, 25.0, tilt = -0.95)),
        falls = listOf(7.74, 9.1),
        branches = listOf(BranchSpec("The upper ledge", 10.7, 15.1, Level.HIGH, half = 6.5,
            knots = listOf(k(-272.0, -92.0, 18.0), k(-234.0, -146.0, 34.0), k(-190.0, -202.0, 45.0), k(-134.0, -256.0, 51.0), k(-68.0, -302.0, 48.0)), kicks = listOf(KickSpec(3.4, 2.6, 15.4)))),
        bank = 0.8, tags = listOf("red gorge", "cave", "bridge", "falls"), great = 18.2, metres = 2179, lee = 5.0)

    // ───────── 4: the great canyon and the lake ─────────
    private val canyon = CourseSpec(
        "canyon", "Canyon Run", "Canyon, cavern and leaps, then under the lake in a glass pipe.", closed = true, laps = 2, half = 16.0,
        knots = rounded(118.0, heights(0.0 to 22.0, 2.0 to 20.0, 5.0 to 8.0, 8.0 to 6.0, 10.0 to 22.0, 11.0 to 25.0, 12.0 to 13.0, 13.0 to -25.0, 14.0 to -26.0, 15.0 to -26.0, 16.0 to 17.0, 17.0 to 25.0, 20.0 to 40.0, 23.0 to 34.0, 25.0 to 24.0, 28.0 to 22.0),
            -640.0 to -180.0, -90.0 to -430.0, 640.0 to -330.0, 660.0 to 260.0, 20.0 to 330.0, -500.0 to 330.0),
        country = CountrySpec(36.0, 170.0, 0.42, 70.0, 28.0, 53),
        look = LookSpec("soil_canyon", 0x93582f, 0x6d7440, 0xa86a3e, 0xb06a40, 0x552c1e, 0x4f9fe0, 0xf0cfa0, 150.0, 850.0, sun = 0xffe0b4, crystal = 0x4fd0ff, leaf = 0x7f9440, hour = 0.56, trees = 0.12, treesOn = 0.0, boulders = 0.6, soilScale = 6.5),
        shoulders = listOf(ShoulderSpec(3.2, 7.4, 11.0), ShoulderSpec(20.6, 23.4, 14.0)),
        lands = listOf(LandSpec(-260.0, -300.0, 210.0, 40.0), LandSpec(180.0, -470.0, 210.0, 46.0), LandSpec(-250.0, 390.0, 220.0, 34.0)),
        lakes = listOf(LakeSpec(650.0, 45.0, 200.0, 9.0, 44.0)), stretches = listOf(Stretch(11.85, 16.05, Way.PIPE), Stretch(24.10, 24.75, Way.DECK)),
        jumps = listOf(JumpSpec(18.35, 59.0, 6.7, 34.0, 6.0, 36.0, 130.0)), ravines = listOf(RavineSpec(24.10, 24.75, 36.0, 160.0)),
        caves = listOf(CaveSpec(7.2, 9.4, 15.0, 18.0, 0.36, listOf(8.35), 15.0)),
        kicks = listOf(KickSpec(2.4, 4.3, 25.0), KickSpec(21.8, 4.3, 25.0), KickSpec(26.2, 4.6, 25.0), KickSpec(5.95, 4.6, 27.0, 6.7, 8.6), KickSpec(10.1, 2.7, 26.0, tilt = -0.95), KickSpec(16.85, 4.3, 26.0, -6.7, 8.6)),
        falls = listOf(7.06, 8.35),
        bank = 0.8, tags = listOf("glass pipe", "cavern", "leaps", "bridge"), metres = 3463, lee = 5.0)

    // ───────── 5: from the summit down ─────────
    /** A spiral round the mountain: [turns] times, from r0 to r1, its radius wavering. */
    private fun spiral(n: Int, turns: Double, r0: Double, r1: Double, wave: Double, start: Double, y: (Double) -> Double) = List(n) {
        // (even steps along it: the angle goes with the root, the radius with it)
        val t = it / (n - 1.0); val q = (-r0 + kotlin.math.sqrt(r0 * r0 + t * (r1 * r1 - r0 * r0))) / (r1 - r0)
        val f = if (r1 == r0) t else q; val a = start + 2 * PI * turns * f; val r = mix(r0, r1, f) * (1 + wave * sin(5 * a) * ramp(0.0, 0.15, t) + wave * 0.7 * sin(3 * a + 1.0) * ramp(0.0, 0.15, t))
        k(r * cos(a), r * sin(a), y(it.toDouble()))
    }
    private val mountains = CourseSpec(
        "mountains", "Mountains", "From the summit to the valley: ledges, leaps and long falls.", closed = false, laps = 1, half = 12.0,
        knots = spiral(47, 2.35, 125.0, 640.0, 0.05, 0.3, heights(0.0 to 430.0, 3.0 to 424.0, 6.0 to 392.0, 8.0 to 384.0, 10.0 to 352.0, 12.0 to 344.0, 15.0 to 300.0, 18.0 to 290.0, 20.0 to 252.0, 23.0 to 240.0, 26.0 to 196.0, 29.0 to 186.0, 31.0 to 150.0, 34.0 to 138.0, 37.0 to 92.0, 40.0 to 76.0, 43.0 to 34.0, 46.0 to 24.0)),
        country = CountrySpec(46.0, 130.0, 0.85, 30.0, 17.0, 71),
        look = LookSpec("soil_alpine", 0x6b6a5e, 0x4d6436, 0x7a7466, 0x7f848a, 0x3a3f47, 0x3f86d6, 0xc4dbee, 260.0, 1250.0, sun = 0xfff6e8, crystal = 0x7fd8ff, leaf = 0x3f7048, hour = 0.47, trees = 0.30, snow = 262.0, boulders = 0.7, soilScale = 6.0),
        lands = listOf(LandSpec(0.0, 0.0, 170.0, 120.0, 1.3)),
        caves = listOf(CaveSpec(13.2, 15.4, 12.0, 15.0, 0.30, listOf(14.4), 16.0), CaveSpec(32.0, 34.2, 12.5, 16.0, 0.34, emptyList(), 16.0)),
        jumps = listOf(JumpSpec(6.35, 50.0, 5.8, 32.0, 9.6, 60.0, 80.0), JumpSpec(20.60, 62.0, 6.7, 34.0, 14.4, 70.0, 110.0), JumpSpec(37.60, 67.0, 7.2, 37.0, 16.8, 66.0, 130.0), JumpSpec(41.70, 64.0, 7.2, 37.0, 12.0, 46.0, 130.0)),
        ravines = listOf(RavineSpec(17.10, 17.90, 80.0, 110.0), RavineSpec(27.20, 28.10, 85.0, 130.0)),
        stretches = listOf(Stretch(17.10, 17.90, Way.DECK), Stretch(27.20, 28.10, Way.DECK)),
        kicks = listOf(KickSpec(11.2, 4.1, 25.0), KickSpec(25.0, 4.3, 28.0), KickSpec(30.2, 4.3, 28.0), KickSpec(3.9, 2.7, 26.0, tilt = -0.95), KickSpec(8.4, 4.3, 26.0, -4.5, 6.0), KickSpec(15.95, 2.5, 25.0, tilt = -0.95), KickSpec(22.4, 2.7, 26.0, tilt = 0.95), KickSpec(35.4, 2.7, 26.0, tilt = -0.95)),
        shoulders = listOf(ShoulderSpec(0.0, 6.0, 12.0)),
        falls = listOf(14.4, 31.88),
        bank = 0.9, tags = listOf("430 m down", "great leaps", "bridges", "snow"), metres = 5604, lee = 6.0)

    // ───────── 6: out of the deep ─────────
    private val ascent = CourseSpec(
        "ascent", "Underground Ascent", "Out of the deep: cave upon cave, up the mountain to the light.", closed = false, laps = 1, half = 13.0,
        knots = run {
            val y = heights(0.0 to 0.0, 4.0 to 6.0, 8.0 to 30.0, 11.0 to 48.0, 14.0 to 66.0, 18.0 to 92.0, 21.0 to 118.0, 25.0 to 142.0, 28.0 to 172.0, 32.0 to 200.0, 35.0 to 232.0, 39.0 to 262.0, 42.0 to 288.0, 46.0 to 300.0)
            val p = listOf(-420.0 to 330.0, -310.0 to 335.0, -200.0 to 345.0, -90.0 to 330.0, 20.0 to 310.0, 130.0 to 320.0, 240.0 to 335.0, 345.0 to 310.0, 410.0 to 230.0, 395.0 to 130.0, 310.0 to 80.0,
                200.0 to 90.0, 95.0 to 120.0, -10.0 to 105.0, -115.0 to 80.0, -220.0 to 95.0, -325.0 to 115.0, -425.0 to 80.0, -470.0 to -15.0, -425.0 to -105.0, -325.0 to -135.0, -220.0 to -110.0, -115.0 to -100.0, -10.0 to -130.0, 95.0 to -145.0,
                200.0 to -115.0, 305.0 to -125.0, 400.0 to -175.0, 420.0 to -280.0, 345.0 to -355.0, 240.0 to -350.0, 135.0 to -325.0, 30.0 to -340.0, -75.0 to -360.0, -180.0 to -335.0, -285.0 to -335.0, -380.0 to -385.0, -400.0 to -485.0, -325.0 to -560.0, -220.0 to -560.0,
                -115.0 to -545.0, -10.0 to -560.0, 95.0 to -575.0, 200.0 to -565.0, 305.0 to -565.0, 410.0 to -565.0, 510.0 to -565.0)
            p.mapIndexed { i, q -> k(q.first, q.second, y(i.toDouble())) }
        },
        country = CountrySpec(44.0, 140.0, 0.7, 70.0, 20.0, 89),
        look = LookSpec("soil_cave", 0x575361, 0x4a5a44, 0x67616f, 0x6b6675, 0x2c2937, 0x6fa4e0, 0xcfd3ea, 200.0, 1050.0, sun = 0xffeed8, crystal = 0xb05bff, leaf = 0x4a8a68, hour = 0.27, trees = 0.16, snow = 250.0, boulders = 0.6, soilScale = 5.5),
        caves = listOf(CaveSpec(1.7, 7.7, 29.0, 29.0, 0.12, listOf(4.3, 6.5), 22.0), CaveSpec(12.4, 16.6, 14.0, 18.0, 0.42, listOf(14.6), 20.0), CaveSpec(19.9, 23.3, 14.0, 17.0, 0.36, listOf(21.7), 18.0), CaveSpec(30.4, 34.6, 15.0, 19.0, 0.42, listOf(32.5), 20.0), CaveSpec(39.4, 41.0, 13.0, 17.0, 0.30, emptyList(), 16.0)),
        jumps = listOf(JumpSpec(10.35, 48.0, 7.2, 34.0, 4.8, 50.0, 110.0), JumpSpec(18.30, 50.0, 7.2, 34.0, 6.0, 60.0, 110.0), JumpSpec(28.75, 50.0, 7.5, 34.0, 6.0, 60.0, 110.0), JumpSpec(37.35, 53.0, 7.8, 34.0, 7.2, 70.0, 110.0)),
        ravines = listOf(RavineSpec(25.60, 26.50, 70.0, 130.0)),
        stretches = listOf(Stretch(25.60, 26.50, Way.DECK)),
        kicks = listOf(KickSpec(5.3, 3.8, 23.0), KickSpec(24.4, 4.3, 25.0), KickSpec(35.4, 4.3, 25.0), KickSpec(42.6, 4.3, 28.0), KickSpec(15.3, 2.5, 25.0, tilt = -0.95), KickSpec(20.3, 4.3, 25.0, -5.5, 7.0), KickSpec(30.9, 4.3, 25.0, 5.5, 7.0), KickSpec(40.3, 4.3, 25.0, -5.5, 7.0)),
        shoulders = listOf(ShoulderSpec(0.0, 1.8, 12.0)),
        falls = listOf(4.3, 14.6, 32.5),
        branches = listOf(BranchSpec("The upper gallery", 2.6, 6.6, Level.HIGH, half = 5.5, knots = listOf(k(-81.0, 306.0, 5.6), k(-24.0, 296.0, 11.0), k(33.0, 293.0, 19.0), k(90.0, 295.0, 23.0), k(147.0, 302.0, 24.5), k(202.0, 310.0, 24.0)), stretches = listOf(Stretch(-0.35, 5.3, Way.DECK)))),
        bank = 0.8, tags = listOf("5 caverns", "300 m up", "chasm leaps", "two levels"), metres = 4706, lee = 5.0)

    // ───────── 7: the whole way round ─────────
    private val coaster = CourseSpec(
        "coaster", "Rollercoaster", "Full loops, a corkscrew over the void, flung out of a cave.", closed = true, laps = 1, half = 12.0,
        knots = listOf(
            k(-200.0, 300.0, 12.0), k(-90.0, 300.0, 12.0), k(20.0, 300.0, 14.0), k(130.0, 295.0, 30.0), k(240.0, 270.0, 54.0), k(335.0, 205.0, 76.0), k(385.0, 110.0, 82.0), k(395.0, 5.0, 60.0), k(395.0, -95.0, 26.0), k(395.0, -190.0, 18.0),
            k(395.0, -285.0, 18.0), k(395.0, -380.0, 18.0), k(375.0, -480.0, 20.0), k(300.0, -560.0, 26.0), k(200.0, -590.0, 32.0), k(100.0, -580.0, 40.0), k(10.0, -535.0, 50.0), k(-70.0, -465.0, 62.0), k(-150.0, -390.0, 60.0), k(-235.0, -315.0, 46.0),
            k(-320.0, -245.0, 46.0), k(-400.0, -165.0, 58.0), k(-450.0, -70.0, 64.0), k(-455.0, 40.0, 58.0), k(-405.0, 130.0, 60.0), k(-310.0, 172.0, 68.0), k(-200.0, 165.0, 70.0), k(-90.0, 140.0, 64.0), k(20.0, 118.0, 52.0), k(125.0, 80.0, 36.0),
            k(195.0, 0.0, 24.0), k(205.0, -95.0, 22.0), k(205.0, -185.0, 22.0), k(205.0, -275.0, 22.0), k(185.0, -370.0, 26.0), k(110.0, -430.0, 32.0), k(10.0, -410.0, 28.0), k(-60.0, -330.0, 18.0), k(-90.0, -230.0, 10.0), k(-110.0, -125.0, 8.0),
            k(-165.0, -30.0, 8.0), k(-265.0, 25.0, 10.0), k(-370.0, 85.0, 12.0), k(-425.0, 180.0, 12.0), k(-395.0, 280.0, 12.0), k(-305.0, 302.0, 12.0)),
        country = CountrySpec(38.0, 120.0, 0.7, 60.0, 18.0, 97),
        look = LookSpec("soil_neon", 0x4b4a66, 0x3f5a6a, 0x5a5878, 0x5d5a80, 0x25233c, 0x3a4fb4, 0xb79ad6, 200.0, 1000.0, sun = 0xffd2e6, crystal = 0xff4fd8, leaf = 0x4a7fa0, hour = 0.82, trees = 0.14, boulders = 0.6, soilScale = 6.0),
        loops = listOf(LoopSpec(10.0, 21.0), LoopSpec(32.0, 17.0)), rolls = listOf(RollSpec(20.35, 22.6)),
        caves = listOf(CaveSpec(13.1, 16.9, 12.5, 16.0, 0.32, listOf(15.2), 18.0), CaveSpec(36.1, 38.0, 12.0, 15.0, 0.30, emptyList(), 15.0)),
        jumps = listOf(JumpSpec(17.50, 73.0, 7.8, 37.0, 16.8, 66.0, 100.0)), ravines = listOf(RavineSpec(20.30, 22.60, 62.0, 90.0)),
        stretches = listOf(Stretch(20.20, 22.75, Way.RIBBON), Stretch(23.55, 26.55, Way.DECK)),
        kicks = listOf(KickSpec(28.4, 4.6, 28.0), KickSpec(39.4, 4.6, 28.0), KickSpec(41.2, 4.1, 25.0), KickSpec(4.4, 2.7, 27.0, tilt = 0.95), KickSpec(11.2, 2.5, 25.0, tilt = 0.95), KickSpec(30.2, 2.7, 26.0, tilt = 0.95)),
        falls = listOf(15.2),
        branches = listOf(BranchSpec("Over the cliff", 34.6, 39.7, Level.HIGH, half = 6.5, knots = listOf(k(90.0, -384.0, 42.0), k(47.0, -338.0, 57.0), k(12.0, -282.0, 63.0), k(-22.0, -224.0, 55.0), k(-62.0, -168.0, 36.0)), kicks = listOf(KickSpec(1.6, 3.1, 17.6)))),
        bank = 1.0, tags = listOf("2 loops", "corkscrew", "cave launch", "3 levels"), metres = 5027, lee = 7.0)

    // ───────── 8: the volcano ─────────
    /** A knot at [deg] degrees round the origin, [r] m out. */
    private fun p(deg: Double, r: Double, y: Double, half: Double = 0.0) = k(r * cos(deg * PI / 180), r * sin(deg * PI / 180), y, half)
    private fun at(deg: Double, r: Double) = r * cos(deg * PI / 180) to r * sin(deg * PI / 180)
    /** Up the flank in a rising turn, through a narrow tunnel into the crater, round its rim, and down through the mountain's inside, flung out of its side. */
    private val volcano = CourseSpec(
        "volcano", "Volcano", "Up the flank, round the crater's rim, down through the fire inside.", closed = true, laps = 2, half = 13.0,
        knots = run {
            val y = heights(0.0 to 18.0, 2.0 to 24.0, 4.0 to 40.0, 6.0 to 48.0, 8.0 to 66.0, 10.0 to 84.0, 12.0 to 100.0, 15.0 to 126.0)
            List(16) { val u = it / 15.0; p(100.0 + 230.0 * u, mix(490.0, 345.0, u) + 14 * sin(it * 1.7), y(it.toDouble())) } +
                listOf(p(346.0, 312.0, 138.0), p(0.0, 250.0, 148.0), p(3.0, 192.0, 157.0)) +
                List(9) { p(345.0 - 33.75 * it, if (it == 0) 164.0 else 160.0, 165.0 + 5 * sin(it * 1.9)) } +
                listOf(p(56.0, 186.0, 160.0), p(42.0, 236.0, 146.0), p(34.0, 300.0, 126.0), p(33.0, 368.0, 104.0), p(41.0, 430.0, 82.0), p(54.0, 472.0, 60.0), p(67.0, 492.0, 38.0), p(79.0, 496.0, 24.0), p(90.0, 494.0, 18.0))
        },
        country = CountrySpec(30.0, 120.0, 0.75, 34.0, 16.0, 113),
        look = LookSpec("soil_ash", 0x4a4341, 0x5a4e48, 0x5c5350, 0x655a57, 0x2a2321, 0x7d6d68, 0xa8836c, 100.0, 760.0, sun = 0xffc090, crystal = 0xff6a1e, leaf = 0x5a4a30, hour = 0.86, trees = 0.0, boulders = 0.9, soilScale = 6.0),
        lands = listOf(LandSpec(0.0, 0.0, 250.0, 30.0, 1.2)),
        shoulders = listOf(ShoulderSpec(18.6, 27.4, 7.0)),
        caves = listOf(CaveSpec(14.6, 18.2, 9.6, 11.5, 0.30, listOf(16.6), 12.0), CaveSpec(28.0, 33.0, 18.0, 28.0, 0.16, listOf(30.35, 32.0), 20.0)),
        jumps = listOf(JumpSpec(3.62, 58.0, 7.0, 36.0, 7.0, 46.0, 120.0), JumpSpec(9.50, 60.0, 7.4, 36.0, 6.0, 52.0, 120.0), JumpSpec(21.42, 54.0, 6.4, 32.0, 4.0, 40.0, 60.0), JumpSpec(24.08, 56.0, 6.8, 32.0, 4.0, 40.0, 60.0),
            JumpSpec(28.95, 46.0, 5.4, 32.0, 8.0, 26.0, 60.0), JumpSpec(33.45, 66.0, 7.4, 38.0, 13.0, 46.0, 110.0)),
        ravines = listOf(RavineSpec(6.55, 7.25, 50.0, 130.0), RavineSpec(31.05, 31.55, 26.0, 60.0)), stretches = listOf(Stretch(6.55, 7.25, Way.DECK), Stretch(31.05, 31.55, Way.DECK)),
        kicks = listOf(KickSpec(1.7, 4.4, 26.0), KickSpec(5.3, 4.4, 26.0), KickSpec(12.4, 4.6, 26.0), KickSpec(35.3, 4.4, 28.0), KickSpec(7.95, 2.7, 26.0, tilt = -0.95)),
        lava = LavaSpec(listOf(CraterSpec(0.0, 0.0, 168.0, 120.0)),
            rivers = listOf(RiverSpec(listOf(at(250.0, 100.0), at(250.0, 130.0), at(251.0, 175.0), at(247.0, 240.0), at(252.0, 310.0), at(250.0, 372.0), at(250.0, 402.0)), 6.5, 120.0, 28.0),
                RiverSpec(listOf(at(160.0, 100.0), at(160.0, 130.0), at(159.0, 175.0), at(163.0, 250.0), at(157.0, 330.0), at(160.0, 400.0), at(160.0, 445.0)), 6.5, 120.0, 0.0)),
            streams = listOf(StreamSpec(28.25, 28.95, 1), StreamSpec(29.8, 31.05, -1), StreamSpec(32.45, 33.45, 1)), 17.0),
        bank = 0.8, tags = listOf("crater rim", "lava leaps", "fire caves", "narrow tunnel"), metres = 3575, lee = 5.0)

    /** The eight courses, each of one land (the running modes have the same eight: world/Wilds.kt), and Nomad, that goes through all of them. */
    private val nomad = Nomad.spec(forest.look, waves.look, gorge.look, canyon.look, mountains.look, ascent.look, coaster.look, volcano.look)
    /**
     * Infinity (8.1.0): the eight courses as one race, each ridden once, from the old wood by way of the deep and the summit to the last loops. It has no ground of its own but that of its [stages], one after the other
     * (world/Infinity.kt; until 8.2.0 they were the courses themselves, and a black hole led from one to the next).
     */
    val stages: List<CourseSpec> by lazy { Infinity.stages(forest, waves, gorge, canyon, ascent, mountains, volcano, coaster) }
    private val infinity = CourseSpec("infinity", "Infinity", "All eight courses in one race, one after the other, without a stop.", closed = false, laps = 8, half = 16.0, knots = emptyList(), country = forest.country, look = coaster.look,
        tags = listOf("8 stages", "every course", "from start to finish"), metres = 32272, legs = List(8) { STAGE + it }, book = "infinity-2")
    /** The stages have numbers of their own, from this one on, behind those of the courses. */
    const val STAGE = 100
    /** The course or the stage of that number. */
    fun spec(i: Int): CourseSpec = if (i >= STAGE) stages[i - STAGE] else specs[norm(i)]
    val specs: List<CourseSpec> = listOf(forest, waves, gorge, canyon, mountains, ascent, coaster, volcano, nomad, infinity)
    const val NOMAD = 8; const val INFINITY = 9
    /** How many of them are one land each (the rest go through all). */
    const val LANDS = 8
    val count get() = specs.size
    fun norm(i: Int) = ((i % count) + count) % count
    /** The course of the next game when none is picked: in order, starting with the first. */
    fun next(after: Int) = if (after !in 0 until count) 0 else (after + 1) % count
}
