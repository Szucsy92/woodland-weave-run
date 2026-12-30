# The course engine (package `world`)

Since 3.0.0 every course is data, and one engine makes the world from it. `app/src/main/java/com/woodlandweave/run/world` is pure Kotlin: no Android, no OpenGL, and nothing from the game is
imported, so the folder can be copied into Woodland Weave Run as it is when the two are joined.

**The rule everything rests on: what is drawn is what is touched.** The ground is one baked grid of heights; the GPU draws its triangles and the physics rolls on the same triangles.
Everything that a grid of heights cannot be (a cave's vault, a bridge, a loop, a glass pipe, a boulder) is a triangle mesh, and the very same triangles go to the GPU and to the
collision. There is no other wall, push-out or corridor anywhere.

| Module | File | What it does |
|---|---|---|
| Course data | `CourseSpec.kt`, `CourseCatalog.kt` | What a course is: knots in space, and lists of caves, jumps, kickers, ravines, bridges, loops, a corkscrew, lakes, falls, forks, the country round it (`CountrySpec`) and its look (`LookSpec`: soil texture, colours, sky, fog reach, leaves, crystals, snow line). The seven courses are here and nowhere else. |
| Track geometry | `Line.kt` | A B-spline through the knots, sampled every 2 m with a frame of its own (along, up with the bank, to the right). `Way` says what carries it there: GROUND, CAVE, DECK, AIR, RIBBON, PIPE. The forks are lines too. `Route.find` tells where on which line a point is. |
| Terrain | `Terrain.kt` | The height grid (2 m, chunks of 32): the country's noise and hills, the lines pressed into it, banks, cuttings, ravines, lake beds. Per node also: how far across the way (the violet edge is drawn from it), how dark, how worn, how damp. |
| Solids | `Solids.kt` | The meshes: cave vaults with halls, narrows and openings in the roof, the land over them, bridge decks, ribbons (loops, corkscrew), glass pipes, boulders. |
| Terrain collision | `Collision.kt` | A ball against the triangles of the grid and the solids (a uniform grid of cells): `nearest` and `sweep`. |
| Object placement | `Placement.kt` | Trees (rooted on the lowest ground under them, never on a wall, in a cave, on the racing lane or where a jump lands), boulders, crystals, waterfalls and the marks on the way. |
| Falling water | `Falls.kt` | A fall is asked for by a place under open sky; it finds the rock edge ahead and comes over it, or there is none. |
| The lake's surface | `LakeMask.kt` | Where it is open: not inside a pipe. |
| The whole | `CourseWorld.kt` | One built course; `CourseWorlds` keeps the last two. Building takes about a second, off the game's thread (the course cards do it). |

What uses it, outside the package:
- **Surface traversal** `sim/OrbMotion.kt`: a rolling ball, 120 substeps a second. On the ground its speed is one number and only its direction bends with the ground, so nothing is lost on a crest or a kink; the slope pulls (gravity 22 m/s²): it
  gathers speed downhill and rolls back off a bank it cannot climb. The ground lets go of it when it falls away faster than the orb would: that is every jump. A face is floor or wall by its own steepness alone. Ribbons and glass hold it (loops).
- **Dynamic camera** `sim/CameraRig.kt`: an eye on a springy arm; longer and wider with the speed and the push, shorter under the brake, looking on along the course, swept against the same triangles. In a loop it goes round with the orb; on banked ground it leans half as far.
- **Audio** `audio/OrbVoices.kt` (docs/racer.md). **Visual environment** `gl/CourseRenderer.kt`, `gl/CourseShaders.kt`: chunks in four levels of detail, one material for ground and rock (triplanar, strata, snow), sky, water, falls, far trees.

## To add a course
Write a `CourseSpec` in `CourseCatalog.kt` (and into its list), put its picture and its film into each look's folder (`assets/courses/<look>/<id>.jpg`, `assets/film/<look>/course-<id>.mp4`: `sim/MenuLook.kt`) and a soil texture into the assets if it should have one of its own. The tests ride it at once: `CourseWorldTest` (from start to finish on three lanes, no
stop, no sinking, trees rooted, forks announced), `CameraRigTest`, `OrbMotionTest`.

## The eight courses

| Course | Laps | What it is |
|---|---|---|
| Forest Loop | 3 | rolling woods, through a hollow hill, or over it by the ridge |
| Wave Hopper | 3 | dunes with crest after crest, a canyon leap or the rock bridge beside it |
| Gorge Run | 3 | red walls, a cave, a bridge over the ravine, an upper ledge |
| Canyon Run | 2 | a cavern, a glass pipe through a lake, a big leap, a bridge |
| Mountains | 1 | from the summit's snow down 430 m: four leaps, two bridges, two caves, waterfalls |
| Underground Ascent | 1 | up 300 m through five caverns, with a gallery on a second level and leaps over chasms |
| Rollercoaster | 1 | two loops, a corkscrew, a launch out of a cave, three levels |
| Volcano | 2 | up the smoking flank over two chasms, through a narrow tunnel, half round the crater's rim with leaps from ledge to ledge over the lake of lava, and down through a great cave where lava runs beside the way |

## Lava (5.5.0)
`LavaSpec` gives a course its lava: craters (`CraterSpec`), rivers that run out of them (`RiverSpec`), streams in the caves (`StreamSpec`), and it stands in every chasm of the course's leaps and bridges. `world/Lava.kt`
lays it on the finished ground: a **pool** fills the ground from its lowest place up to its level, a **river** cuts its own bed and only ever runs downhill, a **stream** breaks out of a cave's wall and falls into the next
pit. So none of it comes from nowhere or ends nowhere. `LavaField` knows for every node how high the lava stands and how warm the rock is; the warmth goes to the GPU in the look byte that is dampness elsewhere
(`uFire`): rock by the lava is lit by it, and red-hot at its very edge. The surface is `CourseShaders.LAVA_FS` (plates that part, bubbles that swell and burst); smoke, sparks and falling ash are `GameRenderer.lavaAir`.
An orb that touches it for 0.45 s is burnt and put back on the way (`OrbState.burnt`).

## Room to fly (6.4.2)

`Line.reckonFlights` flies an orb off every place of a line at seven paces (24 to 88 m/s) and keeps the greatest height over the way (`Line.fly`). From it a cave over a leap gets its roof and upright walls (`roomToFly`, `Line.tall`), the stalactites keep off (`Placement`), and no tree stands whose crown (7.2 m for a size of 1) would reach into a flight, up to 3 m beside the way. `FlightTest` holds it.

A glass pipe ends in a collar with a round lip (`SolidBuilder.mouth`, `Stuff.RIM`, drawn only: it lies outside the bore). The ground keeps under the pipe (`TerrainBuilder.underPipe`); before a mouth it takes the pipe's own underside, however that leans. It is a grid of 2 m, so inside the collar and the bore it is not drawn at all (`BORE` in `CourseShaders.groundFs`, used only within 260 m of a mouth). The water is drawn before the glass; the glass's shader knows by the two mouths (`uMouth`) whether a look goes in through one, where it is dry.

## Nomad: one way through every land (8.1.0)
`world/Nomad.kt`, course 9: 11.9 km from a start to a finish, some four minutes, through all eight lands in one piece: the wood, the highland, the snow, the canyon and its lake, the dunes, the gorge, the dusk, the volcano. Nothing on it is made by hand (`CourseSpec.wild`): no cave, bridge, pipe or loop, no violet edge, no lights beside the way, no signs; only the lines at the start and the finish. 18 ravines to leap over (8 rivers and an arm of a lake, 3 with lava, the rest dry) and 28 hills; few trees. The way is no road (8.2.0): its ground is the ground round about, nothing trodden and no edge (`TRODDEN` in `gl/CourseShaders.kt`). As nothing shows where it ends, the rough ground, on which an orb is slower, begins only 30 m outside of it (`WILD_NEAR`).
- **The trees do not know of the way** (8.3.0): they stand in clumps and groves with glades between them, on the way as beside it, young ones at the edges. Between those on the way a lane of some 19 m stays free (`Waymarks.lane`, `wide`), which swings gently from side to side (never sharper than a bend of 110 m), so one threads through them at full speed; where one takes off or comes down there is none.
- **Stones show the way** (8.3.0, `world/Waymarks.kt`): some 250 tall standing stones and pillars with smaller ones round them, as the land itself would have them: mossy stones in the wood, basalt on the heights and by the volcano, spires over the snow, pillars with a hat of harder rock in the canyon, the dunes and the gorge. One is always in sight; they stand on the outer side of the bends, and the tallest on both sides of every leap and of the place where one comes down. They carry the signs of their land, in its colour (`gl/Signs.kt`), dark until he is some 150 m off. Five natural arches of rock span the way.
- **Lands** (`world/Regions.kt`): a `RegionSpec` gives a land its look and its country from a knot on; round a border (150 m each way) the one goes over into the other. The shares of the lands are kept along the line (`share`, `look`: the air, the hour, the leaves, what the eye is in) and as a coarse map (16 m), from which the ground gets its shape (`TerrainBuilder.country`), its trees (`Placer`) and its colours: the ground's shader has a variant for such a course (`#define LANDS`) that mixes the two lands there is most of. All other courses are drawn by the very same programs as before.
- **The day goes by**: every land has its own hour, and between their middles it goes on evenly: he starts at dawn (.28) and comes in by night (.86).
- **What stands in a ravine** (`JumpSpec.flood`, `deep`): water (`CourseWorld.waters`; a course may have any number now) or lava. Rivers of lava run into the last three, one of them from the mouth of a small volcano beside the way.
- `NomadTest` rides it at every level on three lanes, and with the computer's orbs, also with all the trees there: nobody is set back.

## Infinity: every course in one race (8.1.0, one way since 8.2.0)
`world/Infinity.kt`, course 10: the eight courses, each ridden once, from the old wood by way of the deep and the summit to the last loops: 32.3 km from a start to a finish, some ten minutes.
- Every course is cut open on an empty stretch, turned and moved, so that it goes on where the one before it ends, with all that is on it. Its eight **stages** are worlds of their own (`CourseCatalog.stages`, numbers from `STAGE` on): one world of 32 km would be far too big for a phone.
- Between two stages lies a **passage** in the rock (`PassSpec`), 240 m of cave in one bend. It stands in both worlds at the same place in space and the same to the stone: its points are the same, and what chance makes of it is thrown by metres counted from its middle (`Line.dice`). In the middle, where neither mouth can be seen, the next world takes the place of this one (`nextLeg` in `sim/Race.kt`): the orbs, the camera and the speed stay exactly as they are. The air and the hour of the one land go over into the other's on the way through (`CourseWorld.look`); the colours of the rock, the crystals and their light hang on the place (8.2.1: `CourseWorld.Pass`, `PASS` in `gl/CourseShaders.kt`), so nothing changes its colour while one rides by.
- An orb is counted by the metres raced (`RaceTrack.raced`), so all the worlds agree on it. Each world goes on some 180 m behind the middle of its passages, so whoever rides close before or behind him stays in the picture; who is farther off is only counted (`hide`, `reaches`).
- The next stage is built while he rides (`GameEngine.nextStage`) and goes to the GPU in small pieces. Should it not be ready in time, he rides on on this side of the passage for some three seconds more (`RaceTrack.nextUp`).
- The change itself is a **glitch of the cave** of some 1.4 s (8.2.2, `sim/StageGlitch.kt`, `MORPH` in `gl/CourseShaders.kt`): the colours shift, the rock and the ground break up into flickering, sliding blocks, from far ahead towards him, until only a dark lattice of light is left; then the world is changed, and the new one is built up out of the same lattice, from him outwards. The blocks are cut out of space itself, so they are the same in both worlds; no old picture is laid over the new one (`RaceTrack.scene`: for the dissolve it is one picture). The edges of the way, the orbs and the speed stay.
- Until 8.2.0 a stage ended in a black hole over the way. Now one black hole is left, as a sight: it hangs beside the way over the corkscrew of the last stage (`CourseSpec.hole`), with a lens much wider than those in the wood; nobody goes through it.
- Best times are kept under a new name (`book`), and time trials driven on the old way are not taken any more (`Ghost.rev`): it is another way now.
- `InfinityTest` compares both sides of every passage, rides the whole race and checks that nothing moves when the world is changed.
## Hills to fly from (8.0.5)
What was a ramp breaking off at a lip (`KickSpec`) is a hill of the land: behind its crest it falls away again over `CourseSpec.lee` metres (11 in the dunes, 8 in the wood, 5 to 7 where it is rock), the crest is not straight and not of one height, and no white line is painted on it (`Kick.lee`, `Line.kick`). Only the lips of the chasms (`JumpSpec`) are still edges.
22 were added, on empty, nearly straight ground, at least some 165 m from the next one, so there is room to gather speed between them. None of the new ones goes across the whole way: some are a mound on one side (`lane`, `half`), some lean (`tilt` .95: from nothing at one edge to twice the height at the other). Who wants to fly, and to fill his boost, takes the high side; who does not passes beside it. Lips and hills now: Forest Loop 6, Wave Hopper 8, Gorge Run 6, Canyon Run 7, Mountains 12, Underground Ascent 12, Rollercoaster 7, Volcano 11.
