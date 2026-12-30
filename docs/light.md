# Light, shadow and fog: one code for the whole game (5.2.0)

Until 5.1.0 there were two: the wood's (`Shaders.LIT_FS`) and the Racer's (`CourseShaders`), each with its own fog, shadow lookup and point lights. Now the pieces are written once, in
`gl/Light.kt`, and both are put together from them.

## Which was kept
| Part | From | Why |
|---|---|---|
| Canopy pools, beams, dapple, the lamp's colours, the glowing fog of the old wood | the wood | they are its look |
| Fog by true distance, with its slow start; the shadow map that fades out at its border; the simple point lights; the pale shade | the Racer | cleaner and cheaper; the wood's fog went by depth, so it changed when the head turned |
| Fog that takes the colour of what is behind it, and the panorama | new | see below |

## Sun, moon and beams (5.9.3)
They are two lights on one path, east - north - west (`SkyLights.SUN`, `MOON`); only the stronger one is on, and they change over at dawn and at dusk. The sun climbs to 34°, the moon to 28°. Both had 23° before: so flat that the arc looked like a straight line.
The beams (`shaftTerm`) had become milk: lit air everywhere, most of it right before the eye. Now the canopy's holes decide more strongly between lit and dark (`shadowMarch`: 0.44 to 2.05), the first 7 m before the eye count less, and what adds up goes over softly to a limit (`SHAFT_KNEE`) instead of to white. The number of samples is the same.

## Fog and panorama

**Since 6.4.2 the silhouettes are off** (`Visuals.FAR_HILLS = false`): they read as mountains that are not there, rippled as a new panorama was made every 12 m, and their crest ran across what stood before it. What follows about them is how they work when they are on; the rest of the fog is as described.
The fog closes where it always did (about 43 m in the wood, trees are drawn to 46 m), and that is what makes the picture cheap. But a thing far off no longer fades into one flat colour: it fades into
**what lies behind it in that direction** (`behind()` in `Light.AIR`): the sky, the sun's glow, and the silhouettes of the land in three distances (46-130, -420, -1600 m), each paler than the one before, each
paling downwards as fog lies in valleys. The same function paints the background, so where a tree dissolves nothing can be told.

`world/Horizon.kt` works out how high the land stands all round (384 directions, a few milliseconds on its own thread, again every 12 m) and goes over softly to each new one; a jump (a portal, a new run) shows its
own at once. On the GPU it is one small texture. No land beyond the fog is ever drawn.

## The hills' shadow (the Racer 5.4.0, the running modes 6.7.0)
`world/HillShade.kt` walks the course's grid once from the sun's side: at every node the height the shadow of the land stands at. `Light.HILL_VS` reads it at a vertex (metres under the shade's top), `Light.HILL_FS`
turns it into 0..1; `HILL_LEFT` (.13) of the key light is left on the ground in it, `HILL_LEAF` (.50) on trees, so nothing turns black. In it the shadow map is not asked: no shadow lies on a shadow.
Under a roof (the ground's darkness) the rock's own shadow says it, as ever.
In the running modes it is worked out for the piece of the wilds he is on (193 x 193 nodes, a few ms on its own thread), with the caves' hills as land (`Footing.land`). The next piece takes over from the one before without a step. On the
ground twice as much light is left in it as in the Racer. The caves' vaults and hills (some 5000 triangles each, only those near) are drawn into the shadow map, so no light and no trunk's shadow comes through the rock.

## The crowns' shade, and when the shadow maps are drawn (7.5.0)
(Since 7.6.1 the second map is a wide one on a course: the next part.) There are two depth maps, seen from the same side: the solid parts (stems, roots and limbs, stones, rock: 1024 x 1024) and the crowns (512 x 512, the upper side of every bough, 60 to 85 faces a crown (gl/Foliage.kt)). `Light.shadeAt` asks
both at once: three places of the one, one of the other (`uCrownShift` leads from the one to the other), four in all as before. The crowns are apart because the beams ask the map of the solid parts only: with the crowns
in it they would be cut off. `CROWN_LEFT` is what a crown leaves of the key light on the ground (.14 on a course, .16 in the woods); stems and stones under a crown keep .55 of it, so nothing turns black. In the woods the
light pools fall through the foliage's openings into that shade; where no crown stands between, the sun is there whole (`OPEN_SUN`).

All that throws a shadow stands still, so a map is good for as long as it reaches: it is drawn again when its middle is more than `SHADOW_STAY` (2.5 m; on a course 7 m) from where it belongs, when the light turns, while the
shockwave throws trees over, and every 40 pictures in any case; never both in one picture. What is asked of it (`uShadowMid`) is by that much less than what it holds, and its border goes along smoothly. On a course the
middle lies up to 24 m ahead of the orb (`leadShadow`). Counted in the engine (faces a picture, on average): a run 12 655 before and 4 970 now, a race 7 386 and 4 073; the whole picture 107 308 and 98 513,
259 639 and 255 341. A picture in which a map is drawn has more to do than before (some 40 000 instead of 25 000 on foot), three pictures in four have nothing. Not timed on a phone.

## The wide shadow map of a course (7.6.1)
Until then both maps ended some 60 m ahead of the orb, and the ground asked for no shadow beyond 70 m: along that line shadows kept coming up. In the Racer's clear air one looks much farther than in the woods, whose fog closes
before. Now the crowns' map reaches 120 m to every side there (`WIDE`; 1024 x 1024, 23 cm a point, the first one has 9), its middle lies 95 m ahead, and stems and rock are in it too: near by the first map shows stems, limbs and
rock as sharply as ever, and where it ends the wide one goes on. Its border runs out over some 20 m.

* Where every tree stands lies on the GPU for the distant trees anyway (`CourseRenderer.castTrees`): nothing is sent, a tree is 72 to 92 faces. The groves are sorted into handfuls of 32 x 32 m, those within 170 m that show in the map are drawn.
* It is made aside, in goes of some 16 000 faces, and then takes the other's place (two maps, `crownFront`); a new one is begun when the middle is 18 m off, about every 25 pictures at full speed. Only at the start and after a set-back all of it is drawn at once.
* In the woods it is as before: the crowns alone, 46 m, half of the map in either direction.
* Counted: a race on the first course 3 877 faces a picture for the shadows (7.6.0: 2 444), 180 000 for the whole picture (178 600). Beyond the first map a point of the ground asks once, not four times. Not timed on a phone.

## By day the shade is lit by the sky (8.8.0)
Behind a rock wall the sun's part was taken away and nothing took its place: in the middle of the day it looked like evening there (Mountains, 90 to 304 m and 1851 to 2249 m; the gorges, the canyon, behind every cliff of the wilds). `Air.fill` is what the sky and the lit land round about throw back into such a place: as much as the hour and the land have of the day (`Air.day`), nothing at night, at dawn and in the evening. It goes to where the sun does not (`uFill`: ground, stems, stones, ferns, the far trees' cards; to the leaves more of it, `Shaders.LEAF_DAY`: the far side of a crown was black at noon), most to what stands steep, so the shade still has shapes; snow in it is a pale blue. The old wood is as it was: under its crowns it is meant to be dark (`GameRenderer.dayIn`).

## The string lights' light (8.8.0, `gl/BulbLight.kt`)
At Christmas the bulbs hang on the boughs of the pines (`Foliage.lights`, 14 a tree; 26 until 8.7.0) and stay on them as the tree sways or is thrown over. Their light on the ground is a small picture of the land from above (64 x 64 for 80 m) that is made again every third frame, four pools a tree, each at its own place for good; ground and ferns read it once and are lit by it as by any light, so the snow's grain, the rock and the leaves show in it. Until then coloured patches lay over the ground. How many bulbs there are changes nothing for the GPU. Its texture unit is 17 (4 is the effects' shadow sampler).

## The orb's light on snow (8.8.0, `Light.POINT`, `onSnow`)
The orb's light close by was made for a dark floor. On snow, at Christmas and on the mountain, the whole of it left nothing but white round the orb; there it goes softly to a limit now, so the grain of the snow, the ferns under it and the coloured light of the bulbs stay to be seen. Stems get what they always got (at Christmas `SNOW_LAMP` of it).

## The stones' light
Each of the three nearest awake stones has a light of its own, fixed where it stands (two until 8.7.0: `signPlace`). With the software renderer the third made no difference that could be measured.

## Caves (the Racer, 5.4.1)
Nothing of the day is changed when the eye goes into a cave. How dark a place is comes with its vertices (or, for marks, crystals and falls, from the ground under them), and `air(col, w, dark)` lays the cave's own
air (`uDeep`: dark, closing sooner) over it by that; what lies outside is seen in the outside's air. `uCave`, how deep the eye is, only says how much of the way to a dark place leads through the outside's air. Near a
mouth or an opening of the roof (dark between 0 and 1) the day falls in and its haze shines a little.

## Colours
`gl/Air.kt` makes the colours of an hour over a land. The Racer's courses stand wholly in their own; the wilds keep the wood's fog and lean a little towards the land's horizon the farther they are from the wood
(`GameRenderer.landAir`), and the shade out there is lighter, most of all on snow and at dusk.

## What it costs
Measured with the real renderer's calls replayed on a software GPU (960 x 540, best of 20 frames, three rounds; **not a phone**; about 5-10 % of noise):

| | 4.2.1 | 5.1.0 | 5.2.0 |
|---|---|---|---|
| The wood and the wilds, average of three places | 342 ms | 327 ms | 311 ms |
| Racer, Forest Loop, two places | - | 379 / 473 ms | 309 / 367 ms |

Where it comes from:
* **A program for each big material** (`GameRenderer.only`: near and far bark, near and far crowns, stones, ground): the same light without what that material never uses. To the pixel the same picture.
* **No `discard` in the near trees and the ground** (`NEAR`, `PLAIN`): a phone's GPU can then drop what is hidden before shading it. The software GPU does not show this gain.
* What the fog covers is not lit at all; beyond some 29 m a trunk has no fine bark relief.
* The broad highlight of the lamp and the pickups on rough surfaces is an even sheen, fitted to the full model.
* Depth of field with 8 taps instead of 12.
* The Racer's fog stands at 50 instead of 30: fewer far trees, and one sees farther than before because of the panorama.

`AirTest` holds the panorama, the colours, and that no shader grows a second fog.

## The shadows of the lamp and the orbs (6.1.1)
`trunkShadow` (gl/Shaders.kt) works out, for each light with a place (the lamp in his orb, the power-ups, the Follow orb), whether one of the six nearest trunks, stones or pillars stands
between it and the point. They are upright round bodies; no shadow map is drawn. How near the ray comes to a body's middle is measured against the smaller of three: 1.35 times its radius (the soft edge), how far
the point is from that middle, and how far the light is. By that the shadow begins at the very foot, the side that looks at the light is lit up to the bark, and the far side is dark. The Racer's ground
has no such shadow (tried: nothing of it was to be seen, the trees stand too far off).
