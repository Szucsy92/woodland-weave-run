/*
 * Woodland Weave Run - MainActivity.kt
 * The single Activity: owns the engine, the GL surface, the sensors (tilt), the in-app updater checks, the run-log
 * save (Storage Access Framework), the Racer's multiplayer (RaceNet: on while the game is in front, rooms' links opened from outside) and
 * the system-level behaviour (immersive mode, rotation, foreground / background).
 */
package com.woodlandweave.run

import com.woodlandweave.run.diag.LoadLog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.woodlandweave.run.diag.RunLog
import java.io.File
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.woodlandweave.run.audio.ForestAudio
import com.woodlandweave.run.audio.Haptics
import com.woodlandweave.run.data.SettingsRepo
import com.woodlandweave.run.gl.GameView
import com.woodlandweave.run.input.TiltSensor
import com.woodlandweave.run.net.RaceNet
import com.woodlandweave.run.net.TurnConfig
import com.woodlandweave.run.sim.pod
import com.woodlandweave.run.ui.Actions
import com.woodlandweave.run.ui.ForestApp
import com.woodlandweave.run.ui.OrbChoice
import com.woodlandweave.run.update.UpdateController
import kotlinx.coroutines.launch

/** Single activity: owns the engine, the GL surface, the sensors and the system-level behaviour. */
class MainActivity : ComponentActivity() {
    private lateinit var repo: SettingsRepo
    private lateinit var audio: ForestAudio
    private lateinit var engine: GameEngine
    private lateinit var gameView: GameView
    private lateinit var tilt: TiltSensor
    private lateinit var updates: UpdateController
    private lateinit var net: RaceNet

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        volumeControlStream = AudioManager.STREAM_MUSIC

        repo = SettingsRepo(applicationContext)
        audio = ForestAudio(applicationContext).also { it.start() }
        val runLog = RunLog(File(filesDir, "run-log.txt"), if (LoadLog.ON) 1_200_000 else 400_000, aside = { LoadLog.later(it) }).also {
            it.appInfo = try {
                val info = packageManager.getPackageInfo(packageName, 0)
                "v${info.versionName}(${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)})"
            } catch (_: Exception) { "" }
        }
        watchPhone()
        LoadLog.later { com.woodlandweave.run.diag.RunTrace.warm() }
        engine = GameEngine(lifecycleScope, repo, audio, Haptics(applicationContext), runLog, com.woodlandweave.run.data.Trials(File(filesDir, "trials")))
        // the Racer's multiplayer: signalling on the Nostr relays of the build, a TURN server if the build has one (as in OurPlace)
        val turn = BuildConfig.TURN_URLS.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            .takeIf { it.isNotEmpty() }?.let { TurnConfig(it, BuildConfig.TURN_USERNAME, BuildConfig.TURN_CREDENTIAL) }
        net = RaceNet(applicationContext, BuildConfig.NOSTR_RELAYS.split(',').map { it.trim() }.filter { it.startsWith("wss://") }, turn)
        engine.net = net
        handleLink(intent)
        gameView = GameView(this, engine)
        updates = UpdateController(this, lifecycleScope)
        tilt = TiltSensor(this, rotation = {
            @Suppress("DEPRECATION") windowManager.defaultDisplay.rotation
        }, onSample = engine::onTiltSample)

        lifecycleScope.launch {
            repo.flow.collect { s ->
                engine.applySettings(s); settingsRead = true; syncNet()
                requestedOrientation = if (s.anyOrientation) ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }

        // Settings, Run log, Save: the system's "save as" asks where; the text of every run since the log was last cleared goes into the file.
        val saveLog = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                val ok = try {
                    contentResolver.openOutputStream(uri)?.use { it.write(runLog.exportText().toByteArray(Charsets.UTF_8)) } != null
                } catch (_: Exception) { false }
                Toast.makeText(this, if (ok) "Run log saved" else "Could not save the run log", Toast.LENGTH_SHORT).show()
            }
        }

        // Multiplayer, your picture: the system's photo picker (no permission needed)
        val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) net.setPicture(uri) }

        val actions = Actions(
            setSound = { v -> lifecycleScope.launch { repo.setSound(v) } },
            setMusic = { v -> lifecycleScope.launch { repo.setMusic(v) } },
            setHaptics = { v -> lifecycleScope.launch { repo.setHaptics(v) } },
            setTreeSway = { v -> lifecycleScope.launch { repo.setTreeSway(v) } },
            setScenes = { v -> lifecycleScope.launch { repo.setScenes(v) } },
            setFast = { v -> lifecycleScope.launch { repo.setFast(v) } },
            setRunLog = { v -> lifecycleScope.launch { repo.setRunLog(v) } },
            setTouch = { v -> lifecycleScope.launch { repo.setTouch(v) } },
            setAnyOrientation = { v -> lifecycleScope.launch { repo.setAnyOrientation(v) } },
            setDifficulty = { v -> lifecycleScope.launch { repo.setDifficulty(v) } },
            setMode = { v -> lifecycleScope.launch { repo.setMode(v) } },
            setMood = { v -> lifecycleScope.launch { repo.setMood(v) } },
            setChristmas = { v -> lifecycleScope.launch { repo.setChristmas(v) } },
            setTimeOfDay = { v -> lifecycleScope.launch { repo.setTimeOfDay(v) } },
            setRaceTimeOfDay = { v -> lifecycleScope.launch { repo.setRaceTimeOfDay(v) } },
            setOrbColour = { v -> lifecycleScope.launch { repo.setOrbColour(v) } },
            setStartPlace = { v -> lifecycleScope.launch { repo.setStartPlace(v) } },
            setCameraView = { v -> lifecycleScope.launch { repo.setCameraView(v) } },
            setRunView = { v -> lifecycleScope.launch { repo.setRunView(v) } },
            setFx = { k, v -> lifecycleScope.launch { repo.setFx(k, v) } },
            setDev = { k, v -> lifecycleScope.launch { repo.setDev(k, v) } },
            runLogInfo = { runLog.summary() },
            saveRunLog = { saveLog.launch(runLog.exportName()) },
            clearRunLog = { runLog.clear() },
            finish = { finish() },
            pickPicture = { runCatching { pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
            openGallery = { engine.galleryOpen("forest") },
        )
        setContent { ForestApp(engine, gameView, actions, updates) }
    }

    /** A room's link opened from outside (weaveracer://room#...): we are in it. */
    private fun handleLink(i: Intent?) {
        val link = i?.dataString ?: return
        if (link.startsWith("weaveracer://")) { if (net.joinRoom(link) == null) net.say("That link is from an older version: ask for a new one") }
    }

    private var inFront = false
    private var settingsRead = false
    /** The multiplayer is only reached for by who uses it: on the Racer's tab, or in a room already. */
    private fun syncNet() { if (inFront && (engine.settings.mode.pod || net.hasRooms)) net.start() }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    private fun hideSystemBars() {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        gameView.onResume()
        audio.onForeground()
        tilt.start()
        engine.recenterTilt()
        // Back from the "install unknown apps" screen, and a quiet look for a newer release.
        updates.resumePending()
        updates.lookQuietly()
        inFront = true; syncNet()
    }

    /** What the phone says of itself, for the loading log (diag/LoadLog.kt): the memory's clearing-up since the last time (how often, how long the game stood still for it) and how hot it is (0 cool .. 6). */
    private fun watchPhone() {
        val power = getSystemService(POWER_SERVICE) as? android.os.PowerManager; var n = 0L; var ms = 0L
        fun stat(k: String) = android.os.Debug.getRuntimeStat(k)?.toLongOrNull() ?: 0L
        LoadLog.phone = {
            val a = stat("art.gc.gc-count"); val b = stat("art.gc.blocking-gc-time"); val heat = if (Build.VERSION.SDK_INT >= 29) power?.currentThermalStatus ?: 0 else 0
            "gc=${a - n}/${b - ms}ms heat=$heat".also { n = a; ms = b }
        }
    }
    override fun onStop() { super.onStop(); syncLauncherIcon() }

    /**
     * The launcher icon follows the orb colour (as OurPlace's follows its colour theme): the manifest has one activity-alias per colour, exactly
     * one enabled. Switched only when the game goes to the background (the launcher refreshes then, and the system may restart the process);
     * the marker is written first, so even a restart cannot repeat it. The new alias is enabled before the old ones are disabled: never without an icon.
     */
    private fun syncLauncherIcon() {
        if (!settingsRead) return   // (closed before the choice was read: not known yet)
        val sp = getSharedPreferences("launcher", MODE_PRIVATE)
        val want = engine.settings.orbColour.coerceIn(0, OrbChoice.COUNT - 1)
        val have = sp.getInt("icon", 0)
        if (have == want) return
        sp.edit().putInt("icon", want).commit()
        runCatching {
            val pm = packageManager
            pm.setComponentEnabledSetting(ComponentName(packageName, "$packageName.${OrbChoice.ALIASES[want]}"),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            OrbChoice.ALIASES.forEachIndexed { i, alias ->
                if (i != want) pm.setComponentEnabledSetting(ComponentName(packageName, "$packageName.$alias"),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }.onFailure { sp.edit().putInt("icon", have).apply() }
    }

    override fun onPause() {
        // Backgrounding mid-run eases into the pause state rather than letting the forest run on.
        engine.pause()
        inFront = false; net.stop()   // (after a while: the room's code is just being sent; and not in a race with friends, the others are racing too)
        tilt.stop()
        audio.onBackground()
        gameView.onPause()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        // Always: a destroyed (even if not finishing) activity gets a new ForestAudio in onCreate, so this one must not outlive it.
        audio.release()
        net.shutdown()
        super.onDestroy()
    }
}
