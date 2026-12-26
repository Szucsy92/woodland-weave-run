# Trees: canopy and trunk geometry

## Placement
* Each species (oak, pine, ancient) has `SHAPES` (4) trunk bodies (`Geo.treeBody`) and one canopy (`Geo.treeCanopy`, near and far LOD), drawn as instances: one canopy instance per tree, placed at a fixed height scaled by the tree's own crown scale. The lobes are placed by `lobeMatrices(species)`, the single source of the canopy's shape.
* The look and sizes are as they were before 3 December.

* On a real hillside (5.0.0) a tree sinks up to 2.4 m by its slope (`TreeStand.composeWood`; in the level wood it is as it was); in the rocky lands some of the trees are standing stones (`Geo.standingStone`, `Tree.stone()`), run into just the same.

## The stem and its top (7.5.0)
* The stem ends inside the topmost lobe of its crown, for each species at one height (`TREE_TOP`: 18.5, 18.95, 18.6 m; the top lobes begin at 17.4, 18.4 and 17.7 m), and never comes out of it. It used to end at a random height, up to 1.4 m (oak) or 3.5 m (pine) under it.
* In the woods the stem kept its own height (.94 to 1.08) while the crown was stretched by .65 to 1.9: the top of a big tree floated, a small one's stem stood out. Now `TreeStand.stemHeight` stretches it so that its foot stays at the ground and its end goes where the crown's top goes, in the woods as on the courses. Crowns are untouched. The far trees' stems (`Geo.farTree`) are as high.
* No more faces than before: 564 to 688 near by for oak and pine (579 to 712), 1250 to 1325 for the old tree (1296 to 1325).
* The old tree's limbs are a fifth shorter (`TREE_LIMB_LEN` .92, was 1.16): on two trees in three their tips stood out of the foliage, by up to 4.3 m; now on one in seven, by 1.4 m at most.
* Looked at one by one: three species, four shapes, small and big, near, far and farthest; and 1500 trees as they stand in the woods: no stem comes out of a top.

## Forks inside the foliage are not built
* `treeBody(pruneForks = true)`: a fork whose four centre points are all deeper than 35 % of a lobe's surface radius (`FORK_HIDE_DEPTH`) inside some lobe is skipped. The crown is opaque, so it was never seen. The stem and the limbs are untouched.
* Safety margin: the canopy and the trunk are scaled differently per tree (up to ~20 % in height), hence 35 %. If a twig ever looks missing at the foliage's edge, raise `FORK_HIDE_DEPTH`; `pruneForks = false` gives the old body.
* The saving is small (forks are small) and was not measured here.

## Tried on 3 December and taken back
* Lifting/lowering the canopy onto its shape's stem top, and dropping stem rows and limbs inside the foliage: crowns sank into the neighbouring trunks, trunk tops looked cut flat, limbs had notches. If tried again: change one thing at a time, never lower a crown (only lift it), keep the crown's scale, judge by studio screenshots ("Lombozat", "Torzsek, agak, gyokerek").

## Tests (`MeshesTest`)
`forksInsideTheFoliageAreLeftOutAndTheRestStays`, `theStemReachesIntoItsTopAndNotThroughIt`, `stemAndCrownAreOfOneHeight`.

## Ideas not done
* Dropping the canopy's lower hemisphere.
