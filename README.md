# Woodland Weave Run: native Android

Pure Kotlin. No WebView, no Capacitor, no JavaScript. The only network use is the in-app
update check and download from this game's own GitHub releases.

## Build locally
Open this folder in Android Studio (JDK 17+) and press Run, or `./gradlew assembleDebug`.
Tests: `./gradlew testDebugUnitTest`.

## Build in GitHub (the "Run workflow" button)
`.github/workflows/android.yml` builds a signed release APK on every push to `main` and on the
Actions tab's **Run workflow** button, then publishes a GitHub Release
`v<VERSION>-<timestamp>-build<run number>` with the APK attached.

Needed repository secrets:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

`versionCode` is the Actions run number and `applicationId` is `com.woodlandweave.run`; signing always
uses the same permanent key, so every build installs over the previous one as a normal update.
Change the version name in the `VERSION` file.

The workflow does not run the unit tests (they stay in `app/src/test`; run them locally with `./gradlew testDebugUnitTest`).

## In-app update
On launch and when the app returns to the foreground (at most every ten minutes) it asks GitHub for the
latest release. A newer build number in the tag pops up a "New update available!" window over the menu (Update / Later; after Later the row stays in the menu); Settings has a
Check / Download row. The download only accepts https URLs under
`github.com/Szucsy92/woodland-weave-run/releases/download/`, checks the byte count, then hands the APK to the
system installer through a FileProvider (it sends you to the "install unknown apps" screen first if needed).

## Layout
| Package | What it is |
|---|---|
| `sim` | Pure game logic (world generation, collisions, power-ups, gates, black holes, tilt calibration). No Android imports. |
| `GameEngine` | Frame loop, power-ups, survive sequence, camera, UI state. |
| `gl` | OpenGL ES 3.0 renderer: displaced terrain, wet normal-mapped bark and ground, instanced forest with crown LOD, fog, headlamp, glow sprites, black holes and wormhole relics; `PostFx` is the MSAA full-screen effect pass (blur, glitch, lens, frost, shockwave rings, wormhole, hue). |
| `audio` | AudioTrack loop with live low-pass, stings, synthesized cues, haptics. The two forest loops are Ogg Vorbis, decoded once with MediaCodec into the same 44.1 kHz stereo PCM (the stings stay WAV). Loudness belongs to the system volume keys; the in-app Audio switch and the foreground decide whether a stream exists (the AudioTrack is released, not paused, when it must be silent). |
| `data` | DataStore settings and best scores. |
| `update` | The in-app updater. |
| `input` | Gravity-sensor tilt steering (no gimbal flip). |
| `ui` | Jetpack Compose menu, HUD, pause, settings in the original glass style. |

## Rendering notes
- The game always asks for the full effect set (`Quality.HIGH`: filmic tone mapping, key-light shadows, light shafts, depth of
  field, motion blur, bloom). `Quality.LOW` / `MEDIUM` exist only as a fallback when a device cannot compile the shaders or
  allocate the float / depth targets (`PostFx.configure`, `GameRenderer.applyQuality`).
- Resolution is dynamic: the effect target starts at 1.5x the device density (capped at the device's own) and steps down to 1.0x
  when 60 fps is lost; only on a device that still cannot hold it are the mildest effects dropped (`GameRenderer.Scaler`).
- The surface asks for 60 fps on high-refresh screens (`GameView`). A still menu or pause screen (glass panels unmoved for 0.35 s) is
  paced to 30 fps, the display is asked for the same, and the scaler is not fed those frames; every other frame there reuses the beam
  march (only while the camera has not moved) and the glass mip chain. A run is never held back.

## Tests
`SimulationTest` pins the deterministic world (hash, terrain, forest layout, secrets, gates, holes) and the run rules
(tree hits, pause / exit, day-gate dive, power-up rate). `UpdaterTest` covers tag parsing, update selection and the trusted-URL rule.
