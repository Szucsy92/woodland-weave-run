# Follow orb: a model to compare motion rules

`world.py` is the forest generator of `Simulation.kt` in Python (it reproduces the 426 trees of the layout test exactly). `sim.py` plays the orb
against a simulated player (he follows the orb's trail with a reaction of 0.12 s, steers at most as FREEROAM_TURN allows, and never hits a trunk) and
measures a run. `cmp.py` compares configurations over levels and seeds:

    python3 -c "import cmp; cmp.go({'old':('old',{}),'new':('roll',{})}, ['EASY','NORMAL','HARD'], 8)"

Models: `old` = the rules before the look-ahead (reactive avoidance, gap band x boost speed), `spd` = old avoidance + new speed, `spdz` = + weave only far,
`roll` = look-ahead avoidance + new speed + weave only far (this is what `orbLookAhead` and the new pace in `Simulation.kt` do).
It is a model, not the game: no escape planner, no intro, a simplified slide round a trunk.

Result (8 seeds x start pace / top pace per level, 50 s each = 800 s per level):

| level  | model | lost | wedges | trunk contacts | behind % | top pace x runner | max accel m/s2 |
|--------|-------|------|--------|----------------|----------|-------------------|----------------|
| EASY   | old   | 3    | 11     | 2916           | 6.1      | 1.56              | 21             |
| EASY   | new   | 0    | 0      | 82             | 0.0      | 1.17              | 3.5            |
| NORMAL | old   | 0    | 31     | 5308           | 0.0      | 1.47              | 29             |
| NORMAL | new   | 0    | 5      | 666            | 0.0      | 1.22              | 3.5            |
| HARD   | old   | 3    | 17     | 5446           | 6.2      | 1.56              | 24             |
| HARD   | new   | 0    | 7      | 933            | 0.0      | 1.25              | 4.0            |

("new" = look-ahead with wf 8, L1 1.8, wa 1.2; wedges that remain are at the top pace of the denser levels, where the turning radius that matches the
runner's own (v / (0.85 x 1.5 rad/s)) is larger than the gaps between trunks.)

## v11: three behaviours (`v11/`)

The user's wish: it lets the runner come closer and then moves away; winding only when far; near, it flees away from him without ever getting behind
him or circling; no waiting. v11 chooses one of three behaviours from its distance (with hysteresis): WIND (far, > 20 m, full route waves), DRIFT
(middle, a straight calm way, aims to let him in to ~1.3 x the catch distance) and FLEE (< 1.4 x the catch distance until 1.9 x: no weave, the look-ahead
charges more for any heading off "straight away", the gap goal opens to cruise + 2 m). The pace ratio never goes below 0.95 (v10: 0.85, which was the
"waiting" that let him run up to it and past it).

`v11/orbsim.py` models the rules of v10 with a pursuit player (`PYTHONPATH=. python3 cmp.py`, ~2 min). 3 seeds x 3 levels x start/top pace, 50 s:

| variant | far >22 m | close <10 m | passes | abreast (s) | wedges |
|---|--:|--:|--:|--:|--:|
| v10 | 2.5 % | 1.4 % | 0 | 0 | 5/24 runs |
| three behaviours (**v11**) | 9.7 % | 1.4 % | 0 | 0 | 6/18 runs |
| ...with the heading cone and the hard turn of an earlier try | 12 % | 5 % | 2-3 | 1.7 | 20-24 |
| ...letting him in closer (drift 1.0-1.1, flee 1.2-1.25) | 0 % | 3.4-4.7 % | 1 | 0.7-2.5 | 12-14 |

Letting him in closer and the stronger turn towards "straight away" both made it pass him or wedge more in the model, so v11 keeps the safe setting;
the model's player is a perfect chaser (it overstates how often he gets close). Tuning knobs: `FOLLOW_DRIFT_GAP`, `FOLLOW_FLEE_IN/OUT`, `FOLLOW_FLEE_AWAY`.
Not done: a side hysteresis for the flee (keep the side for ~2 s) if the CI lines show it flipping.

### v11c: the aim follows his heading (after a video of the three-behaviours build)

The video showed the orb going off to his left from 460 m and ending abeam and behind him while he ran straight on: "straight away" along the
line from the runner carries it more and more sideways when he does not turn after it. The pursuit player of the model always turns after the orb and
hides this, so `orbsim.py` got a `lazy` player (a third of the steering, 0.4 s late). Over 18 runs (3 seeds x 3 levels x start/top pace):

| aim | passes | behind % | orb lost | pursuit player |
|---|--:|--:|--:|---|
| along the line (v11) | 4 | 1.6 | 3 | unchanged |
| bent towards his heading, from 20 deg, up to 35 deg (v11c) | 2 | 1.4 | 2 | unchanged |

The gain is modest in the model; `FollowBehaviorTest.followOrbStaysAheadOfAPlayerWhoTurnsLate` watches it in the game (the lazy player). Knobs:
`FOLLOW_LEAD_FROM`, `FOLLOW_LEAD_GAIN`, `FOLLOW_LEAD_MAX`.

### v11d: closer (about 28 %), more winding

After the first real logs (the orb was 17-23 m away at most of the time): the cruise gap 15 -> 11 m (FOLLOW_GAP), +3.5 -> +2.5 m at the top pace, the
settling-in +2.5 -> +1.8 m, the breathing +-1.5 -> +-1.1 m; the orb is lost at 34 m (was 45). The behaviours are cut to the new distances: FLEE below 1.15 x the
catch distance (9-14 m), out at 1.6 x (never above cruise + 2.5 m), WIND above cruise + 3 m (it was a fixed 20 m); the route waves 0.45 -> 0.6, in DRIFT
0.35 -> 0.6, in FLEE 0 -> 0.2. In the model (pursuit player, 3 seeds x 3 levels x 2 paces, 60 s) the mean gap went 18.1 -> 13.6 m (-25 %) and the time over 17 m
from 9.5 % to ~0.5 %. The price: a closer orb is caught up with more easily, so more passes (0 -> 1-3 of 18 runs with a perfect chaser) and wedges (9 -> 14-20).
`FollowBehaviorTest` now fails when the orb goes farther than 26 m (`Limits.maxGap`).

### v11e: a pocket with the runner close is left by a straight dash (after the run log of a HARD game, 3340 m)

The game was good until 234 s: the orb flew at 15 m/s into a bay of trunks (the free way fell 19 -> 12 -> 9 -> 6 -> 3 -> 0 m in a second), was pinned
(0.3 m moved per quarter second), and the wedge check planned a way out only when the runner was 8.5 m behind it: the planned way (a curve round the
pocket, with a turning circle of ~10 m at that pace) could not be flown in the 0.57 s he needed, he ran past and the orb ended behind him (lost at 34 m).
An earlier escape in the same run, planned at 11.8 m, worked. Now, when the runner needs less than 0.6 s to cover the gap (gap - 3 m < 0.6 x pace; 12 m
at 15 m/s) and the orb is ahead of him, the wedge check does not plan a way: it starts the straight dash through the trunks at once (`startGhostEscape`),
and a way already being flown turns into the same dash when he gets within 0.5 s (`FOLLOW_GHOST_TTC`, `FOLLOW_GHOST_SWITCH`). The dash keeps the orb
ahead of him (it moves at his pace through the trunks), which a plan out of a pocket that opens towards him cannot.
Tried and left alone: more winding in FLEE with a growing gap (the model, 2 seeds x 3 levels x 2 paces: sudden turns 22 -> 24-27, wedges 12 -> 8 with the
perfect chaser but 5 -> 6-9 with the lazy one; inside the noise, so the weave stays as it is, the log showed the orb well behaved).
