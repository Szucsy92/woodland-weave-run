# The world of the running modes (the wilds)

Since 5.0.0 Classic, Survive, Follow and Freeroam are played in one world joined from the landscapes of the Racer's courses, as they were before any
way was cut into them: no roads, no lights, no pipes, loops or bridges. The runner's physics, the trees' rule, the gates, holes, relics, the orbs are those of 4.2.1; the fog and the light too, until 5.2.0 gave the whole game one air with a panorama in it (docs/light.md).

## What it is
* A square of 4096 m whose edges fit each other: it has no end, run straight on and you come round again.
* 3 x 3 places: red gorges, the mountain (its summit is 245 m over the start) and the high cave country in the north; dunes, **the old wood (the start)** and the canyon with its lake in the
  middle; a second wood, the dusk land and **the volcano** in the south (5.5.0; until then a second stretch of dunes). The start's wood is level for 140 m (its ground is to the bit that of 4.2.1) and ends after about 400 m.
* 15 waters: the canyon's lake (some 400 m across) and 14 tarns in the hollows. Along the shore one wades (half a metre at most, 11 m wide); the middle goes down to 4 m (`Pond.deep`, 5.8.0) and closes over one's head. The canyon's lake has shoals between its deeps.
* The volcano (`world/Volcano.kt`): a cone 96 m high in an ash land some 1850 m south-east of the start, standing stones instead of trees, brown smoke for air. In its mouth a lake of lava, 13 m under a level rim one can run round; three rivers
  break out of its flank and run down into pools, each under a crust at two places, where one can cross. The runner can go into the lava since 5.8.0 (on its crust, a little sunk in); the Follow orb goes round it.
  Three caves go through its spurs, a stream of lava down one side of each, out of reach.
* 29 caves, 96-160 m long, each through its own hill: pillars and stalactites, crystals that light their surroundings, veins in the rock, most with an opening in the middle; at every other one water
  falls over a mouth. One runs in at one end and out at the other, or over the hill.
* What would be a tree is a standing stone here and there, by the land (3 % in the wood, half of them in the gorge): it is as thick as the trunk would be and is run into just the same. By a cave none stands where the land breaks off under its foot (`Footing.edge`, 6.7.0): over a mouth, round an opening of the roof, along the cutting.
* Snow on the mountain and the highland from about 100-130 m up.

## The parts
| File | What it does |
|---|---|
| `test/.../WildsBaker.kt` | Makes `resources/world/wilds.bin` (300 KB: a height every 8 m, the land, the waters, the caves). A tool: run its `main` only to change the landscapes (with an older file as its second argument it only lays the volcano on that world: so 5.5.0's was made, and the other lands did not move by a hand's breadth). It takes every course's bare country (`TerrainBuilder.country`), lays them out, lets them flow into each other, eases what is too steep to run, digs the waters and looks for ridges a cave can go through. |
| `world/Wilds.kt` | Reads it: `land`, `floor` (with the forest floor's bumps, which are 4.2.1's formula), `kind`, `shares`, `snow`, `pondAt`, `stoneAt`, `free`. `WildCave` builds a cave with the courses' own systems from a small spec when somebody comes near. |
| `sim/Footing.kt` | The runner's side: a patch of 384 m round him, baked off the game's thread (`forest`), what is drawn and stood on (`groundHeight`); whether he is in a cave or on its hill, and the walls (`track`); which trees stand where at a cave (`stand`). |
| `gl/WildsRenderer.kt` | Draws it with the forest floor's own shader (`Shaders.LIT_FS`, its `WILD` part): soils, rock where it is steep, snow, wet shores, the dark of a cave. The vaults and hills go through the same shader, so there is no seam. |

## Steep ground (5.9.0, `Footing.slope`)
He runs at his pace along the slope, not over the map: from about 24 degrees up he gets on slower (uphill more). Ground steeper than about 53 degrees is a wall: most of the way into it is taken off, he goes along it, and his heading turns with it; short of a real cliff he can still scramble up. Beside a cave's mouth he slides to the way in and turns with it. The Follow orb is told how much of his pace is left (`Simulation.slopeK`), and keeps off the broken banks and the brink over the mouths (`WildCave.banks`, `brink`).
The eye looks along the ground he runs on (`GameEngine.updateCamera`): the slope over the next 18 m, the near ones most, on a soft spring; not up a wall in front of him. It falls after him at a run instead of jumping.

## Water and lava hurt (5.8.0, `sim/Harm.kt`)
In all four running modes. Lava: a hit as from a trunk at the first touch, and one more every 3 s for as long as he is in it. Water: nothing while his eyes (1.6 m) are over it; a hit when it closes over his head, and one more every 3 s under it. Out for less than a second counts as still in. Five hits end the run, as with trunks. The Ghost orb keeps both off, and so do a black hole and the fall through a day gate. Under water the view is blue-green and near (`GameRenderer.landAir`) and the music dull (`ForestAudio.setUnder`); going under splashes, lava hisses (`Cue.SPLASH`, `Cue.BURN`). No trees stand in the deep, no power-up hangs over it or over lava, no portal ends in it.

## The sights
`world/Sights.kt` finds what is worth going to in the baked world itself (65 now): the 29 caves (13 with water falling over a mouth), the 15 waters, the volcano's mouth (the orb leads up to the rim and a good part of the way round on it), 9 summits and crests, 11 gorge floors
(the highest / lowest place within 208 m, 15 m over / under its surroundings). Bake other landscapes and the sights are the new ones. Two things use them (`sim/Sightseeing.kt`):
* **Follow:** the orb flees from sight to sight (`SightTour`; `docs/follow-orb.md`, "Where it flees to").
* **Black holes are portals** (`portalStops`, `stepPortal`): 3 s and 6 s after he runs in he is thrown to two sights at least 700 m away, in other lands where possible, none twice in a row;
  the hole still lasts 10 s, and everything else about it is as it was. At the first he stands 24 m before the sight, at the second so far back that the hole lets go of him with the sight
  before him. The ground of both is baked in the background from the moment he runs in (`Footing.expect`), so the throw costs no more than an ordinary frame; a slow phone may hold the throw back
  by up to 2.5 s (`PORTAL_WAIT_MAX`), and the hole lasts that much longer. The glitch and the lens swell up over the last 0.45 s before each throw (`portalCharge`).

## Where a run begins (5.6.0)
`sim/Starts.kt`. The menu's row `Start` (`StartPlace`, kept in the settings) says in which land; *Map* opens the map (below), *Old wood* is the middle of the world, where every run began before. In any other
land it is another place each time: free ground (`Wilds.free`), 5 m clear of trunks and stones, a free lane of 24 m before him, no gate or hole close by, and he faces the nearest sight if there is one within 420 m.
The place of the *next* run is looked for, and its ground made, while this one begins (`GameEngine.rollStart`, `Footing.ahead`), so nobody waits for it; the menu's film begins at it. The Racer has its grid and Elements its own spots.
Since 5.9.2 a start in every land lies ready with its ground (`StartShelf`, filled while the menu is open, stopped by a run): picking a land shows it in the next frame. Only a second pick of the same land within moments, or the very first one after the app has opened, still waits for the ground.

## The signs in the stones (8.0.0)
`gl/Signs.kt` has the colours and patterns by land, `tools/make_signs.py` paints `assets/signs.png` (three patterns of our own, one a channel, as the distance to their lines), `Shaders.LIT_FS` (uMode 7) draws them.
- A stone's matrix carries its land in the corner that is always 0 (`GameRenderer.treeProp`); `Shaders.placeVertex` takes it out again. So each stone has its own land's colour, also where two lands meet.
- The pattern is laid round the stone in metres, a whole number of times, and is turned and shifted by its place; seven in ten have their land's own.
- They wake by how near the runner's lamp is (15 m to 3 m), nothing is kept: the same place looks the same from both sides. In the menu's looks and on the map the lamp is the eye.
- Cost: one read of the texture for a stone's pixel, three more near by (`Q_ENV` only: the rounded edge, the deeper floor). The awake stones together take one of the local lights that are there anyway, if one is free.

## The map (7.9.0)
*Map* (`StartPlace.MAP`, the first in the row and what a new player finds set) opens it at START instead of a run (`GameEngine.openMap`).
- `world/MapPaint.kt` paints the world once, 1024 x 1024: heights, the lit colour of every land at its own hour, water, lava, how dense the wood is. One to three seconds on a workspace machine, not measured on a phone; it begins when the row is set to *Map*, so mostly it is there before START.
- `sim/WorldMap.kt` is the eye and what fingers do to it, pure Kotlin. Far off it is the map (`gl/MapRenderer.kt`: squares of land, finer the nearer; the game's own trees by place and size, in a simpler shape, within 330 m, a pelt of crowns beyond; clouds, water, lava). Below 52 m (`DIVE`) it goes down by itself and hands over to the game's own picture (`live`), softly (`DISSOLVE_MAP`), as soon as that ground is made; zooming out lifts it to 95 m again. Nobody hangs between the crowns: neither picture is good there.
- `input/TwoFingers.kt` finds out from the first real move whether two fingers tilt or pinch, and keeps to it until one is lifted.
- `sim/MapNames.kt`: the names, each at its place in the world: lands from afar, lakes, caves and falls nearer. `ui/MapUi.kt` draws them anew for every picture, and has the compass (north up again), away from the ground, and the orb in the upper right corner that is put down (`mapHover`, `mapDrop`).
- After a fall a tap begins at the same place again (`thereAgain`); *Map* beside it opens the map for another one.
- `Starts.by` makes a start of the place: there, or the nearest free ground within 24 m, no trunk in front for 13 m; deep water, lava and rock are refused with a word.

## Rules it keeps
* The simulation is flat (x, z) as it always was; heights are only looked up. Speed does not depend on the slope.
* The land is nowhere steeper than about 45 degrees but on the banks of a cave's cutting.
* A gate, a day gate, a black hole or a relic never comes into water or a cave (`Wilds.free`); the ground under the gates is levelled (the day gate's hole lies in it).
* Beside a cave's open roof he runs down the bank; only who is between the walls is held there (5.1.0). In Follow the orb is always on his side of the rock.
* Patches agree to the millimetre where they overlap, so nothing moves when the next one takes over.

`WildsTest` checks all of this: the seam, the slopes, the start, the lands, the waters, every cave run through from end to end along its wall, every hill run over.

## Every place at its own hour (7.8.0)
`LookSpec.hour` (world/CourseCatalog.kt): the time of day that brings a place's colours out, the same for a course and for the land that is made of it: old wood / Forest Loop .30 (a misty morning), dunes .67 (late, warm light), red gorge .70 (sunset), canyon .56 (just past noon), mountain .47 (clear day), highland / Underground Ascent .27 (dawn), dusk land / Rollercoaster .82 (after sunset), volcano .86 (night coming, the fire lights it); 0 is night, .25 dawn, .5 noon, .75 dusk.
`GameRenderer.ownHour` takes the course's, or that of the land he is in, once more than 62 % of what is round him is that land's; from one land into the next the sun goes on by itself, ten seconds or so (`HOUR_PACE`), and at a cut at once. A day gate leads to the hour that contrasts with it, and Survive has its night as ever. In the settings *Time of day* is *Own* or *Auto* (by the clock); there is no slider any more.
- Down on the ground nobody stands in a rock (8.0.1): `sim/MapFoot.kt` knows the ground as it is drawn, a cave's hill with it. Coming down from above the eye goes to the nearest free place, clear of trunks, stones and steep rock; on foot it goes in by the mouth and stays between the walls.

## The menu's films
Since 7.8.0 what runs behind the menu are films that were made beforehand (`assets/film/<look>`: one for each of the eight lands and the ten races, H.264, 1280 x 576, 30 pictures a second, about 6 s: two looks, or one long one at the crater and at the waterfall; the end goes over into the beginning; 11 to 13 s until 8.0.1), not the game itself. They are there at once, and while one runs nothing of a world is looked for, built or drawn: that is done when he starts.
- `gl/ClipPlayer.kt`: the phone's decoder plays one into a texture, that is copied into an ordinary one cut to the screen's shape, and `PostFx.film` shows it as the last pass shows the game: with the blurred glass panels, and going softly over from one to the next.
- Its pictures come by the clock of the pictures that are drawn, not by one of their own (8.0.1): `MediaExtractor` and `MediaCodec` on a thread of their own, each picture held back until its time by that clock. A MediaPlayer has its own thirty a second, which walks against the screen's beat: a picture twice, one left out; and it stops for a moment at the film's end. To the decoder the film is one endless one now (at the end the next sample is the first one, with the time going on).
- What else happens in the menu goes quietly: the programs' first draws and the soils' textures are done while the first film stands on its first picture (1.5 s at the most), the rest in pieces of 2 ms; the map's paint (`world/MapPaint.kt`) is worked out on one thread in the background, on the first start of a version only, then read from the cache.
- `GameEngine.menuClip` says which: the course on the card, the land of the row `Start`, for *Map* one land after the other. Every one of them is there in three looks (8.8.0, `sim/MenuLook.kt`): `real` with *Life-like nature*, `plain` without it, `xmas` while it is Christmas in the game; the courses' pictures on the cards too (`assets/courses/<look>`). When the look is changed in the settings the films go softly over. The time of day and the effects' sliders do not change them. `MenuLookTest` holds that none is missing.
- At a start the ground or the course is made off the game's thread while the film runs on (`readying`, the line LOADING). Then the run begins under the film: it is drawn, but its time stands (`GameRenderer.covering`) until four pictures in a row were quick (3.5 s at most; 6 s on the very first run, in which the game finds out what the phone can do), and the film goes softly over into it. A race with friends does not wait: its clock is everybody's.
- The haze (8.0.6, `gl/Haze.kt`): from the tap on the film blurs away, in 0.45 s; only then may it go over into the game, which is drawn with the same haze (`uHaze` in the last pass: 14 taps of the picture's smaller copies, which are made only while there is a haze). It holds till the pictures come evenly and clears in 1.35 s, while he sets off at an eighth of his pace and has all of it when the picture is clear (`wakePace`). Without a film in front (after a fall, on a phone without films) the picture that is there goes into the haze first and the start waits for it (`GameEngine.wake`); from the map it comes in the last three quarters of a second of the way down (`WorldMap.left`), and he starts before the eye stands still. With friends the haze begins half a second before the start their clocks agree on.
- A phone that cannot play them has the looks below instead, as until 7.8.0. The films are made of the same looks: the game's own renderer draws every picture of them, and ffmpeg puts them together. Who changes how a land or a course looks should have them made anew.

## The game's own looks

`sim/Film.kt` (6.5.0). Behind the menu the eye goes slowly from one look to the next, some 6 to 10 s each, and the pictures go over into each other (`gl/Dissolve.kt`). In the running modes `WildFilm.plan` thinks the next look out off
the game's thread, its ground made with it: first the place the run will begin at, then by turns a sight of the land that is picked (`Sights`) and the land itself, never the same twice running; every way is tried against the ground, trunks,
stones and crowns, and of several the one with the clearest view is taken. In a cave it goes round the pillars. The simulation stands where the eye is, so the trees, gates and holes are there as in a run; a start puts it back to the start's
place, whose ground is kept. On a course it is `CourseTour` with `film` flights: each kind of thing the course has before a second one of it, no flight through rock. Nothing is run and nothing is recorded.
