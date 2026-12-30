# Trees: canopy and trunk geometry

## Placement
* Each species (oak, pine, ancient) has `SHAPES` (4) trunk bodies (`Geo.treeBody`) and one crown (`gl/Foliage.kt`), drawn as instances and stretched to the same height (`TreeStand`).
* On a real hillside (5.0.0) a tree sinks up to 2.4 m by its slope (`TreeStand.composeWood`; in the level wood it is as it was); in the rocky lands some of the trees are standing stones (`Geo.standingStone`, `Tree.stone()`), run into just the same.

## The crowns (7.6.0)
Until 7.5.0 a crown was six to eight smooth lumps (or five discs, the pine's) without any leaves. Now it is made of boughs, `Foliage.Clump`s: an oak has a top, four boughs at its shoulders and six below, the old tree one, five and
eight, a pine five hanging tiers of 5 to 9 boughs each, hollow from below, with a pointed top. A clump is a low dome of few faces whose rim runs out unevenly; its corners' normals are partly its own and partly the whole
crown's, so all of them are lit as one; how long a normal is says how much light gets there (dark between the boughs and towards the stem).

The leaves are a texture, asked for once a pixel: `leaves.jpg` and, for the pines, `needles.jpg` (`tools/make_leaves.py` paints them): red and green turn the normal, blue says how deep a leaf lies. It takes the place of ten sines.

| faces | 7.5.0 (oak, pine, old) | 7.6.0 |
|---|---|---|
| crown near by | 559, 400, 520 | 273, 370, 346 |
| crown farther off | 348, 190, 283 | 190, 111, 242 |
| the Racer's distant tree, whole | 146, 110, 161 | 62, 48, 80 |
| the same, far off | 62, 46, 70 | 42, 36, 54 |
| crown in the shadow map | 136, 100, 151 | 66, 74, 84 |
| stem and limbs near by | 564 to 688, 1250 to 1325 | 498 to 572, 976 to 1021 |
| stem and limbs in the shadow map | 109 to 147, 199 to 237 | 40 to 77, 127 to 144 |

Whole picture, on average: a run 98 500 faces before, 79 400 now; a race on the first course 255 300 and 178 600; the shadow maps 4 970 and 2 911, 4 073 and 2 444. A picture in which one of them is drawn has some 22 000 to do on foot
(7.5.0: 40 000; before the crowns threw a shadow at all: 25 000). Timed with a software renderer in the Racer, 960 x 432: 14 % less for the whole picture, 27 % less for the near crowns, nearly half for the distant trees. Not timed on a phone.

## With the life-like look (8.6.0)
The clumps are two thirds as big and are the dark inside of the crown; photographed boughs stand round them (docs/real-look.md).

## Farther off: each tree a picture of itself (8.8.0, `gl/TreeCards.kt`)
Until 8.7.0 a tree had a coarser shape for the distance, then a coarser one still, and went from one to the next dot by dot: one saw it fill up. And the far trees were half of all the faces of a frame.
* **What it is.** The whole tree as it is near by is painted once from four sides, twelve kinds (three species, four stems), by the phone itself, from the meshes and pictures of the look that is on (`Shaders.PAINT_*`). It is painted from just so far off as it takes the real one's place, one kind a frame; until the last is done those of before stay.
* **What is painted is no light**: how bright and of what hue each spot is, which way it faces, how much light gets there, bark or leaf. So a card of ten faces (its outline fits the tree: `outline`) is lit where it stands, by the hour, the land, the snow (`Shaders.CARD_*`).
* **Nothing moves at the swap.** A card always shows one and the same side of the tree and turns with the eye. When one comes near, the real tree is put there turned just so that this side is seen (`turn`), and the one goes into the other with one screen of dots: what the one leaves out the other fills. In the wood each tree does so by itself, in a fifth of a second, as he comes by the place (8.8.1; until then by how far off it was, over 2.5 m, so whoever stood still saw the trees that stood just there in dots); on a course, where the cards lie ready in the GPU's memory, over 5 m.
* **From where on** (`GameRenderer.CARDS_FROM`): 27, 24, 19, 16, 14 m by the phone's step in the woods, 70, 62, 54, 46, 42 m on a course (`CARDS_FROM_COURSE`).
* **The shadow maps** have the coarse shapes as ever (`Geo.shadeTree`, `Foliage.SHADE`): there nothing of it is to be seen.
* Christmas: the snow, the string lights and what they light on the crown are the same on a card (`Foliage.lights`, `GameRenderer.buildXmasLights`).

## The stem and its top (7.5.0)
* The stem ends inside the topmost bough of its crown, for each species at one height (`TREE_TOP`: 18.5, 18.95, 18.6 m), and never comes out of it. It used to end at a random height, up to 1.4 m (oak) or 3.5 m (pine) under it.
* In the woods the stem kept its own height (.94 to 1.08) while the crown was stretched by .65 to 1.9: the top of a big tree floated, a small one's stem stood out. Now `TreeStand.stemHeight` stretches it so that its foot stays at the ground and its end goes where the crown's top goes, in the woods as on the courses. Crowns are untouched. The far trees' stems (`Geo.farTree`) are as high.
* Over 12 m the stem stands straight again (`calm`, 7.6.0), so that it meets the middle of its top.
* The old tree's limbs are a fifth shorter (`TREE_LIMB_LEN` .92, was 1.16): on two trees in three their tips stood out of the foliage, by up to 4.3 m; since the new crowns on one in four, by 2 m at most; the pine's are shorter too (.62, was .8).
* Looked at one by one: three species, four shapes, small and big, near, far and farthest; and 1500 trees as they stand in the woods: no stem comes out of a top.

## Forks inside the foliage are not built
* `treeBody(pruneForks = true)`: a fork whose four centre points are all deep inside some bough (`HIDE_DEPTH`, half its reach) is skipped. The crown is opaque, so it was never seen. The stem and the limbs are untouched.
* Safety margin: the canopy and the trunk are scaled differently per tree (up to ~20 % in height), hence only half. If a twig ever looks missing at the foliage's edge, lower `HIDE_DEPTH`; `pruneForks = false` gives the old body.
* The saving is small (forks are small) and was not measured here.

## Tried on 3 December and taken back
* Lifting/lowering the canopy onto its shape's stem top, and dropping stem rows and limbs inside the foliage: crowns sank into the neighbouring trunks, trunk tops looked cut flat, limbs had notches. If tried again: change one thing at a time, never lower a crown (only lift it), keep the crown's scale, judge by studio screenshots ("Lombozat", "Torzsek, agak, gyokerek").

## Tests (`MeshesTest`, `FoliageTest`, `TreeCardsTest`)
`forksInsideTheFoliageAreLeftOutAndTheRestStays`, `theStemReachesIntoItsTopAndNotThroughIt`, `stemAndCrownAreOfOneHeight`.

## Ideas not done
* Limbs that lead into the boughs one by one.
