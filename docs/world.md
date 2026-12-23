# The world of the running modes (the wilds)

Since 5.0.0 Classic, Survive, Follow and Freeroam are played in one world joined from the landscapes of the Racer's seven courses, as they were before any
way was cut into them: no roads, no lights, no pipes, loops or bridges. The runner's physics, the trees' rule, the gates, holes, relics, the orbs are those of 4.2.1; the fog and the light too, until 5.2.0 gave the whole game one air with a panorama in it (docs/light.md).

## What it is
* A square of 4096 m whose edges fit each other: it has no end, run straight on and you come round again.
* 3 x 3 places: red gorges, the mountain (its summit is 245 m over the start) and the high cave country in the north; dunes, **the old wood (the start)** and the canyon with its lake in the
  middle; a second wood, the dusk land and dunes in the south. The start's wood is level for 140 m (its ground is to the bit that of 4.2.1) and ends after about 400 m.
* 15 waters: the canyon's lake (some 400 m across) and 14 tarns in the hollows. They are at most half a metre deep: one wades through.
* 26 caves, 96-160 m long, each through its own hill: pillars and stalactites, crystals that light their surroundings, veins in the rock, most with an opening in the middle; at every other one water
  falls over a mouth. One runs in at one end and out at the other, or over the hill.
* What would be a tree is a standing stone here and there, by the land (3 % in the wood, half of them in the gorge): it is as thick as the trunk would be and is run into just the same.
* Snow on the mountain and the highland from about 100-130 m up.

## The parts
| File | What it does |
|---|---|
| `test/.../WildsBaker.kt` | Makes `resources/world/wilds.bin` (300 KB: a height every 8 m, the land, the waters, the caves). A tool: run its `main` only to change the landscapes. It takes every course's bare country (`TerrainBuilder.country`), lays them out, lets them flow into each other, eases what is too steep to run, digs the waters and looks for ridges a cave can go through. |
| `world/Wilds.kt` | Reads it: `land`, `floor` (with the forest floor's bumps, which are 4.2.1's formula), `kind`, `shares`, `snow`, `pondAt`, `stoneAt`, `free`. `WildCave` builds a cave with the courses' own systems from a small spec when somebody comes near. |
| `sim/Footing.kt` | The runner's side: a patch of 384 m round him, baked off the game's thread (`forest`), what is drawn and stood on (`groundHeight`); whether he is in a cave or on its hill, and the walls (`track`); which trees stand where at a cave (`stand`). |
| `gl/WildsRenderer.kt` | Draws it with the forest floor's own shader (`Shaders.LIT_FS`, its `WILD` part): soils, rock where it is steep, snow, wet shores, the dark of a cave. The vaults and hills go through the same shader, so there is no seam. |

## The sights
`world/Sights.kt` finds what is worth going to in the baked world itself (61 now): the 26 caves (13 with water falling over a mouth), the 15 waters, 9 summits and crests, 11 gorge floors
(the highest / lowest place within 208 m, 15 m over / under its surroundings). Bake other landscapes and the sights are the new ones. Two things use them (`sim/Sightseeing.kt`):
* **Follow:** the orb flees from sight to sight (`SightTour`; `docs/follow-orb.md`, "Where it flees to").
* **Black holes are portals** (`portalStops`, `stepPortal`): 3 s and 6 s after he runs in he is thrown to two sights at least 700 m away, in other lands where possible, none twice in a row;
  the hole still lasts 10 s, and everything else about it is as it was. At the first he stands 24 m before the sight, at the second so far back that the hole lets go of him with the sight
  before him. The ground of both is baked in the background from the moment he runs in (`Footing.expect`), so the throw costs no more than an ordinary frame; a slow phone may hold the throw back
  by up to 2.5 s (`PORTAL_WAIT_MAX`), and the hole lasts that much longer. The glitch and the lens swell up over the last 0.45 s before each throw (`portalCharge`).

## Rules it keeps
* The simulation is flat (x, z) as it always was; heights are only looked up. Speed does not depend on the slope.
* The land is nowhere steeper than about 45 degrees but on the banks of a cave's cutting.
* A gate, a day gate, a black hole or a relic never comes into water or a cave (`Wilds.free`); the ground under the gates is levelled (the day gate's hole lies in it).
* Beside a cave's open roof he runs down the bank; only who is between the walls is held there (5.1.0). In Follow the orb is always on his side of the rock.
* Patches agree to the millimetre where they overlap, so nothing moves when the next one takes over.

`WildsTest` checks all of this: the seam, the slopes, the start, the lands, the waters, every cave run through from end to end along its wall, every hill run over.
