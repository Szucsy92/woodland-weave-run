/*
 * Woodland Weave Run - OrbChoiceTest.kt
 * The orb's colours (ui/OrbChoice, 1.2.0; six since 6.1.0): all different; the computer orbs leave out the player's own; and the choice
 * travels in the invite, the answer and the start list (older phones without it still parse), the host keeping every orb's colour apart.
 */
package com.woodlandweave.run

import com.woodlandweave.run.net.*
import com.woodlandweave.run.sim.Difficulty
import com.woodlandweave.run.sim.ORB_COLOURS
import com.woodlandweave.run.sim.aiField
import com.woodlandweave.run.ui.OrbChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbChoiceTest {
    @Test fun thereAreSixDifferentColours() {
        assertEquals(6, OrbChoice.COUNT); assertEquals(ORB_COLOURS, OrbChoice.COUNT)
        assertEquals(6, OrbChoice.RGB.toSet().size); assertEquals(6, OrbChoice.NAMES.size); assertEquals(OrbChoice.PALE, OrbChoice.rgb(5))   // (the runner's own pale white, 6.1.0)
        assertEquals(0xff1a10, OrbChoice.rgb(0))   // the first is the Follow orb's own red
        assertEquals(OrbChoice.rgb(5), OrbChoice.rgb(99))   // (out of range: clamped)
    }

    @Test fun theComputerOrbsLeaveOutMyColour() {
        for (mine in 0 until ORB_COLOURS) {
            val field = aiField(3, Difficulty.NORMAL, mine)
            assertTrue("none has mine", field.none { it.colour == mine })
            assertEquals("all different", 3, field.map { it.colour }.toSet().size)
            assertTrue("no computer orb wears the pale white", field.all { it.colour in 0 until ORB_COLOURS - 1 })
        }
    }

    @Test fun theColourTravelsInTheGreetingAndTheStart() {
        val h = Hello(newCode(12), "Anna", 3, ""); assertEquals(3, parseHello(encodeHello(h))!!.colour)
        val st = Start(newCode(), 1_766_000_000_000L, listOf(Entry(h.dev, "Anna", 0, 3), Entry(newCode(12), "Bob, the: fast", 1, 4)), RaceRules(3, 1, 0)); assertEquals(st, parseStart(encodeStart(st)))
        // a colour out of range is not trusted
        assertEquals(0, parseHello(encodeKv(mapOf("dev" to h.dev, "name" to "X", "col" to "77")))!!.colour)
    }

    @Test fun theHostKeepsEveryOrbsColourApart() {
        val list = listOf(Entry("a", "A", 0, 2), Entry("b", "B", 1, 2), Entry("c", "C", 2, 2), Entry("d", "D", 3, 0))
        val out = uniqueColours(list)
        assertEquals(2, out[0].colour)                       // the host keeps its own
        assertEquals(4, out.map { it.colour }.toSet().size)  // the others are apart
        assertEquals(0, out[1].colour)                       // the first free one
        assertNotNull(out.firstOrNull { it.dev == "d" })
        // more racers than colours: nobody loses a place, the colours repeat only then
        val many = uniqueColours((0 until 8).map { Entry("p$it", "P$it", it, 1) })
        assertEquals(8, many.size); assertEquals(ORB_COLOURS, many.map { it.colour }.toSet().size)
    }

    /** Whatever stands (a switch may have been cut off after any step), the next time it comes right; and there is always an icon. */
    @Test fun theIconComesRightFromWhateverStands() {
        val n = OrbChoice.COUNT; var all = 1; repeat(n) { all *= 3 }
        for (k in 0 until all) for (want in 0 until n) {
            var q = k; val st = MutableList(n) { val v = q % 3; q /= 3; v }; fun icons() = st.indices.filter { st[it] == 1 || st[it] == 0 && it == OrbChoice.DEFAULT }
            val had = icons().isNotEmpty(); for ((i, v) in OrbChoice.iconSteps(st.toList(), want)) { st[i] = v; if (had) assertTrue(icons().isNotEmpty()) }
            assertEquals(listOf(want), icons()); assertTrue(OrbChoice.iconSteps(st, want).isEmpty())
        }
    }

    @Test fun everyColourHasItsLauncherIconInTheManifest() {
        assertEquals(OrbChoice.COUNT, OrbChoice.ALIASES.size)
        val manifest = java.io.File("src/main/AndroidManifest.xml").takeIf { it.exists() }?.readText() ?: return   // (run from the app module)
        for ((i, alias) in OrbChoice.ALIASES.withIndex()) {
            assertTrue("$alias is in the manifest", manifest.contains("android:name=\".$alias\""))
            assertTrue("$alias has its icon", manifest.contains("@mipmap/pp_icon_${OrbChoice.NAMES[i].lowercase()}"))
            assertTrue(java.io.File("src/main/res/mipmap-anydpi-v26/pp_icon_${OrbChoice.NAMES[i].lowercase()}.xml").exists())
            assertTrue(java.io.File("src/main/res/drawable-nodpi/pp_fg_${OrbChoice.NAMES[i].lowercase()}.png").exists())
        }
        // exactly the default one (the runner's own pale white) starts enabled, and the activity itself is no launcher
        assertEquals(OrbChoice.PALE, OrbChoice.rgb(OrbChoice.DEFAULT)); assertEquals(OrbChoice.DEFAULT, com.woodlandweave.run.data.Settings().orbColour)
        assertTrue(Regex("android:name=\"\\.${OrbChoice.ALIASES[OrbChoice.DEFAULT]}\"\\s+android:targetActivity=\"\\.MainActivity\"\\s+android:enabled=\"true\"").containsMatchIn(manifest))
        assertEquals(1, Regex("android:enabled=\"true\"").findAll(manifest).count())
        assertEquals(OrbChoice.COUNT, Regex("android.intent.category.LAUNCHER").findAll(manifest).count())
    }
}
