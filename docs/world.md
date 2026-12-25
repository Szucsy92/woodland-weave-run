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
`sim/Starts.kt`. The menu's row `Start` (`StartPlace`, kept in the settings) says in which land; *Random* takes another land than the last time, *Old wood* is the middle of the world, where every run began before. In any other
land it is another place each time: free ground (`Wilds.free`), 5 m clear of trunks and stones, a free lane of 24 m before him, no gate or hole close by, and he faces the nearest sight if there is one within 420 m.
The place of the *next* run is looked for, and its ground made, while this one begins (`GameEngine.rollStart`, `Footing.ahead`), so nobody waits for it; the menu's film begins at it. The Racer has its grid and Elements its own spots.
Since 5.9.2 a start in every land lies ready with its ground (`StartShelf`, filled while the menu is open, stopped by a run): picking a land shows it in the next frame. Only a second pick of the same land within moments, or the very first one after the app has opened, still waits for the ground.

## Rules it keeps
* The simulation is flat (x, z) as it always was; heights are only looked up. Speed does not depend on the slope.
* The land is nowhere steeper than about 45 degrees but on the banks of a cave's cutting.
* A gate, a day gate, a black hole or a relic never comes into water or a cave (`Wilds.free`); the ground under the gates is levelled (the day gate's hole lies in it).
* Beside a cave's open roof he runs down the bank; only who is between the walls is held there (5.1.0). In Follow the orb is always on his side of the rock.
* Patches agree to the millimetre where they overlap, so nothing moves when the next one takes over.

`WildsTest` checks all of this: the seam, the slopes, the start, the lands, the waters, every cave run through from end to end along its wall, every hill run over.

## The menu's film

`sim/Film.kt` (6.5.0). Behind the menu the eye goes slowly from one look to the next, some 6 to 10 s each, and the pictures go over into each other (`gl/Dissolve.kt`). In the running modes `WildFilm.plan` thinks the next look out off
the game's thread, its ground made with it: first the place the run will begin at, then by turns a sight of the land that is picked (`Sights`) and the land itself, never the same twice running; every way is tried against the ground, trunks,
stones and crowns, and of several the one with the clearest view is taken. In a cave it goes round the pillars. The simulation stands where the eye is, so the trees, gates and holes are there as in a run; a start puts it back to the start's
place, whose ground is kept. On a course it is `CourseTour` with `film` flights: each kind of thing the course has before a second one of it, no flight through rock. Nothing is run and nothing is recorded.
