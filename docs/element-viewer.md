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
- **Tap:** a tap on the screen touches the element as in the game: the orbs fade and form again with the pickup sound, the relics chime, the gates ring, the Follow orb gets its lens kick and
  the drone's surge.
- **Follow orb:** it does not run off in a straight line. It follows a closed curve (`Gallery.buildRoute`) that weaves between the trunks of the densest grove near the origin: the
  curve passes the trunks alternately on the inside and the outside (a Catmull-Rom curve through waypoints beside the trunks), is relaxed so that every point keeps clear of every
  trunk, and the orb goes round it at 6 m/s, so it keeps coming back. Its drone is on from the start (by the distance and the side, the camera being the ear; the distance is
  scaled by 0.6 because the viewer's camera is farther than a runner), and a tap gives the surge.
- Tests: `GalleryTest` (layers, a place for every element, the tree species, the route's clearance, closure and smoothness).
