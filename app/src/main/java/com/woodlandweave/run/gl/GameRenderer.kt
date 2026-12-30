/*
 * Woodland Weave Run - gl/GameRenderer.kt
 * The OpenGL ES 3.0 renderer: the course's world (CourseRenderer: ground, rock, sky, water, marks), the instanced forest with crown LOD and ghost trunks, the orbs (glass spheres,
 * halos, the Ghost x-ray), gates, black holes, relics, sprites and the day gate's other world; hands the frame to PostFx;
 * the picture and the pace set to the phone (gl/AutoTune.kt).
 */
package com.woodlandweave.run.gl

import com.woodlandweave.run.diag.LoadLog
import com.woodlandweave.run.world.Wilds
import com.woodlandweave.run.world.ramp
import com.woodlandweave.run.world.Horizon
import com.woodlandweave.run.world.LavaField
import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.gallery.Gallery
import android.content.Context
import android.os.Build
import android.opengl.GLES30 as GL
import com.woodlandweave.run.diag.CostSweep
import com.woodlandweave.run.diag.FrameReport
import com.woodlandweave.run.diag.PaceStats
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.woodlandweave.run.CameraPose
import com.woodlandweave.run.GameEngine
import com.woodlandweave.run.Orb
import com.woodlandweave.run.sim.*
import java.nio.FloatBuffer
import java.util.concurrent.FutureTask
import java.util.Calendar
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure OpenGL ES 3.0 renderer. Everything the web build did with three.js and its post-processing
 * composer is drawn here: displaced ground, instanced forest with wet normal-mapped bark, fog,
 * headlamp, glow sprites, black holes and the full-screen effect pass.
 */
class GameRenderer(private val context: Context, private val engine: GameEngine) : GLSurfaceView.Renderer {
    private companion object {
        const val XRAY_ALPHA = 0.85f   // the alpha of the see-through copy of an orb during the Ghost (its strength: ghostXray)
        /** The runner's own orb: how strongly it glows by itself (against a power-up's), its halo likewise, and how far its light takes a power-up's colour. */
        const val RUNNER_GLOW = .5; const val RUNNER_HALO = .34; const val LAMP_TINT = .42
        const val FINER = 1f               // so much of the way from one frame's size to the woven picture's the textures go along
        const val OWN_ROUND = 1.02          // his own orb and what is just round it, as the weaving takes it along (gl/Weaver.kt)
        const val RIVAL_ORB_SIZE = .85     // a rival orb's radius (m): the Follow orb's sphere (.462) was made for a runner; at race speed a rival has to read from afar
        const val RIVAL_ORB_LIFT = .40     // its middle over the ball that touches the ground (m): it hovers a hand's breadth, square to the ground
        const val RIVAL_ORB_BOB = .27      // how far it rises and sinks (m): never into the ground (LIFT - BOB > 0)
        const val RIVAL_ORB_SWAY = .13     // ...and drifts from side to side
        const val RIVAL_SEE = 320.0        // beyond this the rival is not drawn (m): on an open mountainside he is seen far down the way
        /** Trees are drawn whole up to here (m), as far trees beyond (CourseRenderer). */
        const val TREES_WHOLE = 88.0
        /** How fast the sun goes from one land's hour to the next one's (days a second). */
        private const val HOUR_PACE = .028
        // The film covers what is being loaded for at least so many pictures, till four in a row took less than this (ns), and at most so long (s; the longer one only on the very first run).
        /** So long (s) at the most the first film waits on its first picture. */
        private const val STILL = 1.5
        /** From so far off (m) a gate's ring has fewer faces. */
        const val RING_FAR = 18.0
        /** Over so many metres below a mountain's snow line (LookSpec.snow) more and more of it lies on the trees. */
        const val SNOW_RUN = 60.0
        const val SNOW_LAMP = .8f   // (Christmas, life-like: the snow all round gives the orb's light back; see Light.POINT, onSnow)
        /** The colours' split over the whole picture while a stage goes over into the next (a hit on a tree: 1.8). */
        private const val STAGE_SPLIT = .24
        /** From so far (m) the black hole beside a course is seen; from so far on it bends the picture, wholly from so far. */
        private const val SIGHT_SEE = 900.0; private const val SIGHT_BENDS = 760.0; private const val SIGHT_WHOLE = 420.0
        /** How strongly it bends it, against those in the wood. */
        private const val SIGHT_LENS = .72
        /** The lens's own size against the black body's: the light bent round it lies right on the rim of what one sees of it. */
        private const val SIGHT_REACH = 3.0
        private const val COVER_LEAST = 10; private const val COVER_QUICK = 40_000_000L; private const val COVER_MOST = 3.5; private const val COVER_LEARN = 6.0
        /** So long (s) after all of it is there a step of the picture may still be tried behind the film: one, at a start. */
        private const val COVER_TRY = .9
        /** The game's step meanwhile (s): it stands. */
        private const val COVERED_DT = 1e-4
        const val FAR_PLANE = 1500f
        /** How far one sees on a course with the Racer fog slider at its thickest (m). */
        const val RACE_FOG_DENSE = 60.0
        /** How far each half of a glitching orb slides out, in its radii (6.3.0: half of what it was), everywhere the same. And how long the runner's own takes, against a trunk (s; half as well). */
        const val ORB_SPLIT = .5; const val OWN_SPLIT_TIME = .25
        const val ORB_SLICES = 2      // a caught Follow orb slides apart into two: a green one to the left and a purple one to the right
        // The shadow casters come from a wider lattice than the playable forest (see rebuildProps), so the light on the
        // ground depends on the real forest and not on the part of it that happens to be loaded around the runner.
        const val SHADOW_RADIUS = 22
        // A still menu or pause screen is drawn at 30 fps (see onDrawFrame): "still" = the glass panels have not moved for this long (s).
        const val IDLE_AFTER_S = 0.35
        const val IDLE_FRAME_NS = 33_333_333L
        const val FRAME_NS = 16_666_667L
        const val FAST_FRAME_NS = 8_333_333L
        private const val HOLE_N = 32   // the points round the day gate's hole (holeBox)
        const val MAX_PROPS = (SHADOW_RADIUS * 2 + 1) * (SHADOW_RADIUS * 2 + 1)
        const val K_TRUNK = 0; const val K_SHADOW = 1; const val K_ROOT = 2; const val K_BRANCH = 3
        const val K_CROWN = 4; const val K_CROWN_FAR = 7   // slots 5 and 6 are unused
        const val K_TRUNK_1 = 8; const val K_TRUNK_2 = 9   // (10, 13 and 16 are left free: the third body of each kind)
        const val K_CROWN_1 = 11; const val K_CROWN_2 = 12
        const val K_CROWN_FAR_1 = 14; const val K_CROWN_FAR_2 = 15
        // Every species has SHAPES different tree bodies (sway, roots, limbs); shape 0 is the original batch of the species,
        // the others have their own batches after the base kinds. A tree picks its shape from its position.
        const val SHAPES = TreeStand.SHAPES
        const val KINDS = 17 + 3 * (SHAPES - 1)
        val TRUNK_KINDS = intArrayOf(K_TRUNK, K_TRUNK_1, K_TRUNK_2)
        /** Batch of body shape [shape] of species [species]. */
        fun bodyKind(species: Int, shape: Int) = if (shape == 0) TRUNK_KINDS[species] else 17 + species * (SHAPES - 1) + shape - 1
        val BODY_KINDS = IntArray(3 * SHAPES) { bodyKind(it / SHAPES, it % SHAPES) }
        val CROWN_KINDS = intArrayOf(K_CROWN, K_CROWN_1, K_CROWN_2)
        val CROWN_FAR_KINDS = intArrayOf(K_CROWN_FAR, K_CROWN_FAR_1, K_CROWN_FAR_2)
        const val K_STONE = 10; const val K_PILLAR = 13; const val K_STONE_1 = 16   // (the three free batches: standing stones in two shapes, the caves' pillars)
        /** From so far off (m) a tree is a picture of itself (gl/TreeCards.kt), by how much the phone can take ([AutoTune.Step.lite]): in the wood, on a course. And over how many metres the one goes over into the other. */
        val CARDS_FROM = doubleArrayOf(27.0, 24.0, 19.0, 16.0, 14.0); val CARDS_FROM_COURSE = doubleArrayOf(70.0, 62.0, 54.0, 46.0, 42.0); const val SWAP = 2.5f; const val SWAP_COURSE = 5f
        /** In the wood it goes over in so long (s), in the middle of that stretch; and so far (m) to both sides of it nothing changes, so none goes to and fro. */
        private const val SWAP_TIME = .2; private const val SWAP_BACK = .5f
        /** How much thicker the dust stands in the beams that fall into a cave (0: as outside). */
        const val CAVE_DUST = 1.5f
        val ALL_CROWNS = CROWN_KINDS + CROWN_FAR_KINDS
        /** The programs in [only]: bark near, bark far, crowns near, crowns far, the stones, the ground with no day gate in it. */
        const val BARK = 0; const val CROWN = 2; const val STONE = 4; const val GROUND = 5; const val BOUGHS = 6; const val HERBS = 7; const val FERNS = 8   // (the last three: the life-like look, 8.6.0; the ferns far off, 8.8.0)
        val ONLY = arrayOf("#define ONLY 4\n#define HILL\n#define PLAIN\n#define NEAR\n", "#define ONLY 4\n#define HILL\n#define PLAIN\n#define FAR\n", "#define ONLY 5\n#define HILL\n#define PLAIN\n#define NEAR\n", "#define ONLY 5\n#define HILL\n#define PLAIN\n#define FAR\n", "#define ONLY 7\n#define HILL\n#define PLAIN\n", WildsRenderer.DEFINE + "#define ONLY 3\n#define PLAIN\n",
            "", "#define HERB\n", "#define HERB\n#define CARD\n")
        val STONE_KINDS = intArrayOf(K_STONE, K_STONE_1, K_PILLAR)
        const val TREE_PARTS = 3
        const val XMAS_FLAKES = 240
        const val XMAS_BULBS_MAX = 640        // (Foliage.lights: 14 on a tree, those in front are drawn)
        const val XMAS_POOLS = 4              // so many of its lights are seen on the ground round a tree
        /** How far off (m) the bulbs are seen in the woods and on a course, and their light on the ground. */
        private const val XMAS_REACH = 38.0; private const val XMAS_REACH_COURSE = 84.0; private const val POOL_REACH = 38.0
        /** How bright a white ground is in the middle of a pool. */
        private const val POOL_LIGHT = .30f
        const val WINDOW = 100.0
        const val SHEET_N = 11
        const val RING_N = 56
        val WORM_COUNTS = intArrayOf(260, 3, 5)
        const val FOV = 72f
        // Dynamic resolution: start close to the device's own pixel density and only give ground when 60 fps is lost.
        const val START_DENSITY = 1.5f
        const val TREE_SWAY = .15f
        private const val CULL_MARGIN = 2.5f     // m around a tree's box: the wind moves it, and it may stand turned another way
        /**
         * How far (m) the middle of the shadow maps may be from where it belongs before they are drawn again: on foot, on a course. All that throws a shadow stands still and the light is fixed,
         * so a map is good for as long as it reaches (until 7.5.0 it was drawn every other frame all the same); it is by that much wider than what is asked of it.
         */
        const val SHADOW_STAY = 2.5; const val SHADOW_STAY_COURSE = 7.0
        /** The wide map of a course (7.6.1): how far it reaches to every side, how far ahead of the orb its middle lies, how far that may be off; how far off its light stands and how far it sees (m). */
        const val WIDE = 120f; const val WIDE_AHEAD = 95.0; const val WIDE_STAY = 18.0; const val WIDE_DIST = 220f; const val WIDE_DEEP = 460f
        /** From how far off its middle (m) trees are drawn into it, and how many faces of them in one picture: it is made aside, in some goes, and then takes the other's place. */
        const val WIDE_TREES = 170f; const val WIDE_FACES = 16000
        private val TREE_GIRTH_R = TreeStand.GIRTH
    }

    // ---- GL objects ----
    /** The lit shader once more for each of the big materials alone (5.2.0): the same light, without everything the material never uses, and for the near trees and a ground without a gate also without
     *  a discard, so what they hide is thrown out before it is shaded. 0: could not be made, [litProg] / [groundProg] stand in. */
    private val only = IntArray(ONLY.size)
    private val nearCounts = IntArray(KINDS)
    /** The trees farther off, as pictures (8.8.0); from [swapFrom] m on they come in, by [swapTo] m the whole ones are gone. */
    private val cards = TreeCards(); private var cardP = 0; private val cardBuf = GlUtil.floatBuffer(TreeCards.MOST * TreeCards.FLOATS); private var cardN = 0; private var swapFrom = 0f; private var swapTo = 0f
    private val bodies = arrayOfNulls<MeshData>(TreeCards.KINDS)   // (the stems with their limbs, for the outlines of their cards)
    private var litProg = 0; private var groundProg = 0; private var spriteProg = 0
    private var orbProg = 0   // the power-up spheres with the rippling veils inside; 0 = shader failed, the plain glass is drawn
    private val locs = android.util.SparseArray<HashMap<String, Int>>()
    private lateinit var meshes: Array<Mesh>
    private lateinit var box: Mesh; private lateinit var orb: Mesh; private lateinit var holeBody: Mesh
    // Coarser spheres for far away: the power-up orbs (80 / 320 / 1280 triangles) and the black hole body (320 / 1280).
    private lateinit var orbMid: Mesh; private lateinit var orbLo: Mesh; private lateinit var holeMid: Mesh
    private lateinit var cyl: Mesh; private lateinit var cone: Mesh; private lateinit var ico0: Mesh
    private lateinit var quad: Mesh
    private lateinit var torusFar: Mesh   // (a gate's ring from [RING_FAR] m on: a quarter of the faces)
    private lateinit var torusA: Mesh; private lateinit var torusB: Mesh; private lateinit var torusC: Mesh
    private val course = CourseRenderer(context)
    private val wilds = WildsRenderer(context, course)
    private val cf = CourseFrame()
    /** On a course (a race, the free ride), not in the element viewer. */
    /** The world is drawn as wide as it is: everywhere but round a lone element in the viewer. */
    private val wholeWorld get() = !Gallery.active || Gallery.scenic
    private val onCourse get() = engine.sim.mode.pod
    private var signsTex = 0; private var leafTex = 0; private var needleTex = 0; private var barkTex = 0; private var barkN = 0; private var barkR = 0
    // The life-like look (8.6.0): photographed boughs round the crowns, bark and floor in finer pictures, and what grows on the ground (gl/Undergrowth.kt). [real]: which of the two sets of pictures is loaded.
    private var real = false; private var boughTex = 0; private var herbTex = 0; private val herbs = Undergrowth(); private val boughs = arrayOfNulls<Mesh>(3)
    private var floorTex = 0; private var floorN = 0; private var floorR = 0
    private var glowLow = 0; private var glowSmooth = 0
    private var glowTex = 0   // only the contact-shadow decals use this one now
    private var holeGlowTex = 0; private var warpSporeTex = 0; private var ringTex = 0   // the black hole's own textures
    private var wormBase = FloatArray(0)
    // Every sprite element owns its texture (see Visuals): changing one never changes another.
    private var orbHaloTex = 0; private var forestLightTex = 0; private var pollenGlowTex = 0; private var pollenCoreTex = 0; private var smokeTex = 0
    private var spriteVao = 0; private var spriteVbo = 0
    private val post = PostFx()
    private var surfaceDensity = minOf(context.resources.displayMetrics.density, GameView.MAX_DENSITY)   // (pixels of the surface per dp)
    /** The view's own width (px), set by GameView: the surface may be smaller. */
    @Volatile var viewWidth = 0
    /** How fine the surface may be on this phone, as far as is known; and who is to be told when it turns out that it is to be less. */
    val finest get() = if (tuner.modest) Phone.MODEST_DENSITY else GameView.MAX_DENSITY
    var onFinest: ((Float) -> Unit)? = null
    private val tuner = Tuner()

    // ---- graphics tiers ----
    private var feat = Features(Quality.LOW)
    private var appliedQuality: Quality? = null
    private var qualityCap = Quality.HIGH
    private var shadowActive = false; private var frameDt = 0.0
    private var shadow: ShadowMap? = null; private var crownMap: ShadowMap? = null   // the solid parts, and the crowns by themselves
    private var shadowProg = 0
    private val pp = PostParams()
    private var animT = 0.0
    private var aspectRatio = 16f / 9f
    private var fovNow = 0f
    private var lastCamX = 0.0; private var lastCamZ = 0.0
    /** Unit vector towards the key light (the sun between sunrise and sunset, the moon otherwise). Updated every frame. */
    private val moonDirV = run { val ml = sqrt(24f * 24f + 20f * 20f); floatArrayOf(0f, 24f / ml, -20f / ml) }
    private val effects = EffectsModel()
    private val effectState = EffectState()
    // Reused upload buffers for four GLES 3.0 local-light slots.
    private val localLightPositions = FloatArray(16)
    private val localLightColors = FloatArray(16)
    // Trunks that can block a light (30 vec4: six per light, slots 0..3 pickups and 4 the lamp).
    private val occ = FloatArray(30 * 4)
    private var treeN = 0
    private var treeX = FloatArray(0); private var treeZ = FloatArray(0); private var treeR = FloatArray(0)
    // The same trees' ids and the time the shockwave takes each one away: a trunk that is gone no longer blocks the lamp and orb lights.
    private var treeIds: Array<String> = emptyArray(); private var treeGoneAt = DoubleArray(0)
    private var clearedSeen = -1
    // Scratch for the shockwave transform that moves a hit tree's bulbs and light patches (no allocation per frame).
    private val shockM = FloatArray(16)
    private val pickD = DoubleArray(6); private val pickI = IntArray(6)
    // Local-light selection scratch (top-K by distance, no per-frame allocation).
    private val litIdx = IntArray(4); private val litD2 = DoubleArray(4); private val litDist = DoubleArray(4)
    // Wall-clock hours, refreshed once a second (the value only has minute resolution anyway).
    private var clockStamp = 0L; private var clockValue = 0.0
    private var fogFar = FOG_END.toFloat()
    /** [flat]: they lie on the ground. [tint]: they lie over nothing, they colour what is there. [stray]: how much of them goes its own way: small things in the air, not wide glows (gl/Weaver.kt). */
    private class Sprites(val capacity: Int, val texture: () -> Int, val additive: Boolean, val fog: Boolean, val flat: Boolean = false, val tint: Boolean = false, val stray: Float = 0f) {
        val data: FloatBuffer = GlUtil.floatBuffer(capacity * 10)
        var count = 0
        /** Where its first one stands in the store all batches share. */
        var at = 0
        fun clear() { data.clear(); count = 0 }
        /** [ground] is how far the sprite's centre is above the ground; > 0 makes it fade out softly below ground level. */
        fun add(x: Double, y: Double, z: Double, sx: Double, sy: Double, c: FloatArray, a: Double, ground: Double = 0.0) {
            if (count >= capacity || a <= 0.002) return
            data.put(x.toFloat()).put(y.toFloat()).put(z.toFloat()).put(sx.toFloat()).put(sy.toFloat())
                .put(c[0]).put(c[1]).put(c[2]).put(a.toFloat().coerceIn(0f, 1f)).put(ground.toFloat())
            count++
        }
    }
    // One batch, one texture and one block of numbers (Visuals) per element. `fog` mirrors three.js's SpriteMaterial.fog of the web build.
    private val bForestLights = Sprites(200 + XMAS_BULBS_MAX, { forestLightTex }, true, false, stray = 1f)
    // Same texture, additive, no fog: the pollen glow and the relic motes are ONE batch (one draw). Additive blending does not depend on
    // draw order, so the picture is the same; each element still fills it from its own block of numbers in Visuals.
    private val bPollenGlow = Sprites(32 + Visuals.Relic.MAX * (Visuals.Relic.CLUSTER_COUNT + Visuals.Relic.SWIRL_COUNT), { pollenGlowTex }, true, false, stray = .5f)
    private val bRelicMotes = bPollenGlow
    private val bPollenCore = Sprites(XMAS_FLAKES + XMAS_BULBS_MAX, { pollenCoreTex }, false, true, stray = 1f)
    private val bOrbHalo = Sprites(16, { orbHaloTex }, true, true)
    // Same texture, additive, no fog: a black hole's halo and sparks, the relics' glow and the gates' glow are ONE batch (one draw).
    private val bHoleGlow = Sprites(64 + Visuals.Relic.MAX * (1 + Visuals.Relic.FAIRY_COUNT) + Visuals.GateRing.GLOW_MAX * Visuals.GateRing.GLOW_COUNT + Visuals.DayGate.MAX * Visuals.DayGate.GLOW_COUNT, { holeGlowTex }, true, false, stray = .5f)
    private val bRelicGlow = bHoleGlow
    private val bGateGlow = bHoleGlow
    private val bWarpSpores = Sprites(1600, { warpSporeTex }, true, false, stray = 1f)     // the dots of the warp
    // Christmas: the light of the bulbs on the boughs they hang on (on the ground: gl/BulbLight.kt).
    private val bLeafGlow = Sprites(XMAS_BULBS_MAX, { forestLightTex }, false, true, false, true)
    // One array for the whole run: the per-frame arrayOf() it replaces was a small allocation every frame.
    // The Race mode (0.1.0): the course's patches on the ground (start line, boost pads: alpha-blended, lying flat) and its lights and the
    // pod's engines (additive, fogged so the far edge lights sink into the mist).
    private val bRaceFlat = Sprites(160, { forestLightTex }, false, false, true)
    /** A volcano's smoke: big soft clouds, alpha-blended. */
    private val bSmoke = Sprites(96, { smokeTex }, false, false)
    private val bRace = Sprites(2800, { forestLightTex }, true, true, stray = 1f)
    private val spriteBatches = arrayOf(bLeafGlow, bRaceFlat, bSmoke, bPollenCore, bForestLights, bPollenGlow, bRace, bOrbHalo, bHoleGlow, bWarpSpores)
    /** When a shadow map was last drawn: where its middle was and from where the light came. */
    private class Drawn { var valid = false; var x = 0.0; var y = 0.0; var z = 0.0; val sun = FloatArray(3)
        fun stale(x: Double, z: Double, sun: FloatArray, stay: Double, y: Double = this.y) = !valid || hypot(hypot(x - this.x, z - this.z), y - this.y) > stay || this.sun[0] * sun[0] + this.sun[1] * sun[1] + this.sun[2] * sun[2] < .999998f
        fun now(x: Double, y: Double, z: Double, sun: FloatArray) { valid = true; this.x = x; this.y = y; this.z = z; sun.copyInto(this.sun, 0, 0, 3) } }
    private val solidDrawn = Drawn(); private val crownDrawn = Drawn(); private var shadowTick = 0; private var waveOver = -1.0; private var solidLast = false; private var shadowWorld: Any? = null
    private val shadowMid = FloatArray(3); private val crownShift = FloatArray(3); private val crownMid = FloatArray(3); private val crownScale = FloatArray(3); private var wideY = 0.0
    /** The wide map that is being made: where, for which light, of which trees, how far it has come. [crownFront]: which of the two is in use. */
    private var wideMade: IntArray? = null; private var wideAt = 0; private val wideNext = Drawn(); private var crownFront = 0

    private val bufs = Array(KINDS) {
        GlUtil.floatBuffer(MAX_PROPS * 2 * 16)
    }
    private val counts = IntArray(KINDS)
    // Instances drawn into the shadow map: the visible ones plus trees beyond the view whose long shadows reach into it.
    private val shadowCounts = IntArray(KINDS)
    // Shadow casters shrink to nothing between these distances from the runner, only at the very rim of the shadow lattice
    // (SHADOW_RADIUS * CELL = 132 m, about 120 m is inside it in every direction): thinning trees at the rim, not popping trees.
    // Beyond SHADOW_FADE_END they are not drawn into the shadow map at all. The rim must lie beyond what the runner can see
    // (fog, about 45 m) PLUS the longest shadow (a crown 22 m up at 23 degrees throws it about 50 m), so that every visible
    // patch of ground has all the trees that can shade it. Then a pool of light is a fact of the forest, not of the loaded part.
    private val SHADOW_FADE_START = 100f
    private var shadowLimbs: Array<Mesh?> = arrayOfNulls(3 * SHAPES)   // stem, roots and limbs, some two hundred faces (without the limbs until 7.5.0)
    private var shadowCrowns: Array<Mesh?> = arrayOfNulls(3)   // the crowns as they throw their shade: the upper side of every bough, about a hundred faces
    private val SHADOW_FADE_END = 118f
    private val BLACK = floatArrayOf(0f, 0f, 0f)
    /** The gate lattice holds at most 8 gates around the runner (3x3 cells, the origin cell is empty): all rings go out in one instanced draw. */
    private val GATE_MAX = 8
    private val gateBuf: FloatBuffer = GlUtil.floatBuffer(GATE_MAX * 16)
    private val dayGateBuf: FloatBuffer = GlUtil.floatBuffer(GATE_MAX * 16)   // the flat rings (same torus mesh, at most Visuals.DayGate.MAX of them)
    private var dayMix = 0.0     // 0 = the time of day as set, 1 = the contrasting one the day gates lead to
    private var lastDaySide = 0  // the day side of the last frame: a change snaps the time of day over at once
    private var dayDelta = 0.0   // from the set time of day to the contrasting one, the short way round the cycle
    private val forestLightColors = arrayOf(Palette.green, Palette.purple, Palette.lavender, Palette.purple, Palette.lavender)
    private val holeRingColors = arrayOf(Palette.lavender, Palette.purple, Palette.secret)

    // ---- matrices ----
    private val proj = FloatArray(16); private val view = FloatArray(16); private val vp = FloatArray(16)
    /** The picture woven of the last ones (8.9.0): [lens] is [proj] with this frame's points moved a little beside their places. */
    private val weaver = Weaver(); private val lens = FloatArray(16)
    private val tmp = FloatArray(16); private val tmp2 = FloatArray(16); private val tg = FloatArray(16)
    private val tmpL = FloatArray(16); private val tmpM = FloatArray(16); private val parent = FloatArray(16)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private var lastNs = 0L
    /** True while the menu / pause screen is still and drawn at 30 fps. */
    private var idleCap = false
    private var frameCap30 = false   // the frames are held at 30 fps now (an idle menu, or a run on a device that cannot keep 60)
    private var glassStill = 0.0
    private val glassSig = FloatArray(GlassState.SLOTS * 5)
    /** Told (on the GL thread) when the 30 fps hold starts or ends, so the view can ask the display for the same rate. */
    @Volatile var onIdleChanged: ((Boolean) -> Unit)? = null
    /** The rate of the pictures (gl/Beat.kt), and the screen's beat this one is for (ns; 0: none are heard). */
    val beat = Beat(); @Volatile var tick = 0L
    /** 120 pictures a second: he wants them (the settings), and the phone has kept up with them in this run. */
    @Volatile var fast = false; private set
    @Volatile var onRateChanged: (() -> Unit)? = null
    private var wasIdle = false; private var wasPlaying = false; private var dueNs = FRAME_NS

    // ---- per-frame scene parameters ----
    private var fog = Palette.fog; private var sky = Palette.moon; private var groundC = Palette.fog
    private var moonCol = Palette.moon; private var hemi = .85f; private var fogNear = 7f; private var moonI = 1f
    private val portal = PortalTarget()      // the other world, seen through a day gate's hole
    private val vp2 = FloatArray(16); private var eyeY = 0f   // eyeY: the camera height the other world is drawn from (mirrored)
    private var skyProg = -1; private var emptyVao = 0; private val invVp = FloatArray(16)
    private var meshEpoch = 0                // bumped when the tree meshes are swapped (their bounds change)
    private val viewPlanes = FloatArray(20); private val mirrorPlanes = FloatArray(20)
    private val cullM = FloatArray(16); private val cullRefl = FloatArray(16)
    private var mirrorInView = false         // the day gate's mirror world is drawn this frame: its trees must stay too
    private val depthBuckets = Array(24) { ArrayList<Prop>(32) }
    private var cullBehind = true            // trees more than 12 m behind the camera are not drawn (not while the portal looks that way)
    private var lights = 1f; private var red = 0f
    private var encode = 1f
    private var camFwdX = 0f; private var camFwdY = 0f; private var camFwdZ = -1f
    private var dayLevel = -1.0
    private var dayCyc = -1.0   // eased time of day, without Survive's own
    private var nightK = 0.0    // 0..1: how far the sun / moon have moved to Survive's time
    private var cyc = -1.0   // eased position in the day cycle (0 night, .25 dawn, .5 day, .75 dusk)
    private var lampDay = 1f
    private var caveHere = 0.0   // how deep in a cave the eye is

    // ---- props (trees) ----
    private class Prop(val id: String, val x: Double, val z: Double, val kinds: IntArray, val m: FloatArray, val girth: Float) {
        /** When the shockwave starts to take this tree away (sim time); +infinity = never hit. Mirrored from Simulation.clearedAt by syncCleared(). */
        var clearedAt = Double.POSITIVE_INFINITY
        val box = FloatArray(12)     // world bounds of what stands there: the stem with its limbs (or the stone), and the crown; valid while [boxEpoch] is the current mesh set
        var parts = 0                // which of the two are in the view, this frame (1, 2)
        /** The same tree as a card (gl/TreeCards.kt); null: it is a stone. */
        var card: FloatArray? = null
        var far = 0.0                // how far off it is, this frame
        /** How it is drawn near by: turned as its card shows it, from the moment it takes the card's place ([m] itself: it was never one). Its shadow does not turn along. */
        var seen = m; var turned: FloatArray? = null; var away = false
        /** How far it is on its way over into its card, 0..1 (below 0: nobody has asked yet). And is it in the picture, this frame? */
        var mix = -1f; var inView = false
        var boxEpoch = -1
        var offScreen = false        // this frame: left out of the view only because it is outside it (it still casts its shadow)
    }
    private var props: List<Prop> = emptyList()
    /** Trees outside the playable window: they exist only to cast shadows (the same trees the forest has there). */
    private var shadowRing: List<Prop> = emptyList()
    private var builtVersion = -1

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        clips.lost(); atlas.lost(); mapping = false; landing = false; covering = false; warm.reset(); portal.release(); skyProg = -1; emptyVao = 0; horizonTex = 0; cards.lost(); herbs.lost(); bulbs.lost(); cardP = 0; swapFrom = 0f
        GlUtil.binaryDir = java.io.File(context.cacheDir, "programs")   // linked programs kept: no shader-compile hitch from the second start on (4.0.9)
        // (sources change with every update, so old programs pile up: past 300 files the folder is emptied and refilled)
        GlUtil.binaryDir?.listFiles()?.let { if (it.size > 300) it.forEach { f -> f.delete() } }
        startHint()
        tuner.meet(GL.glGetString(GL.GL_RENDERER)); if (tuner.modest) onFinest?.invoke(finest)
        gpu.create(); post.timer = gpu; toldPhone = false; gpuReport.clear(); cpuDrawNs = 0; lightsNs = 0; cpuFrames = 0
        if (!gpu.supported && engine.settings.runLog) engine.runLog.line("  GPU: ez a telefon nem ad menetenkénti időt (nincs GL_EXT_disjoint_timer_query)")
        // The lit shader needs the tier defines (LOCAL_LIGHT_COUNT, Q_ENV, Q_SHADOW); start on the LOW tier.
        feat = Features(Quality.LOW); appliedQuality = null
        val startDefs = feat.litDefines()
        litProg = GlUtil.program(Shaders.LIT_VS, Shaders.litFs(startDefs))
        groundProg = GlUtil.program(CourseShaders.WILD_VS, Shaders.litFs(startDefs + WildsRenderer.DEFINE))
        course.create(); course.tier(startDefs); wilds.create(); wilds.tier(startDefs); only.fill(0)
        shadow = null; crownMap = null; shadowProg = 0
        spriteProg = GlUtil.program(Shaders.SPRITE_VS, Shaders.SPRITE_FS)
        orbProg = GlUtil.programOrNull(Shaders.ORB_VS, Shaders.ORB_FS)
        locs.clear()
        // (the trees themselves come with the tier, [rebuildTierMeshes], and with the look, [wear])
        meshes = arrayOf(
            Mesh(Geo.flatQuad(), 1), Mesh(Geo.flatQuad(), MAX_PROPS * 2),
            Mesh(Geo.flatQuad(), 1), Mesh(Geo.flatQuad(), 1),
            Mesh(Geo.flatQuad(), 1),
            Mesh(Geo.flatQuad(), 1), Mesh(Geo.flatQuad(), 1), // unused slots
            Mesh(Geo.flatQuad(), 1),
            Mesh(Geo.flatQuad(), 1), Mesh(Geo.flatQuad(), 1),
            Mesh(Geo.standingStone(0, false), MAX_PROPS), // K_STONE
            Mesh(Geo.flatQuad(), 1),
            Mesh(Geo.flatQuad(), 1),
            Mesh(Geo.standingStone(0, true), MAX_PROPS), // K_PILLAR
            Mesh(Geo.flatQuad(), 1),
            Mesh(Geo.flatQuad(), 1),
            Mesh(Geo.standingStone(1, false), MAX_PROPS), // K_STONE_1
        ) + Array(3 * (SHAPES - 1)) { Mesh(Geo.flatQuad(), 1) }
        box = Mesh(Geo.box(1f, 1f, 1f), 4); orb = Mesh(Geo.icosphere(3), 4); holeBody = Mesh(Geo.icosphere(3), 4)
        orbMid = Mesh(Geo.icosphere(2), 4); orbLo = Mesh(Geo.icosphere(1), 4); holeMid = Mesh(Geo.icosphere(2), 4)
        cyl = Mesh(Geo.cylinder(.5f, .5f, 1f, 8, 1), 4); cone = Mesh(Geo.cylinder(0f, .5f, 1f, 5, 1), 4)
        ico0 = Mesh(Geo.icosphere(0), 4); quad = Mesh(Geo.quadXY(), 4)
        torusA = Mesh(Geo.torus(2.4f, Visuals.GateRing.TORUS_TUBE.toFloat(), 8, 40), GATE_MAX); torusB = Mesh(Geo.torus(1.5f, .08f, 6, 28), 4); torusC = Mesh(Geo.torus(.8f, .1f, 6, 24), 4); torusFar = Mesh(Geo.torus(2.4f, Visuals.GateRing.TORUS_TUBE.toFloat(), 8, 40), GATE_MAX)

        // One compact three-species atlas: the same three texture units and one material batch as before.
        // Each species occupies a padded 256x512 tile; no per-tree texture binds or extra draw calls.
        // (all of them are unpacked aside while the menu's film is already there: [dress])
        signsTex = 0; floorTex = 0; floorR = 0; leafTex = 0; needleTex = 0; barkTex = 0; barkN = 0; barkR = 0; floorN = 0; boughTex = 0; herbTex = 0; boughs.fill(null); worn = null; coming = null; paintOf = null; GlUtil.slant = if (tuner.modest) 2f else 4f
        basics = listOf(StagedPicture(course.maker, context, "signs.png"), StagedPicture(course.maker, context, "wet-ground.jpg", StagedPicture.COLOUR, tuner.modest), StagedPicture(course.maker, context, "ground-rough.jpg", StagedPicture.GRAY, tuner.modest), StagedPicture(course.maker, context, "rock.jpg", StagedPicture.PLAIN, tuner.modest))
        coming = Dress(context, course.maker, engine.settings.lifeLike, tuner.modest, course.SOILS)
        glowLow = GlUtil.glowTexture(floatArrayOf(0f, .2f, 1f), intArrayOf(255, 153, 0))
        // Medium and High: the same glows with smooth profiles (no visible kink where the gradient changes slope).
        glowSmooth = GlUtil.smoothGlowTexture { r ->
            val s = r * r * (3f - 2f * r)
            .62f * (1f - s).toDouble().pow(.9).toFloat() + .38f * kotlin.math.exp(-(r / .12f) * (r / .12f))
        }
        glowTex = glowLow
        orbHaloTex = 0; forestLightTex = 0; pollenGlowTex = 0; pollenCoreTex = 0; smokeTex = 0   // the old context's ids are gone
        rebuildSpriteTextures(false)
        holeGlowTex = GlUtil.glowTexture(floatArrayOf(0f, .35f, 1f), intArrayOf(255, 89, 0))
        warpSporeTex = GlUtil.glowTexture(floatArrayOf(0f, .35f, 1f), intArrayOf(255, 89, 0))
        ringTex = GlUtil.ringTexture()

        val sv = IntArray(1); val sb = IntArray(1)
        GL.glGenVertexArrays(1, sv, 0); GL.glGenBuffers(1, sb, 0)
        spriteVao = sv[0]; spriteVbo = sb[0]
        GL.glBindVertexArray(spriteVao); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, spriteVbo)
        GL.glBufferData(GL.GL_ARRAY_BUFFER, 1600 * 40, null, GL.GL_STREAM_DRAW)
        GL.glEnableVertexAttribArray(0); GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, 40, 0); GL.glVertexAttribDivisor(0, 1)
        GL.glEnableVertexAttribArray(1); GL.glVertexAttribPointer(1, 2, GL.GL_FLOAT, false, 40, 12); GL.glVertexAttribDivisor(1, 1)
        GL.glEnableVertexAttribArray(2); GL.glVertexAttribPointer(2, 4, GL.GL_FLOAT, false, 40, 20); GL.glVertexAttribDivisor(2, 1)
        GL.glEnableVertexAttribArray(3); GL.glVertexAttribPointer(3, 1, GL.GL_FLOAT, false, 40, 36); GL.glVertexAttribDivisor(3, 1)
        GL.glBindVertexArray(0)

        post.create()
        GL.glEnable(GL.GL_DEPTH_TEST)
        builtVersion = -1; lastNs = 0L
    }

    /** What the inside of each kind of life-like crown wears ([Foliage.cell]). */
    private val cells = Array(3) { Foliage.cell(it) }
    /** The look that is on (gl/Dress.kt; null: none yet, the app has just opened), and the one that is being brought up aside: at the start, or after he has switched (Settings, Graphics: Life-like nature). */
    private var worn: Dress? = null; private var coming: Dress? = null
    /** What both looks have: the signs in the stones, the floor of the old wood, the drawn rock. */
    private var basics = emptyList<StagedPicture>()

    /**
     * Some more of the look he wants, [bytes] of it at the most; when all of it is there it is put on, softly if there is one in the picture. [now]: all of it, whatever it takes (nothing can be drawn without one).
     * True as long as there was something to do.
     */
    private fun dress(bytes: Int, now: Boolean): Boolean {
        val to = engine.settings.lifeLike; var left = bytes
        for (p in basics) if (!p.whole) { val was = p.sent; if (p.step(left, now) == 0) return p.sent > was; left -= p.sent - was; if (left <= 0) return true }
        if (signsTex == 0) { signsTex = basics[0].id; course.signs = signsTex; floorTex = basics[1].id; floorR = basics[2].id; course.flow = basics[3].id }
        coming?.let { if (it.real != to) { it.release(true); coming = null; if (paintOf === it) { cards.drop(); paintOf = null } } }
        if (worn?.real == to) return false
        val d = coming ?: Dress(context, course.maker, to, tuner.modest, course.SOILS).also { coming = it }; val first = worn == null
        if (!LoadLog.load(LoadLog.Load.SOIL) { d.bring(left, now, !first, MAX_PROPS) }) return !now
        // Its far trees are painted before it is put on, one kind a call; the others stay in the picture until then.
        if (!first && !paintCards(d, now)) return true
        if (!first) post.keep(DISSOLVE_SHOT); wear(d); return true
    }

    private fun wear(d: Dress) {
        val old = worn; worn = d; coming = null; real = d.real; val none = 0
        leafTex = d.leaves?.id ?: none; needleTex = d.needles?.id ?: none; barkTex = d.bark.id; barkN = d.barkNormal.id; barkR = d.barkRough.id; floorN = d.floorNormal.id; boughTex = d.boughs?.id ?: none; herbTex = d.herbs?.id ?: none; course.wear(d)
        for (i in 0..2) { meshes[CROWN_FAR_KINDS[i]] = d.clumps[i]; boughs[i] = d.leafy?.get(i) }; meshEpoch++
        if (d.real) { if (!herbs.made) herbs.create(); herbs.forget(); herbsAtOnce = true }
        old?.release(false)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GL.glViewport(0, 0, w, h)
        aspectRatio = w.toFloat() / max(1, h)
        fovNow = 0f   // (made anew in draw, with the camera's own angle)
        clips.size(w, h)
        if (viewWidth > 0) surfaceDensity = (context.resources.displayMetrics.density * w / viewWidth).coerceIn(1f, GameView.MAX_DENSITY)
        val lite = tuner.auto.step.lite; pp.lite = lite; post.resize(w, h, tuner.scale); post.setMsaa(if (lite >= 4) 1 else 2); tuner.auto.pardon(2.5)
    }

    override fun onDrawFrame(gl: GL10?) {
        // A menu or pause screen that is not being touched changes slowly: 60 fps there is heat and battery for nothing. After the glass panels have
        // stood still for a moment, the frames are paced to 30 fps (the render thread waits out the rest of the interval); the moment anything
        // moves (a panel animates, the run starts) the full rate is back. A run is never held back.
        // (On the very first start the menu keeps the full rate for some seconds: in that time the game finds out what this phone can do, before the first run.)
        if (tuner.choose(onCourse)) LoadLog.load(LoadLog.Load.TARGET) { pp.lite = tuner.auto.step.lite; post.setMsaa(if (pp.lite >= 4) 1 else 2); post.setScale(tuner.scale) }
        val auto = tuner.auto; val filmed = engine.menuClip != null; val still = engine.idleScreen && glassStill >= IDLE_AFTER_S
        // Nobody sees now how evenly the pictures come: a pause's or a result's panel stands before a still world, or the film still covers a start. Now better steps are tried, if there are any to be tried (gl/AutoTune.kt, 8.8.1).
        val calm = still && !filmed && worn != null && warm.done && gathering == null && !mapping && !landing
        unseen = calm || covering && covered && !auto.learning && (auto.looking || coveredFor < coveredAt + COVER_TRY)
        val idle = still && (filmed || !auto.learning && !(calm && auto.curious))
        LoadLog.x = engine.sim.x; LoadLog.z = engine.sim.z; LoadLog.v = engine.paceNow; LoadLog.scale = tuner.scale.toDouble(); LoadLog.lite = pp.lite
        // The time is that of the screen's beat, not of when this thread came to it: the steps are as even as the pictures (6.0.2).
        val begun = System.nanoTime(); val ownFrom = android.os.Debug.threadCpuTimeNanos(); val heard = tick; val now = if (heard > lastNs) heard else max(lastNs + 1_000_000L, begun)
        LoadLog.hz = 1e9 / beat.period; LoadLog.frame(engine.playing, engine.stillRun, beat.stands / 1e6, engine.settings.runLog, engine::runHeader, engine.runLog, now)
        if (idle != idleCap) idleCap = idle
        // The same even 30 fps holds a run on a phone that cannot keep 60 even with the lightest picture (gl/AutoTune.kt). The screen is asked for 30 Hz too (GameView).
        val at30 = idle || auto.rate == 30
        if (at30 != frameCap30) { frameCap30 = at30; onIdleChanged?.invoke(at30) }
        // (120 a second only if he has switched them on, and only as long as the phone keeps up with them: else an even 60)
        auto.allow120 = engine.settings.fast
        val quick = auto.rate == 120; if (quick != fast) { fast = quick; onRateChanged?.invoke() }
        beat.target = if (at30) IDLE_FRAME_NS else if (quick && (engine.playing || Gallery.active)) FAST_FRAME_NS else FRAME_NS   // (the menu's film at 60: twice the work for a picture that hardly moves was only heat, 7.0.0)
        if (heard == 0L && at30 && lastNs != 0L) {   // (no beats heard: it paces itself, as before)
            val wait = lastNs + IDLE_FRAME_NS - System.nanoTime()
            if (wait > 2_000_000L) java.util.concurrent.locks.LockSupport.parkNanos(wait - 1_000_000L)
        }
        val real = if (lastNs == 0L) 1.0 / 60 else (now - lastNs) / 1e9
        lastNs = now
        // did the picture before this one come on time? (not asked while the world is being made, or on a still screen held at 30)
        if (idle != wasIdle || engine.playing != wasPlaying) { if (engine.playing != wasPlaying) { herbs.forget(); if (wasPlaying) auto.dirty = true }; wasIdle = idle; wasPlaying = engine.playing; auto.pardon(.6) }
        sweepStep(real, engine.settings.runLog && engine.playing && !covering && !landing && sweep.due(real))
        val before = if (engine.settings.runLog) autoState() else ""
        // (during the cost sweep only the stretches with the whole picture count. Until 8.5.0 none of it did, and with the log on, that is seven tenths of the time: a phone could hardly earn anything back)
        // (nor while the world is being loaded behind the film, 8.8.1: an A34 was pushed to the foot of the ladder there, by nothing but the loading. And a try waits till the far trees are painted for it)
        val judged = (!sweeping || cut == CostSweep.Cut.NONE && sweepTag >= 0) && !idle && !filmed && (if (covering) covered else engine.playing || warm.done) && !(unseen && cards.busy)
        if (auto.picture(real, dueNs / 1e9, engine.playing, judged, unseen, ownNs > .8 * dueNs)) {
            if (calm) post.keep(DISSOLVE_CALM)   // (the still picture stands for as long as steps are tried behind it, and goes softly over into what comes out of it)
            if (sweeping) sweep.clear()   // (what was measured was another picture)
            LoadLog.load(LoadLog.Load.TARGET) { pp.lite = auto.step.lite; post.setMsaa(if (pp.lite >= 4) 1 else 2); post.setScale(tuner.scale) }
            if (engine.settings.runLog) engine.runLog.line("  AUTO ${if (unseen) "takarásban" else if (engine.playing) "menet közben" else "futások között"}: $before -> ${autoState()}; képköz most ${"%.1f".format(java.util.Locale.US, real * 1000)} ms; ${phoneState()}${if (auto.why.isEmpty()) "" else "; ${auto.why}"}")
        }
        post.held = calm && auto.curious; dueNs = beat.stands; tuner.keep(real); PerfStatus.say(auto)
        val even = pace.step(real); val dt = if (heard != 0L) real else even   // the screen's even beat, not the clock's jitter (gl/FramePace.kt)
        // (while the film still covers what is being loaded, the game's time waits: it begins with the first picture that is seen of it)
        engine.frame(if (covering) COVERED_DT else dt, dt, covering || landing); post.haze = engine.haze.now.toFloat(); val mid = System.nanoTime()
        if (!filmed) engine.stageAhead?.let { course.ahead(it, 700_000L) }
        notWorld = covering || landing; if (film(dt)) { notWorld = true; measureEnd(0) } else { val drawFrom = System.nanoTime(); if (!covering && !landing) measureBegin(); draw(if (covering) COVERED_DT else dt); measureEnd(System.nanoTime() - drawFrom); if (covering) cover(dt, System.nanoTime() - mid) else if (landing) land(dt, System.nanoTime() - mid) }
        val end = System.nanoTime(); LoadLog.work(mid - begun, end - mid); ownNs = android.os.Debug.threadCpuTimeNanos() - ownFrom
        if (engine.settings.runLog && engine.playing && !covering && !landing && !notWorld) {
            if (sweeping) sweep.frame(sweepTag, real * 1000, (end - begun) / 1e6)
            else paceStats.add(real * 1000, dueNs / 1e6, (mid - begun) / 1e6, (end - mid) / 1e6)
        }
        reportWork(end - begun, beat.stands)
    }

    // ---- the CPU hint (Android 12+: ADPF) -------------------------------------------------------
    // The system is told how long a frame may take and how long it took, so it raises the clocks before a frame is late
    // rather than after (fewer sudden slow frames, less heat from over-clocking). It changes nothing on screen (4.0.9).
    private var hint: Any? = null   // (PerformanceHintManager.Session, kept as Any: the class exists from Android 12 only)

    private val pace = FramePace()
    private var notWorld = false

    // ---- what the passes cost (only while the run log is on) ------------------------------------
    private val gpu = GpuTimer(); private val gpuReport = FrameReport(); private var gpuLabel = ""
    private var cpuDrawNs = 0L; private var lightsNs = 0L; private var cpuFrames = 0

    // ---- where the time goes (only while the run log is on) -------------------------------------
    private val sweep = CostSweep(); private val paceStats = PaceStats()
    private var cut = CostSweep.Cut.NONE; private var sweeping = false; private var sweepTag = -1; private var toldPhone = false

    /** Which part of the picture is off in this frame (the cost sweep), with the target changed to match. */
    private fun sweepStep(dt: Double, on: Boolean) {
        sweeping = on
        var round = false
        if (on) round = sweep.step(dt) else sweep.pause()
        val next = if (on) sweep.cut else CostSweep.Cut.NONE
        sweepTag = if (on) sweep.tag else -1
        if (next != cut) {
            cut = next
            post.noPanelShadow = cut == CostSweep.Cut.GLASS
            post.setMsaa(if (cut == CostSweep.Cut.MSAA || pp.lite >= 4) 1 else 2)
            post.setScale(tuner.scale * if (cut == CostSweep.Cut.SMALL) .7f else 1f)
        }
        if (round) sweepTell()
    }

    private fun sweepTell() {
        if (sweep.empty) return
        for (line in sweep.lines(gpuLabel)) engine.runLog.line(line)
        engine.runLog.flush()
    }

    /** The phone as it is now: heat slows a chip down, and a slow chip looks like a dear picture. */
    private fun phoneState(): String {
        val heat = if (android.os.Build.VERSION.SDK_INT >= 29) (context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).currentThermalStatus else -1
        val battery = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val warm = (battery?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, -10) ?: -10) / 10.0
        return "hőállapot $heat (0 = rendben), akkumulátor $warm °C"
    }

    private fun autoState() = "lite ${tuner.auto.step.lite}, kép ${(post.screenW * tuner.scale).toInt()}x${(post.screenH * tuner.scale).toInt()} (${"%.2f".format(java.util.Locale.US, tuner.auto.step.density)} képpont/dp), ${tuner.auto.rate} fps, ${if (post.woven) "több képből összerakva" else "képenként"} ${post.screenW}x${post.screenH} pontra"

    private fun measureBegin() {
        if (!engine.settings.runLog || !engine.playing) return
        val label = (if (onCourse) "VERSENY" else "ERDŐ") + " " + appliedQuality
        if (label != gpuLabel) { measureTell(); sweepTell(); sweep.clear(); gpuLabel = label
            engine.runLog.line("  KÖLTSÉGMÉRÉS $label: ${CostSweep.PLAIN.toInt()} mp normál futás, majd ${CostSweep.ROUND.toInt()} mp kikapcsolgatás, felváltva") }
        if (!toldPhone) {
            toldPhone = true
            engine.runLog.line("  TELEFON: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.SDK_INT}, GPU ${GL.glGetString(GL.GL_RENDERER)}, kijelző ${context.resources.displayMetrics.widthPixels}x${context.resources.displayMetrics.heightPixels}, sűrűség ${context.resources.displayMetrics.density}, rajzfelület ${post.screenW}x${post.screenH}${if (tuner.modest) " (közepes GPU)" else ""}")
        }
        gpu.begin(beat.target / 1e6, (tuner.auto.step.density / tuner.auto.steps[0].density).toDouble(), pp.lite,   // (scale 1: the full picture)
            if (sweeping) sweepTag else GpuTimer.NOT_SWEEPING)
        gpu.mark(FrameReport.Pass.SCENE)
    }

    private fun measureEnd(drawNs: Long) {
        gpu.end()
        if (engine.settings.runLog && engine.playing && gpu.supported) { cpuDrawNs += drawNs; cpuFrames++ }
        gpu.collect(gpuReport, sweep)
        // at the end (or a pause) of a run, and every half minute or so in a long one
        if (!engine.playing && (cpuFrames > 0 || paceStats.frames > 0) || gpuReport.frames >= 1800 || paceStats.frames >= 1800) { measureTell(); if (!engine.playing) sweepTell() }
    }

    private fun measureTell() {
        val onTime = paceStats.onTime
        if (paceStats.frames > 0) {
            engine.runLog.line("  ÁLLAPOT $gpuLabel: ${autoState()}; ${phoneState()}")
            engine.runLog.line(paceStats.line())
            engine.runLog.line("    fokok 60 képnél (a megnyitás óta): ${tuner.auto.told()}")
            engine.runLog.flush()
        }
        paceStats.clear()
        if (gpuReport.frames > 0) {
            val n = max(cpuFrames, 1)
            for (line in gpuReport.lines(gpuLabel, cpuDrawNs / 1e6 / n, lightsNs / 1e6 / n, onTime)) engine.runLog.line(line)
            engine.runLog.flush()
        }
        gpuReport.clear(); gpu.forget(); cpuDrawNs = 0; lightsNs = 0; cpuFrames = 0
    }

    private fun startHint() {
        if (Build.VERSION.SDK_INT < 31) return
        try { HintApi31.close(hint) } catch (_: Throwable) { }
        hint = try { HintApi31.open(context, FRAME_NS) } catch (_: Throwable) { null }
    }

    private fun reportWork(ns: Long, target: Long) {
        val h = hint ?: return
        if (Build.VERSION.SDK_INT < 31) return
        try { HintApi31.report(h, ns.coerceAtLeast(1L), target) } catch (_: Throwable) { hint = null }
    }

    // ---- uniform helpers ----
    private fun loc(p: Int, name: String): Int {
        val m = locs.get(p) ?: HashMap<String, Int>().also { locs.put(p, it) }
        return m.getOrPut(name) { GL.glGetUniformLocation(p, name) }   // no per-call string building (it ran hundreds of times a frame)
    }
    // (a program made for one material has few of them: what it has not costs no call)
    private fun u3(p: Int, n: String, c: FloatArray) = u3(p, n, c[0], c[1], c[2])
    private fun u3(p: Int, n: String, x: Float, y: Float, z: Float) { val l = loc(p, n); if (l >= 0) GL.glUniform3f(l, x, y, z) }
    private fun u1(p: Int, n: String, v: Float) { val l = loc(p, n); if (l >= 0) GL.glUniform1f(l, v) }

    private fun bindMaps(color: Int, normal: Int, rough: Int) {
        GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GL.GL_TEXTURE_2D, color)
        GL.glActiveTexture(GL.GL_TEXTURE1); GL.glBindTexture(GL.GL_TEXTURE_2D, normal)
        GL.glActiveTexture(GL.GL_TEXTURE2); GL.glBindTexture(GL.GL_TEXTURE_2D, rough)
        GL.glActiveTexture(GL.GL_TEXTURE0)
    }

    private fun material(
        p: Int, color: FloatArray, emissive: FloatArray? = null, ek: Float = 0f, alpha: Float = 1f, mode: Int = 0,
        rough: Float = .9f, maps: Boolean = false, ns: Float = 1f, uvx: Float = 1f, uvy: Float = 1f, fogOn: Float = 1f,
        metal: Float = 0f, solid: Boolean = alpha == 1f && mode != 1,   // (solid: nothing is seen through it; where the pictures are woven its alpha is 0: gl/Weaver.kt)
    ) {
        u3(p, "uColor", color)
        if (emissive != null) u3(p, "uEmissive", emissive[0] * ek, emissive[1] * ek, emissive[2] * ek) else u3(p, "uEmissive", 0f, 0f, 0f)
        u1(p, "uAlpha", if (!solid || !Stray.on) alpha else if (mode == 4 || mode == 5) Stray.TREE else 0f); u1(p, "uMaps", if (maps) 1f else 0f); u1(p, "uRough", rough); u1(p, "uNormalScale", ns)
        GL.glUniform2f(loc(p, "uUvScale"), uvx, uvy); GL.glUniform1i(loc(p, "uMode"), mode); u1(p, "uFogOn", fogOn); u1(p, "uMetal", metal)
    }

    // ---- building props from the engine's world ----
    /** So long (ns) a frame may take over the trees of a new window. */
    private val GATHER_NS = 500_000L
    /**
     * The trees of a new window (every six metres on foot) as they are drawn, and the ring round it that only casts shadows. It is done a little a frame ([GATHER_NS]): what is new stands at the
     * window's edge, in the fog, so it does not matter that it comes some frames later. Only a cut (a start, a jump) is done at once. (Until 5.9.3 the frame of every step did all of it: four times the
     * work of the others, a hitch three times a second on a slow phone.)
     */
    private inner class Gathering(val version: Int, val trees: List<Tree>, val roof: List<Tree>, val cx: Int, val cz: Int) {
        val next = ArrayList<Prop>(trees.size + 16); val ring = ArrayList<Prop>(256); var i = 0; var j = 0; val keep = levelOf(engine.sim.difficulty).treeGap
        val free = engine.sim.mode == GameMode.FREEROAM; val secrets = engine.secrets; val gates = engine.gates; val dayGates = engine.dayGates; val holes = if (free) holesAround(engine.sim.x, engine.sim.z) else emptyList()
        // In Freeroam the engine clears trees around secrets, gates and black holes; the ring gets the same clearing, so no shadow is cast by a tree that is not there.
        fun open(x: Double, z: Double) = !free || (secrets.all { hypot(x - it.x, z - it.z) > SECRET_CLEARING } && gates.all { hypot(x - it.x, z - it.z) > GATE_CLEARING } && dayGates.all { hypot(x - it.x, z - it.z) > DAYGATE_CLEARING } && holes.all { hypot(x - it.x, z - it.z) > HOLE_CLEARING })
        /** Goes on until [until] (ns); true: all is done. */
        fun go(until: Long): Boolean {
            val all = trees.size + roof.size
            while (i < all) { val t = if (i < trees.size) trees[i] else roof[i - trees.size]; next += propOf(t); i++; if (i and 7 == 0 && System.nanoTime() > until) return false }   // (the roof's: on the hill over the cave he is in, seen from its mouth, never run into)
            if (onCourse) return true   // (a course's own trees are all in the window)
            // The shadow ring: the very same deterministic trees the forest has beyond the playable window, around the window's own lattice centre.
            val side = 2 * SHADOW_RADIUS + 1
            while (j < side * side) {
                val a = j / side - SHADOW_RADIUS; val b = j % side - SHADOW_RADIUS; j++; if (a in -RADIUS..RADIUS && b in -RADIUS..RADIUS) continue
                val t = treeOfCell(cx + a, cz + b, keep); if (t != null && !t.isBare && !t.isSunk && t.offLava && open(t.x, t.z)) ring += propOf(t); if (j and 15 == 0 && System.nanoTime() > until) return false
            }
            return true
        }
    }
    private var gathering: Gathering? = null; private var propsX = 0; private var propsZ = 0; private var propsCourse = false
    /** What is drawn of a tree, made once; beyond the patch's edge its ground is only nearly known, so there it is made again until it is. */
    private fun propOf(t: Tree): Prop = t.prop as Prop? ?: treeProp(t).also { val g = Footing.patch; if (g == null || g.terrain.inside(t.x, t.z)) t.prop = it }

    private val warm = Warm()
    private fun gatherProps() {
        val e = engine; val g = gathering
        if (builtVersion == e.worldVersion) return
        val cut = builtVersion < 0 || onCourse != propsCourse || abs(e.worldCx - propsX) > 7 || abs(e.worldCz - propsZ) > 7 || Gallery.active && !e.galleryGoes
        val job = if (g != null && (g.version == e.worldVersion || !cut)) g else Gathering(e.worldVersion, e.sim.trees, e.roofTrees, e.worldCx, e.worldCz)
        gathering = job
        if (!LoadLog.load(LoadLog.Load.TREES) { job.go(if (cut) Long.MAX_VALUE else System.nanoTime() + GATHER_NS) }) return
        gathering = null; builtVersion = job.version; propsX = job.cx; propsZ = job.cz; propsCourse = onCourse; props = job.next; shadowRing = job.ring
        treeN = job.trees.size
        if (treeX.size < treeN) {
            treeX = FloatArray(treeN + 64); treeZ = FloatArray(treeN + 64); treeR = FloatArray(treeN + 64)
            treeGoneAt = DoubleArray(treeN + 64) { Double.POSITIVE_INFINITY }; treeIds = Array(treeN + 64) { "" }
        }
        clearedSeen = -1   // new props and a new tree list: the cleared state is copied over again (syncCleared)
        for (i in 0 until treeN) { val t = job.trees[i]; treeIds[i] = t.id; treeX[i] = t.x.toFloat(); treeZ[i] = t.z.toFloat(); treeR[i] = job.next[i].girth }
    }
    private fun girth(t: Tree): Float { val species = min(2, floor(hash(floor(t.x).toInt(), floor(t.z).toInt(), 200) * 3).toInt()); return (.42 * TREE_GIRTH_R[species] * t.scale + .08).toFloat() }

    private fun treeProp(tree: Tree): Prop {
        // One body instance (trunk + roots + branches), one canopy instance and one contact-shadow instance.
        // Three deterministic species batches share geometry; only these three transforms are streamed per tree.
        val m = FloatArray(TREE_PARTS * 16); val species = TreeStand.species(tree.x, tree.z); val shape = TreeStand.shape(tree.x, tree.z)
        if (onCourse) TreeStand.compose(m, 0, tree.x, tree.z, tree.scale) { x, z -> groundHeight(x, z) }
        else if (tree.stone()) {
            val pillar = tree.id[0] == 'p'; val high = if (pillar) Footing.roof(tree.x, tree.z) + 1.5 else 1.9 + 4.6 * hash(floor(tree.x).toInt(), floor(tree.z).toInt(), 320).pow(1.6) * tree.scale + tree.scale
            TreeStand.composeStone(m, tree.x, tree.z, tree.scale, high) { x, z -> treeGround(x, z, pillar) }
            m[3] = TreeStand.mark(com.woodlandweave.run.world.Wilds.kind(tree.x, tree.z), tree.x, tree.z)   // (whose signs it has: gl/Signs.kt; Shaders.placeVertex takes it out again)
            return Prop(tree.id, tree.x, tree.z, intArrayOf(if (pillar) K_PILLAR else if (shape < 2) K_STONE else K_STONE_1, K_SHADOW), m, (tree.outline.first - PLAYER_COLLISION_RADIUS).toFloat())   // (as wide as it is: taken for a trunk it threw its shadow on itself, and the lamp did not light it, 6.0.3)
        }
        else TreeStand.composeWood(m, tree.x, tree.z, tree.scale) { x, z -> treeGround(x, z, false) }
        return Prop(tree.id, tree.x, tree.z, intArrayOf(bodyKind(species, shape), K_SHADOW, CROWN_KINDS[species]), m, girth(tree)).also { p -> val b = FloatBuffer.allocate(TreeCards.FLOATS); TreeCards.put(b, m, 0, species, shape, TreeCards.side(tree.x, tree.z)); p.card = b.array() }
    }

    // ---- the frame ----
    /**
     * The day cycle's look at position [c] (0 night, .25 dawn, .5 day, .75 dusk): dayLevel, fog, sky, ground colour, hemisphere light, fog
     * start and the key light. Called for the world the runner is in, and again for the other world the day gate's hole shows.
     */
    private fun wrapCycle(c: Double) = ((c % 1.0) + 1.0) % 1.0

    /**
     * [c] moved towards Survive's own time by [nightK]. Its night is midnight: from late morning on forwards (the sun sets in the west),
     * before that back the short way. Its [day] (after a day gate) is the set time when that is bright, otherwise noon.
     */
    private fun atSurviveTime(c: Double, base: Double, day: Boolean): Double {
        val k = nightK * nightK * (3.0 - 2.0 * nightK)
        val d = if (!day) (if (c >= .4) 1.0 - c else -c)
        else ((if (cos(2.0 * PI * base) < -.5) base else .5) - c).let { it - Math.rint(it) }
        return wrapCycle(c + d * k)
    }

    private fun computeSky(c: Double) {
        dayLevel = .5 - .5 * cos(2.0 * PI * c)   // 0 at night, .5 at dawn and dusk, 1 at day
        val k = dayLevel.toFloat()
        // Twilight weight: 0 at full night / full day, 1 half way (dawn or dusk).
        val dusk = (1f - kotlin.math.abs(2f * k - 1f)).coerceIn(0f, 1f)
        val tw = ((dusk - .2f) / .6f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        val warmSky = floatArrayOf(1.00f, 0.17f, 0.34f)
        val warmFog = floatArrayOf(0.46f, 0.06f, 0.24f)

        // TWO lights, each with its own arc and its own on/off window (see SkyLight.kt):
        //  - the SUN shines from sunrise (cycle .25) to sunset (.75) and is OFF at night,
        //  - the MOON shines from moonrise (just before the sun has set) to moonset (just after the sun has risen) and is OFF by day.
        // Each one rises in the EAST (right), climbs to its own highest point straight ahead (NORTH) and sets in the WEST (left),
        // low -> high -> low, always in front of the runner. Nothing slides between the two: one switches off as the other switches on,
        // so no single light has to swing from one side to the other. Heights and intensities are set per light in SkyLights.
        // Only one directional light feeds the shadow map and the beams, the one that is stronger right now; the overlap is so short
        // and both are faded to almost nothing at the horizon, so the hand-over is not visible.
        // No sway, drift or pulsing: the angle depends on the time of day only (the Napszak slider / the clock), so while running
        // the beams and light pools stay exactly where they are (the canopy openings, SUN_GAP_FN, are fixed in the world).
        val sunTh = SkyLights.SUN.progress(c); val moonTh = SkyLights.MOON.progress(c)
        val sunE = if (sunTh >= 0) SkyLights.SUN.intensity(sunTh) * SkyLights.SUN.weight(sunTh) else 0f
        val moonE = if (moonTh >= 0) SkyLights.MOON.intensity(moonTh) * SkyLights.MOON.weight(moonTh) else 0f
        val sunKey = (sunTh >= 0 && sunE >= moonE) || moonTh < 0
        val keyTh = if (sunKey) sunTh else moonTh
        val keyLight = if (sunKey) SkyLights.SUN else SkyLights.MOON
        if (keyTh >= 0) keyLight.direction(keyTh, moonDirV)
        moonCol = if (sunKey) {
            // Warm gold / rose near the horizon, white-warm at the highest point.
            val horizon = 1.0 - sin(PI * keyTh)
            val warm = horizon.let { x -> val c = ((x - .5) / .5).coerceIn(0.0, 1.0); c * c * (3 - 2 * c) }.toFloat() * .85f
            Palette.mix(Palette.sunDay, if (keyTh < .5) Palette.sunDawn else Palette.sunDusk, warm)
        } else Palette.moon
        moonI = maxOf(sunE, moonE)   // 0 only if both lights are off (never happens: the windows overlap)

        // The day's base colours are dark and greyish: the sun itself does the lighting.
        // Past dawn the day brightens further (dl = 0 at dawn/dusk, so the twilight look is untouched).
        val dl0 = ((k - .5f) * 2f).coerceIn(0f, 1f)
        val dl = dl0 * dl0 * (3f - 2f * dl0)
        fog = Palette.mix(Palette.mix(Palette.mix(Palette.fog, Palette.dayFog, k), warmFog, tw * .22f), Palette.dayFogLight, dl)
        sky = Palette.mix(Palette.mix(Palette.mix(Palette.moon, Palette.daySky, k), warmSky, tw * .30f), Palette.daySkyLight, dl)
        // Richer atmospheric hues, while reducing the ambient veil that used to flatten contrast.
        fun saturate(c: FloatArray, amount: Float): FloatArray {
            val l = .2126f * c[0] + .7152f * c[1] + .0722f * c[2]
            return FloatArray(3) { l + (c[it] - l) * amount }
        }
        fog = saturate(fog, 1.38f)
        sky = saturate(sky, 1.42f)
        // Deepen the atmospheric veil: richer hues, lower luminance, less milky daylight.
        fog = floatArrayOf(fog[0] * .80f, fog[1] * .78f, fog[2] * .82f)
        sky = floatArrayOf(sky[0] * .88f, sky[1] * .86f, sky[2] * .92f)
        if (xmas) { fog = Palette.mix(fog, Palette.xmasFog, .32f); sky = Palette.mix(sky, Palette.xmasSky, .28f) }
        groundC = Palette.mix(fog, Palette.pursuer, red * .55f)
        // Ambient fill prevents crushed shadows without flattening the directional sunlight.
        hemi = .48f + k * .19f + tw * .26f +   // (twilight: the low sun and moon are both weak then, the sky itself has to show the way)
            dl * .08f + red * 1.4f
        // Fog starts later by day, so the distant lights stay readable.
        fogNear = 8f + k * 3.5f + Gallery.fogPush   // (the element viewer: the fog starts behind the element, see Gallery.fogPush)
    }

    /** How long the glass panels have been exactly where they are (they are the one thing the UI animates behind the 3D picture). */
    private fun trackGlass(dt: Double) {
        var same = true
        for (slot in 0 until GlassState.SLOTS) {
            val p = engine.glass.get(slot)
            val k = slot * 5
            val a = p?.left ?: -1f; val b = p?.top ?: -1f; val c = p?.right ?: -1f; val d = p?.bottom ?: -1f; val f = p?.alpha ?: -1f
            if (glassSig[k] != a || glassSig[k + 1] != b || glassSig[k + 2] != c || glassSig[k + 3] != d || glassSig[k + 4] != f) {
                same = false
                glassSig[k] = a; glassSig[k + 1] = b; glassSig[k + 2] = c; glassSig[k + 3] = d; glassSig[k + 4] = f
            }
        }
        glassStill = if (same) glassStill + dt else 0.0
    }

    private val cuts = CutWatch(); private var cutSeen = 0; private var portalSeen = 0
    // ---- the menu's films (gl/ClipPlayer.kt, 7.8.0) ----
    val clips = ClipPlayer(context)
    init { runCatching { com.woodlandweave.run.world.MapPaint.store = java.io.File(context.cacheDir, "map-" + context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime) } }
    private var filmTime = 0.0; private var filmGoes = false; private var stillFor = 0.0; private var quietN = 0
    /** The film is still in front of a world that has just been asked for (a run, a race, a replay), until that is all there: so long (s) already, and so many quick pictures in a row. */
    private var covering = false; private var coveredFor = 0.0; private var coveredN = 0; private var quick = 0
    /** All of it is there, behind the film: now the pictures tell what the phone can do ([unseen]: and nobody sees how they come). And how long (ns) this thread itself was at work on the last one. */
    private var covered = false; private var coveredAt = 0.0; private var unseen = false; private var ownNs = 0L
    /** The menu's picture, if it is a film. False: the game is to be drawn. */
    private fun film(dt: Double): Boolean {
        if (clips.failed && engine.films) { engine.noFilms(); clips.want(null) }
        val name = engine.menuClip
        engine.map?.let { m -> if (!m.live) { covering = false; return mapped(m, dt) } }
        if (name == null) {
            // from the map down to the place itself: the map stays in front till the place is all there (as the film does before a run)
            if (mapping) { mapping = false; if (engine.map != null) { landing = true; coveredFor = 0.0; coveredN = 0; quick = 0 } else unmap(DISSOLVE_MAP) }
            if (landing && engine.map == null) unmap(DISSOLVE_MAP)
            if (engine.map == null && !landing && atlas.tex != 0) atlas.rest()   // (the run has begun on the ground: the map's memory is wanted elsewhere)
            if (covering) return false
            // (with friends the clock runs on: nothing covers it then)
            if (post.filming) { if (clips.showing && !engine.netRace && !clips.failed) { covering = true; covered = false; coveredFor = 0.0; coveredN = 0; quick = 0 } else { post.keep(DISSOLVE_CALM); clips.want(null); if (engine.wakes) { engine.haze.set(); post.haze = 1f } } }
            return false
        }
        if (covering) covering = false   // (he has gone back meanwhile)
        if (mapping || landing || atlas.tex != 0) unmap(DISSOLVE_CALM)
        // what the game needs in any case is made ready before the first film is there: no start has to wait for it
        val wantQ = Quality.values()[minOf(engine.settings.quality.ordinal, qualityCap.ordinal)]; if (appliedQuality != wantQ) applyQuality(wantQ)
        trackGlass(dt); filmTime += dt; if (clips.tex == 0) clips.size(post.screenW, post.screenH)
        if (!post.filming) post.into(clips.fbo, clips.w, clips.h)
        clips.want(name); if (clips.arrived()) { post.keep(DISSOLVE_CALM); engine.clipOn(name) }
        // Right after the app has opened the film stands still on its first picture, a second and a half at the most: in that time the heavy things are done that would make it jump (a program's first draw takes a
        // tenth of a second on some phones; the soils are a megabyte each). What is left after that comes in small pieces (8.0.1).
        val still = !filmGoes && clips.showing; if (still) stillFor += dt; if (still && (warm.done && worn != null && cards.ready && course.soilsThere || stillFor > STILL)) filmGoes = true
        clips.draw(if (filmGoes) dt else 0.0); val from = System.nanoTime(); quietN++
        fun left() = System.nanoTime() - from < (if (filmGoes) 2_000_000L else 24_000_000L)
        if (!warm.done && (!filmGoes || quietN % 24 == 0)) { post.bind(); do warm.step() while (!filmGoes && !warm.done && left()) }
        while (left() && dress(if (filmGoes) 1 shl 17 else 1 shl 22, false)) if (filmGoes) break
        if (left() && coming == null) worn?.let { paintCards(it, false) }
        if (left()) course.soilsAhead(if (filmGoes) 1 shl 17 else 1 shl 21)
        if (left()) engine.aheadWorld?.let { w -> if (engine.courseUp !== w && course.ahead(w, if (filmGoes) 2_000_000L else 6_000_000L)) engine.courseUp = w }
        val ok = post.film(clips.tex, clips.w, clips.h, engine.glass, dt, filmTime); if (!ok) engine.noFilms()
        return ok
    }
    /** The world's map (gl/MapRenderer.kt), as long as the eye is over the land; the film before it stands till it is worked out. */
    private val atlas = MapRenderer(); private var mapping = false; private var landing = false
    private fun mapped(m: WorldMap, dt: Double): Boolean {
        trackGlass(dt); filmTime += dt; val p = engine.mapPaint; m.aspect = aspectRatio.toDouble()
        val wantQ = Quality.values()[minOf(engine.settings.quality.ordinal, qualityCap.ordinal)]; if (appliedQuality != wantQ) applyQuality(wantQ)
        if (p == null) { if (clips.tex == 0) clips.size(post.screenW, post.screenH); if (!post.filming) post.into(clips.fbo, clips.w, clips.h); clips.draw(dt); return post.film(clips.tex, clips.w, clips.h, engine.glass, dt, filmTime) }
        if (!mapping) { mapping = true; post.keep(DISSOLVE_MAP); clips.want(null) }
        landing = false; if (!charted(m, p)) { engine.closeMap(); return false }
        return post.film(atlas.tex, atlas.w, atlas.h, engine.glass, dt, filmTime)
    }
    /** Away with the map, softly. Its last picture is kept first: it is read once more for that. */
    private fun unmap(seconds: Double) { mapping = false; landing = false; post.keep(seconds); atlas.rest() }
    private fun charted(m: WorldMap, p: com.woodlandweave.run.world.MapPaint) = atlas.draw(m, p, post.screenW, post.screenH, levelOf(engine.sim.difficulty).treeGap, engine.mapMark, Palette.linear(com.woodlandweave.run.ui.OrbChoice.PALE))
    /** The map once more over the place that was drawn just now ([took] ns), or softly over into it. */
    private fun land(dt: Double, took: Long) {
        val m = engine.map; val p = engine.mapPaint; coveredFor += dt; coveredN++; quick = if (took < COVER_QUICK) quick + 1 else 0
        val shown = m != null && p != null && charted(m, p) && post.film(atlas.tex, atlas.w, atlas.h, engine.glass, dt, filmTime)
        if (!shown || coveredN > 6 && quick >= 3 && gathering == null || coveredFor > 1.5) { landing = false; if (shown) post.keep(DISSOLVE_MAP) }
    }
    /** The film once more, over what was drawn just now ([took] ns); or, when all of it is there, softly over into the game. On the very first run it also finds out what the phone can do (gl/AutoTune.kt). */
    private fun cover(dt: Double, took: Long) {
        coveredFor += dt; coveredN++; quick = if (took < COVER_QUICK) quick + 1 else 0; filmTime += dt; trackGlass(dt)
        if (gathering == null && coveredN >= COVER_LEAST && quick >= 4 && !cards.busy && !covered) { covered = true; coveredAt = coveredFor; tuner.auto.ready() }
        val there = covered && quick >= 4 && !tuner.auto.learning && !(unseen && tuner.auto.curious) && (engine.haze.full || !engine.wakes)   // (the film is in the haze by then: he sees it blur, not change)
        clips.draw(dt); post.film(clips.tex, clips.w, clips.h, engine.glass, dt, filmTime)
        if (there || coveredFor > (if (tuner.auto.learning || unseen && tuner.auto.looking) COVER_LEARN else COVER_MOST)) { covering = false; post.keep(DISSOLVE_CALM); clips.want(null); tuner.auto.pardon(.6) }
    }

    private fun draw(dt: Double) {
        frameDt = dt
        val e = engine; val s = e.sim; val cam = e.camera
        trackGlass(dt)
        pp.idle = idleCap && !e.showing; pp.dt = dt
        // (before anything of this frame is drawn: the last picture goes softly over into it where the eye was put somewhere else)
        val jumped = cuts.seen(cam.ex, cam.ey, cam.ez, cam.tx, cam.ty, cam.tz, if (onCourse) 1 + RaceTrack.scene else 0, dt); val ownWay = s.warp >= 0 || s.warpOut >= 0 || s.holeIn >= 0 || s.dive >= 0 || s.portalN != portalSeen
        portalSeen = s.portalN; if (jumped) swapAtOnce = true
        // (in the gallery only another element is another place: however fast a finger turns the camera, it is one look round, 6.7.0)
        if (jumped && !ownWay && !Gallery.active || e.cutAsked != cutSeen) { post.keep(e.dissolve); if (e.showing) tuner.auto.pardon(.6) }
        val cutHere = e.cutAsked != cutSeen || jumped && !Gallery.active; cutSeen = e.cutAsked
        while (worn == null) dress(Int.MAX_VALUE, true)   // (without any look there is nothing to draw: a course asks for its ground as soon as it is shown)
        // a course that comes: a little of it a frame, so nobody notices (gl/CourseRenderer.Kit)
        e.aheadWorld?.let { w -> if (e.courseUp !== w && course.ahead(w, if (e.playing) 900_000L else 5_000_000L)) e.courseUp = w }
        course.soilsAhead(if (e.playing) 1 shl 16 else 1 shl 20)
        if (onCourse) course.show(RaceTrack.world) else Footing.patch?.let { p -> wilds.show(p, cam.ex, cam.ez); feelLand(cam, dt); Footing.arriving?.let { if (!Footing.onGpu && LoadLog.load(LoadLog.Load.GROUND) { course.ahead(it.terrain) }) Footing.onGpu = true } }
        gatherProps()
        syncCleared(s)
        animT += dt
        xmas = Gallery.item?.xmas == true || Christmas.on(e.settings.christmas)   // the element viewer too: the elements as they look in the game when it is on (set, or 24-31 December)
        val tune = e.settings.fx.let { when (cut) {
            CostSweep.Cut.BLOOM -> it.copy(bloom = 0f); CostSweep.Cut.SHAFTS -> it.copy(shafts = 0f); CostSweep.Cut.DOF -> it.copy(dof = 0f)
            CostSweep.Cut.MOTION -> it.copy(motion = 0f); CostSweep.Cut.SHADOWS -> it.copy(shadows = 0f); else -> it
        } }
        pp.tune = tune
        pp.sharpen = feat.sharpen * tune.sharp
        fogFar = (fogReach() * feat.fogFarScale).toFloat() + 1f + Gallery.fogPush
        shadowActive = shadow != null && feat.shadows && tune.shadows > 0.01f
        if (post.depthFailed && qualityCap.ordinal > Quality.MEDIUM.ordinal) qualityCap = Quality.MEDIUM
        val wantQ = Quality.values()[minOf(e.settings.quality.ordinal, qualityCap.ordinal)]
        if (appliedQuality != wantQ && appliedQuality != null && !e.playing) post.keep(DISSOLVE_SHOT)
        if (appliedQuality != wantQ) LoadLog.load(LoadLog.Load.SHADER) { applyQuality(wantQ) }
        // Another look he wants comes up aside. And the far trees, for the phone and the place as they are now.
        if (worn?.real != e.settings.lifeLike || coming != null) dress(if (e.playing) 1 shl 16 else 3 shl 20, false)
        if (coming == null || paintOf !== coming) paintCards(worn!!, !cards.ready)

        // The day gate's sky program and second target are made here, once, before the first gate comes near: compiling and allocating them
        // in the middle of a run would be a hitch.
        if (Visuals.DayGate.ON && skyProg == -1) {
            skyProg = GlUtil.programOrNull(Shaders.PORTAL_SKY_VS, Shaders.PORTAL_SKY_FS)
            portal.resize((post.targetW * Visuals.DayGate.PORTAL_SCALE).toInt(), (post.targetH * Visuals.DayGate.PORTAL_SCALE).toInt(), post.linear)
        }

        // Day cycle: fog, moon light and hemisphere drift towards day colours, and towards blood near the pursuer.
        val hours = clockHours()
        // Each pass through a day gate swaps the time of day for a strongly contrasting one (dark <-> bright, in Auto the opposite hour), and the
        // next pass swaps it back; it glides over about a second.
        val baseCyc = timeOfDayFor(e.settings.mood, ownHour(jumped), hours)
        var dd = (contrastingDay(baseCyc) - baseCyc) % 1.0
        if (dd > .5) dd -= 1.0 else if (dd <= -.5) dd += 1.0
        dayDelta = dd
        val mixGoal = if (s.daySide % 2 == 1) 1.0 else 0.0
        // The time of day switches over in one go, at the moment the world does (the middle of the fall, under the flash): the hole has shown
        // the other time of day all along, so the far side is already like that when it becomes this side. Nothing glides after the crossing.
        dayMix = mixGoal
        val sideChanged = s.daySide != lastDaySide
        lastDaySide = s.daySide
        val target = baseCyc + dayMix * dayDelta
        if (dayCyc < 0 || sideChanged || jumped) dayCyc = wrapCycle(target)
        else {
            // Towards the target the short way round the cycle: from one land's hour into the next one's the sun goes by itself, some ten seconds long; Auto just follows the clock.
            var d = target - dayCyc; d -= Math.rint(d)
            dayCyc = wrapCycle(dayCyc + (d * min(1.0, dt * 2.0)).coerceIn(-dt * HOUR_PACE, dt * HOUR_PACE))
        }
        // Survive starts at night (a day gate there can bring the day): the sun sets and the moon takes its place while the intro runs
        // (and back again on the way out), no cut.
        val nightGoal = if (surviveOn(s) && s.surviveTime >= 0) 1.0 else 0.0
        if (s.pause == PauseState.NONE) {
            val step = dt / (LIGHTS_DIE + DARK_PAUSE)
            nightK = if (nightGoal > nightK) min(nightGoal, nightK + step) else max(nightGoal, nightK - step)
        }
        cyc = atSurviveTime(dayCyc, baseCyc, s.surviveDay)
        red = e.redMix.toFloat()
        computeSky(cyc)
        val k = dayLevel.toFloat()
        // Twilight weight: 0 at full night / full day, 1 half way (dawn or dusk).
        val dusk = (1f - kotlin.math.abs(2f * k - 1f)).coerceIn(0f, 1f)
        val tw = ((dusk - .2f) / .6f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        lampDay = (if (feat.rank >= 1) 1f - .2f * k else 1f) * (if (xmas && real) SNOW_LAMP else 1f)
        // Keep exposure nearly constant across the cycle: the eye should read the changing light, not an artificial brightness pump.
        pp.exposureScale = .96f + .035f * k + .012f * dusk
        // Bloom is reserved for genuinely bright sources; foliage and fog should retain texture.
        pp.bloomScale = .78f - .08f * k + .025f * dusk
        // Volumetric shafts remain visible, but never overpower the forest itself.
        pp.shaftScale = 1.22f - .18f * k + .16f * tw
        red = e.redMix.toFloat(); lights = 1f - e.dieRef.toFloat()
        // A course has its own air, light and reach (its LookSpec), under the same sun and the same hour.
        landAir(k, tw); fill = Air.fill(k, FloatArray(3) { moonCol[it] * moonI }); dayIn = Air.day(k) * (1f - red); if (red > 0f) for (c in 0..2) fill[c] *= 1f - red; panorama(cam, dt)
        hourColours(k, tw, if (e.settings.richColours && cut != CostSweep.Cut.COLOURS) (1f - e.eyeDark.toFloat()) * (1f - red) else 0f)
        if (onCourse) pp.base = 0f
        else { caveHere += (Footing.dark(cam.ex, cam.ez) - caveHere) * min(1.0, dt * 5); pp.shaftScale *= (1.0 - caveHere).toFloat() }   // (no beams in a cave)

        val fovWant = if (onCourse) cam.fov.toFloat() else FOV
        if (abs(fovWant - fovNow) > 0.01f) { fovNow = fovWant; Matrix.perspectiveM(proj, 0, fovWant, aspectRatio, if (onCourse) 0.18f else 0.1f, if (onCourse) FAR_PLANE else 220f) }
        // Camera: lookAt, then the same local pitch / yaw / roll nudges three.js applied.
        Matrix.setLookAtM(view, 0, cam.ex.toFloat(), cam.ey.toFloat(), cam.ez.toFloat(), cam.tx.toFloat(), cam.ty.toFloat(), cam.tz.toFloat(), cam.upX.toFloat(), cam.upY.toFloat(), cam.upZ.toFloat())
        Matrix.setIdentityM(tmp, 0)
        Matrix.rotateM(tmp, 0, Math.toDegrees(-cam.rotZ).toFloat(), 0f, 0f, 1f)
        Matrix.rotateM(tmp, 0, Math.toDegrees(-cam.rotY).toFloat(), 0f, 1f, 0f)
        Matrix.rotateM(tmp, 0, Math.toDegrees(-cam.rotX).toFloat(), 1f, 0f, 0f)
        Matrix.multiplyMM(tmp2, 0, tmp, 0, view, 0)
        System.arraycopy(tmp2, 0, view, 0, 16)
        weaver.shift(pp, proj, lens, post.targetW, post.targetH, post.woven); if (post.woven) weaver.place(pp, view, proj, cam.ex, cam.ey, cam.ez, dt, cutHere || sideChanged)
        // (the trees' sway, as Shaders.WIND_FN has it. On a course nobody knows here how high over its foot a point of a tree is: there they go as the stems do)
        pp.wind[0] = (animT.toFloat()) * 1.25f; pp.wind[1] = if (onCourse || !feat.wind || !e.settings.treeSway || pp.lite >= 4 || cut == CostSweep.Cut.SWAY) 0f else (TREE_SWAY * dt).toFloat()
        pp.eye[0] = cam.ex.toFloat(); pp.eye[1] = (cam.ey - pp.base).toFloat(); pp.eye[2] = cam.ez.toFloat()
        Matrix.multiplyMM(vp, 0, lens, 0, view, 0)

        effectState.aspect = aspectRatio.toDouble()
        effects.update(s, dt, effectState, { holeScreen(it, cam) }, { gateScreen(it, cam) }, if (e.showing) 3 else e.replayShown)
        cf.morphHue = e.stageGlitch.colour.toFloat(); cf.morphApart = e.stageGlitch.apart.toFloat(); effectState.glitch += e.stageGlitch.colour * STAGE_SPLIT
        waveFrom(e, effectState.waveAt); holeRoundOwn(e, effectState)
        hueNow = effectState.hue   // (keepHue: the orbs are drawn with this taken out)

        encode = if (post.linear) 0f else 1f
        // (the pictures' textures as fine as the picture woven of many frames is, not as the one frame)
        fine = if (post.woven) min(1f, post.targetW.toFloat() / post.screenW) else 1f; lodBias = feat.lodBias + FINER * kotlin.math.log2(fine)
        camFwdX = -view[2]; camFwdY = -view[6]; camFwdZ = -view[10]
        System.arraycopy(vp, 0, pp.vp, 0, 16); System.arraycopy(proj, 0, pp.proj, 0, 16)
        Matrix.invertM(pp.invVp, 0, vp, 0)
        pp.camX = cam.ex.toFloat(); pp.camY = cam.ey.toFloat(); pp.camZ = cam.ez.toFloat()
        // Bloom picks up lights, not the day sky: the threshold rises with the brightness of the fog.
        pp.bloomThreshold = max(feat.bloomThreshold, (.2126f * fog[0] + .7152f * fog[1] + .0722f * fog[2]) * 1.45f * (1f - .5f * cf.cave) + .18f)   // (in the dark of a cave the eye is wider open: the mouth glares)
        pp.near = if (onCourse) .18f else .1f; pp.far = if (onCourse) FAR_PLANE else 220f; pp.aspect = aspectRatio
        pp.tanHalf = tan(Math.toRadians(fovNow / 2.0)).toFloat()
        System.arraycopy(moonDirV, 0, pp.moonDir, 0, 3)
        val shaftK = .95f - .10f * k
        pp.moonCol[0] = moonCol[0] * moonI * shaftK; pp.moonCol[1] = moonCol[1] * moonI * shaftK; pp.moonCol[2] = moonCol[2] * moonI * shaftK
        val camSpeed = if (dt > 0) (hypot(cam.ex - lastCamX, cam.ez - lastCamZ) / dt).let { if (it > 140) 0.0 else it } else 0.0   // (a cut is no speed)
        if (onCourse && dt > 0) {   // which way and how fast the eye goes, in space (a cut is no speed)
            val gx = cam.ex - lastCamX; val gy = cam.ey - lastCamY; val gz = cam.ez - lastCamZ; val g = sqrt(gx * gx + gy * gy + gz * gz); val v = g / dt
            if (v < 140) { eyeSpeed += (v - eyeSpeed) * min(1.0, dt * 6.0); if (g > 1e-4) { eyeGo[0] = (gx / g).toFloat(); eyeGo[1] = (gy / g).toFloat(); eyeGo[2] = (gz / g).toFloat() } } else eyeSpeed = 0.0
        }
        lastCamX = cam.ex; lastCamY = cam.ey; lastCamZ = cam.ez
        // Motion blur grows smoothly with the runner's speed (nothing when walking, a light radial smear at a sprint).
        val sp01 = ((camSpeed - 3.0) / 15.0).coerceIn(0.0, 1.0)
        // On a course the way ahead stays sharp: no depth of field; the smear runs outwards from the middle, so it is the edges that fly.
        // While the Action camera makes a scene, the eye's own way round the orb is no rush: what flies is the orb, and that is what the smear and the streaks go by (7.2.0).
        val act = onCourse && e.scene.on; ofOrb += ((if (act) 1.0 else 0.0) - ofOrb) * min(1.0, dt * (if (act) 14.0 else 4.0)); if (!act && ofOrb < .01) ofOrb = 0.0
        val seenSpeed = camSpeed + (s.race.speed * e.scene.pace - camSpeed) * ofOrb
        leadShadow(s, dt)
        val rush = if (onCourse) ((seenSpeed - 22.0) / 26.0).coerceIn(0.0, 1.0) * 1.5 else sp01 * sp01
        pp.motion = (rush * feat.motionBlurMax * pp.tune.motion).toFloat(); pp.dofScale = if (onCourse) 0f else if (real) .5f else 1f; pp.corners = if (onCourse) .66f else .46f

        updateRunner(s, e, dt); if (post.woven) ownPlace(s, e, cam)
        updateLocalLights(s, e, cam)

        // The day gate whose hole is on screen (if any): its other world is rendered below, so the trees behind the camera must stay too.
        val pgate = portalGateFor(s, cam)
        val holePx = pgate?.let { holeBox(it, groundHeight(it.x, it.z), (post.targetW * Visuals.DayGate.PORTAL_SCALE).toInt(), (post.targetH * Visuals.DayGate.PORTAL_SCALE).toInt()) }
        cullBehind = holePx == null
        mirrorInView = holePx != null
        if (holePx != null && pgate != null) {
            Matrix.setIdentityM(cullRefl, 0); cullRefl[5] = -1f; cullRefl[13] = (2 * groundHeight(pgate.x, pgate.z)).toFloat()
            Matrix.multiplyMM(cullM, 0, vp, 0, cullRefl, 0)
            frustumPlanes(cullM, mirrorPlanes)
        }
        // Forest.
        if (!shadowActive) { solidDrawn.valid = false; crownDrawn.valid = false }
        val midX = cam.ex + aheadX; val midZ = cam.ez + aheadZ; val stay = if (onCourse) SHADOW_STAY_COURSE else SHADOW_STAY
        // (Never call this one `wide` again: under that name it hid the question whether the world is drawn at all, and from 7.6.1 to 7.9.0 the running modes had neither their sky nor their lava.)
        // On a course the crowns' map is a wide one, far ahead: the stems are in it too, and it goes on where the other one ends.
        val farMap = onCourse; val farX = cam.ex + aheadX * WIDE_AHEAD / SHADOW_AHEAD; val farZ = cam.ez + aheadZ * WIDE_AHEAD / SHADOW_AHEAD; val farStay = if (farMap) WIDE_STAY else stay
        if (farMap) { val h = groundHeight(farX, farZ); wideY = if (!crownDrawn.valid || abs(h - wideY) > 60) h else wideY + (h - wideY) * min(1.0, dt * 1.5) } else wideY = pp.base + 1.0
        // The two maps are drawn when they are due, and never both in one frame, but for the first time. While the shockwave throws trees over, their shadows go along.
        // (And now and then in any case, and at once in another world: whatever else may have come or gone.)
        val here: Any? = if (onCourse) RaceTrack.world else Footing.patch; if (here !== shadowWorld) { shadowWorld = here; solidDrawn.valid = false; if (onCourse) crownDrawn.valid = false }
        shadowTick++; if (shadowTick % 40 == 0) solidDrawn.valid = false else if (shadowTick % 40 == 20 && !farMap) crownDrawn.valid = false
        val wave = s.elapsed < waveOver; val first = !solidDrawn.valid && !crownDrawn.valid
        val solidOld = solidDrawn.stale(midX, midZ, moonDirV, stay) || wave && shadowTick % 4 == 0; val crownOld = (if (farMap && crownDrawn.valid) wideMade != null || crownDrawn.stale(farX, farZ, moonDirV, farStay, wideY) else crownDrawn.stale(farX, farZ, moonDirV, farStay, wideY)) || wave && shadowTick % 4 == 2
        val solidDue = shadowActive && solidOld && (first || !crownOld || !solidLast)   // (both due, as while the light turns: they take turns)
        val crownDue = shadowActive && crownOld && (first || !solidDue); if (solidDue || crownDue) solidLast = solidDue && !first
        sortTrees(s, cam); if (solidDue || crownDue && !farMap) fillCasters(s, cam)
        if (real && !onCourse && wholeWorld && only[HERBS] != 0) { val lite = pp.lite.coerceIn(0, 4); herbsReach = min(Undergrowth.REACH[lite], fogReach() - 3)
            if (only[FERNS] != 0 && cards.nothing != 0) herbs.paint(lite, herbTex, cards.painter, cards.shrinker, HERB_TONE, cards.nothing)
            herbs.gather(cam.ex, cam.ez, cam.tx - cam.ex, cam.tz - cam.ez, herbsReach, Undergrowth.PART[lite], Undergrowth.NEAR_FERN[lite], herbsAtOnce, e.dayGates.firstOrNull { hypot(it.x - cam.ex, it.z - cam.ez) < herbsReach + 6 }?.let { doubleArrayOf(it.x, it.z, Visuals.GateRing.RADIUS + .5) }, dt, unseen || covering || landing) { x, z, r -> props.any { val dx = it.x - x; val dz = it.z - z; val g = it.girth * 1.25 + r; dx * dx + dz * dz < g * g } }; herbsAtOnce = false }
        val smap = shadow; val cmap = crownMap
        if (smap != null && cmap != null && shadowActive) {
            if (solidDue || crownDue) {
                gpu.mark(FrameReport.Pass.SHADOW)
                shadowPass(if (solidDue) smap else null, if (crownDue) cmap else null, cam, midX, midZ, farX, farZ)
                post.bind()
                gpu.mark(FrameReport.Pass.SCENE)
                GL.glEnable(GL.GL_DEPTH_TEST)
            }
            val my = if (onCourse) cam.ey.toFloat() else pp.base + 1f
            smap.place(0, midX.toFloat(), my, midZ.toFloat(), shadowMid); cmap.place(crownFront, midX.toFloat(), my, midZ.toFloat(), crownShift); cmap.place(crownFront, farX.toFloat(), wideY.toFloat(), farZ.toFloat(), crownMid)
            val ext = feat.shadowExtent; val part = if (farMap) 1f else .5f; val zoom = if (farMap) ext / WIDE else 1f; val deep = if (farMap) 259f / (WIDE_DEEP - 1) else 1f
            crownScale[0] = zoom * part; crownScale[1] = zoom * part; crownScale[2] = deep; crownShift[0] *= part; crownShift[1] *= part; for (k in 0..2) crownShift[k] -= shadowMid[k] * crownScale[k]
            crownShift[2] -= if (farMap) 2.4f / WIDE_DEEP else .002f   // (what stands in the way at least so near a place throws no shade on it: a stem none on itself)
            crownMid[0] *= part; crownMid[1] *= part; crownMid[2] = part * (.5 - (if (farMap) 1.6 else 1.3) * farStay / (2 * (if (farMap) WIDE else ext))).toFloat()   // (1.3: the one map may wait for the other; 1.6: the wide one takes a while to be made)
            shadowMid[2] = (.5 - 1.3 * stay / (2 * ext)).toFloat()
            System.arraycopy(smap.vp[0], 0, pp.lightVp0, 0, 16)
            pp.shadowTex0 = smap.tex[0]
        } else pp.shadowTex0 = 0
        fillInstances(s, cam); castBulbs(s, cam)

        val behindX = sin(s.heading); val behindZ = cos(s.heading)
        val gy = groundHeight(s.x, s.z)
        val lying = s.phase == Phase.FALLING || s.phase == Phase.FALLEN
        val redI = (e.redMix * (if (lying) 140.0 else 95 + s.threat * 90)).toFloat()
        val floodI = (e.redMix * (if (lying) 3.2 else 2.6 + s.threat * 2.2)).toFloat()
        var fdx = (behindX * 50).toFloat(); var fdy = 8f; var fdz = (behindZ * 50).toFloat()
        val fl = sqrt(fdx * fdx + fdy * fdy + fdz * fdz); fdx /= fl; fdy /= fl; fdz /= fl

        var clipOn = 0f; var clipY = 0f   // while the other world is drawn: its part that would come up above the plane is dropped
        var eyeX = cam.ex.toFloat(); eyeY = cam.ey.toFloat(); var eyeZ = cam.ez.toFloat()   // the camera the scene is drawn from (the portal pass changes it)
        fun scene(p: Int) {
            // The runner and opaque world meshes share this material/light uniform set:
            // local orb lights, sky/ground bounce, directional shadows and the day/night palette
            // therefore affect the character as well as nearby scenery.
            GL.glUseProgram(p)
            GL.glUniformMatrix4fv(loc(p, "uVP"), 1, false, vp, 0)
            u3(p, "uCam", eyeX, eyeY, eyeZ)
            u3(p, "uFwd", camFwdX, camFwdY, camFwdZ); u1(p, "uEncode", encode)
            run { val at = loc(p, "uFill"); if (at >= 0) { val open = if (onCourse) 1f else 1f - landShare[0]; GL.glUniform4f(at, fill[0] * open, fill[1] * open, fill[2] * open, dayIn * open) } }
            u1(p, "uTime", animT.toFloat()); u1(p, "uBulbs", if (bulbs.any) POOL_LIGHT else 0f); GL.glUniform1i(loc(p, "uBulbT"), BulbLight.UNIT); u1(p, "uSnow", if (xmas) 1f else if (!onCourse && p != groundProg && p != only[GROUND] && p != wilds.solid) snowHere else 0f); val cold = if (onCourse) RaceTrack.world.spec.look.snow else 1e9; GL.glUniform2f(loc(p, "uSnowUp"), (cold - SNOW_RUN).toFloat(), if (cold < 1e8) (1 / SNOW_RUN).toFloat() else 0f); u1(p, "uBase", pp.base)
            val sm = shadow
            // A sampler2DShadow left on its default unit 0 shares it with the sampler2D uTex: GLES then raises
            // INVALID_OPERATION and drops every draw. Always point it at its own unit, shadows on or off.
            GL.glUniform1i(loc(p, "uShadow0"), 5); GL.glUniform1i(loc(p, "uCrownMap"), Light.CROWN_UNIT)
            // (bound even while the shadows are off, as in the day gate's other world: the effect pass leaves a colour texture on this unit, and a shadow sampler over one is an invalid draw)
            if (sm != null) { GL.glActiveTexture(GL.GL_TEXTURE5); GL.glBindTexture(GL.GL_TEXTURE_2D, sm.tex[0]); GL.glActiveTexture(GL.GL_TEXTURE0 + Light.CROWN_UNIT); GL.glBindTexture(GL.GL_TEXTURE_2D, crownMap!!.tex[crownFront]); GL.glActiveTexture(GL.GL_TEXTURE0) }
            if (sm != null && shadowActive) {
                GL.glUniformMatrix4fv(loc(p, "uLightVP0"), 1, false, sm.vp[0], 0)
                GL.glUniform1f(loc(p, "uShadowTexel"), 1f / sm.res); GL.glUniform3fv(loc(p, "uShadowMid"), 1, shadowMid, 0); GL.glUniform3fv(loc(p, "uCrownMid"), 1, crownMid, 0); GL.glUniform3fv(loc(p, "uCrownScale"), 1, crownScale, 0); GL.glUniform3fv(loc(p, "uCrownShift"), 1, crownShift, 0)
                u1(p, "uShadowOn", 1f); u1(p, "uShadowK", min(1f, pp.tune.shadows))
            } else {
                // A tier without a shadow map still gets the world-fixed canopy light (pools, dim under the foliage): the
                // shader's own gate is uShadowOn. High with its shadows slider at zero keeps everything off, as before.
                u1(p, "uShadowOn", if (feat.shadows) 0f else 1f); u1(p, "uShadowK", min(1f, pp.tune.shadows))
            }
            u3(p, "uFog", fog); u1(p, "uFogNear", fogNear); u1(p, "uFogFar", fogFar); u1(p, "uBare", landShare[Wilds.VOLCANIC])
            u3(p, "uZenith", zenith); u3(p, "uSunGlow", sunGlow(0), sunGlow(1), sunGlow(2)); GL.glUniform4f(loc(p, "uAir"), air[0], air[1], air[2], air[3])
            GL.glUniform3fv(loc(p, "uRidge[0]"), 3, ridge, 0); GL.glUniform1i(loc(p, "uHorizon"), Light.HORIZON_UNIT)
            // Trees are culled beyond FOG_END + 8. They thin out only inside the fully fogged band: from the distance where the fog is
            // full (the dissolve used to start at FOG_END - 6, where the fog is still partial, so its holes showed as dark dots), at
            // least over the last 3 m.
            val fadeEnd = if (onCourse) TREES_WHOLE.toFloat() else (fogReach() + 8).toFloat() + Gallery.fogPush
            // (on a course none of the near ones does: from [swapTo] on they are their cards)
            if (onCourse && cards.ready) GL.glUniform2f(loc(p, "uTreeFade"), 1e5f, 2e5f) else GL.glUniform2f(loc(p, "uTreeFade"), if (onCourse) fadeEnd - 9f else min(fogFar, fadeEnd - 3f), fadeEnd)
            GL.glUniform1f(loc(p, "uRich"), if (engine.settings.richColours && cut != CostSweep.Cut.COLOURS) 1f else 0f)
            if (onCourse) { val lf = course.leaf; GL.glUniform4f(loc(p, "uLeaf"), lf[0], lf[1], lf[2], .22f) } else GL.glUniform4f(loc(p, "uLeaf"), leafCol[0], leafCol[1], leafCol[2], 1f)
            course.hill(loc(p, "uHillAt"), loc(p, "uHill"), loc(p, "uHillK"))
            u3(p, "uSky", sky); u3(p, "uGroundC", groundC); u1(p, "uHemi", hemi)
            u3(p, "uMoonDir", moonDirV[0], moonDirV[1], moonDirV[2])
            u3(p, "uMoon", moonCol[0] * moonI, moonCol[1] * moonI, moonCol[2] * moonI)
            u3(p, "uLampPos", e.lampX.toFloat(), e.lampY.toFloat(), e.lampZ.toFloat()); u3(p, "uLampCol", lampTint); u1(p, "uLampI", e.lampIntensity.toFloat() * lampDay); u1(p, "uLampSoft", feat.lampSoft)
            // Local lights (the nearest pickups) and the trunks that can block them were prepared once for this frame.
            GL.glUniform4fv(loc(p, "uLocalPos[0]"), 4, localLightPositions, 0)
            GL.glUniform4fv(loc(p, "uLocalColor[0]"), 4, localLightColors, 0)
            GL.glUniform4fv(loc(p, "uOcc[0]"), 30, occ, 0)
            u1(p, "uLodBias", lodBias); u1(p, "uStir", pp.stir); u1(p, "uFine", fine)
            u3(p, "uRedPos", (s.x + behindX * 5).toFloat(), (gy + 3.4).toFloat(), (s.z + behindZ * 5).toFloat())
            u3(p, "uRedCol", Palette.pursuer); u1(p, "uRedI", redI)
            u3(p, "uFloodDir", fdx, fdy, fdz)
            u3(p, "uFloodCol", Palette.pursuer[0] * floodI, Palette.pursuer[1] * floodI, Palette.pursuer[2] * floodI)
            u1(p, "uLights", lights); u1(p, "uRed", red); u3(p, "uRedRim", Palette.pursuerRim)
            GL.glUniform1i(loc(p, "uTex"), 0); GL.glUniform1i(loc(p, "uNorm"), 1); GL.glUniform1i(loc(p, "uRoughTex"), 2)
            GL.glUniform2f(loc(p, "uClip"), clipOn, clipY)
            GL.glUniform1i(loc(p, "uPortal"), 6)   // its own unit, like the shadow map: samplers must never share one
        }



        // The hole of the day gate (x, z, radius): a real round cut in the ground. holeMode 0 = no hole, 1 = the hole shows the other world, -1 = cut only.
        var holeX = 0f; var holeZ = 0f; var holeR = 0f; var holeMode = 0f
        var lensU = .5f; var lensV = .5f; var lensM = 0f
        fun ground() {
            if (onCourse) { course.drawSolid(cf, RaceTrack.world); GL.glUseProgram(litProg); return }
            // the wilds: the ground as it is stood on, with the day gate's hole
            val here = Footing.patch ?: return
            val gp = if (holeMode == 0f && clipOn == 0f && only[GROUND] != 0) only[GROUND] else groundProg
            scene(gp)
            GL.glUniform4f(loc(gp, "uHole"), holeX, holeZ, holeR, holeMode)
            GL.glUniform3f(loc(gp, "uHoleLens"), lensU, lensV, lensM)
            GL.glUniform2f(loc(gp, "uScreen"), post.targetW.toFloat(), post.targetH.toFloat())
            material(gp, Palette.ground, mode = 3, rough = .95f, maps = true, ns = .5f)
            bindMaps(floorTex, floorN, floorR)
            wilds.drawGround(cf, gp, here)
            if (wilds.hasSolid(cf, here)) {   // the caves near: their vaults and the hills over them, in the same light
                scene(wilds.solid)
                GL.glUniform4f(loc(wilds.solid, "uHole"), 0f, 0f, 0f, 0f)
                material(wilds.solid, Palette.ground, mode = 3, rough = .95f, maps = true, ns = .5f)
                bindMaps(floorTex, floorN, floorR); GL.glDisable(GL.GL_CULL_FACE)
                wilds.drawSolid(cf, here)
            }
            if (here.hot && wholeWorld) { wilds.drawLava(cf, here); GL.glUseProgram(litProg) }
        }
        // The near trees first, all their kinds, with the program that has no discard; then those that may dissolve.
        fun trees(first: Int, kinds: IntArray, sway: Boolean, material: (Int) -> Unit) {
            fun leaves(p: Int, kind: Int) { if (first != CROWN) return; val sp = CROWN_FAR_KINDS.indexOf(kind); if (real) { GL.glUniform3fv(loc(p, "uCell"), 1, cells[sp.coerceAtLeast(0)], 0); GL.glBindTexture(GL.GL_TEXTURE_2D, boughTex) } else GL.glBindTexture(GL.GL_TEXTURE_2D, if (sp == 1) needleTex else leafTex) }
            val own = clipOn == 0f && only[first] != 0 && only[first + 1] != 0
            if (!own) { GL.glUseProgram(litProg); material(litProg); for (kind in kinds) { leaves(litProg, kind); meshes[kind].draw(bufs[kind], counts[kind]) }; return }
            for (far in 0..1) {
                if (kinds.none { if (far == 0) nearCounts[it] > 0 else counts[it] > nearCounts[it] }) continue
                val p = only[first + far]; scene(p); if (sway) setSway(p, TREE_SWAY, 0f, 0f) else setSway(p, 0f, 0f, 0f); material(p)
                if (far == 0) { for (kind in kinds) { leaves(p, kind); meshes[kind].draw(bufs[kind], nearCounts[kind]) }; continue }
                // on the way over: it thins out while its picture fills its place
                u3(p, "uSwap", swapFrom, swapTo, if (cards.ready) 1f else 0f)
                for (kind in kinds) { leaves(p, kind); meshes[kind].draw(bufs[kind], counts[kind] - nearCounts[kind], nearCounts[kind]) }
            }
            GL.glUseProgram(litProg)
        }
        /** A picture with holes ([picture]), lit by [p]: seen from both sides, its edges as smooth as the size of the picture has samples for (alpha to coverage). */
        fun cutOut(p: Int, picture: Int, sway: Boolean, draw: () -> Unit) {
            scene(p); GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GL.GL_TEXTURE_2D, picture); GL.glDisable(GL.GL_CULL_FACE); GL.glEnable(GL.GL_SAMPLE_ALPHA_TO_COVERAGE)
            if (sway) setSway(p, TREE_SWAY, 0f, 0f) else setSway(p, 0f, 0f, 0f)
            draw(); GL.glDisable(GL.GL_SAMPLE_ALPHA_TO_COVERAGE); GL.glUseProgram(litProg)
        }
        /** The photographed boughs round the crowns. */
        fun boughs(p: Int, sway: Boolean) = cutOut(p, boughTex, sway) {
            material(p, if (onCourse) course.crown else crownCol, mode = 5, rough = .9f); GL.glUniform2f(loc(p, "uCutTone"), .42f, .20f)
            if (!onCourse) GL.glUniform4f(loc(p, "uLeaf"), leafCol[0] * .96f, leafCol[1] * .80f, leafCol[2] * .92f, 1f)
            u3(p, "uSwap", swapFrom, swapTo, if (cards.ready) 1f else 0f); for (i in 0..2) { val k = CROWN_FAR_KINDS[i]; boughs[i]?.draw(bufs[k], counts[k]) }
        }
        /** The trees farther off (gl/TreeCards.kt): all of them in one go, each the picture of itself. */
        fun farther(sway: Boolean, g: Float) {
            if (!cards.ready || cardP == 0 || cardN == 0 && !onCourse) return
            val p = cardP; scene(p); material(p, if (onCourse) course.crown else crownCol, if (g > 0f) Palette.ghostGlow else null, g * .55f, 1f - g * .34f, mode = 5, solid = g <= 0f); if (sway) setSway(p, TREE_SWAY, 0f, 0f) else setSway(p, 0f, 0f, 0f)
            if (real && !onCourse) GL.glUniform4f(loc(p, "uLeaf"), leafCol[0] * .96f, leafCol[1] * .80f, leafCol[2] * .92f, 1f)
            GL.glUniform4fv(loc(p, "uForms[0]"), TreeCards.KINDS, cards.forms, 0); GL.glUniform4f(loc(p, "uCards"), cards.cellW.toFloat(), cards.cellH.toFloat(), post.targetH / (2 * pp.tanHalf) / Math.pow(fine.toDouble(), FINER.toDouble()).toFloat(), feat.lodBias)
            u3(p, "uSwap", swapFrom, swapTo, -1f); u1(p, "uReal", if (real) 1f else 0f); bindMaps(cards.tex[0], cards.tex[1], barkR); GL.glDisable(GL.GL_CULL_FACE)
            if (g > 0f) { GL.glEnable(GL.GL_BLEND); Stray.blend(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA) } else GL.glEnable(GL.GL_SAMPLE_ALPHA_TO_COVERAGE)
            if (onCourse) { GL.glUniform2f(loc(p, "uTreeFade"), cf.treeFar * .84f, cf.treeFar); course.farTrees(cf, cards, swapFrom) } else cards.draw(cardBuf, cardN)
            GL.glDisable(GL.GL_SAMPLE_ALPHA_TO_COVERAGE); GL.glDisable(GL.GL_BLEND); GL.glUseProgram(litProg)
        }
        /** What grows on the floor of the woods. */
        fun herbs() {
            if (!real || onCourse || only[HERBS] == 0 || !herbs.any || !wholeWorld) return
            for (far in 0..1) { val p = only[if (far == 0) HERBS else FERNS]; if (far == 1 && (p == 0 || herbs.cardTex == 0 || herbs.counts[Undergrowth.FERN_CARD] == 0)) continue
                cutOut(p, if (far == 0) herbTex else herbs.cardTex, false) { material(p, herbTone, mode = 6, rough = .9f); GL.glUniform2f(loc(p, "uCutTone"), HERB_TONE[0], HERB_TONE[1]); val near = Undergrowth.NEAR_FERN[pp.lite.coerceIn(0, 4)].toFloat()
                    for (k in if (far == 0) 0 until Undergrowth.KINDS else Undergrowth.FERN_CARD..Undergrowth.FERN_CARD) { if (herbs.counts[k] == 0) continue
                        u3(p, "uSwap", near, near + Undergrowth.SWAP.toFloat(), if (far == 1) -1f else if (k == Undergrowth.FERN && herbs.cardTex != 0) 1f else 0f); herbs.draw(k) } } }
        }
        fun forest() {
            if (!Gallery.shows("trees")) return   // (the element viewer: only the layers of the element on show)
            scene(litProg)
            val g = e.ghostK.toFloat()
            bindMaps(barkTex, barkN, barkR)
            // (the sway is also dropped by the first low-end level: it is not seen while running)
            val sway = feat.wind && e.settings.treeSway && pp.lite < 4 && cut != CostSweep.Cut.SWAY
            if (sway) setSway(litProg, TREE_SWAY, 0f, 0f)
            // The merged trunk/roots/limbs are closed outward-facing tubes. Cull their back faces in
            // both normal and ghost rendering so translucent power-ups cannot reveal hidden limb backs.
            GL.glEnable(GL.GL_CULL_FACE)
            GL.glCullFace(GL.GL_BACK)
            if (g > 0f) {
                // Pass 1: establish the nearest merged tree-body surface before the ghost fade.
                GL.glColorMask(false, false, false, false)
                GL.glDepthMask(true)
                GL.glDisable(GL.GL_BLEND)
                material(litProg, Palette.trunk, mode = 4, rough = .8f, maps = true, ns = .75f, uvx = 1.5f, uvy = 7f)
                BODY_KINDS.forEach { kind -> meshes[kind].draw(bufs[kind], counts[kind]) }
                GL.glColorMask(true, true, true, true)

                // Pass 2: shade only the nearest surfaces. Keep depth testing enabled but
                // freeze the prepass depth so transparent batches cannot mask one another.
                GL.glEnable(GL.GL_BLEND)
                Stray.blend(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA)
                GL.glDepthFunc(GL.GL_LEQUAL)
                GL.glDepthMask(false)
                material(litProg, Palette.trunk, Palette.ghostGlow, g * .55f, 1f - g * .34f, mode = 4, rough = .8f, maps = true, ns = .75f, uvx = 1.5f, uvy = 7f, solid = false)
                BODY_KINDS.forEach { kind -> meshes[kind].draw(bufs[kind], counts[kind]) }
                GL.glDepthMask(true)
                GL.glDepthFunc(GL.GL_LESS)
                GL.glDisable(GL.GL_BLEND)
            } else {
                trees(BARK, BODY_KINDS, sway) { material(it, Palette.trunk, mode = 4, rough = .8f, maps = true, ns = if (real) 1.35f else .75f, uvx = 1.5f, uvy = 7f); u1(it, "uReal", if (real) 1f else 0f) }
            }
            // what stands there as a stone: as thick as the trunk would be, and gone through just the same as a ghost
            if (!onCourse && STONE_KINDS.any { counts[it] > 0 }) {
                val p = if (clipOn == 0f && only[STONE] != 0) only[STONE] else litProg; if (p != litProg) scene(p)
                bindMaps(course.rock(), signsTex, barkR); GL.glDisable(GL.GL_CULL_FACE); setSway(p, 0f, 0f, 0f); GL.glUniform4fv(loc(p, "uSigns[0]"), Signs.table.size / 4, Signs.table, 0)
                if (g > 0f) { GL.glEnable(GL.GL_BLEND); Stray.blend(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA) }
                material(p, stoneCol, if (g > 0f) Palette.ghostGlow else null, g * .30f, 1f - g * .34f, mode = 7, rough = .85f, solid = g <= 0f)
                for (kind in STONE_KINDS) { u1(p, "uDim", if (kind == K_PILLAR) .9f else 0f); meshes[kind].draw(bufs[kind], counts[kind]) }
                u1(p, "uDim", 0f); GL.glUseProgram(litProg); GL.glDisable(GL.GL_BLEND); GL.glEnable(GL.GL_CULL_FACE); bindMaps(barkTex, barkN, barkR); if (sway) setSway(litProg, TREE_SWAY, 0f, 0f)
            }
            if (real && only[BOUGHS] != 0) boughs(only[BOUGHS], sway)   // (before the clumps they hang on: of those little is seen then)
            // The crowns' boughs are closed surfaces; back-face culling avoids drawing their hidden sides.
            GL.glEnable(GL.GL_CULL_FACE); GL.glCullFace(GL.GL_BACK)
            trees(CROWN, ALL_CROWNS, sway) { material(it, if (onCourse) course.crown else crownCol, mode = 5, rough = .9f); u1(it, "uReal", if (real) 1f else 0f) }
            farther(sway, g)
            GL.glDisable(GL.GL_CULL_FACE)
            GL.glBindTexture(GL.GL_TEXTURE_2D, barkTex); GL.glUseProgram(litProg)
            if (sway) setSway(litProg, 0f, 0f, 0f)    // everything drawn after the trees stays put
        }

        buildSprites(s, e)   // (before the portal pass: the other world shows the very same lights, snow and glows)

        // ---- The day gate: the other world is drawn into its own target, then seen through the hole in the ground ----
        var portalOn = false
        val pg = pgate
        if (pg != null) {
            portal.resize((post.targetW * Visuals.DayGate.PORTAL_SCALE).toInt(), (post.targetH * Visuals.DayGate.PORTAL_SCALE).toInt(), post.linear)
            val gyP = groundHeight(pg.x, pg.z)
            val box = if (portal.ok) holePx else null   // null: the hole is off screen, nothing to draw
            if (box != null) {
                holeX = pg.x.toFloat(); holeZ = pg.z.toFloat()
                holeR = (Visuals.GateRing.RADIUS - Visuals.GateRing.TORUS_TUBE * (Visuals.GateRing.RADIUS / Visuals.GateRing.TORUS_R) * Visuals.DayGate.HOLE_RIM).toFloat()
                // No lens on the membrane: the hole is a plain window onto the other world (lensM stays 0, so the shader's lensK is 1).
                // The lens kick of the crossing itself stays (Effects.gateLens, in the effect pass).
                // The other world is this world mirrored in the ground plane (x, y, z) -> (x, 2 gy - y, z), seen through the hole by the runner's own
                // camera: the very same trees at the very same places hang there upside down (the ones a shockwave took are gone there too, as it
                // is the same set of instances), under the sky of the other time of day. The mirror goes into the matrix, so nothing else changes.
                val refl = FloatArray(16); Matrix.setIdentityM(refl, 0); refl[5] = -1f; refl[13] = (2 * gyP).toFloat()
                Matrix.multiplyMM(vp2, 0, vp, 0, refl, 0)

                // Swap the camera and the palette for this pass, draw, and put everything back.
                val vpMain = vp.copyOf(); val fwdX = camFwdX; val fwdY = camFwdY; val fwdZ = camFwdZ
                System.arraycopy(vp2, 0, vp, 0, 16)
                camFwdY = -camFwdY                       // the camera as the mirrored world sees it: the same position and look, mirrored
                eyeY = (2 * gyP - cam.ey).toFloat()
                clipOn = 1f; clipY = gyP.toFloat()
                otherWorld = true
                GL.glFrontFace(GL.GL_CW)                 // a mirror turns the triangles' winding over
                val wasShadow = shadowActive; shadowActive = false
                // The other time of day: where the day gate leads, or back where it came from (in Survive: its own day or night).
                val inSurvive = surviveOn(s) && s.surviveTime >= 0
                computeSky(if (inSurvive) atSurviveTime(dayCyc, baseCyc, !s.surviveDay)
                    else atSurviveTime(wrapCycle(baseCyc + (1.0 - dayMix) * dayDelta), baseCyc, s.surviveDay)); landAir(dayLevel.toFloat(), 0f)
                GL.glActiveTexture(GL.GL_TEXTURE6); GL.glBindTexture(GL.GL_TEXTURE_2D, 0); GL.glActiveTexture(GL.GL_TEXTURE0)   // never sample what is drawn into
                GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, portal.fbo)
                GL.glViewport(0, 0, portal.w, portal.h)
                // Only the pixels of the hole are ever looked at, so only that box of the target is drawn (and cleared): the hole is full
                // sharpness and the pass costs what the hole covers on screen.
                GL.glEnable(GL.GL_SCISSOR_TEST); GL.glScissor(box[0], box[1], box[2] - box[0], box[3] - box[1])
                GL.glColorMask(true, true, true, true); GL.glDepthMask(true)
                GL.glEnable(GL.GL_DEPTH_TEST); GL.glDisable(GL.GL_BLEND)
                val pc = Palette.mix(fog, sky, .5f).let { if (post.linear) it else Palette.encodeSrgb(it) }
                GL.glClearColor(pc[0], pc[1], pc[2], 1f)
                GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
                drawPortalSky(cam.ex.toFloat(), cam.ey.toFloat(), cam.ez.toFloat(), vpMain)
                holeMode = -1f
                if (e.ghostK > 0) { ground(); forest() } else { forest(); ground(); GL.glUseProgram(litProg) }   // the code that follows (landmarks, black holes, spores) expects litProg bound, not the ground's
                // The rest of the world too, so the mirror is complete: the landmarks, the black holes and spores, the contact shadows and every
                // sprite batch (the lights strung on the trees, snow, pollen, glows, mist). The sprites were built once, for both views.
                mirrorPass = true
                drawLandmarks(s, e)
                mirrorPass = false
                drawBlackHoles(s)
                drawWarpSpores(s)
                if (ownBelow(s, e, gyP)) { ownFlip = gyP; drawFlowOrbsPass(e, 1f, own = true); ownFlip = Double.NaN; GL.glUseProgram(litProg) }   // (his orb has gone in: it is in there)
                if (!feat.shadows && Gallery.shows("shadows")) {
                    GL.glEnable(GL.GL_BLEND); Stray.blend(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA); GL.glDepthMask(false)
                    bindMaps(glowTex, glowTex, glowTex)
                    material(litProg, BLACK, alpha = .6f, mode = 1)
                    meshes[K_SHADOW].draw(bufs[K_SHADOW], counts[K_SHADOW])
                    GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
                }
                beginSprites(mirror = true)
                for (b in spriteBatches) drawSprites(b)
                GL.glDisable(GL.GL_SCISSOR_TEST)
                GL.glFrontFace(GL.GL_CCW); clipOn = 0f; otherWorld = false
                shadowActive = wasShadow
                System.arraycopy(vpMain, 0, vp, 0, 16)
                camFwdX = fwdX; camFwdY = fwdY; camFwdZ = fwdZ
                eyeX = cam.ex.toFloat(); eyeY = cam.ey.toFloat(); eyeZ = cam.ez.toFloat()
                computeSky(cyc); landAir(k, tw)
                holeMode = 1f
                portalOn = true
            }
        }
        if (!portalOn) holeMode = 0f

        post.bind()
        // Re-establish the full-frame state before clearing. Shadow/depth-only passes
        // and device/driver state carry-over must never leave a clipped or masked strip
        // at the top of the next frame.
        GL.glDisable(GL.GL_SCISSOR_TEST)
        GL.glColorMask(true, true, true, true)
        GL.glDepthMask(true)
        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glDisable(GL.GL_BLEND)
        val clear = if (post.linear) fog else Palette.encodeSrgb(fog)
        GL.glClearColor(clear[0], clear[1], clear[2], if (post.woven) 0f else 1f)
        if (!warm.done && !engine.playing) warm.step()   // (in the menu, one program a frame; before the clear, which wipes it away)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT); Stray.begin(post.woven)
        fillFrame(e, cam)
        if (portalOn) { GL.glActiveTexture(GL.GL_TEXTURE6); GL.glBindTexture(GL.GL_TEXTURE_2D, portal.tex); GL.glActiveTexture(GL.GL_TEXTURE0) }
        // Trunks and crowns first, so the ground is shaded only where it shows (ghost trees are blended, they need the ground under them).
        // what is behind it all, where nothing stands (on a course it is part of its solid world)
        fun sky() { if (!onCourse && wholeWorld) course.drawSky(cf, null) }
        val showTrees = cut != CostSweep.Cut.TREES; val showGround = cut != CostSweep.Cut.GROUND
        if (e.ghostK > 0) { if (showGround) { ground(); herbs() }; sky(); if (showTrees) forest() } else { if (showTrees) forest(); if (showGround) herbs(); if (showGround) ground(); sky(); GL.glUseProgram(litProg) }   // the code that follows (landmarks, black holes, spores) expects litProg bound, not the ground's
        if (onCourse) { course.painted = !e.flying && !e.showing; course.drawClear(cf, RaceTrack.world, eyeInPipe(cam)); GL.glUseProgram(litProg) }
        else Footing.patch?.let { wilds.drawClear(cf, it); GL.glUseProgram(litProg) }
        drawLandmarks(s, e)
        drawBlackHoles(s)
        drawWarpSpores(s)
        if (e.runnerShown > 0 && orbProg != 0) {   // his own orb: after the gates' and the holes' insides, which he is in front of
            drawFlowOrbsPass(e, 1f, own = true); val k = orbXray(e)
            if (k > 0f) { GL.glDepthFunc(GL.GL_GREATER); drawFlowOrbsPass(e, k * XRAY_ALPHA, own = true); GL.glDepthFunc(GL.GL_LESS) }
        }

        // Contact shadows: soft dark decals just above the ground (High has real shadows instead).
        if (!feat.shadows && Gallery.shows("shadows")) {
            GL.glEnable(GL.GL_BLEND); Stray.blend(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA); GL.glDepthMask(false)
            bindMaps(glowTex, glowTex, glowTex)
            material(litProg, BLACK, alpha = .6f, mode = 1)
            meshes[K_SHADOW].draw(bufs[K_SHADOW], counts[K_SHADOW])
            GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
        }

        beginSprites()
        if (cut != CostSweep.Cut.SPRITES) for (b in spriteBatches) drawSprites(b)
        if (onCourse) {
            course.drawGlows(cf, glows, glowN, floatArrayOf(view[0], view[4], view[8]), floatArrayOf(view[1], view[5], view[9]))
            course.drawFalls(cf, RaceTrack.world)
            // the rush: none in the menu, more and longer the faster the eye goes; it goes the way the eye goes
            // In a scene of the Action camera it stays as it is, round the orb and along its flight, however the eye goes round it.
            val w = ofOrb.toFloat(); val v = s.race.orb.v; val vl = v.len(); val go = floatArrayOf(eyeGo[0], eyeGo[1], eyeGo[2]); val mid = floatArrayOf(cf.camX + camFwdX * 13f, cf.camY + camFwdY * 13f, cf.camZ + camFwdZ * 13f)
            if (w > 0f && vl > 1.0) {
                go[0] += ((v.x / vl).toFloat() - go[0]) * w; go[1] += ((v.y / vl).toFloat() - go[1]) * w; go[2] += ((v.z / vl).toFloat() - go[2]) * w; val g = max(sqrt(go[0] * go[0] + go[1] * go[1] + go[2] * go[2]), 1e-3f); for (i in 0..2) go[i] /= g
                mid[0] += (s.x.toFloat() - mid[0]) * w; mid[1] += (s.race.y.toFloat() - mid[1]) * w; mid[2] += (s.z.toFloat() - mid[2]) * w
            }
            val sp = eyeSpeed + (vl - eyeSpeed) * ofOrb; val k = (((sp - 14.0) / 34.0).coerceIn(0.0, 1.0)).toFloat() * (if (s.phase == Phase.RUNNING) 1f else 0f)
            course.drawRush(cf, go[0], go[1], go[2], mid, (.35 + sp * .034).toFloat(), k * (.42f + .30f * (if (s.race.turbo > 0) 1f else 0f)), if (pp.lite >= 3) 90 else if (pp.lite >= 1) 150 else 240)
            GL.glUseProgram(litProg)
        }
        orbHaloXray(e); Stray.end()

        post.present(effectState, e.glass, pp)
    }

    /**
     * The pixel box (x0, y0, x1, y1) of the target that the hole of [g] covers on the runner's screen, a few pixels wider; the whole target when
     * a point of the rim is behind the camera; null when the hole is not on screen at all. Uses the main camera's [vp].
     */

    // holeBox's scratch (4.0.9: it built ~80 small arrays and closures every frame a day gate was in view; now none)
    private val holePts = FloatArray(2 * HOLE_N * 3)
    private val holeAcc = FloatArray(4)    // x0, y0, x1, y1 in normalized device coordinates
    private val holeOut = IntArray(4)      // the result: valid until the next call (it is used within the frame only)

    private fun holeTake(x: Float, y: Float, cw: Float) {
        val nx = x / cw; val ny = y / cw
        if (nx < holeAcc[0]) holeAcc[0] = nx; if (nx > holeAcc[2]) holeAcc[2] = nx
        if (ny < holeAcc[1]) holeAcc[1] = ny; if (ny > holeAcc[3]) holeAcc[3] = ny
    }

    /** One edge of the prism (points [a] and [b] in [holePts]): its ends in front of the eye, and where it crosses the near plane. */
    private fun holeEdge(a: Int, b: Int) {
        val p = holePts; val near = .05f
        val aw = p[a * 3 + 2]; val bw = p[b * 3 + 2]
        if (aw >= near) holeTake(p[a * 3], p[a * 3 + 1], aw)
        if (bw >= near) holeTake(p[b * 3], p[b * 3 + 1], bw)
        if ((aw >= near) != (bw >= near)) {
            val t = (near - aw) / (bw - aw)
            holeTake(p[a * 3] + (p[b * 3] - p[a * 3]) * t, p[a * 3 + 1] + (p[b * 3 + 1] - p[a * 3 + 1]) * t, near)
        }
    }

    private fun holeBox(g: DayGate, gy: Double, w: Int, h: Int): IntArray? {
        val r = (Visuals.GateRing.RADIUS - Visuals.GateRing.TORUS_TUBE * (Visuals.GateRing.RADIUS / Visuals.GateRing.TORUS_R) * Visuals.DayGate.HOLE_RIM) * 1.02
        // The height range of the ground inside the ring: the hole lies on it.
        var lo = gy; var hi = gy
        for (i in 0 until 16) for (half in 0..1) {
            val f = if (half == 0) .5 else 1.0
            val y = groundHeight(g.x + cos(i * PI / 8) * r * f, g.z + sin(i * PI / 8) * r * f)
            lo = min(lo, y); hi = max(hi, y)
        }
        lo -= .15; hi += .15
        // The flat prism round the hole in clip space; the part in front of the eye gives the box.
        val n = HOLE_N
        for (i in 0 until 2 * n) {
            val a = (i % n) * 2 * PI / n
            val x = (g.x + cos(a) * r).toFloat(); val y = (if (i < n) lo else hi).toFloat(); val z = (g.z + sin(a) * r).toFloat()
            holePts[i * 3] = vp[0] * x + vp[4] * y + vp[8] * z + vp[12]
            holePts[i * 3 + 1] = vp[1] * x + vp[5] * y + vp[9] * z + vp[13]
            holePts[i * 3 + 2] = vp[3] * x + vp[7] * y + vp[11] * z + vp[15]
        }
        holeAcc[0] = Float.MAX_VALUE; holeAcc[1] = Float.MAX_VALUE; holeAcc[2] = -Float.MAX_VALUE; holeAcc[3] = -Float.MAX_VALUE
        for (i in 0 until n) {
            val j = (i + 1) % n
            holeEdge(i, j); holeEdge(n + i, n + j); holeEdge(i, n + i)
        }
        val x0 = holeAcc[0]; val y0 = holeAcc[1]; val x1 = holeAcc[2]; val y1 = holeAcc[3]
        if (x1 < -1f || x0 > 1f || y1 < -1f || y0 > 1f) return null   // behind or beside the view: nothing to draw
        val pad = 8
        val left = (((max(x0, -1f) * .5f + .5f) * w).toInt() - pad).coerceAtLeast(0); val bottom = (((max(y0, -1f) * .5f + .5f) * h).toInt() - pad).coerceAtLeast(0)
        val right = (((min(x1, 1f) * .5f + .5f) * w).toInt() + pad).coerceAtMost(w); val top = (((min(y1, 1f) * .5f + .5f) * h).toInt() + pad).coerceAtMost(h)
        if (right <= left || top <= bottom) return null
        holeOut[0] = left; holeOut[1] = bottom; holeOut[2] = right; holeOut[3] = top
        return holeOut
    }

    /** The other world's sky into the portal target (current palette = the other world's), seen from the runner's camera at ([ex], [ey], [ez]) with [mainVp]. */
    private fun drawPortalSky(ex: Float, ey: Float, ez: Float, mainVp: FloatArray) {
        if (skyProg == -1) skyProg = GlUtil.programOrNull(Shaders.PORTAL_SKY_VS, Shaders.PORTAL_SKY_FS)
        if (skyProg <= 0) return   // the clear colour stays: a flat sky
        if (emptyVao == 0) { val v = IntArray(1); GL.glGenVertexArrays(1, v, 0); emptyVao = v[0] }
        Matrix.invertM(invVp, 0, mainVp, 0)   // the runner's own view: the sky is looked at through the hole, and mirrored in the shader
        GL.glDisable(GL.GL_CULL_FACE)
        fun enc(c: FloatArray) = if (post.linear) c else Palette.encodeSrgb(c)
        val hor = enc(fog); val zen = enc(sky)
        val lc = enc(FloatArray(3) { (moonCol[it] * moonI * .5f).coerceIn(0f, 1f) })
        GL.glUseProgram(skyProg)
        GL.glUniformMatrix4fv(loc(skyProg, "uInvVp"), 1, false, invVp, 0)
        GL.glUniform3f(loc(skyProg, "uEye"), ex, ey, ez)
        GL.glUniform3f(loc(skyProg, "uHorizon"), hor[0], hor[1], hor[2])
        GL.glUniform3f(loc(skyProg, "uZenith"), zen[0], zen[1], zen[2])
        GL.glUniform3f(loc(skyProg, "uLight"), moonDirV[0], moonDirV[1], moonDirV[2])
        GL.glUniform3f(loc(skyProg, "uLightCol"), lc[0], lc[1], lc[2])
        GL.glUniform1f(loc(skyProg, "uNight"), (1.0 - dayLevel).toFloat().coerceIn(0f, 1f))
        GL.glDisable(GL.GL_DEPTH_TEST); GL.glDepthMask(false)
        GL.glBindVertexArray(emptyVao)
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
        GL.glBindVertexArray(0)
        GL.glEnable(GL.GL_DEPTH_TEST); GL.glDepthMask(true)
    }

    /** The day gate near and in front of the camera whose hole is drawn (the other world is rendered for it), or null. */
    private fun portalGateFor(s: Simulation, cam: CameraPose): DayGate? {
        if (!Visuals.DayGate.ON || s.mode != GameMode.FREEROAM || s.warp >= 0) return null
        val fx = cam.tx - cam.ex; val fz = cam.tz - cam.ez; val fl = hypot(fx, fz).coerceAtLeast(1e-6)
        var best: DayGate? = null; var bestD = Visuals.DayGate.PORTAL_SEE
        for (g in engine.dayGates) {
            val dx = g.x - cam.ex; val dz = g.z - cam.ez
            val d = hypot(dx, dz)
            // Looking down into the hole the gate is hardly "in front": keep it while the runner is near, otherwise it has to be ahead.
            if (d < bestD && (d < Visuals.GateRing.RADIUS * 3 || (dx * fx + dz * fz) / fl > -Visuals.GateRing.RADIUS)) { best = g; bestD = d }
        }
        return best
    }

    /** Where his own orb is in the picture (from its middle, in screen heights) and how plain it is there: the rings of a shockwave leave it (6.1.0). */
    private fun waveFrom(e: GameEngine, out: FloatArray) {
        out[0] = 0f; out[1] = 0f; out[2] = 0f; val k = e.runnerShown; if (k <= 0) return
        val o = e.runner.orb; val x = o[0].toFloat(); val y = o[1].toFloat(); val z = o[2].toFloat(); val w = vp[3] * x + vp[7] * y + vp[11] * z + vp[15]; if (w <= .1f) return
        out[0] = (vp[0] * x + vp[4] * y + vp[8] * z + vp[12]) / w * .5f * aspectRatio; out[1] = (vp[1] * x + vp[5] * y + vp[9] * z + vp[13]) / w * .5f; out[2] = k.toFloat()
    }

    /**
     * The black hole's lens pushes whatever is round it outwards, so near a hole his own orb left the picture (6.4.0). Round the orb the pull lets go: over so wide a ring that the picture is
     * nowhere folded over itself (two and a half times as far as the orb would be pushed).
     */
    private fun holeRoundOwn(e: GameEngine, f: EffectState) {
        val o = f.holeOwn; o[3] = 0f; val k = f.waveAt[2]; val hw = f.hole[3]; if (k <= 0f || hw <= .001f) return
        val qx = f.waveAt[0].toDouble(); val qy = f.waveAt[1].toDouble(); val dx = qx - (f.hole[0] - .5) * aspectRatio; val dy = qy - (f.hole[1] - .5)
        val rh = max(1e-4, hypot(dx, dy)); val rs = f.hole[2].toDouble(); val pull = hw * 1.15 * rs * (rs / rh).pow(1.5); val tw = hw * 1.1 * exp(-rh / (rs * 2.6)); val g = max(0.0, 1.0 - pull / rh)   // (as in Shaders.postFs)
        val sx = (dx * cos(tw) + dy * sin(tw)) * g; val sy = (dy * cos(tw) - dx * sin(tw)) * g
        o[0] = qx.toFloat(); o[1] = qy.toFloat(); o[2] = (2.6 * hypot(sx - dx, sy - dy) + .8 * RUNNER_ORB_R / max(.6, e.runner.gap) / tan(Math.toRadians(FOV / 2.0))).toFloat(); o[3] = .9f * k
    }

    /** The black hole that hangs beside a course (CourseSpec.hole: Infinity has one): x, y, z of its middle and its radius; null when there is none near. Nobody goes through it, one only rides past. */
    private val sightAt = DoubleArray(4); private var sightOf = -1
    private fun sight(s: Simulation): DoubleArray? {
        val t = RaceTrack; if (!onCourse) return null; val h = t.world.spec.hole ?: return null
        if (sightOf != t.epoch) { sightOf = t.epoch; val l = t.line; val i = l.atKnot(h.at); val f = hypot(l.tx[i], l.tz[i]).coerceAtLeast(.2); sightAt[0] = l.x[i] - l.tz[i] / f * h.side; sightAt[1] = l.y[i] + h.up; sightAt[2] = l.z[i] + l.tx[i] / f * h.side; sightAt[3] = h.radius }
        return if (hypot(sightAt[0] - s.x, sightAt[2] - s.z) < SIGHT_SEE) sightAt else null
    }
    private fun holeAt(x: Double, y: Double, z: Double, r: Double, cam: CameraPose, far: Double, over: Double, most: Double): FloatArray? {
        val d = max(.5, sqrt((x - cam.ex).pow(2) + (y - cam.ey).pow(2) + (z - cam.ez).pow(2))); val px = vp[0] * x + vp[4] * y + vp[8] * z + vp[12]; val py = vp[1] * x + vp[5] * y + vp[9] * z + vp[13]; val pw = vp[3] * x + vp[7] * y + vp[11] * z + vp[15]
        if (pw <= 0f) return null
        return floatArrayOf((px / pw * .5 + .5).toFloat(), (py / pw * .5 + .5).toFloat(), (.5 * r / d / tan(Math.toRadians(max(30.0, engine.camera.fov) / 2.0))).coerceAtMost(.6).toFloat(), ((far - d) / over).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) * most }.toFloat())
    }

    /** Where the nearest black hole sits on screen, for the lens effect. */
    private fun holeScreen(s: Simulation, cam: CameraPose): FloatArray? {
        // (the element viewer leaves out a hole that is not the element on show: then its pull on the picture too, else it bends whatever stands by it, 5.9.2)
        sight(s)?.let { r -> return holeAt(r[0], r[1], r[2], r[3] * SIGHT_REACH, cam, SIGHT_BENDS, SIGHT_BENDS - SIGHT_WHOLE, SIGHT_LENS) }
        if (s.mode != GameMode.FREEROAM || s.warp >= 0 || !Gallery.shows("holes")) return null
        var best: BlackHole? = null; var bestD = 90.0
        for (h in holesAround(s.x, s.z)) {   // (the lens pull only round an entry; an exit pulls nothing)
            val d = hypot(h.x - cam.ex, h.z - cam.ez)
            if (d < bestD) { best = h; bestD = d }
        }
        val h = best ?: return null
        val cy = groundHeight(h.x, h.z) + HOLE_HEIGHT
        val dist3 = max(.5, sqrt((h.x - cam.ex).pow(2) + (cy - cam.ey).pow(2) + (h.z - cam.ez).pow(2)))
        val px = vp[0] * h.x + vp[4] * cy + vp[8] * h.z + vp[12]
        val py = vp[1] * h.x + vp[5] * cy + vp[9] * h.z + vp[13]
        val pz = vp[2] * h.x + vp[6] * cy + vp[10] * h.z + vp[14]
        val pw = vp[3] * h.x + vp[7] * cy + vp[11] * h.z + vp[15]
        if (pw <= 0f || pz / pw >= 1f) return null
        val rs = .5 * HOLE_RADIUS / dist3 / tan(Math.toRadians(FOV / 2.0))
        val strength = ((85 - dist3) / 60).coerceIn(0.0, 1.0)
        return floatArrayOf(
            (px / pw * .5 + .5).toFloat(),
            (py / pw * .5 + .5).toFloat(),
            rs.toFloat(),
            strength.toFloat()
        )
    }


    // ---- local lights and the trunks that block them ----

    /**
     * Copies the shockwave's cleared trees (Simulation.clearedAt) into the props, the shadow ring and the occluder list. It runs only when
     * the number of cleared trees changes (a few times per run), so the per-frame loops read a plain field instead of hashing a string.
     */
    private fun syncCleared(s: Simulation) {
        val n = s.clearedAt.size
        if (n == clearedSeen) return
        clearedSeen = n; if (n == 0 && waveOver > 0) { solidDrawn.valid = false; crownDrawn.valid = false }; waveOver = if (n == 0) -1.0 else s.clearedAt.values.max() + SHOCKWAVE_DISSOLVE + .3   // (they stand again: another run)
        for (p in props) p.clearedAt = s.clearedAt[p.id] ?: Double.POSITIVE_INFINITY
        for (p in shadowRing) p.clearedAt = s.clearedAt[p.id] ?: Double.POSITIVE_INFINITY
        for (i in 0 until treeN) treeGoneAt[i] = s.clearedAt[treeIds[i]] ?: Double.POSITIVE_INFINITY
    }

    private val throwAt = DoubleArray(5)
    /**
     * How the shockwave shoves a hit tree away: into the depth, tipped over and torn out of the ground, along the hill and on the way it was hit (sim/TreeThrow.kt). [k] runs 0..1 through the dissolve and
     * ([bx], [by], [bz]) is the tree's foot. The tree meshes (fillInstances) and its bulbs and light patches (buildXmasLights) use this one
     * matrix, so they can never drift apart.
     */
    private fun shockMatrix(out: FloatArray, s: Simulation, id: String, bx: Double, by: Double, bz: Double, k: Double) {
        val w = s.thrown[id] ?: throwOf(s, id, bx, bz).also { s.thrown[id] = it }
        w.at(k, throwAt); val sk = throwAt[4].toFloat()
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, (bx + throwAt[0]).toFloat(), (by + throwAt[1]).toFloat(), (bz + throwAt[2]).toFloat())
        Matrix.rotateM(out, 0, Math.toDegrees(throwAt[3]).toFloat(), w.fz.toFloat(), 0f, (-w.fx).toFloat())
        Matrix.scaleM(out, 0, sk, sk, sk)
        Matrix.translateM(out, 0, (-bx).toFloat(), (-by).toFloat(), (-bz).toFloat())
    }

    /** Writes up to six trunks closest to the segment a-b (within 11 m) into occluder slot [slot]. Trunks the shockwave has taken away are skipped. */
    private fun pickOccluders(slot: Int, now: Double, ax: Double, az: Double, bx: Double, bz: Double) {
        java.util.Arrays.fill(pickD, 1e9); java.util.Arrays.fill(pickI, -1)
        val dx = bx - ax; val dz = bz - az
        val len2 = max(dx * dx + dz * dz, 1e-4)
        for (i in 0 until treeN) {
            val tx = treeX[i] - ax; val tz = treeZ[i] - az
            val h = ((tx * dx + tz * dz) / len2).coerceIn(0.0, 1.0)
            val ex = tx - dx * h; val ez = tz - dz * h
            val d = sqrt(ex * ex + ez * ez)
            if (d >= pickD[5] || d > 11.0 || now >= treeGoneAt[i]) continue
            var k = 5
            while (k > 0 && pickD[k - 1] > d) { pickD[k] = pickD[k - 1]; pickI[k] = pickI[k - 1]; k-- }
            pickD[k] = d; pickI[k] = i
        }
        val base = slot * 6 * 4
        for (j in 0 until 6) {
            val i = pickI[j]
            occ[base + j * 4] = if (i >= 0) treeX[i] else 0f
            occ[base + j * 4 + 1] = if (i >= 0) treeZ[i] else 0f
            occ[base + j * 4 + 2] = if (i >= 0) treeR[i] else 0f
            occ[base + j * 4 + 3] = 0f
        }
    }

    /**
     * The nearest pickups light their surroundings (a taken orb keeps its light while it flies in and fades), and the
     * lamp and each of those lights get the list of trunks that can block them.
     */
    private fun updateLocalLights(s: Simulation, e: GameEngine, cam: CameraPose) {
        java.util.Arrays.fill(localLightPositions, 0f)
        java.util.Arrays.fill(localLightColors, 0f)
        java.util.Arrays.fill(occ, 0f)
        // The orb of the Follow mode lights its surroundings (the ground and the trunks) just like a power-up does: it takes the first slot.
        val slot0 = if (followOrbShown(s)) 1 else 0
        val lightCount = (if (feat.rank >= 2) 4 else if (feat.rank >= 1) 2 else 1) - slot0
        val baseIntensity = if (feat.rank >= 2) 19f else if (feat.rank >= 1) 13f else 8f
        val lightRadius = if (feat.rank >= 2) 15.5f else if (feat.rank >= 1) 14f else 12.5f
        // Nearest `lightCount` orbs within 23 m, ascending by squared distance (ties keep list order, as the old stable sort did).
        var picked = 0
        val orbList = e.orbs
        if (slot0 == 1) {
            val fdist = hypot(s.foDrawX - cam.ex, s.foDrawZ - cam.ez)
            localLightPositions[0] = s.foDrawX.toFloat()
            localLightPositions[1] = (Footing.orbGround(s.foDrawX, s.foDrawZ) + 1.15).toFloat()
            localLightPositions[2] = s.foDrawZ.toFloat()
            localLightPositions[3] = baseIntensity * (1.0 + 0.5 * orbGhostAlpha(s) + 1.2 * s.foAlert + 0.14 * s.foPulse).toFloat() * (1.0 - fdist / 48.0).coerceIn(0.0, 1.0).toFloat()   // it is always ahead, a good way off: a longer reach
            val ft = Palette.followOrb
            localLightColors[0] = ft[0]; localLightColors[1] = ft[1]; localLightColors[2] = ft[2]; localLightColors[3] = lightRadius * (1f + 0.35f * s.foAlert.toFloat())   // nearly caught: the light swells
            pickOccluders(0, s.elapsed, s.foDrawX, s.foDrawZ, cam.ex, cam.ez)
        }
        if (lightCount > 0) for (oi in 0 until orbList.size) {
            if (orbList[oi].taken != null) continue   // a picked-up power-up gives no light
            val op = orbList[oi].p
            val dx = op.x - cam.ex
            val dz = op.z - cam.ez
            val d2 = dx * dx + dz * dz
            val dist = sqrt(dx * dx + dz * dz)
            if (dist >= 23.0) continue
            if (picked == lightCount && d2 >= litD2[picked - 1]) continue
            var k = if (picked < lightCount) picked++ else picked - 1
            while (k > 0 && litD2[k - 1] > d2) { litD2[k] = litD2[k - 1]; litIdx[k] = litIdx[k - 1]; litDist[k] = litDist[k - 1]; k-- }
            litD2[k] = d2; litIdx[k] = oi; litDist[k] = dist
        }
        for (index in 0 until picked) {
            val orbState = orbList[litIdx[index]]
            val px = orbState.p.x
            val pz = orbState.p.z
            val py = groundHeight(px, pz) + 1.15
            val distanceFade = (1.0 - (litDist[index] / 23.0)).coerceIn(0.0, 1.0).toFloat()
            val offset = (index + slot0) * 4
            localLightPositions[offset] = px.toFloat()
            localLightPositions[offset + 1] = py.toFloat()
            localLightPositions[offset + 2] = pz.toFloat()
            localLightPositions[offset + 3] = baseIntensity * distanceFade   // steady: no pulse, no fade-in
            val tint = orbColor(orbState.p.type)
            localLightColors[offset] = tint[0]; localLightColors[offset + 1] = tint[1]; localLightColors[offset + 2] = tint[2]
            localLightColors[offset + 3] = lightRadius
            pickOccluders(index + slot0, s.elapsed, px, pz, cam.ex, cam.ez)
        }
        if (onCourse) { val from = System.nanoTime(); crystalLights(cam); if (engine.settings.runLog && engine.playing) lightsNs += System.nanoTime() - from } else { caveLights(cam, slot0 + picked, slot0 + lightCount); signLights(e, slot0 + picked, slot0 + lightCount) }
        pickOccluders(4, s.elapsed, e.lampX, e.lampZ, cam.ex, cam.ez)
    }

    /**
     * The awake stones (gl/Signs.kt) light what is round them: a real light for each of the nearest three (two until 8.8.0), if places are left. The light is set down on the
     * side of the stone he is on when the stone gets it, and stays there; the places change hands softly (LightSlots).
     */
    private fun signLights(e: GameEngine, from: Int, until: Int) {
        var free = 0; for (i in from until until) if (localLightPositions[i * 4 + 3] <= 0f && free < signPlace.size) signPlace[free++] = i
        signSlots.start(frameDt, free); if (free == 0) return
        val now = e.sim.elapsed
        for (i in props.indices) { val q = props[i]; if (q.m[3] == 0f || now - q.clearedAt >= SHOCKWAVE_DISSOLVE) continue
            val d = Signs.far(q.x, q.z, e.lampX, e.lampZ); if (d < Signs.WAKES) signSlots.offer(q.id.hashCode() and 0x7fffffff, d * d) }
        signSlots.choose()
        for (j in 0 until signSlots.n) {
            val id = signSlots.id[j]; if (id < 0) { signHeld[j] = -1; continue }
            val q = props.firstOrNull { it.id.hashCode() and 0x7fffffff == id } ?: continue
            if (signHeld[j] != id) { signHeld[j] = id; val d = max(.1, Signs.far(q.x, q.z, e.lampX, e.lampZ)); val out = q.girth + 1.3
                signX[j] = q.x + (e.lampX - q.x) / d * out; signZ[j] = q.z + (e.lampZ - q.z) / d * out }
            val left = (1.0 - max(0.0, now - q.clearedAt) / SHOCKWAVE_DISSOLVE).coerceIn(0.0, 1.0)
            val o = signPlace[j] * 4; val c = (q.m[3].toInt() - 1) * 4; val snow = .8f - .55f * snowHere   // (snow throws much of it back)
            localLightPositions[o] = signX[j].toFloat(); localLightPositions[o + 1] = (groundHeight(signX[j], signZ[j]) + 1.5).toFloat(); localLightPositions[o + 2] = signZ[j].toFloat()
            localLightPositions[o + 3] = (5.5 * Signs.light(Signs.far(q.x, q.z, e.lampX, e.lampZ)) * signSlots.k[j] * left * (.9 + .1 * sin(now * 2.1))).toFloat()
            for (k in 0..2) localLightColors[o + k] = Signs.table[c + k] * snow; localLightColors[o + 3] = 9f
        }
    }
    private val signSlots = LightSlots()
    private val signPlace = IntArray(3); private val signHeld = IntArray(4) { -1 }; private val signX = DoubleArray(4); private val signZ = DoubleArray(4)

    // ---- the wilds ----
    private var crownCol = Palette.crown; private var leafCol = floatArrayOf(.14f, .308f, .098f); private var stoneCol = floatArrayOf(.10f, .10f, .10f)
    private var herbsAtOnce = true; private var herbsReach = 30.0; private val HERB_TONE = floatArrayOf(.80f, 1f)   // (how much of its own colour the photograph keeps, and its brightness: Shaders.CUT_FS)
    /** The undergrowth's photographs under this light. */
    private val herbTone = floatArrayOf(1.05f, .92f, .98f)
    private var snowHere = 0f; private val shareHere = FloatArray(com.woodlandweave.run.world.Wilds.LANDS)
    /** The land round the runner in what has one colour for the whole picture: the leaves, the stones, the snow on the crowns; and how high the land lies. It goes over softly as he runs. */
    private fun feelLand(cam: CameraPose, dt: Double) {
        val w = com.woodlandweave.run.world.Wilds
        // (while the gallery's camera turns round a place, that place says it: the leaves, the stones and the snow do not change with the side one looks from)
        val held = engine.galleryHeld; val ax = if (held) engine.gFx else cam.ex; val az = if (held) engine.gFz else cam.ez; pp.base = w.land(cam.ex, cam.ez).toFloat()
        w.shares(ax, az, shareHere); val y = w.land(ax, az)
        val cut = hypot(ax - feltX, az - feltZ) > 40; feltX = ax; feltZ = az; if (cut) { herbsAtOnce = true; solidDrawn.valid = false; crownDrawn.valid = false; caveHere = Footing.dark(cam.ex, cam.ez) }   // (thrown somewhere else: no easing over)
        val k = if (cut) 1f else min(1.0, dt * .9).toFloat(); val sn = (w.snow(y, shareHere, ax, az) * .85).toFloat(); snowHere += (sn - snowHere) * k; if (snowHere < .002f) snowHere = 0f; for (q in shareHere.indices) landShare[q] += (shareHere[q] - landShare[q]) * k
        val lf = floatArrayOf(0f, 0f, 0f); val st = floatArrayOf(0f, 0f, 0f); val cr = floatArrayOf(0f, 0f, 0f)
        for (q in shareHere.indices) { val a = shareHere[q]; if (a <= 0f) continue
            val look = com.woodlandweave.run.world.CourseCatalog.specs[q].look; val l = Palette.linear(look.leaf); val r = Palette.linear(look.rock); val lum = .21f * l[0] + .72f * l[1] + .07f * l[2]
            for (c in 0..2) { val own = LEAF[c]; val hue = l[c] / max(lum, .01f) * .26f
                lf[c] += a * (if (q == 0) own else own * .45f + hue * .55f); cr[c] += a * (if (q == 0) Palette.crown[c] else Palette.crown[c] * .6f + l[c] * .12f); st[c] += a * r[c] * .55f } }
        wilds.feel(shareHere, k)
        crownCol = Palette.mix(crownCol, cr, k); leafCol = Palette.mix(leafCol, lf, k); stoneCol = Palette.mix(stoneCol, st, k)
    }
    private var feltX = 1e9; private var feltZ = 0.0
    private val LEAF = floatArrayOf(.14f, .308f, .098f)

    /** The light slots the pickups have left ([from] until [until]) go to the crystals of a cave nearby. */
    private fun caveLights(cam: CameraPose, from: Int, until: Int) {
        slots.start(frameDt, if (from >= until) 0 else until - from)
        val p = Footing.patch ?: return; if (from >= until) return
        val ax = cam.ex + camFwdX * 9; val az = cam.ez + camFwdZ * 9
        for (c in p.caves) { if (hypot(c.cave.x + c.sx - ax, c.cave.z + c.sz - az) > c.cave.len / 2 + 60) continue
            val gl = c.cave.built.placed.glows
            for (i in gl.indices) { val g = gl[i]; val dx = g.x + c.sx - ax; val dz = g.z + c.sz - az; val d2 = dx * dx + dz * dz; if (d2 < 46.0 * 46.0) slots.offer(c.cave.number * 1000 + i, d2) } }
        slots.choose()
        for (k in 0 until slots.n) {
            val id = slots.id[k]; if (id < 0) continue; val c = p.caves.firstOrNull { it.cave.number == id / 1000 } ?: continue
            val g = c.cave.built.placed.glows[id % 1000]; val x = g.x + c.sx; val z = g.z + c.sz; val o = (from + k) * 4; val fade = (1.0 - hypot(x - ax, z - az) / 46.0).coerceIn(0.0, 1.0)
            localLightPositions[o] = x.toFloat(); localLightPositions[o + 1] = g.y.toFloat(); localLightPositions[o + 2] = z.toFloat(); localLightPositions[o + 3] = (11.0 * min(1.0, fade * 2.2) * slots.k[k]).toFloat()
            val tint = Palette.linear(c.cave.built.spec.look.crystal); for (q in 0..2) localLightColors[o + q] = tint[q]; localLightColors[o + 3] = 13f
        }
    }
    private val slots = LightSlots()

    /** On a course the light slots go to the nearest crystals (LightSlots: they come and go softly, so none pops). */
    private fun crystalLights(cam: CameraPose) {
        val glows = RaceTrack.world.placed.glows; val n = if (feat.rank >= 2) 4 else if (feat.rank >= 1) 2 else 1
        slots.start(frameDt, n)
        // looked for ahead of the camera, where they are seen
        val ax = cam.ex + camFwdX * 14; val az = cam.ez + camFwdZ * 14
        for (i in glows.indices) { val g = glows[i]; val dx = g.x - ax; val dy = g.y - cam.ey; val dz = g.z - az; val d2 = dx * dx + dy * dy + dz * dz; if (d2 < 62.0 * 62.0) slots.offer(i, d2) }
        slots.choose()
        for (k in 0 until n) {
            val i = slots.id[k]; if (i < 0 || i >= glows.size) continue
            val g = glows[i]; val dx = g.x - ax; val dy = g.y - cam.ey; val dz = g.z - az; val fade = (1.0 - sqrt(dx * dx + dy * dy + dz * dz) / 62.0).coerceIn(0.0, 1.0)
            localLightPositions[k * 4] = g.x.toFloat(); localLightPositions[k * 4 + 1] = g.y.toFloat(); localLightPositions[k * 4 + 2] = g.z.toFloat(); localLightPositions[k * 4 + 3] = (2.6 * min(1.0, fade * 3.0) * slots.k[k]).toFloat()
            for (c in 0..2) localLightColors[k * 4 + c] = course.crystalAt(g.x, g.z, c); localLightColors[k * 4 + 3] = g.reach.toFloat() * 1.5f
        }
    }

    private fun clockHours(): Double {
        val now = System.currentTimeMillis()
        if (now - clockStamp >= 1000L || now < clockStamp) {
            clockStamp = now
            clockValue = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) + it.get(Calendar.MINUTE) / 60.0 }
        }
        return clockValue
    }

    private fun farFade(x: Double, z: Double, s: Simulation, a: Double, b: Double) = 1.0 - smoothRange(hypot(x - s.x, z - s.z), a, b)

    // ---- graphics tiers ----
    private fun setSway(p: Int, a: Float, b: Float, c: Float) = GL.glUniform3f(loc(p, "uSway"), a, b, c)

    /** Switches tier: effect chain, shaders, shadow map, round shapes. Anything that fails drops one tier instead of crashing. */
    /** A fresh glow texture of the tier's profile. Each sprite element gets its own copy so they can be changed independently. */
    private fun makeGlowTexture(smooth: Boolean): Int =
        if (smooth) GlUtil.smoothGlowTexture { r ->
            val s = r * r * (3f - 2f * r)
            .62f * (1f - s).toDouble().pow(.9).toFloat() + .38f * kotlin.math.exp(-(r / .12f) * (r / .12f))
        } else GlUtil.glowTexture(floatArrayOf(0f, .2f, 1f), intArrayOf(255, 153, 0))

    private fun rebuildSpriteTextures(smooth: Boolean) {
        val old = intArrayOf(orbHaloTex, forestLightTex, pollenGlowTex, pollenCoreTex, smokeTex).filter { it != 0 }.toIntArray()
        if (old.isNotEmpty()) GL.glDeleteTextures(old.size, old, 0)
        orbHaloTex = makeGlowTexture(smooth); forestLightTex = makeGlowTexture(smooth)
        pollenGlowTex = makeGlowTexture(smooth); pollenCoreTex = makeGlowTexture(smooth); smokeTex = makeGlowTexture(smooth)
    }

    private fun applyQuality(q: Quality) {
        var f = post.configure(Features(q))
        while (true) {
            val defs = f.litDefines()
            val lp = GlUtil.programOrNull(Shaders.LIT_VS, Shaders.litFs(defs))
            val gp = if (lp != 0) GlUtil.programOrNull(CourseShaders.WILD_VS, Shaders.litFs(defs + WildsRenderer.DEFINE)) else 0
            var sm: ShadowMap? = null; var cm: ShadowMap? = null; var sp = 0
            var ok = lp != 0 && gp != 0
            if (ok && f.shadows) {
                sm = ShadowMap(f.shadowRes, 1).also { it.create() }; cm = ShadowMap(Light.CROWN_RES, 2).also { it.create() }
                sp = GlUtil.programOrNull(Shaders.SHADOW_VS, Shaders.SHADOW_FS)
                if (!sm.ok || !cm.ok || sp == 0) { sm.release(); sm = null; cm.release(); cm = null; if (sp != 0) GL.glDeleteProgram(sp); ok = false }
            }
            if (ok) {
                GL.glDeleteProgram(litProg); GL.glDeleteProgram(groundProg)
                if (shadowProg != 0) GL.glDeleteProgram(shadowProg)
                shadow?.release(); crownMap?.release()
                litProg = lp; groundProg = gp; shadowProg = sp; shadow = sm; crownMap = cm; feat = f
                course.tier(defs); wilds.tier(defs)
                for (i in only.indices) { if (only[i] != 0) GL.glDeleteProgram(only[i]); only[i] = if (i >= BOUGHS) GlUtil.programOrNull(Shaders.cutVs(defs + ONLY[i]), Shaders.cutFs(defs + ONLY[i])) else GlUtil.programOrNull(if (i == GROUND) CourseShaders.WILD_VS else Shaders.LIT_VS, Shaders.litFs(defs + ONLY[i])) }
                if (cardP != 0) GL.glDeleteProgram(cardP); cardP = GlUtil.programOrNull(Shaders.cardVs(defs), Shaders.cardFs(defs))
                solidDrawn.valid = false; crownDrawn.valid = false   // a fresh (empty) shadow map must be drawn before it is used
                break
            }
            if (lp != 0) GL.glDeleteProgram(lp)
            if (gp != 0) GL.glDeleteProgram(gp)
            if (f.quality == Quality.LOW) { feat = f; break }
            f = post.configure(Features(Quality.values()[f.quality.ordinal - 1]))
        }
        locs.clear()
        rebuildTierMeshes(feat)
        glowTex = if (feat.smoothMeshes) glowSmooth else glowLow
        rebuildSpriteTextures(feat.smoothMeshes)
        appliedQuality = q
        // A tier the device could not reach must not be retried every frame.
        if (feat.quality.ordinal < q.ordinal) qualityCap = feat.quality
    }

    /** Low keeps the faceted web look; Medium and up get smooth, finely tessellated round shapes and shapely trees. */
    private fun rebuildTierMeshes(f: Features) {
        meshEpoch++
        val old = (BODY_KINDS + CROWN_KINDS + intArrayOf(K_ROOT, K_BRANCH)).distinct().map { meshes[it] }   // (the crowns are the look's: [wear])
        for (variant in 0..2) {
            // (of each the faces that shape something: TreeFaces)
            for (shape in 0 until SHAPES) {
                val whole = TreeFaces.of(TreeFaces.body(variant, shape, false, f.lifelikeTrees), Geo.treeBody(f.lifelikeTrees, variant = variant, shape = shape))
                meshes[bodyKind(variant, shape)] = Mesh(whole, MAX_PROPS); bodies[variant * SHAPES + shape] = whole
            }
            meshes[CROWN_KINDS[variant]] = Mesh(Geo.flatQuad(), 1)   // (never drawn: every crown is of the far kind)
        }
        meshes[K_ROOT] = Mesh(Geo.flatQuad(), 1)
        meshes[K_BRANCH] = Mesh(Geo.flatQuad(), 1)
        shadowLimbs.forEach { it?.release() }
        shadowLimbs = Array(3 * SHAPES) { i -> if (f.shadows) Mesh(TreeFaces.of(TreeFaces.limbs(i / SHAPES, i % SHAPES), Geo.treeBody(false, variant = i / SHAPES, shape = i % SHAPES)), MAX_PROPS) else null }
        shadowCrowns.forEach { it?.release() }; shadowCrowns = Array(3) { if (f.shadows) Mesh(Foliage.mesh(it, Foliage.SHADE), MAX_PROPS) else null }
        for (m in old) m.release()
        // Rings and posts: round on Medium and up.
        val oldRound = arrayListOf(cyl, torusA, torusB, torusC)
        if (f.smoothMeshes) {
            cyl = Mesh(Geo.cylinder(.5f, .5f, 1f, 20, 1), 4)
            torusA = Mesh(Geo.torus(2.4f, Visuals.GateRing.TORUS_TUBE.toFloat(), 16, 80), GATE_MAX); torusB = Mesh(Geo.torus(1.5f, .08f, 12, 64), 4); torusC = Mesh(Geo.torus(.8f, .1f, 12, 48), 4)
        } else {
            cyl = Mesh(Geo.cylinder(.5f, .5f, 1f, 8, 1), 4)
            torusA = Mesh(Geo.torus(2.4f, Visuals.GateRing.TORUS_TUBE.toFloat(), 8, 40), GATE_MAX); torusB = Mesh(Geo.torus(1.5f, .08f, 6, 28), 4); torusC = Mesh(Geo.torus(.8f, .1f, 6, 24), 4)
        }
        for (m in oldRound) m.release()
        cards.drop(); paintOf = null   // (they are painted anew, from these)
    }

    /**
     * The trees farther off are painted anew (gl/TreeCards.kt), as the look [d] has them, when that is due: for another look, for the other distance of a course, for a phone that is eased. All of them take about as long as two
     * frames: one kind a call, and those of before stay in the picture until the last is done; [now]: at once (there are none). True when there is nothing left to do.
     */
    private fun paintCards(d: Dress, now: Boolean): Boolean {
        if (cardP == 0 || bodies[0] == null) return true
        val lite = pp.lite.coerceIn(0, 4); val from = if (onCourse) CARDS_FROM_COURSE[lite] + SWAP_COURSE / 2 else CARDS_FROM[lite] + SWAP / 2
        if (paintOf !== d || paintedFrom != from) {
            paintOf = d; paintedFrom = from; val stems = bodies.copyOf(); if (!cards.begin(from.toFloat(), if (lite >= 3) 224 else if (lite >= 1) 256 else 320)) return true
            outlines = FutureTask { Array(TreeCards.KINDS) { k -> val sp = k / SHAPES; TreeCards.outline(listOf(stems[k]!! to TreeStand.GIRTH[sp], d.crowns.clumps[sp] to 1.0) + (d.crowns.leafy?.let { listOf(it[sp] to 1.0) } ?: emptyList()), from) } }.also { course.maker.execute(it) }
        }
        if (!now && outlines?.isDone == false) return false
        while (cards.busy) { LoadLog.load(LoadLog.Load.MESH) { val all = outlines!!.get(); cards.step({ all[it] }) { kind, part -> val sp = kind / SHAPES; val p = cards.painter
            GL.glUniform1i(loc(p, "uTex"), 0); u1(p, "uReal", if (d.real) 1f else 0f); u3(p, "uColor", Palette.trunk); GL.glUniform2f(loc(p, "uCutTone"), .42f, .20f); GL.glActiveTexture(GL.GL_TEXTURE0)
            if (part == 2) GL.glDisable(GL.GL_CULL_FACE) else { GL.glEnable(GL.GL_CULL_FACE); GL.glCullFace(GL.GL_BACK) }
            when (part) {
                0 -> { GL.glBindTexture(GL.GL_TEXTURE_2D, d.bark.id); meshes[bodyKind(sp, kind % SHAPES)].drawOne(UNTURNED) }
                1 -> { GL.glUniform3fv(loc(p, "uCell"), 1, cells[sp], 0); GL.glBindTexture(GL.GL_TEXTURE_2D, (d.boughs ?: if (sp == 1) d.needles else d.leaves)?.id ?: 0); d.clumps[sp].drawOne(UNTURNED) }
                else -> d.leafy?.let { GL.glBindTexture(GL.GL_TEXTURE_2D, d.boughs?.id ?: 0); it[sp].drawOne(UNTURNED) }
            } } }; if (!now) return !cards.busy }
        return true
    }
    private var paintedFrom = 0.0; private var paintOf: Dress? = null; private var outlines: FutureTask<Array<FloatArray>>? = null; private val UNTURNED = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

    /**
     * On a course the shadow map lies ahead of the orb (7.5.0): what is behind it is not looked at, and at its pace a crown's shade must not come up right before it. It goes by the way the orb
     * flies, not by the eye, so nothing comes or goes as the camera turns; in a scene of the Action camera, which looks all round, it lies round the orb again.
     */
    private fun leadShadow(s: Simulation, dt: Double) {
        val v = s.race.orb.v; val h = hypot(v.x, v.z); val k = if (onCourse && h > 1.0) SHADOW_AHEAD * min(1.0, h / 20) * (1 - ofOrb) / h else 0.0
        val a = if (hypot(cam0X - lastCamX, cam0Z - lastCamZ) > 40) 1.0 else min(1.0, dt * 1.6); cam0X = lastCamX; cam0Z = lastCamZ
        aheadX += (v.x * k - aheadX) * a; aheadZ += (v.z * k - aheadZ) * a; if (!onCourse) { aheadX = 0.0; aheadZ = 0.0 }
    }
    private val SHADOW_AHEAD = 24.0; private var aheadX = 0.0; private var aheadZ = 0.0; private var cam0X = 0.0; private var cam0Z = 0.0
    /** Key-light shadow: the solid parts into one map, the crowns into the other; what is null stays as it is. */
    private fun shadowPass(sm: ShadowMap?, cm: ShadowMap?, cam: CameraPose, atX: Double, atZ: Double, farX: Double, farZ: Double) {
        GL.glUseProgram(shadowProg)
        GL.glUniform1f(loc(shadowProg, "uTime"), animT.toFloat())
        GL.glUniform2f(loc(shadowProg, "uCamXZ"), atX.toFloat(), atZ.toFloat())
        // Shadows (and so the light beams) do not follow the wind: the light stays fixed.
        GL.glUniform3f(loc(shadowProg, "uSway"), 0f, 0f, 0f)
        val ext = feat.shadowExtent; val midY = if (onCourse) cam.ey.toFloat() else pp.base + 1f
        fun trees() = GL.glUniform2f(loc(shadowProg, "uFade"), SHADOW_FADE_START, SHADOW_FADE_END)
        // Centred on the runner, never ahead along the heading: the map's coverage does not change when he turns.
        fun begin(m: ShadowMap, d: Drawn) { m.update(0, atX.toFloat(), midY, atZ.toFloat(), moonDirV, ext); m.begin(0); GL.glUniformMatrix4fv(loc(shadowProg, "uLightVP"), 1, false, m.vp[0], 0); d.now(atX, 0.0, atZ, moonDirV) }
        // This map holds the solid parts: stems, roots, limbs, stones, rock. The crowns go into a map of their own (Light.shadeAt, 7.5.0): the beams ask only this one, so they stay as they are,
        // shaped by the world-fixed openings of the foliage (SUN_GAP_FN in Shaders.kt); the ground takes the crowns' shade, and in the woods the pools fall through those openings into it.
        if (sm != null) {
            begin(sm, solidDrawn)
            // the rock casts real shadows: a cave's roof, a bridge, a loop (their vertices are in world space: no distance shrinking for them)
            GL.glUniform2f(loc(shadowProg, "uFade"), 1e8f, 2e8f)
            if (onCourse) course.castShadows(atX, atZ, ext + 30f) else Footing.patch?.let { wilds.castShadows(it, cam.ex, cam.ez, ext + 30f) }
            trees()
            for (kind in STONE_KINDS) if (kind != K_PILLAR) meshes[kind].draw(bufs[kind], shadowCounts[kind])
            for (i in BODY_KINDS.indices) shadowLimbs[i]?.draw(bufs[BODY_KINDS[i]], shadowCounts[BODY_KINDS[i]])
            sm.end()
        }
        if (cm != null) {
            // On a course: every tree, stem and crown, and the rock, as far as the map reaches. In the woods the crowns alone: their fog hides what is farther than the first map.
            if (!onCourse) {
                wideMade = null; cm.update(crownFront, atX.toFloat(), midY, atZ.toFloat(), moonDirV, ext, cm.res / 2); cm.begin(crownFront, cm.res / 2)
                GL.glUniformMatrix4fv(loc(shadowProg, "uLightVP"), 1, false, cm.vp[crownFront], 0); crownDrawn.now(farX, wideY, farZ, moonDirV)
                trees(); for (i in 0..2) shadowCrowns[i]?.draw(bufs[CROWN_FAR_KINDS[i]], shadowCounts[CROWN_FAR_KINDS[i]])
            } else {
                val back = 1 - crownFront; val whole = !crownDrawn.valid; val fresh = whole || wideMade == null
                if (fresh) { cm.update(back, farX.toFloat(), wideY.toFloat(), farZ.toFloat(), moonDirV, WIDE, dist = WIDE_DIST, deep = WIDE_DEEP); wideNext.now(farX, wideY, farZ, moonDirV); wideMade = course.throwers(cm.vp[back], farX, farZ, WIDE_TREES); wideAt = 0 }
                cm.begin(back, fresh = fresh)
                if (fresh) { GL.glUniformMatrix4fv(loc(shadowProg, "uLightVP"), 1, false, cm.vp[back], 0); GL.glUniform2f(loc(shadowProg, "uFade"), 1e8f, 2e8f); course.castShadows(farX, farZ, WIDE + 20f) }
                val all = wideMade!!; wideAt = course.castTrees(cm.vp[back], all, wideAt, if (whole) Int.MAX_VALUE else WIDE_FACES)
                if (wideAt >= all.size) { wideMade = null; crownFront = back; crownDrawn.now(wideNext.x, wideNext.y, wideNext.z, wideNext.sun) }
            }
            cm.end()
        }
    }

    // ---- single primitives ----
    private fun distSq(x: Double, y: Double, z: Double): Double {
        val c = engine.camera
        val dx = x - c.ex; val dy = y - c.ey; val dz = z - c.ez
        return dx * dx + dy * dy + dz * dz
    }

    /** A power-up sphere is under 1 m across: beyond 20 m the 320-triangle sphere, beyond 55 m the 80-triangle one is indistinguishable. */
    private fun orbMesh(x: Double, y: Double, z: Double): Mesh {
        val d2 = distSq(x, y, z)
        return if (d2 < 20.0 * 20.0) orb else if (d2 < 55.0 * 55.0) orbMid else orbLo
    }

    private fun uploadOne(mesh: Mesh, m: FloatArray) {
        mesh.drawOne(m)
    }

    private fun prim(mesh: Mesh, par: FloatArray, lx: Double, ly: Double, lz: Double, rx: Double, ry: Double, rz: Double, sx: Double, sy: Double, sz: Double) {
        Mat.compose(tmpL, 0, lx, ly, lz, rx, ry, rz, Mat.XYZ, sx, sy, sz)
        Matrix.multiplyMM(tmpM, 0, par, 0, tmpL, 0)
        uploadOne(mesh, tmpM)
    }

    private fun place(out: FloatArray, x: Double, y: Double, z: Double, rx: Double = 0.0, ry: Double = 0.0, rz: Double = 0.0, s: Double = 1.0) =
        Mat.compose(out, 0, x, y, z, rx, ry, rz, Mat.XYZ, s, s, s)

    private fun additiveVeil(color: FloatArray, alpha: Float, tex: Int, par: FloatArray, sx: Double, sy: Double, lx: Double = 0.0, ly: Double = 0.0, lz: Double = 0.0, rz: Double = 0.0, fogOn: Float = 1f) {
        GL.glEnable(GL.GL_BLEND); Stray.blend(GL.GL_SRC_ALPHA, GL.GL_ONE); GL.glDepthMask(false)
        bindMaps(tex, tex, tex)
        material(litProg, color, alpha = alpha, mode = 1, fogOn = fogOn)
        prim(quad, par, lx, ly, lz, 0.0, 0.0, rz, sx, sy, 1.0)
        GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
        bindMaps(barkTex, barkN, barkR)
    }

    // ---- the orbs keep their colours in another universe -------------------------------------
    // The universe's hue is a rotation of the whole picture in the effect pass (Shaders: hue). The orbs' colours are rotated the
    // other way before they are drawn, so they come out as they are: a power-up is known by its colour in every universe (4.1.0).
    private var hueNow = 0.0
    private val hueKept = java.util.IdentityHashMap<FloatArray, FloatArray>()

    /** [c] turned by minus the universe's hue (the same Rodrigues rotation about the grey axis as the shader's), or [c] itself at 0. */
    private fun keepHue(c: FloatArray): FloatArray {
        val h = hueNow
        if (abs(h) < 1e-4) return c
        val o = hueKept.getOrPut(c) { FloatArray(3) }
        val ch = cos(-h).toFloat(); val sh = sin(-h).toFloat(); val k = 0.57735026f
        val d = k * (c[0] + c[1] + c[2]) * (1f - ch)
        o[0] = c[0] * ch + k * (c[2] - c[1]) * sh + k * d   // cross(k, c) = k * (c.z - c.y, c.x - c.z, c.y - c.x)
        o[1] = c[1] * ch + k * (c[0] - c[2]) * sh + k * d
        o[2] = c[2] * ch + k * (c[1] - c[0]) * sh + k * d
        return o
    }

    private fun orbColor(t: PowerUpType) = when (t) { PowerUpType.FREEZER -> Palette.freezer; PowerUpType.GHOST -> Palette.ghost; PowerUpType.SHOCKWAVE -> Palette.shock; PowerUpType.BOOST -> Palette.boost }
    /**
     * Reads every orb colour once a frame, drawn or not. The colours are read live (GameStudio sees a number as live only if the game reads it every frame;
     * otherwise a change restarts the view): the ripple and Follow colours would be read only while that very orb is on screen, so a colour dragged in the
     * studio would restart the preview again and again.
     */
    private var orbColourSum = 0f
    private fun touchOrbColours() {
        orbColourSum = Palette.freezer[0] + Palette.ghost[0] + Palette.shock[0] + Palette.boost[0] + Palette.followOrb[0] +
            Palette.freezerVeil[0] + Palette.ghostVeil[0] + Palette.shockVeil[0] + Palette.boostVeil[0] + Palette.followVeil[0]
    }
    /** The colour of the ripples inside an orb's glass: one for each power-up (and Palette.followVeil for the Follow orb). */
    private fun orbVeil(t: PowerUpType) = when (t) { PowerUpType.FREEZER -> Palette.freezerVeil; PowerUpType.GHOST -> Palette.ghostVeil; PowerUpType.SHOCKWAVE -> Palette.shockVeil; PowerUpType.BOOST -> Palette.boostVeil }

    /**
     * The power-up glass spheres (still, translucent, nothing inside them) and the gate ring. Everything about them is in Visuals.
     * The relics (spore spiral, fairy ring) are drawn by drawRelics; the lantern and the gate frames are not drawn.
     */
    private fun drawLandmarks(s: Simulation, e: GameEngine) {
        touchOrbColours()
        val flow = Visuals.OrbSphere.ON && Visuals.OrbSphere.FLOW && orbProg != 0
        if (flow && Gallery.shows("orbs")) drawFlowOrbs(e)
        if (Visuals.OrbSphere.ON && !flow) for (o in e.orbs) {
            if (o.taken != null) continue
            val col = keepHue(orbColor(o.p.type))
            val py = groundHeight(o.p.x, o.p.z) + Visuals.OrbSphere.HEIGHT
            // A translucent glass-like sphere: alpha blending, no depth write, front faces only.
            GL.glEnable(GL.GL_BLEND); Stray.blend(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA); GL.glDepthMask(false)
            GL.glEnable(GL.GL_CULL_FACE); GL.glCullFace(GL.GL_BACK)
            material(litProg, col, col, Visuals.OrbSphere.EMISSIVE, alpha = Visuals.OrbSphere.ALPHA, rough = Visuals.OrbSphere.ROUGH)
            place(parent, o.p.x, py, o.p.z, 0.0, 0.0, 0.0, Visuals.OrbSphere.SIZE)
            uploadOne(orbMesh(o.p.x, py, o.p.z), parent)
            GL.glDisable(GL.GL_CULL_FACE); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
        }
        if (Gallery.shows("relics")) drawRelics(s, e)
        // The gates exist (and work) in Freeroam; each one is shown as a plain ring.
        if (!Visuals.GateRing.ON || s.mode != GameMode.FREEROAM) return
        material(litProg, Palette.ember, mode = 2, fogOn = 0f)   // no fog on the ring itself: it must stay visible in the mist
        val k = Visuals.GateRing.RADIUS / Visuals.GateRing.TORUS_R   // torusA is built with radius TORUS_R; scale it to the drawn ring
        if (Gallery.shows("gates")) rings(e.gates, GATE_MAX, gateBuf, { it.x }, { it.z }) { g ->
            place(parent, g.x, groundHeight(g.x, g.z), g.z, 0.0, g.angle, 0.0)
            // The torus already lies in the local XY plane, so with no tilt it stands upright (the runner goes through it along the
            // gate's normal, as in passGate). Its lowest point (tube included) floats GateRing.GAP above the ground.
            Mat.compose(tmpL, 0, 0.0, Visuals.GateRing.RADIUS + Visuals.GateRing.TORUS_TUBE * k + Visuals.GateRing.GAP, 0.0, 0.0, 0.0, 0.0, Mat.XYZ, k, k, k)
        }
        if (Gallery.shows("daygates")) drawDayGates(e)
    }

    /** How far a picked-up power-up is into its melting (seen from within: its fade-out): 0 while it is still there, 1 once it is gone (the engine keeps it [MELT] s). */
    private fun pickupK(s: Simulation, o: Orb): Double {
        val t = o.taken ?: return 0.0
        return ((s.elapsed - t) / (.25 + (MELT - .25) * engine.runnerShown)).coerceIn(0.0, 1.0)
    }

    // ---- the runner's own orb (6.1.0) ----
    private val runnerCol = Palette.runner.copyOf(); private val runnerVeil = Palette.runnerVeil.copyOf(); private val lampTint = Palette.lamp.copyOf()
    private var runnerKick = 0.0; private var runnerPower = 0.0
    /**
     * His orb is a pale white by itself, always. While a power-up works he has its colour, and so has his light, faintly: it comes as the power-up has melted into him, and it goes over the
     * effect's last second. [runnerKick] is how he swells: as the power-up falls in, and as every ring of a shockwave leaves him.
     */
    private fun updateRunner(s: Simulation, e: GameEngine, dt: Double) {
        val type = s.powerUp; val on = !s.mode.pod && type != null && s.powerUpTime > MELT * .55 && s.powerUpTime < POWERUP_DURATION - .7
        val c = if (on) orbColor(type!!) else Palette.runner; val v = if (on) orbVeil(type!!) else Palette.runnerVeil; val k = min(1.0, dt * (if (on) 9.0 else 4.0)).toFloat()
        for (i in 0..2) { runnerCol[i] += (c[i] - runnerCol[i]) * k; runnerVeil[i] += (v[i] + (c[i] - v[i]) * .45f - runnerVeil[i]) * k }
        runnerPower += ((if (on) 1.0 else 0.0) - runnerPower) * k
        val kept = keepHue(if (on) orbColor(type!!) else Palette.lamp); val tint = (LAMP_TINT * runnerPower).toFloat(); val top = max(kept[0], max(kept[1], kept[2])).coerceAtLeast(.05f)
        for (i in 0..2) { val want = Palette.lamp[i] + (if (on) (kept[i] / top - Palette.lamp[i]) * tint else 0f); lampTint[i] += (want - lampTint[i]) * k }
        var kick = 0.0
        if (type != null) { val a = s.powerUpTime; if (a < .9) kick = bump((a - MELT * .5) / .45) * .55
            if (type == PowerUpType.SHOCKWAVE) { val ring = min(SHOCKWAVE_RINGS - 1, (a / SHOCKWAVE_GAP).toInt()); kick = max(kick, bump((a - ring * SHOCKWAVE_GAP) / .5)) } }
        runnerKick = if (s.mode.pod) 0.0 else kick
    }
    private fun bump(u: Double) = if (u <= 0 || u >= 1) 0.0 else sin(u * PI)
    /** Where his orb is drawn (into [oc]): it floats and sways a little, more while he runs; as he comes to lie it sinks. */
    private fun runnerCentre(s: Simulation, e: GameEngine) {
        val o = e.runner.orb; val go = if (s.phase == Phase.RUNNING) 1.0 else if (s.phase == Phase.FALLING || s.phase == Phase.FALLEN) 0.0 else .6   // (fallen, it lies still)
        val side = .05 * sin(animT * 1.37 + 1.0) * go; val rx = cos(s.heading); val rz = -sin(s.heading)
        oc[0] = o[0] + rx * side; oc[1] = o[1] + (.07 * sin(animT * 2.1) + .025 * sin(animT * 4.7 + .6)) * go; oc[2] = o[2] + rz * side
        if (!ownFlip.isNaN()) oc[1] = 2 * ownFlip - oc[1]
    }
    /** Where his own orb is on the screen, now and in the last picture (gl/Weaver.kt): it goes along with the eye, so nothing but itself says where it was. */
    private fun ownPlace(s: Simulation, e: GameEngine, cam: CameraPose) {
        var r = 0.0
        if (s.mode.pod) { if (!e.ownOrbHidden) { orbCentre(s, e.myOrbColour + 101); r = RIVAL_ORB_SIZE * OWN_ROUND * (if (s.race.turbo > 0) 1.2 else 1.0) * (1.0 + .12 * s.race.flare) } }
        else if (e.runnerShown > 0 && orbProg != 0 && !holeSwallowed(s)) { runnerCentre(s, e); r = RUNNER_ORB_R * OWN_ROUND * (1.0 + .28 * runnerKick) * (1.0 + ownStretch(s)) }
        weaver.orb(pp, oc[0] - cam.ex, oc[1] - cam.ey, oc[2] - cam.ez, r)
    }
    /** Set while his orb is drawn in a day gate's other world: that ground's height, over which it stands there as far as it is under it here. */
    private var ownFlip = Double.NaN
    private fun ownBelow(s: Simulation, e: GameEngine, gy: Double) = s.diveBehind && s.dive >= 0 && !s.diveFlipped && e.runnerShown > 0 && orbProg != 0 && e.runner.orb[1] < gy + RUNNER_ORB_R * 1.6
    private fun ownStretch(s: Simulation): Double { if (!s.diveBehind || s.dive < 0) return if (s.behind && s.holeIn < 0) .30 * gateLens(s, engine.gates, engine.camera.ex, engine.camera.ez) else 0.0; val t = s.dive; return if (t < DIVE_IN) .30 * smoothRange(t, .12, DIVE_IN) else .30 * diveLens(t) }
    /** How solid he is: with the Ghost he is only a breath of himself. */
    private fun runnerBody(e: GameEngine) = (1.0 - .45 * e.ghostK)
    /** Its halo's part of that: weak as it lies there, none in a black hole's middle. */
    private fun runnerHalo(e: GameEngine) = e.runnerGlow * (if (e.sim.holeIn >= 0) (1 - e.sim.holeIn / (HOLE_IN * .5)).coerceIn(0.0, 1.0) else 1.0)

    /** The height of the Follow orb's centre: it rises and sinks ([Visuals.OrbSphere.FOLLOW_BOB]; purely visual, the simulation has no height), and its halo follows the same bob. */
    private fun followOrbY(s: Simulation) = Footing.orbGround(s.foDrawX, s.foDrawZ) + Visuals.OrbSphere.HEIGHT + sin(animT * Visuals.OrbSphere.FOLLOW_BOB_SPEED) * Visuals.OrbSphere.FOLLOW_BOB

    private var lodBias = 0f; private var fine = 1f   // (how fine the pictures on things are taken; how many points a frame has to one of the screen, where they are woven: gl/Weaver.kt)
    private var otherWorld = false   // (all of that world's pass)
    private var mirrorPass = false   // true while the day gate's mirrored world draws its landmarks: no x-ray there

    /**
     * The Ghost power-up's "x-ray": while it is on, the trees are see-through, so the power-up orbs and the Follow orb behind them are seen through the
     * wood too (they were hidden by the trunks' depth). Only then: 0 without the Ghost. It dims as the effect runs out (from 1 to GHOST_XRAY_END_DIM over
     * the effect) and fades away with the trees' own fade (ghostK, the last 1.6 s), so it never pops off.
     */
    private fun orbXray(e: GameEngine): Float = ghostXray(e.ghostK, e.sim.powerUp, e.sim.powerUpTime).toFloat()

    /** The orbs' halos behind the wood during the Ghost: the same sprites once more, only where something is in front of them, at the x-ray strength. */
    private fun orbHaloXray(e: GameEngine) {
        val k = orbXray(e)
        val b = bOrbHalo
        if (k <= 0f || b.count == 0) return
        for (i in 0 until b.count) b.data.put(i * 10 + 8, b.data.get(i * 10 + 8) * k * XRAY_ALPHA)
        GL.glDepthFunc(GL.GL_GREATER)          // only the parts hidden behind a trunk (the visible parts are already drawn)
        drawSprites(b)
        GL.glDepthFunc(GL.GL_LESS)
    }

    /** The power-up spheres: glass with slowly morphing, rippling veils inside (see Shaders.ORB_FS). */
    private fun drawFlowOrbs(e: GameEngine) {
        drawFlowOrbsPass(e, 1f)
        val k = if (!mirrorPass) orbXray(e) else 0f   // (not in the day gate's mirrored world)
        if (k > 0f) {
            // The Ghost's x-ray (orbXray): the spheres once more, only where the wood hides them, faded by the x-ray strength.
            GL.glDepthFunc(GL.GL_GREATER)
            drawFlowOrbsPass(e, k * XRAY_ALPHA)
            GL.glDepthFunc(GL.GL_LESS)
        }
    }

    /** [own]: only the runner's own orb and what is melting into it; otherwise all the others. */
    private fun drawFlowOrbsPass(e: GameEngine, fadeMul: Float, own: Boolean = false) {
        val sim = e.sim
        val follow = !own && followOrbShown(sim)      // the red orb of the Follow mode: the same sphere, red
        val rivals = !own && sim.mode.pod && !e.flying   // the pods (mine and the rivals') are orbs like the Follow orb (below)
        val mine = if (own && !holeSwallowed(sim)) e.runnerShown else 0.0; val melts = e.runnerShown > 0 && !mirrorPass   // his own orb in the running modes, seen from behind it (6.1.0)
        var any = follow || rivals || mine > 0
        for (o in e.orbs) if (o.taken == null || pickupK(sim, o) < 1.0) { any = true; break }
        if (!any) return
        val p = orbProg
        val cam = engine.camera
        GL.glUseProgram(p)
        GL.glUniformMatrix4fv(loc(p, "uVP"), 1, false, vp, 0)
        u3(p, "uCam", cam.ex.toFloat(), if (otherWorld) eyeY else cam.ey.toFloat(), cam.ez.toFloat())   // (in a day gate's other world the eye is mirrored too)
        u3(p, "uFog", airHere()); u1(p, "uFogNear", fogNear); u1(p, "uFogFar", fogFar); u1(p, "uEncode", encode)
        u1(p, "uT", animT.toFloat()); u1(p, "uSteps", (4 + min(feat.rank, 2) + (if (feat.rank >= 2 && post.targetH < 1.3f * post.screenH / surfaceDensity) 6 else 0)).toFloat())   // (in a smaller picture the few steps show as coarse grain, 8.8.1: an orb covers little of it, so twice as many cost nothing)
        u1(p, "uGlow", Visuals.OrbSphere.EMISSIVE * .8f); u1(p, "uAlpha", Visuals.OrbSphere.ALPHA); u1(p, "uFade", fadeMul); u1(p, "uStir", pp.stir)
        u1(p, "uInk", 0f)   // the power-up orbs have no black ink; only the Follow orb does (below)
        // Premultiplied: the veils and rim add light, the glass body darkens a little. No depth write, front faces only.
        GL.glEnable(GL.GL_BLEND); Stray.blend(GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA, 1f); GL.glDepthMask(false)
        // A pod's orb: whole (the Follow orb's look in its colour: glass, lemon ripples, black ink), or, just hit by another pod, slid apart sideways into a
        // green and a purple half and back together, once: the caught Follow orb of Woodland Weave Run ([spread] 0 -> 1 -> 0).
        fun podOrb(x: Double, oy: Double, z: Double, heading: Double, size: Double, spread: Double, colour: FloatArray, dim: Float) {
            if (spread < .02) {
                u3(p, "uColor", keepHue(colour)); u3(p, "uVeil", keepHue(Palette.followVeil))
                u1(p, "uInk", 1f); u1(p, "uFade", dim * fadeMul)
                place(parent, x, oy, z, 0.0, 0.0, 0.0, size)
                uploadOne(orbMesh(x, oy, z), parent)
            } else {
                val rx = cos(heading); val rz = -sin(heading)
                for (i in 0 until ORB_SLICES) {
                    val off = (if (i == 0) -1.0 else 1.0) * size * spread * ORB_SPLIT
                    val ox = x + rx * off; val oz = z + rz * off
                    u3(p, "uColor", keepHue(if (i == 0) Palette.ghost else Palette.shock)); u3(p, "uVeil", keepHue(if (i == 0) Palette.ghostVeil else Palette.shockVeil))
                    u1(p, "uInk", 0f); u1(p, "uFade", (1.0 - .35 * spread).toFloat() * dim * fadeMul)
                    place(parent, ox, oy, oz, 0.0, 0.0, 0.0, size)
                    uploadOne(orbMesh(ox, oy, oz), parent)
                }
            }
            u1(p, "uInk", 1f); u1(p, "uFade", fadeMul)
        }
        GL.glEnable(GL.GL_CULL_FACE); GL.glCullFace(GL.GL_BACK)
        for (o in e.orbs) {
            val k = pickupK(sim, o)
            if (k >= 1.0 || (own != (melts && o.taken != null))) continue
            u3(p, "uColor", keepHue(orbColor(o.p.type))); u3(p, "uVeil", keepHue(orbVeil(o.p.type)))
            // Picked up: it swells and fades over the quarter second the engine keeps it (it used to vanish at once).
            // Seen from outside it melts into him: it is drawn to his orb, grows small in it, and he has its colour (updateRunner).
            val far = (1.0 - k).let { it * it }; u1(p, "uFade", (far + ((1.0 - smoothRange(k, .75, 1.0)) - far) * mine).toFloat() * fadeMul)
            var x = o.p.x; var py = groundHeight(o.p.x, o.p.z) + Visuals.OrbSphere.HEIGHT; var z = o.p.z; var size = Visuals.OrbSphere.SIZE * (1.0 + .5 * k)
            if (mine > 0 && k > 0) { runnerCentre(sim, e); val m = meltIn(k) * mine; x += (oc[0] - x) * m; py += (oc[1] - py) * m; z += (oc[2] - z) * m; size += (Visuals.OrbSphere.SIZE * (1.0 - .55 * k) - size) * mine }
            place(parent, x, py, z, 0.0, 0.0, 0.0, size)
            uploadOne(orbMesh(x, py, z), parent)
        }
        if (mine > 0) {
            runnerCentre(sim, e); val x = oc[0]; val y = oc[1]; val z = oc[2]; val size = RUNNER_ORB_R * (1.0 + .28 * runnerKick); val body = runnerBody(e) * mine
            u1(p, "uGlow", (Visuals.OrbSphere.EMISSIVE * .8 * (RUNNER_GLOW + (1.0 - RUNNER_GLOW) * runnerPower) * (1.0 + .15 * runnerKick) * (.35 + .65 * e.runnerGlow)).toFloat())
            val hit = if (sim.impact > 0) sin(((IMPACT_DURATION - sim.impact) / OWN_SPLIT_TIME).coerceIn(0.0, 1.0) * PI) else 0.0   // (against a trunk: he slides apart, once, and together again)
            if (hit < .02) {
                u3(p, "uColor", keepHue(runnerCol)); u3(p, "uVeil", keepHue(runnerVeil)); u1(p, "uFade", body.toFloat() * fadeMul)
                // (into a day gate: it draws out as it falls, and quivers as it is through)
                val q = ownStretch(sim); val pull = if (sim.behind) holeBend(sim) else 0.0; val toHole = if (pull > 0) holesAround(sim.x, sim.z).minByOrNull { hypot(it.x - sim.x, it.z - sim.z) } else null
                if (toHole != null) Mat.compose(parent, 0, x, y, z, 0.0, if (sim.holeIn >= 0) sim.heading else kotlin.math.atan2(toHole.x - x, toHole.z - z), 0.0, Mat.XYZ, size * (1 - .38 * pull), size * (1 - .38 * pull), size * (1 + .7 * pull))   // (a black hole draws it out towards itself)
                else Mat.compose(parent, 0, x, y, z, 0.0, 0.0, 0.0, Mat.XYZ, size * (1 - .42 * q), size * (1 + q), size * (1 - .42 * q))
                uploadOne(orbMesh(x, y, z), parent)
            } else for (i in 0 until ORB_SLICES) {
                val off = (if (i == 0) -1.0 else 1.0) * size * hit * ORB_SPLIT; val ox = x + cos(sim.heading) * off; val oz = z - sin(sim.heading) * off
                u3(p, "uColor", keepHue(if (i == 0) Palette.ghost else Palette.shock)); u3(p, "uVeil", keepHue(if (i == 0) Palette.ghostVeil else Palette.shockVeil)); u1(p, "uFade", ((1.0 - .35 * hit) * body).toFloat() * fadeMul)
                place(parent, ox, y, oz, 0.0, 0.0, 0.0, size); uploadOne(orbMesh(ox, y, oz), parent)
            }
            u1(p, "uGlow", Visuals.OrbSphere.EMISSIVE * .8f)
        }
        u1(p, "uFade", fadeMul)
        if (follow) {
            val py = followOrbY(sim)
            val ck = orbCatchK(sim)
            if (ck < 0.0) {
                u3(p, "uColor", keepHue(Palette.followOrb)); u3(p, "uVeil", keepHue(Palette.followVeil))
                u1(p, "uInk", 1f)   // black ink flows in the red glass as well as the ripples
                place(parent, sim.foDrawX, py, sim.foDrawZ, 0.0, 0.0, 0.0, Visuals.OrbSphere.SIZE)
                uploadOne(orbMesh(sim.foDrawX, py, sim.foDrawZ), parent)
                u1(p, "uInk", 0f)
            } else {
                // Caught: the orb slides apart sideways into green and purple slices ONCE and back together (one smooth out-and-in, no jitter);
                // when it has formed again the lens kicks and it runs off (the simulation). Only the orb glitches.
                val rx = cos(sim.heading); val rz = -sin(sim.heading)
                val spread = orbCatchSpread(sim)                                                  // 0 -> 1 -> 0
                for (i in 0 until ORB_SLICES) {
                    val off = (if (i == 0) -1.0 else 1.0) * Visuals.OrbSphere.SIZE * spread * ORB_SPLIT
                    val ox = sim.foDrawX + rx * off; val oz = sim.foDrawZ + rz * off
                    // (a caught orb slides apart into a ghost-coloured and a shock-coloured half, each with that orb's ripples)
                    val ripple = if (spread < .08) Palette.followVeil else if (i == 0) Palette.ghostVeil else Palette.shockVeil
                    u3(p, "uColor", keepHue(if (spread < .08) Palette.followOrb else if (i == 0) Palette.ghost else Palette.shock)); u3(p, "uVeil", keepHue(ripple))
                    u1(p, "uFade", (1.0 - .35 * spread).toFloat() * fadeMul)
                    u1(p, "uInk", if (spread < .08) 1f else 0f)   // (the red orb keeps its ink until it has slid apart into the green and purple halves)
                    place(parent, ox, py, oz, 0.0, 0.0, 0.0, Visuals.OrbSphere.SIZE)
                    uploadOne(orbMesh(ox, py, oz), parent)
                }
                u1(p, "uFade", fadeMul); u1(p, "uInk", 0f)
            }
        }
        if (rivals && !e.ownOrbHidden) {
            // my own orb: the camera is behind it (the same look, my colour from the settings, or from the start list in a race with friends)
            u3(p, "uColor", keepHue(Palette.orbChoices[e.myOrbColour.mod(Palette.orbChoices.size)])); u3(p, "uVeil", keepHue(Palette.followVeil))
            u1(p, "uInk", 1f); u1(p, "uFade", fadeMul)
            orbCentre(sim, e.myOrbColour + 101)
            val fl = sim.race.flare; u1(p, "uGlow", Visuals.OrbSphere.EMISSIVE * .8f * (1f + .35f * fl.toFloat()))   // (the boost: it lights up before it goes)
            podOrb(oc[0], oc[1], oc[2], sim.heading, RIVAL_ORB_SIZE * (if (sim.race.turbo > 0) 1.2 else 1.0) * (1.0 + .12 * fl), orbCatchSpread(sim),
                ownLight(Palette.orbChoices[e.myOrbColour.mod(Palette.orbChoices.size)], .5 * boostLit(sim)), 1f)
        }
        if (rivals) for (rv in sim.rivals) {
            if (hypot(rv.x - sim.x, rv.z - sim.z) > RIVAL_SEE) continue
            // the Follow orb's own look in the rival's colour: glass, lemon ripples, black ink; boosting it swells; one that is out is faint
            // (one that has just been hit slides apart like a caught Follow orb)
            orbCentre(rv, rv.spec.slot * 77 + 5)
            val fl = rv.race.flare; u1(p, "uGlow", Visuals.OrbSphere.EMISSIVE * .8f * (1f + .35f * fl.toFloat()))
            podOrb(oc[0], oc[1], oc[2], rv.heading, RIVAL_ORB_SIZE * (if (rv.race.turbo > 0) 1.2 else 1.0) * (1.0 + .12 * fl), podSlide(rv.caughtT), ownLight(rivalColour(rv), .5 * boostLit(rv)), rv.dim)
        }
        u1(p, "uFade", fadeMul); u1(p, "uInk", 0f)
        GL.glDisable(GL.GL_CULL_FACE); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
        GL.glUseProgram(litProg)   // the code that follows sets litProg's uniforms without binding it again
    }

    /** The black holes: a plain black body and a tilted accretion veil (three faint glows turning slowly), exactly as before. */
    private fun drawBlackHoles(s: Simulation) {
        sight(s)?.let { r -> blackHole(r[0], r[1], r[2], r[3] / HOLE_RADIUS, s.elapsed, 0); return }
        if (s.mode != GameMode.FREEROAM || s.warp >= 0 || !Gallery.shows("holes")) return   // (in the hole: none drawn, as before 4.1.0)
        val t = s.elapsed
        var i = 0
        // entries and exits (4.1.0); the exit he has just come out of is left out until he is clear of it (he stands in its black body)
        for (h in holesAround(s.x, s.z)) {
            val d = hypot(h.x - s.x, h.z - s.z)
            if (d >= HOLE_SEE) continue
            if (i >= Visuals.BlackHole.MAX_VISIBLE) break
            val y = groundHeight(h.x, h.z) + HOLE_HEIGHT + sin(t * .6 + i) * Visuals.BlackHole.BOB
            blackHole(h.x, y, h.z, 1.0, t, i)
            i++
        }
    }
    /** One of them, [big] times as big as those in the wood. */
    private fun blackHole(x: Double, y: Double, z: Double, big: Double, t: Double, i: Int) {
        if (Visuals.BlackHole.BODY) {
            // The body: pure black and untouched by fog, so it reads from far away.
            material(litProg, BLACK, mode = 2, fogOn = 0f)
            place(parent, x, y, z, 0.0, 0.0, 0.0, HOLE_RADIUS * big)
            uploadOne(if (big > 1.0 || distSq(x, y, z) < 50.0 * 50.0) holeBody else holeMid, parent)
        }
        if (Visuals.BlackHole.VEILS) {
            // A tilted accretion veil: three faint, soft glows turning slowly.
            Mat.compose(parent, 0, x, y, z, 1.2 + sin(t * .2 + i) * .12, 0.0, .35 + sin(t * .15 + i * 2) * .1, Mat.XYZ, 1.0, 1.0, 1.0)
            for (r in holeRingColors.indices) {
                val spin = t * (.9 - r * .28) * (if (r % 2 == 1) -1 else 1); val size = Visuals.BlackHole.RING_SIZE[r] * big
                additiveVeil(holeRingColors[r], Visuals.BlackHole.RING_ALPHA[r], ringTex, parent, size, size, rz = spin, fogOn = 0f)
            }
        }
    }

    /** The warp's dots (the relics of the wormhole are gone; the dots stay, as before). */
    private fun drawWarpSpores(s: Simulation) {
        if (!Visuals.BlackHole.WARP_SPORES) return
        val w = warpEnvelope(s)
        if (w <= .002) return
        if (wormBase.isEmpty()) wormBase = paintSpores(WORM_COUNTS, 0)
        emitSpores(WORM_COUNTS, wormBase, s, s.elapsed, w, 0, .85) { _, _ -> 1.0 }
    }

    /** Euler rotation (z, then y, then x) with the sines and cosines supplied, so a whole sheet or ring computes them once. */
    private fun eulerApplyCs(v: DoubleArray, cx: Double, sx: Double, cy: Double, sy: Double, cz: Double, sz: Double) {
        var x = v[0]; var y = v[1]; var z = v[2]
        var nx = x * cz - y * sz; var ny = x * sz + y * cz; x = nx; y = ny
        nx = x * cy + z * sy; val nz = -x * sy + z * cy; x = nx; z = nz
        ny = y * cx - z * sx; val nz2 = y * sx + z * cx; y = ny; z = nz2
        v[0] = x; v[1] = y; v[2] = z
    }

    private fun wrap(anchor: Double, centre: Double) = centre + ((((anchor - centre) % WINDOW) + WINDOW * 1.5) % WINDOW) - WINDOW / 2
    private fun bounce(u: Double, h: Double): Double = when {
        u < .45 -> { val k = u / .45; h * (1 - k * k) }
        u < .75 -> { val k = (u - .45) / .3; h * .35 * 4 * k * (1 - k) }
        u < .92 -> { val k = (u - .75) / .17; h * .12 * 4 * k * (1 - k) }
        else -> { val k = (u - .92) / .08; h * .04 * 4 * k * (1 - k) }
    }

    private fun paintSpores(counts: IntArray, seed: Int): FloatArray {
        val total = counts[0] + counts[1] * SHEET_N * SHEET_N + counts[2] * RING_N
        val out = FloatArray(total * 3)
        for (i in 0 until total) {
            val group = i / 40
            val mono = rnd((group + seed * 17).toDouble(), 41.0) < .45
            val ci = floor(rnd(if (mono) (group + seed * 17).toDouble() else (i + seed * 1000).toDouble(), 42.0) * 8).toInt()
            val c = Palette.odd[min(7, ci)]
            out[i * 3] = c[0]; out[i * 3 + 1] = c[1]; out[i * 3 + 2] = c[2]
        }
        return out
    }

    private fun emitSpores(counts: IntArray, base: FloatArray, s: Simulation, t: Double, w: Double, seed: Int, size: Double, reveal: (Int, Int) -> Double) {
        var n = 0
        val sz = size * tan(Math.toRadians(FOV / 2.0))
        val col = FloatArray(3)
        fun put(x: Double, y: Double, z: Double, light: Double) {
            if (n * 3 + 2 >= base.size) return
            val f = (light * w).toFloat()
            col[0] = base[n * 3] * f; col[1] = base[n * 3 + 1] * f; col[2] = base[n * 3 + 2] * f
            bWarpSpores.add(x, y, z, sz, sz, col, 1.0)
            n++
        }
        val off = seed * 1000.0
        for (i in 0 until counts[0]) {
            val period = 3.4 + rnd(i + off, 21.0) * 2.6
            val tau = t / period + rnd(i + off, 22.0) * 10
            val cycle = floor(tau); val u = tau - cycle
            val key = i * 7 + cycle * 131 + off
            val x = wrap(rnd(key, 23.0) * 4000, s.x) + sin(t * 1.3 + i) * .4
            val z = wrap(rnd(key, 24.0) * 4000, s.z) + cos(t * 1.1 + i) * .4
            val height = 5 + rnd(key, 25.0) * 11
            put(x, groundHeight(x, z) + .15 + bounce(u, height), z, min(1.0, u * 10) * min(1.0, (1 - u) * 6) * reveal(0, i))
        }
        val v = DoubleArray(3)
        for (sh in 0 until counts[1]) {
            val ax = wrap(rnd(sh + off, 31.0) * 4000, s.x); val az = wrap(rnd(sh + off, 32.0) * 4000, s.z)
            val ay = groundHeight(ax, az) + 3 + rnd(sh + off, 33.0) * 8
            val ex = rnd(sh + off, 34.0) * 6.3 + t * .05; val ey = rnd(sh + off, 35.0) * 6.3; val ez = rnd(sh + off, 36.0) * 6.3 + t * .04
            val shown = reveal(1, sh)
            val cx = cos(ex); val sx = sin(ex); val cy = cos(ey); val sy = sin(ey); val cz = cos(ez); val sz = sin(ez)
            for (gx in 0 until SHEET_N) for (gz in 0 until SHEET_N) {
                val lx = (gx - (SHEET_N - 1) / 2.0) * 1.1; val lz = (gz - (SHEET_N - 1) / 2.0) * 1.1
                val ripple = sin(hypot(lx, lz) * .9 - t * 2.4 + sh) * .8 + sin(lx * .6 + t * 1.1) * .3
                v[0] = lx; v[1] = ripple; v[2] = lz; eulerApplyCs(v, cx, sx, cy, sy, cz, sz)
                put(ax + v[0], ay + v[1], az + v[2], (.75 + sin(t * 2 + gx * .7 + gz * .5) * .25) * shown)
            }
        }
        for (r in 0 until counts[2]) {
            val ax = wrap(rnd(r + off, 51.0) * 4000, s.x); val az = wrap(rnd(r + off, 52.0) * 4000, s.z)
            val ay = groundHeight(ax, az) + 2 + rnd(r + off, 53.0) * 10
            val ex = rnd(r + off, 54.0) * 6.3; val ey = rnd(r + off, 55.0) * 6.3 + t * .1; val ez = rnd(r + off, 56.0) * 6.3
            val rad = 2.4 + rnd(r + off, 57.0) * 2 + sin(t * .8 + r) * .9
            val shown = reveal(2, r)
            val cx = cos(ex); val sx = sin(ex); val cy = cos(ey); val sy = sin(ey); val cz = cos(ez); val sz = sin(ez)
            for (k in 0 until RING_N) {
                val a = (k.toDouble() / RING_N) * PI * 2 + t * (.6 + r * .15) * (if (r % 2 == 1) -1 else 1)
                val rise = if (r % 2 == 1) (k.toDouble() / RING_N - .5) * 5 else sin(k * .9 + t * 2) * .35
                v[0] = cos(a) * rad; v[1] = rise; v[2] = sin(a) * rad; eulerApplyCs(v, cx, sx, cy, sy, cz, sz)
                put(ax + v[0], ay + v[1], az + v[2], (.8 + sin(t * 3 + k) * .2) * shown)
            }
        }
    }

    // ---- per-frame instance assembly (culling, crown LOD, shockwave dissolve) ----
    private fun isCrownKind(kind: Int): Boolean = kind in CROWN_KINDS || kind in CROWN_FAR_KINDS
    private fun farCrownKind(kind: Int): Int {
        val variant = CROWN_KINDS.indexOf(kind)
        return if (variant >= 0) CROWN_FAR_KINDS[variant] else kind
    }

    private fun emit(kind: Int, src: FloatArray, off: Int) {
        val b = bufs[kind]
        b.position(counts[kind] * 16); b.put(src, off, 16); if (way != 0f) b.put(counts[kind] * 16 + 7, way); counts[kind]++
    }

    /** The left, right, bottom, top and near planes of the view [m] (column-major), pointing inwards. */
    private fun frustumPlanes(m: FloatArray, out: FloatArray) {
        for (p in 0 until 5) {
            val row = p / 2; val sign = if (p % 2 == 0) 1f else -1f
            for (c in 0..3) out[p * 4 + c] = m[c * 4 + 3] + sign * m[c * 4 + row]
        }
    }

    /** False only when the box lies wholly outside one of the planes. */
    private fun boxInView(pl: FloatArray, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float): Boolean {
        for (p in 0 until 5) {
            val a = pl[p * 4]; val b = pl[p * 4 + 1]; val c = pl[p * 4 + 2]
            if (a * (if (a >= 0) x1 else x0) + b * (if (b >= 0) y1 else y0) + c * (if (c >= 0) z1 else z0) + pl[p * 4 + 3] < 0f) return false
        }
        return true
    }

    private fun treeInView(p: Prop): Boolean {
        val box = p.box
        if (p.boxEpoch != meshEpoch) {
            for (b in 0..1) for (a in 0..2) { box[b * 6 + a] = Float.MAX_VALUE; box[b * 6 + 3 + a] = -Float.MAX_VALUE }
            for (i in p.kinds.indices) {
                val local = meshes[farCrownKind(p.kinds[i])].bounds
                if (local[0] > local[3]) continue
                val o = i * 16; val b = if (i == 2) 6 else 0
                for (corner in 0..7) {
                    val x = local[if (corner and 1 == 0) 0 else 3]; val y = local[if (corner and 2 == 0) 1 else 4]; val z = local[if (corner and 4 == 0) 2 else 5]
                    for (a in 0..2) {
                        val v = p.m[o + a] * x + p.m[o + 4 + a] * y + p.m[o + 8 + a] * z + p.m[o + 12 + a]
                        box[b + a] = min(box[b + a], v); box[b + a + 3] = max(box[b + a + 3], v)
                    }
                }
            }
            p.boxEpoch = meshEpoch
        }
        val r = CULL_MARGIN
        fun seen(b: Int) = box[b] <= box[b + 3] && (boxInView(viewPlanes, box[b] - r, box[b + 1] - r, box[b + 2] - r, box[b + 3] + r, box[b + 4] + r, box[b + 5] + r)
            || mirrorInView && boxInView(mirrorPlanes, box[b] - r, box[b + 1] - r, box[b + 2] - r, box[b + 3] + r, box[b + 4] + r, box[b + 5] + r))
        // (each by itself, 8.8.0: of a tree close by the crown is mostly over the picture, and of one beside him often only the crown is in it)
        p.parts = (if (seen(0)) 1 else 0) or (if (seen(6)) 2 else 0)
        return p.parts != 0
    }

    /** Which trees and stones are in the view, the nearest first ([depthBuckets]), and how far off each is. */
    private fun sortTrees(s: Simulation, cam: CameraPose) {
        val fwx = cam.tx - cam.ex; val fwz = cam.tz - cam.ez
        val fl = hypot(fwx, fwz).coerceAtLeast(1e-6)
        val reach = if (onCourse) TREES_WHOLE else fogReach() + 8 + Gallery.fogPush
        frustumPlanes(vp, viewPlanes)
        for (b in depthBuckets) b.clear()
        for (pi in props.indices) { val p = props[pi]
            p.offScreen = false; p.inView = false
            val dx = p.x - cam.ex; val dz = p.z - cam.ez
            val dist = sqrt(dx * dx + dz * dz); p.far = dist
            if (dist > reach) continue
            if (cullBehind && (dx * fwx + dz * fwz) / fl < -12) continue
            val age = s.elapsed - p.clearedAt   // -infinity for a tree the shockwave never touched
            if (age >= SHOCKWAVE_DISSOLVE) continue
            // A tree the wave is throwing about leaves its box, so it is always drawn.
            if (age < 0 && !treeInView(p)) { p.offScreen = true; continue }
            p.inView = true; depthBuckets[(dist / reach * depthBuckets.size).toInt().coerceIn(0, depthBuckets.size - 1)].add(p)
        }
    }

    /** One tree or stone as it stands ([m]; of it these [parts]), or as a wave throws it about, into the batches of its parts. */
    private fun emitTree(s: Simulation, p: Prop, m: FloatArray, parts: Int) {
        val age = s.elapsed - p.clearedAt; if (age < 0) { for (i in p.kinds.indices) if (parts and (if (i == 2) 2 else 1) != 0) emit(farCrownKind(p.kinds[i]), m, i * 16); return }
        val k = min(1.0, age / SHOCKWAVE_DISSOLVE)
        // The wave shoves it into the depth, tips it over and rips it out of the ground.
        shockMatrix(tg, s, p.id, m[12].toDouble(), m[13].toDouble(), m[14].toDouble(), k)
        for (i in p.kinds.indices) {
            val kd = p.kinds[i]
            if (kd == K_SHADOW) {
                // The contact-shadow disc lies flat on the ground: tipped over with the tree it would stand up as a dark wall.
                // It stays where it is and shrinks away at the start of the dissolve.
                val f = (1 - smoothRange(k, 0.0, .5)).toFloat()
                if (f <= 0f) continue
                System.arraycopy(m, i * 16, tmp2, 0, 16)
                for (j in 0..2) { tmp2[j] *= f; tmp2[8 + j] *= f }
                emit(farCrownKind(kd), tmp2, 0)
                continue
            }
            TreeStand.carry(tmp2, tg, m, i * 16)
            emit(farCrownKind(kd), tmp2, 0)
        }
    }

    /** What the shaders are told of the tree that is being put into the batches: 1 + how far it is on its way over into its card (0: nothing). And: the eye was put somewhere else, so none is on its way. */
    private var way = 0f; private var swapAtOnce = true
    /** What is drawn of them: the whole trees, and the cards of the others. */
    private fun fillInstances(s: Simulation, cam: CameraPose) {
        counts.fill(0); val reach = if (onCourse) TREES_WHOLE else fogReach() + 8 + Gallery.fogPush
        // Near trees first: what they cover is rejected by the depth test before it is shaded.
        // (whole trees: nothing of one so near, its top 24 m up included, reaches the distance where they begin to dissolve)
        val fade = if (onCourse) TREES_WHOLE - 9.0 else min(fogFar.toDouble(), fogReach() + 5 + Gallery.fogPush); var whole = sqrt(max(0.0, fade * fade - 24.0 * 24.0)) - 7.0
        // From here on each is its own picture; the place where that begins only ever moves slowly, so no tree changes at once.
        val drawn = cards.ready && cardP != 0; val want = (if (onCourse) CARDS_FROM_COURSE else CARDS_FROM)[pp.lite.coerceIn(0, 4)].toFloat(); swapFrom = if (!drawn) 1e6f else if (swapFrom <= 0f || swapFrom > 1e5f || abs(want - swapFrom) > 25 || unseen) want else swapFrom + (want - swapFrom).coerceIn(-frameDt.toFloat() * 2, frameDt.toFloat() * 2)
        swapTo = swapFrom + (if (onCourse) SWAP_COURSE else SWAP); if (onCourse) whole = min(whole, swapFrom.toDouble()); cardN = 0; cardBuf.clear()
        // In the wood each tree goes over by itself, in a moment, when he comes by the middle of that stretch (8.8.1; until then by how far off it was: whoever stood still saw the trees that stood right there in dots).
        val middle = swapFrom + SWAP / 2; val step = (frameDt / SWAP_TIME).toFloat(); val once = swapAtOnce || unseen || covering || landing; swapAtOnce = false
        // One that comes near is put there as its card showed it: turned with that side to the eye. (Not one that was near from the first: it stands as it stood.)
        for (pi in props.indices) { val p = props[pi]; val c = p.card ?: continue; val away = drawn && p.far >= (if (onCourse) swapTo else middle + (if (p.away) -SWAP_BACK else SWAP_BACK))
            if (!onCourse) { val to = if (away) 1f else 0f; p.mix = if (p.mix < 0f || once || !p.inView) to else if (p.mix < to) min(to, p.mix + step) else max(to, p.mix - step) }
            if (away) p.away = true else if (p.away) { p.away = false; val t = p.turned ?: FloatArray(p.m.size).also { p.turned = it }; TreeCards.turn(t, p.m, cam.ex - p.x, cam.ez - p.z, c[9].toInt()); p.seen = t } }
        // First those that are whole (and the stones, and what a wave throws about), then those on their way over; and the cards, from where they begin on.
        for (group in 0..1) { for (bucket in depthBuckets) for (pi in bucket.indices) { val p = bucket[pi]
            val card = p.card; val g = if (s.elapsed >= p.clearedAt || card == null) 0 else if (!onCourse && p.mix >= 1f) 2 else if (p.far < whole && (onCourse || p.mix <= 0f)) 0 else if (onCourse && p.far >= swapTo) 2 else 1
            way = if (onCourse || card == null || !drawn) 0f else if (s.elapsed >= p.clearedAt) 1f else 1f + max(0f, p.mix)
            if (group == 1 && g > 0 && card != null) { if (!onCourse && drawn && p.mix > 0f && cardN < TreeCards.MOST) { cardBuf.put(card); cardBuf.put(cardN * TreeCards.FLOATS + 9, card[9] + TreeCards.SIDES * (1 + Math.round(p.mix * 255))); cardN++ }; if (g == 2 && !feat.shadows) emit(K_SHADOW, p.m, 16) }
            if (g == group) emitTree(s, p, p.seen, p.parts)
        }; if (group == 0) System.arraycopy(counts, 0, nearCounts, 0, KINDS) }
        cardBuf.position(0); way = 0f
    }

    /** What throws a shadow, for a map that is due: the trees of the view, near and far, and those beyond it. */
    private fun fillCasters(s: Simulation, cam: CameraPose) {
        counts.fill(0); val fwx = cam.tx - cam.ex; val fwz = cam.tz - cam.ez; val fl = hypot(fwx, fwz).coerceAtLeast(1e-6); val reach = if (onCourse) TREES_WHOLE else fogReach() + 8 + Gallery.fogPush
        for (bucket in depthBuckets) for (pi in bucket.indices) emitTree(s, bucket[pi], bucket[pi].m, 3)
        // Shadow casters beyond the view. The light shines from ahead, so a tree 60 m away still throws its shadow (and a
        // dark gap in the beams) over the ground near the runner. Culling such trees with the visible set made that shadow
        // pop into the beams the moment the tree came into view. They are added here for the shadow map only.
        val lx = moonDirV[0].toDouble(); val lz = moonDirV[2].toDouble()
        val ll = hypot(lx, lz).coerceAtLeast(1e-6)
        val extraReach = SHADOW_FADE_END + 4.0   // beyond this the casters have faded away completely
        val sideMax = feat.shadowExtent + 8.0   // beyond this sideways (crown radius included) a tree cannot touch the shadow map
        for (pass in 0..1) {
            // Pass 0: the playable window (minus what is already in the visible set). Pass 1: the shadow ring, never drawn otherwise.
            for (p in (if (pass == 0) props else shadowRing)) {
                val dx = p.x - cam.ex; val dz = p.z - cam.ez
                val dist = sqrt(dx * dx + dz * dz)
                if (pass == 1 && pp.lite >= 2 && thinBit(p) == 1) continue   // (low-end level 2: half the trees that only cast shadows from beyond the window; the same half every frame, so no shadow flickers)
                val offScreen = pass == 0 && p.offScreen   // would be in the view's set but for the view itself: casts exactly as if it were
                if (pass == 0 && !offScreen && dist <= reach && (!cullBehind || (dx * fwx + dz * fwz) / fl >= -12)) continue   // already in the visible set
                // A tree the shockwave has taken away casts no shadow from the window or the shadow ring either (a visible dissolving
                // tree is in the visible set above, moved). One still standing, even if already marked for the wave, keeps its shadow.
                if (s.elapsed >= p.clearedAt) continue
                if (!offScreen) {
                    val ax = dx - aheadX; val az = dz - aheadZ; val far = sqrt(ax * ax + az * az)   // (from the middle of the map)
                    if (far > extraReach) continue
                    if (far > feat.shadowExtent && (ax * lx + az * lz) / (ll * far.coerceAtLeast(1e-6)) < .2) continue   // only trees on the light's side matter
                    if (abs(-ax * lz + az * lx) / ll > sideMax) continue
                }
                for (i in p.kinds.indices) {
                    val kd = p.kinds[i]
                    if (kd == K_SHADOW) continue
                    emit(farCrownKind(kd), p.m, i * 16)
                }
            }
        }
        System.arraycopy(counts, 0, shadowCounts, 0, KINDS)
    }

    /** A fixed half of the trees, picked by where they stand (not by their order, which changes as the window moves). */
    private fun thinBit(p: Prop): Int = (p.x * 7.31 + p.z * 13.17).toInt() and 1

    private fun smoothRange(x: Double, a: Double, b: Double): Double {
        if (x <= a) return 0.0
        if (x >= b) return 1.0
        val t = (x - a) / (b - a)
        return t * t * (3 - 2 * t)
    }

    // ---- sprites ----
    private fun buildSprites(s: Simulation, e: GameEngine) {
        bForestLights.clear(); bPollenGlow.clear(); bPollenCore.clear(); bOrbHalo.clear(); bHoleGlow.clear(); bLeafGlow.clear()
        bRace.clear(); bRaceFlat.clear(); bSmoke.clear()
        val t = s.elapsed
        if (s.mode.pod && !Gallery.active) { buildRace(s, e, t) }
        // (the element viewer builds only the sprites of the layers on show; outside it every layer is on)
        if (Visuals.ForestLights.ON && Gallery.shows("lights")) buildForestLights(s, e, t)
        // Christmas: the falling snow is part of the air, the bulbs belong to the pines (so a single pine in the element viewer has them too)
        if (Gallery.shows("atmos")) { if (xmas) buildSnow(s, t) else if (Visuals.Pollen.ON) buildPollen(s, e, t) }
        if (xmas && Gallery.shows("trees")) buildXmasLights(s, e.camera, t)
        if (Visuals.OrbHalo.ON && Gallery.shows("orbs")) buildOrbHalos(e)
        if (onVolcano()) { val v = com.woodlandweave.run.world.Volcano; lavaAir(v.built.field.pools, v.shiftX(s.x), v.shiftZ(s.z), 150.0, caveHere, e.camera, t) }
        if (Visuals.BlackHole.GLOW && Gallery.shows("holes")) buildBlackHoleGlow(s, t)
        if (Visuals.GateRing.ON && Visuals.GateRing.GLOW && Gallery.shows("gates")) buildGateGlow(s, e, t)
        if (Visuals.DayGate.ON && Gallery.shows("daygates")) buildDayGateGlow(s, e, t)
        if (Visuals.Relic.ON && Gallery.shows("relics")) buildRelicSprites(s, e, t)
    }

    // ---- the race ----
    /**
     * The air of a land (gl/Air.kt) laid over the hour's own. On a course wholly: its look, its reach. In the wilds only its hue, by how open the land is: the old wood keeps the glowing fog it
     * always had, the other lands' fog leans towards their own horizon, and their sky opens over it.
     */
    /** Whose hour it is in the running modes: the land he is in, once most of what is round him is that land's (at a border it does not go to and fro). */
    private var hourLand = 0
    /** The hour of the place that is in the picture (LookSpec.hour); [jumped]: it is another place than in the last picture. */
    private fun ownHour(jumped: Boolean): Double {
        val set = if (onCourse) engine.settings.raceTimeOfDay else engine.settings.timeOfDay; if (set >= 0) return set.toDouble()   // (only the tools that make pictures of the game set one)
        if (onCourse) return RaceTrack.world.look(engine.lookArc).hour
        val q = shareHere.indices.maxByOrNull { shareHere[it] } ?: 0; if (jumped || dayCyc < 0 || shareHere[q] > .62f) hourLand = q
        return CourseCatalog.specs[hourLand].look.hour
    }

    /** Night cool and blue, dawn and dusk gold over blue shade, day a touch warm ([k]: how much day, [tw]: twilight; none in a cave or in Survive's red). */
    private fun hourColours(k: Float, tw: Float, amount: Float) {
        val night = (1f - k * 2.2f).coerceIn(0f, 1f); val day = ((k - .55f) / .45f).coerceIn(0f, 1f)
        for (c in 0..2) {
            pp.gradeLow[c] = amount * (night * NIGHT_LOW[c] + tw * DUSK_LOW[c] + day * DAY_LOW[c])
            pp.gradeHigh[c] = amount * (night * NIGHT_HIGH[c] + tw * DUSK_HIGH[c] + day * DAY_HIGH[c])
        }
        pp.gradeSat = amount * (.04f * day + .05f * tw - .03f * night)
    }
    private val NIGHT_LOW = floatArrayOf(-.07f, -.01f, .08f); private val NIGHT_HIGH = floatArrayOf(-.03f, 0f, .035f)
    private val DUSK_LOW = floatArrayOf(-.035f, -.005f, .06f); private val DUSK_HIGH = floatArrayOf(.08f, .015f, -.08f)
    private val DAY_LOW = floatArrayOf(-.02f, .005f, .02f); private val DAY_HIGH = floatArrayOf(.025f, .012f, -.02f)

    private fun landAir(k: Float, tw: Float) {
        pp.cave = 0f; cf.cave = 0f
        if (onCourse) { courseAir(k, tw); return }
        val wood = landShare[0]; val open = 1f - wood
        if (open > .003f && wholeWorld) {
            var hz = FloatArray(3); var sk = FloatArray(3); var gr = FloatArray(3)
            for (q in 1 until landShare.size) { val a = landShare[q] / open; if (a < .002f) continue; val o = Air.open(CourseCatalog.specs[q].look, k, tw); for (c in 0..2) { hz[c] += a * o.fog[c]; sk[c] += a * o.shade[c]; gr[c] += a * o.ground[c] } }
            // (Survive's red dark is its own everywhere)
            val w = open * (1f - red)
            val ash = landShare[Wilds.VOLCANIC] * (1f - red)   // (smoke and soot hang over the volcano's land)
            fog = Air.tint(fog, Air.deepen(hz, 2.6f), .11f * w * (1f - ash)); fog = Air.tint(fog, Palette.smog, .85f * ash); sky = Air.tint(sky, Palette.smog, .55f * ash); for (c in 0..2) { fog[c] *= 1f - .40f * ash; sky[c] *= 1f - .20f * ash }; if (ash > .003f) { val m = Air.tint(moonCol, Palette.smokeSun, .75f * ash); moonCol = FloatArray(3) { m[it] * (1f - .25f * ash) } };  sky = Air.tint(sky, Air.deepen(sk, 1.6f), .24f * w); groundC = Air.tint(groundC, gr, .45f * w)
            // out of the wood the shade is lighter: a slope in the shadow stays a slope
            hemi *= 1f + (.70f + .60f * snowHere) * w
        }
        airLight = sky; zenith = FloatArray(3) { fog[it] + (sky[it] * .80f - fog[it]) * .75f }
        air[1] = (.10f + .75f * open) * (1f - .8f * red); air[2] = 2.4f; air[3] = if (!wholeWorld || !Visuals.FAR_HILLS) 0f else (1f - .75f * red)
        // his head under water: it is the water he looks through, blue-green and near
        val wet = if (!wholeWorld) 0.0 else ramp(-.05, .30, wilds.over(engine.camera))
        if (wet > 0) {
            val w = wet.toFloat(); val l = .16f + hemi * .80f; val deep = floatArrayOf((.006f + sky[0] * .02f) * l, (.105f + sky[1] * .10f) * l, (.135f + sky[2] * .10f) * l)
            fog = Palette.mix(fog, deep, w); sky = Palette.mix(sky, FloatArray(3) { deep[it] * 1.5f }, w); airLight = sky; zenith = Palette.mix(zenith, deep, w); groundC = Palette.mix(groundC, deep, w * .7f)
            moonI *= 1f - .55f * w; fogNear += (.6f - fogNear) * w; fogFar += (15f - fogFar) * w; air[1] *= 1f - w; air[3] *= 1f - w
        }
        Air.ridges(fog, sky, 1f, ridge)
    }

    private fun courseAir(k: Float, tw: Float) {
        val e = engine; val look = RaceTrack.world.look(e.lookArc); course.feel(RaceTrack.world, e.lookArc); val o = Air.open(look, k, tw); val sun = Palette.linear(look.sun)
        fog = o.fog; sky = o.sky; groundC = o.ground; airLight = o.shade
        hemi = .95f + .25f * k
        moonCol = FloatArray(3) { moonCol[it] * (.35f + .65f * sun[it]) }
        moonI *= 1f + .35f * k
        val d = e.eyeDark.toFloat()
        fogNear = (look.fogNear * (.55 + .45 * k)).toFloat(); fogFar = (look.fogFar * (.62 + .38 * k)).toFloat()
        // the developer's Racer fog slider: from the course's own clear air (0) down to the running modes' dense fog (1), evenly for the eye (by ratio, not by metres)
        val haze = Tuning.raceFog.coerceIn(0.0, 1.0)
        fogFar = (fogFar * (RACE_FOG_DENSE / fogFar).pow(haze)).toFloat(); fogNear = min(fogNear.toDouble(), fogNear * (RACE_FOG_DENSE * .12 / fogNear).pow(haze)).toFloat()
        zenith = FloatArray(3) { sky[it] * (.62f + .10f * k) }
        // Deep in a cave the air is the rock's: dark, and nearer - for what is in the cave (CourseShaders' air). The day outside stays as it is: it is what shines in at the mouths.
        val rock = Palette.linear(look.rockDark); val glow = Palette.linear(look.crystal)
        cf.cave = d; cf.deep = FloatArray(3) { rock[it] * .10f + glow[it] * .016f + .002f }
        // the beams there are those the shadow map lets in; without one there are none
        if (shadowActive) { pp.cave = d; pp.shaftScale *= 1f + CAVE_DUST * d } else pp.shaftScale *= 1f - d
        air[1] = 1f; air[2] = (7.0 - 5.6 * haze).toFloat(); air[3] = if (Visuals.FAR_HILLS) 1f else 0f
        Air.ridges(fog, sky, .9f, ridge)
        // the beams and the thresholds were made for a dark wood: in the open they would only wash the picture out
        pp.shaftScale *= .40f; pp.bloomScale *= .92f; pp.exposureScale *= 1.02f
    }
    /** The daylight that gets into a shade ([Air.fill]), and how much of a day it is (0..1). */
    private var fill = FloatArray(3); private var dayIn = 0f
    private var airLight = FloatArray(3); private var zenith = FloatArray(3); private val air = FloatArray(4); private val ridge = FloatArray(9); private val landShare = FloatArray(Wilds.LANDS).also { it[0] = 1f }
    private val horizon = Horizon(); private var horizonTex = 0; private var horizonSent = -1; private var horizonMade = false

    /** Brings the panorama of where the eye is to the GPU (a new one about every 12 m). */
    private fun panorama(cam: CameraPose, dt: Double) {
        if (!Visuals.FAR_HILLS) { air[0] = .5f; return }
        if (onCourse) { val t = RaceTrack.world.terrain; horizon.follow(t, cam.ex, cam.ey, cam.ez, dt, fogFar * .85, min(1.0, RaceTrack.world.look(engine.lookArc).trees * 1.6), { x, z -> t.height(x, z) }, !engine.playing) }
        else horizon.follow(Wilds, cam.ex, cam.ey, cam.ez, dt, 0.0, 1.0, { x, z -> Wilds.land(x, z) }, !engine.playing)
        air[0] = .25f + .5f * horizon.mix
        if (horizonTex == 0) { val id = IntArray(1); GL.glGenTextures(1, id, 0); horizonTex = id[0]; horizonSent = -1; horizonMade = false }
        GL.glActiveTexture(GL.GL_TEXTURE0 + Light.HORIZON_UNIT); GL.glBindTexture(GL.GL_TEXTURE_2D, horizonTex)
        if (horizonSent != horizon.version) LoadLog.load(LoadLog.Load.HORIZON) {
            LoadLog.up(horizon.rows.size * 4); horizonSent = horizon.version; val b = GlUtil.floatBuffer(horizon.rows.size); b.put(horizon.rows).position(0)
            GL.glPixelStorei(GL.GL_UNPACK_ALIGNMENT, 4)
            if (!horizonMade) GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA16F, Horizon.N, 2, 0, GL.GL_RGBA, GL.GL_FLOAT, b) else GL.glTexSubImage2D(GL.GL_TEXTURE_2D, 0, 0, 0, Horizon.N, 2, GL.GL_RGBA, GL.GL_FLOAT, b)
            if (!horizonMade) { horizonMade = true
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_REPEAT); GL.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE) }
        }
        GL.glActiveTexture(GL.GL_TEXTURE0)
    }

    /** The air's colour where the eye is (for the orbs and the glows): in a cave the cave's. */
    private fun airHere() = if (cf.cave > .001f) Palette.mix(fog, cf.deep, cf.cave) else fog

    /** The light the air takes from the sun round it (the wood has its beams for that). */
    private fun sunGlow(c: Int) = moonCol[c] * moonI * (if (onCourse) .050f else .012f * (1f - landShare[0]))

    /** This frame, for the course's shaders. */
    private fun fillFrame(e: GameEngine, cam: CameraPose) {
        val f = cf
        System.arraycopy(vp, 0, f.vp, 0, 16); System.arraycopy(pp.invVp, 0, f.invVp, 0, 16); frustumPlanes(vp, f.planes)
        f.camX = cam.ex.toFloat(); f.camY = cam.ey.toFloat(); f.camZ = cam.ez.toFloat(); f.time = (animT % 3600.0).toFloat(); f.encode = encode
        f.fog = fog; f.sky = airLight; f.bounce = groundC; f.fogNear = fogNear; f.fogFar = fogFar; f.hemi = hemi; f.snow = if (xmas) 1f else 0f; f.bulbs = if (bulbs.any) POOL_LIGHT else 0f; f.fill = fill; f.day = dayIn; f.lights = lights
        val k = dayLevel.toFloat()
        f.night = (1f - k * 2.2f).coerceIn(0f, 1f) * (if (onCourse) 1f else 1f - landShare[0]); f.horizonTex = horizonTex; f.cloud = (.35f + .65f * k) * (if (onCourse) 1f else 0f); f.disc = if (onCourse) 1f else .25f * (1f - red)
        for (i in 0..2) { f.sun[i] = moonCol[i] * moonI; f.sunDir[i] = moonDirV[i] }
        f.zenith = zenith; System.arraycopy(air, 0, f.air, 0, 4); System.arraycopy(ridge, 0, f.ridge, 0, 9)
        for (i in 0..2) f.sunGlow[i] = sunGlow(i)
        f.pulse = sin(animT * 2.4).toFloat()
        f.lamp[0] = e.lampX.toFloat(); f.lamp[1] = e.lampY.toFloat(); f.lamp[2] = e.lampZ.toFloat(); f.lampI = e.lampIntensity.toFloat() * lampDay; f.lampCol = lampTint; f.lampSoft = feat.lampSoft
        f.localPos = localLightPositions; f.localColor = localLightColors
        val sm = shadow
        if (sm != null && shadowActive) { f.shadowTex = sm.tex[0]; f.crownTex = crownMap!!.tex[crownFront]; f.shadowVp = sm.vp[0]; f.shadowTexel = 1f / sm.res; f.shadowMid = shadowMid; f.crownMid = crownMid; f.crownScale = crownScale; f.crownShift = crownShift; f.shadowK = min(1f, pp.tune.shadows) } else { f.shadowTex = 0; f.shadowVp = null }
        if (onCourse) course.shadeOfHills(RaceTrack.world, moonDirV, if (shadowActive) f.shadowK else 0f, frameDt) else Footing.patch?.let { course.shadeOfHills(it, moonDirV, if (shadowActive) f.shadowK else 0f, frameDt) }
        f.detail = if (pp.lite >= 3) .45f else if (pp.lite >= 2) .65f else 1f
        f.treeFar = min(fogFar * .92f, if (pp.lite >= 3) 280f else if (pp.lite >= 2) 400f else 720f)
    }

    /** The orbs' tails, the light where the way parts, the spray at the foot of a fall. (The way itself, its edges and its marks are the ground's: CourseRenderer.) */
    private fun buildRace(s: Simulation, e: GameEngine, t: Double) {
        val w = RaceTrack.world
        // where a way leaves the course and where it comes back: a beacon, seen from far
        for ((bi, b) in w.route.branches.withIndex()) {
            val c = when (w.spec.branches[bi].level) { com.woodlandweave.run.world.Level.HIGH -> Palette.forkHigh; com.woodlandweave.run.world.Level.LOW -> Palette.forkLow; else -> Palette.forkCover }
            for (i in intArrayOf(min(26, b.n - 1), max(0, b.n - 27))) {
                val d = hypot(b.x[i] - s.x, b.z[i] - s.z); if (d > 420) continue
                for (side in -1..1 step 2) for (h in 0 until 5) {
                    val px = b.x[i] - b.tz[i] * side * (b.half[i] + 1.0); val pz = b.z[i] + b.tx[i] * side * (b.half[i] + 1.0)
                    bRace.add(px, b.y[i] + 1.0 + h * 1.5, pz, 1.7 - h * .2, 2.4, c, (.42 - h * .06) * (.8 + .2 * sin(t * 3 - h * .8)))
                }
            }
        }
        for (f in w.placed.falls) {
            if (hypot(f.x - s.x, f.z - s.z) > 170) continue
            for (k in 0 until 7) { val u = (k - 3) / 3.0 * f.half * .8; bRace.add(f.x - f.dz * u, f.y + 1.0 + .4 * sin(t * 2 + k), f.z + f.dx * u, 6.0, 3.4, Palette.spray, .13, 1.0) }
        }
        w.lava?.let { lavaAir(it.pools, 0.0, 0.0, 1500.0, engine.eyeDark, e.camera, t) }
        // the orbs are drawn by drawFlowOrbsPass, their halos by buildOrbHalos; here the comet tail of light each leaves behind (in the orb's own light shade while boosting)
        if (!e.ownOrbHidden) orbTail(s, s, Palette.orbChoices[e.myOrbColour.mod(Palette.orbChoices.size)], 1.0, 0, t)
        if (!e.flying) for (rv in s.rivals) if (hypot(rv.x - s.x, rv.z - s.z) < RIVAL_SEE) orbTail(s, rv, rivalColour(rv), rv.dim.toDouble(), rv.spec.slot, t)
    }

    private fun onVolcano() = !onCourse && wholeWorld && Footing.patch?.hot == true
    /**
     * The air of a volcano: smoke that rises out of the crater and the chasms, leans with the wind and thins out; sparks over the lava near by; and flakes of ash sinking round the eye.
     */
    private fun lavaAir(pools: List<DoubleArray>, sx: Double, sz: Double, seen: Double, under: Double, cam: CameraPose, t: Double) {
        val few = if (pp.lite >= 2) .5 else 1.0
        for ((k, p) in pools.withIndex()) {
            val px = p[0] + sx; val pz = p[2] + sz; val d = hypot(px - cam.ex, pz - cam.ez); val big = p[3] > 70
            if (!big && d > 420 || d > seen + p[3]) continue
            // the smoke (a cloud lives 26 s in the crater's column, 11 s over a chasm); one that is right at the eye is let go: it would only cover the picture
            val n = ((if (big) 40 else 6) * few).toInt(); val life = if (big) 26.0 else 11.0; val high = if (big) 330.0 else 62.0; val wide = if (big) 58.0 else 17.0
            if (under < .5) for (i in 0 until n) {
                val u = (t / life + i / n.toDouble() + hash(i, k, 911)) % 1.0; val a0 = hash(i, k, 912) * 2 * PI; val r0 = p[3] * .88 * sqrt(hash(i, k, 913)); val lean = u * u * high * .55
                val x = px + cos(a0) * r0 * (1 - .4 * u) + lean * .8 + sin(t * .11 + i) * 6 * u; val y = p[1] + 8 + u * high; val z = pz + sin(a0) * r0 * (1 - .4 * u) + lean * .35
                val size = wide * (.7 + 1.9 * u) * (.8 + .5 * hash(i, k, 914)); val near = hypot(hypot(x - cam.ex, z - cam.ez), y - cam.ey)
                val a = (if (big) .92 else .55) * smoothRange(u, 0.0, .12) * (1 - smoothRange(u, .45, 1.0)) * smoothRange(near, size * .5, size * 1.3) * (1 - smoothRange(near, seen * .3, seen))
                // (lit from below by the lava at its foot, soot further up)
                val mist = (.42 * (1 - exp(-near / 520.0))).toFloat()
                val warm = (1 - smoothRange(u, 0.0, .30)).toFloat(); val day = (.25f + .75f * dayLevel.toFloat()); for (c in 0..2) { val own = Palette.soot[c] * day + Palette.lavaGlow[c] * .42f * warm; smoke[c] = own + (fog[c] * .72f - own) * mist }
                bSmoke.add(x, y, z, size, size, smoke, a)
            }
            // the sparks
            if (d < p[3] + 150) for (i in 0 until (46 * few).toInt()) {
                val u = (t * (.16 + .12 * hash(i, k, 921)) + hash(i, k, 922)) % 1.0; val a0 = hash(i, k, 923) * 2 * PI; val r0 = p[3] * sqrt(hash(i, k, 924)); val sway = sin(t * 1.3 + i * 1.7) * 2.2 * u
                bRace.add(px + cos(a0) * r0 + sway, p[1] + .5 + u * (16 + 26 * hash(i, k, 925)), pz + sin(a0) * r0 + sway * .6, .34, .34, Palette.lavaGlow, (1 - u) * smoothRange(u, 0.0, .06) * .95)
            }
        }
        // the ash
        if (under < .4) { val box = 34.0; val range = box / 2; for (i in 0 until (70 * few).toInt()) {
            val hx = hash(i, 9, 931); val hz = hash(i, 9, 932); val hy = hash(i, 9, 933); fun wrap(v: Double) = ((v % box) + box) % box
            val x = cam.ex + wrap(hx * box - cam.ex) - range + sin(t * .5 + hy * 6.28) * .6; val z = cam.ez + wrap(hz * box - cam.ez) - range + cos(t * .43 + hx * 6.28) * .6; val y = cam.ey - 7 + wrap(hy * 16 * box / 16 - t * (.5 + .5 * hx) - cam.ey) / box * 16
            val d2 = (x - cam.ex) * (x - cam.ex) + (z - cam.ez) * (z - cam.ez); bPollenCore.add(x, y, z, .05 + .05 * hz, .05 + .05 * hz, Palette.ash, .75 * min(1.0, d2 / 4) * (1 - d2 / (range * range)).coerceIn(0.0, 1.0))
        } }
    }
    private val smoke = FloatArray(3)

    /** The comet tail of an orb: dots back along the way it came, longer with the speed. */
    private fun orbTail(s: Simulation, b: PodBody, col: FloatArray, dim: Double, slot: Int, t: Double) {
        val e = engine
        val o = b.race.orb; val sp = o.speed; val k = (sp / raceTop(s.difficulty)).coerceIn(0.0, 1.4)
        val turbo = b.race.turbo > 0
        val bx = if (sp > 1.0) -o.v.x / sp else -o.nose.x; val by = if (sp > 1.0) -o.v.y / sp else 0.0; val bz = if (sp > 1.0) -o.v.z / sp else -o.nose.z
        orbCentre(b, if (b === s) engine.myOrbColour + 101 else slot * 77 + 5)
        val x = oc[0]; val y = oc[1]; val z = oc[2]
        // (my own tail ends well before the eye: it must not hang in front of the picture)
        val reach = (4.4 + 9.2 * k + (if (turbo) 6.4 else 0.0)).let { if (b === s) min(it, e.tailRoom) else it }; val beads = if (b === s) 14 else 34
        for (c in 1..beads) {
            val f = c / beads.toDouble()
            val d = f * reach
            val size = RIVAL_ORB_SIZE * (if (turbo) 1.5 else 1.15) * (1.0 - .65 * f)
            val flick = .85 + .15 * sin(t * 53 + c * 1.9 + slot)
            bRace.add(x + bx * d, y + by * d, z + bz * d, size, size, ownLight(col, boostLit(b)), (.50 * (1.0 - f) + .04) * (if (b === s) .45 else .40) * flick * dim)
        }
    }

    // ---- the rivals as orbs (the Follow orb's look: glass, ripples, black ink, halo) ----
    /** The glass colour of a rival: its own colour from the palette, told apart by slot as the engines were. */
    private fun rivalColour(rv: Rival) = Palette.orbChoices[rv.spec.colour.mod(Palette.orbChoices.size)]
    /** The middle of an orb as it is drawn (into [oc]): the ball that rolls, a hand's breadth off the surface along the orb's own up, bobbing a little (each its own phase). */
    private fun orbCentre(b: PodBody, key: Int) {
        val r = b.race; val o = r.orb; val k = key and 0xffff
        // the hover: slow and wide, a smaller quicker wave on it, and a drift to the side; and the shiver of the engines, plain while it pulls away or boosts (5.9.0)
        val shiver = (if (r.turbo > 0) .034 else if (r.driveT > 0 && r.driveT < 2.5) .022 else .008) * (o.speed / 20.0).coerceIn(0.0, 1.0)
        val h = RIVAL_ORB_LIFT + orbBob(key) + shiver * sin(animT * 83.0 + k); val side = RIVAL_ORB_SWAY * sin(animT * 1.37 + k * .7) + shiver * .7 * sin(animT * 71.0 + k * 2.0)
        val rx = o.nose.y * o.up.z - o.nose.z * o.up.y; val ry = o.nose.z * o.up.x - o.nose.x * o.up.z; val rz = o.nose.x * o.up.y - o.nose.y * o.up.x
        oc[0] = b.x + o.up.x * h + rx * side; oc[1] = o.y + ORB_R + o.up.y * h + ry * side; oc[2] = b.z + o.up.z * h + rz * side
    }
    private val oc = DoubleArray(3)
    /**
     * The Follow orb's rise and sink, for every orb of the race (mine, the computer's, the friends'): the same wave, but each orb on its own phase and a
     * slightly different pace (+-8 %), taken from its [key], so they never bob in step.
     */
    private fun orbBob(key: Int): Double {
        val k = key and 0xffff
        val ph = hash(k, 3, 901) * 2 * PI
        val sp = 1.0 + (hash(k, 4, 902) - 0.5) * 0.16
        val t = animT * Visuals.OrbSphere.FOLLOW_BOB_SPEED * 1.25 * sp + ph
        return (sin(t) * .8 + sin(t * 2.3 + 1.0) * .2) * RIVAL_ORB_BOB
    }

    // ---- relics (spore spiral, fairy ring) ----
    private val fp = DoubleArray(3)   // scratch: a fairy-ring sphere's position
    private val moteFairy = Array(Palette.fairy.size) { Palette.mix(Palette.pollenWarm, Palette.fairy[it], .5f) }

    private fun relicHash(sec: Secret, salt: Int) = hash(floor(sec.x * 10).toInt(), floor(sec.z * 10).toInt(), salt)
    /** Seconds since this relic was found in this run, or -1 while it is still to be found. */
    private fun relicAge(s: Simulation, sec: Secret): Double { val at = s.foundAt[sec.id] ?: return -1.0; return max(0.0, s.elapsed - at) }

    /** Is this relic drawn right now (near enough, and not yet dissolved)? Used by both the meshes and the sprites, so they agree. */
    private fun relicShown(s: Simulation, sec: Secret): Boolean {
        if (hypot(sec.x - s.x, sec.z - s.z) >= Visuals.Relic.SEE) return false
        return relicAge(s, sec).let { it < 0 || it < Visuals.Relic.VANISH_TIME }
    }

    /** Position of sphere [k] of a fairy ring; while it dissolves ([u] 0..1) the spheres spiral inwards and up (never above ~1.6 m). */
    private fun fairyPos(sec: Secret, k: Int, t: Double, gy: Double, u: Double) {
        val v = Visuals.Relic
        val ang = t * v.FAIRY_SPIN + k * 2 * PI / v.FAIRY_COUNT + u * 5.0
        val r = v.FAIRY_RADIUS * (1.0 - .75 * u * u)
        fp[0] = sec.x + cos(ang) * r
        fp[1] = gy + v.FAIRY_HEIGHT + sin(t * 1.1 + k * 1.3) * .12 + u * .45
        fp[2] = sec.z + sin(ang) * r
    }

    private fun drawRelics(s: Simulation, e: GameEngine) {
        val v = Visuals.Relic
        if (!v.ON || s.mode != GameMode.FREEROAM) return
        var n = 0
        for (sec in e.secrets) {
            if (n >= v.MAX) break
            if (!relicShown(s, sec)) continue
            n++
            val age = relicAge(s, sec)
            val u = if (age < 0) 0.0 else age / v.VANISH_TIME
            val gy = groundHeight(sec.x, sec.z)
            if (sec.type == SecretType.RING) drawFairyRing(sec, s.elapsed, gy, u)   // the spore spiral is sprites only
        }
    }

    /** Six glass spheres of six colours turning slowly around the centre. */
    private fun drawFairyRing(sec: Secret, t: Double, gy: Double, u: Double) {
        val v = Visuals.Relic
        GL.glEnable(GL.GL_BLEND); Stray.blend(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA); GL.glDepthMask(false)
        GL.glEnable(GL.GL_CULL_FACE); GL.glCullFace(GL.GL_BACK)
        for (k in 0 until v.FAIRY_COUNT) {
            val col = Palette.fairy[k % Palette.fairy.size]
            fairyPos(sec, k, t, gy, u)
            material(litProg, col, col, Visuals.OrbSphere.EMISSIVE, alpha = (Visuals.OrbSphere.ALPHA * (1.0 - u)).toFloat(), rough = Visuals.OrbSphere.ROUGH)
            place(parent, fp[0], fp[1], fp[2], 0.0, 0.0, 0.0, v.FAIRY_SPHERE * (1.0 - .5 * u))
            uploadOne(orb, parent)
        }
        GL.glDisable(GL.GL_CULL_FACE); GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
    }

    /**
     * Relic sprites. Unfound: (fairy ring) soft glows, a spore spiral with three odd-coloured spores, and a wide cluster of spores drifting around it.
     * Found: the glow flares, and a swirl of spores spins up around the relic while it dissolves.
     */
    private fun buildRelicSprites(s: Simulation, e: GameEngine, t: Double) {
        val v = Visuals.Relic
        if (s.mode != GameMode.FREEROAM) return
        var n = 0
        for (sec in e.secrets) {
            if (n >= v.MAX) break
            if (!relicShown(s, sec)) continue
            n++
            val dist = hypot(sec.x - s.x, sec.z - s.z)
            val far = ((v.SEE - dist) / 35.0).coerceIn(0.0, 1.0)
            val age = relicAge(s, sec)
            val found = age >= 0
            val u = if (found) age / v.VANISH_TIME else 0.0
            val gy = groundHeight(sec.x, sec.z)
            val spiral = sec.type == SecretType.SPIRAL
            val seed = floor(sec.x * 10).toInt() * 31 + floor(sec.z * 10).toInt()
            val pulse = 1.0 + sin(t * 1.4 + relicHash(sec, 306) * 6.28) * v.GLOW_PULSE

            if (!spiral) {
                for (k in 0 until v.FAIRY_COUNT) {
                    fairyPos(sec, k, t, gy, u)
                    bRelicGlow.add(fp[0], fp[1], fp[2], v.FAIRY_GLOW_SIZE, v.FAIRY_GLOW_SIZE, Palette.fairy[k % Palette.fairy.size],
                        v.FAIRY_GLOW_ALPHA * pulse * far * (1.0 - u), fp[1] - gy)
                }
            }

            if (spiral) {
                // Two arms of spores turning slowly (a spiral that folds up into the swirl once found), and three odd-coloured spores among them.
                val sa = far * (1.0 - u)
                val half = v.SPIRAL_COUNT / 2
                for (i in 0 until v.SPIRAL_COUNT) {
                    val arm = i % 2; val f = (i / 2 + .5) / half
                    val ang = arm * PI + f * v.SPIRAL_TURNS * 2 * PI + t * v.SPIRAL_SPIN + u * 5.0
                    val r = (.3 + f * v.SPIRAL_RADIUS) * (1.0 - .7 * u * u)
                    val hh = .35 + f * .45 + sin(t * .9 + i * 1.7) * .08 + u * .5
                    val size = v.SPIRAL_SIZE * (.8 + .4 * hash(i, seed, 340))
                    bRelicMotes.add(sec.x + cos(ang) * r, gy + hh, sec.z + sin(ang) * r, size, size, Palette.pollenWarm, v.SPIRAL_ALPHA * sa, hh)
                }
                for (k in 0 until 3) {
                    val ang = t * .5 + k * 2 * PI / 3 + u * 5.0
                    val r = v.SPIRAL_RADIUS * (.35 + .25 * k / 2.0) * (1.0 - .7 * u * u)
                    val hh = 1.0 + sin(t * 1.1 + k * 2.1) * .2 + u * .5
                    bRelicMotes.add(sec.x + cos(ang) * r, gy + hh, sec.z + sin(ang) * r, v.TRIO_SIZE, v.TRIO_SIZE, Palette.spiralTrio[k], v.TRIO_ALPHA * sa, hh)
                }
            }

            if (!found) {
                // A big, loose cluster of spores around the relic (a disc of CLUSTER_RADIUS, thicker towards the middle).
                for (i in 0 until v.CLUSTER_COUNT) {
                    val h1 = hash(i, seed, 320); val h2 = hash(i, seed, 321); val h3 = hash(i, seed, 322); val h4 = hash(i, seed, 323)
                    val r = v.CLUSTER_RADIUS * h1.pow(.8)
                    val ang = h2 * 2 * PI + t * (.05 + h4 * .08) * (if (h3 > .5) 1.0 else -1.0)
                    val x = sec.x + cos(ang) * r + sin(t * .31 + h3 * 6) * .35
                    val z = sec.z + sin(ang) * r + cos(t * .27 + h4 * 6) * .35
                    val hh = .25 + h3 * v.CLUSTER_HEIGHT + sin(t * .6 + h2 * 6) * .15
                    val size = v.CLUSTER_SIZE * (.7 + h4 * .6)
                    val col = if (spiral) Palette.pollenWarm else moteFairy[i % moteFairy.size]
                    bRelicMotes.add(x, groundHeight(x, z) + hh, z, size, size, col, v.CLUSTER_ALPHA * far * (.75 + .25 * sin(t * 1.5 + h1 * 9)), hh)
                }
            } else {
                // The swirl: motes spin faster and faster, funnel inwards and upwards, and fade out as the relic goes.
                val fade = (1.0 - u).pow(.6) * min(1.0, age / .15)
                for (i in 0 until v.SWIRL_COUNT) {
                    val h1 = hash(i, seed, 330); val h2 = hash(i, seed, 331); val h3 = hash(i, seed, 332); val h4 = hash(i, seed, 333)
                    val ang = h2 * 2 * PI + age * (2.2 + h1 * 2.0) * (1.0 + 3.0 * u)
                    val r = (.5 + h3 * 1.8) * (1.0 - .7 * u * u) + .15
                    val hh = .1 + h4 * 1.1 + u * (.3 + h1 * .6)
                    val size = v.SWIRL_SIZE * (.8 + .5 * sin(age * 6 + h2 * 9)) * (1.0 - .4 * u)
                    val col = if (spiral) Palette.pollenWarm else moteFairy[i % moteFairy.size]
                    bRelicMotes.add(sec.x + cos(ang) * r, gy + hh, sec.z + sin(ang) * r, size, size, col, fade * far, hh)
                }
            }
        }
    }

    /** The day gates: the same torus as the survive gate, lying flat on the ground (turned a quarter turn about x), in its own colour. */
    private fun drawDayGates(e: GameEngine) {
        if (!Visuals.DayGate.ON) return
        material(litProg, Palette.portal, mode = 2, fogOn = 0f)
        val k = Visuals.GateRing.RADIUS / Visuals.GateRing.TORUS_R
        rings(e.dayGates, Visuals.DayGate.MAX, dayGateBuf, { it.x }, { it.z }) { g ->
            place(parent, g.x, groundHeight(g.x, g.z), g.z)
            Mat.compose(tmpL, 0, 0.0, Visuals.GateRing.TORUS_TUBE * k + Visuals.GateRing.GAP, 0.0, PI / 2, 0.0, 0.0, Mat.XYZ, k, k, k)
        }
    }

    /** The rings of [all] that are in the view, with the program in use: [put] places one ([parent], and in it [tmpL]). Those far off with a quarter of the faces: two draws at the most. */
    private inline fun <T> rings(all: List<T>, most: Int, buf: FloatBuffer, x: (T) -> Double, z: (T) -> Double, put: (T) -> Unit) {
        val r = (Visuals.GateRing.RADIUS + 1).toFloat()
        for (far in 0..1) {
            var n = 0
            for (g in all) {
                val gx = x(g); val gz = z(g); if (n >= most || (hypot(gx - lastCamX, gz - lastCamZ) > RING_FAR) != (far == 1)) continue
                val gy = groundHeight(gx, gz).toFloat(); if (!mirrorPass && !boxInView(viewPlanes, gx.toFloat() - r, gy - 1, gz.toFloat() - r, gx.toFloat() + r, gy + 2 * r, gz.toFloat() + r)) continue
                put(g); Matrix.multiplyMM(tmpM, 0, parent, 0, tmpL, 0); buf.position(n * 16); buf.put(tmpM, 0, 16); n++
            }
            buf.position(0); (if (far == 0) torusA else torusFar).draw(buf, n)   // (draw() ignores n == 0)
        }
    }

    /** A necklace of glow sprites around each flat ring, so it can be seen from far away in the mist. */
    private fun buildDayGateGlow(s: Simulation, e: GameEngine, t: Double) {
        if (s.mode != GameMode.FREEROAM || s.warp >= 0) return
        val v = Visuals.DayGate
        var n = 0
        for (g in e.dayGates) {
            if (n >= v.MAX) break
            val dist = hypot(g.x - s.x, g.z - s.z)
            if (dist >= v.SEE) continue
            val cy = groundHeight(g.x, g.z) + .2
            val a = v.GLOW_ALPHA * (1.0 + sin(t * 1.3 + n * 1.9) * v.GLOW_PULSE) * ((v.SEE - dist) / 40.0).coerceIn(0.0, 1.0)
            for (i in 0 until v.GLOW_COUNT) {
                val th = i * 2 * PI / v.GLOW_COUNT
                bGateGlow.add(g.x + cos(th) * Visuals.GateRing.RADIUS, cy, g.z + sin(th) * Visuals.GateRing.RADIUS, v.GLOW_SIZE, v.GLOW_SIZE, Palette.portal, a)
            }
            n++
        }
    }

    /** Where the centre of a gate's ring is: the ring's lowest point floats GAP above the ground. */
    private fun gateCentreY(g: Gate): Double {
        val k = Visuals.GateRing.RADIUS / Visuals.GateRing.TORUS_R
        return groundHeight(g.x, g.z) + Visuals.GateRing.RADIUS + Visuals.GateRing.TORUS_TUBE * k + Visuals.GateRing.GAP
    }

    /** A necklace of additive glow sprites around each ring (fog off), so a gate can be seen from far away in the mist. */
    private fun buildGateGlow(s: Simulation, e: GameEngine, t: Double) {
        if (s.mode != GameMode.FREEROAM || s.warp >= 0) return
        val v = Visuals.GateRing
        var n = 0
        for (g in e.gates) {
            if (n >= v.GLOW_MAX) break
            val dist = hypot(g.x - s.x, g.z - s.z)
            if (dist >= v.SEE) continue
            val cy = gateCentreY(g)
            val a = v.GLOW_ALPHA * (1.0 + sin(t * 1.3 + n * 1.9) * v.GLOW_PULSE) * ((v.SEE - dist) / 40.0).coerceIn(0.0, 1.0)
            val lx = cos(g.angle); val lz = -sin(g.angle)      // the ring's sideways axis (the same one passGate uses)
            for (i in 0 until v.GLOW_COUNT) {
                val th = i * 2 * PI / v.GLOW_COUNT
                val rx = cos(th) * v.RADIUS; val ry = sin(th) * v.RADIUS
                bGateGlow.add(g.x + lx * rx, cy + ry, g.z + lz * rx, v.GLOW_SIZE, v.GLOW_SIZE, Palette.ember, a)
            }
            n++
        }
    }

    /**
     * The nearest gate on screen, for the lens inside its ring: x, y, radius (in screen heights), strength, and the horizontal
     * squash (the upright ring is an ellipse when seen at an angle, and a line when seen edge-on).
     */
    private fun gateScreen(s: Simulation, cam: CameraPose): FloatArray? = gateLensAt(s, cam)
    /** What bends his own orb just now, before the eye comes there too: a day gate, a black hole, a survive gate (-1..1). */
    private fun ownLens(s: Simulation): Double = if (s.mode != GameMode.FREEROAM) 0.0 else if (s.dive >= 0) (if (s.diveBehind) diveLens(s.dive) else 0.0) else if (s.behind) (holeLens(s).takeIf { it != 0.0 } ?: gateLens(s, engine.gates, engine.camera.ex, engine.camera.ez)) else 0.0
    /** The lens round his orb then: the gate's own, small, where the orb is. */
    private fun orbLens(s: Simulation, cam: CameraPose): FloatArray? {
        val k = ownLens(s); if (abs(k) < .01) return null
        val o = engine.runner.orb; val x = o[0].toFloat(); val y = o[1].toFloat(); val z = o[2].toFloat(); val w = vp[3] * x + vp[7] * y + vp[11] * z + vp[15]; if (w <= .1f) return null
        return floatArrayOf((vp[0] * x + vp[4] * y + vp[8] * z + vp[12]) / w * .5f + .5f, (vp[1] * x + vp[5] * y + vp[9] * z + vp[13]) / w * .5f + .5f,
            (.5 * Visuals.DayGate.ORB_LENS_R / max(.6, engine.runner.gap) / tan(Math.toRadians(FOV / 2.0))).toFloat(), (k * Visuals.DayGate.ORB_LENS).toFloat(), 1f)
    }
    private fun gateLensAt(s: Simulation, cam: CameraPose): FloatArray? {
        val v = Visuals.GateRing
        if (engine.runnerShown > 0) orbLens(s, cam)?.let { return it }
        if (!v.ON || !v.LENS || s.mode != GameMode.FREEROAM || s.warp >= 0) return null
        var best: Gate? = null; var bestD = v.SEE
        for (g in engine.gates) {
            val d = hypot(g.x - cam.ex, g.z - cam.ez)
            if (d < bestD) { best = g; bestD = d }
        }
        val g = best ?: return null
        val cy = gateCentreY(g)
        val dist3 = max(.5, sqrt((g.x - cam.ex).pow(2) + (cy - cam.ey).pow(2) + (g.z - cam.ez).pow(2)))
        val px = vp[0] * g.x + vp[4] * cy + vp[8] * g.z + vp[12]
        val py = vp[1] * g.x + vp[5] * cy + vp[9] * g.z + vp[13]
        val pz = vp[2] * g.x + vp[6] * cy + vp[10] * g.z + vp[14]
        val pw = vp[3] * g.x + vp[7] * cy + vp[11] * g.z + vp[15]
        if (pw <= 0f || pz / pw >= 1f) return null
        // The ring's normal is (sin a, cos a) in x/z; the view direction on the ground plane against it gives the squash.
        val vx = g.x - cam.ex; val vz = g.z - cam.ez
        val vl = max(.001, hypot(vx, vz))
        val sx = abs((vx * sin(g.angle) + vz * cos(g.angle)) / vl)
        val rs = .5 * Visuals.GateRing.RADIUS / dist3 / tan(Math.toRadians(FOV / 2.0))
        // Fades in with distance and out again in the last metres, and when the ring is nearly edge-on.
        val strength = (v.LENS_MAGNIFY * ((v.SEE - dist3) / 50.0).coerceIn(0.0, 1.0) * ((dist3 - 1.5) / v.LENS_FADE_NEAR).coerceIn(0.0, 1.0) * (sx / .25).coerceIn(0.0, 1.0))
        return floatArrayOf((px / pw * .5 + .5).toFloat(), (py / pw * .5 + .5).toFloat(), rs.toFloat(), strength.toFloat(), sx.toFloat().coerceAtLeast(.05f))
    }

    /** Distant forest lights: green, purple and lavender glows that stutter out one by one in survive mode. */
    private fun buildForestLights(s: Simulation, e: GameEngine, t: Double) {
        val v = Visuals.ForestLights
        if (onCourse) return   // (the lights hung in the runner's wood)
        val haloDay = 1.0 - dayLevel * v.DAY_DIM     // the lights' halos stay visible by day
        val cols = forestLightColors
        for (light in forestLightsFor(s.mode, s.x, s.z)) {
            val lx = light.x; val lz = light.z; if (onVolcano() && com.woodlandweave.run.world.Volcano.gap(lx, lz) < 30) continue   // (none over the lava)
            val lg = groundHeight(lx, lz) + v.HEIGHT
            for (i in 0 until 5) {
                val own = min(1.0, max(0.0, e.dieRef * 1.6 - i * .15))
                // The stutter-out keeps its rhythm, but each beat eases on and off instead of cutting.
                val flick = if (own > 0 && own < 1) .1 + .9 * smoothRange(sin(s.elapsed * (26 + i * 7)), -.1, .45) else 1.0
                val high = i > 2
                val size = (if (high) v.SIZE_HIGH else if (i == 0) v.SIZE_FIRST else v.SIZE_SIDE) * (1 + sin(t * .4 + i) * .08)
                val px = if (high) lx + (if (i == 3) -3.5 else 3.5) + sin(t * .2 + i) * 2 else lx + (if (i == 0) -5.0 else if (i == 1) 5.0 else 0.0) + sin(t * .16 + i) * 1.5
                val py = if (high) lg + 13.5 + sin(t * .24 + i) * 1.4 else lg
                val far = if (s.mode == GameMode.FREEROAM) farFade(lx, lz, s, v.FAR_FADE_START, v.FAR_FADE_END) else 1.0
                bForestLights.add(px, py, lz, size, size, cols[i], (if (high) v.ALPHA_HIGH else v.ALPHA_LOW) * (1 - own) * flick * haloDay * far, py - groundHeight(px, lz))
            }
        }
    }

    // ---- Christmas: 24-31 December (or forced in the settings) ----
    private var xmas = false

    /** Snow instead of pollen: flakes on a fixed lattice that wraps around the player; the position is a function of time (no state). */
    private fun buildSnow(s: Simulation, t: Double) {
        val lake = if (onCourse) RaceTrack.world.waterBy(engine.camera.ex, engine.camera.ez, 5.0) else null
        val sheltered = onCourse && (engine.eyeDark > .3 || lake != null && engine.camera.ey < lake.level && hypot(engine.camera.ex - lake.x, engine.camera.ez - lake.z) < lake.radius + 26)   // (none falls in a cave or under the lake)
        val box = 36.0; val tall = 15.0; val range = box * .5; val caves = Footing.patch?.caves?.isNotEmpty() == true
        val gy = groundHeight(s.x, s.z)
        for (i in 0 until XMAS_FLAKES) {
            val hx = hash(i, 7, 901); val hz = hash(i, 7, 902); val hy = hash(i, 7, 903); val hs = hash(i, 7, 904)
            val x = s.x + (((hx * box - s.x) % box) + box) % box - range + sin(t * .7 + hy * 6.28) * .5
            val z = s.z + (((hz * box - s.z) % box) + box) % box - range + cos(t * .6 + hs * 6.28) * .5
            val y = gy + tall - ((t * (1.1 + hs * .9) + hy * tall) % tall)
            val dx = x - s.x; val dz = z - s.z
            val d2 = dx * dx + dz * dz
            val a = min(1.0, d2 / 4.0) * (1.0 - d2 / (range * range)).coerceIn(0.0, 1.0)
            val size = .09 + hs * .09
            if (sheltered || a <= 0 || (if (onCourse) RaceTrack.world.terrain.dark(x, z) > .35 else caves && Footing.dark(x, z) > .10)) continue   // (nor under a roof one looks in at from outside)
            bPollenCore.add(x, y, z, size, size, Palette.snow, .9 * a, y - gy)
        }
    }

    /** The lights of a string on a pine, for either look, and what each of their colours makes of the things it falls on (half of it: Shaders.SPRITE_FS). */
    private val bulbsAt = arrayOfNulls<FloatArray>(2); private val lampM = FloatArray(48)
    private val bulbTint = Array(Palette.bulbs.size) { i -> val c = Palette.bulbs[i]; val m = max(c[0], max(c[1], c[2])); FloatArray(3) { k -> .5f * (.34f + 1.50f * c[k] / m) } }

    /**
     * A string of coloured bulbs on every pine (species 1), twinkling: each hangs on one of its boughs ([Foliage.lights]) however the tree is turned or a wave throws it, and lights that bough up; those behind the crown are not drawn.
     * Solid bulbs in the pollen-core batch, their glow in the air in the forest-lights batch, their light on the leaves in the batch that colours; on the ground: [castBulbs].
     */
    private fun buildXmasLights(s: Simulation, cam: CameraPose, t: Double) {
        val at = bulbsAt[if (real) 1 else 0] ?: Foliage.lights(real).also { bulbsAt[if (real) 1 else 0] = it }; val n = at.size / 3
        val airy = 1.0 - dayLevel * .35; val reach = if (onCourse) XMAS_REACH_COURSE else XMAS_REACH; val sway = feat.wind && engine.settings.treeSway && pp.lite < 4; val gust0 = animT * 1.25
        for (p in props) {
            val c = p.card ?: continue; if (c[8].toInt() / TreeStand.SHAPES != 1 || p.far > reach) continue
            val age = s.elapsed - p.clearedAt; if (age >= SHOCKWAVE_DISSOLVE) continue
            val ex = cam.ex - p.x; val ez = cam.ez - p.z; val far = p.far.coerceAtLeast(.1); if (cullBehind && (ex * (cam.tx - cam.ex) + ez * (cam.tz - cam.ez)) / (far * hypot(cam.tx - cam.ex, cam.tz - cam.ez).coerceAtLeast(1e-6)) > .5 && far > 9) continue
            val fade = 1.0 - smoothRange(far, reach * .68, reach); val own = hash(floor(p.x).toInt(), floor(p.z).toInt(), 905); val phase = own * 6.28; var lit = 1.0
            // the crown's own matrix: as the wave throws it, as its card shows it, or as it stands
            var m = p.seen; var o = 32
            if (age >= 0) { val k = min(1.0, age / SHOCKWAVE_DISSOLVE); shockMatrix(shockM, s, p.id, p.m[12].toDouble(), p.m[13].toDouble(), p.m[14].toDouble(), k); TreeStand.carry(tmp2, shockM, p.seen, 32); m = tmp2; o = 0; lit = 1.0 - min(1.0, k * 2.5) }
            else if (p.away) { TreeCards.turn(lampM, p.m, ex, ez, c[9].toInt()); m = lampM }
            // (a card stands before its stem: what hangs on its rim comes as far forward)
            val wide = c[6].toDouble(); val card = if (p.away) 1.0 else smoothRange(far, swapFrom - 5.0, swapFrom.toDouble()) * (if (age >= 0) 0.0 else 1.0)
            if (p.parts and 2 != 0 || age >= 0) for (k in 0 until n) {
                val x = at[k * 3]; val y = at[k * 3 + 1]; val z = at[k * 3 + 2]
                var bx = (m[o] * x + m[o + 4] * y + m[o + 8] * z + m[o + 12]).toDouble(); var by = (m[o + 1] * x + m[o + 5] * y + m[o + 9] * z + m[o + 13]).toDouble(); var bz = (m[o + 2] * x + m[o + 6] * y + m[o + 10] * z + m[o + 14]).toDouble()
                val rx = bx - p.x; val rz = bz - p.z; val out = (rx * ex + rz * ez) / far; val see = smoothRange(out / hypot(rx, rz).coerceAtLeast(.5) + (by - cam.ey).coerceAtLeast(0.0) / far * 1.2, -.30, .20); if (see <= 0) continue
                if (sway) { val ph = gust0 + bx * .21 + bz * .17; val g = (sin(ph) + .5 * sin(ph * 2.3 + 1.7)) * TREE_SWAY * smoothRange(by - p.m[13] - 1.1, 1.5, 15.0); bx += .82 * g; bz += .57 * g }
                val dx = cam.ex - bx; val dy = cam.ey - by; val dz = cam.ez - bz; val d = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(.5); val pull = min(.3 + card * max(0.0, 1.9 * wide - out - .3), d * .4) / d; bx += dx * pull; by += dy * pull; bz += dz * pull
                val col = k % 4; val tw = .7 + .3 * sin(t * 2.3 + k * 1.7 + phase); val a = tw * fade * see
                bLeafGlow.add(bx, by, bz, 2.1, 2.1, bulbTint[col], .85 * a * lit)
                val glow = .46 + d * .017; bForestLights.add(bx, by, bz, glow, glow, Palette.bulbs[col], .80 * a * airy)
                val bulb = .17 + d * .009; bPollenCore.add(bx, by, bz, bulb, bulb, Palette.bulbs[col], (.75 + .25 * tw) * fade * see)
            }
        }
    }

    private val bulbs = BulbLight(); private var bulbTick = 0
    /** The bulbs' light on the ground, for every pine round the eye: pools under the rim of its crown (gl/BulbLight.kt). It only twinkles, so a new picture of it every third frame will do. */
    private fun castBulbs(s: Simulation, cam: CameraPose) {
        if (!xmas || !Gallery.shows("trees")) { if (bulbs.any) bulbs.begin(); return }
        if (bulbs.any && bulbTick++ % 3 != 0) { bulbs.bind(); return }
        bulbs.begin(); val t = s.elapsed; val day = 1.0 - dayLevel * .45
        for (p in props) {
            val c = p.card ?: continue; if (c[8].toInt() / TreeStand.SHAPES != 1) continue; val far = hypot(cam.ex - p.x, cam.ez - p.z); if (far > POOL_REACH) continue
            val age = s.elapsed - p.clearedAt; val lit = if (age < 0) 1.0 else 1.0 - min(1.0, age / SHOCKWAVE_DISSOLVE * 2.5); if (lit <= 0) continue
            val i = floor(p.x).toInt(); val j = floor(p.z).toInt(); val phase = hash(i, j, 905) * 6.28; val a = (1.0 - smoothRange(far, POOL_REACH - 12, POOL_REACH)) * day * lit
            for (k in 0 until XMAS_POOLS) { val w = phase + (k + (hash(i, j, 906 + k) - .5) * .45) * 2 * PI / XMAS_POOLS; val r = 4.6 * c[6]; bulbs.add(p.x + cos(w) * r, p.z + sin(w) * r, Palette.bulbs[k % 4], (.7 + .3 * sin(t * 2.3 + k * 1.7 + phase)) * a) }
        }
        bulbs.send()
    }

    /** Sparse forest pollen. Ground height is cached at spawn time. */
    private fun buildPollen(s: Simulation, e: GameEngine, t: Double) {
        val v = Visuals.Pollen
        val lake = if (onCourse) RaceTrack.world.waterBy(engine.camera.ex, engine.camera.ez, 5.0) else null
        val sheltered = onCourse && (engine.eyeDark > .3 || lake != null && engine.camera.ey < lake.level && hypot(engine.camera.ex - lake.x, engine.camera.ez - lake.z) < lake.radius + 26)   // (none falls in a cave or under the lake)
        val ember = surviveStage(s) == SurviveStage.RED
        val rangeSq = v.RANGE * v.RANGE
        for (si in 0 until e.spores.size) {
            val sp = e.spores[si]
            val dx = sp.x - s.x
            val dz = sp.z - s.z
            val distSq = dx * dx + dz * dz
            if (distSq > rangeSq) continue
            val nearFade = min(1.0, distSq / (v.NEAR_FADE_DIST * v.NEAR_FADE_DIST))
            val farFade = max(0.0, 1.0 - distSq / rangeSq)
            val flutter = sin(t * v.FLUTTER_SPEED + sp.phase)
            val bob = flutter * v.BOB
            val pulse = 1.0 - v.PULSE + v.PULSE * flutter
            val color = if (ember) Palette.pursuerMotes
                else if (sp.strength > v.WARM_STRENGTH) Palette.pollenWarm else Palette.pollen
            val fade = sp.strength * pulse * nearFade * farFade
            val py = sp.groundY + sp.h + bob
            // Night: a clearly glowing mote. The additive halo is large and bright, and it
            // only dims slightly by day because additive light washes out on a bright sky.
            val size = v.GLOW_SIZE_BASE + sp.strength * v.GLOW_SIZE_GAIN
            if (!sheltered) bPollenGlow.add(sp.x, py, sp.z, size, size, color, v.GLOW_ALPHA * fade * (1.0 - dayLevel * v.GLOW_DAY_DIM), sp.h + bob)
            // Day: additive light barely shows on a bright background, so each mote also gets a
            // small alpha-blended amber core that is strongest by day and stays faintly lit at night.
            val coreSize = v.CORE_SIZE_BASE + sp.strength * v.CORE_SIZE_GAIN
            val coreColor = if (ember) Palette.pursuerMotes else Palette.pollenDay
            if (!sheltered) bPollenCore.add(sp.x, py, sp.z, coreSize, coreSize, coreColor, fade * (v.CORE_ALPHA_NIGHT + v.CORE_ALPHA_DAY * dayLevel), sp.h + bob)
        }
    }

    /** Power-up halos: a steady soft glow around each sphere (picked-up ones are gone). */
    // The orbs' glows on a course (CourseRenderer.drawGlows): where, the ground's up, the height over it, the radius, the colour, the strength.
    private val glows = FloatArray(GLOW * 40); private var glowN = 0
    private var ofOrb = 0.0   // how much the streaks and the smear go by the orb instead of the eye (a scene of the Action camera)
    private var eyeSpeed = 0.0; private val eyeGo = floatArrayOf(0f, 0f, -1f); private var lastCamY = 0.0
    private fun glow(b: PodBody, x: Double, y: Double, z: Double, size: Double, c: FloatArray, a: Double) {
        if (glowN >= 40) return
        val o = b.race.orb; val k = glowN++ * GLOW
        glows[k] = x.toFloat(); glows[k + 1] = y.toFloat(); glows[k + 2] = z.toFloat(); glows[k + 3] = o.up.x.toFloat(); glows[k + 4] = o.up.y.toFloat(); glows[k + 5] = o.up.z.toFloat()
        // the ground under it: where it rolls; in the air as far down as it is
        glows[k + 6] = (ORB_R + RIVAL_ORB_LIFT + (if (o.air > 0.05) max(0.0, o.y - groundHeight(x, z)) else 0.0)).toFloat(); glows[k + 7] = (size * .5).toFloat()
        glows[k + 8] = c[0]; glows[k + 9] = c[1]; glows[k + 10] = c[2]; glows[k + 11] = a.toFloat()
    }
    /** How far an orb is lit up by its boost, 0..1: it rises while the boost gathers, stays while it lasts, and goes out softly. */
    private fun boostLit(b: PodBody) = if (b.race.turbo > 0) min(1.0, b.race.turbo / .35) else if (b.race.ignite > 0) b.race.flare else 0.0
    /** An orb's own colour, [k] of the way to its light shade: every orb boosts in its own colour, none turns into another's (5.9.3; it was one orange for all). */
    private fun ownLight(c: FloatArray, k: Double): FloatArray {
        if (k <= .001) return c
        val o = lightKept.getOrPut(c) { FloatArray(3) }; val top = max(c[0], max(c[1], c[2])); val up = (1.0 + (1.0 / max(top, .2f) - 1.0) * k).toFloat(); val w = (BOOST_PALE * k).toFloat()
        for (i in 0..2) { val v = c[i] * up; o[i] = v + (max(top * up, 0f) - v) * w }
        return o
    }
    private val BOOST_PALE = .15   // how pale the light shade is: this much of the way from the full colour to white
    private val lightKept = java.util.IdentityHashMap<FloatArray, FloatArray>()
    /** The light that rises as a boost is gathered and goes off: the same light shade, wider than the orb's own glow. */
    private fun flare(b: PodBody, x: Double, y: Double, z: Double, size: Double, c: FloatArray) { val k = b.race.flare; if (k > .01) glow(b, x, y, z, size * (1.0 + .9 * k), keepHue(ownLight(c, 1.0)), .5 * k) }
    /** Whether the eye is in a pipe (then the lake stands outside its glass). */
    private fun eyeInPipe(cam: CameraPose): Boolean {
        val w = RaceTrack.world; val sp = engine.sim.race.orb.spot; val fly = engine.flyingAt; val l = w.route.lines[if (fly >= 0) 0 else sp.line]
        for (k in -10..4) { val i = l.wrap((if (fly >= 0) fly else sp.i) + k); if (l.way[i] != com.woodlandweave.run.world.Way.PIPE) continue
            val r = com.woodlandweave.run.world.PIPE_R; val dx = cam.ex - l.x[i] - l.ux[i] * r; val dy = cam.ey - l.y[i] - l.uy[i] * r; val dz = cam.ez - l.z[i] - l.uz[i] * r
            val a = dx * l.tx[i] + dy * l.ty[i] + dz * l.tz[i]; if (abs(a) <= 2.0 && dx * dx + dy * dy + dz * dz - a * a < r * r) return true }
        return false
    }

    private fun buildOrbHalos(e: GameEngine) {
        glowN = 0
        val v = Visuals.OrbHalo; val fs0 = e.sim
        // a hit pod's orb has slid apart: a green and a purple glow slide apart and back with it (as the caught Follow orb's do)
        fun slideGlow(b: PodBody, x: Double, y: Double, z: Double, heading: Double, spread: Double) {
            if (spread <= 0.0) return
            for (i in 0 until 2) {
                val off = (if (i == 0) -1.0 else 1.0) * RIVAL_ORB_SIZE * spread * ORB_SPLIT
                glow(b, x + cos(heading) * off, y, z - sin(heading) * off, v.SIZE * .8, keepHue(if (i == 0) Palette.ghost else Palette.shock), v.ALPHA * spread * .8)
            }
        }
        val own = e.runnerShown
        if (own > 0) {   // his own: a faint one, stronger in a power-up's colour; and with the Boost a tail of light
            runnerCentre(fs0, e); val x = oc[0]; val y = oc[1]; val z = oc[2]; val dive = if (fs0.diveBehind && fs0.dive >= 0) fs0.dive else -1.0
            val a = own * runnerBody(e) * runnerHalo(e) * (1.0 - dayLevel * v.DAY_DIM) * (if (dive >= 0) (diveHeight(dive) / .7).coerceIn(0.0, 1.0) else 1.0)   // (none under the ground)
            val sz = v.SIZE * .74 * (1.0 + .7 * runnerKick); bOrbHalo.add(x, y, z, sz, sz, keepHue(runnerCol), v.ALPHA * (RUNNER_HALO + (1.0 - RUNNER_HALO) * runnerPower) * (1.0 + .5 * runnerKick) * a, RUNNER_ORB_HIGH)
            val go = if (fs0.phase == Phase.RUNNING && dive < 0 && fs0.holeIn < 0) 1.0 else 0.0; val boost = e.runnerRush; val w = e.runner; val beads = 9
            if (go > 0) for (c in 1..beads) { val f = c / beads.toDouble(); val i = w.behind((.35 + 1.0 * boost) * f * min(2.4, w.gap * .55)); val q = RUNNER_ORB_R * (1.5 - .9 * f)
                bOrbHalo.add(w.trailX(i), w.trailY(i) + (y - w.orb[1]), w.trailZ(i), q, q, keepHue(runnerCol), (.10 + .34 * boost) * (1.0 - f) * a, RUNNER_ORB_HIGH) }
        }
        for (o in e.orbs) {
            if (o.taken != null) continue
            val py = groundHeight(o.p.x, o.p.z) + v.HEIGHT
            bOrbHalo.add(o.p.x, py, o.p.z, v.SIZE, v.SIZE, keepHue(orbColor(o.p.type)), v.ALPHA * (1.0 - dayLevel * v.DAY_DIM), v.HEIGHT)
        }
        val fs = e.sim
        if (fs.mode.pod && !e.ownOrbHidden) {   // my own orb's halo: the same, a little stronger
            orbCentre(fs, e.myOrbColour + 101); val ox = oc[0]; val oy = oc[1]; val oz = oc[2]
            val big = if (fs.race.turbo > 0) 1.35 else 1.0; val mine = Palette.orbChoices[e.myOrbColour.mod(Palette.orbChoices.size)]
            val sz = v.SIZE * (RIVAL_ORB_SIZE / Visuals.OrbSphere.SIZE) * .75 * big
            glow(fs, ox, oy, oz, sz, keepHue(ownLight(mine, boostLit(fs))), v.ALPHA * (1.0 - dayLevel * v.DAY_DIM))
            flare(fs, ox, oy, oz, sz, mine)
            slideGlow(fs, ox, oy, oz, fs.heading, orbCatchSpread(fs))
        }
        if (fs.mode.pod && !e.flying) for (rv in fs.rivals) {   // the rivals' orbs glow like the Follow orb: a steady halo in their colour, swelling while boosting
            if (hypot(rv.x - fs.x, rv.z - fs.z) > RIVAL_SEE) continue
            orbCentre(rv, rv.spec.slot * 77 + 5); val ox = oc[0]; val oy = oc[1]; val oz = oc[2]
            val big = if (rv.race.turbo > 0) 1.35 else 1.0
            val sz = v.SIZE * (RIVAL_ORB_SIZE / Visuals.OrbSphere.SIZE) * .75 * big
            glow(rv, ox, oy, oz, sz, keepHue(ownLight(rivalColour(rv), boostLit(rv))), v.ALPHA * (1.0 - dayLevel * v.DAY_DIM) * rv.dim)
            flare(rv, ox, oy, oz, sz, rivalColour(rv))
            slideGlow(rv, ox, oy, oz, rv.heading, podSlide(rv.caughtT))
        }
        if (followOrbShown(fs)) {
            val py = followOrbY(fs)
            val ck = orbCatchK(fs)
            val ga = orbGhostAlpha(fs)   // its last-resort slip through the trunks (see startGhostEscape): the halo swells and brightens, so it reads as an effect, not a glitch
            val spread = orbCatchSpread(fs)
            val hide = 1.0 - 0.85 * spread   // while it is slid apart its own halo is nearly out
            bOrbHalo.add(fs.foDrawX, py, fs.foDrawZ, v.SIZE * (1.0 + 0.6 * ga), v.SIZE * (1.0 + 0.6 * ga), keepHue(Palette.followOrb), v.ALPHA * (1.0 - dayLevel * v.DAY_DIM) * (1.0 + 0.5 * ga) * hide, v.HEIGHT)
            if (ck >= 0.0) for (i in 0 until 2) {   // and a green and a purple glow, sliding apart and back with it
                val off = (if (i == 0) -1.0 else 1.0) * Visuals.OrbSphere.SIZE * spread
                bOrbHalo.add(fs.foDrawX + cos(fs.heading) * off, py, fs.foDrawZ - sin(fs.heading) * off, v.SIZE * .8, v.SIZE * .8, keepHue(if (i == 0) Palette.ghost else Palette.shock), v.ALPHA * spread * .8, v.HEIGHT)
            }
        }
    }

    /** A dim violet halo around each black hole that carries through the fog, and a few orbiting sparks. */
    private fun buildBlackHoleGlow(s: Simulation, t: Double) {
        sight(s)?.let { r -> bHoleGlow.add(r[0], r[1], r[2], r[3] * 5.0, r[3] * 5.0, Palette.purple, .42)
            for (k in 0 until 16) { val a = t * (1.6 - k * .06) + k * 1.7; val rad = r[3] * (1.15 + (k % 4) * .16); bHoleGlow.add(r[0] + cos(a) * rad, r[1] + sin(a * .9 + k) * r[3] * .3, r[2] + sin(a) * rad, 1.5, 1.5, Palette.lavender, .8) }; return }
        if (s.mode != GameMode.FREEROAM) return
        var hi = 0
        for (h in holesAround(s.x, s.z)) {
            val d = hypot(h.x - s.x, h.z - s.z)
            if (d >= HOLE_SEE) continue
            if (hi >= Visuals.BlackHole.MAX_VISIBLE || s.warp >= 0) break
            val hy = groundHeight(h.x, h.z) + HOLE_HEIGHT + sin(t * .6 + hi) * Visuals.BlackHole.BOB
            bHoleGlow.add(h.x, hy, h.z, 22.0, 22.0, Palette.purple, .3)
            for (k in 0 until 9) {
                val a = t * (1.4 - k * .13) + k * 1.7; val rad = 3.3 + (k % 4) * .7
                bHoleGlow.add(h.x + cos(a) * rad, hy + sin(a * .9 + k) * .5, h.z + sin(a) * rad, .55, .55, Palette.lavender, .8)
            }
            hi++
        }
    }

    /** The sprite program and everything that is the same for every batch this frame (camera, fog, encoding): set once, not per batch. */
    /** [mirror]: the sprites of the other world (the ground-plane mirror of this one): the camera's up/right and position are mirrored with it. */
    private fun beginSprites(mirror: Boolean = false) {
        val e = engine
        val m = if (mirror) -1f else 1f
        GL.glUseProgram(spriteProg)
        GL.glUniformMatrix4fv(loc(spriteProg, "uVP"), 1, false, vp, 0)
        // Camera right/up are the first two rows of the view rotation.
        GL.glUniform3f(loc(spriteProg, "uRight"), view[0], m * view[4], view[8])
        GL.glUniform3f(loc(spriteProg, "uUp"), view[1], m * view[5], view[9])
        GL.glUniform1i(loc(spriteProg, "uTex"), 0)
        GL.glUniform3f(loc(spriteProg, "uCam"), e.camera.ex.toFloat(), if (mirror) eyeY else e.camera.ey.toFloat(), e.camera.ez.toFloat())
        GL.glUniform3f(loc(spriteProg, "uFwd"), camFwdX, camFwdY, camFwdZ)
        val a = airHere(); GL.glUniform3f(loc(spriteProg, "uFog"), a[0], a[1], a[2])
        GL.glUniform1f(loc(spriteProg, "uFogNear"), fogNear); GL.glUniform1f(loc(spriteProg, "uFogFar"), fogFar)
        GL.glUniform1f(loc(spriteProg, "uEncode"), encode)
        // All the batches go up together, one behind the other, into a store of their own for this frame: writing each of them over the one just drawn made the driver wait for it or copy it (5.9.0).
        var n = 0; for (b in spriteBatches) { b.at = n; n += b.count }
        if (n > 0) {
            GL.glBindVertexArray(0); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, spriteVbo); GL.glBufferData(GL.GL_ARRAY_BUFFER, n * 40, null, GL.GL_STREAM_DRAW)
            for (b in spriteBatches) if (b.count > 0) { b.data.position(0).limit(b.count * 10); GL.glBufferSubData(GL.GL_ARRAY_BUFFER, b.at * 40, b.count * 40, b.data); b.data.limit(b.data.capacity()).position(b.count * 10) }; LoadLog.up(n * 40)
        }
    }

    private fun drawSprites(b: Sprites) {
        if (b.count > 0) {
            GL.glUniform1f(loc(spriteProg, "uFogOn"), if (b.fog) 1f else 0f)
            GL.glUniform1f(loc(spriteProg, "uFlat"), if (b.flat) 1f else 0f); GL.glUniform1f(loc(spriteProg, "uTint"), if (b.tint) 1f else 0f)
            // Flat patches lie a hand's breadth over the displaced ground: pulled slightly towards the camera so no hump cuts them.
            if (b.flat) { GL.glEnable(GL.GL_POLYGON_OFFSET_FILL); GL.glPolygonOffset(-2f, -4f) }
            GL.glEnable(GL.GL_BLEND)
            if (b.tint) GL.glBlendFuncSeparate(GL.GL_DST_COLOR, GL.GL_SRC_COLOR, GL.GL_ZERO, GL.GL_ONE)   // (twice the product of the two: one half leaves things as they are)
            else Stray.blend(GL.GL_SRC_ALPHA, if (b.additive) GL.GL_ONE else GL.GL_ONE_MINUS_SRC_ALPHA, b.stray)
            GL.glDepthMask(false)
            GL.glActiveTexture(GL.GL_TEXTURE0); GL.glBindTexture(GL.GL_TEXTURE_2D, b.texture())
            GL.glBindVertexArray(spriteVao); GL.glBindBuffer(GL.GL_ARRAY_BUFFER, spriteVbo)
            val o = b.at * 40
            GL.glVertexAttribPointer(0, 3, GL.GL_FLOAT, false, 40, o); GL.glVertexAttribPointer(1, 2, GL.GL_FLOAT, false, 40, o + 12); GL.glVertexAttribPointer(2, 4, GL.GL_FLOAT, false, 40, o + 20); GL.glVertexAttribPointer(3, 1, GL.GL_FLOAT, false, 40, o + 36)
            GL.glDrawArraysInstanced(GL.GL_TRIANGLE_STRIP, 0, 4, b.count)
            GL.glBindVertexArray(0)
            GL.glDepthMask(true); GL.glDisable(GL.GL_BLEND)
            if (b.flat) GL.glDisable(GL.GL_POLYGON_OFFSET_FILL)
        }
        if (b === bWarpSpores) b.clear()   // filled while drawing the world, before the sprites
    }

    /** How fine the picture is and how many of them a second there are, set to this phone by itself (gl/AutoTune.kt); what was found is kept for the next start. */
    private inner class Tuner {
        private val weak = (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.let {
            it.isLowRamDevice || (Runtime.getRuntime().availableProcessors() <= 4 && it.memoryClass <= 192)
        } ?: false
        // (what was found before 8.9.0 was found with another way to make the picture, and 60 was given up too soon: it is found anew. But a phone that had the full picture keeps it)
        private val prefs = context.getSharedPreferences("perf890", Context.MODE_PRIVATE).also { p -> if (!p.contains("at60")) context.getSharedPreferences("perf881", Context.MODE_PRIVATE).let { was ->
            p.edit().also { e -> if (was.getInt("at60", -1) == 0 && !was.getBoolean("held30", false)) { e.putInt("at60", 0); if (was.getInt("race_at60", -1) == 0) e.putInt("race_at60", 0) }; e.putBoolean("modest", was.getBoolean("modest", false)) }.apply() } }
        /** A middling GPU, by its name (gl/Quality.kt, Phone). */
        var modest = prefs.getBoolean("modest", false); private set
        fun meet(gpu: String?) { val m = Phone.modest(gpu); if (m != modest) { modest = m; prefs.edit().putBoolean("modest", m).apply() }; own.auto.expect(m) }
        /** The woods and the course cost differently: each keeps what was found for it. The course begins, the first time, where the woods are. */
        private inner class Own(val key: String, from: AutoTune.Memory?) {
            val memory = AutoTune.Memory(prefs.getInt(key + "at60", from?.at60 ?: -1), prefs.getInt(key + "at30", from?.at30 ?: -1), prefs.getBoolean(key + "held30", from?.held30 ?: false),
                prefs.getFloat(key + "wait", AutoTune.WAIT.toFloat()).toDouble(), prefs.getFloat(key + "waitRate", AutoTune.WAIT_RATE.toFloat()).toDouble(),
                prefs.getInt(key + "no60", from?.no60?.let { max(-1, it - 2) } ?: -1), prefs.getInt(key + "no30", from?.no30?.let { max(-1, it - 2) } ?: -1), prefs.getInt(key + "ok60", -1), prefs.getInt(key + "ok30", -1), prefs.getFloat(key + "clean", 0f).toDouble())
            val auto = AutoTune(minOf(START_DENSITY, surfaceDensity), weak, memory)
        }
        private val woods = Own("", null)
        private val course by lazy { Own("race_", woods.memory) }
        private var own = woods
        val auto get() = own.auto
        private var saveIn = 4.0
        /** True when the other one has just taken over. */
        fun choose(onCourse: Boolean): Boolean {
            val to = if (onCourse) course else woods
            if (to === own) return false
            if (auto.dirty) save()
            own = to; auto.expect(modest); auto.enter(); saveIn = 4.0
            return true
        }
        /** What part of the surface's pixels the scene is drawn with. */
        val scale get() = auto.step.density / surfaceDensity
        /** Kept once it has stood for some seconds, and as the app goes away. */
        fun keep(dt: Double) { if (!auto.dirty) return; saveIn -= dt; if (saveIn < 0) save() }
        fun save() { auto.dirty = false; saveIn = 4.0; val memory = own.memory; val key = own.key
            prefs.edit().putInt(key + "at60", memory.at60).putInt(key + "at30", memory.at30).putBoolean(key + "held30", memory.held30).putFloat(key + "wait", memory.wait.toFloat()).putFloat(key + "waitRate", memory.waitRate.toFloat())
                .putInt(key + "no60", memory.no60).putInt(key + "no30", memory.no30).putInt(key + "ok60", memory.ok60).putInt(key + "ok30", memory.ok30).putFloat(key + "clean", memory.clean.toFloat()).apply() }
    }
}
