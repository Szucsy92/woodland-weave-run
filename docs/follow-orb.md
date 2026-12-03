# The Follow orb: how it moves (final design)

Everything is in `sim/Simulation.kt` (`stepFollowOrb` and the functions around it); the tests are `FollowBehaviorTest.kt` and `SimulationTest.kt`. The
older notes and models are kept in `follow-orb-motion-model/` (history only). Run logs of real games (Hard level) tuned every number below.

## Goal
A living light ahead of the runner: it winds and turns, plays, flees when he comes close, never comes at him or behind him on purpose, never wedges,
and does not go through a trunk unless it is the last resort. Its speed is never a jerk.

## Parts, in the order a run meets them
1. **Intro** (`introAhead`, `placeIntroOrb`, `nudgeIntroOrb`): scripted in the runner's frame, `FOLLOW_INTRO_TIME` = 3.3 s. The orb starts behind him, passes
   beside him (slowly, `FOLLOW_BESIDE_FROM..TO`), is invisible until it is 1 m ahead, and glides to `FOLLOW_START` (14 m) with a long easing tail (no brake). Its sideways path is a quintic ease with a sin-squared swing (no sideways speed at either end); a trunk in its way is looked for 22 m ahead, the give is smoothed (2/s) and limited to ~2.4 m/s.
   While it is scripted it looks 12 m ahead: a trunk in its way bends its path sideways from afar (`lead`, an even arc), and the nudge is smoothed (2.6/s).
   The hand-over gives the orb the runner's heading and turning rate and starts its route ease-in (`FOLLOW_INTRO_AGE`).
2. **Pace**: a ratio controller (`ratio = 1 + GAIN * (gapGoal - gap)`, clamped 0.95..1.22) with a gap rhythm. The gap goal glides between behaviours (no jump).
   It eases off by up to 12 % (+15 % in a bay) when a trunk is near ahead, smoothly by the free length.
3. **Behaviours** WIND (far, full route waves), DRIFT, FLEE (near, flees; no waves), chosen by distance with hysteresis (the FLEE exit is always above its entry).
4. **Route**: sums of waves (`FOLLOW_ROUTE_GAIN`), grown in over 12 s after the intro, scaled by how open the way is, switched every 5-11.5 s (the first one after ~14 s).
5. **Look-ahead** (`orbLookAhead`): 11 arcs scored by free length, away-from-runner, the route wish and steadiness. In the open it never turns sharper than
   `FOLLOW_OPEN_TURN` (1.1 rad/s, the runner's own 90th percentile).
6. **Turn episodes** (`followTurnEpisode`): in the open it turns off its heading by ~12-45 degrees (smaller near the runner, bigger far from him), holds it
   (long when far), and turns back by exactly as much (not to a "middle"). The wish is low-passed, so the way off and the way back are one curve, never an S.
   An episode ends at once in a bay (free < 10 m), a close flee, an escape.
7. **The runner's rhythm** (`foEnergy`, `foPulse`, `foLeadDir`): a slow measure of how lively he steers makes the episodes a little bigger / more frequent;
   a turn he has stuck to (0.6 s) chooses the side of the next episode (it looks as if it leads him); the same turning rate pulses the orb's light (+14 %).
   None of it steers the orb directly: he cannot drive it, and it never turns at him.
8. **Bay** (`foBayT`): when every way ahead ends within 8 m (0.75 x its speed above 10.7 m/s: 11 m at the top pace) for 0.3 s while it is going at speed, it plans its way out at once (`orbPlanEscape`, a grid search),
   not after it is pinned.
9. **Wedge and escape**: pinned between trunks -> a planned escape path (three tries, each roomier), followed by pure pursuit with the turn eased.
   Only when the third is blocked as well, or the runner is about to catch it in the pocket: the **ghost dash** (1.8 s, up to 3 s while still inside a trunk; not again within 3 s of one - a planned way out is tried first; the runner counts as "about to catch it" at 0.4 s of his pace, not 0.6).
   The ghost keeps one heading (never a point it can circle), at most ~70 degrees off the way it faces and through as few trunks as possible (13 headings are tried).
10. **Nearly caught**: `FOLLOW_CATCH` = 7.4 m (grows with the pace). The warning is a lens kick plus `foAlert`: the orb's light and halo grow from 1.6 x the catch
    distance to the catch reach (fast up, slow down), so the danger is seen before it is felt.

## Camera
The eye is the runner's position, swaying and leaning. `keepEyeOutOfTrunks` (GameEngine) keeps it at least 0.22 m from the bark, so beside a trunk the near
plane (0.1 m) never cuts it open.

## Run log (developer settings)
Off by default. Settings -> tap the version five times -> Developer settings -> **Run log** On; then *Save .txt* / *Clear*. While it is off nothing is
sampled or written (`RunTrace.enabled`). The format is in `run-log.md`; it records the orb and the runner's own way (`me`, `w`, `tr`).

## Tuning notes (from the logs)
* The runner steers towards the orb with a lag of 0.5-1 s, weaves with a half period of ~1.9 s and ~45 degrees; most of his hits are on a straight run.
* A fast, dense Hard forest is the critical case: the escape plan must start before the pocket (the bay rule), the ghost is rare (~1 %).
* The constants are named `FOLLOW_*` at the top of `Simulation.kt`; change one at a time and read the next log (`TURN`/`turn-off`/`turn-back`, `esc`, `ghost` tags).

## Log of 08:25 (3rd of December), what it changed
* 7.4 s of ghost (two dashes, ~100 m through the trees): the dash is shorter (1.8 / 3 s), the "runner too near" test is 0.4 s of his pace, a second dash within 3 s tries a planned way first.
* The bay is found earlier at the top pace (the free way at 15 m/s is 1 s long at 15 m).
* A planned way whose target stays more than ~57 degrees off the heading for 0.9 s is given up (it had circled at 2.5 rad/s for 3 s); the escape pace drops only to 0.92 x his.
* The intro's sideways jerk (~7 m/s for half a second as a trunk came into range) is gone: longer look-ahead, rate limit, smooth ends.

## Log of 14:24 (3rd of December), what it changed
* Normal: a third of the run was straight (|turning rate| < 0.08 rad/s), up to 3.8 s in one go, also while the free way shrank 27 -> 6 m; the late bay led to 3 ghost dashes (one threw it 11 m sideways). Hard: no ghost, same straightness.
* Sway: a slow wave (`FOLLOW_SWAY`, periods ~6 s and ~3 s, ~20 deg) is added to the steering wish, also in a flee, fading near trunks. Straight is left to balancing.
* Early, gentle dodge: the look-ahead arcs pay `FOLLOW_W_GENTLE` x (turn/cap)^2, so of the free arcs the gentlest wins: the dodge starts ~30 m ahead as a curve, with no quick zigzag.
* Ghost: the dash heads at most `FOLLOW_GHOST_SWING` = 0.7 rad off the way it faces (was 1.2).
* Intro: 3.9 s (was 3.3), the visible pass 1.25 s (was 0.85); its pace is 0.92 x his at the start and picks up (~1.06 x) towards the hand-over.
* Tests: `followOrbIsRarelyStraightAndNeverForLong` (< 22 % straight, no stretch over 2.5 s), `followIntroStartsSlowAndPicksUp`. The limits are estimates; nothing was compiled or run here, so read the first test run and adjust them.
