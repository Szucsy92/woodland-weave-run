/*
 * Woodland Weave Run - gl/Haze.kt
 * He comes round out of a haze at every start (8.0.6). One value goes through the whole of it, whatever is in the picture: the menu (its film, the map, the place itself) blurs away first, then it goes
 * softly over into the game, which is just as blurred and all there by then, and that clears while he is on his way already. Because both pictures are drawn with the same haze, there is nothing to be
 * seen of the change from one to the other. The picture is blurred in the effect pass (Shaders.postFs, uHaze); away from a start it costs nothing.
 */
package com.woodlandweave.run.gl

class Haze {
    /** The short one, in the middle of a race: from one stage into the next through its rift (sim/Race.kt); nobody may be blind for long there. */
    var swift = false
    private var k = 0.0; private var held = 0.0; private var easy = 0; private var rises = false
    /** How thick it is: 0 (none) .. 1. */
    val now: Double get() = k * k * (3 - 2 * k)
    /** Nothing can be made out any more: now the picture may change. */
    val full: Boolean get() = k >= 1.0
    /** It is there at once (a start nobody could announce: with friends the clock says when). */
    fun set() { swift = false; k = 1.0; held = 0.0; easy = 0; rises = false }
    /** A picture later ([dt], s). [want]: it is to come, or to stay. When it is not wanted any more it waits a little, till the pictures come evenly (what a new place costs is over then), and clears. */
    fun step(dt: Double, want: Boolean) {
        val t = dt.coerceIn(0.0, LONGEST)
        if (want) { k = minOf(1.0, k + t / (if (swift) SWIFT_RISE else RISE)); held = 0.0; easy = 0; rises = true; return }
        if (k <= 0.0) return
        if (swift) { k = maxOf(0.0, k - t / SWIFT_CLEAR); if (k <= 0.0) swift = false; return }
        if (k >= 1.0) { held += dt; easy = if (dt < EVEN) easy + 1 else 0; if (held < HOLD || easy < EASY && held < PATIENCE) return } else if (rises) held = HOLD
        rises = false; k = maxOf(0.0, k - t / CLEAR)
    }
    companion object {
        /** The menu goes into it, it stays (with the half second in which the one picture goes over into the other), and it clears (s). */
        const val RISE = .45; const val HOLD = .22; const val CLEAR = 1.35
        const val SWIFT_RISE = .30; const val SWIFT_CLEAR = .55
        /** So many pictures in a row have to come quicker than that (s); but it is not waited longer than so (s). */
        private const val EASY = 4; private const val EVEN = .05; private const val PATIENCE = .8
        /** One slow picture is no leap in it (s). */
        private const val LONGEST = .04
        /** How wide the thickest is: the blur's sigma, in heights of the picture. */
        const val WIDTH = .036
    }
}
