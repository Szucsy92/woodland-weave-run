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
- If it is ever lost (far off the way, or stuck), it is put back (`backOnCourse`, see "Beside the way").

## The race
Before the countdown the course is shown (`sim/CourseTour.kt`, made anew in 7.8.0): five looks of 3.2 s (`TOUR_LOOK`), going softly over into each other, with a caption that says what is seen. First the start from high up, the eye coming round behind it and down;
then four of the best the course has, in the order they come: a loop or a corkscrew (the eye goes round it), the great leap (along beside it over the drop, or from the landing back up at the lip), a bridge, the volcano's crater, one of the ways that leave the course (all seen from beside), a pipe, a waterfall, a cave (flown through), else the high ground.
The ways beside the course (`crane`) are tried one after the other, the finest first, against rock, ground, trees and what would stand before the picture (`good`); where none is free the eye flies along the course's own line 9.5 m up, lower under a roof, in the middle of a pipe. CourseTourTest flies all eight.
Then it settles from behind the grid into the race's own view. A touch skips it. Who races on the same course again has the short one: the start and the two best, 2.4 s each. So has a race with friends (all phones show it together, and who skips it waits on the grid).

Countdown 3 s (`ui/CountLetters.kt`), then the clock runs and everybody is shot off the grid (6.5.0): `RACE_LAUNCH_PUSH` m/s2 until `RACE_LAUNCH` of the top speed or for `RACE_LAUNCH_TIME`
 s, pedal or not, the computer's orbs like his own; the orbs flare and the picture springs (`RACE_GO_LENS`). Times driven before 6.5.0 lack it: a new run beats them by about a second.
Against the course for 0.8 s (`RaceState.wrongWay`: the speed against the line, not where the nose points) the HUD says WRONG WAY, with a sound and a buzz every 3 s, until it goes on in the right direction.
 A lap counts only if the far side was passed. After the finish it coasts for 3 s, then the menu shows the result.

## Time trial (6.0.0)
Alone on the course, at the chosen difficulty, against the own best run there: it is a faint orb that cannot be touched (`RivalKind.GHOST`). Every trial driven to its end is written down (`data/Trials.kt`): the best of every course and difficulty for good, of the others the newest 40, a file of some 4 kB each. **My times** lists them: watch, race against it, send it to a friend, delete.

## The race again (6.0.0)
While it is raced every orb's state is kept some forty times a second (`sim/Tape.kt`), and the moments worth seeing again are noted (a place won, a boost, a long leap, a shove, a loop, a waterfall, the finish). After the finish, in every kind of race and trial: **Best scenes** (cut together, slowed down at their moment) or the **laps** one by one.
Eight eyes (`ActionCam` in `sim/Replay.kt`): behind, low, ahead looking back, at the left and right side overtaking, by the way, from above, going round it. They change every few seconds; for each shot the ones that see the orb freely are tried and the best not just used is taken. A button changes the eye by hand. The tape is in memory only: it goes with the next race; a time trial's run stays in the log.

## The cameras, and the Action camera (7.0.0)
`CameraView`: Woodland (the eye in the orb), Close, **Far** (since 7.0.0 half way between the close one and what it was) and **Action**, the default: it rides exactly where Far does (7.8.0; it was a fifth farther off), and it makes scenes (`sim/ActionScene.kt`, turned by `CameraRig.scene`, the pace read by `GameEngine.act`):

- **The great leap** of the course (7.8.0; it was every flight of .9 s or more, up to ten a lap): `CourseSpec.greatLeap`, the widest and deepest of its chasms, or, on the two courses that have none (Forest Loop, Gorge Run), the ramp that throws farthest. Mountains, Underground Ascent and Volcano have four to six chasms: only the greatest of them counts. It leaves the lip and flies at full speed, seen from behind as ever; about the middle of the flight (`AROUND`: 24 % of it before and after) the world sinks to 11 to 31 % of its pace, and out of that it runs on to its own pace again before the orb comes down. The eye sets out as the slowing begins (`TURNING`) and goes once all the way round the orb, in 2 s (`EPIC_LONG`; it was 2.6), and as it goes it comes nearer, from where Far rides to where Close does half way round (`CLOSE`), and out again. Every time all the way: if the orb comes down early, the eye goes on to the end of its round. The orb must have left the way itself: on the hill over a cave every hop was taken for a flight, with the way deep under it (7.8.0).
- **A ram under the boost** (below): slow motion, the eye comes round to the one that is hit, then off past him, the boost going off once more.
- Meanwhile a finger looks anywhere it likes (the scene hands over to it at its first real move). Wherever the view is at the end, it swings back straight by the shorter way, the world waiting for it. The scene steers along the way and keeps the accelerator as it was; after it there is a second (`SCENE_GRACE`) for the finger to come back, and one that was looking round on the left half is no brake.
- In a scene the streaks of the speed and the smear go by the orb, not by the eye (`GameRenderer.ofOrb`): they stay in the air round it, along its flight, however the eye goes round it (7.2.0). The slow motion has no sound of its own.
- One switch, *Slow motion + 360°* (`Settings.scenes`, 7.1.0, under the camera while it is set to Action), turns all of it off: then it only rides behind the orb.
- With friends nothing can be slowed: the eye swings out to the side and back in a leap, and a ram is a glance.
- While the pause panel is there, the middle of the picture is its own: 3, 2, 1, GO! and the rest wait.

## Beside the way (8.0.3)
He may climb the rocks beside the course and go over the hill of a cave, as high as he gets, as long as he is near: up to 46 m over the way's edge (`ROAM_SIDE`). (From 7.8.0 to 8.0.2 he was set back after 2.2 s beside the way and .7 s on a hill; who had got up there by mistake never got down by himself.) Nothing is won by it: more than 9 m over the edge or over the way it is rough ground, and the orb's top speed goes softly down to 70 % (`ROAM_TOP`). Over a cave takes longer than through it, for every cave.

He is set back (`backOnCourse`) when he is farther out for .7 s, down a ravine, in lava, or stuck: 1.3 s on the way; up on the rocks 3 s in which he has not got 10 m on. He comes back abreast of where he was near the course last, not where he left it. The picture comes softly apart in its colours over .35 s before it (`RaceState.backGlitch`), goes over into the new one in .45 s (`DISSOLVE_BACK`), and comes together again.

The computer's orbs keep the old rules: they are back at once. NoShortcutTest drives beside every course, over every cave and far away from every course; and nobody who stays on the way is ever slowed or set back.

## The ram (7.0.0)
A plain shove costs next to nothing (`POD_LOSS_RAM`, `POD_LOSS_HIT`: 1 to 3 %; it was up to 24 %). Under a boost it is a blow (`struck`): the one that is hit loses 5 to 10 % at once and cannot get it back for 2.2 s (`RAM_HURT`), is thrown aside a little farther (`RAM_SHOVE` 1.3), and the one who came loses nothing and shoots off once more (`RAM_GO`). So a boost kept for the one ahead is an advantage every time. It holds for everybody, the computer's orbs and friends too (each phone does what is done to its own orb), whichever camera is on. Whose doing it was is measured from the pace both share (`cameBy`): before, of two side by side whoever was a hand's breadth behind counted as the one who rammed.

## The sound
Since 7.7.0 an orb's voice (`audio/OrbVoices.kt`) is two things:

- **The deep**: the Follow orb's own hum, with its slow beat and swell, and of it only what lies under some 165 Hz (`UNDER`), stronger than before (`DEEP`). It goes along with less than a quarter of the pitch (`FOLLOWS`): it is the weight and stays down. A soft roll of noise under it swells when the orb pulls, leans or lands.
- **The blade**: two tones a fifth apart (48 and 72 Hz times the make's own pitch; 70 and 104 in 7.7.0) with sixteen overtones each, played twice a hair out of tune, through a sweeping filter (its vowel) and a short hollow echo. It sings some eleven semitones upwards from standing to full speed, up to five more while the orb gathers speed (`Pull.pull`), comes out farther and opens as it pulls, sinks and closes as it slows; an arc with every leap and hill, a slow wander at an even pace.
- **The swing** (`Pull.swing`, `sweep`): how suddenly the push to the side changes, not how strong it is: the push itself (over .045 s) less what it has been of late (over .32 s), 34 m/s2 of it a full swing. So holding a bend is silent, keeping to the line nearly so, and a flick of the hand is a stroke of half a second: the blade swells a little and sinks by two semitones, a dark rush of air goes through it (noise under some 200 Hz, `AIR`, through the same filter), it goes over to the side it is thrown to. Its weight lies between 130 and 250 Hz. (In 7.7.0 it was bright and bent up; it is some 8.5 dB(A) softer now, about half as loud.) Leaps do not swing it.
- **The growl** (`Pull.growl`, 7.7.1): with every leap, as the orb leaves the ground for .46 s (`OFF`), and once more as it comes down, for .24 s (`DOWN`): a quick swell with a round end; a bump of less than a quarter of a second is none. The hum's own tone and rough air through a throat at some 205 Hz (`THROAT`), let through in uneven catches some 34 times a second (`RASP`), each falling off, and without what lies under 95 Hz (`TRIM`): that is the hum's. (7.7.1: .7 and .8 s long, and a little lower.) It is begun .14 s before the lip and .18 s before the ground (`LIP_AHEAD`, `LAND_AHEAD` in GameEngine.kt; `sim/Leaps.kt` reckons both along the way's heights and kickers), because a sound takes about that long through the mixer; what cannot be foreseen, a throw off a boulder, growls when it is there. All orbs do it, friends' too (their flight comes with their state).

The six makes (`MAKES`, one for each orb colour) are the old six timbres, in the deep as before, in the blade by their vowel, their even overtones and how quickly those fall off: the original, deep, bright, hollow, warm, and a clear one for the pale white. The own voice is full at rest and steps back a little as the orb gets faster; the others are heard from where they are: from their side, louder near, duller behind (`OrbEar`), and when one is thrown about near by, that is heard too. No gears, no revs, no throb. Four voices take about 1 % of one core of the computer it was timed on; not timed on a phone. (7.1.0 to 7.6.1 it was the hum alone, late and dull; before 7.0.0 it was too much like an engine.)

**The place itself** (7.0.0, `sim/Surroundings.kt` says what is near, `audio/Surround.kt` makes it, over the whole mix; in the running modes and the elements viewer too): a waterfall is heard from 130 m on, from its side, deep (since 7.7.2; it was a bright hiss), louder as it comes, a roar as one goes through (no pickup sound any more), softer behind. Lava within 60 m: a deep gurgle, bubbles that rise and burst, a hiss over it near by. In the glass pipe the orbs ring, dully, fading in and out over its ends; the music does not (7.7.2). Under water (not in the pipe) everything is dull, the music, the hum and the cues, with a watery rush in and another out. In the slow motion the sound sinks a little too. The switch for the effects turns the falls and the lava off; what the water does to the music stays.  A cave does a very little of both to the orbs, and nothing to the music: the highs a touch softer, a breath of an echo.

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
- Standings: finished pods by time, then by how far round (`RaceState.progress`), the ones out last. The pods are solid (`podBumps`); what a touch costs: "The ram" above.
