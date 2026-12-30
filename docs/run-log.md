# Run log (diary of every run)

Settings -> tap the version number five times -> Developer settings -> **Run log** (off by default; while it is off nothing is recorded) -> *Save .txt* (the system's "save as" asks where) / *Clear*. The diary is kept in the app's own file (`run-log.txt`, it survives
closing the app) and holds the latest runs (the oldest are dropped past ~400 KB, about 20 Follow runs). Nothing leaves the phone by itself.

Every start of a game opens a block:

    # Woodland Weave Run - run log, saved 2026-12-08 22:10:05 v4.0.0(935), 3 runs, 120 KB
    === RUN 2026-12-08 22:06:30 v4.0.0(935) mode=FOLLOW level=HARD treeGap=0.69 accel=90.0 startSpeed=10.2 maxSpeed=17.5 plan=1 side=-3.6
    t=12.25 d=103 v=9.8 h=+12 | gap=17.5 ahead=17.2 side=-3.1 brg=-10 ov=10.4(x1.06) beh=DRIFT om=+0.12 free=24.0 hits=0 o=(-3.4,-120.0) oh=+20 me=(-1.0,-103.0) w=+4 tr=-
      t=14.0 [22:06:45] BEHAVIOUR DRIFT -> FLEE gap=11.0
      t=31.2 [22:07:02] HIT #1 at (123.0, -456.0) orb gap=9.8
      END t=47.0 [2026-12-08 22:07:18 v4.0.0(935)] distance=563 m hits=5 reason: too many hits (5) closest sampled orb gap=7.1 m

**Build and date-time (4.0.0):** the build (`vVERSION(build number)`, the GitHub Actions run number) and the wall-clock date-time are always recorded: on the
`=== RUN` header, on the `END` line, the time of day on every event line (`[22:06:45]`), and on the first line of the saved file. The saved file's suggested
name carries them too (`woodland-run-log_v4.0.0-935_2026-12-08_22-10.txt`).

A Follow line (4 a second; other modes 1 a second, `t d v h hits`):
- `t` seconds of the run, `d` metres, `v` runner pace (m/s), `h` his heading in degrees (+ = to the left).
- `gap` distance to the orb, `ahead` how far in front of him along his heading (negative = behind), `side` + = to his right,
  `brg` bearing of the orb from his heading (+ = left, the same as the edge glow).
- `ov` orb pace (and its ratio to his), `beh` WIND / DRIFT / FLEE, `om` its turning rate (rad/s), `free` how far its look-ahead found the way free (m).
- `o=(x,z)` the orb's own place and `oh` its heading (degrees; since 4.0.0: a stretch of the log can be replayed from them).
- `me=(x,z)` his place, `w` his turning rate (deg/s, + = left) and `tr=edge/bearing` the nearest trunk within 5 m in front of him (edge distance in m, bearing in degrees,
  + = to his left; `-` = none). While a trunk is that near the lines come every 0.1 s, so that his whole dodge is on record.
- Tags at the end: `TOWARD` (the orb is heading back at him, within 30 m), `BEHIND` (more than 3 m behind him), `intro`, `esc` (escape path), `ghost` (slipping between trunks),
  `ghost-through` (pinned between touching trunks: through the wood), `far-wait` (past 34 m, the grace before the run ends; see docs/follow-orb.md). `pu=GHOST` (or `FREEZER`, `SHOCKWAVE`, `BOOST`): the power-up he has.
- Events between the lines (each with the time of day): behaviour changes, escape / ghost escape, the lens kicks (`INTRO kick` as it passes him at the start,
  `NEARLY CAUGHT`, `CATCH kick` as it runs off after a catch; since 4.0.5 named apart), catches, hits, the end of the intro, the end of the run and why.

To read a video against it: the `t=` of the moment (the distance counter `d` is on the screen), then the lines just before: `brg`, `ahead`, `beh`, `om`.

Since 5.1.0 also: `HOLE`, `PORTAL to <sight>` (with how long the throw waited for the ground there) and `OUT of the hole` in Freeroam; `SIGHT it flees to <sight>` and `SIGHT reached` in Follow. The sights are named by kind and number (`fall22`, `water33`; `world/Sights.kt`).

## What the phone can do (`AUTO`, `fokok`; 8.8.1)

- `AUTO menet közben / futások között / takarásban: <before> -> <after>; ... load 131 %, késő 31 %`: the game has gone over to another step of its ladder (`gl/AutoTune.kt`): in a run, between two, or where nobody sees it (behind a panel or the film of a start). `load` is how far apart the pictures came against how far they should have.
- `fokok 60 képnél (a megnyitás óta): 1.00/2: 3120 kép, 0.1 % késő, átlag 16.7 ms; 1.25/0: 31 kép, 84.0 % késő, átlag 27.3 ms | most 1.00/2, a legjobb, amit nem bírt: 1.25/0, tiszta futás 38 s`: how every step (pixels per dp / effects taken back) has done since the app was opened. A step that is too much shows by its mean **how long the phone needs for a picture** there: that, not the GPU times, is the room there is. On a GPU that draws in tiles (Mali, Adreno) the passes overlap, and their sum is more than the frame.

## Loading and frame times (6.0.1 and 6.0.2; off since 6.0.3)

The hitches are found, so nothing of this is written any more. With `LoadLog.ON = true` it is back, in every run, **also while the Run log is switched off** (*Save .txt* is there then too). `diag/LoadLog.kt`. The numbers are only added up on the game's thread, the lines are made on another.

- `LOADED before the start:` what the menu has loaded since the last run, the biggest amount in one frame, the late frames there.
- `LOAD t=12.1 fps=57.6 worst=62.6ms late=1 game=0.1 drawing=0.7 | loaded ground 9x 291 kB (most 38 kB, 0.2 ms), ... | every frame 68 kB | aside ground 30.4ms | screen=120Hz scale=0.75 lite=0 gc=1/0ms heat=0 at=(x,z) v=11.4`, once a second: pictures a second, the slowest frame, the late ones; the game's reckoning and the drawing (means, ms); what was loaded in how many pieces, all of it, the biggest and the slowest piece; what goes to the GPU in every frame anyway; what other threads worked out; the screen's own rate (6.0.2; the pictures come at 60 whatever it is, or at 120 if he has set it so), the picture's scale and the easing level; how often the memory was cleared up and how long the game stood still for it; how hot the phone is (0-6); where he is.
- `HITCH t=11.49 62.6 ms: game 0.1, drawing 0.7, waiting 61.8 | loaded ground 1x 38 kB ... | the frame before ...`: a late frame, more than one and a half times what a frame may take (25 ms at 60 a second) and than the frames of late took; at most 150 a run. *Waiting* is what is neither reckoning nor drawing: the GPU, or the phone itself.
- `LOADS of the run`, at its end: for each kind the pieces, the biggest and slowest, and **how many of the frames it was loaded in were late**, next to the same for the frames in which nothing was loaded. A kind with a much higher share is the one to cut smaller; if the shares are alike, it is not the loading.

Kinds: ground, hill shade, far hills, cave, lava, lake, course, soil texture, trees chosen (which stand round him), trees placed (their places), shapes, shaders, picture size, `WAITED for ground` (the ground was not ready and the game stood still for it: should never be there).
