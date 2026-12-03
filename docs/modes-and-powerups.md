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
* Lemon yellow (`Palette.boost`, 0xFFE81A), the same sphere, halo and screen frame as the others. It adds 25 % to the runner's pace, whatever it is at the moment (`BOOST_FAST`, also over the level's top speed), for `POWERUP_DURATION` (5 s). The Follow orb's pace follows his (`runnerPace`).
* The four kinds come in proportion to their rates (a quarter each; `powerUpRate` is the sum over four). Developer settings: a "Boost" occurrence slider (0 = never), reset with the others.

## Tests
`SimulationTest`: `surviveOrbRushesPastBeforeTheRedGlow` (one kick, in the dying light, from ahead, passes on its side, never in a trunk, gone at the red), `surviveOrbAlternatesItsSide`, `classicAndSurviveCanTurnAnyWay`, `boostOrbAddsAQuarterToThePaceAndIsOneOfFourKinds`. Written without compiling or running anything here: the limits (a pass between 1 and 10 m abeam, farthest > 30 m) are estimates.
