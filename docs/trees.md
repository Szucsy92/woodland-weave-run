# Trees: canopy and trunk geometry

## Parts
* Each species (oak, pine, ancient) has `SHAPES` (4) trunk bodies (`Geo.treeBody`) and one canopy (`Geo.treeCanopy`, near and far LOD), all drawn as instances: one canopy instance per tree, not one mesh per lobe.
* The canopy's lobes are placed by `lobeMatrices(species)`, the single source of its shape (the canopy mesh and the wood pruning both use it).
* The shadow body (`treeBody(shadow = true)`) is a separate, simpler mesh and is never touched by what is below.

## Canopy on the stem (no floating lobes)
* Cause: the stem ends at a height that depends on the shape (`Geo.trunkTop`, 14-21 m), the canopy was placed at a fixed height scaled by the tree's own random crown scale (0.86-1.16 x size), so on some trees the lobes hung metres off the stem top.
* Now: `treeProp` lifts or lowers the canopy instance by `stemScale * trunkTop(shape) - crownScale * trunkTopMean(species)` (at most 5 m, `CROWN_LIFT_MAX`). The lobes keep their look on an average stem; on every other stem they follow its top. No extra mesh, no extra draw call.
* `trunkTop` repeats the body's row logic without building a mesh; `MeshesTest.trunkTopIsTheTopOfTheBuiltStem` keeps the two equal (change one, change the other).

## Wood nobody sees
* `pruneInsideCanopy`: triangles of the body (stem top, limbs, forks) whose corners and centre are all deeper than 45 % of a lobe's surface radius (`CANOPY_HIDE_DEPTH`) inside some lobe are dropped, and so are the vertices only they used. The crown is opaque, so it hides them; the 45 % covers the small differences between the instances' scales.
* Only the visible body is pruned (`pruneWood = true`, the default); the shadow body and the stem below the crown stay as they were.
* If a branch ever looks cut off at the foliage's edge, raise `CANOPY_HIDE_DEPTH` (less is dropped).

## Tests (`MeshesTest`)
`trunkTopIsTheTopOfTheBuiltStem`, `everyStemIsWithinReachOfItsCanopy`, `woodInsideTheFoliageIsDroppedAndTheRestStays`, `shadowBodyIsNotPruned`. They were written without compiling or running anything here; the first run may need the limits adjusted.

## Ideas not done
* Dropping the canopy's lower hemisphere: the camera can look up from under a crown in the studio, so it changes the look; measure before trying.
* A coarser far LOD for the canopy shadow.
