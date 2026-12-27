/*
 * Woodland Weave Run - gl/Effects.kt
 * The uniform values of the full-screen effect pass (blur, glitch, frost, lens, shockwave, warp, flash, hue), eased
 * by the engine and read by PostFx each frame.
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.sim.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Uniform values of the full-screen effect pass. */
class EffectState {
    var blur = 0.0; var glitch = 0.0; var frost = 0.0; var lens = 0.0; var wave = 0.0; var waveT = -1.0
    var warp = 0.0; var flash = 0.0; var hue = 0.0; var time = 0.0
    /** 0..1: the Boost orb's screen effect (a sharp centre, a glitching edge), see [boostFxEnvelope]. */
    var boostFx = 0.0
    val reach = FloatArray(SHOCKWAVE_RINGS)
    /** Where the shockwave's rings leave from: his own orb on the screen (x, y from the middle, in screen heights) and how plainly it is seen (0: from within, no orb). */
    val waveAt = FloatArray(3)
    /** Before a black hole: his own orb on the screen (as [waveAt]), how far round it the hole's pull lets go, and how much (0: no orb there). */
    val holeOwn = FloatArray(4)
    val hole = floatArrayOf(.5f, .5f, .1f, 0f)
    /** The nearest gate on screen: x, y (0..1), radius (screen heights), strength; [gateSx] squashes the circle into the ellipse the upright ring makes. */
    val gate = floatArrayOf(.5f, .5f, .1f, 0f)
    var gateSx = 1f
    /** Screen aspect (width / height), so the gate-pass kick can match the gate lens's centre zoom. */
    var aspect = 16.0 / 9.0
}

/** Port of ForestEffects.tsx's per-frame logic: what drives blur, glitch, lens kicks, frost and the rest. */
class EffectsModel {
    private companion object {
        /** The tree-hit colour split: how strong it peaks, and how quickly (seconds) the other kicks die away. */
        const val GLITCH_PEAK = 1.8
        const val GLITCH_FALL = 2.2      // how sharply it dies away: higher = quicker
        const val GLITCH_KICK_TIME = .24   // 75% of the former .32 s: quicker
    }

    private var frost = 0.0; private var menuBefore = false
    private var clock = 0.0
    private var hueNow = 0.0
    private var hadPower = false
    private var powerEndedAt = -99.0
    private var lastImpact = 0.0
    private var hitAt = -99.0

    /**
     * The gate's lens kick, used for EVERY lens event (pickup, expiry, black hole in / out, gate pass): the zoom at the centre of the
     * ring (GateRing.LENS_MAGNIFY) as a springy damped oscillation, identical shape, size and timing everywhere, no 25% reduction.
     */
    private fun gateSpring(age: Double, aspect: Double): Double {
        val m = Visuals.GateRing.LENS_MAGNIFY
        val edge = (aspect * .5).pow(2.0) + .25
        return m / ((1 - m) * edge * 1.6) * exp(-age * 2.4) * cos(age * 11)
    }

    /** The one colour-split punch: k runs from 1 (the moment of the event) to 0. The tree hit and every other kick use it. */
    private fun punch(k: Double) = k.pow(GLITCH_FALL) * GLITCH_PEAK

    /** The same punch for every event, `age` seconds after it happened. */
    private fun kick(age: Double) = if (age >= 0 && age < GLITCH_KICK_TIME) punch(1 - age / GLITCH_KICK_TIME) else 0.0

    fun update(s: Simulation, delta: Double, out: EffectState, holeFor: (Simulation) -> FloatArray?, gateFor: (Simulation) -> FloatArray? = { null }, shown: Int = 0) {
        val lying = s.phase == Phase.FALLING || s.phase == Phase.FALLEN
        val awake = s.phase == Phase.AWAKENING
        val impact = if (s.impact > 0) sin((1 - s.impact / IMPACT_DURATION) * PI) else 0.0
        val occasional = if (lying && shown == 0) max(0.0, sin(s.elapsed * .89 + 2)).pow(50.0) * .38 else 0.0
        var blur = when {
            shown > 0 -> if (shown >= 2) 0.0 else .7   // (a race seen again and the menu's film: clear when it is watched, a little soft behind the result)
            s.phase == Phase.MENU -> 1.1
            lying -> (1.4 + .5 * sin(s.elapsed * .4)) * (if (s.behind) .22 else 1.0)   // (from outside his orb lies there in the picture: it is to be seen, not to swim before his eyes)
            awake -> 0.0   // (he comes round out of the haze that began in the menu: gl/Haze.kt)
            else -> impact * 1.7
        }
        // A tree hit: a sharp punch that decays (the old sine envelope started at 0 and was smeared away by the blur).
        val hitK = if (s.impact > 0) (s.impact / IMPACT_DURATION).coerceIn(0.0, 1.0) else 0.0
        // The tree hit runs through the first 75% of its time only (the same quicker punch as the other events).
        var glitch = punch(((hitK - .25) / .75).coerceIn(0.0, 1.0)) + occasional +
            (if (awake) sin(s.phaseTime * 8).pow(2.0) * (1 - s.phaseTime / 1.15) * .35 else 0.0)

        // Pause warp: blur and glitch swell while time slows, hold softly while frozen, drain as the run resumes.
        val p = s.pauseTime
        var pb = 0.0; var pg = 0.0
        when (s.pause) {
            PauseState.SLOWING -> { val k = min(1.0, p / PAUSE_SLOW); pb = k * 1.5; pg = sin(k * PI) * .9 + k * .08 }
            PauseState.PAUSED -> { pb = 1.5 + .2 * sin(p * .6); pg = .08 + max(0.0, sin(p * 1.3)).pow(40.0) * .3 }
            PauseState.RESUMING -> { val k = min(1.0, p / RESUME_TIME); pb = (1 - k) * 1.5; pg = sin(k * PI) * .8 + (1 - k) * .08 }
            PauseState.EXITING -> { val k = min(1.0, p / EXIT_TIME); pb = 1.5 + k * 2.5; pg = .3 + sin(k * PI) * .9 }
            PauseState.NONE -> {}
        }
        val arrive = if (s.phase == Phase.MENU && shown == 0 && !menuBefore) max(0.0, 1 - s.phaseTime / .9) * 2.9 else 0.0   // (not from one course's card to the next: the pictures go over into each other there)
        if (s.phase != Phase.MENU) menuBefore = false else if (s.phaseTime > .9) menuBefore = true
        blur = max(blur + arrive, pb)
        glitch += pg + arrive * .15

        // Power-ups: the common punch on pickup (and on expiry, below), plus a faint shimmer while active.
        if (s.powerUp != null) glitch += kick(s.powerUpTime) + .05

        // Elastic fisheye on pickup: a damped spring (bulge, overshoot, settle).
        var lens = 0.0
        if (s.powerUp != null) {
            val a = s.powerUpTime
            val ring = if (s.powerUp == PowerUpType.SHOCKWAVE) min(SHOCKWAVE_RINGS - 1, floor(a / SHOCKWAVE_GAP).toInt()) else 0
            val age = a - ring * SHOCKWAVE_GAP
            lens = gateSpring(age, out.aspect)
            hadPower = true
        } else {
            if (hadPower) { hadPower = false; powerEndedAt = clock }
            val age = clock - powerEndedAt
            if (age >= 0 && age < GATE_KICK_TIME) lens = gateSpring(age, out.aspect)
            glitch += kick(age)
        }
        // A tree hit: the very same elastic fisheye as a gate / power-up (gateSpring). It outlives the 0.5 s impact, so it is timed
        // from the moment the hit starts (impact jumps back up to IMPACT_DURATION) and runs for the full GATE_KICK_TIME.
        if (s.impact > lastImpact) hitAt = clock
        lastImpact = s.impact
        val hitAge = clock - hitAt
        if (hitAge >= 0 && hitAge < GATE_KICK_TIME) lens += gateSpring(hitAge, out.aspect) * (if (s.mode.pod) RACE_HIT_LENS else 1.0)   // (a race: the glitch stays, the picture hardly bends)
        var flash = 0.0
        if (s.warp >= 0 && s.warp < 1.6) {
            lens += gateSpring(s.warp, out.aspect)
            flash += max(0.0, 1 - s.warp / .3) * .6
        }
        // A portal's throw to another part of the world (5.1.0): the lens and the glitch swell up to it, are at their height at the cut, and spring back from there.
        val charge = portalCharge(s)
        if (charge > 0) lens += gateSpring(0.0, out.aspect) * PORTAL_FX * charge
        val thrown = s.warp >= 0 && s.portalAt >= 0
        if (thrown && s.portalAt < GATE_KICK_TIME) { lens += gateSpring(s.portalAt, out.aspect) * PORTAL_FX; flash += max(0.0, 1 - s.portalAt / .16) * .2 }
        // Passing a survive gate (in or out): the same elastic fisheye as the black hole / a pickup, a damped spring.
        // Its size is the one the gate's own lens defines (GateRing.LENS_MAGNIFY = the zoom at the centre of the ring), as a springy
        // damped oscillation, and it skips the 25% reduction of the other kicks.
        val aspect = out.aspect
        var gateLens = 0.0
        // A day gate: only this lens, at the moment of the cut (the world switches over): full zoom exactly then, and it springs back from there.
        if (s.diveKick >= 0 && s.diveKick < GATE_KICK_TIME) gateLens += gateSpring(s.diveKick, aspect) * Visuals.DayGate.LENS_GAIN
        // The Racer's boost (5.9.3): the picture draws in a little while the orb gathers its light, and springs as it shoots off.
        if (s.mode.pod) { val r = s.race; if (r.ignite > 0) lens -= gateSpring(0.0, aspect) * .22 * r.flare else if (r.shotT >= 0 && r.shotT < GATE_KICK_TIME) { gateLens += gateSpring(r.shotT, aspect) * RACE_SHOT_LENS }
            if (r.goT >= 0 && r.goT < GATE_KICK_TIME) gateLens += gateSpring(r.goT, aspect) * RACE_GO_LENS }   // (and it springs with the go, as everybody is shot off the grid)
        if (s.gateKick >= 0 && s.gateKick < GATE_KICK_TIME) {
            gateLens += gateSpring(s.gateKick, aspect)
            flash += max(0.0, 1 - s.gateKick / .25) * .25
        }
        // Follow mode: the orb was nearly caught: the same elastic fisheye as a pickup.
        if (s.foKick >= 0 && s.foKick < GATE_KICK_TIME) lens += gateSpring(s.foKick, out.aspect) * (if (s.mode.pod) RACE_HIT_LENS else 1.0)
        if (s.warpOut >= 0) {
            lens += if (s.warpOut < GATE_KICK_TIME) gateSpring(s.warpOut, out.aspect) else 0.0
            flash += exp(-s.warpOut * 3.4) * min(1.0, max(0.0, WARP_EXIT_TIME - s.warpOut) / .5) * .9
        }
        val warp = warpEnvelope(s)

        val hole = holeFor(s)
        if (hole != null) hole.copyInto(out.hole) else { out.hole[0] = .5f; out.hole[1] = .5f; out.hole[2] = .1f; out.hole[3] = 0f }

        val gate = gateFor(s)
        if (gate != null) { out.gate[0] = gate[0]; out.gate[1] = gate[1]; out.gate[2] = gate[2]; out.gate[3] = gate[3]; out.gateSx = gate[4] }
        else { out.gate[0] = .5f; out.gate[1] = .5f; out.gate[2] = .1f; out.gate[3] = 0f; out.gateSx = 1f }

        val hueTarget = universeHue(s.universe) + warp * sin(clock * 1.4) * .7   // (the colour sway in the hole, as before 4.1.0)
        hueNow += (hueTarget - hueNow) * min(1.0, delta * 1.8)

        val shock = s.powerUp == PowerUpType.SHOCKWAVE
        out.waveT = if (shock) s.powerUpTime else -1.0
        if (shock) for (i in 0 until SHOCKWAVE_RINGS) out.reach[i] = shockwaveReach(i, s.waveSpeed).toFloat()
        out.wave = if (shock) min(1.0, s.powerUpTime / (if (s.behind) .04 else .2)) * min(1.0, (POWERUP_DURATION - s.powerUpTime) / .3) else 0.0
        val frostTarget = if (s.powerUp == PowerUpType.FREEZER) min(1.0, (POWERUP_DURATION - s.powerUpTime) / .9) else 0.0
        // Frost creeps in and melts away slowly: a full fade both ways, no snap.
        frost += (frostTarget - frost) * min(1.0, delta * (if (frostTarget > frost) 2.4 else 1.6))
        out.frost = if (frost < .002) 0.0 else frost

        // Survive atmosphere: the red onset hits with a short violent tear.
        if (surviveOn(s) && s.surviveTime >= 0) {
            val r = s.surviveTime - LIGHTS_DIE - DARK_PAUSE
            if (r >= 0 && r < .45) glitch += sin((r / .45) * PI) * 1.1
        }
        // The same smooth purple/green colour split as a tree hit: black hole in and out, passing a gate, finding a secret.
        glitch += kick(s.warp) + kick(s.warpOut) + kick(s.gateKick) + (if (s.foCaughtT >= 0 || s.foRunT > 0.0) 0.0 else kick(s.foKick) * (if (s.mode.pod) .12 else 1.0))   // (a catch glitches the orb only, not the screen: after it the lens kick alone)
        val lastFound = s.foundAt.values.maxOrNull()
        if (lastFound != null) glitch += kick(s.elapsed - lastFound)
        glitch += warp * .12
        glitch += punch(1.0) * PORTAL_FX * (charge + (if (thrown && s.portalAt < .4) (1 - s.portalAt / .4).pow(1.6) else 0.0))
        // Set back onto the course (8.0.3): the picture comes softly apart up to it and together again after it, while the one goes over into the other (gl/Dissolve.kt).
        if (s.mode.pod) { val b = s.race.backGlitch; if (b > 0) { glitch += b * RACE_BACK_GLITCH; blur += b * .35; gateLens += gateSpring(0.0, aspect) * b * RACE_BACK_LENS } }
        clock += min(delta, .1)
        out.boostFx = boostFxEnvelope(s) * BOOST_FX_STRENGTH * (if (s.mode.pod) RACE_BOOST_FX else 1.0)
        if (s.mode.pod && s.race.splash > 0) blur += s.race.splash * 1.3   // (through a waterfall: the water runs off the view)
        out.blur = blur; out.glitch = glitch; val bAge = s.elapsed - s.race.bounceAt
        val bounceLens = if (s.mode.pod && bAge >= 0.0 && bAge < 0.35) sin(PI * bAge / 0.35) * 0.08 * s.race.bounceK else 0.0   // the lens swells as the pod rolls off a wall
        out.lens = lens + gateLens + bounceLens; out.warp = warp; out.flash = flash
        out.hue = hueNow; out.time = clock
    }
}

/** A black hole's throw to another place: so much of the ordinary lens kick and colour split. */
const val PORTAL_FX = 1.35

/** In a race a hit bends the picture only by this share of the runner's lens kick (3.0.0). */
const val RACE_HIT_LENS = 0.12
/** Set back onto the course: how strongly the colours come apart (a hit's peak is 1.8), and how much of the lens kick goes with it. */
const val RACE_BACK_GLITCH = 0.85; const val RACE_BACK_LENS = 0.22
/** The go: as much of it. */
const val RACE_GO_LENS = 1.0
/** The boost's shot: as much of the lens kick of a gate. */
const val RACE_SHOT_LENS = 0.6

/** ...and a pad's boost tears the picture's edge only this much: at that speed the way ahead has to stay readable (3.0.0). */
const val RACE_BOOST_FX = 0.35

/** The strength of the Boost orb's screen effect (focused centre, glitching edge): 10 % above the original design (1.0). */
const val BOOST_FX_STRENGTH = 1.1

/** Seconds the Boost screen effect takes to come in and to go out. */
const val BOOST_FX_RAMP = 0.4

/**
 * 0..1 envelope of the Boost orb's screen effect: it comes in over [BOOST_FX_RAMP] s as the orb is picked up, holds while the +25 % lasts, and goes out over
 * the last [BOOST_FX_RAMP] s of it. 0 without the Boost orb.
 */
fun boostFxEnvelope(s: Simulation): Double {
    if (s.mode == GameMode.RACE) {   // Race: the boost (RaceState.turbo counts down from RACE_TURBO_TIME)
        val left = s.race.turbo
        if (left <= 0) return 0.0
        val u = (min(RACE_TURBO_TIME - left, left) / BOOST_FX_RAMP).coerceIn(0.0, 1.0)
        return u * u * (3 - 2 * u)
    }
    if (s.powerUp != PowerUpType.BOOST) return 0.0
    val t = s.powerUpTime
    val k = min(t, POWERUP_DURATION - t) / BOOST_FX_RAMP
    val u = k.coerceIn(0.0, 1.0)
    return u * u * (3 - 2 * u)
}
