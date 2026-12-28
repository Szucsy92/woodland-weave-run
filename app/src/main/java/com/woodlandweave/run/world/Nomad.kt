/*
 * Woodland Weave Run - world/Nomad.kt
 * Nomad (8.1.0): one long way through all the lands, from a forest at dawn to a volcano at nightfall. Nothing on it is made by hand: no caves, no bridges, no pipe, no lights and no signs; only land, hills
 * to fly from, and ravines to leap over, dry ones, rivers, an arm of a lake, and lava at the end. Its trees leave a free lane, and standing stones show the way (Waymarks.kt): it is ridden fast. Only data (see CourseSpec); NomadTest rides it.
 */
package com.woodlandweave.run.world

import kotlin.math.hypot
import kotlin.math.roundToInt

object Nomad {
    /** The way from above, roughly (x, z): five arms of some two kilometres, winding. */
    private val way = listOf(
        -1090.0 to 560.0, -960.0 to 575.0, -760.0 to 650.0, -520.0 to 610.0, -300.0 to 520.0, -60.0 to 545.0, 170.0 to 640.0, 420.0 to 655.0, 640.0 to 560.0, 850.0 to 560.0, 1030.0 to 520.0, 1110.0 to 390.0,
        1040.0 to 260.0, 860.0 to 215.0, 660.0 to 270.0, 450.0 to 330.0, 230.0 to 290.0, 40.0 to 200.0, -180.0 to 195.0, -400.0 to 275.0, -620.0 to 285.0, -830.0 to 200.0, -1000.0 to 110.0, -1080.0 to -40.0,
        -990.0 to -170.0, -800.0 to -170.0, -590.0 to -85.0, -370.0 to -60.0, -150.0 to -135.0, 60.0 to -190.0, 280.0 to -130.0, 500.0 to -50.0, 720.0 to -80.0, 930.0 to -150.0, 1080.0 to -270.0, 1060.0 to -420.0,
        900.0 to -490.0, 690.0 to -450.0, 480.0 to -385.0, 260.0 to -420.0, 40.0 to -500.0, -190.0 to -490.0, -410.0 to -400.0, -640.0 to -390.0, -860.0 to -440.0, -1030.0 to -550.0, -1050.0 to -700.0, -920.0 to -800.0,
        -710.0 to -800.0, -490.0 to -720.0, -270.0 to -700.0, -50.0 to -770.0, 180.0 to -820.0, 410.0 to -770.0, 640.0 to -740.0, 880.0 to -770.0, 1110.0 to -790.0)

    /** How far (m) the way climbs and falls: metres along it, height. */
    private val high = listOf(0.0 to 34.0, 500.0 to 40.0, 1000.0 to 52.0, 1500.0 to 84.0, 2100.0 to 126.0, 2700.0 to 176.0, 3100.0 to 214.0, 3500.0 to 226.0, 3900.0 to 204.0, 4300.0 to 176.0, 4700.0 to 142.0, 5100.0 to 112.0,
        5600.0 to 92.0, 6100.0 to 80.0, 6600.0 to 66.0, 7100.0 to 60.0, 7600.0 to 50.0, 8100.0 to 38.0, 8600.0 to 30.0, 9100.0 to 34.0, 9600.0 to 44.0, 10100.0 to 66.0, 10600.0 to 88.0, 11100.0 to 84.0, 11600.0 to 40.0, 12400.0 to 26.0)
    private fun highAt(s: Double): Double { val i = high.indexOfLast { it.first <= s }.coerceIn(0, high.size - 2); val u = ((s - high[i].first) / (high[i + 1].first - high[i].first)).coerceIn(0.0, 1.0); return mix(high[i].second, high[i + 1].second, u) }

    /** A knot every hundred metres, so a knot's number is about its hundredth metre. */
    private fun knots(): List<Knot> {
        val fine = ArrayList<DoubleArray>(); val n = way.size
        for (k in 0 until n - 1) { val a = way[maxOf(0, k - 1)]; val b = way[k]; val c = way[k + 1]; val d = way[minOf(n - 1, k + 2)]
            for (q in 0 until 40) { val u = q / 40.0; fun f(a: Double, b: Double, c: Double, d: Double) = .5 * (2 * b + (c - a) * u + (2 * a - 5 * b + 4 * c - d) * u * u + (3 * b - a - 3 * c + d) * u * u * u)
                fine += doubleArrayOf(f(a.first, b.first, c.first, d.first), f(a.second, b.second, c.second, d.second)) } }
        fine += doubleArrayOf(way.last().first, way.last().second)
        val run = DoubleArray(fine.size); for (i in 1 until fine.size) run[i] = run[i - 1] + hypot(fine[i][0] - fine[i - 1][0], fine[i][1] - fine[i - 1][1])
        val m = (run.last() / 100.0).roundToInt(); var j = 0
        return List(m + 1) { k -> val s = run.last() * k / m; while (j < fine.size - 2 && run[j + 1] < s) j++; val u = ((s - run[j]) / (run[j + 1] - run[j])).coerceIn(0.0, 1.0)
            Knot(mix(fine[j][0], fine[j + 1][0], u), mix(fine[j][1], fine[j + 1][1], u), highAt(k * 100.0)) }
    }

    /** A land of it: the look of one of the courses, with other air, another hour and fewer trees. */
    private fun land(l: LookSpec, hour: Double, trees: Double, near: Double, far: Double, snow: Double = 1e9, boulders: Double = .30) =
        LookSpec(l.soil, l.ground, l.growth, l.path, l.rock, l.rockDark, l.sky, l.horizon, near, far, l.sun, l.crystal, l.leaf, hour, trees, 0.0, snow, boulders, l.soilScale)

    fun spec(forest: LookSpec, dunes: LookSpec, gorge: LookSpec, canyon: LookSpec, alpine: LookSpec, highland: LookSpec, dusk: LookSpec, ash: LookSpec): CourseSpec {
        val lands = listOf(
            RegionSpec(0.0, land(forest, .28, .20, 130.0, 760.0), CountrySpec(26.0, 150.0, .12, 50.0, 34.0, 211)),
            RegionSpec(13.5, land(highland, .34, .10, 190.0, 1000.0), CountrySpec(38.0, 150.0, .60, 60.0, 26.0, 223)),
            RegionSpec(25.5, land(alpine, .43, .13, 260.0, 1200.0, 168.0), CountrySpec(42.0, 140.0, .80, 60.0, 24.0, 227)),
            RegionSpec(43.0, land(canyon, .54, .05, 170.0, 950.0), CountrySpec(34.0, 170.0, .42, 60.0, 28.0, 229)),
            RegionSpec(57.0, land(dunes, .63, .03, 180.0, 950.0), CountrySpec(17.0, 105.0, .0, 46.0, 46.0, 233)),
            RegionSpec(70.0, land(gorge, .71, .05, 140.0, 800.0), CountrySpec(34.0, 120.0, .55, 60.0, 24.0, 239)),
            RegionSpec(83.5, land(dusk, .79, .07, 180.0, 950.0), CountrySpec(32.0, 130.0, .65, 56.0, 28.0, 241)),
            RegionSpec(96.5, land(ash, .86, .0, 120.0, 820.0, boulders = .55), CountrySpec(30.0, 120.0, .75, 50.0, 24.0, 251)))
        val w = Flood.WATER; val f = Flood.LAVA
        return CourseSpec(
            "nomad", "Nomad", "One way through every land, from dawn to nightfall: only leaps and ravines.", closed = false, laps = 1, half = 20.0, knots = knots(),
            country = lands[0].country, look = lands[0].look, regions = lands, wild = true,
            jumps = listOf(
                JumpSpec(5.4, 46.0, 5.6, 32.0, 4.0, 15.0, 130.0, w, 7.0), JumpSpec(11.2, 52.0, 6.2, 34.0, 4.0, 18.0, 150.0, w, 8.0),
                JumpSpec(16.6, 54.0, 7.0, 34.0, 5.0, 55.0, 130.0), JumpSpec(19.8, 52.0, 7.2, 34.0, 4.0, 48.0, 120.0, w, 10.0),
                JumpSpec(29.4, 56.0, 7.0, 35.0, 8.0, 70.0, 130.0), JumpSpec(35.4, 62.0, 7.0, 36.0, 12.0, 62.0, 140.0, w, 12.0), JumpSpec(40.6, 64.0, 7.0, 36.0, 14.0, 74.0, 140.0),
                JumpSpec(44.8, 64.0, 7.0, 36.0, 9.0, 40.0, 150.0, w, 12.0), JumpSpec(53.0, 74.0, 7.6, 38.0, 7.0, 27.0, 160.0, w, 8.0),
                JumpSpec(62.8, 46.0, 6.0, 32.0, 4.0, 26.0, 110.0), JumpSpec(67.4, 58.0, 6.6, 35.0, 5.0, 14.0, 160.0, w, 8.0),
                JumpSpec(76.8, 60.0, 7.0, 35.0, 6.0, 52.0, 150.0, w, 8.0), JumpSpec(81.6, 62.0, 7.2, 36.0, 6.0, 60.0, 140.0),
                JumpSpec(87.4, 68.0, 7.6, 37.0, 7.0, 84.0, 140.0), JumpSpec(92.2, 58.0, 7.0, 35.0, 5.0, 24.0, 160.0, w, 11.0),
                JumpSpec(101.4, 58.0, 7.0, 35.0, 5.0, 40.0, 140.0, f, 13.0), JumpSpec(105.2, 60.0, 7.2, 36.0, 5.0, 44.0, 140.0, f, 15.0), JumpSpec(112.2, 78.0, 8.4, 40.0, 20.0, 56.0, 170.0, f, 18.0)),
            kicks = listOf(
                KickSpec(2.4, 3.8, 24.0), KickSpec(3.8, 4.3, 25.0, -8.0, 9.0), KickSpec(8.0, 4.4, 26.0), KickSpec(9.4, 2.8, 26.0, tilt = .95), KickSpec(13.4, 4.3, 26.0, 8.0, 9.0),
                KickSpec(22.4, 4.4, 26.0), KickSpec(24.6, 4.6, 26.0, -8.0, 9.0), KickSpec(27.0, 4.4, 27.0), KickSpec(32.2, 4.6, 27.0), KickSpec(38.0, 2.8, 27.0, tilt = -.95), KickSpec(42.6, 4.6, 28.0, 8.0, 9.0),
                KickSpec(47.6, 4.6, 28.0), KickSpec(50.6, 2.8, 28.0, tilt = -.95), KickSpec(56.0, 4.4, 28.0, -8.0, 9.0), KickSpec(58.6, 4.4, 28.0), KickSpec(60.6, 4.8, 29.0), KickSpec(65.0, 4.6, 29.0, 8.0, 9.0), KickSpec(70.0, 4.8, 29.0),
                KickSpec(72.0, 2.8, 27.0, tilt = .95), KickSpec(74.4, 4.6, 27.0), KickSpec(79.4, 4.4, 27.0, -8.0, 9.0), KickSpec(84.6, 4.6, 27.0), KickSpec(89.8, 4.6, 28.0), KickSpec(94.8, 2.8, 27.0, tilt = -.95),
                KickSpec(97.6, 4.4, 27.0), KickSpec(99.2, 4.6, 27.0, 8.0, 9.0), KickSpec(107.6, 4.6, 28.0), KickSpec(109.8, 4.4, 28.0, -8.0, 9.0), KickSpec(115.6, 4.4, 28.0)),
            // the volcano's land: a small cone beside the way, its fire in its mouth, and rivers of it that run down into the chasms
            lands = listOf(LandSpec(640.0, -598.0, 128.0, 74.0, 1.25), LandSpec(-648.0, -285.0, 125.0, 46.0)),
            lava = LavaSpec(listOf(CraterSpec(640.0, -598.0, 34.0, 116.0)), listOf(
                RiverSpec(listOf(612.0 to -606.0, 566.0 to -622.0, 500.0 to -660.0, 436.0 to -700.0, 392.0 to -738.0), 3.6, 114.0, 10.0),
                RiverSpec(listOf(-560.0 to -960.0, -590.0 to -910.0, -640.0 to -868.0, -668.0 to -826.0), 3.6, 90.0, 38.0),
                RiverSpec(listOf(-40.0 to -950.0, -110.0 to -905.0, -190.0 to -850.0, -262.0 to -800.0, -300.0 to -752.0), 3.6, 110.0, 53.0),
                RiverSpec(listOf(560.0 to -960.0, 500.0 to -905.0, 440.0 to -870.0, 384.0 to -828.0), 3.6, 90.0, 10.0)), fill = 0.0, everywhere = false),
            bank = .8, tags = listOf("all eight lands", "18 ravines", "from dawn to night", "standing stones"), great = 112.2, metres = 11868, lee = 8.0,
            show = listOf(11.2 to "Over the morning river", 53.0 to "Over the lake", 112.2 to "Over the fire"))
    }
}
