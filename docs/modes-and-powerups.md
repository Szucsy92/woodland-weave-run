# Modes, the Survive intro and the power-up orbs

## The runner's own orb (6.1.0)
* Seen from outside he is an orb wandering in the wood: a pale, dim white (`Palette.runner`, not a setting). The lamp's light comes from it, from where it always came.
* `Settings.runView`: NEAR (Close, the default), CHASE (Far), WOODLAND (Eyes: from within, the picture of the versions before). The eye is `sim/RunnerView.kt`, laid over the old one by a weight (`out`): the place on his way 3.6 or 4.8 m back (6 until 7.0.0); thrown round by a wall it comes round behind him; drawn in where a trunk would stand between; under a cave's roof it rides lower. Within: a fall, the middle of a day gate, a black hole from 15 m on.
* A power-up melts into him (`MELT` .45 s), then `GameRenderer.updateRunner` brings his colour, and `LAMP_TINT` of it to his light, till .7 s before its end. Each wave of the shockwave is one ring (6.4.1): it opens out of the orb, grows to its full size in `WAVE_BURST` .42 s and goes on ahead with that (`Shaders.postFs`, `waveAt`).
* His orb is drawn after the gates' and holes' insides, so it stands before them.

## Black hole, survive gate and fall behind the orb (6.4.0)

* `Simulation.behind`: the engine sets it before every step when the eye is all the way behind his orb (Close, Far). Then a gate or a hole takes the orb first, and what it does to the world comes as the eye goes through.
* Black hole (`sim/HoleDive.kt`): from `HOLE_CORE` on the orb is drawn into the middle (`holeIn`, `HOLE_IN` .40 s, no steering, no hits), `RunnerView.hole` takes the eye after it, then `warp` begins as always. `HOLE_SINK` .55 s later the orb is down on its way again. The lens of a hole lets go round the orb (`GameRenderer.holeRoundOwn`, `holeOwn` in `Shaders.postFs`), so it is never pushed out of the picture, also when he only passes a hole.
* Survive gate: `passGate` gets the eye's place; `gateLens` bends the orb as it passes the ring's plane.
* Fall: `RunnerView.lie`: the orb drops and bounces (`fallBounce`) to the place `placeToLie` finds, the eye comes down behind it (3.2 / 4.6 m, less if a trunk is there, or from another side).

## The shockwave's trees (6.4.0)

* `sim/TreeThrow.kt`: the throw is fixed as the wave takes a tree (`Simulation.thrown`): straight away from him, a little aside by where it stood. Its line just clears the ground of the next 60 m, so it follows a slope up or down; it tips over only as far as the hill leaves room.
What it can throw (8.0.4): the trees, the standing stones and the caves' pillars round him, and from outside also what stands on the hill over a cave (`Simulation.treesOver`); not the rock itself, the crystals or the ground. A stone keeps its own signs in the air (their mark is a part of its matrix, `TreeStand.mark`, and is never multiplied: `carry`), and the light they throw goes with it. A pillar goes no farther than the cave's wall (`Footing.roomInCave`).

## Through a day gate behind the orb (6.3.0)
`enterDayGate(s, gate, behind)`: the engine says whether the eye is behind his orb (Close or Far). Then `stepDiveBehind` moves him: into the ring's middle in `DIVE_IN` .42 s, on under the ground for
`DIVE_LAG` .34 s till the eye is through as well (then the world switches, the heading turns by half a turn, and the lens kicks), and out the way he came in `DIVE_OUT` .62 s. `diveHeight` is the orb's height,
below 0 in the other world, where `GameRenderer` draws it with the gate's own pass (`ownFlip`). `RunnerView.dive` leads the eye; `diveLens` is the lens the orb bends in. Without `behind` it is the old fall (`DAYGATE_TIME`).

## The heading is free in every mode
* Classic and Survive used to hold the heading within 37.5 degrees of straight on (`MAX_HEADING`, removed). Now the runner may turn any way, as in Follow and Freeroam. The turning rate stays what it was in each: `CLASSIC_TURN` 1.7 rad/s for Classic and Survive, `FREEROAM_TURN` 1.5 for Follow and Freeroam.
* The world is the same in every mode (the forest, the lights and the power-ups are made around the runner along his heading). One thing is still fixed in the world: Classic's and Survive's distant forest light (`fixedForestLights`, 100 m towards -z of the runner); after a turn it is wherever the world has it.

## The Survive intro
* When the lights die (survive time 0) the red orb of the Follow mode appears at the edge of the fog 38 m ahead of the runner (`SURVIVE_ORB_FAR`), weaves between the trunks (about 1.7 weaves, dying down as it nears), passes 2.7 m abeam (`SURVIVE_ORB_BEAM`) on one side, swings away and is gone behind him 2.5 s later (`SURVIVE_ORB_START` .. + `SURVIVE_ORB_TIME`), as the dark pause ends. Then the red glow starts.
* The lens kick and the sound (the Follow orb's, driven by `foKick`) fire as it comes into view (26 m, `SURVIVE_ORB_SHOW`), in the dying light.
* It is placed in the runner's frame (`placeSurviveOrb`, after he has moved), so it works for any heading. The trunks bend its way like the Follow intro's orb (`nudgeIntroOrb` with `dir = -1`: it looks along its way, towards him), and `keepOrbOutOfTrunks` keeps it out of them.
* The side alternates every run, right, left, right... (`nextSurviveSide`, for as long as the app lives).
* The red glow already shines from behind the runner's heading (the renderer uses the opposite of `heading`), so it is always behind him, whichever way he runs.
* It is drawn with the Follow orb's own code (`followOrbShown`: sphere, halo and light), which is also true while `soOn`.

## The Ghost orb
* While he has it he runs straight through the trunks: no hit, no push, and his eye goes through with him (the camera's push out of the bark is off, it comes
  back as the effect fades). It does not run out while he is inside a trunk: it lasts until he is out, `GHOST_EXIT_MAX` (1 s) longer at most. Test: `GhostPowerUpTest`.

## The Boost orb (the fourth)
* Lemon yellow (`Palette.boost`, 0xFFE81A), the same sphere, halo and screen frame as the others. It adds 30 % to the runner's pace (4.0.2; it was 25 % until 6 Dec, then 35 %), whatever it is at the moment (`BOOST_FAST`, also over the level's top speed), for `POWERUP_DURATION` (5 s). The Follow orb does not speed up with it (`runnerPace` is without the Boost): that is how he can catch it, see below.
* The four kinds come in proportion to their rates (a quarter each; `powerUpRate` is the sum over four). Developer settings: a "Boost" occurrence slider (0 = never), reset with the others.

## Tests
`SimulationTest`: `surviveOrbRushesPastBeforeTheRedGlow` (one kick, in the dying light, from ahead, passes on its side, never in a trunk, gone at the red), `surviveOrbAlternatesItsSide`, `classicAndSurviveCanTurnAnyWay`, `boostOrbAddsAQuarterToTheRunnerAndIsOneOfFourKinds`.

## Catching the Follow orb with the Boost orb
* While the runner has the Boost orb the Follow orb can be caught: when the gap is under `FOLLOW_CATCH_GRAB` (3.5 m; 3 m until 4.0.4). It counts (`Simulation.catches`; the HUD in Follow mode shows, in lemon yellow, the catches of this run and of all runs, `Settings.totalCatches`, kept in the DataStore as `total_catches`; the run log has a `CAUGHT #n` line).
* It is never caught for good. First it glitches: for `FOLLOW_CATCH_FX` (0.25 s, was 0.5) it slides apart sideways ONCE, one green copy to the left and one purple copy to the right (the ghost and shockwave colours), each by one sphere radius so that half of it sticks out of the orb, and back together, one smooth out-and-in (`orbCatchSpread`, no growing, no jitter), keeping the runner's pace meanwhile so it stays just in front of him. Only the orb glitches. When it has formed again: the lens kick and its sound (`foKick`; the screen glitch stays off), a push of pace (`foBoost` 0.30), and it scurries off farther than a near catch sends it: for `FOLLOW_CATCH_RUN` (6 s) it aims `FOLLOW_CATCH_FAR` (14 m) beyond its cruise gap but never past `FOLLOW_CATCH_MAX_GAP` (22 m), up to `FOLLOW_CATCH_SPRINT` (30 %) faster than the runner really goes (the Boost included), braking in time (`FOLLOW_RUNOFF_BRAKE`, 4.0.1); no near-catch kick meanwhile. It cannot be caught again before the gap has been `FOLLOW_CATCH_REARM` (12 m). After the run off it eases back towards him (far ahead its pace drops below his, see `FOLLOW_FAR_EASE` in docs/follow-orb.md), so the far lead never ends the run on its own.
* The rules that kept the orb away (3 Dec, 16:56: it hurries from 15 m, `FOLLOW_CLOSE_PUSH`, and its pace may be up to 1.30 x his) are off while he has the Boost orb and it is not running for its life: its pace is then at most his normal pace (`FOLLOW_BOOST_RATIO` 1.00; 1.04 until 4.0.4), he is 1.30 x, and he gains ~4-5 m/s: in the 5 s he can close ~20 m. With him within `FOLLOW_CATCH_LET` (1.2 s) it does not dash through the wood (it lets itself be caught), and near a catch it prefers open ways (`FOLLOW_W_OPEN`), so a catch does not need a crash (4.0.4).
* Tests: `boostOrbCatchesTheFollowOrbOnlyWhenNear` (not from afar, not without the Boost orb, counted once per catch, the glitch runs and ends, it flees), `boostOrbAddsAQuarterToTheRunnerAndIsOneOfFourKinds`; the run off after it: `FollowBehaviorTest.theRunOffAfterACatchNeverLosesIt`.

## The Boost orb's screen effect (4 Dec)
* While the +30 % lasts the picture has a focus: a regular circle in the middle of the screen (up to 0.20 screen heights from the centre) stays sharp and clear, and outside it the glitch's purple/green colour split and a trace of blur come in smoothly to the edge (0.50 screen heights from the centre: the top and bottom edge, and further out the sides): not strong, but visible. The effect comes in over 0.4 s as the orb is picked up (`BOOST_FX_RAMP`), holds, and goes out over the last 0.4 s (`boostFxEnvelope`).
* Where: the existing full-screen effect pass (`Shaders.postFs`, uniform `uBoostFx`, set in `PostFx`): no extra pass, no extra texture. Per pixel, while the effect is on: a length, a smoothstep and a few multiplications; the edge gets the existing blur and colour-split taps (so its cost is that of a hit's glitch, only at the edge); while it is off the whole block is skipped by one condition. At the edge the glitch adds 1.6 x the edge weight and the blur 0.14 x: it is the very glitch of a tree hit (the purple/green colour split, a hit's peak is 1.8), only at the edge and held for the 5 s (first 1.0 and a circle of 0.30-0.62, which was not visible enough; now 1.6 and 0.20-0.50). There is no wave or slide of the picture (one was tried in between and dropped: the normal glitch has none). The first version (0.32 and 0.05) was too faint on the dark forest: a colour split needs contrast to show.
* Developer settings: "Boost screen effect" (0-200 %, default 100; `Tuning.boostFx`, `DevTuning.boostFx`, kept as `dev_boostfx`; "Reset to default" sets it back): 0 switches it off, 200 doubles it.
* Tests: `BoostFxTest` (the envelope: only for the Boost orb, 0 at the ends, 1 after 0.4 s, rising; and the shader has the uniform, the circle and the skip). To judge by eye on the device: the strength (1.6 / 0.14) and the circle (0.20-0.50) are what to tune by eye.


## Colours of the orbs: the glass and the inner ripples (6 Dec)

Every orb has two colours, both in `Palette`, and both can be tuned in GameStudio (Gömbök / Követő):

| Orb | Glass (and halo, light) | Inner ripples |
|---|---|---|
| Freezer | `freezer` | `freezerVeil` |
| Ghost | `ghost` | `ghostVeil` |
| Shockwave | `shock` | `shockVeil` |
| Boost | `boost` | `boostVeil` |
| Follow orb | `followOrb` | `followVeil` |

- The ripples (the thin veils that flow inside the glass, `Shaders.ORB_FS`) used to be one fixed neon lemon for all the orbs: they now take `uVeil`, set per orb
  in `GameRenderer.drawFlowOrbs` (`orbVeil`). The default of every ripple colour is that same lemon (`0xeaff61`), so the flow looks as it always did until a colour is changed.
  Where the ripples are dense they still go to white.
- The Follow orb's colour was the gate/black-hole `ember`; it has its own `followOrb` now (`0xff1a10` since 3.0.0; it was `0xff2a1a`), used for its glass, its halo and the light it
  throws. While it is caught and slid apart, the two halves use the Ghost and the Shockwave orb's colours and ripples.
- A ripple colour can be as dark as black: a dark colour does not go to white where the ripples are dense and it absorbs light (the glass darkens and turns more opaque
  there), so black ripples show as black bands. A bright colour (the lemon default) looks exactly as before.
- The Follow orb also has black ink flowing inside its red glass: `ORB_FS` has a `uInk` uniform (0 for the power-up orbs, set to 1 for the Follow orb in
  `GameRenderer.drawFlowOrbs`). The ink is a second set of the same ripples (the same field, turning and ray steps, offset in space and time and without the speckle);
  where it adds up the pixel turns opaque black, with a soft ramp so the edge is feathered. At `uInk = 0` the shader draws exactly as before.

## The first time

One thing at a time, when it is needed (6.8.0). `lessonFor` in `sim/Lesson.kt` says which (`Card`) from what he has seen and what is going on (`Situation`), `ui/LessonUi.kt` draws it, `GameEngine.teach` slows the game down meanwhile and sees whether he has done it.

| Card | When | Until |
| --- | --- | --- |
| `TILT` / `TOUCH` | a run begins (tilt: in a race after the gas, if no run has shown it) | he has steered as hard as `LESSON_TURN` for `LESSON_TURNED` s |
| `HIT` | `LESSON_HURT` s after the first hit | the ring has filled up (`ringAt`), was full, and is back at what it is |
| `BOOST` | on the grid, the ring filled for him (`LESSON_COUNT`, then `LESSON_WAIT`) | the double tap, which is his start; a time against the clock gets no boost for nothing |
| `GAS` | that boost has burnt out | he has held the right half |
| `DRAG` | touch steering in a race, after the gas | he has dragged the finger |
| `BRAKE` | he is too fast for a bend ahead (`tooFast`, `LESSON_BEND`), or `LESSON_BRAKE` s | he has held the left half |

At least `LESSON_BETWEEN` s lie between two of them, at full pace. Nothing counts in the first `LESSON_LEAST` s (he has to read), and after `LESSON_LONGEST` s it ends by itself. With friends nothing slows down or waits: each lies there `LESSON_LIVE` s, hardly darker, the gas during the countdown, the boost when its ring is full.
What he has seen is kept as bits in the settings (`taught`: 1 tilt, 2 touch, 4 the hits' ring, 16 boost, 32 gas, 64 brake, 128 touch in a race; 8 is all of a race at once, as the versions up to 6.7.0 wrote it); they go with the app's data, so it all comes again only after a fresh install or when that data is deleted.
The darkness is `VEIL`.
