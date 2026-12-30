/*
 * Woodland Weave Run - gl/Light.kt
 * One light and one air for the whole game (5.2.0): the pieces of GLSL that every world shader is put together from, in the wood and on the Racer's courses alike.
 *
 *  AIR      the fog and what is seen in it. A thing far off does not fade into one flat colour but into what lies behind it in that direction (behind()): the sky, and the
 *           silhouettes of the land out to 1.6 km. So the fog can close as early as it ever did - nothing is drawn beyond it, that is what makes it cheap - and one still sees far.
 *  SHADOW   the key light's shadow map, faded out towards its border (no line on the ground where the map ends).
 *  POINT    a light with a place: the lamp, the pickups, a cave's crystals, the pursuer.
 *
 * The silhouettes come from world/Horizon.kt, the colours of an hour and a land from gl/Air.kt.
 */
package com.woodlandweave.run.gl

object Light {
    /** The unit the silhouettes' texture lives on: nothing else uses it. */
    const val HORIZON_UNIT = 12
    /** The one of the crowns' shade. */
    const val CROWN_UNIT = 3; const val CROWN_RES = 1024   // (all of it on a course; half as wide and high in the woods)
    /** And the one of the hills' shadow. */
    const val HILL_UNIT = 13

    /** For a vertex shader: how deep (m) a place stands in the shadow of the hills (world/HillShade.kt); under 0: in the light. */
    const val HILL_VS = """
uniform highp sampler2D uHill; uniform vec4 uHillAt; uniform vec2 uHillK;   // the height of the shadow by the map (xy: its corner, zw: 1 / its size); x: its middle height, y: how much of it there is
float hillAt(vec3 w) { return uHillK.y <= 0.0 ? -6.0 : textureLod(uHill, (w.xz - uHillAt.xy) * uHillAt.zw, 0.0).r + uHillK.x - w.y; }
"""
    /**
     * For its fragment shader: how deep in the hills' shade a place is (0..1), and what is left of the key light in it: a hill's shade is wide, the sky lights it, so it is never as
     * dark as a trunk's; and what stands in it throws no shadow of its own.
     */
    const val HILL_FS = """
uniform highp vec2 uHillK;
const float HILL_LEFT = 0.13, HILL_LEAF = 0.50;
float inHill(float deep) { return uHillK.y * smoothstep(0.05, 1.4, deep); }
"""

    /** Needs uCam, uFog, uMoonDir (unit length) of the shader it goes into. */
    const val AIR = """
uniform float uFogNear, uFogFar;
uniform sampler2D uHorizon;        // by the compass (s), two bakes (t): how high (the sine) the land stands against the sky, 46-130 m, -420 m, -1600 m away
uniform vec4 uAir;                 // x: between the two bakes, y: how open the sky is over the fog, z: how deep the fog stands at the horizon, w: how much of the silhouettes is seen
uniform vec3 uRidge[3], uZenith, uSunGlow;
// How much of the air's colour a thing r metres away has taken: clear near, then ever quicker, whole at uFogFar.
float mist(float r) { float f = smoothstep(uFogNear, uFogFar, r); return f * (0.55 + 0.45 * f); }
// What one sees in direction d where nothing stands.
vec3 behind(vec3 d) {
  float h = max(d.y, 0.0) * uAir.z;
  vec3 col = mix(uFog, uZenith, uAir.y * h / (1.0 + h));
  float c = max(dot(d, uMoonDir), 0.0); float c2 = c * c; c2 *= c2; col += uSunGlow * (c2 * c2);
  if (uAir.w > 0.0 && d.y < 0.75) {
    vec3 e = texture(uHorizon, vec2(atan(d.x, d.z) * 0.15915494, uAir.x)).rgb - d.y;    // under the crest (> 0) or over it
    vec3 k = smoothstep(vec3(-0.006, -0.004, -0.003), vec3(0.006, 0.004, 0.003), e) * (0.25 + 0.75 / (1.0 + max(e, 0.0) * vec3(5.0, 9.0, 14.0))) * uAir.w;   // (the fog lies in the valleys: each ridge pales downwards)
    col = mix(col, uRidge[2], k.z); col = mix(col, uRidge[1], k.y); col = mix(col, uRidge[0], k.x);
  }
  return col;
}
"""

    const val SHADOW = """
uniform float uShadowOn, uShadowK;   // (without a shadow map they only gate the canopy's light)
#ifdef Q_SHADOW
uniform mat4 uLightVP0; uniform sampler2DShadow uShadow0, uCrownMap; uniform float uShadowTexel;
uniform vec3 uShadowMid, uCrownMid;       // where in either map its light is asked for: xy: the middle, z: how far from it. The maps are wider than that and stay for a while (7.5.0); the border goes along smoothly
uniform vec3 uCrownScale, uCrownShift;    // from a place in the one map to the same place in the other: both are seen from the same side (and the light's bias is in it)
// What the key light has on its way, x: solid things (stems, roots, limbs, stones, rock), y: crowns; 1: nothing. The crowns have a map of their own: so the beams, which ask the
// map of the solid parts, stay as they are, a crown's shade has a softer edge than a trunk's, and what stands under it can take less of it than the ground.
// On a course that second map is a wide one, and the stems are in it too: it goes on where the first one ends (7.6.1).
// Four taps in all, each a bilinear compare in hardware: three for the edge of a thin branch, one for the crowns; beyond the first map only that one.
vec2 shadeAt(vec3 wp, vec3 n) {
  if (uShadowOn < 0.5) return vec2(1.0);
  vec3 s = (uLightVP0 * vec4(wp + n * 0.07, 1.0)).xyz * 0.5 + 0.5, c = s * uCrownScale + uCrownShift; vec2 v = vec2(1.0);
  vec2 e = abs(c.xy - uCrownMid.xy); float in_ = 1.0 - max(e.x, e.y) / uCrownMid.z;
  if (in_ > 0.0 && c.z < 1.0) v.y = mix(1.0, texture(uCrownMap, c), smoothstep(0.0, 0.20, in_));
  e = abs(s.xy - uShadowMid.xy); in_ = uShadowMid.z - max(e.x, e.y);
  if (in_ > 0.0 && s.z < 1.0) {
    float o = 0.6 * uShadowTexel, z = s.z - 0.0009;
    v.x = mix(1.0, (texture(uShadow0, vec3(s.xy + vec2(-o, -0.6 * o), z)) + texture(uShadow0, vec3(s.xy + vec2(o, -0.6 * o), z)) + texture(uShadow0, vec3(s.xy + vec2(0.0, o), z))) / 3.0, smoothstep(0.0, 0.07, in_));
  }
  return mix(vec2(1.0), v, uShadowK);
}
#endif
"""

    const val POINT = """
// 1 at the light, exactly 0 from r metres on: beyond that a light is not worked out at all.
float falloff(float d, float r) { float q = d / r; q *= q; float k = clamp(1.0 - q * q, 0.0, 1.0); return k * k; }
// What of a light coming along l falls on a surface facing n; w: how far it reaches round it.
float facing(vec3 n, vec3 l, float w) { return w + (1.0 - w) * max(dot(n, l), 0.0); }
// The orb's light close by was made for a dark floor. On snow the whole of it left nothing but white: there it goes softly to a limit, as an eye takes it, and the grain stays to be seen (8.8.0).
vec3 onSnow(vec3 e, float snow) { return e / (1.0 + snow * 0.45 * max(e.r, max(e.g, e.b))); }
"""
}
