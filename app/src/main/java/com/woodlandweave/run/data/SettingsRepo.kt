/*
 * Woodland Weave Run - data/SettingsRepo.kt
 * Settings and records kept in the DataStore: options, developer tuning sliders, best scores, the total of catches.
 */
package com.woodlandweave.run.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.woodlandweave.run.sim.CameraView
import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.sim.ChristmasMode
import com.woodlandweave.run.sim.Difficulty
import com.woodlandweave.run.gl.FX_MAX
import com.woodlandweave.run.gl.FX_NEUTRAL
import com.woodlandweave.run.gl.FxTuning
import com.woodlandweave.run.gl.Quality
import com.woodlandweave.run.sim.ForestMood
import com.woodlandweave.run.sim.GameMode
import com.woodlandweave.run.sim.StartPlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.max
import kotlin.math.min

/** A stored fine-tune value: unset means Medium, and nothing (also an older, higher saved value) goes above High (1.5x). */
private fun fxIn(v: Float?): Float = min(v ?: FX_NEUTRAL, FX_MAX)

/** The built-in occurrence of the day gates, in percent (like every other rate: 100 = as designed). */
const val DEFAULT_DAY_GATES = 100f
/** The Racer's fog (developer slider): 0 = the clear air of Weave Racer 3, 100 = as thick as the running modes' own. */
const val DEFAULT_RACE_FOG = 50f
/** The running modes' fog (developer slider): 100 = as designed (one sees about 40 m), 0 = the thinnest (about 75 m). */
const val DEFAULT_FOREST_FOG = 100f

/**
 * Developer tab: how often each thing occurs, in percent of the built-in rate (100 = as designed, 0 = never).
 */
data class DevTuning(
    val freezer: Float = 100f,
    val ghost: Float = 100f,
    val shockwave: Float = 100f,
    val boost: Float = 100f,
    val dayGates: Float = DEFAULT_DAY_GATES,
    val surviveGates: Float = 100f,
    val blackHoles: Float = 100f,
    val secrets: Float = 100f,
    /** The Racer: how thick its fog is (0..100, see [DEFAULT_RACE_FOG]), and how many of a course's trees stand (100 = all of them, 0 = none). */
    val raceFog: Float = DEFAULT_RACE_FOG,
    val raceTrees: Float = 100f,
    val forestFog: Float = DEFAULT_FOREST_FOG,
)

data class Settings(
    /** The game's sound effects (stings, cues, the orb's drone). The key stays "sound": the one switch of before 4.0.8. */
    val sound: Boolean = true,
    /** The forest music (the loops); off, the sound effects go on (4.0.8). */
    val music: Boolean = true,
    val haptics: Boolean = true,
    /** The wind in the treetops (a vertex-shader sway). Off saves a little GPU time; hardly seen while running. */
    val treeSway: Boolean = true,
    /** 120 pictures a second on a screen that can show them (else an even 60). */
    val fast: Boolean = false,
    /** A colour mood for each hour, and leaves that glow against the sun (8.4.0). Off: the picture as it was. */
    val richColours: Boolean = true,
    /** With the run log on: parts of the picture go off one at a time during a run, to measure what each costs (diag/CostSweep). */
    val costSweep: Boolean = false,
    /** The run log (a diary of every run, for tuning): off unless it is switched on in the developer settings. */
    val runLog: Boolean = false,
    val touch: Boolean = false,
    val anyOrientation: Boolean = false,
    val difficulty: Difficulty = Difficulty.EASY,
    val mode: GameMode = GameMode.CLASSIC,
    val mood: ForestMood = ForestMood.MANUAL,
    val christmas: ChristmasMode = ChristmasMode.AUTO,
    /** The time of day in the running modes and in the Racer: -1, every land and course has its own (LookSpec.hour). Not kept and not to be set in the app: only what makes pictures of the game (tests, films) puts an hour here. */
    val timeOfDay: Float = -1f, val raceTimeOfDay: Float = -1f,
    /** Always the full effect set; the renderer steps down by itself on a device that cannot run it. */
    val quality: Quality = Quality.HIGH,
    val fx: FxTuning = FxTuning(),
    val dev: DevTuning = DevTuning(),
    val best: Int = 0,
    val last: Int = 0,
    /** The most relics found in a single run (the found relics themselves reset every run). */
    val bestSecrets: Int = 0,
    /** Follow mode: every catch of the orb (with the Boost orb), over all runs. */
    val totalCatches: Int = 0,
    /** What the player has been shown of the controls (bits, sim/Lesson.kt): everything once. */
    val taught: Int = 0,
    /** Race: the fastest race and the fastest lap of every course (ms, by the course's id; none: not there), and the last race's time. */
    val raceBest: Map<String, Int> = emptyMap(),
    val raceBestLap: Map<String, Int> = emptyMap(),
    val raceLastMs: Int = 0,
    /** The colour of my orb: 0 until 6 (ui.OrbChoice; the runner's own pale white until he picks another, red before 8.0.2). Sent to the others in a race with friends. */
    val orbColour: Int = com.woodlandweave.run.ui.OrbChoice.DEFAULT,
    /** The race camera: the Action camera (the default since 7.0.0, sim/ActionScene.kt), behind the orb far or close, or Woodland's own eye in the orb. */
    val cameraView: CameraView = CameraView.ACTION,
    /** The Action camera's scenes (7.1.0): slow motion and once round at the big leaps, the look at a ram. Off: it only rides behind the orb. */
    val scenes: Boolean = true,
    /** The running modes' camera (6.1.0): behind his own orb, close or far, or his own eyes, as it always was. */
    val runView: CameraView = CameraView.NEAR,
    /** Where the running modes' runs begin (sim/Starts.kt). */
    val startPlace: StartPlace = StartPlace.MAP,
)

private val Context.store by preferencesDataStore("forest")

class SettingsRepo(private val context: Context) {
    private object K {
        val sound = booleanPreferencesKey("sound")
        val music = booleanPreferencesKey("music")
        val haptics = booleanPreferencesKey("haptics")
        val treeSway = booleanPreferencesKey("treeSway")
        val fast = booleanPreferencesKey("fast")
        val richColours = booleanPreferencesKey("rich_colours")
        val costSweep = booleanPreferencesKey("cost_sweep")
        val runLog = booleanPreferencesKey("run_log")
        val touch = booleanPreferencesKey("touch")
        val orient = booleanPreferencesKey("any_orientation")
        val difficulty = stringPreferencesKey("difficulty")
        val mode = stringPreferencesKey("mode")
        val mood = stringPreferencesKey("mood")
        val christmas = stringPreferencesKey("christmas")
        val best = intPreferencesKey("best")
        val last = intPreferencesKey("last")
        val bestSecrets = intPreferencesKey("best_secrets")
        val totalCatches = intPreferencesKey("total_catches")
        val taught = intPreferencesKey("taught")
        fun raceBest(course: String) = intPreferencesKey("race3_best_$course")   // (every course its own records; those from before 3.0 were of other courses)
        fun raceLap(course: String) = intPreferencesKey("race3_lap_$course")
        val raceLast = intPreferencesKey("race_last_ms")
        val orbColour = intPreferencesKey("orb_colour")
        val cameraView = stringPreferencesKey("race_camera")
        val scenes = booleanPreferencesKey("action_scenes")
        val cameraBefore = stringPreferencesKey("camera_view")   // (until 7.0.0: what was "Far" then stands where the Action camera does now)
        val runView = stringPreferencesKey("run_view")
        val startPlace = stringPreferencesKey("start_place")
    }

    private fun fxKey(name: String) = floatPreferencesKey("fx_$name")
    /** "dev2_": every rate stored before (under "dev_") is dropped, so each one starts again from its default (100 %). */
    private fun devKey(name: String) = floatPreferencesKey("dev2_$name")

    private inline fun <reified E : Enum<E>> Preferences.enumOf(
        key: Preferences.Key<String>, default: E,
    ): E = this[key]?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    val flow: Flow<Settings> = context.store.data.map { p ->
        Settings(
            sound = p[K.sound] ?: true,
            music = p[K.music] ?: true,
            haptics = p[K.haptics] ?: true,
            treeSway = p[K.treeSway] ?: true,
            fast = p[K.fast] ?: false,
            richColours = p[K.richColours] ?: true,
            costSweep = p[K.costSweep] ?: false,
            runLog = p[K.runLog] ?: false,
            touch = p[K.touch] ?: false,
            anyOrientation = p[K.orient] ?: false,
            difficulty = p.enumOf(K.difficulty, Difficulty.EASY),
            mode = p.enumOf(K.mode, GameMode.CLASSIC).let { if (it == GameMode.RIDE) GameMode.RACE else it },   // (the free ride is not offered)
            // Older installs stored NIGHT / DAY / AUTO: NIGHT and DAY become a fixed time of day.
            mood = if (p[K.mood] == "AUTO") ForestMood.AUTO else ForestMood.MANUAL,
            christmas = p.enumOf(K.christmas, ChristmasMode.AUTO),
            fx = FxTuning(
                bloom = fxIn(p[fxKey("bloom")]), tone = fxIn(p[fxKey("tone")]), shadows = fxIn(p[fxKey("shadows")]),
                ao = 0f, sharp = 0f, shafts = fxIn(p[fxKey("shafts")]), dof = fxIn(p[fxKey("dof")]), motion = fxIn(p[fxKey("motion")]),
            ),
            dev = DevTuning(
                freezer = p[devKey("freezer")] ?: 100f, ghost = p[devKey("ghost")] ?: 100f,
                shockwave = p[devKey("shockwave")] ?: 100f, boost = p[devKey("boost")] ?: 100f, dayGates = p[devKey("daygates")] ?: DEFAULT_DAY_GATES, surviveGates = p[devKey("survivegates")] ?: 100f,
                blackHoles = p[devKey("blackholes")] ?: 100f, secrets = p[devKey("secrets")] ?: 100f,
                raceFog = (p[devKey("racefog")] ?: DEFAULT_RACE_FOG).coerceIn(0f, 100f), forestFog = (p[devKey("forestfog")] ?: DEFAULT_FOREST_FOG).coerceIn(0f, 100f), raceTrees = (p[devKey("racetrees")] ?: 100f).coerceIn(0f, 100f),
            ),
            best = p[K.best] ?: 0,
            last = p[K.last] ?: 0,
            bestSecrets = p[K.bestSecrets] ?: 0,
            totalCatches = p[K.totalCatches] ?: 0,
            taught = p[K.taught] ?: 0,
            raceBest = CourseCatalog.specs.mapNotNull { c -> p[K.raceBest(c.book)]?.let { c.book to it } }.toMap(), raceBestLap = CourseCatalog.specs.mapNotNull { c -> p[K.raceLap(c.book)]?.let { c.book to it } }.toMap(), raceLastMs = p[K.raceLast] ?: 0,
            orbColour = (p[K.orbColour] ?: com.woodlandweave.run.ui.OrbChoice.DEFAULT).coerceIn(0, com.woodlandweave.run.ui.OrbChoice.COUNT - 1),
            scenes = p[K.scenes] ?: true,
            cameraView = p.enumOf(K.cameraView, p.enumOf(K.cameraBefore, CameraView.CHASE).let { if (it == CameraView.CHASE) CameraView.ACTION else it }),
            runView = p.enumOf(K.runView, CameraView.NEAR),
            startPlace = p.enumOf(K.startPlace, StartPlace.MAP),
        )
    }

    suspend fun setStartPlace(v: StartPlace) = context.store.edit { it[K.startPlace] = v.name }
    suspend fun setCameraView(v: CameraView) = context.store.edit { it[K.cameraView] = v.name }
    suspend fun setRunView(v: CameraView) = context.store.edit { it[K.runView] = v.name }
    suspend fun setOrbColour(v: Int) = context.store.edit { it[K.orbColour] = v.coerceIn(0, com.woodlandweave.run.ui.OrbChoice.COUNT - 1) }
    suspend fun setSound(v: Boolean) = context.store.edit { it[K.sound] = v }
    suspend fun setMusic(v: Boolean) = context.store.edit { it[K.music] = v }
    suspend fun setHaptics(v: Boolean) = context.store.edit { it[K.haptics] = v }
    suspend fun setTreeSway(v: Boolean) = context.store.edit { it[K.treeSway] = v }
    suspend fun setScenes(v: Boolean) = context.store.edit { it[K.scenes] = v }
    suspend fun setFast(v: Boolean) = context.store.edit { it[K.fast] = v }
    suspend fun setCostSweep(v: Boolean) = context.store.edit { it[K.costSweep] = v }
    suspend fun setRichColours(v: Boolean) = context.store.edit { it[K.richColours] = v }
    suspend fun setRunLog(v: Boolean) = context.store.edit { it[K.runLog] = v }
    suspend fun setTouch(v: Boolean) = context.store.edit { it[K.touch] = v }
    suspend fun setAnyOrientation(v: Boolean) = context.store.edit { it[K.orient] = v }
    suspend fun setDifficulty(v: Difficulty) = context.store.edit { it[K.difficulty] = v.name }
    suspend fun setMode(v: GameMode) = context.store.edit { it[K.mode] = v.name }
    suspend fun setMood(v: ForestMood) = context.store.edit { it[K.mood] = v.name }
    suspend fun setChristmas(v: ChristmasMode) = context.store.edit { it[K.christmas] = v.name }
    suspend fun setFx(name: String, v: Float) = context.store.edit { it[fxKey(name)] = min(v, FX_MAX) }   // no fine-tune goes above High (150%)
    suspend fun setDev(name: String, v: Float) = context.store.edit { it[devKey(name)] = v.coerceIn(0f, 2000f) }
    suspend fun setBestSecrets(v: Int) = context.store.edit { it[K.bestSecrets] = max(it[K.bestSecrets] ?: 0, v) }
    suspend fun addTaught(bits: Int) = context.store.edit { it[K.taught] = (it[K.taught] ?: 0) or bits }
    suspend fun addCatches(n: Int) = context.store.edit { it[K.totalCatches] = (it[K.totalCatches] ?: 0) + n }
    suspend fun recordScore(score: Int) = context.store.edit {
        it[K.last] = score
        it[K.best] = max(it[K.best] ?: 0, score)
    }
    /** Race: a finished race on [course] ([ms]) and its fastest lap ([lapMs]); the records keep the lower times. */
    suspend fun recordRace(course: String, ms: Int, lapMs: Int) = context.store.edit {
        it[K.raceLast] = ms
        val b = it[K.raceBest(course)] ?: 0; if (b == 0 || ms < b) it[K.raceBest(course)] = ms
        val l = it[K.raceLap(course)] ?: 0; if (lapMs > 0 && (l == 0 || lapMs < l)) it[K.raceLap(course)] = lapMs
    }
}
