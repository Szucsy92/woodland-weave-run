# Element viewer (developer settings, bottom tab) — 4 Dec

Developer settings -> **Elements** (the last row) opens a full screen with nothing but the picture and the elements to pick at the bottom (Back or the corner cross closes it).
Tested by `GalleryTest` (the elements, the camera, the layers); the picture itself is checked on the device.

- **How it draws:** the game's own renderer and shaders, as the GameStudio repo's game view does. The renderer asks `Gallery.shows(layer)` at every layer (ground is always drawn;
  trees, tree shadows, orbs, gates, relics, day gates, black holes, lights, atmosphere); outside the viewer it is always true, so the game is unchanged.
- **How it is placed:** the engine puts the (never stepped) simulation at the element (`Gallery.locate`: the nearest gate, day gate, relic of the type, black hole by walking the
  lattice round the origin; a lone tree of the species asked; the power-up orbs on cleared ground), shows only that element in the lists, and clears every trunk within 18 m, so
  the camera can turn all round it. The camera orbits the element: one finger turns it, to every side, over the element and down to the ground, from where
  it is looked up at (`GALLERY_LOWEST`, `GALLERY_HIGHEST`); two fingers zoom (.3 to 2.5 times the first distance) and push the view aside, up and down (`galleryShift`). The same at every element and area, and it stays as it was put (6.5.0). It is inverted nowhere
  (6.6.1): the look swings to the side the finger goes, and down when it goes down. Looking round is only that (6.7.0): no dissolve and no cut, the camera follows the finger softly, round a place it stays on its circle (`galleryFloor` lifts it before a steep place),
  and the renderer takes the land's colours from the place, not from what is under the camera (`galleryHeld`).
- **The row** (5.9.1): one row at the bottom. Its first button is the group on show: a tap lays the five groups out in the row, a tap on one brings its elements. The small tab over the row puts it (and the cross) away, so that
  only the tab is left on the picture; Back still closes the viewer. No text over the picture.
- **Elements** (39 since 6.7.0, in five groups): *Forest* (the wood, Oak, Pine, Ancient, Christmas), *Orbs* (the four power-ups, the Follow orb, the pursuer of Survive), *Secrets* (Gate, Day gate,
  Spore spiral, Fairy ring, Black hole), *World* (a standing stone, cave, crystals, waterfall, lake, under water, the volcano, a lava river, a lava cave, and the walks through the dunes, the red gorge and the canyon; Mountain, Highland and Dusk land were taken out in 6.7.0: only their ground was another), *Racer* (the five orbs on the start line, loop,
  corkscrew, glass pipe, leap, bridge, summit, cavern, through a fall, crater rim, fire cave). Add one in `Gallery.items`, and its glyph in `GalleryUi.glyphOf`.
- **How they are shown** (`GalleryView`): ELEMENT, a lone thing in the old wood as before; PLACE, a place of the wilds as it lies there (`Gallery.scenic`: sky, water, lava, the land's own air), the camera turns round it and stays
  out of the hills, under the vault or under the water; CAVE, the camera goes through a cave and back by itself, a finger looks round, up and down, two fingers go on along it and aside, a tap stops it; WALK (6.7.0), the same through a land: `Gallery.walk` looks for a way of 220 m that bends round trunks, stones, water and steep places (Forest, Christmas, Dunes, Red gorge, Canyon); RACE, five orbs race through a piece of a course again and again
  with the race's own motion and camera (`GameEngine.galleryRace`), a finger turns the view round mine, over it and under it, a tap is a boost; GRID, the orbs on the start line.
- A far place's ground, a cave or a course is made off the game's thread; what was on show stays until it is there.
- **Tap:** a tap on the screen touches the element as in the game: a power-up orb stays where it hovers and its pickup runs as in a run (its sound, the frame,
  its screen effects, the Shockwave's rings with their sound, for `POWERUP_DURATION`, then its fading and sound), and on the trees round it as in a run: the
  Shockwave shoves the trunks ahead of it (away from the camera) into the depth (`sweepShockwave`; they come back once it is over), the Ghost turns the
  forest see-through (`ghostK`); the relics chime, the gates ring.
- **Looks as the GameStudio game view:** no depth of field and no motion blur; the fog (and the reach of the trees) is pushed back by the camera's distance
  less 8 m (`Gallery.fogPush`); no Christmas snow; the lamp stands where a runner would look at the element from (6 m off, head height), not on the
  camera; the forest stays round every element, the power-up orbs included: only a small clearing round it (an orb 4 m, the Follow orb 6.5 m, a relic
  7 m, a gate 8 m, a black hole 12 m, a tree 18 m), and whatever the camera would run into on its round, or would hide a small element from it, is left out once, for every side at a time
  (`galleryKept`, 6.7.0; zoomed farther out, what is in the way there goes too, `galleryClear`), so nothing comes or goes while it turns; and each element is framed as the
  game view frames it (gate 15 m, day gate 15 m from above, black hole 24 m, relics 12 m, the trees whole from 32 m, a power-up orb 3.6 m).
- **Follow orb:** it hovers in place, in the open spot of the densest grove near the origin (the trunks round it stay; none within 6.5 m, the camera turns round it at
  4.2 m, as near as for the other orbs), as the GameStudio game view shows it. A tap: it slides apart and together as on a catch (`FOLLOW_CATCH_FX`), then the lens kick, its sound and the drone's
  surge, and it runs ONE loop that ends where it hovered: out to a trunk (4..14 m off; ahead, away from the camera, first, then to the side), once round it close
  to the bark (0.85..2 m) and back, fast (up to 15 m/s in the middle, from and back to rest). It always rounds a trunk: only with no trunk within reach that
  it could pass does it round an open point ~7 m ahead (`Gallery.fleePath`; `Gallery.Flee` runs it, `Flee.round` is the trunk, kept on show while it runs). The camera is as near as for
  the other orbs (4.2 m). Its drone is on all the while (by the
  distance and the side, the camera being the ear; the distance is scaled by 0.6 because the viewer's camera is farther than a runner).
- Tests: `GalleryTest` (layers, a place for every element, the tree species, the run-off's clearance and its way back, the walks: long, even, clear of trunks, in their land).
