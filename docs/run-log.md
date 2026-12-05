# Run log (diary of every run)

Settings -> tap the version number five times -> Developer settings -> **Run log** (off by default; while it is off nothing is recorded) -> *Save .txt* (the system's "save as" asks where) / *Clear*. The diary is kept in the app's own file (`run-log.txt`, it survives
closing the app) and holds the latest runs (the oldest are dropped past ~400 KB, about 20 Follow runs). Nothing leaves the phone by itself.

Every start of a game opens a block:

    === RUN 2026-12-02 14:50:12 v1.2(34) mode=FOLLOW level=NORMAL treeGap=0.63 accel=110.0 maxSpeed=14.0 plan=1 side=3.2
    t=12.25 d=103 v=9.8 h=+12 | gap=17.5 ahead=17.2 side=-3.1 brg=-10 ov=10.4(x1.06) beh=DRIFT om=+0.12 free=24.0 hits=0
      t=14.0 BEHAVIOUR DRIFT -> FLEE gap=11.0
      t=31.2 HIT #1 at (123.0, -456.0) orb gap=9.8
      END t=47.0 distance=563 m hits=5 reason: too many hits (5) closest sampled orb gap=7.1 m

A Follow line (4 a second; other modes 1 a second, `t d v h hits`):
- `t` seconds of the run, `d` metres, `v` runner pace (m/s), `h` his heading in degrees (+ = to the left).
- `gap` distance to the orb, `ahead` how far in front of him along his heading (negative = behind), `side` + = to his right,
  `brg` bearing of the orb from his heading (+ = left, the same as the edge glow).
- `ov` orb pace (and its ratio to his), `beh` WIND / DRIFT / FLEE, `om` its turning rate (rad/s), `free` how far its look-ahead found the way free (m).
- `me=(x,z)` his place, `w` his turning rate (deg/s, + = left) and `tr=edge/bearing` the nearest trunk within 5 m in front of him (edge distance in m, bearing in degrees,
  + = to his left; `-` = none). While a trunk is that near the lines come every 0.1 s, so that his whole dodge is on record.
- Tags at the end: `TOWARD` (the orb is heading back at him, within 30 m), `BEHIND` (more than 3 m behind him), `intro`, `esc` (escape path), `ghost` (slipping between trunks),
  `ghost-through` (pinned between touching trunks: through the wood), `far-wait` (past 34 m, the grace before the run ends; see docs/follow-orb.md). `pu=GHOST` (or `FREEZER`, `SHOCKWAVE`, `BOOST`): the power-up he has.
- Events between the lines: behaviour changes, escape / ghost escape, near catches, hits, the end of the intro, the end of the run and why.

To read a video against it: the `t=` of the moment (the distance counter `d` is on the screen), then the lines just before: `brg`, `ahead`, `beh`, `om`.
