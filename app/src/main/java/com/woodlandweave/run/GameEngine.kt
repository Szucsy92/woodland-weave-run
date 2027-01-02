/*
 * Woodland Weave Run - GameEngine.kt
 * The game's heart on the Android side: the frame loop that steps the simulation, power-ups and their effects, the
 * Survive sequence, the camera, the audio and haptic cues, the run log hooks and the UI state the Compose screens read.
 */
package com.woodlandweave.run

import com.woodlandweave.run.diag.LoadLog
import android.os.SystemClock
import com.woodlandweave.run.audio.Around
import com.woodlandweave.run.audio.Cue
import com.woodlandweave.run.audio.ForestAudio
import com.woodlandweave.run.audio.Haptics
import com.woodlandweave.run.audio.OrbDrone
import com.woodlandweave.run.audio.OrbEar
import com.woodlandweave.run.audio.OrbVoices
import com.woodlandweave.run.audio.Pull
import com.woodlandweave.run.audio.VoiceCue
import com.woodlandweave.run.gallery.Gallery
import com.woodlandweave.run.gallery.GalleryItem
import com.woodlandweave.run.gallery.GalleryView
import com.woodlandweave.run.audio.Sting
import com.woodlandweave.run.data.Settings
import com.woodlandweave.run.data.Trials
import com.woodlandweave.run.data.SettingsRepo
import com.woodlandweave.run.diag.RunLog
import com.woodlandweave.run.diag.RunTrace
import com.woodlandweave.run.gl.DISSOLVE_BACK
import com.woodlandweave.run.gl.DISSOLVE_CALM
import com.woodlandweave.run.gl.DISSOLVE_RUN
import com.woodlandweave.run.gl.DISSOLVE_SHOT
import com.woodlandweave.run.gl.GlassState
import com.woodlandweave.run.gl.Palette
import com.woodlandweave.run.input.TouchHold
import com.woodlandweave.run.input.TouchSteer
import com.woodlandweave.run.input.touchTarget
import com.woodlandweave.run.net.RaceNet
import com.woodlandweave.run.net.Session
import com.woodlandweave.run.sim.*
import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.world.Collision
import com.woodlandweave.run.world.Stuff
import com.woodlandweave.run.world.Touch
import com.woodlandweave.run.world.V3
import com.woodlandweave.run.world.Way
import com.woodlandweave.run.world.Volcano
import com.woodlandweave.run.world.WildCave
import com.woodlandweave.run.world.Wilds
import com.woodlandweave.run.world.CourseWorlds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

class Orb(val p: PowerUp, var taken: Double? = null)

class CameraPose {
    var ex = 0.0; var ey = 1.6; var ez = 0.0
    var tx = 0.0; var ty = 1.6; var tz = -18.0
    var rotX = 0.0; var rotY = 0.0; var rotZ = 0.0
    /** The eye's up: (0, 1, 0), but in a race it goes round a loop with the orb. */
    var upX = 0.0; var upY = 1.0; var upZ = 0.0
    /** The height of the view (degrees): it opens with the speed in a race. */
    var fov = 72.0
}

/** What Compose draws. Immutable, published a few times per second. */
data class UiState(
    val phase: Phase = Phase.MENU,
    val pause: PauseState = PauseState.NONE,
    /** Tree hits so far in this run (the pause button's outline shows them, see PauseButton). */
    val hits: Int = 0,
    val distance: Int = 0,
    val power: PowerUpType? = null,
    val leavingPower: PowerUpType? = null,
    val secretCount: Int? = null,
    val catchCount: Int? = null,      // Follow mode: how many times the orb has been caught with the Boost orb this run
    val totalCatches: Int = 0,        // Follow mode: all catches, over all runs
    val bestSecrets: Int = 0,
    val settings: Settings = Settings(),
    val warp: Float = 0f,
    val warpFlash: Float = 0f,
    val ready: Boolean = false,
    /** He has tapped, and the place he starts on is being loaded. */
    val loading: Boolean = false,
    /** He has tapped, everything is there: the picture goes into the haze he comes round out of (gl/Haze.kt), and the menu goes with it. */
    val waking: Boolean = false,
    /** The map is open (ui/MapUi.kt): what it says for a moment, whether the orb has been put down, whether it is drawn already. */
    val map: Boolean = false, val mapSays: String = "", val mapBusy: Boolean = false, val mapReady: Boolean = false, val mapAgain: Boolean = false,
    /** The id of the element on show in the element viewer (developer settings), null when it is closed. */
    val gallery: String? = null,
    /** The Race mode's numbers for the HUD and the result (null in the other modes). */
    val race: RaceHud? = null,
    /** A race shown again (null: none is). */
    val replay: ReplayUi? = null,
    /** What a new player is shown right now (sim/Lesson.kt). */
    val lesson: Lesson? = null,
)

/** The race on the tape: [full] it is watched, the picture is its own (else it runs behind the result); the scene's name, which of how many, and whether laps are shown (else the best scenes). */
data class ReplayUi(val full: Boolean, val label: String, val k: Int, val n: Int, val laps: Boolean, val clock: Double, val slow: Boolean, val title: String? = null)

/** How a time trial ended: the time, the best before it on this course (0 none), whom it was against ("" nobody) and his time, whether it is the best now; [at]: its line in the log. */
data class TrialUi(val at: Long, val timeMs: Int, val beforeMs: Int, val best: Boolean, val against: String, val againstMs: Int, val dare: Boolean)

/** What the Race mode shows: the countdown, the clock, the laps, the speed, the boost, and the records (times in s, -1 = none). */
data class RaceHud(
    val countdown: Int = 0,           // 3, 2, 1 before the go, 0 after
    /** GO!: for a moment after the countdown of this very race has run out (until 8.1.0 it was said whenever the clock stood at nought, and so for a blink before the next race's look at the course). */
    val go: Boolean = false,
    /** The course is being shown (before the countdown). */
    val tour: Boolean = false, /** What of it is being shown ("": the start). */ val sight: String = "",
    val time: Double = 0.0,
    val lap: Int = 1, val laps: Int = 3,
    /** A race in stages (sim/Race.kt, RaceTrack.grand): the name of the one he is on; then the laps are its stages. */
    val stage: String = "",
    /** How much of the race is done (0..100). */
    val done: Int = 0,
    val lastLap: Double = -1.0, val bestLap: Double = -1.0,
    val kmh: Int = 0,
    val turbo: Boolean = false,
    /** The boost's energy (0..1), and whether it can be fired. */
    val energy: Float = 0f, val ready: Boolean = false,
    /** He drives against the course. */
    val wrongWay: Boolean = false,
    val finished: Boolean = false, val finishTime: Double = -1.0,
    val recordTime: Double = -1.0, val recordLap: Double = -1.0,
    val crashes: Int = 0,
    /** The standings (the leader first) and the player's place in them; [net] a race with friends (no pause). */
    val board: List<Standing> = emptyList(),
    val place: Int = 1,
    val net: Boolean = false,
    /** The free ride (no course: no laps, no places): what one drives while the others are waited for. */
    val ride: Boolean = false,
    /** Nothing is written in the middle (a lesson lies over it). */
    val quiet: Boolean = false,
    /** On the grid, the countdown not yet begun (the course's flight was skipped, the others still watch it). */
    val grid: Boolean = false,
    /** A time trial, and how it ended. */
    val trial: Boolean = false, val result: TrialUi? = null,
    /** There is something to be seen again: the best scenes, and so many laps. */
    val scenes: Int = 0, val tapeLaps: Int = 0,
)

/**
 * Owns the simulation, the camera and the UI state. All mutation happens
 * on the GL thread inside [frame]; the UI talks to it through [post].
 */
class GameEngine(
    private val scope: CoroutineScope,
    private val repo: SettingsRepo,
    val audio: ForestAudio,
    private val haptics: Haptics,
    /** The diary of the runs (see RunTrace); the settings save it as a .txt. */
    val runLog: RunLog = RunLog(),
    /** The time trials' log (null: nothing is kept). */
    val trials: Trials? = null,
) {
    private val trace = RunTrace(runLog).also { it.enabled = false }   // off until the settings say otherwise
    val sim = Simulation()
    val camera = CameraPose()
    /** Where the UI's glass panels are, for the effect pass's backdrop blur. */
    val glass = GlassState()
    private val commands = ConcurrentLinkedQueue<() -> Unit>()

    // Input (written by sensor / touch threads).
    @Volatile var touch = 0.0                 // the menu / pause look-around drag (-1..1)
    @Volatile var touchHold: TouchHold? = null   // the finger that steers while running (see TouchSteer)
    /** The pedals (Weave Racer): a finger on the right half of the screen holds the accelerator down, one on the left half the brake (see ForestUi). */
    @Volatile var throttle = false
    /** Two quick taps on the accelerator: the boost, when its energy is full (RaceState.fire). */
    fun boost() { commands.add { if (lesson?.start == true) { if (lessonT >= LESSON_LEAST && sim.pause == PauseState.NONE) shoot = true } else if (sim.mode.pod && sim.phase == Phase.RUNNING && sim.pause == PauseState.NONE && !Gallery.active) sim.race.fire() } }
    @Volatile var brake = false
    private val touchSteer = TouchSteer()
    @Volatile var tilt = 0.0
    @Volatile var touchMode = false
    val tiltCal = TiltCal()

    @Volatile var settings = Settings()
        private set

    /** Follow mode, for the edge glow: where the orb is relative to the view (rad, + = to the left, 0 = dead ahead), the gap (m), and whether it applies. */
    @Volatile var orbBearing = 0.0
    @Volatile var orbGap = 0.0
    @Volatile var orbHintOn = false

    // World bookkeeping read by the renderer.
    @Volatile var worldVersion = 0
    /** Lattice centre (cell indices) the current trees were generated around; written before worldVersion is bumped. */
    @Volatile var worldCx = 0; @Volatile var worldCz = 0
    var secrets: List<Secret> = emptyList(); private set
    var gates: List<Gate> = emptyList(); private set
    var dayGates: List<DayGate> = emptyList(); private set
    val orbs = ArrayList<Orb>()
    val spores = ArrayList<Spore>(FOREST_POLLEN_COUNT)
    var redMix = 0.0; private set
    var dieRef = 0.0; private set
    var ghostK = 0.0; private set
    private var holeK = 0.0   // 1 in a black hole and its exit flash: his eye goes through the trunks as he does (eased back after it)
    var lampX = 0.0; var lampY = 0.0; var lampZ = 0.0; var lampIntensity = 53.0; private set
    var lean = 0.0; private set
    var menuLook = 0.0; private set
    var steeringNow = 0.0; private set

    private var lampSway = 0.0
    private var lampK = 1.0   // the lamp's brightness factor as it is drawn: the target (flicker, waking) followed softly, so it never jumps
    private var previousPhase = Phase.MENU
    private var lastImpact = 0.0; private var lastShoved = -99.0; private var lastRam = -99.0
    private var stage = SurviveStage.LIT
    private var lastOrbSpawn = 0.0
    private var pollenGeneration = 0
    private var lastRaceTrack = -1
    private var keyLevel = -1
    /** The trees on the hill over the cave the runner is in: drawn, but not in his way (Footing.stand). */
    var roofTrees: List<Tree> = emptyList(); private set(v) { field = v; sim.treesOver = v }
    private var keyCx = Int.MIN_VALUE; private var keyCz = Int.MIN_VALUE; private var keyUniverse = Int.MIN_VALUE
    private var pollenUniverse = Int.MIN_VALUE
    private var lastPowerUp: PowerUpType? = null
    private var lastCatches = 0
    private var lastRing = -1
    private var lastWarp = -1.0
    private var lastDive = -1.0
    private var lastFoKick = -1.0
    private var lastWarpOut = -1.0; private var lastPortal = 0
    private var activePower: PowerUpType? = null
    private var leavingPower: PowerUpType? = null
    private var leavingUntilNs = 0L
    private var lastPowerType: PowerUpType? = null
    private var secretCount = 0
    private var lastPublishNs = 0L
    private var published = UiState()
    private var uiBest = 0
    private var uiLast = 0
    private var uiBestSecrets = 0
    private var uiTotalCatches = 0
    // Race: the records (kept in the settings store), and what was already announced (the countdown's beeps, laps, the boost, the finish)
    private val recordTime = HashMap<String, Double>(); private val recordLap = HashMap<String, Double>()
    /** The multiplayer (set by the activity); [netRace] while a race with other players runs (or its result shows). */
    var net: RaceNet? = null
        set(v) { field = v; v?.myColour = settings.orbColour }
    /** The colour the race with friends gave my orb (the start list: the host keeps every colour apart); -1 outside one. */
    @Volatile private var netColour = -1
    /** The colour of my orb right now: from the start list in a race with friends, otherwise my setting (0 until 6, ui.OrbChoice). */
    val myOrbColour: Int get() = if (netRace && netColour >= 0) netColour else settings.orbColour
    @Volatile var netRace = false; private set
    private var lastSendNs = 0L
    private var myPlace = 1
    private var lastSplash = 0.0; private var lastLand = -99.0
    private var lastCount = -1; private var lastLapN = 0; private var lastTurbo = 0.0; private var wasFull = false; private var lit = false; private var wrongNext = 0.0; private var raceDone = false
    /** The race's camera (sim/CameraRig): the renderer reads how dark it is where it is. */
    val rig = CameraRig()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui

    fun post(block: () -> Unit) { commands.add(block) }

    // ---- commands from the UI -------------------------------------------------------------

    fun applySettings(next: Settings) = post {
        val prev = settings
        settings = next
        net?.myColour = next.orbColour
        touchMode = next.touch
        trace.enabled = next.runLog   // the diary is written only while it is switched on (developer settings)
        uiBest = next.best; uiLast = next.last
        for ((c, ms) in next.raceBest) recordTime[c] = minOf(recordTime[c] ?: 1e9, ms / 1000.0)
        for ((c, ms) in next.raceBestLap) recordLap[c] = minOf(recordLap[c] ?: 1e9, ms / 1000.0)
        uiBestSecrets = max(uiBestSecrets, next.bestSecrets)
        uiTotalCatches = max(uiTotalCatches, next.totalCatches)
        if (next.dev != prev.dev) shelf.clear()
        if (next.startPlace != startFor) { if (films || next.startPlace == StartPlace.MAP) { startFor = next.startPlace; startRoll++; startDue = true; notReady() } else rollStart(next.startPlace, show = true) }
        if (next.startPlace == StartPlace.MAP && !next.mode.pod) paintMap() else if (map == null) mapPaint = null
        if (next.mode != prev.mode || next.startPlace != prev.startPlace) { notReady(); if (map != null) shutMap() }
        audio.setMode(next.sound, next.music, inRun())
        // Apply the seasonal soundtrack at the moment persisted settings arrive.
        // Do not rely on the simulation event loop to propagate a menu setting change.
        audio.setChristmas(next.christmas)
        // Developer rates: applied at once, and the gates / holes / relics around the runner are generated again with them.
        val d = next.dev
        if (d != prev.dev) {
            Tuning.freezer = d.freezer / 100.0; Tuning.ghost = d.ghost / 100.0; Tuning.shockwave = d.shockwave / 100.0; Tuning.boost = d.boost / 100.0
            Tuning.dayGates = d.dayGates / 100.0; Tuning.surviveGates = d.surviveGates / 100.0
            Tuning.blackHoles = d.blackHoles / 100.0; Tuning.secrets = d.secrets / 100.0
            Tuning.raceTrees = d.raceTrees / 100.0; Tuning.raceFog = d.raceFog / 100.0; Tuning.forestFog = d.forestFog / 100.0
            keyCx = Int.MIN_VALUE
        }
        if ((next.christmas != prev.christmas || next.difficulty != prev.difficulty || next.mode != prev.mode) && !inRun()) cutAsked++
        val menu = sim.phase == Phase.MENU || sim.phase == Phase.FALLEN
        if (menu && !netRace && next.mode.pod != sim.mode.pod) switchWorld() else if (sim.phase == Phase.MENU) selectInMenu()
        if (menu) fillShelf()
        publish(force = true)
    }

    /**
     * From the wood to the Racer's tab or back: the other world stands behind the menu. A course that is not built yet is built off this thread (a second or so on a phone);
     * the wood stays in the picture until it is there.
     */
    private fun switchWorld(now: Boolean = false) {
        val s = sim
        if (films) { if (s.phase == Phase.FALLEN) backToMenu(); return }   // (its film comes; the world is loaded at the start)
        if (settings.mode.pod) {
            val k = if (CoursePick.index in 0 until CourseCatalog.count) CoursePick.index else if (lastRaceTrack >= 0) lastRaceTrack else 0
            if (!now && !(s.mode.pod && RaceTrack.index == k)) {
                onCourse(k) { if (settings.mode.pod && !netRace && (sim.phase == Phase.MENU || sim.phase == Phase.FALLEN)) { switchWorld(true); publish(force = true) } }
                return
            }
            s.trackId = k; lastRaceTrack = k
        }
        otherWorld()
    }
    /** The world of the mode that is set, as the menu's: the wood, or the course that is selected. */
    private fun otherWorld() {
        val s = sim; endReplay()   // (the race behind its result went on in the wood: the ground was made anew for both places in every frame, 6.0.2)
        applySelection()
        s.reset(s.difficulty, s.mode, Phase.MENU, s.elapsed)
        keyCx = Int.MIN_VALUE; previousPhase = Phase.MENU
    }

    /** From behind a result to the menu itself. */
    private fun backToMenu() { val s = sim; endReplay(); if (s.mode == GameMode.RIDE || trialOn) ownRaces(); trialOn = false; tape = null; s.reset(s.difficulty, s.mode, Phase.MENU, s.elapsed); keyCx = Int.MIN_VALUE; previousPhase = Phase.MENU }
    /** The mode and the difficulty that are set, in the world that is there. */
    private fun selectInMenu() { if (!films || settings.mode.pod == sim.mode.pod) applySelection() }

    fun start() = post {
        val s = sim; if (readying) return@post
        if (s.phase != Phase.MENU && s.phase != Phase.FALLEN) return@post
        if (net?.pendingStart != null) return@post   // (a race with friends is about to start)
        if (net?.playing == true) { net?.next(); practise(cardCourse()); return@post }   // (in a room: about on the course until the others are ready)
        if (trialOn && settings.mode.pod) { trial(trialOf, trialDare, cardCourse()); return@post }
        if (!settings.mode.pod && settings.startPlace == StartPlace.MAP) { val at = mapLast; if (s.phase == Phase.FALLEN && at != null) thereAgain(at) else openMap(); return@post }
        // (the place he picked is still being looked up, or the app has just opened: a moment, then he starts there)
        if (!settings.mode.pod && startRoll != startSet) { startWanted = true; readying = films; if (startDue) { startDue = false; rollStart(settings.startPlace, show = false) }; publish(force = true); return@post }
        if (settings.mode.pod && RaceTrack.standing != cardCourse() && !startNow) { readying = films; publish(force = true); startNow = true; onCourse(cardCourse()) { startNow = true; wake(); startNow = false }; return@post }
        wake()
    }
    private var startNow = false

    // ---- the haze he comes round out of (gl/Haze.kt, 8.0.6) ----
    val haze = com.woodlandweave.run.gl.Haze()
    /** Everything is there for the start; it only waits till the picture is all haze. */
    private var waking = false
    /** A start has been made, and he is just coming round. */
    val wakes: Boolean get() = sim.phase == Phase.AWAKENING
    /** The start itself. Behind a film the game is made ready at once (the film blurs meanwhile, and stays in front until that is done); a picture of the game's own goes into the haze first. */
    private fun wake() { if (menuClip != null) startHere() else { readying = true; waking = true; publish(force = true) } }
    /** A run or a race begins: whoever could not be told before is in the haze at once. */
    private fun beginHere(s: Simulation, atOnce: Boolean = false) { beginRun(s); if (menuClip == null || atOnce) haze.set() }
    /** The haze a picture later ([real], s); [covered]: the film (or the map) is still in front of what is being loaded. */
    private fun dim(real: Double, covered: Boolean) {
        val s0 = sim
        val m = map; val down = m != null && mapStart != null && (m.ready || m.live) && m.left < HAZE_LANDING
        haze.step(real, readying || down || covered && wakes || net?.pendingStart?.let { it.goAtLocalMs - netLead - System.currentTimeMillis() < 500 } == true)
        if (waking && haze.full) { waking = false; startHere() }
        sim.haze = haze.now
    }
    /** The place that is set has not been looked for yet (while the menu has its films, that waits for the start). */
    private var startDue = false
    private fun startHere() {
        readying = false; waking = false; val s = sim; if (s.phase != Phase.MENU && s.phase != Phase.FALLEN || net?.pendingStart != null) return
        if (settings.mode.pod) { s.trackId = cardCourse(); RaceTrack.select(s.trackId) }   // (before the orbs are put on a grid: on this one's, not on the last one's, which may not stand any more)
        ownRaces()
        applySelection()
        // single player: three computer pods behind you
        s.raceField = if (s.mode == GameMode.RACE) aiField(AI_RIVALS, s.difficulty, settings.orbColour) else emptyList(); s.raceSlot = 0
        // the course on the card (CoursePick), or the next in order; beginRun puts the orb on its grid, and so builds and selects it
        s.trackId = cardCourse()
        lastRaceTrack = s.trackId; s.cell = ""; keyCx = Int.MIN_VALUE
        beginHere(s)
        // a race alone begins with a look at the course (sim/CourseTour.kt); then he comes down to the grid while it is counted down
        if (s.mode == GameMode.RACE) toGrid() else tour = null
        letGo()
        // The relics come back every run (beginRun cleared them); only the best count is kept.
        secretCount = s.found.size
        audio.play(Sting.START)
        if (!s.mode.pod && settings.startPlace != StartPlace.MAP) rollStart(settings.startPlace, show = false)   // (where the one after this begins: its ground is there long before it is wanted)
        publish(force = true)
    }

    /** The course on the card, or the next in order. */
    private fun cardCourse() = if (CoursePick.index in 0 until CourseCatalog.count) CoursePick.index else CourseCatalog.next(lastRaceTrack)
    /** The controls as if nobody touched them. */
    private fun letGo() { touch = 0.0; touchHold = null; touchSteer.reset(); tilt = 0.0; recenterTilt() }
    /** The course is shown, then it is counted down; and a new tape is put in. */
    private fun toGrid(friends: Boolean = false) { tour = tourOf(RaceTrack.world); tourBrief = friends || toured == RaceTrack.index; toured = RaceTrack.index; skipped = -1.0; sim.race.countdown = RACE_COUNTDOWN + tourLong; tape = RaceTape(sim.trackId, RaceTrack.laps); endReplay() }

    // ---- a race in stages (Infinity, 8.1.0) ----
    private var stageAsked = -1
    /** While he is on one stage the next is built, behind everything else, and brought to the GPU in small pieces (GameRenderer): when he comes to the passage all of it is there. */
    private fun nextStage(real: Double) {
        if (glitchLeg != RaceTrack.leg) { if (RaceTrack.leg == glitchLeg + 1 && inTour && sim.phase == Phase.RUNNING) stageGlitch.changed() else stageGlitch.stop(); glitchLeg = RaceTrack.leg }
        if (stageGlitch.on && (RaceTrack.grand == null || !inTour || sim.phase != Phase.RUNNING)) stageGlitch.stop()
        val moves = if (sim.pause == PauseState.NONE) min(real, .1) else 0.0
        val g = RaceTrack.grand; val k = RaceTrack.leg + 1; if (g == null || k >= g.legs.size) { if (stageGlitch.on) stageGlitch.step(moves, false, 9.0) }; if (g == null || !sim.mode.pod || !inTour || k >= g.legs.size) { if (g == null || !inTour) stageAsked = -1; return }
        if (stageAsked != k && !stageGlitch.on) { stageAsked = k; val c = g.legs[k]; CourseWorlds.builder.execute { runCatching { val w = CourseWorlds.get(c); val at = RaceTrack.index; groveNext = w to groveOver(w, at) } } }
        if (aheadWorld?.index != g.legs[k]) CourseWorlds.standing(g.legs[k])?.let { aheadWorld = it }
        val ready = aheadWorld?.index == g.legs[k] && courseUp === aheadWorld && groveNext?.first === aheadWorld; val r = sim.race
        stageGlitch.step(moves, ready && sim.phase == Phase.RUNNING && !r.finished, (RaceTrack.world.goal - r.arc) / max(r.speed, 12.0))
        // (the one after it is begun when the picture stands again: nothing else is worked at while it changes)
        RaceTrack.nextUp = ready && stageGlitch.open; RaceTrack.early = StageGlitch.EARLY
    }
    /** The cave comes apart and together again as the next place (sim/StageGlitch.kt). */
    val stageGlitch = StageGlitch(); private var glitchLeg = 0
    /** The ground of the next stage, while it is raced on the one before. */
    val stageAhead: com.woodlandweave.run.world.CourseWorld? get() = if (RaceTrack.grand != null && inTour && sim.mode.pod) aheadWorld?.takeIf { it !== RaceTrack.world } else null

    // ---- the look at the course before a race ----
    private var tour: CourseTour? = null
    /** The course that was shown last: who races there again has the short look; and so has a race with friends. */
    private var toured = -1; private var tourBrief = false; private val tourLong get() = if (tourBrief) RACE_TOUR_SHORT else RACE_TOUR
    /** Where the countdown stood when the flight was skipped in a race with friends (the others go on watching it, and the go is the same for all); -1: it was not. */
    private var skipped = -1.0
    /** The eye flies over the course (not yet at the grid). */
    val flying: Boolean get() = tour != null && sim.mode == GameMode.RACE && inTour && skipped < 0 && sim.race.countdown > RACE_COUNTDOWN
    private val inTour: Boolean get() = sim.phase == Phase.AWAKENING || sim.phase == Phase.RUNNING
    /** The sample of the course's line it flies at (-1: it does not). */
    val flyingAt: Int get() = if (flying) tour!!.index else replay?.index ?: if (look != null) filmAt else -1
    /** How far (m) along the course the eye is: a course that goes through several lands looks as the one there does (world/Regions.kt). */
    val lookArc: Double get() { val i = flyingAt; return if (i >= 0) RaceTrack.line.s[min(i, RaceTrack.size - 1)] else if (sim.phase == Phase.MENU) RaceTrack.start else sim.race.arc }
    /** How dark it is where the eye is. */
    val eyeDark: Double get() = replay?.dark ?: (if (look != null) filmDark else null) ?: tour?.let { if (sim.race.countdown > 0 && inTour) it.dark else null } ?: rig.dark
    /** A tap while the course is shown: on to the grid. */
    fun skipTour() { if (flying) commands.add { if (flying) { if (!netRace) sim.race.countdown = RACE_COUNTDOWN else if (sim.phase == Phase.RUNNING) skipped = sim.race.countdown } } }
    /** Before the ground's trees are gathered: where the eye flies in this frame. */
    private fun flyTour() {
        val t = tour ?: return; val s = sim
        if (!s.mode.pod || !inTour || s.race.countdown <= 0) { tour = null; return }
        if (flying) t.fly((if (s.phase == Phase.AWAKENING) s.phaseTime else 1.15 + RACE_COUNTDOWN + tourLong - s.race.countdown) / (1.15 + tourLong), tourBrief)
    }

    // ---- the map: he picks the place himself (sim/WorldMap.kt, gl/MapRenderer.kt; 7.9.0) ----
    /** The map while it is open; [mapPaint]: what it is drawn of, null as long as it is worked out. */
    @Volatile var map: WorldMap? = null; private set
    @Volatile var mapPaint: com.woodlandweave.run.world.MapPaint? = null; private set
    /** Where the orb would stand if it was let go of now: x, y, z, and how plainly that is shown (0..1). */
    val mapMark = DoubleArray(4); private var mapHover = false; private var mapHu = 0.0; private var mapHv = 0.0
    private var mapStart: Start? = null; private var mapGround: WildPatch? = null; private var mapAsked = false; private var mapLast: Start? = null; private var mapSays = ""; private var mapSaid = 0.0
    /** The map is drawn, not the game's own picture. */
    val mapFar: Boolean get() = map?.live == false
    /** The place it is over is the game's own picture ([MapLook]). */
    private object MapLook : Look { override val name = "map"; override val secs = 1e9; override fun at(t: Double, eye: V3, target: V3) {} }
    /** What he stands on down there, and the place it was last asked for. */
    private val mapFoot = MapFoot({ if (look === MapLook) Footing.patch ?: mapGround else mapGround }) { x, z -> if (look === MapLook) sim.trees else treesAround(floor(x / CELL).toInt(), floor(z / CELL).toInt(), levelOf(sim.difficulty).treeGap, 2) }
    private var footX = Double.NaN; private var footZ = Double.NaN
    /** He comes down, or walks: to where one can stand. */
    private fun mapStand(m: WorldMap) {
        if (!m.diving || mapGround == null || !m.ready && !m.live) { footX = Double.NaN; if (!m.diving && !m.live) m.real = null; return }
        if (m.toX == footX && m.toZ == footZ) return
        val p = if (footX.isNaN()) mapFoot.land(m.toX, m.toZ) else mapFoot.go(m.x, m.z, m.toX, m.toZ); footX = p[0]; footZ = p[1]; m.stand(footX, footZ); m.real = mapFoot::height
    }
    private fun openMap() {
        if (map != null) return; endReplay(); endFilm(); val s = sim; if (s.phase == Phase.FALLEN) backToMenu()
        if (s.mode.pod) otherWorld()   // (while the menu shows films the last world stays: after a race that was the course, and who came down to the ground stood in an empty sky over it, 7.9.1)
        val at = mapLast; map = WorldMap(at?.x ?: 40.0, at?.z ?: 60.0); mapStart = null; mapGround = null; mapAsked = false; mapHover = false; mapMark[3] = 0.0; mapSays = ""; lesson = null
        paintMap()
        publish(force = true)
    }
    private var painting = 0
    /**
     * Works out what the map is drawn of, off this thread: as soon as "Map" is set in the menu, so that it is there when he taps. On the first start only, then it is read (8.0.1): and quietly, on one thread that everything
     * else goes before, or the film behind the menu jumps. If he opens the map before that is done, all threads help.
     */
    private fun paintMap() {
        val loud = map != null; if (mapPaint != null || painting == 2 || painting == 1 && !loud) return; painting = if (loud) 2 else 1
        Thread({ if (!loud) android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); val p = runCatching { com.woodlandweave.run.world.MapPaint.get(!loud) }.getOrNull(); post { painting = 0; if (mapPaint == null && (map != null || settings.startPlace == StartPlace.MAP)) mapPaint = p } }, "paint").start()
    }
    /** After a fall a tap begins at the place on the map he chose before; the map itself is one touch away ([toMap]). */
    private fun thereAgain(at: Start) { readying = true; publish(force = true); scope.launch(Dispatchers.Default) { val g = Footing.make(at.x, at.z); post { if (readying && sim.phase == Phase.FALLEN) { sim.start = at; startSet = ++startRoll; startDue = false; Footing.ahead(g); wake() } } } }
    fun toMap() = post { if (!readying && !settings.mode.pod && !inRun() && !netRace) openMap() }
    /** Back to the menu; its films go on. */
    fun closeMap() = post { shutMap(); publish(force = true) }
    private fun shutMap() { if (map == null) return; map = null; if (settings.startPlace != StartPlace.MAP) mapPaint = null; mapGround = null; endFilm(); Gallery.fogPush = 0f; cutAsked++ }
    /** What the fingers do, on the game's thread. */
    fun onMap(f: (WorldMap) -> Unit) { if (map != null) post { map?.let(f) } }
    /** The orb is held over the map at (u, v), in heights of the screen from its middle; [on] false: it is not over it any more. */
    fun mapHover(u: Double, v: Double, on: Boolean) = post { mapHover = on; mapHu = u; mapHv = v }
    /** It is let go of there. */
    fun mapDrop(u: Double, v: Double) = post {
        mapHover = false; val m = map ?: return@post; if (m.flying || mapStart != null || mapPaint == null) return@post
        val p = m.below(u, v); if (p == null) { mapSay("Put it on the ground"); return@post }
        val q = Starts.by(p.x, p.z, m.turn) { mapSay(it.says) }; if (q == null) { buzz(30, 40, 30); return@post }
        mapStart = q; mapLast = q; buzz(40); audio.cue(Cue.ORB); mapMark[0] = q.x; mapMark[1] = Wilds.floor(q.x, q.z); mapMark[2] = q.z; mapMark[3] = 1.0
        // (its ground is made while the eye goes down to it)
        m.ready = false; mapGround = null; mapAsked = true; scope.launch(Dispatchers.Default) { val g = Footing.make(q.x, q.z); post { if (map === m) { mapGround = g; m.ready = true } } }
        m.flyTo(q.x, q.z, q.heading, if (settings.runView.back > 0) 4.0 else WorldMap.NEAREST); publish(force = true)
    }
    private fun mapSay(t: String) { mapSays = t; mapSaid = 2.6; publish(force = true) }
    /** A frame of it. The simulation stands where the eye is, as in the menu's own looks, so all that belongs to a place is there. */
    private fun mapFrame(raw: Double) {
        val m = map ?: return; val s = sim; val dt = min(raw, .05); mapStand(m); m.step(if (mapPaint == null) 0.0 else dt)
        if (mapSaid > 0) { mapSaid -= raw; if (mapSaid <= 0) { mapSays = ""; publish(force = true) } }
        if (mapStart == null) {
            // the ground of the place one is coming near to, made off this thread
            val g = mapGround; val far = g == null || max(abs(m.x - g.x), abs(m.z - g.z)) > 60
            if (!m.live) { if (far) m.ready = false; if (far && !mapAsked && m.dist < 260) { mapAsked = true; val x = m.x; val z = m.z; scope.launch(Dispatchers.Default) { val q = Footing.make(x, z); post { mapAsked = false; if (map === m && mapStart == null) { mapGround = q; if (max(abs(m.x - x), abs(m.z - z)) <= 60) m.ready = true } } } } }
            val p = if (mapHover && mapPaint != null) m.below(mapHu, mapHv) else null
            if (p != null) { mapMark[0] = p.x; mapMark[1] = p.y; mapMark[2] = p.z }; mapMark[3] += ((if (p != null) 1.0 else 0.0) - mapMark[3]) * min(1.0, raw * 12)
        }
        val g = mapGround
        if (m.live && g != null) {
            if (look !== MapLook) { look = MapLook; lookT = 0.0; Footing.film = g; Footing.low(); keyCx = Int.MIN_VALUE }
            filmEye.set(m.eye); filmAim.set(m.target); filmDark = mapFoot.dark(m.x, m.z) * m.stands; s.x = Wilds.near(m.eye.x - m.x) + m.x; s.z = m.eye.z; s.heading = m.turn; Gallery.fogPush = max(0.0, m.dist * (1 - m.stands) * 2).toFloat()
        } else if (look != null) { look = null; Gallery.fogPush = 0f }
        val q = mapStart
        // (he starts out of the haze, and before the eye stands quite still down there: one movement goes over into the other)
        if (q != null && haze.full && (m.landed || m.live && m.left < HAZE_LANDING - com.woodlandweave.run.gl.Haze.RISE)) { shutMap(); s.start = q; startSet = ++startRoll; startDue = false; Footing.ahead(g ?: Footing.make(q.x, q.z)); s.reset(s.difficulty, if (s.mode.pod) settings.mode else s.mode, Phase.MENU, s.elapsed); keyCx = Int.MIN_VALUE; previousPhase = Phase.MENU; startHere() }
    }

    // ---- behind the menu: films made beforehand (gl/ClipPlayer.kt, assets/film; 7.8.0) ----
    // While one runs, nothing of a world is looked for, built or drawn: it is all loaded when he starts, and the film goes on until it is there.
    /** This phone plays them (the renderer says when it does not: then the game's own looks are behind the menu, as they were until 7.8.0, see below). */
    @Volatile var films = true; private set
    /** The renderer: this phone cannot play them. What waited for a start is made ready now, as before there were films. */
    fun noFilms() { if (!films) return; films = false; menuClip = null; post { notReady(); if (startDue) { startDue = false; rollStart(settings.startPlace, show = true) }; if (settings.mode.pod != sim.mode.pod && !inRun() && !netRace) switchWorld(); fillShelf(); publish(force = true) } }
    /** The film that is to be behind the menu now, null: the game itself is to be seen. */
    @Volatile var menuClip: String? = null; private set
    private var clipOn = ""; private var clipT = 0.0; private var clipLand = LANDS_FROM + kotlin.random.Random.nextInt(StartPlace.entries.size - LANDS_FROM)
    /** Which look its films and pictures have to have (sim/MenuLook.kt). */
    val filmLook: String get() = MenuLook.of(settings.lifeLike, Christmas.on(settings.christmas))
    /** The renderer has it on the screen. */
    fun clipOn(name: String) { clipOn = name; clipT = 0.0 }
    /** The menu, before a run or after one was left: the world is not in the picture. */
    private fun filmed() = films && map == null && sim.phase == Phase.MENU && sim.pause == PauseState.NONE && replay == null && !Gallery.active && gWanted == null
    private fun pickClip(real: Double) {
        if (!filmed()) { menuClip = null; return }
        clipT += min(real, .1)
        // (the map: one land after the other)
        val any = settings.startPlace.ordinal < LANDS_FROM
        if (!settings.mode.pod && any && clipOn == menuClip && clipT > LAND_FILM) { clipLand = LANDS_FROM + (clipLand - LANDS_FROM + 1) % (StartPlace.entries.size - LANDS_FROM); clipT = 0.0 }
        // (in the look the run will begin in)
        menuClip = filmLook + (if (settings.mode.pod) "/course-" + CourseCatalog.specs[cardCourse()].id else "/land-" + (if (any) StartPlace.entries[clipLand] else settings.startPlace).name.lowercase())
    }
    /** He has tapped, and what he starts on is being loaded; the next frame after it is there it runs. */
    private var readying = false
    /** He wants something else meanwhile. */
    private fun notReady() { if (readying) { readying = false; waking = false; startWanted = false; courseTurn++ } }
    /** The frame of the menu while a film runs: only its clock, the sounds and what the interface shows. */
    private fun filmFrame(real: Double) {
        endFilm(); val s = sim; s.elapsed += real; s.phaseTime += real; steeringNow = 0.0
        netBeforeStep(); if (s.phase != Phase.MENU) { menuClip = null; keyCx = Int.MIN_VALUE; return }
        handleEvents(real); val inMenu = !menuOpen; if (inMenu) menuOpen = true; publish(force = false)
    }

    // ---- without them: looks at what the forest or the course is known for (sim/Film.kt); the films themselves are made of these ----
    @Volatile private var look: Look? = null; private var lookT = 0.0; private var lookPace = 1.0; private var nextLook: Look? = null; private var wildFilm: WildFilm? = null; private var courseFilm: CourseFilm? = null
    private var filmOf = ""; private var filmTurn = 0; private var thinking = false; private var filmTime = 0.0; private val filmEye = V3(); private val filmAim = V3(); private var filmDark = 0.0; private var filmAt = -1; private var filmPart = 0; private var filmWait = 0.0
    /** The menu's film runs: there is no orb in the picture then, and nothing blurs it but the panels. */
    val showing: Boolean get() = look != null || map != null
    private val courseFilms = java.util.concurrent.ConcurrentHashMap<Int, CourseFilm>()
    private fun filmOn(w: com.woodlandweave.run.world.CourseWorld) = courseFilms[w.index]?.takeIf { it.tour.world === w } ?: CourseFilm(CourseTour(w, CourseFilm.PARTS)).also { courseFilms[w.index] = it; if (courseFilms.size > 3) courseFilms.keys.firstOrNull { k -> k != w.index }?.let { k -> courseFilms.remove(k) } }
    private fun endFilm() { if (look == null && filmOf.isEmpty()) return; look = null; nextLook = null; wildFilm = null; courseFilm = null; filmOf = ""; filmTurn++; thinking = false; Footing.film = null; filmAt = -1; keyCx = Int.MIN_VALUE; runner.fresh(); rig.fresh() }
    /** A frame of it, before the world round the eye is gathered: the simulation stands where the eye is (on foot; on a course the orbs stay on their grid). */
    private fun runFilm(raw: Double) {
        val s = sim
        if (s.phase != Phase.MENU || s.pause != PauseState.NONE || replay != null || inRun() || !s.mode.pod && startSet == 0) { endFilm(); return }
        val of = if (s.mode.pod) "c${RaceTrack.epoch}" else "w$startSet${s.mode == GameMode.FREEROAM}${s.difficulty}"
        if (of != filmOf) {   // (another land, another course: from the beginning)
            endFilm(); filmOf = of; filmTime = 0.0; filmWait = 0.0
            if (s.mode.pod) courseFilm = courseFilms[RaceTrack.index]?.takeIf { it.tour.world === RaceTrack.world } else wildFilm = WildFilm(settings.startPlace, s.start, s.mode == GameMode.FREEROAM, levelOf(s.difficulty).treeGap)
        }
        filmTime += min(raw, .1); if (abs(touch) > .06) filmTime = 0.0
        if (s.mode.pod) {
            val f = courseFilm ?: run { val w = RaceTrack.world; if (!thinking) { thinking = true; val turn = filmTurn; scope.launch(Dispatchers.Default) { val q = filmOn(w); post { if (turn == filmTurn) { courseFilm = q; thinking = false } } } }; return }
            if (f.tour.shots.isEmpty()) return
            if (look == null || lookT >= CourseFilm.SECS) { filmPart = f.next(); lookT = 0.0; look = CourseLook } else lookT += min(raw, .05)
            f.tour.fly(filmPart, (lookT / CourseFilm.SECS).coerceIn(0.0, 1.0)); filmEye.set(f.tour.eye); filmAim.set(f.tour.target); filmDark = f.tour.dark; filmAt = f.tour.index
            return
        }
        val f = wildFilm ?: return
        if (nextLook == null && !thinking && filmTime >= filmWait) {
            thinking = true; val turn = filmTurn; val ground = Footing.atStart
            scope.launch(Dispatchers.Default) { val q = runCatching { f.plan(ground) }.getOrNull(); post { if (turn == filmTurn) { nextLook = q; thinking = false; if (q == null) filmWait = filmTime + 4 } } }   // (nothing found: what is on show stays)
        }
        val on = look
        if (on != null) {
            // (the next one is not there yet: it goes slower and slower, and does not stop)
            val left = on.secs - lookT; lookPace += ((if (nextLook != null) 1.0 else (left / 2.4).coerceIn(0.0, 1.0)) - lookPace) * min(1.0, raw * 3); lookT = min(on.secs, lookT + min(raw, .05) * lookPace)
        }
        val n = nextLook
        if (n != null && (on == null || lookT >= on.secs - .05 || filmTime > on.secs && lookPace < .3)) { look = n; nextLook = null; lookT = 0.0; lookPace = 1.0; Footing.film = (n as? CurveLook)?.ground; Footing.low(); keyCx = Int.MIN_VALUE }
        val l = look ?: return
        l.at(lookT, filmEye, filmAim); s.x = filmEye.x; s.z = filmEye.z; s.heading = atan2(-(filmAim.x - filmEye.x), -(filmAim.z - filmEye.z))
    }
    private object CourseLook : Look { override val name = "course"; override val secs = CourseFilm.SECS; override fun at(t: Double, eye: V3, target: V3) {} }
    /** The film's picture; a drag looks round. */
    private fun filmCamera(raw: Double) {
        val c = camera; menuLook += (steeringNow * .8 - menuLook) * min(1.0, raw * 1.4); lean = 0.0
        val dx = filmAim.x - filmEye.x; val dz = filmAim.z - filmEye.z; val k = cos(menuLook); val q = sin(menuLook)
        c.ex = filmEye.x; c.ey = filmEye.y; c.ez = filmEye.z; c.tx = filmEye.x + dx * k + dz * q; c.ty = filmAim.y; c.tz = filmEye.z - dx * q + dz * k; c.upX = 0.0; c.upY = 1.0; c.upZ = 0.0; c.fov = 68.0; c.rotX = 0.0; c.rotY = 0.0; c.rotZ = 0.0
        lampX = c.ex; lampY = c.ey + .35; lampZ = c.ez; lampK += (1.0 - lampK) * min(1.0, raw * 10); lampIntensity = LAMP_INTENSITY * lampK; orbHintOn = false
    }

    // ---- the first time (sim/Lesson.kt) ----
    @Volatile private var lesson: Lesson? = null; private var lessonT = 0.0; private var taughtNow = 0; private var doingFor = 0.0; private var doneAt = 0.0; private var shoot = false
    /** (s) since he set off or was last shown something, and since he was hurt. */
    private var calm = 0.0; private var hurtFor = 0.0
    /** How fast the game goes (1: as ever; the lessons slow it down). */
    private var slow = 1.0
    /** The Action camera's scenes (sim/ActionScene.kt). [swing]: a finger has moved by so much (px). */
    val scene = ActionScene()
    @Volatile private var swungX = 0f; @Volatile private var swungY = 0f; private var hadX = 0f; private var hadY = 0f; private var letGo = 0.0; private var heldBrake = false
    fun swing(dx: Float, dy: Float) { swungX += dx; swungY += dy }
    /** The fingers look round now, they do not steer (read by the touch layer). */
    val looking: Boolean get() = scene.led
    /** The Action camera, before the step of a frame ([real] s): how slowly the world goes, and who steers meanwhile. */
    private fun act(real: Double) {
        val s = sim; val r = s.race; val dx = (swungX - hadX).toDouble(); val dy = (swungY - hadY).toDouble(); hadX = swungX; hadY = swungY
        if (s.pause != PauseState.NONE) return
        val live = netRace || net?.playing == true
        val on = s.mode.pod && s.phase == Phase.RUNNING && settings.cameraView == CameraView.ACTION && settings.scenes && r.countdown <= 0 && !r.finished && lesson == null && !flying && replay == null
        val was = scene.led; val n = scene.count; val dips = scene.dips
        scene.step(s, real, on, live, throttle, dx, dy)
        if (scene.count > n) buzz(if (scene.kind == ActionScene.Kind.RAM) 60 else 24)
        if (scene.dips > dips && !live) buzz(34)   // (the world sinks: it is felt, not heard, 7.2.0)
        if (scene.led) {
            steeringNow = scene.steer(s); s.throttle = scene.gas; s.brake = false; letGo = if (scene.gas) SCENE_GRACE else 0.0; heldBrake = brake; touchSteer.reset(); return
        }
        // (the scene is over: the finger has a moment to come back to the accelerator, and one that was looking round on the left is no brake)
        if (was) touchSteer.reset()
        if (scene.on && abs(scene.yaw) > .5) steeringNow = scene.steer(s)
        if (!brake) heldBrake = false else if (heldBrake) s.brake = false
        if (letGo > 0) { letGo -= real; if (!s.throttle && !s.brake) s.throttle = true else if (throttle) letGo = 0.0 }
    }
    private fun endLesson(known: Boolean) {
        val l = lesson ?: return; lesson = null; calm = 0.0
        if (known) { val b = l.card.bit; taughtNow = taughtNow or b; scope.launch { repo.addTaught(b) } }   // (one that was cut short comes again)
        publish(force = true)
    }
    /** Before the step of a frame ([real] s): is there anything to be shown, has he done it, and how slowly does the game go meanwhile? A race with friends cannot wait. */
    private fun teach(real: Double) {
        val s = sim; val r = s.race; val on = s.phase == Phase.RUNNING && s.pause == PauseState.NONE && !(s.mode.pod && r.finished); var want = 1.0
        val l = lesson; val t = min(real, .1)
        if (l == null) {
            if (s.phase != Phase.RUNNING || s.mode.pod && (flying || r.countdown > 0)) calm = 0.0 else if (on) calm += t
            if (s.hits == 0 || s.phase != Phase.RUNNING) hurtFor = 0.0 else if (on) hurtFor += t
            if (on && !scene.on) offer(real)
        }
        // (he has left it, or steers the other way now)
        else if (s.phase != Phase.RUNNING || s.mode.pod && r.finished || l.card.race?.let { it != s.mode.pod } == true || l.card.steers && (l.card != Card.TILT) != touchMode) endLesson(false)
        else {
            if (l.start && !shoot) r.energy = 1.0   // (so he sees what it is like when it is full)
            if (!on) { if (l.card == Card.HIT) lessonT = 0.0 }   // (paused: the ring begins again)
            else {
                lessonT += t
                if (l.start) {
                    if (lessonT > LESSON_LONGEST) shoot = true
                    if (!shoot) want = if (r.countdown > .05) LESSON_COUNT else LESSON_WAIT
                    else if (r.countdown > 0) r.countdown = max(1e-4, r.countdown - real * 7)   // (what is left of the countdown runs off, and the eye comes down behind the orb)
                    else { if (trialOn) r.energy = RACE_ENERGY_START else r.fire(); slow = 1.0; endLesson(true) }   // (a time against the clock gets no boost for nothing)
                } else {
                    if (l.held && !l.done) want = LESSON_SLOW
                    val does = when (l.card) { Card.HIT -> false; Card.BOOST -> r.turbo > 0 || r.ignite > 0; Card.GAS -> throttle; Card.BRAKE -> brake; else -> abs(steeringNow) > LESSON_TURN }
                    if (l.done) { if (lessonT > doneAt + .7) endLesson(true) }
                    else if (l.card == Card.HIT) { if (lessonT > ringOver(l.hits)) endLesson(true) }
                    else if (!l.held && lessonT > LESSON_LIVE) endLesson(true)
                    else {
                        if (lessonT > LESSON_LEAST && does) doingFor += real else if (!does) doingFor = 0.0
                        if (doingFor > LESSON_TURNED || l.card == Card.BOOST && does || lessonT > LESSON_LONGEST) { doneAt = lessonT; lesson = l.copy(done = true); buzz(20); publish(force = true) }
                    }
                }
            }
        }
        slow += (want - slow) * min(1.0, real * 7); if (want == 1.0 && slow > .995) slow = 1.0
    }
    private fun offer(real: Double) {
        val s = sim; val r = s.race; val pod = s.mode.pod; if (s.warp >= 0 || s.dive >= 0 || s.holeIn >= 0 || pod && flying) return
        val live = netRace || net?.playing == true; val known = settings.taught or taughtNow
        val grid = s.mode == GameMode.RACE && r.countdown > 0 && r.countdown - real <= RACE_COUNTDOWN
        val m = Situation(hurtFor > LESSON_HURT, s.hits, grid, pod && r.countdown <= 0, r.turbo > 0 || r.ignite > 0, r.energy >= 1.0, pod && !Card.BRAKE.known(known) && tooFast(), calm)
        val n = lessonFor(pod, touchMode, known, m, !live) ?: return
        if (n.start) r.countdown = min(r.countdown, RACE_COUNTDOWN)   // (alone: once the course has been shown)
        lesson = n; lessonT = 0.0; doingFor = 0.0; shoot = false; publish(force = true)
    }
    /** Is there a bend ahead that he would rather brake for? */
    private fun tooFast(): Boolean {
        val r = sim.race; val l = RaceTrack.world.main; val v = r.speed; if (v < 25 || r.air > .1) return false
        var u = v * .5; while (u < v * 1.8) { val i = l.at(r.arc + u); if (!l.ring[i] && v * v * abs(l.curve[i]) > LESSON_BEND) return true; u += 6.0 }
        return false
    }

    // ---- no hard cuts (gl/Dissolve.kt) ----
    /** Counts the changes in the picture that no jump of the eye tells of: another thickness of the wood, Christmas, another element in the same place. */
    @Volatile var cutAsked = 0; private set
    /** How long (s) the picture takes to go over now. */
    val dissolve: Double get() = if (replay != null || flying || tour != null && inTour && sim.race.countdown > 0) DISSOLVE_SHOT else if (inRun() && sim.phase == Phase.RUNNING && !Gallery.active) (if (sim.mode.pod && sim.race.backAt in 0.0.. .1) DISSOLVE_BACK else DISSOLVE_RUN) else DISSOLVE_CALM

    // ---- a race seen again (sim/Tape.kt, sim/Replay.kt) ----
    /** The tape of the race that is run or was run last. */
    private var tape: RaceTape? = null
    /** What is played now; [watched]: on its own, not behind the result. */
    @Volatile private var replay: Replay? = null; private var watched = false; private var replayTitle: String? = null
    private val theatre = ReplayStage(); private var shown = 0 to 0
    /** 0 no replay, 1 one behind the result, 2 one that is watched. */
    val replayShown: Int get() = if (replay == null || inRun()) 0 else if (watched) 2 else 1
    val watching: Boolean get() = replay != null && watched
    /** A run or a race goes on (nothing that hitches may be done now that can wait). */
    val playing: Boolean get() = inRun()

    private fun play(t: RaceTape, laps: Boolean, full: Boolean, from: Int = 0, title: String? = null) {
        val scenes = scenesOf(t, laps); if (scenes.isEmpty() || t.track != RaceTrack.index) return
        replay = Replay(t, RaceTrack.world, scenes, !laps, !full, ::trunksBy).also { if (from in scenes.indices) it.go(from) }; watched = full; replayTitle = title
    }
    private fun endReplay() { if (replay == null) return; theatre.back(sim); replay = null; watched = false; replayTitle = null; keyCx = Int.MIN_VALUE; rig.fresh() }
    /** The scenes that can be shown: of a race in stages only those of the stage that stands. */
    private fun scenesOf(t: RaceTape, laps: Boolean): List<Scene> { val all = if (laps) t.lapScenes() else t.best(); val me = t.pods.firstOrNull(); if (RaceTrack.grand == null || me == null) return all
        fun here(at: Double) = me.at(at)?.lap?.let { min(it, RaceTrack.laps - 1) } == RaceTrack.leg
        return all.filter { here(it.from + .1) && here(it.to - .1) } }
    /** The best scenes of the race that is over, or its laps from lap [from] on. */
    fun watch(laps: Boolean, from: Int = 0) = post { val t = tape; if (t != null && t.any && sim.phase == Phase.FALLEN && sim.mode == GameMode.RACE) { endReplay(); play(t, laps, true, from); publish(force = true) } }
    /** A time trial out of the log. */
    fun watchRun(at: Long) { val g = trials?.run(at) ?: return; watchRun(g, trialName(at)) }
    fun watchRun(g: Ghost, title: String) {
        onCourse(g.track) { val s = sim; if (inRun() || netRace) return@onCourse
            s.raceField = emptyList(); s.raceSlot = 0; s.trackId = g.track; lastRaceTrack = g.track; CoursePick.index = g.track; s.reset(s.difficulty, GameMode.RACE, Phase.MENU, s.elapsed); previousPhase = Phase.MENU; endReplay(); keyCx = Int.MIN_VALUE
            play(g.tape(), true, true, 0, title); publish(force = true) }
    }
    private fun trialName(at: Long) = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.ENGLISH).format(java.util.Date(at))
    /** Back from the replay to the result, or to the menu. */
    fun stopWatching() = post { val fromLog = replayTitle != null; endReplay(); if (sim.phase == Phase.FALLEN) behind() else if (fromLog) { ownRaces(); sim.reset(sim.difficulty, sim.mode, Phase.MENU, sim.elapsed); keyCx = Int.MIN_VALUE }; publish(force = true) }
    /** Behind the result the best scenes run by themselves. */
    private fun behind() { val t = tape; if (replay == null && t != null && t.any && sim.mode == GameMode.RACE) play(t, laps = false, full = false) }
    fun skipScene(d: Int) = post { replay?.let { r -> if (d < 0 && r.t - r.scene.from > 1.5) r.go(r.k) else if (r.k + d >= r.scenes.size) { if (watched) stopWatching() } else r.go((r.k + d).coerceAtLeast(0)); publish(force = true) } }
    fun nextCam() = post { replay?.nextCam() }

    /** This frame's picture of the tape: the orbs where they were, the eye where the director has it. */
    private fun playReplay(raw: Double) {
        val r = replay ?: return; r.step(min(raw, .05)); if (r.over) { val full = watched; if (full) { publish(force = true); stopWatching() }; r.step(0.0) }
        theatre.show(sim, r); rebuildWorldIfNeeded(); val c = camera
        c.ex = r.eye.x; c.ey = r.eye.y; c.ez = r.eye.z; c.tx = r.target.x; c.ty = r.target.y; c.tz = r.target.z; c.upX = r.up.x; c.upY = r.up.y; c.upZ = r.up.z; c.fov = r.fov; c.rotX = 0.0; c.rotY = 0.0; c.rotZ = 0.0
        val s = sim; val o = s.race.orb; lampX = s.x + o.up.x * 1.4; lampY = s.race.y + ORB_R + o.up.y * 1.4; lampZ = s.z + o.up.z * 1.4; lampIntensity = LAMP_INTENSITY
    }
    /** The trunks near a place of the course (for the eyes that keep clear of them). */
    private fun trunksBy(x: Double, z: Double): List<Tree> { val out = ArrayList<Tree>(8); val a = floor(x / 48).toInt(); val b = floor(z / 48).toInt(); for (i in -1..1) for (j in -1..1) for (t in groveCells[groveKey(a + i, b + j)] ?: continue) if (abs(t.x - x) < 14 && abs(t.z - z) < 14) out += t; return out }

    // ---- a time trial: alone against the clock, and against a run driven before ----
    private var trialOn = false; private var trialOf: Ghost? = null; private var trialDare: String? = null; private var trialResult: TrialUi? = null
    /** On the card's course against one's own best; [against] a run from the log, or ([dare]) one a friend has sent. */
    fun startTrial(against: Ghost? = null, dare: String? = null) { val k = against?.track ?: cardCourse(); post { if (!readying && filmed()) { readying = true; publish(force = true) } }; onCourse(k) { if (!inRun() && net?.pendingStart == null) { if (net?.playing == true) net?.leavePlay(); trial(against, dare, k) } } }
    /** Not a time trial any more: the next tap is a race. */
    fun endTrial() = post { trialOn = false; trialOf = null; trialDare = null }
    /** Does [then] on the game's thread as soon as course [k] stands (it is built off it). */
    private fun onCourse(k: Int, then: () -> Unit) {
        val t = CourseCatalog.norm(k); val n = ++courseTurn
        val there = CourseWorlds.standing(t); if (there != null && tours[t]?.world === there) { post { comeTo(there, n, then) }; return }
        scope.launch(Dispatchers.Default) { val w = CourseWorlds.get(t); tourOf(w); filmOn(w); post { comeTo(w, n, then) } }
    }
    /** What is to happen once [aheadWorld] is on the GPU: until then the old picture stays, and nothing waits. */
    private var thenOn: (() -> Unit)? = null; private var thenWaited = 0; private var thenTurn = 0
    @Volatile private var courseTurn = 0
    /** A course that is going to be in the picture soon: the renderer brings it up a little a frame, and says so in [courseUp]. */
    @Volatile var aheadWorld: com.woodlandweave.run.world.CourseWorld? = null; private set
    @Volatile var courseUp: com.woodlandweave.run.world.CourseWorld? = null
    private fun comeTo(w: com.woodlandweave.run.world.CourseWorld, turn: Int, then: () -> Unit) { if (turn != courseTurn) return; aheadWorld = w; thenOn = then; thenTurn = turn; thenWaited = 0 }
    private fun courseComes() {
        val t = thenOn ?: return
        if (thenTurn != courseTurn) { thenOn = null; return }
        if (courseUp !== aheadWorld && ++thenWaited < COURSE_WAIT) return   // (nobody draws, or it is very slow: it goes on without)
        thenOn = null; readying = false; t()
    }
    /** The looks at the courses, made with them, off this thread. */
    private val tours = java.util.concurrent.ConcurrentHashMap<Int, CourseTour>()
    private fun tourOf(w: com.woodlandweave.run.world.CourseWorld): CourseTour = tours[w.index]?.takeIf { it.world === w } ?: CourseTour(w).also { tours[w.index] = it; if (tours.size > 3) tours.keys.firstOrNull { k -> k != w.index }?.let { k -> tours.remove(k) } }
    private fun trial(against: Ghost?, dare: String?, k: Int) {
        readying = false; val s = sim; s.trackId = CourseCatalog.norm(k); RaceTrack.select(s.trackId); ownRaces(); applySelection(); trialOn = true; trialOf = against; trialDare = dare; trialResult = null
        if (against != null) { s.difficulty = Difficulty.values()[against.difficulty.coerceIn(0, 2)]; CoursePick.index = against.track }
        ghost = against ?: trials?.best(CourseCatalog.norm(k), s.difficulty.ordinal)
        s.mode = GameMode.RACE; s.raceField = ghost?.let { g -> listOf(RivalSpec("ghost", if (dare != null) g.name else if (against != null) "Run of ${trialName(g.at).substringBefore(',')}" else "Your best", RivalKind.GHOST, 1, if (g.colour == myOrbColour) (g.colour + 1) % ORB_COLOURS else g.colour)) } ?: emptyList()
        s.raceSlot = 0; s.trackId = CourseCatalog.norm(k); lastRaceTrack = s.trackId; s.cell = ""; keyCx = Int.MIN_VALUE; beginHere(s); toGrid(); letGo(); audio.play(Sting.START); publish(force = true)
    }
    private var ghost: Ghost? = null
    /** The ghost drives as it did. */
    private fun driveGhost() { val g = ghost ?: return; val s = sim; if (!trialOn || s.phase != Phase.RUNNING) return; val rv = s.rivals.firstOrNull { it.spec.kind == RivalKind.GHOST } ?: return; ghostAt(rv, g, if (s.race.countdown > 0) -s.race.countdown else s.race.time + s.race.coast) }
    /** Over: it is written down, kept if it is the best, and whoever sent the time to beat hears of it. */
    private fun trialOver() {
        val t = tape ?: return; val s = sim; val g = Ghost.of(t, s.difficulty.ordinal, net?.me?.name ?: "You", settings.orbColour, System.currentTimeMillis()) ?: return
        val before = trials?.best(g.track, g.difficulty)?.timeMs ?: 0; val best = trials?.add(g) ?: false
        trialResult = TrialUi(g.at, g.timeMs, before, best, if (ghost != null) s.rivals.firstOrNull()?.name ?: "" else "", ghost?.timeMs ?: 0, trialDare != null); trialDare?.let { net?.dareDone(it, g.timeMs) }
    }

    // ---- driving about while the others are waited for ----
    /** Out on a course without a race: nothing counts there, no clock, no laps, no records. */
    var practice = false; private set
    /** Onto the card's course (a room's game has begun, the others are not there yet). */
    fun startPractice() { val k = cardCourse(); onCourse(k) { practise(k) } }
    private fun practise(k: Int) {
        readying = false; val s = sim; if (net?.playing != true || net?.pendingStart != null || netRace && s.phase == Phase.RUNNING && !s.race.finished) return
        endReplay(); netRace = false; netColour = -1; trialOn = false; ghost = null; tour = null; tape = null; practice = true; s.pause = PauseState.NONE
        s.mode = GameMode.RIDE; s.difficulty = settings.difficulty; s.raceField = emptyList(); s.raceSlot = 0; s.trackId = CourseCatalog.norm(k); RaceTrack.select(s.trackId); lastRaceTrack = s.trackId; s.cell = ""; keyCx = Int.MIN_VALUE
        beginHere(s); letGo(); publish(force = true)
    }

    /** Which place the menu asked for when the last start was looked for; counts the ones looked for and the one that stands. */
    private var startFor: StartPlace? = null; private var startRoll = 0; private var startSet = 0
    /** He has tapped before the start was there. */
    private var startWanted = false
    private var lastHarm = 0
    /** The starts that are ready; filled while the menu is open. */
    private val shelf = StartShelf(); @Volatile private var menuOpen = true; private val filling = java.util.concurrent.atomic.AtomicBoolean()

    /**
     * The next run's start. One from the shelf is there at once; else it is looked for and its ground made off this thread. [show]: he has picked it in the menu, so it is shown at once, also after a
     * fall; otherwise the menu goes there by itself when it opens.
     */
    private fun rollStart(at: StartPlace, show: Boolean) {
        startFor = at; val n = ++startRoll; val last = sim.start.land
        shelf.take(at, last)?.let { q -> Footing.ahead(q.ground); placeStart(q.start, n, show); fillShelf(); return }
        scope.launch(Dispatchers.Default) {
            val next = runCatching { Starts.pick(at, last).also { Footing.ahead(it.x, it.z) } }.getOrDefault(Start.MIDDLE)
            post { if (n == startRoll) placeStart(next, n, show); fillShelf() }   // (unless he has picked another since)
        }
    }
    private fun placeStart(next: Start, n: Int, show: Boolean) {
        startSet = n; val s = sim; s.start = next
        if ((s.phase == Phase.MENU || show && s.phase == Phase.FALLEN) && !s.mode.pod && !netRace && !Gallery.active) { s.reset(s.difficulty, s.mode, Phase.MENU, s.elapsed); keyCx = Int.MIN_VALUE; previousPhase = Phase.MENU; publish(force = true) }
        if (startWanted) { startWanted = false; readying = false; if (!settings.mode.pod) start() }
    }
    /** Only while the menu is open: a run needs that thread for its own ground. */
    private fun fillShelf() {
        if (films || !menuOpen || settings.mode.pod || !filling.compareAndSet(false, true)) return
        val at = settings.startPlace; scope.launch(Dispatchers.Default) { try { shelf.fill(at) { menuOpen } } finally { filling.set(false) } }
    }

    /** The card on show: its course (built already, so this thread does not wait) stands behind the menu, and its records are shown. */
    fun showCourse(index: Int) {
        if (films) { post { if (settings.mode.pod && !inRun() && !netRace) { if (sim.phase == Phase.FALLEN && !watching && !Gallery.active && CourseCatalog.norm(index) != RaceTrack.standing) backToMenu(); if (sim.phase == Phase.MENU) notReady(); publish(force = true) } }; return }
        if (!sim.mode.pod || inRun()) return
        if (CourseCatalog.norm(index) != RaceTrack.index) { onCourse(index) { showHere(index) }; shownTurn = courseTurn }
        else if (shownTurn == courseTurn) courseTurn++   // (back on the card that is on show, before the other one was there)
    }
    private var shownTurn = -1
    private fun showHere(index: Int) {
        val s = sim
        if (s.phase != Phase.MENU && s.phase != Phase.FALLEN || !s.mode.pod || netRace || watching || Gallery.active || CourseCatalog.norm(index) == RaceTrack.index) return
        endReplay(); if (s.mode == GameMode.RIDE || trialOn) ownRaces(); trialOn = false; tape = null; s.trackId = CourseCatalog.norm(index); lastRaceTrack = s.trackId
        s.reset(s.difficulty, s.mode, Phase.MENU, s.elapsed)
        keyCx = Int.MIN_VALUE; previousPhase = Phase.MENU
        publish(force = true)
    }

    fun pause() = post {
        if (netRace) return@post   // (a race with friends cannot be paused: their clocks run on)
        if (requestPause(sim)) { touch = 0.0; touchHold = null; touchSteer.reset(); trace.flush(); publish(force = true) }
    }

    fun resume() = post {
        if (requestResume(sim)) { recenterTilt(); publish(force = true) }
    }

    fun exitToMenu() = post {
        if (netRace || practice || trialOn || net?.playing == true) { endReplay(); net?.leavePlay(); ownRaces(); trialOn = false; sim.reset(sim.difficulty, sim.mode, Phase.MENU, sim.elapsed); keyCx = Int.MIN_VALUE; publish(force = true); return@post }
        if (requestExit(sim)) publish(force = true)
    }

    // ---- the multiplayer race ---------------------------------------------------------------

    private val netLead = ((1.15 + RACE_COUNTDOWN + RACE_TOUR_SHORT) * 1000).toLong()
    /** The moment of the go on this phone's steady clock (ns). */
    private var goNano = 0L
    /** A start from the network: the race begins so that its go (after the wake-up, the look at the course and the countdown) falls on the agreed moment. */
    private fun netBeforeStep() {
        val n = net ?: return
        val ss = n.pendingStart ?: return
        val now = System.currentTimeMillis()
        // (the course is built already, RaceNet has seen to it: it goes to the GPU while the start is waited for)
        CourseCatalog.norm(ss.rules.track).let { k -> if (aheadWorld?.index != CourseWorlds.real(k) && CourseWorlds.ready(k)) { val w = CourseWorlds.get(k); aheadWorld = w; thenOn = null; courseTurn++; scope.launch(Dispatchers.Default) { tourOf(w) } } }
        if (now < ss.goAtLocalMs - netLead) return
        goNano = System.nanoTime() + (ss.goAtLocalMs - now) * 1_000_000
        beginNetRace(ss, now - (ss.goAtLocalMs - netLead))
        n.startConsumed()
    }

    /** The grid from the start list (the other players as remote pods), the rules' difficulty; [lateMs] late: the look at the course is cut short by it, then the countdown. */
    private fun beginNetRace(ss: Session, lateMs: Long) {
        val s = sim
        val n = net ?: return
        val mine = ss.entries.firstOrNull { it.dev == n.me.dev } ?: return
        endReplay(); practice = false; trialOn = false; ghost = null; netDone = false
        s.pause = PauseState.NONE
        s.mode = GameMode.RACE
        s.trackId = CourseCatalog.norm(ss.rules.track)
        RaceTrack.select(s.trackId)
        s.difficulty = Difficulty.values()[ss.rules.difficulty.coerceIn(0, 2)]
        s.raceField = ss.entries.filter { it.dev != mine.dev }.map { RivalSpec(it.dev, it.name, RivalKind.REMOTE, it.slot, colour = it.colour) }
        netColour = mine.colour
        s.raceSlot = mine.slot
        s.cell = ""; keyCx = Int.MIN_VALUE
        beginHere(s, atOnce = true); toGrid(friends = true)
        val late = lateMs / 1000.0
        if (late > 1.15) { s.phase = Phase.RUNNING; s.phaseTime = 0.0; s.race.countdown = max(0.0, RACE_COUNTDOWN + RACE_TOUR_SHORT - (late - 1.15)) }
        else if (late > 0) s.phaseTime = late
        netRace = true
        letGo()
        audio.play(Sting.START)
        publish(force = true)
    }
    private var netDone = false

    /**
     * The race clock of a race with friends is the real one: a phone that has hung for a moment makes up for it at once, in small steps, so its orb is where the others have carried it on to.
     */
    private fun netCatchUp() {
        val s = sim; if (!netRace || s.phase != Phase.RUNNING || s.race.finished) return; var n = 0
        while (n++ < 24) { val real = (System.nanoTime() - goNano) / 1e9; val mine = if (s.race.countdown > 0) -s.race.countdown else s.race.time; val behind = real - mine; if (behind < .034 || behind > 20) break; stepSimulation(s, steeringNow, min(behind, .05)) }
    }

    /** During a race with friends: our state out with every picture, theirs in. */
    private fun netAfterStep() {
        if (!netRace) return
        val n = net
        val ss = n?.session
        val s = sim
        if (n == null || ss == null) { netRace = false; return }
        val now = System.nanoTime()
        if (now - lastSendNs >= (if (s.phase == Phase.RUNNING) 14_000_000L else 500_000_000L) && (s.phase == Phase.RUNNING || s.phase == Phase.FALLEN)) { lastSendNs = now; n.sendState(sampleOf(s, if (s.race.countdown > 0) -s.race.countdown else s.race.time + s.race.coast, s.foCaughtT)) }
        val t = s.race.time + s.race.coast
        if (s.race.finished && !netDone) { netDone = true; n.finished((s.race.finishTime * 1000).roundToInt()) }
        for (rv in s.rivals) {
            if (rv.spec.kind != RivalKind.REMOTE) continue
            val track = n.tracks[rv.id]
            if (track != null) synchronized(track) { applyRemote(rv, track, now / 1e9, t) }
            ss.done[rv.id]?.let { ms -> rv.race.finished = true; rv.race.finishTime = ms / 1000.0; rv.race.lap = RaceTrack.laps }
            // left the race, or not heard of for 15 s while we race: out
            if (!rv.race.finished && (rv.id in ss.gone || (s.phase == Phase.RUNNING && s.race.time > 15 && rv.heardAt < s.race.time - 15))) rv.out = true
        }
    }

    /** No race with friends, no driving about: the player's own mode, level and field come back. */
    private fun ownRaces() {
        endReplay(); if (!netRace && !practice && !trialOn && sim.mode == settings.mode && sim.raceField.isNotEmpty()) return
        netRace = false; netColour = -1; practice = false; ghost = null; tour = null
        val s = sim
        s.mode = settings.mode; s.difficulty = settings.difficulty
        s.raceField = if (s.mode == GameMode.RACE) aiField(AI_RIVALS, s.difficulty, settings.orbColour) else emptyList(); s.raceSlot = 0
        if (s.mode.pod) placeOnGrid(s)
        s.cell = ""
    }

    // The sensor callback (main thread) and the commands (GL thread) both touch the calibration.
    fun recenterTilt() { synchronized(tiltCal) { tilt = 0.0; resetTilt(tiltCal, nowMs()) } }

    fun onTiltSample(raw: Double, angle: Int, now: Double) {
        synchronized(tiltCal) { tilt = updateTilt(tiltCal, raw, angle, now) }
    }

    // ---- helpers --------------------------------------------------------------------------

    private fun nowMs() = SystemClock.uptimeMillis().toDouble()   // the same clock the tilt sensor stamps its samples with
    /** The run gone through unseen in the menu, so that its code is quick when it is wanted (sim/Rehearsal.kt). */
    private val rehearsal = Rehearsal(); private var menuFrames = 0
    /** For the loading log (diag/LoadLog.kt): a run that is going on, also while it is paused; what it is; how fast he is. */
    val stillRun: Boolean get() = sim.phase == Phase.AWAKENING || sim.phase == Phase.RUNNING || sim.phase == Phase.FALLING
    fun runHeader() = "mode=${sim.mode} level=${sim.difficulty}" + if (sim.mode.pod) " course=${RaceTrack.name}" else ""
    val paceNow: Double get() = if (sim.mode.pod) sim.race.speed else runSpeed(sim)
    private fun inRun() = (sim.phase == Phase.AWAKENING || sim.phase == Phase.RUNNING) && sim.pause == PauseState.NONE

    /** The menu, or a fully paused run: nothing on screen moves fast, so the renderer may hold 30 fps (see GameRenderer.onDrawFrame). */
    val idleScreen: Boolean get() = menuClip != null || map == null && replay == null && (look == null || filmTime > FILM_AWAKE) && (sim.phase == Phase.MENU && sim.pause == PauseState.NONE || sim.pause == PauseState.PAUSED)

    private fun applySelection() {
        val s = sim
        if (s.mode == settings.mode && s.difficulty == settings.difficulty) return
        val wasRace = s.mode.pod
        s.mode = settings.mode
        s.difficulty = settings.difficulty
        s.cell = ""
        // the Race mode starts (and its menu shows the pod) on the grid; the other modes where the next run starts
        if (s.mode.pod) { if (!netRace) { s.raceField = if (s.mode == GameMode.RACE) aiField(AI_RIVALS, s.difficulty, settings.orbColour) else emptyList(); s.raceSlot = 0 }; placeOnGrid(s) }
        else if (wasRace) { s.x = s.start.x; s.z = s.start.z; s.heading = s.start.heading }
    }

    private fun buzz(vararg p: Long) { if (settings.haptics) haptics.pulse(*p) }

    private fun smoothstep(x: Double, a: Double, b: Double): Double {
        if (x <= a) return 0.0
        if (x >= b) return 1.0
        val t = (x - a) / (b - a)
        return t * t * (3 - 2 * t)
    }

    private fun smootherstep(x: Double, a: Double, b: Double): Double {
        if (x <= a) return 0.0
        if (x >= b) return 1.0
        val t = (x - a) / (b - a)
        return t * t * t * (t * (t * 6 - 15) + 10)
    }

    init { Thread({ Footing.prepare() }, "wilds-load").apply { isDaemon = true }.start() }   // (the world is read while the app opens)

    // ---- the frame ------------------------------------------------------------------------

    /** [real]: s since the last one, for the game; [seen]: for who looks at the screen (while a film covers what is being loaded, the game's time waits: [covered]). */
    fun frame(real: Double, seen: Double = real, covered: Boolean = false) {
        theatre.back(sim)   // (the tape's orbs out of the picture: whatever is worked out is worked out with the live ones)
        var command = commands.poll()
        while (command != null) { command(); command = commands.poll() }
        if (Gallery.active) { dim(seen, false); galleryFrame(real); return }
        val s = sim
        courseComes(); nextStage(real); dim(seen, covered); pickClip(real)
        if (menuClip != null) { filmFrame(real); return }
        flyTour(); if (map != null) { mapFrame(real); if (map != null && !map!!.live) { s.elapsed += real; netBeforeStep(); if (s.phase != Phase.MENU) shutMap(); handleEvents(real); publish(force = false); return } } else runFilm(real)
        rebuildWorldIfNeeded()
        // In the menu and while paused a drag (or tilt) looks around; while running it steers.
        val lookMode = s.phase == Phase.MENU || s.phase == Phase.FALLEN || s.pause != PauseState.NONE
        steeringNow = when {
            lookMode && abs(touch) > 0.06 -> touch.coerceIn(-1.0, 1.0)
            // Touch steering is a spring after the finger's side and drag, not the finger itself (see TouchSteer): no jerk, no corner.
            touchMode -> if (lookMode) { touchSteer.reset(); 0.0 } else touchSteer.step(touchTarget(touchHold, nowMs().toLong()), real, if (s.powerUp == PowerUpType.BOOST) BOOST_FAST else 1.0)
            else -> getSteering(false, touch, tilt)
        }
        s.throttle = throttle; s.brake = brake
        teach(real); act(real); val raw = if (s.pause == PauseState.NONE) real * slow * scene.pace else real; went = raw
        if (lesson?.start == true && !shoot) s.race.countdown = max(s.race.countdown, raw + .001)   // (it is not over before he starts)
        netBeforeStep()
        val thrown = s.portalN; val wasX = s.x; val wasZ = s.z
        s.behind = !s.mode.pod && !Gallery.active && settings.runView.back > 0 && runner.out > .98   // (the gates and the holes take his orb first, then the eye)
        stepSimulation(s, steeringNow, raw); netCatchUp()
        if (menuOpen && s.phase == Phase.MENU && ++menuFrames > 90 && thenOn == null) rehearsal.step(s, { aiField(AI_RIVALS, s.difficulty, settings.orbColour) }, 1_500_000L) else if (!menuOpen) menuFrames = 0
        // (a portal has thrown him somewhere else, or he has left the run and stands at the next start: that place is there in this very frame. Without it he stood on the old place's ground for one
        // frame, and the view then fell out of the air or came up through the earth to the right height, 5.9.2)
        if (s.portalN > thrown || hypot(s.x - wasX, s.z - wasZ) > 12) { keyCx = Int.MIN_VALUE; rebuildWorldIfNeeded() }
        val inMenu = s.phase == Phase.MENU || s.phase == Phase.FALLEN; if (inMenu != menuOpen) { menuOpen = inMenu; if (inMenu) fillShelf() }
        if (!s.mode.pod) Footing.track(s, raw)
        netAfterStep(); driveGhost()
        if (s.mode == GameMode.RACE && s.phase == Phase.RUNNING && s.pause == PauseState.NONE) tape?.note(s, net?.me?.name ?: "You", myOrbColour)
        trace.onStep(s, raw)
        handleEvents(raw)
        if (replay != null && !inRun() && s.mode.pod) { publish(force = false); playReplay(raw) } else { if (look != null && s.phase == Phase.MENU) filmCamera(raw) else updateCamera(raw); publish(force = false) }
    }

    private fun rebuildWorldIfNeeded() {
        val s = sim
        // An orb moves 3-4 times as fast as the runner: the window of trees round it is made again only every third cell (18 m), so about as often per second as on foot.
        val race = s.mode.pod
        if (race) Footing.course() else if (inRun()) Footing.forest(s.x, s.z, -sin(s.heading), -cos(s.heading)) else Footing.forest(s.x, s.z)
        val step = if (race) 3 else 1
        val fly = if (flying) tour?.eye else if (replay != null) (if (!inRun()) replay?.eye else null) else if (look != null && race) filmEye else null; val ax = fly?.x ?: s.x; val az = fly?.z ?: s.z   // (the trees stand round the eye, wherever it is)
        val cx = floor(ax / (CELL * step)).toInt() * step; val cz = floor(az / (CELL * step)).toInt() * step
        if (s.cell.isNotEmpty() && cx == keyCx && cz == keyCz && s.universe == keyUniverse && keyLevel == Footing.level) return
        LoadLog.load(LoadLog.Load.WINDOW) { rebuildWorld(cx, cz, ax, az) }
    }
    private fun rebuildWorld(cx: Int, cz: Int, ax: Double, az: Double) {
        val s = sim; val race = s.mode.pod
        keyCx = cx; keyCz = cz; keyUniverse = s.universe; keyLevel = Footing.level
        roofTrees = emptyList()
        s.cell = "$cx,${cz}u${s.universe}"
        if (race) {   // the course's own trees (world/Placement), those within reach
            s.trees = grove(ax, az)
            secrets = emptyList(); gates = emptyList(); dayGates = emptyList()
            worldCx = cx; worldCz = cz
            refreshForestPollen(cx, cz, s.universe)
            worldVersion++
            return
        }
        val level = levelOf(s.difficulty)
        // The forest layout is the same in every universe: nothing re-rolls (no trees popping up in front of the runner) when
        // a black hole is entered or left. Only the hue changes with the universe (4.1.0: the holes and their clearings stay too).
        var trees = treesAround(cx, cz, level.treeGap, RADIUS)
        if (s.mode == GameMode.FREEROAM) {
            secrets = secretsAround(s.x, s.z)
            gates = gatesAround(s.x, s.z)
            dayGates = dayGatesAround(s.x, s.z)
            val holes = holesAround(s.x, s.z)   // (the same in every universe: nothing pops up at a hole)
            fun open(x: Double, z: Double) =
                secrets.all { hypot(x - it.x, z - it.z) > SECRET_CLEARING } &&
                    gates.all { hypot(x - it.x, z - it.z) > GATE_CLEARING } &&
                    dayGates.all { hypot(x - it.x, z - it.z) > DAYGATE_CLEARING } &&
                    holes.all { hypot(x - it.x, z - it.z) > HOLE_CLEARING }
            trees = trees.filter { open(it.x, it.z) }
        } else { secrets = emptyList(); gates = emptyList(); dayGates = emptyList() }
        if (Gallery.active) { if (Gallery.scenic) { val st = Footing.stand(trees); trees = st.round; roofTrees = st.over }; trees = galleryScene(trees) }
        else { val st = Footing.stand(trees); trees = st.round; roofTrees = st.over }   // (by the caves: what stands on the hill, what in the cave)
        s.trees = trees
        worldCx = cx; worldCz = cz
        refreshForestPollen(cx, cz, s.universe)
        worldVersion++
    }

    // The course's trees, by cells of 48 m, made once a course.
    private var groveOf = -1; private var groveCells = HashMap<Long, ArrayList<Tree>>()
    @Volatile private var groveNext: Pair<com.woodlandweave.run.world.CourseWorld, HashMap<Long, ArrayList<Tree>>>? = null
    private fun groveOver(w: com.woodlandweave.run.world.CourseWorld, track: Int): HashMap<Long, ArrayList<Tree>> {
        val out = HashMap<Long, ArrayList<Tree>>()
        for (p in w.placed.plants) out.getOrPut(groveKey(floor(p.x / 48).toInt(), floor(p.z / 48).toInt())) { ArrayList() }.add(Tree(p.x, p.z, p.scale, "c$track:${(p.x * 10).toInt()},${(p.z * 10).toInt()}"))
        return out
    }
    private fun groveKey(a: Int, b: Int) = (a.toLong() shl 32) xor (b.toLong() and 0xffffffffL)
    private fun grove(x: Double, z: Double): List<Tree> {
        val share = Tuning.raceTrees   // (the developer's Racer trees slider thins them)
        if (groveOf != RaceTrack.epoch) {
            groveOf = RaceTrack.epoch; val w = RaceTrack.world; groveCells = groveNext?.takeIf { it.first === w }?.second ?: groveOver(w, RaceTrack.index)   // (the next stage's are made while it is built)
        }
        val out = ArrayList<Tree>(); val a = floor(x / 48).toInt(); val b = floor(z / 48).toInt()
        for (i in -3..3) for (j in -3..3) for (t in groveCells[groveKey(a + i, b + j)] ?: continue) if (hypot(t.x - x, t.z - z) < 134 && (share >= 1.0 || hash(floor(t.x).toInt(), floor(t.z).toInt(), 77) < share)) out += t
        return out
    }

    /** Sparse, deterministic forest pollen. Only recycled when it leaves the visible area. */
    private fun refreshForestPollen(cx: Int, cz: Int, universe: Int) {
        if (pollenUniverse != universe) {
            spores.clear()
            pollenUniverse = universe
        }
        val wx = cx * CELL
        val wz = cz * CELL
        for (i in 0 until FOREST_POLLEN_COUNT) {
            val old = spores.getOrNull(i)
            val dx = old?.x?.minus(wx) ?: Double.POSITIVE_INFINITY
            val dz = old?.z?.minus(wz) ?: Double.POSITIVE_INFINITY
            if (old == null || dx * dx + dz * dz > 46.0 * 46.0) {
                val generation = pollenGeneration++
                val sx = wx + (hash(cx + i * 17, cz - i * 11, 701 + generation * 31) - .5) * 64.0
                val sz = wz + (hash(cx - i * 13, cz + i * 19, 709 + generation * 31) - .22) * 68.0
                val h = 1.25 + hash(cx + i * 23, cz - i * 7, 719 + generation * 31) * 2.9
                val phase = hash(cx - i * 5, cz + i * 29, 727 + generation * 31) * (2.0 * PI)
                val strength = .48 + hash(cx + i * 31, cz + i * 3, 733 + generation * 31) * .52
                val spore = Spore(sx, sz, groundHeight(sx, sz), h, phase, strength)
                if (old == null) spores += spore else spores[i] = spore
            }
        }
    }

    private fun handleEvents(raw: Double) {
        val s = sim
        if (s.phase != previousPhase) {
            if (s.phase == Phase.AWAKENING || s.phase == Phase.MENU) {
                orbs.clear(); lastOrbSpawn = 0.0; lastRing = -1
            }
            if (s.phase == Phase.AWAKENING) { dieRef = 0.0; ghostK = 0.0; holeK = 0.0 }
            if (s.phase == Phase.FALLEN && s.mode == GameMode.RACE) { shown = (tape?.takeIf { it.any }?.let { scenesOf(it, false).size to scenesOf(it, true).size } ?: (0 to 0)); if (trialOn) trialOver(); if (netRace) net?.raceOver(); behind() }
            previousPhase = s.phase
            onPhase(s.phase, floor(s.distance).toInt())
        }
        audio.setMode(settings.sound, settings.music, inRun())
        if (s.mode.pod && s.race.shovedAt != lastShoved) { lastShoved = s.race.shovedAt; if (lastShoved >= 0) buzz((14 + 34 * abs(s.race.shovedK)).toLong()) }   // (an orb shoved it)
        if (s.mode.pod) { val hit = max(s.race.ramAt, s.race.rammedAt); if (hit != lastRam) { lastRam = hit; if (hit > 0) { audio.cue(Cue.RAM); if (hit == s.race.rammedAt) buzz(80, 30, 40) } } }   // (a blow under a boost: mine, or one that hit me)
        if (s.impact > 0 && lastImpact <= 0) { buzz(65); audio.impactDip(if (s.mode.pod) 0.5 else 1.0) }   // (a race dulls the music half as deep)
        lastImpact = s.impact
        if (s.harm.count > lastHarm && !(s.harm.peril == Peril.WATER && s.harm.time < .3)) audio.cue(if (s.harm.peril == Peril.LAVA) Cue.BURN else Cue.SPLASH)
        lastHarm = s.harm.count

        // Survive sequence: lights die, a dark moment, then the pursuer arrives.
        val st = surviveStage(s)
        if (st != stage) {
            if (st == SurviveStage.DYING) audio.setMuffled(true)
            if (st == SurviveStage.RED) { audio.play(Sting.THREAT); buzz(40, 40, 90) }
            if (st == SurviveStage.LIT) audio.setMuffled(false)
            stage = st
        }
        val lying = s.phase == Phase.FALLING || s.phase == Phase.FALLEN
        val redGoal = if (st == SurviveStage.RED) (if (lying) 1.0 else .8 + s.threat * .2) else 0.0
        redMix += (redGoal - redMix) * min(1.0, raw * (if (redGoal > redMix) 9.0 else 2.5))
        val dieTarget = if (s.surviveTime >= 0) min(1.0, s.surviveTime / LIGHTS_DIE) else 0.0
        dieRef = if (dieTarget >= dieRef) dieTarget else dieRef + (dieTarget - dieRef) * min(1.0, raw * 1.2)

        updateOrbs(raw)
        raceEvents(); hear(raw)

        if (s.mode == GameMode.FREEROAM) {
            for (g in gates) if (if (s.behind) passGate(s, g, runner.eye[0], runner.eye[2]) else passGate(s, g)) { buzz(30, 40, 30); audio.cue(if (s.surviveTime >= 0) Cue.GHOST else Cue.END) }   // in / out of Survive
            for (g in dayGates) if (enterDayGate(s, g)) break
            for (sec in secrets) if (discoverSecret(s, sec)) onSecret()
        }
        if (s.dive >= 0 && lastDive < 0) { buzz(40, 30, 60, 30, 80); audio.cue(Cue.GHOST) }   // into the day gate
        if (s.dive < 0 && lastDive >= 0) audio.cue(Cue.END)                                   // out of it
        lastDive = s.dive
        if (s.foKick >= 0 && lastFoKick < 0) { buzz(40, 30, 60); audio.cue(Cue.ORB) }   // Follow: the orb comes into view / was nearly caught: the lens kick, with the reverbed pickup sound
        lastFoKick = s.foKick
        if (s.catches > lastCatches) {   // caught it: counted for good at once
            buzz(50, 30, 70, 30, 90)
            val n = s.catches - lastCatches
            uiTotalCatches += n
            scope.launch { repo.addCatches(n) }
        }
        lastCatches = s.catches
        // The Follow orb's drone: louder the nearer it is, from the side it is on; silent when it is not on screen.
        // Follow, and the Survive intro (the red orb rushing past): by the gap and the side. Survive, once the red light is on: the orb is behind him, unseen,
        // so a quiet drone from the middle that swells with the light when he hits a tree (s.threat) and falls back as the light does.
        var orbLv = 0f; var orbPan = 0f
        if (followOrbShown(s)) {
            val dx = s.fox - s.x; val dz = s.foz - s.z; val g = hypot(dx, dz)
            // a catch and the run-off after it (6 s, easing out): louder and heard farther
            val fx = if (s.foCaughtT >= 0.0) 1.0 else (s.foRunT / FOLLOW_CATCH_RUN).coerceIn(0.0, 1.0)
            // and a short surge (0.3 s) at the catch itself and again as it sets off, when the lens kicks
            val burst = max(OrbDrone.burst(s.foCaughtT), if (s.foRunT > 0.0 && s.foCaughtT < 0.0) OrbDrone.burst(FOLLOW_CATCH_RUN - s.foRunT) else 0.0)
            orbLv = OrbDrone.level(g, fx, burst); orbPan = OrbDrone.pan(dx * cos(s.heading) - dz * sin(s.heading), g)
        }
        if (surviveOn(s)) orbLv = max(orbLv, OrbDrone.chaseLevel(redMix, s.threat))
        audio.setOrb(orbLv, orbPan)
    }

    private fun updateOrbs(raw: Double) {
        val s = sim
        val live = orbs.any { it.taken == null }
        if (canSpawnPowerUp(s, lastOrbSpawn, live)) {
            val index = floor(s.distance / powerUpGap()).toInt()
            val p = placePowerUp(s.x, s.z, index, floor(s.distance).toInt(), s.heading)
            // In the open: clear of trunks, stones, cave walls and banks (sim/PowerUpPlace.kt), and of what stands in a gate or a ring.
            if (p != null && PowerUpPlace.settle(s, p) { x, z -> gates.all { hypot(x - it.x, z - it.z) > 5 } && dayGates.all { hypot(x - it.x, z - it.z) > 6 } && secrets.all { hypot(x - it.x, z - it.z) > 5 } && holesAround(x, z).all { hypot(x - it.x, z - it.z) > 8 } }) {
                orbs += Orb(p); lastOrbSpawn = s.distance
            }
        }
        // In-place compaction: keeps the survivors in order without a temporary list and set every frame.
        var kept = 0
        for (r in 0 until orbs.size) {
            val orb = orbs[r]
            val taken = orb.taken
            if (taken != null) { if ((s.elapsed - taken) / MELT >= 1) continue; orbs[kept++] = orb; continue }
            if (hypot(orb.p.x - s.x, orb.p.z - s.z) > 70) continue
            if (collectPowerUp(s, orb.p)) { orb.taken = s.elapsed; onPowerUp(orb.p.type) }
            orbs[kept++] = orb
        }
        while (orbs.size > kept) orbs.removeAt(orbs.size - 1)

        if (lastPowerUp != null && s.powerUp == null) onPowerUpEnd()
        lastPowerUp = s.powerUp
        val ring = if (s.powerUp == PowerUpType.SHOCKWAVE) min(SHOCKWAVE_RINGS - 1, floor(s.powerUpTime / SHOCKWAVE_GAP).toInt()) else -1
        if (ring > lastRing && ring > 0) audio.cue(Cue.RING)
        lastRing = ring
        if (s.warp >= 0 && lastWarp < 0) { buzz(60, 40, 120, 40, 60); audio.cue(Cue.GHOST) }   // into the black hole
        if (s.warpOut >= 0 && lastWarpOut < 0) { buzz(120, 30, 40); audio.cue(Cue.END) }   // out of it
        if (s.warp >= 0 && lastWarp < 0) { Footing.expect(s.portals); lastPortal = 0 }                       // (a portal: the ground of both places is made while he is still here)
        if (s.warp >= 0 && s.portalN > lastPortal) { buzz(30, 20, 90); audio.cue(Cue.GHOST) }   // thrown on to another part of the world
        lastPortal = s.portalN
        lastWarp = s.warp; lastWarpOut = s.warpOut

        val ghostLeft = POWERUP_DURATION - s.powerUpTime
        val ghostTarget = if (s.powerUp == PowerUpType.GHOST) smootherstep(ghostLeft, 0.0, 1.6) else 0.0
        ghostK += (ghostTarget - ghostK) * min(1.0, raw * (if (ghostTarget > ghostK) 7.0 else 5.0))
        if (ghostK < .01) ghostK = 0.0
        val holeTarget = if (s.warp >= 0 || s.warpOut >= 0) 1.0 else 0.0
        holeK += (holeTarget - holeK) * min(1.0, raw * (if (holeTarget > holeK) 12.0 else 5.0))
        if (holeK < .01) holeK = 0.0
    }

    // ---- UI event hooks -------------------------------------------------------------------

    private fun onPhase(next: Phase, score: Int) {
        if (next == Phase.MENU) { selectInMenu(); audio.setMuffled(false) }
        if (next == Phase.FALLING) {
            audio.play(Sting.END)
            uiLast = score; uiBest = max(uiBest, score)
            buzz(70, 60, 110, 60, 150)
            scope.launch { repo.recordScore(score) }
        }
    }

    private fun onPowerUp(type: PowerUpType) {
        lastPowerType = type; activePower = type; leavingPower = null
        buzz(35, 30, 60)
        audio.cue(Cue.GHOST)   // the ghost orb's sound for every orb (and Cue.END, its fading, when it runs out)
    }

    private fun onPowerUpEnd() {
        activePower = null
        leavingPower = lastPowerType
        leavingUntilNs = System.nanoTime() + 1_100_000_000L
        buzz(25)
        audio.cue(Cue.END)
    }

    private fun onSecret() {
        secretCount = sim.found.size
        buzz(30, 50, 30, 50, 80)
        audio.cue(Cue.SECRET)
        if (secretCount > uiBestSecrets) {
            uiBestSecrets = secretCount
            val best = uiBestSecrets
            scope.launch { repo.setBestSecrets(best) }
        }
    }

    // ---- the element viewer (developer settings, bottom tab) ------------------------------------
    // The simulation stands still at the element (it is never stepped), the game's own renderer draws only the element's layers (see Gallery.shows), and the
    // camera turns round it. Touching it plays its sound; the Follow orb weaves through a grove, with its drone, and comes back.

    private var gYaw = 0.6; private var gPitch = 0.2; private var gDist = 10.0; private var gSide = 0.0; private var gLift = 0.0   // (how far the view is pushed aside and up: two fingers)
    // What is shown goes softly after what the fingers ask for (6.7.0): the same way round, without the jerks of a touch screen.
    private var vYaw = 0.6; private var vPitch = 0.2; private var vDist = 10.0; private var vSide = 0.0; private var vLift = 0.0; private var gFresh = true; private var gFree = 1.0
    /** What the gallery's camera turns round. */
    var gFx = 0.0; private set
    var gFz = 0.0; private set
    /** The gallery's camera turns round a place / goes along by itself. */
    val galleryHeld: Boolean get() = Gallery.item?.goes == false
    val galleryGoes: Boolean get() = Gallery.item?.goes == true
    private var gWalk: Gallery.Walk? = null; private var gAll: List<Tree> = emptyList(); private var gAllOver: List<Tree> = emptyList(); private var gNearest = 0.0; private var gFarthest = 0.0; private var gFloor = Double.NaN
    private var gFollow = false; private var gFlee: Gallery.Flee? = null; private var gFleeT = 0.0; private var gFleeKicked = false
    private var gBurstT = -1.0
    private var gSingle: Tree? = null
    private val gTmp = DoubleArray(3)

    /** What was picked last (its place may still be made ready while the element before it is on show). */
    private var gWanted: String? = null
    private var gRide = 0.0; private var gBack = false; private var gTurn = 0.0; private var gStop = false; private val gTouch = Touch(); private val gWork = Collision.Work()
    private var gCave: WildCave? = null; private var gLevel = Double.NaN

    fun galleryOpen(id: String?) = post {
        val s = sim
        gWanted = id
        if (id == null) {
            Gallery.item = null; Gallery.fogPush = 0f
            orbs.clear(); gFollow = false; gFlee = null; gSingle = null; ghostK = 0.0; holeK = 0.0; gCave = null; gWalk = null; gAll = emptyList(); gAllOver = emptyList()
            audio.setOrb(0f, 0f); orbVoices(false); s.throttle = false; s.raceField = emptyList()
            activePower = null; leavingPower = null; lastRing = -1
            if (settings.mode.pod) { val k = if (CoursePick.index in 0 until CourseCatalog.count) CoursePick.index else lastRaceTrack; if (CourseWorlds.ready(k)) s.trackId = k }
            Footing.low(); s.reset(s.difficulty, if (films && settings.mode.pod && RaceTrack.standing < 0) GameMode.CLASSIC else settings.mode, Phase.MENU)
            keyCx = Int.MIN_VALUE; previousPhase = Phase.MENU
            publish(force = true)
            return@post
        }
        val item = Gallery.byId(id) ?: return@post
        if (!item.scenic && item.course < 0) { galleryEnter(item, Gallery.locate(id) ?: Gallery.Spot(0.0, 0.0)); return@post }
        // a far place's ground, a cave, a course: made off this thread, what is on show stays until it is there
        publish(force = true); val thick = levelOf(s.difficulty).treeGap
        scope.launch(Dispatchers.Default) {
            val spot = runCatching {
                if (item.course >= 0) { CourseWorlds.get(item.course); Gallery.Spot(0.0, 0.0) } else (Gallery.locate(id) ?: Gallery.Spot(0.0, 0.0)).also { Footing.ahead(it.x, it.z) }
            }.getOrNull()
            val walk = if (item.view == GalleryView.WALK && spot != null) runCatching { Gallery.walk(spot, thick) }.getOrNull() else null
            post { if (gWanted == id && spot != null && (walk != null || item.view != GalleryView.WALK)) galleryEnter(item, spot, walk) }
        }
    }

    private fun galleryEnter(item: GalleryItem, spot: Gallery.Spot, walk: Gallery.Walk? = null) {
        val s = sim; val id = item.id
        Gallery.item = item; cutAsked++   // (it goes softly over into the picture of another element, and only there)
        gWalk = walk; gFresh = true; gFloor = Double.NaN; gFeet = -999.0; gNearest = item.dist; gFarthest = item.dist
        orbs.clear(); gFollow = false; gFlee = null; gSingle = null; gBurstT = -1.0; ghostK = 0.0; holeK = 0.0; gCave = null; gLevel = Double.NaN
        activePower = null; leavingPower = null; lastRing = -1   // a power-up tapped on the element before goes with it
        audio.setOrb(0f, 0f); orbVoices(false); s.throttle = false; s.raceField = emptyList()
        Footing.low(); camera.upX = 0.0; camera.upY = 1.0; camera.upZ = 0.0
        gYaw = 0.6; gPitch = item.pitch; gDist = item.dist; gSide = 0.0; gLift = 0.0; gRide = 0.0; gBack = false; gTurn = 0.0; gStop = false
        if (item.course >= 0) {
            s.trackId = item.course; s.raceField = aiField(4, Difficulty.NORMAL, settings.orbColour); s.raceSlot = 0
            s.reset(s.difficulty, GameMode.RACE, Phase.RUNNING); placeOnGrid(s); s.race.countdown = 0.0
            if (item.view == GalleryView.GRID) {
                // side by side on the start line
                val at = RaceTrack.line.at(RaceTrack.start + 4.0); putOnLine(s, 0, at, 0.0, 0.0)
                for ((k, rv) in s.rivals.withIndex()) putOnLine(rv, 0, at, (if (k % 2 == 0) -3.4 else 3.4) * (k / 2 + 1), 0.0)
                gFx = s.x; gFz = s.z; gYaw = s.heading + PI + .5
            } else { gYaw = 0.0; gPitch = 0.0; lineUp(item) }
            previousPhase = Phase.RUNNING; s.cell = ""; keyCx = Int.MIN_VALUE; rebuildWorldIfNeeded(); publish(force = true)
            return
        }
        s.reset(s.difficulty, item.mode, Phase.RUNNING)
        previousPhase = Phase.RUNNING
        gFx = spot.x; gFz = spot.z
        if (id == "oak" || id == "pine" || id == "ancient") gSingle = Tree(spot.x, spot.z, 1.0, "gallery-$id")
        s.x = gFx; s.z = gFz; s.cell = ""; keyCx = Int.MIN_VALUE
        if (item.view == GalleryView.CAVE || id == "crystal" || id == "fall") {
            val c = Gallery.caveOf(id); gCave = c; val i = c.place(gFx, gFz, 8.0)
            // (a waterfall is looked at from outside, the crystals from the way)
            if (id == "fall") gYaw = atan2(gFx - c.x, gFz - c.z) + .35 else if (i >= 0) gYaw = atan2(c.built.line.x[i] - gFx, c.built.line.z[i] - gFz)
            if (item.view == GalleryView.CAVE) { gYaw = 0.0; gPitch = 0.0 }
        } else if (item.view == GalleryView.WALK) { gYaw = 0.0; gPitch = 0.0 } else if (item.scenic && spot.angle != 0.0) gYaw = spot.angle
        if (id == "deep") Wilds.pondAt(gFx, gFz)?.let { gLevel = it.level }
        rebuildWorldIfNeeded()
        if (id == "follow") {
            val c = Gallery.groveCentre(s.trees, gFx, gFz)
            gFx = c.first; gFz = c.second
            s.x = gFx; s.z = gFz; s.cell = ""; keyCx = Int.MIN_VALUE
            rebuildWorldIfNeeded()
            // it hovers in the open spot of the grove; a tap makes it run off round the trunks and come back (see galleryTap)
            gFollow = true
            s.fox = gFx; s.foz = gFz; s.foh = 0.0; s.fov = 0.0; s.foCaughtT = -1.0
        }
        if (item.red) s.surviveTime = 30.0   // (its night comes with it)
        item.power?.let { orbs += Orb(PowerUp(gFx, gFz, it, "gallery-orb")) }
        publish(force = true)
    }

    /** The orbs a little before the piece of the course that is to be seen, at speed: mine, two before it, two behind. */
    private fun lineUp(item: GalleryItem) {
        val s = sim; val l = RaceTrack.line; val at = l.s[l.atKnot(item.from)]; val v = raceTop(Difficulty.NORMAL) * .82
        fun put(b: PodBody, on: Double, side: Double) { val n = b.race.resets; b.race.reset(); b.race.resets = n + 1; b.race.countdown = 0.0; b.race.driveT = 9.0; val i = l.at(at + on); putOnLine(b, 0, i, side * l.half[i], v) }
        put(s, 0.0, 0.0); for ((k, rv) in s.rivals.withIndex()) put(rv, doubleArrayOf(13.0, 24.0, -9.0, 34.0)[k % 4], doubleArrayOf(.32, -.30, -.36, .12)[k % 4])
        gRide = 0.0; gFree = 1.0; if (!gFresh) cutAsked++   // (they begin again)
    }

    /**
     * One finger turns the camera round the element (pixels), to every side, over it and down to the ground, from where it is looked up at; two fingers zoom ([zoom] > 1 = closer). It is the same
     * at every element and every area (6.5.0), and the camera stays where it was put. In a cave and on a walk the finger looks round, and two fingers go on along it. Nowhere is it the other way about (6.6.1): the look
     * swings to the side the finger goes, down when it goes down, and what is looked at goes with the finger.
     */
    fun galleryOrbit(dx: Float, dy: Float, zoom: Float) = post {
        val item = Gallery.item ?: return@post
        gYaw -= dx * (if (item.goes) 0.006 else 0.0085)
        gPitch = if (item.goes) (gPitch - dy * 0.0045).coerceIn(-1.35, 1.35) else (gPitch + dy * 0.006).coerceIn(if (item.view == GalleryView.RACE) -1.0 else GALLERY_LOWEST, if (item.view == GalleryView.RACE) 1.2 else GALLERY_HIGHEST)
        if (zoom > 0f && zoom != 1f) { if (item.goes) gRide += ln(zoom.toDouble()) * 9 * (if (gBack) -1 else 1) else gDist = (gDist / zoom).coerceIn(item.dist * 0.30, item.dist * 2.5) }; galleryClear(item)
    }
    /** Two fingers together push the view: aside, up and down (pixels). */
    fun galleryShift(dx: Float, dy: Float) = post {
        val item = Gallery.item ?: return@post; val k = if (item.goes) .006 else gDist * .0014; val far = if (item.goes) 3.0 else item.dist * .8
        gSide = (gSide - dx * k).coerceIn(-far, far); gLift = (gLift + dy * k).coerceIn(-far, far)
    }

    /** A tap on the element: what it does in the game (the orbs' pickup sound, the relics' chime), with a short buzz. */
    fun galleryTap() = post {
        val item = Gallery.item ?: return@post
        val s = sim
        when {
            item.power != null -> {
                // as on a pickup, but the orb stays where it hovers: its sound, its frame and its screen effects for the 5 s, then its fading (galleryFrame)
                val type = item.power
                s.powerUp = type; s.powerUpTime = 0.0
                onPowerUp(type)
            }
            item.id == "follow" -> if (gFlee == null) {
                // as on a catch: it slides apart and together, then the lens kicks and it scurries off away from the camera, round the trunks, and comes back
                val c = camera
                gFlee = Gallery.fleePath(sim.trees, gFx, gFz, gFx - c.ex, gFz - c.ez)
                gFleeT = 0.0; gFleeKicked = false
                s.foCaughtT = 0.0; gBurstT = 0.0
                buzz(40, 30, 60)
            }
            item.id.startsWith("relic") -> { audio.cue(Cue.SECRET); buzz(30, 50, 30) }
            item.id == "gate" -> { audio.cue(Cue.RING); buzz(30, 40, 30) }
            item.id == "daygate" || item.id == "hole" -> { audio.cue(Cue.GHOST); buzz(40, 30, 60) }
            item.id == "pursuer" -> { audio.play(Sting.THREAT); s.threat = 1.0; buzz(40, 40, 90) }
            item.id == "volcano" || item.id == "lava" -> { audio.cue(Cue.BURN); buzz(65) }
            item.id == "lake" || item.id == "deep" || item.id == "fall" -> { audio.cue(Cue.SPLASH); buzz(40) }
            // (the ride through a cave, the walk through a land stops and goes on; an orb on a course gets a boost)
            item.goes -> gStop = !gStop
            item.view == GalleryView.RACE -> { s.race.turbo = RACE_TURBO_TIME; s.race.energy = 1.0; audio.cue(Cue.GHOST); buzz(30) }
        }
    }

    /** What is in the world while the viewer shows one element: only that element and, round it, no trunk within [GALLERY_CLEAR] m (the camera turns there). */
    private fun galleryScene(trees: List<Tree>): List<Tree> {
        val item = Gallery.item ?: return trees
        if (item.id != "follow") {
            secrets = secrets.filter { hypot(it.x - gFx, it.z - gFz) < 1.0 }
            gates = gates.filter { hypot(it.x - gFx, it.z - gFz) < 1.0 }
            dayGates = dayGates.filter { hypot(it.x - gFx, it.z - gFz) < 1.0 }
        }
        gAll = trees; gAllOver = roofTrees; val out = galleryKept(item, gAll); roofTrees = galleryKept(item, gAllOver, true)
        return gSingle?.let { out + it } ?: out
    }

    /**
     * What stays of [trees]: the forest is there round every element, and only what the camera would run into on its way round, or what would hide a small element from it, is not (6.7.0). It is
     * decided for the whole round at once: nothing comes or goes while a finger turns the view. (Until 6.6.1 it was asked anew for every side one looked from.)
     */
    private fun galleryKept(item: GalleryItem, trees: List<Tree>, over: Boolean = false): List<Tree> {
        val c = gCave; val w = gWalk
        if (item.view == GalleryView.CAVE) return if (over) trees else trees.filter { c == null || c.place(it.x, it.z, 3.0) < 0 || abs(c.side) > 2.6 }   // (the way through is free)
        if (item.view == GalleryView.WALK) return if (w == null) trees else trees.filter { w.off(it.x, it.z) > 2.6 + max(it.collisionRadii.first, if (it.stone()) it.outline.first else 0.0) }
        val clear = galleryClearing(item); val round = item.view != GalleryView.GRID && item.id != "crystal" && item.id != "deep"; val whole = item.view != GalleryView.PLACE || item.id == "stone"
        return trees.filter { t ->
            val d = hypot(t.x - gFx, t.z - gFz)
            if (item.id == "stone" && d < .3 || t.id[0] == 'p') true else if (d < clear) false else if (!round) true
            else {
                // (a camera down by the ground sees under the broad crowns, so there it is the trunk, and a pine's low branches; one up among the crowns has them in its way)
                val species = min(2, floor(hash(floor(t.x).toInt(), floor(t.z).toInt(), 200) * 3).toInt()); val high = 24.0 * t.scale
                val reach = if (t.stone()) t.outline.first + 1 else if (gFarthest > 6 || species == 1) 1.0 + t.scale * when (species) { 1 -> 5.5; 2 -> 11.5; else -> 10.0 } else 1.2 + 0.45 * t.scale
                // (going higher the eye comes nearer: from where it is over the trees none is in its way)
                val inner = if (whole) 0.0 else gNearest * sqrt(max(0.0, 1 - (high / gNearest) * (high / gNearest))) - reach
                d > gFarthest + reach || d < inner
            }
        }
    }
    /** Two fingers have taken the camera nearer or farther than it was: the round is another one. What is out stays out. */
    private fun galleryClear(item: GalleryItem) {
        if (item.goes || item.course >= 0 || gFlee != null || gDist in gNearest * .94..gFarthest * 1.06) return
        gNearest = min(gNearest, gDist); gFarthest = max(gFarthest, gDist)
        val was = sim.trees.size + roofTrees.size; val now = galleryKept(item, gAll); val over = galleryKept(item, gAllOver, true); if (now.size + over.size + (if (gSingle != null) 1 else 0) == was) return
        roofTrees = over; sim.trees = gSingle?.let { now + it } ?: now; worldVersion++
    }

    /** How near (m, over the ground) the eye may come to what it turns round. */
    private fun galleryRoom(item: GalleryItem): Double = when { gSingle != null -> 3.2; item.id == "stone" -> 2.4; item.id == "crystal" -> 2.2; item.power != null || item.id == "follow" -> 1.1; item.id == "hole" -> 6.5; item.scenic -> 1.0; else -> 1.6 }
    /** The clearing round the element (m): the trees nearer stand in its way (as in the GameStudio game view: a small one round an orb). */
    private fun galleryClearing(item: GalleryItem): Double = when {
        item.id == "pursuer" -> 5.0
        item.id == "stone" -> 6.0
        item.id == "crystal" -> 5.0
        item.scenic -> 0.0
        item.id == "follow" -> GALLERY_FOLLOW_CLEAR
        item.power != null -> 4.0
        item.id == "oak" || item.id == "pine" || item.id == "ancient" -> GALLERY_CLEAR
        item.id == "hole" -> 12.0
        item.id == "gate" || item.id == "daygate" -> 8.0
        else -> 7.0   // the relics
    }

    /** The height the eye must keep over the land at (x, z), [far] m from (cx, cz) that it turns round: it begins to rise before a steep place, so there is no step in its way (a cave's hill beside its mouth). */
    private fun galleryFloor(x: Double, z: Double, cx: Double, cz: Double): Double {
        fun lie(px: Double, pz: Double): Double { val h = Footing.hill(px, pz); return if (h.isNaN()) groundHeight(px, pz) else h }
        var y = lie(x, z); val dx = x - cx; val dz = z - cz; val r = max(1.0, hypot(dx, dz))
        for (k in 1..12) for (q in -1..1 step 2) { val a = q * k / r; if (abs(a) > PI) continue; y = max(y, lie(cx + dx * cos(a) + dz * sin(a), cz - dx * sin(a) + dz * cos(a)) - k * 2.5) }
        return y
    }

    private fun galleryFrame(raw: Double) {
        val s = sim
        val item = Gallery.item ?: return
        s.elapsed += raw; s.phaseTime += raw
        (if (gFresh) 1.0 else 1 - exp(-raw * 16)).let { k -> vYaw += (gYaw - vYaw) * k; vPitch += (gPitch - vPitch) * k; vDist += (gDist - vDist) * k; vSide += (gSide - vSide) * k; vLift += (gLift - vLift) * k }; gFresh = false
        if (item.view == GalleryView.RACE) { galleryRace(item, raw); return }
        if (item.goes) { galleryRide(raw); return }
        rebuildWorldIfNeeded()
        s.threat = max(0.0, s.threat - raw)
        // the Follow orb: it hovers in place; after a tap the catch glitch, the lens kick, the run-off round the trunks and the way back
        val flee = gFlee
        if (flee != null) {
            gFleeT += raw
            if (s.foCaughtT >= 0.0) { s.foCaughtT += raw; if (s.foCaughtT >= FOLLOW_CATCH_FX) s.foCaughtT = -1.0 }
            if (!gFleeKicked && flee.kicked(gFleeT)) { gFleeKicked = true; s.foKick = 0.0; gBurstT = 0.0; audio.cue(Cue.ORB) }
            if (!flee.at(gFleeT, gTmp)) { gFlee = null; s.foCaughtT = -1.0 }
            s.fox = gTmp[0]; s.foz = gTmp[1]
        }
        if (s.foKick >= 0) { s.foKick += raw; if (s.foKick >= GATE_KICK_TIME) s.foKick = -1.0 }
        // a tapped power-up runs its time (its screen effects, the Shockwave's rings with their sound) and then fades, as in a run
        if (s.powerUp != null) {
            s.powerUpTime += raw
            val ring = if (s.powerUp == PowerUpType.SHOCKWAVE) min(SHOCKWAVE_RINGS - 1, floor(s.powerUpTime / SHOCKWAVE_GAP).toInt()) else -1
            if (ring > lastRing && ring > 0) audio.cue(Cue.RING)
            lastRing = ring
            if (s.powerUpTime >= POWERUP_DURATION) { s.powerUp = null; s.powerUpTime = 0.0; lastRing = -1; onPowerUpEnd() }
        }
        // ...and on the trees round it, as in a run: the Shockwave's rings shove the trunks ahead of it (away from the camera) into the depth, the Ghost
        // turns the forest see-through. The trees the wave took come back once it is over (a tap shows it again).
        if (s.powerUp == PowerUpType.SHOCKWAVE) sweepShockwave(s)
        else if (s.cleared.isNotEmpty() && s.clearedAt.values.all { s.elapsed - it > SHOCKWAVE_DISSOLVE }) { s.cleared.clear(); s.clearedAt.clear(); s.thrown.clear() }
        val ghostTarget = if (s.powerUp == PowerUpType.GHOST) smootherstep(POWERUP_DURATION - s.powerUpTime, 0.0, 1.6) else 0.0
        ghostK += (ghostTarget - ghostK) * min(1.0, raw * (if (ghostTarget > ghostK) 7.0 else 5.0))
        if (ghostK < .01) ghostK = 0.0
        // the camera: round the element, never under the ground; the lamp is the camera's own
        val c = camera
        val gy = groundHeight(gFx, gFz)
        // (under a small element's height the eye goes in towards it along the ground, and looks up at it; round a place it stays where it is, and only the look goes on up)
        val wide = item.view == GalleryView.PLACE && item.id != "stone" && item.id != "crystal"
        val hd = if (wide) vDist * cos(max(vPitch, 0.0)) else max(vDist * cos(vPitch), min(vDist, galleryRoom(item))); val fx = gFx + cos(vYaw) * vSide; val fz = gFz - sin(vYaw) * vSide
        val ty = max(gy + item.lookY + vLift, groundHeight(fx, fz) + .2)
        c.tx = fx; c.tz = fz; c.ty = ty
        c.ex = fx + sin(vYaw) * hd; c.ez = fz + cos(vYaw) * hd
        val cave = gCave
        if (item.id == "crystal" && cave != null) {   // (between the walls, under the vault: as far off as they let it)
            var u = 1.0; while (u > .2) { val i = cave.place(fx + sin(vYaw) * hd * u, fz + cos(vYaw) * hd * u, 3.0); if (i >= 0 && abs(cave.side) < cave.built.line.half[i] - .4) break; u -= .02 }
            gFree += (min(u, 1.0) - gFree) * min(1.0, raw * 9); c.ex = fx + sin(vYaw) * hd * gFree; c.ez = fz + cos(vYaw) * hd * gFree
            c.ey = max(groundHeight(c.ex, c.ez) + 0.6, min(ty + vDist * sin(vPitch), gy + 4.5))
        } else {
            val low = galleryFloor(c.ex, c.ez, fx, fz) + .45; gFloor = if (gFloor.isNaN()) low else gFloor + (low - gFloor) * min(1.0, raw * 12)
            c.ey = max(max(gFloor, low - .2), ty + vDist * sin(vPitch))
            if (!gLevel.isNaN()) c.ey = min(c.ey, gLevel - .5)   // (under water it stays under)
            // (where the ground or the water's face keeps the eye from its place, it looks on at the place, and yet ever farther up or down as the finger goes on: never the other way about)
            if (wide) { val at = atan2(c.ey - ty, hd); val d = at - vPitch; val on = abs(d); c.ty = c.ey - hd * tan((at - (if (d < 0) -1 else 1) * (.35 * on + .65 * on * on / (on + .6))).coerceIn(-1.5, 1.5)) }
        }
        c.fov = 60.0; c.upX = 0.0; c.upY = 1.0; c.upZ = 0.0
        c.rotX = 0.0; c.rotY = 0.0; c.rotZ = 0.0
        s.heading = atan2(-(c.tx - c.ex), -(c.tz - c.ez))
        // the lamp where a runner would stand looking at it (6 m from the element, towards the camera, at head height), not on the camera: as the
        // GameStudio game view lights it (a lamp on the camera washed the ground in front of it out to white)
        val lx = c.ex - gFx; val lz = c.ez - gFz; val ll = hypot(lx, lz).takeIf { it > 1e-6 } ?: 1.0
        lampX = gFx + lx / ll * 6.0; lampZ = gFz + lz / ll * 6.0; lampY = groundHeight(lampX, lampZ) + 1.7; lampIntensity = 65.0
        // (round a place: on the land a little before the eye, so what lies in the shade there is not black)
        if (wide) { val far = max(0.0, hd - 7.0); lampX = fx + sin(vYaw) * far; lampZ = fz + cos(vYaw) * far; val h = Footing.hill(lampX, lampZ); lampY = (if (h.isNaN()) groundHeight(lampX, lampZ) else h) + 2.4 }
        Gallery.fogPush = max(0.0, vDist - 8.0).toFloat()
        lean = 0.0; menuLook = 0.0; redMix = if (item.red) .8 + s.threat * .2 else 0.0; dieRef = if (item.red) 1.0 else 0.0
        audio.setMode(settings.sound, settings.music, true); hear(raw)
        // the Follow orb has its drone from the start (as in a run): by the distance and the side it is on, with the surge at a tap
        var lv = 0f; var pan = 0f
        if (gFollow) {
            val dx = s.fox - c.ex; val dz = s.foz - c.ez
            val g = hypot(dx, dz) * GALLERY_EAR   // the viewer's camera is farther than a runner is: the distance is scaled so the drone is clearly heard
            if (gBurstT >= 0) { gBurstT += raw; if (gBurstT > 0.4) gBurstT = -1.0 }
            val burst = if (gBurstT >= 0) OrbDrone.burst(gBurstT) else 0.0
            lv = OrbDrone.level(g, 0.0, burst)
            pan = OrbDrone.pan(dx * cos(s.heading) - dz * sin(s.heading), g)
        }
        audio.setOrb(lv, pan)
        publish(force = false)
    }

    /** The Racer's elements: orbs race through a piece of a course, and again; the camera is behind mine, a finger turns it round the orb (and it comes back). */
    private fun galleryRace(item: GalleryItem, raw: Double) {
        val s = sim; val r = s.race; gRide += raw
        if (gRide > item.secs || r.finished) lineUp(item)
        s.throttle = true; s.brake = false
        steeringNow = lineSteer(s, 0.0, 30.0, 1.9).coerceIn(-1.0, 1.0)
        stepRace(s, steeringNow, min(raw, .05)); s.impact = 0.0
        rebuildWorldIfNeeded(); raceCamera(raw)
        // round my orb, from where the race is seen: turned aside and up or down, nearer or farther, as far as nothing is in the way
        val c = camera; val o = r.orb; val px = s.x; val py = o.y + ORB_R; val pz = s.z; val near = vDist / item.dist
        val e = V3(c.ex - px, c.ey - py, c.ez - pz); val q = V3(c.tx - px, c.ty - py, c.tz - pz); val up = V3(c.upX, c.upY, c.upZ)
        if (vYaw != 0.0) { e.turn(up, vYaw); q.turn(up, vYaw) }
        val across = V3(-(e.y * up.z - e.z * up.y), -(e.z * up.x - e.x * up.z), -(e.x * up.y - e.y * up.x)).unit()
        if (vPitch != 0.0) { e.turn(across, -vPitch); q.turn(across, -vPitch); up.turn(across, -vPitch) }
        e.scale(near); if (vSide != 0.0 || vLift != 0.0) { val a = V3(-across.x, -across.y, -across.z); e.add(a, -vSide).add(up, vLift); q.add(a, -vSide).add(up, vLift) }
        if (vYaw != 0.0 || vPitch != 0.0 || near != 1.0 || vSide != 0.0 || vLift != 0.0) {
            val free = RaceTrack.world.collision.sweep(px, py, pz, px + e.x, py + e.y, pz + e.z, .4, gTouch, gWork); gFree = if (free < gFree) free else min(free, gFree + raw * 1.5); e.scale(max(gFree, .15))   // (what is in the way is gone round at once, and let go of softly)
           
            val low = groundHeight(px + e.x, pz + e.z) + .4; if (RaceTrack.line.way[o.spot.i] == Way.GROUND && py + e.y < low) e.y = low - py
            c.ex = px + e.x; c.ey = py + e.y; c.ez = pz + e.z; c.tx = px + q.x; c.ty = py + q.y; c.tz = pz + q.z; c.upX = up.x; c.upY = up.y; c.upZ = up.z
        }
        Gallery.fogPush = 0f; redMix = 0.0; dieRef = 0.0
        audio.setMode(settings.sound, settings.music, true); hear(raw); orbVoices(true)
        publish(force = false)
    }

    /** Through a cave from mouth to mouth, or along the way through a land ([gWalk]), and back, at a walk; a finger looks round, a tap stops. */
    private fun galleryRide(raw: Double) {
        val s = sim; val w = gWalk; val cv = gCave; if (w == null && cv == null) return; val l = cv?.built?.line; val c = camera
        val ls = w?.s ?: l!!.s; val lx = w?.x ?: l!!.x; val lz = w?.z ?: l!!.z; val n = if (w != null) w.x.size else l!!.n
        val from = if (w != null) 10.0 else ls[cv!!.built.first] - 16.0; val to = if (w != null) w.length - 10.0 else ls[cv!!.built.last] + 16.0; val len = to - from
        // at either end it turns round
        if (gTurn > 0) { gTurn = max(0.0, gTurn - raw / 2.6); if (gTurn == 0.0) gBack = !gBack }
        else if (!gStop) {
            val left = if (gBack) gRide else len - gRide; val v = 5.0 * min(1.0, .12 + min(left, len - left) / 5.0)
            gRide = (gRide + (if (gBack) -v else v) * raw).coerceIn(0.0, len); if (left < .1) { gRide = if (gBack) 0.0 else len; gTurn = 1.0 }
        }
        fun at(a: Double, out: DoubleArray) { val q = a.coerceIn(ls[0], ls[n - 1] - .01); var i = 0; var hi = n - 1; while (hi - i > 1) { val m = (i + hi) / 2; if (ls[m] <= q) i = m else hi = m }; val u = ((q - ls[i]) / max(1e-6, ls[hi] - ls[i])).coerceIn(0.0, 1.0); out[0] = lx[i] + (lx[hi] - lx[i]) * u; out[1] = lz[i] + (lz[hi] - lz[i]) * u }
        gRide = gRide.coerceIn(0.0, len); at(from + gRide, gTmp); val mx = gTmp[0]; val mz = gTmp[1]; at(from + gRide + 9.0, gTmp); val fx = gTmp[0]; val fz = gTmp[1]; at(from + gRide - 9.0, gTmp)
        val h = atan2(-(fx - gTmp[0]), -(fz - gTmp[1])) + (if (gBack) PI else 0.0) + PI * smootherstep(1 - gTurn, 0.0, 1.0) * (if (gTurn > 0) 1 else 0) + vYaw
        // (aside of the way's middle as far as the walls let it, and up under the vault)
        val wide = if (l == null) 2.0 else max(0.0, l.half[l.at(from + gRide)] - 2.6); val a = vSide.coerceIn(-wide, wide); val ex = mx + cos(h) * a; val ez = mz - sin(h) * a
        s.x = ex; s.z = ez; s.heading = h; rebuildWorldIfNeeded()
        val y = groundHeight(ex, ez) + (1.75 + vLift).coerceIn(.6, if (w != null) 6.0 else max(1.75, Footing.room(ex, ez) - .9)) + sin(s.elapsed * 1.6) * .03
        gFeet += (y - gFeet) * (if (abs(y - gFeet) > 3) 1.0 else min(1.0, raw * 5))
        c.ex = ex; c.ez = ez; c.ey = gFeet; c.tx = ex - sin(h) * 12; c.tz = ez - cos(h) * 12; c.ty = gFeet + 12 * tan(vPitch) + .3; c.rotX = 0.0; c.rotY = 0.0; c.rotZ = 0.0; c.upX = 0.0; c.upY = 1.0; c.upZ = 0.0
        lampX = ex; lampZ = ez; lampY = gFeet + .35; lampIntensity = LAMP_INTENSITY
        Gallery.fogPush = 0f; lean = 0.0; menuLook = 0.0; redMix = 0.0; dieRef = 0.0
        audio.setMode(settings.sound, settings.music, true); hear(raw)
        publish(force = false)
    }
    private var gFeet = -999.0

    // ---- camera and lamp -------------------------------------------------------------------

    private fun updateCamera(raw: Double) {
        val s = sim
        if (s.mode.pod) { raceCamera(raw); return }
        val t = s.elapsed
        val lying = s.phase == Phase.FALLING || s.phase == Phase.FALLEN
        val fall = if (lying) smoothstep(s.phaseTime, 0.0, 1.25) else 0.0
        val waking = if (s.phase == Phase.AWAKENING) 1 - smoothstep(s.phaseTime, 0.0, 1.15) else 0.0
        val bump = if (s.impact > 0) sin((1 - s.impact / IMPACT_DURATION) * PI) * s.impactSide else 0.0
        val leanAmount = lean
        val running = s.phase == Phase.RUNNING
        // (how much of his stride is in the view: he is on his way already while he comes round, 8.0.6)
        val go = if (running) 1.0 else if (s.phase == Phase.AWAKENING) 1 - waking else 0.0
        val steering = steeringNow
        val leanTarget = if (lying) sin(t * .13) * .035 else steering
        val bob = (sin(s.stride) * .5 + .5) * .03 * go + sin(t * .4) * .012 * (1 - go)
        val lateralStep = sin(s.stride * .5) * .09 * go
        val stepX = cos(s.heading) * lateralStep
        val stepZ = -sin(s.heading) * lateralStep
        lean += (leanTarget - lean) * min(1.0, raw * (if (running) 15.0 else 2.0))
        val c = camera
        // Lying: from where the eye was at the hit to the place he comes to lie at (placeToLie).
        if (!lying) lieSet = false
        else if (!lieSet) { hitX = c.ex; hitZ = c.ez; if (hypot(hitX - s.x, hitZ - s.z) > 1.5) { hitX = s.x; hitZ = s.z }; placeToLie(s, hitX, hitZ); lieSet = true }
        val aside = if (lying) smoothstep(s.phaseTime, 0.0, .95) else 0.0   // (clear of the trunk before he is down among its roots)
        c.ex = if (lying) hitX + (lieX - hitX) * aside + leanAmount * .3 * fall else s.x + leanAmount * .3 + stepX
        // The eye follows the ground step by step. Only where the ground is suddenly gone (over the edge of the hill above a cave's mouth) it falls after it.
        val feet = groundHeight(s.x, s.z)
        val cut = hypot(s.x - feetX, s.z - feetZ) > 12   // (somewhere else altogether: the view is simply there, nothing glides over)
        if (cut) { drop = 0.0; dropV = 0.0 } else {
            // (faster than one runs down a bank he falls, faster than one climbs he is lifted after it: the eye never jumps)
            val by = feetY - feet; val free = 12 * raw; if (by > free) { if (drop <= 0.0) dropV = 12.0; drop += by - free } else if (by < -free) drop += by + free
        }
        feetX = s.x; feetZ = s.z; feetY = feet
        if (drop > 0) { dropV += 16 * raw; drop = max(0.0, drop - dropV * raw) } else if (drop < 0) drop = min(0.0, drop + 14 * raw)
        c.ez = if (lying) hitZ + (lieZ - hitZ) * aside else s.z + stepZ
        c.ey = (if (lying) feet + (groundHeight(c.ex, c.ez) - feet) * fall else feet) + drop + 1.6 - fall * 1.28 + bob
        if (lying) keepLyingEyeFree(c, s, aside)
        // With the Ghost orb he goes through the trunks, and so does his eye (the push out of the bark threw the view aside: "it bounces me off"); the push
        // comes back as the effect fades (ghostK), so there is no jump when it runs out. The same in a black hole and its exit flash (holeK, 4.1.8:
        // the push threw his view aside at every trunk he went through there, so it looked as if the trees bounced him off).
        val inHole = s.warp >= 0 || s.warpOut >= 0
        if (!lying && s.phase != Phase.MENU) keepEyeOutOfTrunks(c, s, if (s.powerUp == PowerUpType.GHOST || inHole) 0.0 else (1.0 - ghostK) * (1.0 - holeK))
        val canLook = s.phase == Phase.MENU || s.phase == Phase.FALLEN || s.pause != PauseState.NONE
        val lookTarget = if (canLook) steering * .5 else 0.0
        menuLook += (lookTarget - menuLook) * min(1.0, raw * (if (canLook) 1.4 else 6.0))
        // Day gate: the runner falls face first into the hole, the world switches at the middle, and he comes up out of the ground and stands.
        // The camera only pitches (down into the hole, then up at the new sky, then level): it never rolls and never swings round.
        val dive = if (s.dive >= 0 && !s.diveBehind) min(1.0, s.dive / DAYGATE_TIME) else -1.0   // (from within; from behind the orb it is RunnerView.dive)
        val vh = s.heading + menuLook
        if (s.mode == GameMode.FOLLOW && running && !s.foIntro) {     // the glow only starts once the orb has rushed past
            var d = kotlin.math.atan2(-(s.fox - c.ex), -(s.foz - c.ez)) - vh
            while (d > PI) d -= 2 * PI
            while (d < -PI) d += 2 * PI
            orbBearing = d; orbGap = hypot(s.fox - s.x, s.foz - s.z); orbHintOn = true
        } else orbHintOn = false
        val tx = s.x - sin(vh) * 18 + stepX
        val tz = s.z - cos(vh) * 18 + stepZ
        c.tx = tx; c.tz = tz
        val ahead = groundHeight(s.x - sin(vh) * 18, s.z - cos(vh) * 18)
        // on the wood's own small bumps he looks as he always did; up and down a real hillside he looks further along it, so the way ahead stays in the picture
        // Up and down a real slope he looks along it, the way he runs (5.9.0): by what the ground does over the next metres, the near ones most. (Not up a wall before him.)
        var lookUp = 0.0; var weight = 0.0; var before = feet; var far = 0.0
        for (k in LOOK_AT.indices) { val q = LOOK_AT[k]; val y = groundHeight(s.x - sin(vh) * q, s.z - cos(vh) * q); if ((y - before) / (q - far) > 1.45) break; lookUp += atan2(y - feet, q) * LOOK_W[k]; weight += LOOK_W[k]; before = y; far = q }
        if (weight > 0) lookUp /= weight
        val plain = atan2((ahead - feet) * .4, 18.0); val want = if (canLook) plain else (plain + (lookUp * .92 - plain) * smoothstep(abs(lookUp), .10, .32)).coerceIn(-.95, .95)
        slopeV += ((want - slopeLook) * 30.0 - slopeV * 10.5) * min(raw, .04); slopeLook += slopeV * min(raw, .04); if (cut) { slopeLook = want; slopeV = 0.0 }   // (a soft spring: no jerk at an edge)
        val climb = ahead - feet; hillLook += (climb.coerceIn(-9.0, 9.0) * .34 * smoothstep(abs(climb), 1.1, 4.0) - hillLook) * (if (cut) 1.0 else min(1.0, raw * 3))
        c.ty = if (lying) feet * .6 + ahead * .4 + drop * .8 + hillLook + 1.62 + fall * 3 else feet + drop * .85 + 1.62 + 18 * tan(slopeLook)
        if (lying) { c.tx += (c.ex - s.x) * fall; c.tz += (c.ez - s.z) * fall; c.ty = max(c.ty, c.ty + (max(c.ey, ahead) + 4.2 - c.ty) * fall) }   // (up through the crowns, on a hillside too: never into the slope)
        val warpW = warpEnvelope(s)
        if (dive >= 0) {
            val pitch = if (dive < .5) -1.3 * sin(PI / 2 * dive / .5)             // looking down into the hole
                        else 1.3 * (1 - smoothstep(dive, .5, 1.0))                   // the same view from the new world's side (pitch mirrored), then level
            c.ey -= 1.05 * sin(PI * dive)
            c.ty = c.ey + 18 * tan(pitch)
        }
        c.rotX = warpW * sin(t * 1.7) * .035 + bump * .085 + waking * sin(t * 5) * .045 + fall * .065 * sin(t * .32) +
            sin(s.stride) * .006 * go
        c.rotY = -leanAmount * .06
        c.rotZ = warpW * (sin(t * 1.1) * .12 + sin(t * 2.7) * .04) - leanAmount * .065 + bump * .12 + fall * .72 +
            waking * sin(t * 4) * .03 + sin(s.stride * .5) * .007 * go + sin(t * .4) * .008 * (1 - go)

        val swayTarget = if (running) -steering * LAMP_SWAY else 0.0
        lampSway += (swayTarget - lampSway) * min(1.0, raw * 4)
        val stepSway = sin(s.stride) * LAMP_STEP_SWAY * go
        val rx = cos(vh); val rz = -sin(vh)
        lampX = c.ex + rx * (lampSway + stepSway)
        lampY = c.ey + .35 + (sin(s.stride) * .5 + .5) * .05 * go
        lampZ = c.ez + rz * (lampSway + stepSway)
        // Lying after a fall the lamp used to blink between 14 % and 3.5 % with no way between (two fast waves, a hard threshold). Now: the same range, slower waves
        // (3.4 and 7.1 rad/s instead of 5.7 and 13.2) through a smoothstep, then the factor itself is followed softly (~0.1 s), so waking up and the first light are soft too.
        val wave = .5 * (sin(t * 3.4) + sin(t * 7.1))
        val flicker = if (lying) (.035 + .105 * smoothstep(wave, -.4, .7)) * (1 + 1.6 * runner.out) else 1 - waking * .8
        lampK += (flicker - lampK) * min(1.0, raw * 10)
        lampIntensity = LAMP_INTENSITY * lampK
        runnerRush += ((if (s.powerUp == PowerUpType.BOOST && running) 1.0 else 0.0) - runnerRush) * min(1.0, raw * 4)
        // Seen from outside (6.1.0, sim/RunnerView): his own orb in the picture, the eye behind it on the way he came. Everything above stays as it was: it is what he sees from within.
        val inside = if (dive >= 0) (1 - abs(dive - .5) * 2.0).coerceIn(0.0, .5) * 2 else 0.0   // (from behind the orb: RunnerView.dive, .hole, .lie)
        val w = runner; val hole = s.holeIn >= 0 || s.warpBehind && s.warp in 0.0..HOLE_SINK; w.solid = if (s.powerUp == PowerUpType.GHOST || inHole) 0.0 else (1.0 - ghostK) * (1.0 - holeK)
        w.place(s, if (Gallery.active) CameraView.WOODLAND else settings.runView, raw, c.ex, c.ey, c.ez, c.tx, c.ty, c.tz, feet + drop, s.heading, menuLook, if (canLook) 0.0 else slopeLook, inside, s.trees,
            w.solid < .99 || hole, ::groundHeight, Footing::room, Footing::rock)
        val behind = s.dive >= 0 && s.diveBehind; val gateY = if (behind) groundHeight(s.diveGX, s.diveGZ) else 0.0; if (behind) w.dive(s, gateY, feet + drop)
        if (hole) w.hole(s, groundHeight(s.holeX, s.holeZ), feet + drop)
        if (lying && w.out > 0) w.lie(s, s.phaseTime, lieX, lieZ, settings.runView, s.trees, ::groundHeight, max(0.0, drop))
        if (w.out > 0) {
            c.ex = w.eye[0]; c.ey = w.eye[1]; c.ez = w.eye[2]; c.tx = w.target[0]; c.ty = w.target[1]; c.tz = w.target[2]
            // (an orb has no steps: the sway of his stride goes, the lean of a turn and the blow of a hit stay)
            val still = 1 - w.out; c.rotX -= sin(s.stride) * .006 * w.out * go; c.rotZ -= sin(s.stride * .5) * .007 * w.out * go
            c.rotX -= bump * .085 * .5 * w.out; c.rotZ -= bump * .12 * .5 * w.out
            c.rotZ -= fall * .60 * w.out   // (outside he does not lie on his side: the picture only tilts a little)
            // the light is his own: it stays in the orb, wherever the eye is
            lampX = w.orb[0] + (lampX - w.orb[0]) * still; lampZ = w.orb[2] + (lampZ - w.orb[2]) * still
            if (hole || lying) lampY += (w.orb[1] + (if (hole) .8 else .5) - lampY) * w.out
            if (behind) lampY = gateY + abs(w.orb[1] - gateY) + .8   // (in the other world too, over its ground)
        }
    }

    /** How far his orb is in the Boost's rush (0..1): its tail grows with it. */
    var runnerRush = 0.0; private set
    /** The running modes' eye behind his own orb. */
    val runner = RunnerView()
    /** How plain his own orb is to be seen (0..1): not from within it, and it fades as the eye comes close. */
    val runnerShown: Double get() = if (sim.mode.pod || Gallery.active || replay != null || look != null) 0.0 else runner.out.let { if (it <= 0) 0.0 else smoothstep(runner.gap, RUNNER_ORB_R + .25, RUNNER_ORB_R + 1.1) * smoothstep(it, .02, .3) }

    /** How bright it burns: fallen, it glows as weakly as the lamp does. */
    val runnerGlow: Double get() = if (sim.phase == Phase.FALLING || sim.phase == Phase.FALLEN) .30 + .70 * min(1.0, lampK * 1.0) else 1.0

    private var feetX = 0.0; private var feetZ = 0.0; private var feetY = 0.0; private var drop = 0.0; private var dropV = 0.0; private var hillLook = 0.0; private var slopeLook = 0.0; private var slopeV = 0.0
    private var hitX = 0.0; private var hitZ = 0.0; private var lieX = 0.0; private var lieZ = 0.0; private var lieSet = false
    /** The eye is in the orb (the Woodland view): my own orb and its halo are not drawn then. */
    val tailRoom: Double get() = if (replay != null) 60.0 else rig.boom * .42
    val ownOrbHidden: Boolean get() = flying || replay == null && sim.mode.pod && rig.boom < 1.3 && !(tour != null && sim.race.countdown > .45) && Gallery.item?.view != GalleryView.GRID
    private val camTrees = ArrayList<Tree>(16)

    /** The race's eye: the rig's (sim/CameraRig), and on it the kick of a crash and the menu's look round. The lamp stays with the orb. */
    private fun raceCamera(raw: Double) {
        val s = sim; val r = s.race; val t = s.elapsed; val c = camera
        val running = s.phase == Phase.RUNNING
        lean += ((if (running) steeringNow else 0.0) - lean) * min(1.0, raw * (if (running) 15.0 else 2.0))
        val canLook = s.phase == Phase.MENU || s.phase == Phase.FALLEN || s.pause != PauseState.NONE
        menuLook += ((if (canLook) steeringNow * .5 else 0.0) - menuLook) * min(1.0, raw * (if (canLook) 1.4 else 6.0))
        camTrees.clear(); for (tree in s.trees) if (abs(tree.x - s.x) < 14 && abs(tree.z - s.z) < 14) camTrees += tree
        // (the game's clock stands still in a pause: so does the rig, only the look goes on)
        rig.update(s, RaceTrack.world, if (Gallery.active) CameraView.entries.maxBy { it.back } else settings.cameraView, if (s.pause == PauseState.PAUSED) 0.0 else raw, lean, if (abs(menuLook) < 1e-3) 0.0 else menuLook, raceTop(s.difficulty), t, camTrees, s.throttle && running)
        rig.scene(scene, s, RaceTrack.world, camTrees, raw)
        c.ex = rig.eye.x; c.ey = rig.eye.y; c.ez = rig.eye.z; c.tx = rig.target.x; c.ty = rig.target.y; c.tz = rig.target.z
        c.upX = rig.up.x; c.upY = rig.up.y; c.upZ = rig.up.z; c.fov = rig.fov
        val bump = if (s.impact > 0) sin((1 - s.impact / IMPACT_DURATION) * PI) * s.impactSide else 0.0
        tour?.let { q ->   // before the start: over the course; then round to the player's place on the grid, while it is counted down
            if (s.race.countdown <= 0 || !inTour) return@let
            if (!flying) q.settle(if (s.phase == Phase.AWAKENING) 0.0 else ((if (skipped > 0) skipped else RACE_COUNTDOWN) - s.race.countdown) / (RACE_COUNTDOWN - .3), s, rig.eye, rig.target, rig.up, rig.fov)
            c.ex = q.eye.x; c.ey = q.eye.y; c.ez = q.eye.z; c.tx = q.target.x; c.ty = q.target.y; c.tz = q.target.z; c.upX = q.up.x; c.upY = q.up.y; c.upZ = q.up.z; c.fov = q.fov
        }
        c.rotX = abs(bump) * .035 + rig.shakeY; c.rotY = rig.shakeX; c.rotZ = rig.roll + bump * .05
        val o = r.orb
        lampX = s.x + o.nose.x * .8 + o.up.x * 1.4; lampY = r.y + ORB_R + o.nose.y * .8 + o.up.y * 1.4; lampZ = s.z + o.nose.z * .8 + o.up.z * 1.4
        lampK += (1.0 - lampK) * min(1.0, raw * 10)
        lampIntensity = LAMP_INTENSITY * lampK
    }

    /** What is heard of the orbs: my own hum, and every rival's from where he is ([OrbEar]). */
    private var went = 0.0; private val pulls = Array(OrbVoices.VOICES) { Pull() }
    /** Is it at the lip, or down again, by the time a sound that is made now is heard? */
    private fun leaves(b: PodBody) = Leaps.off(b, LIP_AHEAD * scene.pace) < Leaps.NEVER
    private fun lands(b: PodBody) = Leaps.down(b, LAND_AHEAD * scene.pace) < Leaps.NEVER
    private fun orbVoices(on: Boolean) {
        val s = sim; val cues = arrayOfNulls<VoiceCue>(OrbVoices.VOICES); if (!on) for (p in pulls) p.reset()
        if (on) {
            val top = raceTop(s.difficulty); val me = s.race; val o = me.orb
            pulls[0].step(me.speed, top, went, o.v.x, o.v.y, o.v.z, o.air, leaves(s), lands(s)); cues[0] = OrbEar.own(myOrbColour, me.speed / top, me.turbo > 0, pulls[0])
            // the listener's own axes: the nose, up, and to the right of both
            val rx = o.nose.y * o.up.z - o.nose.z * o.up.y; val ry = o.nose.z * o.up.x - o.nose.x * o.up.z; val rz = o.nose.x * o.up.y - o.nose.y * o.up.x
            for ((i, rv) in s.rivals.withIndex()) {
                if (i + 1 >= cues.size || rv.out) continue
                val q = rv.race; val dx = rv.x - s.x; val dy = q.y - me.y; val dz = rv.z - s.z; pulls[i + 1].step(q.speed, top, went, q.orb.v.x, q.orb.v.y, q.orb.v.z, q.orb.air, leaves(rv), lands(rv))
                cues[i + 1] = OrbEar.other(rv.spec.colour, dx * rx + dy * ry + dz * rz, dx * o.nose.x + dy * o.nose.y + dz * o.nose.z, dx * o.up.x + dy * o.up.y + dz * o.up.z, q.speed / top, q.turbo > 0, pulls[i + 1])
            }
        }
        audio.setVoices(cues)
    }

    private val surroundings = Surroundings(); private var heardAt = 0; private var wasUnder = false; private var underFor = 0.0
    /** What the place itself sounds like (audio/Surround.kt): the falls and the lava from where they are, the ring of the pipe, the water over the ear. The ear is in the orb; round the element viewer's elements it is the camera's. */
    private fun hear(raw: Double) {
        // Each land has its own choir: on foot by where he is, on a track by the look that is on the screen there.
        audio.setLand(if (sim.mode.pod) com.woodlandweave.run.world.Waymarks.land(RaceTrack.world.look(lookArc)) else com.woodlandweave.run.world.Wilds.kind(sim.x, sim.z))
        val s = sim; val gallery = Gallery.active; val race = s.mode.pod && Footing.patch == null
        val on = gallery || replay == null && look == null && !flying && (s.phase == Phase.RUNNING || s.phase == Phase.AWAKENING || s.phase == Phase.FALLING) && s.pause != PauseState.PAUSED
        if (!on) { audio.setAround(Around.NONE); if (s.pause != PauseState.PAUSED) wasUnder = false; underFor = 0.0; return }
        val c = camera; val own = race && !(gallery && Gallery.item?.view != GalleryView.RACE); val out = !gallery && !race && runner.out > .5
        // (where it will be in a moment: the sound is on its way through the mixer for a sixth of a second)
        val ahead = if (own) EAR_AHEAD * scene.pace else 0.0; val o = s.race.orb
        val x = if (own) s.x + o.v.x * ahead else c.ex; val y = if (own) s.race.y + ORB_R + o.v.y * ahead else if (out) runner.orb[1] else c.ey; val z = if (own) s.z + o.v.z * ahead else c.ez
        if (heardAt++ % 2 == 0) {
            val fx = c.tx - c.ex; val fz = c.tz - c.ez; val l = hypot(fx, fz).coerceAtLeast(1e-6)
            if (race) surroundings.course(RaceTrack.world, x, y, z, -fz / l, fx / l) else surroundings.wilds(x, y, z, -fz / l, fx / l)
        }
        val pipe = race && own && (o.on == Stuff.GLASS || o.spot.let { val w = RaceTrack.world.route.lines[it.line]; w.way[it.i] == Way.PIPE && abs(it.over) < 9 })
        val wet = !pipe && (surroundings.under || !gallery && !race && s.harm.peril == Peril.WATER)
        // (a wave over the eye for a frame or two is no dive)
        underFor = if (wet != wasUnder) underFor + raw else 0.0
        if (underFor > .06) { wasUnder = wet; underFor = 0.0; audio.cue(if (wet) Cue.DIVE else Cue.RISE) }
        audio.setAround(Around(surroundings.fall.toFloat(), surroundings.fallSide.toFloat(), surroundings.lava.toFloat(), surroundings.lavaSide.toFloat(), if (pipe) 1f else 0f, if (wasUnder) 1f else 0f, if (scene.on) scene.slowness.toFloat() else 0f,
            if (own) RaceTrack.world.darkAt(o.spot).toFloat() else surroundings.cave.toFloat()))
    }

    /** The Race mode's moments: the countdown's beeps, the go, a lap, a boost, the finish (and its record), the pod's sound. */
    private fun raceEvents() {
        val s = sim; val r = s.race
        if (!s.mode.pod) { orbVoices(false); return }
        if (s.phase == Phase.AWAKENING || s.phase == Phase.MENU) { lastCount = -1; lastLapN = 0; lastTurbo = 0.0; wasFull = false; raceDone = false }
        if (s.phase == Phase.RUNNING) {
            val count = if (r.countdown > RACE_COUNTDOWN) -1 else if (r.countdown > 0) ceil(r.countdown).toInt() else 0
            if (count != lastCount) {
                if (count > 0) { audio.cue(Cue.RING); buzz(20) } else if (lastCount > 0) { audio.cue(Cue.GHOST); buzz(60) }
                lastCount = count
            }
            if (r.lap > lastLapN && !r.finished) { audio.cue(Cue.SECRET); buzz(30, 40, 30) }
            lastLapN = r.lap
            if (r.ignite > 0 && !lit) buzz(12, 30, 18, 24, 26)                            // the boost is fired: it gathers...
            lit = r.ignite > 0
            if (r.turbo > lastTurbo + .5) { audio.cue(Cue.GHOST); buzz(90) }              // ...and goes off
            lastTurbo = r.turbo
            val full = r.energy >= 1.0 && r.turbo <= 0 && r.ignite <= 0 && !r.finished
            if (full && !wasFull) { audio.cue(Cue.ORB); buzz(18) }                      // ...and can be again
            wasFull = full
            if (r.wrongWay && s.elapsed > wrongNext) { audio.cue(Cue.RING); buzz(60, 60, 60); wrongNext = s.elapsed + 3.0 } else if (!r.wrongWay) wrongNext = 0.0   // ...the wrong way: told again every 3 s
            // the open world: through a waterfall (a splash), and a landing (the harder, the longer the buzz)
            // (its sound is its own, from where it stands, and louder as it comes: [hear]; 7.0.0)
            if (r.splash > .85 && lastSplash <= 0.0) buzz(25, 20, 25)
            lastSplash = r.splash
            if (r.landAt != lastLand) { lastLand = r.landAt; if (r.landV > 6) buzz((15 + r.landV * 3).toLong().coerceAtMost(90)) }
            if (r.finished && !raceDone) {
                raceDone = true
                audio.play(Sting.END); buzz(50, 40, 80, 40, 120)
                val total = r.finishTime; val lap = r.bestLap
                val id = RaceTrack.spec.book
                recordTime[id] = minOf(recordTime[id] ?: 1e9, total)
                if (lap > 0) recordLap[id] = minOf(recordLap[id] ?: 1e9, lap)
                scope.launch { repo.recordRace(id, (total * 1000).toInt(), (lap * 1000).toInt()) }
            }
        }
        val on = settings.sound && (s.phase == Phase.AWAKENING || s.phase == Phase.RUNNING) && s.pause == PauseState.NONE
        orbVoices(on)
    }

    /**
     * The runner may touch a trunk (his body is 0.16 m wide), but his eye sways 0.09 m with the stride and leans up to 0.3 m with the steering: beside
     * a trunk it ended up inside it, the near plane (0.1 m) cut it open and the view flickered. The eye is pushed out of the trunk's ellipse to
     * [EYE_TRUNK_CLEAR] from the bark, on the same ellipse the body uses (so it is a few centimetres at most and moves as smoothly as he does).
     */
    private fun keepEyeOutOfTrunks(c: CameraPose, s: Simulation, weight: Double = 1.0) {
        if (weight <= 0.0) return
        for (tree in s.trees) {
            val dx = c.ex - tree.x; val dz = c.ez - tree.z
            if (dx * dx + dz * dz > 16.0) continue
            if (s.cleared.contains(tree.id)) continue
            val (cx, cz) = tree.collisionRadii
            val rx = cx - BODY_RADIUS + EYE_TRUNK_CLEAR; val rz = cz - BODY_RADIUS + EYE_TRUNK_CLEAR
            val nx = dx / rx; val nz = dz / rz
            val len = hypot(nx, nz)
            if (len < 1.0 && len > 1e-6) { c.ex += (tree.x + dx / len - c.ex) * weight; c.ez += (tree.z + dz / len - c.ez) * weight }
        }
    }

    /**
     * The final hit (5.1.0): where he comes to lie. The fall itself is the original one, but its end is looked for: the spot nearest to where it always ended that has
     * [LIE_CLEAR] m of air round the eye to every trunk, stone and pillar (their roots reach out at the height of a lying man's eyes), to a cave's wall, and no bank rising
     * into the view; and from which he can be reached from where he stands without passing through a trunk. Worked out once, as the fall starts.
     * (Before, the check began at the trunk he had just hit, so it never found a clear way, and he always slid the full 2.5 m back: into whatever stood behind him.)
     */
    private fun placeToLie(s: Simulation, ex: Double, ez: Double) {
        val near = s.trees.filter { hypot(it.x - s.x, it.z - s.z) < 11.0 && !s.cleared.contains(it.id) }
        val wantX = s.x + .45; val wantZ = s.z + .65; val g0 = groundHeight(s.x, s.z)
        /** The air (m) between (x, z) and the nearest bark, at most [LIE_CLEAR]. */
        fun air(x: Double, z: Double, roots: Double = 0.0): Double { var a = LIE_CLEAR; for (t in near) a = min(a, barkGap(t, x, z) - roots * t.scale); return a }
        var bestX = wantX; var bestZ = wantZ; var best = -1e18
        var r = 0.0
        while (r <= 6.0) {
            val n = if (r == 0.0) 1 else 24
            for (k in 0 until n) {
                val a = s.heading + k * 2 * PI / n; val x = wantX + sin(a) * r; val z = wantZ + cos(a) * r   // (straight back first)
                val room = min(air(x, z, ROOTS), Footing.wallGap(x, z)); val y = groundHeight(x, z)
                var rise = 0.0; for (q in 0 until 8) { val b = q * PI / 4; rise = max(rise, groundHeight(x + sin(b) * .9, z + cos(b) * .9) - y) }
                // the way there: never nearer to a bark than the start of it was (he goes away from the trunk he hit)
                var way = 0.0; for (q in 1..12) { val f = q / 12.0; way = max(way, min(EYE_TRUNK_CLEAR, air(ex, ez)) - air(ex + (x - ex) * f, ez + (z - ez) * f)) }
                val worth = -r - 40 * max(0.0, LIE_CLEAR - room) - 60 * max(0.0, way) - 3 * max(0.0, rise - .5) - 2 * max(0.0, abs(y - g0) - 1.0)
                if (worth > best) { best = worth; bestX = x; bestZ = z }
            }
            r += .25
        }
        lieX = bestX; lieZ = bestZ
    }

    /** How far (m) (x, z) is from the bark of [t] (below 0: in it), along the line from its middle. */
    private fun barkGap(t: Tree, x: Double, z: Double): Double {
        val (cx, cz) = t.collisionRadii; val dx = x - t.x; val dz = z - t.z; val d = hypot(dx, dz); if (d < 1e-6) return -min(cx, cz)
        return d - d / hypot(dx / (cx - BODY_RADIUS), dz / (cz - BODY_RADIUS))
    }

    /** Lying, the eye keeps off the bark in every frame, by as much as it can on its way out ([k] 0..1 of the fall), and over the ground all round it, not only under it. */
    private fun keepLyingEyeFree(c: CameraPose, s: Simulation, k: Double) {
        for (pass in 0..1) for (t in s.trees) {
            if (abs(t.x - c.ex) > 5 || abs(t.z - c.ez) > 5 || s.cleared.contains(t.id)) continue
            val clear = EYE_TRUNK_CLEAR + (ROOTS * t.scale + .5 - EYE_TRUNK_CLEAR) * k; val g = barkGap(t, c.ex, c.ez); if (g >= clear - .02) continue
            val dx = c.ex - t.x; val dz = c.ez - t.z; val d = hypot(dx, dz)
            if (d > 1e-6) { c.ex += dx / d * (clear - g); c.ez += dz / d * (clear - g) }
        }
        var high = groundHeight(c.ex, c.ez)
        for (q in 0 until 8) { val b = q * PI / 4; high = max(high, max(groundHeight(c.ex + sin(b) * .35, c.ez + cos(b) * .35), groundHeight(c.ex + sin(b) * .8, c.ez + cos(b) * .8) - .12)) }
        c.ey = max(c.ey, high + LIE_HIGH)
    }

    // ---- publishing to Compose --------------------------------------------------------------

    private fun publish(force: Boolean) {
        val now = System.nanoTime()
        if (!force && now - lastPublishNs < 90_000_000L) return
        lastPublishNs = now
        val s = sim
        if (leavingPower != null && now > leavingUntilNs) leavingPower = null
        val menuPhase = s.phase == Phase.MENU || s.phase == Phase.FALLEN
        val pauseUi = when (s.pause) {
            PauseState.NONE, PauseState.RESUMING -> PauseState.NONE
            PauseState.EXITING -> PauseState.EXITING
            else -> PauseState.PAUSED
        }
        val next = UiState(
            phase = s.phase,
            pause = pauseUi,
            hits = if (s.mode.pod) 0 else s.hits,   // (Race: a crash only costs speed, the pause button's outline stays clear)
            distance = floor(s.distance).toInt(),
            power = activePower,
            leavingPower = leavingPower,
            secretCount = if (s.mode == GameMode.FREEROAM) secretCount else null,
            catchCount = if (s.mode == GameMode.FOLLOW) s.catches else null,
            totalCatches = uiTotalCatches,
            bestSecrets = uiBestSecrets,
            settings = settings.copy(best = uiBest, last = uiLast),
            warp = warpEnvelope(s).toFloat(),
            warpFlash = if (s.warpOut >= 0) (1 - s.warpOut / WARP_EXIT_TIME).toFloat().coerceIn(0f, 1f) else 0f,
            ready = true,
            gallery = if (Gallery.active) gWanted ?: Gallery.item?.id else null,
            replay = replay?.let { q -> ReplayUi(watched, q.scene.label, q.k + 1, q.scenes.size, !q.slow, max(0.0, q.t), q.pace < .8, replayTitle) },
            lesson = lesson,
            loading = readying && !waking, waking = waking, map = map != null, mapAgain = sim.phase == Phase.FALLEN && mapLast != null && settings.startPlace == StartPlace.MAP, mapSays = mapSays, mapBusy = mapStart != null, mapReady = mapPaint != null,
            race = if (menuClip != null && !inTour) (if (settings.mode.pod) CourseCatalog.specs[cardCourse()].let { c -> RaceHud(laps = c.laps, stage = if (c.legs.isNotEmpty()) c.name else "", recordTime = recordTime[c.book] ?: -1.0, recordLap = recordLap[c.book] ?: -1.0) } else null) else if (!s.mode.pod) null else s.race.let { r ->
                RaceHud(
                    quiet = lesson?.let { it.held && (!it.start || shoot || r.countdown <= .05) } ?: false, tour = flying, sight = if (flying) tour?.now?.label ?: "" else "", go = inTour && !flying && r.countdown <= 0 && r.goT in 0.0..GO_SAID, countdown = if (r.countdown <= 0 || r.countdown > RACE_COUNTDOWN || flying || tour == null || !inTour) 0 else if (s.phase == Phase.AWAKENING) RACE_COUNTDOWN.toInt() else ceil(r.countdown).toInt(), grid = !flying && r.countdown > RACE_COUNTDOWN && s.phase == Phase.RUNNING,
                    time = if (r.finished) r.finishTime else r.time,
                    lap = min(RaceTrack.laps, r.lap + 1), laps = RaceTrack.laps, stage = if (RaceTrack.grand != null) RaceTrack.world.spec.name.uppercase() else "", done = (if (r.finished) 100.0 else 100 * r.progress() / RaceTrack.total).toInt().coerceIn(0, 100), lastLap = r.lastLap, bestLap = r.bestLap,
                    kmh = (r.speed * 3.6).roundToInt(), turbo = r.turbo > 0, energy = r.energy.toFloat(), ready = r.energy >= 1.0 && r.turbo <= 0 && r.ignite <= 0 && !r.finished, wrongWay = r.wrongWay,
                    finished = r.finished, finishTime = r.finishTime,
                    recordTime = recordTime[RaceTrack.spec.book] ?: -1.0, recordLap = recordLap[RaceTrack.spec.book] ?: -1.0, crashes = r.crashes,
                    board = standings(s, net?.me?.name?.let { "$it (you)" } ?: "You", myOrbColour).also { b -> myPlace = b.firstOrNull { it.me }?.place ?: 1 },
                    place = myPlace, net = netRace, ride = s.mode == GameMode.RIDE, trial = trialOn, result = trialResult.takeIf { trialOn && s.phase == Phase.FALLEN },
                    scenes = if (s.phase == Phase.FALLEN) shown.first else 0, tapeLaps = if (s.phase == Phase.FALLEN) shown.second else 0,
                )
            },
        )
        if (next != published || menuPhase) { published = next; _ui.value = next }
    }

    companion object {
        private const val COURSE_WAIT = 240
        /** How long (s) GO! stands there. */
        private const val GO_SAID = .8
        const val FOREST_POLLEN_COUNT = 24
        /** How far outside a trunk's collision footprint the eye stays during the fall after the final hit (m). */
        const val ROOTS = .75             // how far a trunk's roots reach out of its bark at the height of a lying man's eyes (m, for a tree of scale 1)
        const val LIE_CLEAR = .9          // lying after the last hit: the air (m) round the eye to every trunk's roots...
        const val LIE_HIGH = .30          // ...and over the highest ground right round it
        const val BODY_RADIUS = .16        // the runner's body radius used for trunk contact (see Simulation.kt)
        const val EYE_TRUNK_CLEAR = .22    // the least distance of the eye from the bark: more than the near plane (0.1 m) and the stride's sway
    }
}

private val LOOK_AT = doubleArrayOf(2.0, 4.5, 8.0, 13.0, 18.0); private val LOOK_W = doubleArrayOf(.18, .28, .26, .18, .10)   // where (m ahead) the ground is looked at for the view's slope, and how much each place counts
private const val GALLERY_FOLLOW_CLEAR = 6.5   // no trunk this near the hovering Follow orb (the camera turns round it at ~5 m)
private const val LIP_AHEAD = .14; private const val LAND_AHEAD = .18   // (s) so long before an orb leaves the ground and comes down its growl is begun
private const val EAR_AHEAD = .16      // (s) so far ahead of the orb the falls are heard: as long as a sound takes through the mixer
private const val SCENE_GRACE = 1.1   // (s) after a scene of the Action camera the accelerator stays down while the finger comes back to it
private const val GALLERY_LOWEST = -1.45; private const val GALLERY_HIGHEST = 1.48   // how far down and up (rad) the viewer's camera goes round an element
private const val GALLERY_EAR = 0.6         // the viewer's camera is farther from the orb than a runner is: the drone hears it this much nearer
private const val GALLERY_CLEAR = 18.0      // no trunk this near the element on show (m)

/** Single player: this many computer pods race against you. */
private const val AI_RIVALS = 3
private const val FILM_AWAKE = 150.0       // so long (s) after the last touch the menu's film runs at the full rate; then the screen is a still one again (30 pictures a second)
private val LANDS_FROM = StartPlace.CENTRE.ordinal   // (before it: the map)
private const val LAND_FILM = 5.6          // (s) so long the film of a land is (assets/film): then "Map" goes on to the next
private const val LAMP_INTENSITY = 53.0   // the headlamp (was 65: about a fifth dimmer)
private const val LAMP_SWAY = .40          // how far it swings sideways with the steering (m; was .55)
/** So long (s) before the eye is down from the map the picture begins to go into the haze. */
private const val HAZE_LANDING = .75
private const val LAMP_STEP_SWAY = .06     // and with each stride (m; was .09)
