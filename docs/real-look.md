# The life-like look (8.6.0, 8.7.0)

The same fairy-tale wood (its fog, its beams, its orbs, its glowing stones, the colours of every hour), made of things that were photographed. Settings > Graphics > **Life-like nature** (on by default); off, the trees and the ground are to the point those of 8.5.0.

## What is drawn
* **Boughs** (`Foliage.boughs`, `assets/real/boughs.png`): round every clump of a crown stand cards with a photographed bough on them, the more the bigger it is, turned every way; the clumps of 7.6.0 are left as the dark inside of the crown (`CORE`, two thirds as big). Beyond a part of the way to the fog (`BOUGHS_WHOLE`: 80 % on a strong phone, 32 % on the weakest) a few large cards take their place, dot by dot, as the trees' shapes do.
* **Bark** (`bark.jpg`, `-normal`, `-rough`): oak, pine and willow instead of the painted three, as light and about as coloured as those were; moss on the roots, up the damp side of the stem and in the grooves first (`Shaders.LIT_FS`, `uReal`).
* **Undergrowth** (`gl/Undergrowth.kt`, `undergrowth.png`): ferns (a real one's fronds since 8.7.0), grass, young trees, toadstools, and leaves that have fallen: oak, beech, maple, lying as the ground does. Every place has its own for good, in patches; by land (none on snow, sand and lava), not in the water, in a cave, on a steep bank or in a trunk. It is only seen: nothing of it is in the runner's way or in the simulation. A few cells of 4 m are made a frame, at the edge, where nothing is to be seen yet. Not on the courses of the Racer.
* **Rock** (`rock.jpg`): the cliffs, the caves and the standing stones. **The wood's floor** keeps its picture and has bumps made from it (they were another picture's).
* **The lands' grounds** (`soil_*.jpg`, 8.7.0; `CourseRenderer.soilsOf`): sand in ripples (Dunes), cracked clay (Gorge), stony red earth (Canyon), a stony path (Mountain), bare rock (Highland, the underground), a cracked crust (Volcano), leaves (the first course). They are read as the drawn ones were (red and green: how the bumps lean, blue: how light), made as light and as rough on the whole, and the colours are still the land's own (`world/CourseCatalog.kt`): so nothing of a land's look is lost but the drawn pattern. The Dusk's crystal floor stays drawn: there is no such thing to be photographed.
* **The snow** (`snow.jpg`, 8.7.0; `CourseShaders.SNOW`): it was one even white. Two sizes of one picture, how light and how it leans; read only where snow lies. Its texture unit is 16, which is nobody else's (4 is the effects' shadow sampler: a picture there is an error).

## What it costs, and how that is kept down
Boughs and herbs are pictures with holes: many layers one over the other, and the GPU cannot reject what is behind them beforehand. So a point of them costs next to nothing (`Shaders.CUT_VS`, `CUT_FS`): all the light (the sun or the moon with its shadow map, the pools under the openings, the sky, what shines through the leaves, the lamp, the pickups, the air) is worked out at the corners of the cards, and between them only blended; what changes quickly on a card is the photograph. The edges are as smooth as the size of the picture has samples for (alpha to coverage).

Tried and dropped: lighting every point like the crowns (twice the time for the same picture), and drawing the cards twice, first only their depth (a quarter slower still).

With a software renderer, the same two places in the wood, the whole picture: 8.6.0 with the look on against off, at the finest step 1037 and 684 ms, 1018 and 775 ms; at the middle one 521 and 360, 496 and 334 ms. **So it is about 30 to 50 % more work**; on a phone, where corners cost far less than here, it should be less, but it has not been timed on one. The self-setting (`AutoTune`) takes it out of the size of the picture; `AutoTune.Step.lite` also thins the undergrowth (100, 60, 40 %) and brings its edge nearer (28, 22, 17, 13 m).

8.7.0 against 8.6.0, both with the look on, three places (wood, Gorge, snow): 1031, 903, 880 and 1055, 868, 816 ms at the finest step, 504, 411, 410 and 502, 412, 395 ms at the middle one: the same but for the snow, whose picture is one more to read (2 to 8 %). The grounds take 45 MB of a phone's memory where the drawn ones took 10.

## Where the pictures come from
`tools/make_textures.py SOURCES OUT` makes everything in `assets/real/` from the files below (about 30 s; Pillow, numpy, scipy). Those of 8.7.0 are taken out of the copies the [zuujis-cc0](https://github.com/zuujis-cc0) collection keeps on GitHub, 1K; a ground NAME is three files there: `NAME_col.jpg`, `NAME_nor.jpg` (OpenGL), `NAME_disp.jpg`; a leaf set `NAME_col.jpg` and `NAME_alpha.jpg`; the fern `fern_02_diff.jpg` and `fern_02_arm.jpg` at 2K.

| Made | From | Licence |
|---|---|---|
| `boughs.png`, `leaves.jpg`, `needles.jpg` | leaves of oak, ash, beech, pine, spruce: [dgreenheck/ez-tree](https://github.com/dgreenheck/ez-tree), older revisions | MIT |
| `bark*.jpg` | bark of oak, pine, willow: the same | MIT |
| the grass in `undergrowth.png` | `grass.glb` of the same | MIT |
| the ferns in `undergrowth.png` | Poly Haven [fern_02](https://polyhaven.com/a/fern_02) (Rico Cilliers, Rob Tuytel) | CC0 |
| the fallen leaves in it | ambientCG LeafSet011, LeafSet012, LeafSet027, LeafSet030 | CC0 |
| `soil_dune.jpg` | ambientCG [Ground094A](https://ambientcg.com/a/Ground094A) | CC0 |
| `soil_clay.jpg` | Poly Haven mud_cracked_dry_03 | CC0 |
| `soil_canyon.jpg` | Poly Haven rocky_trail_02 | CC0 |
| `soil_alpine.jpg` | Poly Haven rocky_trail | CC0 |
| `soil_cave.jpg` | Poly Haven rock_face_04 | CC0 |
| `soil_ash.jpg` | ambientCG Rock033 and Ground031 | CC0 |
| `soil_forest.jpg` | Poly Haven leaves_forest_ground | CC0 |
| `snow.jpg` | ambientCG Ground101 (its drifts), Poly Haven snow_floor (its grain) | CC0 |
| `rock.jpg` | ambientCG Rock023, out of the demo of [TokisanGames/Terrain3D](https://github.com/TokisanGames/Terrain3D) | CC0 |
| the toadstools in `undergrowth.png` | drawn by the script | the game's own |
| `ground-normal.jpg` | the game's own ground picture | the game's own |

The licence of ez-tree asks for this notice to go along:

> MIT License. Copyright (c) 2024 Daniel Greenheck.
> Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
> The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

It also lies in the app itself: `assets/real/LICENSE.txt`.

## Better pictures
Any of them can be exchanged: put another photograph in the sources' folder under the same name and run the script. What helps most: a **toadstool** from the side on a see-through ground (PNG with alpha), a leafy **bough** from above the same way, **bark** that repeats sideways (colour + normal map). CC0, so nothing has to be credited: Poly Haven, ambientCG.
