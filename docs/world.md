# The world of the running modes (the wilds)

Since 5.0.0 Classic, Survive, Follow and Freeroam are played in one world joined from the landscapes of the Racer's seven courses, as they were before any
way was cut into them: no roads, no lights, no pipes, loops or bridges. The runner's physics, the trees' rule, the gates, holes, relics, the orbs, the fog and the light are those of 4.2.1.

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

## Rules it keeps
* The simulation is flat (x, z) as it always was; heights are only looked up. Speed does not depend on the slope.
* The land is nowhere steeper than about 45 degrees but on the banks of a cave's cutting.
* A gate, a day gate, a black hole or a relic never comes into water or a cave (`Wilds.free`); the ground under the gates is levelled (the day gate's hole lies in it).
* Patches agree to the millimetre where they overlap, so nothing moves when the next one takes over.

`WildsTest` checks all of this: the seam, the slopes, the start, the lands, the waters, every cave run through from end to end along its wall, every hill run over.
