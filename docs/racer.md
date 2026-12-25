# The race (Weave Racer)

(The Racer tab of Woodland Weave Run since 5.0.0: the whole of Weave Racer 3.0.1. Its fog is a slider in the developer settings, `courseAir` / `Tuning.raceFog`: 0 = the clear air of 3.0.1, 100 = about 60 m of sight, 50 as it comes (30 before 5.2.0). Its light, shadow and fog are the wood's own code since 5.2.0: docs/light.md. It keeps its own time of day.)

## The course
See `docs/racer-courses.md`. `RaceTrack` (sim/Race.kt) holds the one in play. A closed course has laps (`CourseSpec.laps`), an open one is a single run from the start line to the finish (`RaceTrack.start`, `goal`); the HUD shows laps or per cent. Records are kept per course.
The course is picked on the start card (`ui/CourseCards.kt`, `CoursePick`); in a room the players choose in turn (docs/racer-multiplayer.md).

The way's edges are electric violet lines in the ground. A white-violet bar with light running outwards is a jump's lip. Before a fork, arrows lie on the side it leaves to for 100 m, coloured by where it goes (`Palette.forkHigh` over, `forkLow` below, `forkCover` through), with a column of light at both ends of it. Arrows on the outside announce a sharp corner.

## The boost (5.9.0)
There are no pads on the ground any more. Every orb has an energy (`RaceState.energy`, 0..1): it starts with 0.35, fills by itself in 13 s at full speed (half as fast at a crawl, 1.8 times faster in the air: `RACE_ENERGY_TIME`, `RACE_ENERGY_AIR`), and waits when it is full. `RaceState.fire()` sets it off: 2.4 s of 1.32 x top speed and thrust, while the energy drains. A race of about two minutes has 6 to 10 of them.
- The player sees it as a ring round the pause button (`EnergyRing` in `ui/ForestUi.kt`; round "leave" in a race with friends), between cyan and blue; full, it lights up and breathes, with a short sound and buzz. He fires it with two quick taps on the accelerator side (`doubleTap` in `input/TouchSteer.kt`: a tap of at most 0.22 s and the next within 0.26 s; letting go of a long hold and pressing again is not one).
- Fired, it is not there at once (5.9.3): for 0.34 s (`RACE_IGNITE`) the orb's light rises (`RaceState.flare`), the picture draws in and the view trembles; then the lens kicks (`RACE_SHOT_LENS` 0.6 of the gate's), and for the first 0.45 s the thrust is double.
- The light is the orb's own colour made lighter (`ownLight` in `gl/GameRenderer.kt`, `BOOST_PALE`), on the ball, its glow and its tail, for the player and the rivals alike: nobody turns into another's colour.
- The computer's orbs fill at the same rate and fire on a clear, fairly straight stretch, the better pilots sooner. The network carries all of a boost (6.0.0): its lighting-up, its shot and what is left of it.

## The orb
- It runs on by itself at Woodland's pace (`raceCruise`); the accelerator (right side) is a plus on top, up to `raceTop` 46.8 / 52.3 / 57.8 m/s (a quarter more since 5.5.0: `RACE_SPEED`) on Easy / Normal / Hard, and downhill more. Let go, it keeps its speed but for what the hills give and take. The brake (left side) is gentle and never stops it.
- On the ground it goes where it points, turning at up to 1.5 rad/s; in the air it is steered too.
- A trunk takes no speed and throws nothing back: the orb rolls off the bark. A hard touch makes the orb glitch; the picture hardly bends (`RACE_HIT_LENS` 0.12 of the runner's lens kick), and the music dips half as far as it did.
- Out of the glass pipe (5.9.0): the last 46 m draw its nose along the pipe, the rim cannot throw it, and in the air it rolls level round its own nose in about 1.6 s. OrbMotionTest lets it out at every angle, also upside down.
- It hovers (5.9.0): `orbCentre` lets every orb rise and sink by 0.27 m and drift 0.13 m to the side, each on its own beat, with a fine shiver of the engines. The eye trembles too (`CameraRig.shakeX/Y`): hardly at an even pace, plainly while it pulls away, most in a boost, some 3 pixels of a phone's screen at the strongest (`SHAKE`).
- If it is ever lost (off the way for long, or standing still), it is put back where it last was well on it (`backOnCourse`).

## The race
Before the countdown the course is shown (`sim/CourseTour.kt`, 5.9.3): three flights of 64 m in 3.8 s (`RACE_TOUR`), one in each third of the course, at the best thing it has there (a loop, a twist, a pipe, a leap, a fall, a cave, a bridge, else a wide view).
The eye flies along the course's own line 9.5 m up, lower under a roof, in the middle of a pipe, so it cannot hit anything; CourseTourTest flies all eight. Then it settles from behind the grid into the race's own view. A touch skips it. With friends (6.0.0) all phones show it together, and who skips it waits on the grid.

Countdown 3 s (`ui/CountLetters.kt`), then the clock runs and everybody is shot off the grid (6.5.0): `RACE_LAUNCH_PUSH` m/s2 until `RACE_LAUNCH` of the top speed or for `RACE_LAUNCH_TIME`
 s, pedal or not, the computer's orbs like his own; the orbs flare and the picture springs (`RACE_GO_LENS`). Times driven before 6.5.0 lack it: a new run beats them by about a second.
Against the course for 0.8 s (`RaceState.wrongWay`: the speed against the line, not where the nose points) the HUD says WRONG WAY, with a sound and a buzz every 3 s, until it goes on in the right direction.
 A lap counts only if the far side was passed. After the finish it coasts for 3 s, then the menu shows the result.

## Time trial (6.0.0)
Alone on the course, at the chosen difficulty, against the own best run there: it is a faint orb that cannot be touched (`RivalKind.GHOST`). Every trial driven to its end is written down (`data/Trials.kt`): the best of every course and difficulty for good, of the others the newest 40, a file of some 4 kB each. **My times** lists them: watch, race against it, send it to a friend, delete.

## The race again (6.0.0)
While it is raced every orb's state is kept some forty times a second (`sim/Tape.kt`), and the moments worth seeing again are noted (a place won, a boost, a long leap, a shove, a loop, a waterfall, the finish). After the finish, in every kind of race and trial: **Best scenes** (cut together, slowed down at their moment) or the **laps** one by one.
Eight eyes (`ActionCam` in `sim/Replay.kt`): behind, low, ahead looking back, at the left and right side overtaking, by the way, from above, going round it. They change every few seconds; for each shot the ones that see the orb freely are tried and the best not just used is taken. A button changes the eye by hand. The tape is in memory only: it goes with the next race; a time trial's run stays in the log.

## The sound
Every orb hums with the Follow orb's vibrating hum of Woodland Weave Run (`audio/OrbVoices.kt`): six makes, one for each orb colour (the original, a deep one, a bright one, a hollow one, a purr, and a clear thin one for the pale white). The pitch climbs and falls with the speed. The own hum is full at rest and steps back as the orb gets faster; the others are heard from where they are: from their side, louder near, duller behind, higher closing in and lower going away (`OrbEar`). The old twin engines are gone, and so is the hum that swelled up at a tree hit.

## Rivals (0.2.0)
Since 5.7.0 the computer's orbs look 58 m ahead (`AI_LOOK`) for boulders, crystals and slower orbs on their line, choose a side in time (`AI_PASS`) and take the bends on the inside. They touch rock less than half as often and are about 1 % faster. Crystal clusters are solid for everyone (`crystal()`): an orb rolls off them.

- The grid: slot 0 and 1 side by side 12 m behind the line (2.8 m left and right of the middle), every further pair 12 m back.
- Computer pods (`aiField`): 3 in single player, skill round the difficulty (0.62 / 0.74 / 0.86, spread +-); top speed x (0.90 + 0.12 skill)
  of the player's; they follow a line that wanders across the course (`lane`), take the forks now and then, and steer at a point ahead (`lineSteer`); they
  never touch the trunks (`aiPlan` tries seven ways round the heading and takes the one that is clear the farthest).
- Since 1.4.0 they move like the Woodland Follow orb (`AiLife`, with the orb's own constants and `followCurve`): a route of three characters (winding, weaving,
  wide slow arcs) crossfaded into another every 5-11 s; a sway and a small weave on top; turn episodes (off the line a little and back by exactly as much, a big
  swing after a long straight); a pace that breathes (+-6 %, `AiLife.pace`); a steering that changes only so fast (`AI_SLEW_OPEN`, quick only when a trunk
  is close ahead). All of it is a bias on the heading the pod aims at, fading out at the verge of the course, so they stay on it and clear of the trunks. Every pod has
  its own seed (from its id): its own phases, its own liveliness (0.8-1.2), so no two move alike. When the player's race is over, the ones still racing run on at once to their finish (`finishAiRivals`).
- Since 1.1.0 the rivals are drawn as orbs, not pods: the Follow orb's glass sphere (ripples, ink, halo) in the rival's own colour, `RIVAL_ORB_SIZE` .85 m, with a comet tail of light. Their motion is unchanged.
- Remote pods: see `docs/racer-multiplayer.md`.
- They play (5.5.0): now and then one swings out and comes at its neighbour in an arc (`aiTease`), then goes on with its race. A bump shoves (`podBumps`, `rivalBumps`): a little always, enough to be felt; and who
  comes at the other in the bigger arc (`sweepX/Z`: how much sideways way it has made of late) shoves the other aside and hardly gives way itself. So are you: the picture rocks and the phone buzzes shortly. The shove is a speed of
  its own that fades within a second (`shoveX/Z`), because the ground eats sideways speed; nobody is thrown off the way by it.
- Standings: finished pods by time, then by how far round (`RaceState.progress`), the ones out last. The pods are solid (`podBumps`): a hard touch costs speed, the rammed one more.
