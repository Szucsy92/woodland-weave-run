# Modes, the Survive intro and the power-up orbs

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

## The Boost orb (the fourth)
* Lemon yellow (`Palette.boost`, 0xFFE81A), the same sphere, halo and screen frame as the others. It adds 25 % to the runner's pace, whatever it is at the moment (`BOOST_FAST`, also over the level's top speed), for `POWERUP_DURATION` (5 s). The Follow orb does not speed up with it (`runnerPace` is without the Boost): that is how he can catch it, see below.
* The four kinds come in proportion to their rates (a quarter each; `powerUpRate` is the sum over four). Developer settings: a "Boost" occurrence slider (0 = never), reset with the others.

## Tests
`SimulationTest`: `surviveOrbRushesPastBeforeTheRedGlow` (one kick, in the dying light, from ahead, passes on its side, never in a trunk, gone at the red), `surviveOrbAlternatesItsSide`, `classicAndSurviveCanTurnAnyWay`, `boostOrbAddsAQuarterToThePaceAndIsOneOfFourKinds`. Written without compiling or running anything here: the limits (a pass between 1 and 10 m abeam, farthest > 30 m) are estimates.

## Catching the Follow orb with the Boost orb
* While the runner has the Boost orb the Follow orb can be caught: when the gap is under `FOLLOW_CATCH_REACH` (3 m). It counts (`Simulation.catches`; the HUD in Follow mode shows, in lemon yellow, the catches of this run and of all runs, `Settings.totalCatches`, kept in the DataStore as `total_catches`; the run log has a `CAUGHT #n` line).
* It is never caught for good. First it glitches: for `FOLLOW_CATCH_FX` (0.5 s) it slides apart sideways ONCE, one green copy to the left and one purple copy to the right (the ghost and shockwave colours), each by one sphere radius so that half of it sticks out of the orb, and back together, one smooth out-and-in (`orbCatchSpread`, no growing, no jitter), keeping the runner's pace meanwhile so it stays just in front of him. Only the orb glitches. When it has formed again: the lens kick and its sound (`foKick`; the screen glitch stays off), a push of pace (`foBoost` 0.30), and it scurries off farther than a near catch sends it: for `FOLLOW_CATCH_RUN` (6 s) it aims `FOLLOW_CATCH_FAR` (14 m) beyond its cruise gap, up to `FOLLOW_CATCH_SPRINT` (30 %) faster than the runner really goes (the Boost included); no near-catch kick meanwhile. It cannot be caught again before the gap has been `FOLLOW_CATCH_REARM` (12 m).
* The rules that kept the orb away (3 Dec, 16:56: it hurries from 15 m, `FOLLOW_CLOSE_PUSH`, and its pace may be up to 1.30 x his) are off while he has the Boost orb and it is not running for its life: its pace is then at most 1.04 x his normal pace (`FOLLOW_BOOST_RATIO`), he is 1.25 x, and he gains ~2 m/s: in the 5 s he can close ~10 m, so it takes a good moment to catch it (a bend or a trunk that slows the orb).
* Tests: `boostOrbCatchesTheFollowOrbOnlyWhenNear` (not from afar, not without the Boost orb, counted once per catch, the glitch runs and ends, it flees), `boostOrbAddsAQuarterToTheRunnerAndIsOneOfFourKinds`. Not compiled or run here.

## The Boost orb's screen effect (4 Dec)
* While the +25 % lasts the picture has a focus: a regular circle in the middle of the screen (up to 0.30 screen heights from the centre) stays sharp and clear, and outside it the glitch's purple/green colour split and a trace of blur come in smoothly to the edge (0.62 screen heights from the centre, the corners): not strong, but visible. The effect comes in over 0.4 s as the orb is picked up (`BOOST_FX_RAMP`), holds, and goes out over the last 0.4 s (`boostFxEnvelope`).
* Where: the existing full-screen effect pass (`Shaders.postFs`, uniform `uBoostFx`, set in `PostFx`): no extra pass, no extra texture. Per pixel, while the effect is on: a length, a smoothstep and a few multiplications; the edge gets the existing blur and colour-split taps (so its cost is that of a hit's glitch, only at the edge); while it is off the whole block is skipped by one condition. At the edge the glitch adds 0.32 x the edge weight and the blur 0.05 x (a hit's punch is ~1+).
* Developer settings: "Boost screen effect" (0-200 %, default 100; `Tuning.boostFx`, `DevTuning.boostFx`, kept as `dev_boostfx`; "Reset to default" sets it back): 0 switches it off, 200 doubles it.
* Tests: `BoostFxTest` (the envelope: only for the Boost orb, 0 at the ends, 1 after 0.4 s, rising; and the shader has the uniform, the circle and the skip). Estimates, not compiled or run here: the strength (0.32 / 0.05) and the circle (0.30-0.62) are what to tune by eye.
