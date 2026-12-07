package com.woodlandweave.run.gl

import kotlin.math.pow

/** The forest palette from styles.css. Lighting runs in linear space, output is gamma 2.2. */
object Palette {
    // Match Three.js ColorManagement's IEC 61966-2-1 sRGB transfer curve.
    // A simple pow(2.2) approximation shifts dark forest tones noticeably.
    private fun decodeSrgb(v: Float) = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    fun encodeSrgb(v: Float) = if (v <= 0.0031308f) 12.92f * v else 1.055f * v.coerceAtLeast(0f).pow(1f / 2.4f) - 0.055f
    fun encodeSrgb(rgb: FloatArray) = FloatArray(3) { encodeSrgb(rgb[it].coerceIn(0f, 1f)) }

    private fun lin(hex: Int) = floatArrayOf(
        decodeSrgb(((hex shr 16) and 255) / 255f),
        decodeSrgb(((hex shr 8) and 255) / 255f),
        decodeSrgb((hex and 255) / 255f),
    )

    fun srgb(hex: Int) = floatArrayOf(((hex shr 16) and 255) / 255f, ((hex shr 8) and 255) / 255f, (hex and 255) / 255f)

    val fog = lin(0x081030); val moon = lin(0x7a92ff); val lamp = lin(0xffe6b8)
    val green = lin(0x24d975); val purple = lin(0x883cdb); val lavender = lin(0xc8b8e0); val lemon = lin(0xf6ff4f)
    val trunk = lin(0xb8a58c); val ground = lin(0x9aa896); val crown = lin(0x17251c)
    // Muted forest-floor pollen: soft moss-sage and warm seed-head cream, never neon.
    val pollen = lin(0xd3d5a0); val pollenWarm = lin(0xd9bd88); val pollenDay = lin(0xe8a21c)
    // Christmas: snow, the cold tint of the sky and fog, and the colours of the bulbs on the pines.
    val snow = lin(0xf2f7ff); val xmasFog = lin(0x2a5fc0); val xmasSky = lin(0x6aa8ff)
    val bulbs = arrayOf(lin(0xff2a3a), lin(0xffc23a), lin(0x2bff6a), lin(0x3aa0ff))
    val portal = lin(0xa58cff)
    val ember = lin(0xff2a1a); val pursuer = lin(0xff1e10); val blood = lin(0x3a0605)
    val freezer = lin(0x2b6cff); val ghost = lin(0x2ee88a); val shock = lin(0xb04dff); val boost = lin(0xffe81a); val secret = lin(0x7fe8d8)
    // The inner ripples of the orbs: the thin veils that flow inside the glass (Shaders.ORB_FS; they go to white where they are dense). Every orb has its own
    // colour (above) and its own ripple colour here; the default of each is the neon lemon the ripples always had.
    val freezerVeil = lin(0xeaff61); val ghostVeil = lin(0xeaff61); val shockVeil = lin(0xeaff61); val boostVeil = lin(0xeaff61)
    // How opaque the ripples are (0 = invisible .. 1 = full; each orb has its own): lower makes them fainter and more see-through, which is the way to soften dark
    // (black) ripples. 1.0 is how the ripples were drawn before this setting.
    val freezerVeilOpacity = 1.0f; val ghostVeilOpacity = 1.0f; val shockVeilOpacity = 1.0f; val boostVeilOpacity = 1.0f
    // The Follow orb (the red one) has its own colour and ripples as well; its colour was the gate/black-hole ember before, now they are told apart. Its ripples are black (like ink in red glass).
    val followOrb = lin(0xff4a14); val followVeil = lin(0x000000)   // a glowing orange-red fire sphere with thick black ink smoke curling inside
    val followVeilOpacity = 1.0f   // ...full: the black is solid ink, not a see-through smudge (lower it to make it see-through)
    // Relics: the six sphere colours of the fairy ring, and the three odd spores that drift in a spore spiral.
    val fairy = intArrayOf(0x2b6cff, 0x2ee88a, 0xb04dff, 0xff7a3d, 0xf6ff4f, 0xff6bd6).map { lin(it) }
    val spiralTrio = intArrayOf(0xff6bd6, 0x6bffe1, 0xffd36b).map { lin(it) }
    // More saturated daytime atmosphere: emerald foliage haze and a clearer blue sky.
    val dayFog = lin(0x2f8f6e); val daySky = lin(0x3d8ce6); val dayFogLight = lin(0x58bd8c); val daySkyLight = lin(0x62b0fa); val ghostGlow = lin(0xeaf6ff)
    // Distinct, vivid key-light colours: golden sunrise, warm bright noon, orange-red sunset.
    val sunDawn = lin(0xffb43a); val sunDay = lin(0xffeeb0); val sunDusk = lin(0xff3a78)

    fun mix(a: FloatArray, b: FloatArray, t: Float) = FloatArray(3) { a[it] + (b[it] - a[it]) * t }

    /** The odd, saturated colours the wormhole paints its relics and spores with. */
    val odd = intArrayOf(0xff6bd6, 0x6bffe1, 0xffd36b, 0x9b8cff, 0x8dff6b, 0xff7a6b, 0x6bb8ff, 0xe2ff6b).map { lin(it) }
}

/** Cheap deterministic noise, identical to the web build's rnd(). */
fun rnd(i: Double, k: Double): Double {
    val v = kotlin.math.sin(i * 127.1 + k * 311.7) * 43758.5453
    return v - kotlin.math.floor(v)
}
