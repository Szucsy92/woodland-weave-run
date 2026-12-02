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
