# Element viewer (developer settings, bottom tab) — 4 Dec

Developer settings -> **Elements** (the last row) opens a full screen with nothing but the picture and the elements to pick at the bottom (Back or the corner cross closes it).
Estimates: nothing was compiled or run on the device.

- **How it draws:** the game's own renderer and shaders, as the GameStudio repo's game view does. The renderer asks `Gallery.shows(layer)` at every layer (ground is always drawn;
  trees, tree shadows, orbs, gates, relics, day gates, black holes, lights, atmosphere); outside the viewer it is always true, so the game is unchanged.
- **How it is placed:** the engine puts the (never stepped) simulation at the element (`Gallery.locate`: the nearest gate, day gate, relic of the type, black hole by walking the
  lattice round the origin; a lone tree of the species asked; the power-up orbs on cleared ground), shows only that element in the lists, and clears every trunk within 18 m, so
  the camera can turn all round it. The camera orbits the element: one finger turns, two fingers zoom (limits per element).
- **Elements:** Forest (everything), Oak / Pine / Ancient, the four power-up orbs, the Follow orb, Gate, Day gate, Spore spiral, Fairy ring, Black hole. The buttons use the settings' own
  chip look with a small picture drawn from the game's colours and shapes (the orb's glass sphere, the gate's ring, ...).
- **Tap:** a tap on the screen touches the element as in the game: a power-up orb stays where it hovers and its pickup runs as in a run (its sound, the frame,
  its screen effects, the Shockwave's rings with their sound, for `POWERUP_DURATION`, then its fading and sound); the relics chime, the gates ring.
- **Sharp:** the viewer has no depth of field and no motion blur (the element is never the focus a runner's depth of field is set for), as the GameStudio game view.
- **Follow orb:** it hovers in place, in the open spot of the densest grove near the origin (the trunks round it stay; none within 6.5 m, the camera turns round it at
  ~5 m), as the GameStudio game view shows it. A tap: it slides apart and together as on a catch (`FOLLOW_CATCH_FX`), then the lens kick, its sound and the drone's
  surge, and it dashes off to a trunk ahead (away from the camera, 5..14 m off, with room round it), runs once round it close to the bark (1.3 m) and
  fast (up to 15 m/s in the middle of the run, from and back to rest), and comes back to where it hovered (`Gallery.fleePath`, `Gallery.Flee`); with no
  such trunk it runs off steering round what is ahead and comes back the same way. Its drone is on all the while (by the
  distance and the side, the camera being the ear; the distance is scaled by 0.6 because the viewer's camera is farther than a runner).
- Tests: `GalleryTest` (layers, a place for every element, the tree species, the route's clearance, closure and smoothness, the run-off's clearance and its way back).
