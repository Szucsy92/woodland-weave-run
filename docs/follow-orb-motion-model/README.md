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

## v11: letting the runner close in, without waiting for him (`v11/`)

`v11/orbsim.py` is a fuller model of the *current* rules (pace controller, route waves, away cone, look-ahead, wedge check) with a pursuit player, and it
measures what the user sees: share of time closer than 10 m / farther than 22 m, passes (the orb ahead -> behind), time abreast, bearing rate.
Run: `cd docs/follow-orb-motion-model/v11 && PYTHONPATH=. python3 cmp.py` (about 2 min).

Findings (4 seeds x 3 levels x start/top pace, 50 s):

| rules | close <10 m | passes | wedges |
|-------|------------:|-------:|-------:|
| v10 (constant gap ~15-21 m) | 1.4 % | 0 | 5 |
| lure slows to 0.85 x runner | 5.2 % | 1 | 9 |
| lure at >= 0.97 x runner, ends at 1.35 x catch distance (**v11**) | 3.2 % | 1 | 9 |

- Waiting (the orb slower than the runner) is what lets him run up to it and past it, so it ends behind him. v11 therefore never goes below 0.97 x his
  pace while it lets him come closer, ends that phase at 1.35 x the catch distance or when it is less than 4 m ahead of him, and then opens the gap
  4 m wider than the cruise gap (`FOLLOW_RECOVER_ADD`) before it cruises again.
- Winding grows with the distance (from 11 m, full at 21 m); inside 22 m the look-ahead charges more for a heading off "straight away" (up to 2.8 vs 1.2).
- The model's player is a perfect chaser and the model has no escape planner or intro, so absolute numbers are only a guide.

Ideas from the older docs, not done: the pinch walls of `follow-orb-stuck-fix` (two trunks with no gap between them as one obstacle; the grid
planner `orbPlanEscape` covers it now), `orbFreeRun`/`orbEscape` (dead code, removed in v8, so its README describes code that is gone).
Idea not done: a direction hysteresis for the near flee (keep the side it fled to for ~2 s) if CI logs show it flipping sides.
