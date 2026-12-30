/*
 * Woodland Weave Run - gl/Shaders.kt
 * Every GLSL source of the game: ground, bark, crowns, orbs (ORB_FS), sprites, sky, black holes, the shadow and the
 * post pass. Shared snippets (terrain height, fog) are spliced in as constants.
 */
package com.woodlandweave.run.gl


object Shaders {
    /** A list of doubles as GLSL float literals ("1.0, 2.5"). */
    /**
     * The canopy as a light filter, a fixed property of the WORLD: a function of world position and the light direction only,
     * never of the camera, the heading, what is loaded or what the shadow map holds. Light and shadow are handled apart:
     * the shadow map holds only the solid parts (trunks, roots, branches); how much the foliage lets through is this field.
     * A ray from point p towards the light crosses the canopy layer at a place q; if there is an opening in the foliage at
     * q the sun reaches p, otherwise (almost) not. So a beam is a slanting column below an opening, a pool of light on the
     * ground is where such a column ends, and both are in the same place from every side, out to any distance, exactly as
     * if the forest had been generated that way. Points above the canopy are never shaded by it.
     */
    private const val SUN_GAP_FN = """
uniform float uBase;   // how high the land lies round the runner (m): heights over the ground are counted from there
float canopyOpen(vec2 p) {
  float a = sin(p.x * 0.21 + sin(p.y * 0.13) * 1.7);
  float b = sin(p.y * 0.19 + sin(p.x * 0.15) * 1.5);
  return a * b;
}
// Where the ray from p towards the light crosses the canopy layer: the field value there (1 = middle of an opening).
float sunField(vec3 p, vec3 L) {
  // (not held at the layer: the pattern runs on along the light, so on a hill the pools and the beams are as fixed in the world as in the level wood)
  float t = (15.0 - p.y) / max(L.y, 0.12);
  return canopyOpen(p.xz + L.xz * t);
}
// Light pool profile of one opening: a bright core that fades smoothly outwards to nothing at the rim (no flat plateau).
// x = core (strong middle), y = halo (wide soft skirt).
vec2 sunPool(float field) {
  float halo = smoothstep(-0.05, 0.62, field);
  float core = smoothstep(0.38, 0.96, field);
  return vec2(core * core * (3.0 - 2.0 * core), halo * halo);
}
float sunGap(vec3 p, vec3 L, float lowest) {
  float t = (15.0 - p.y) / max(L.y, 0.12);
  vec2 q = p.xz + L.xz * t;
  float opening = smoothstep(0.0, 0.65, canopyOpen(q));
  float passes = mix(lowest, 1.0, opening);
  return mix(passes, 1.0, smoothstep(15.0, 23.0, p.y - uBase));
}
"""

    /** Wind (High tier): the whole tree leans with a gust. A smooth field in world space, so branches and crowns stay attached. */
    private const val WIND_FN = """
uniform float uTime;
uniform vec3 uSway;   // x: sway of a tree top (metres); y, z unused
// How far the wind moves what is so high over the foot of its tree.
vec2 swayOf(vec3 w, float high) {
  float ph = uTime * 1.25 + w.x * 0.21 + w.z * 0.17, gust = sin(ph) + 0.5 * sin(ph * 2.3 + 1.7) + 0.25 * sin(uTime * 0.37 + w.x * 0.05);
  return vec2(0.82, 0.57) * gust * uSway.x * smoothstep(1.5, 15.0, high);
}
vec4 placeVertex(mat4 m, vec3 p) {
  vec4 w = vec4((m * vec4(p, 1.0)).xyz, 1.0);   // (a stone's matrix carries its land in the corner that is always 0: gl/Signs.kt)
  if (uSway.x > 0.0) w.xz += swayOf(w.xyz, w.y - m[3].y - 1.1);   // (over its own foot: a tree is anchored 1.1 m under the ground)
  return w;
}
"""

    /** How much of a day's light gets to the leaves on a crown's shady side (Air.fill; 8.8.0, until then they were black at noon). */
    private const val LEAF_DAY = "3.2"
    /** How much of the light behind it comes through the snow on a bough: little of it, and nothing green (8.8.0; it was as much as through a leaf, and against the sun the snow glowed like a lime). */
    private const val SNOW_THROUGH = "0.55"

    /** The leaves inside a life-like crown: the thick of a photographed bough, laid over it again and again, turned about each time so that no edge shows. Their brightness and hue as the boughs' (CUT_FS), but in the shade; a: how bright. */
    private const val INNER_FN = """vec4 innerLeaves(sampler2D pic, vec2 q, vec2 cell, float bias) {
  q = mat2(0.80, 0.60, -0.60, 0.80) * q;
  vec4 t = textureGrad(pic, (cell + vec2(0.29, 0.34) + 0.46 * abs(fract(q) * 2.0 - 1.0)) * 0.5, dFdx(q) * 0.46 * bias, dFdy(q) * 0.46 * bias); float l = dot(t.rgb, vec3(0.2126, 0.7152, 0.0722));
  float k = mix(0.42, 0.72, smoothstep(0.15, 0.80, t.a)) / 0.20; return vec4(mix(vec3(l), t.rgb, 0.42) * k, l * k);
}
"""

    private const val TRUNK_SHADOW_FN = """
// Analytic shadow of the nearby trunks and stones (upright round bodies) for a light with a place: the ray from the light to the shaded point must clear
// every listed one. Soft edges. The shadow begins at the very foot (6.1.1): how near the ray comes to a body's middle is measured against how far from it
// the point itself and the light are. So what looks at the light is lit up to the bark, the bark's own far side and the ground behind it are dark. (A ring half as
// wide again as the trunk used to be left out, so that a trunk did not shade itself: the ground glowed all round every foot.)
float trunkShadow(int slot, vec3 lp, vec3 p) {
  vec2 a = lp.xz; vec2 ab = p.xz - a;
  float len2 = max(dot(ab, ab), 1e-4);
  float s = 1.0;
  for (int j = 0; j < 6; j++) {
    vec4 t = uOcc[slot * 6 + j];
    if (t.z <= 0.0) break;
    vec2 ac = t.xy - a;
    float h = clamp(dot(ac, ab) / len2, 0.0, 1.0);
    float clear = max(min(t.z * 1.35, 0.98 * min(length(p.xz - t.xy), length(ac))), 1e-3);
    s *= smoothstep(clear * 0.556, clear, length(ac - ab * h));
  }
  return s;
}
"""

    val LIT_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNor;
layout(location=2) in vec2 aUv;
layout(location=3) in vec4 iA;
layout(location=4) in vec4 iB;
layout(location=5) in vec4 iC;
layout(location=6) in vec4 iD;
uniform mat4 uVP;
out vec3 vN; out vec3 vW; out vec2 vUv; out float vLY; flat out float vStand;   // (vStand: how far off the tree itself stands; or, below 0, how far it is on its way over into its card: -1 it has not begun .. -2 it is there. GameRenderer.fillInstances)
uniform vec3 uCam;
${Light.HILL_VS}out float vHill; flat out vec4 vStone; flat out vec2 vSign; uniform float uSnow; uniform vec2 uSnowUp;   // (a stone's place, how thick and how high it is, and its land: its signs; how much snow lies on it: on a course's mountain more and more from a height on)
$WIND_FN
void main() {
  mat4 m = mat4(iA, iB, iC, iD); vStone = vec4(m[3].x, m[3].z, length(m[0].xyz), length(m[1].xyz)); vSign = vec2(iA.w, max(uSnow, 0.75 * clamp((m[3].y - uSnowUp.x) * uSnowUp.y, 0.0, 1.0)));
  vLY = aPos.y;
  vec4 w = placeVertex(m, aPos);
  vec3 s2 = vec3(dot(m[0].xyz, m[0].xyz), dot(m[1].xyz, m[1].xyz), dot(m[2].xyz, m[2].xyz));
  vN = normalize(mat3(m) * (aNor / max(s2, vec3(1e-6)))) * length(aNor);   // (its length: how much light gets there, gl/Foliage.kt; everywhere else 1)
  vW = w.xyz; vUv = aUv; vStand = iB.w > 0.5 ? -iB.w : distance(m[3].xz, uCam.xz); vHill = hillAt(vW);
  gl_Position = uVP * w;
}
"""

    /** The lit fragment shader; [litFs] adds the quality defines (Q_ENV, Q_SHADOW). */
    fun litFs(defines: String) = LIT_FS.replace("//DEFINES", defines)

    val LIT_FS = """#version 300 es
precision highp float;
precision highp sampler2DShadow;
//DEFINES
in vec3 vN; in vec3 vW; in vec2 vUv; in float vLY;
uniform vec3 uColor, uEmissive, uFog, uCam, uFwd, uSky, uGroundC, uMoonDir, uMoon, uLampPos, uLampCol, uRedPos, uRedCol, uFloodDir, uFloodCol, uRedRim;
uniform vec4 uLocalPos[4]; // xyz = light position, w = intensity
uniform vec4 uOcc[30];      // trunks that can block a light: xz, radius (6 per light; slots 0..3 pickups, 4 the lamp)
uniform float uLodBias, uStir;   // (uStir: where the pictures are woven the dots are others in every frame, so they melt into each other)
uniform vec4 uLocalColor[4]; // rgb = light colour, w = radius
uniform float uLampSoft;
#ifndef WILD
flat in vec4 vStone; flat in vec2 vSign; uniform vec4 uSigns[8];   // (by land: the colour of its signs, and which pattern; gl/Signs.kt)
#define SNOWY vSign.y
#else
#define SNOWY uSnow
#endif
uniform vec4 uFill;   // (what of the day gets into a shade; how much of a day it is)
uniform float uAlpha, uMaps, uHemi, uLampI, uRedI, uNormalScale, uRough, uLights, uRed, uFogOn, uEncode, uMetal, uSnow;
#ifdef ONLY
#define uMode ONLY   // (a program for one material: the compiler throws everything else out)
#else
uniform int uMode;
#endif
uniform vec2 uUvScale;
uniform float uDim;   // how much of the sky's light does not get there (a pillar in a cave)
uniform vec4 uLeaf;   // what the light finds in the leaves (rgb), and how much of the wood's purple-green shimmer they have (a)
uniform float uRich;   // 1: what shines through a leaf is warmer and brighter
#ifdef FAR
// A tree goes over from its whole shape into the picture of itself: for that while both are drawn, and each fills exactly the dots the other leaves. In the wood each does so by itself, in a moment (8.8.1); on a course
// between uSwap.x and .y metres. z: 1 the whole one, -1 the other.
flat in float vStand; uniform vec3 uSwap;
#endif
#ifdef HILL
in float vHill;
${Light.HILL_FS}#endif
uniform float uBare;       // 1: the volcano's land, where no moss grows on the stones
uniform vec2 uTreeFade;   // radial distances: trees are fully solid up to x and fully dissolved at y

uniform sampler2D uTex, uNorm, uRoughTex;
uniform float uTime;
#ifdef WILD
// The wilds (gl/WildsRenderer.kt): the ground and the caves' rock. What lies there: the share of land B, of land C (the rest is the old wood's floor), snow, how dark (a cave).
in vec4 vWild; in float vCaveAir;   // (vCaveAir: how much of the air on the way to it is a cave's)
uniform sampler2D uSoilB, uSoilC, uRockT;       // rg: the bumps' slope, b: how light
uniform vec3 uWB[3], uWC[3], uWRock[2], uVein;  // a land: its soil, what grows on it, (its scale, -, -); the rock: lit, dark; the crystals' light
uniform highp float uHot;                             // 1: the volcano is near, and vWild.b is no snow but how warm it is by the lava
uniform vec4 uWater; uniform float uRockAll;    // the water nearby: middle x, z, reach, level (reach 0: none); 1: this is a vault, rock all over
${CourseShaders.VEINS}${CourseShaders.SNOW}${BulbLight.GLSL}void soilOf(sampler2D t, vec3 k[3], float patches, vec3 g, float near, out vec3 col, out vec3 n) {
  vec3 a = texture(t, vW.xz * k[2].x).rgb, b = texture(t, vW.zx * k[2].x * 0.29 + 0.21).rgb;
  float l = mix(a.b, b.b, 0.38); float grow = smoothstep(0.34, 0.70, patches * 0.62 + b.b * 0.42 - (1.0 - g.y) * 1.4 + 0.10);
  col = mix(k[0], k[1], grow * 0.88) * (0.40 + 1.05 * l) * (0.80 + 0.40 * patches);
  n = normalize(g + vec3(a.r - 0.5, 0.0, a.g - 0.5) * (1.15 * near) + vec3(b.r - 0.5, 0.0, b.g - 0.5) * 0.35);
}
#endif
// Day gate: the real round hole in the ground. uHole = (x, z, radius, mode): mode > 0 shows the other world (uPortal, rendered from a second
// camera with the same projection, so a screen-space lookup is perspective-correct), mode < 0 only cuts the hole (the pass that renders that world).
uniform vec4 uHole; uniform vec2 uScreen; uniform sampler2D uPortal;
uniform vec3 uHoleLens;   // the membrane's lens: the middle of the hole on screen (0..1) and the strength
// The other world exists only below the ground plane: while it is drawn (uClip.x > 0) everything of it that would come up above the plane
// (what is below uClip.y before it is mirrored) is dropped.
uniform vec2 uClip;
$SUN_GAP_FN
${Light.AIR}${Light.SHADOW}
const float CROWN_LEFT = 0.16, OPEN_SUN = 1.0, POOL_OPEN = 0.35;
out vec4 o;
const float PI = 3.14159265;
vec3 srgbToLinear(vec3 c) {
  vec3 lo = c / 12.92;
  vec3 hi = pow((c + 0.055) / 1.055, vec3(2.4));
  return vec3(
    c.r <= 0.04045 ? lo.r : hi.r,
    c.g <= 0.04045 ? lo.g : hi.g,
    c.b <= 0.04045 ? lo.b : hi.b
  );
}
vec3 linearToSrgb(vec3 c) {
  c = max(c, vec3(0.0));
  vec3 lo = c * 12.92;
  vec3 hi = 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055;
  return vec3(
    c.r <= 0.0031308 ? lo.r : hi.r,
    c.g <= 0.0031308 ? lo.g : hi.g,
    c.b <= 0.0031308 ? lo.b : hi.b
  );
}
${Light.POINT}
${TRUNK_SHADOW_FN}float vGGX(float a, float nl, float nv) {
  float a2 = a * a;
  float gv = nl * sqrt(a2 + (1.0 - a2) * nv * nv);
  float gl = nv * sqrt(a2 + (1.0 - a2) * nl * nl);
  return 0.5 / max(gv + gl, 1e-6);
}
float dGGX(float a, float nh) { float a2 = a * a; float d = nh * nh * (a2 - 1.0) + 1.0; return a2 / (PI * d * d); }
// Diffuse + GGX specular for one light, the way three.js's standard material shades it.
vec3 light(vec3 n, vec3 v, vec3 l, vec3 irradiance, vec3 albedo, float alpha) {
  float nl = max(dot(n, l), 0.0);
  if (nl <= 0.0) return vec3(0.0);
  vec3 h = normalize(l + v);
  float nv = max(abs(dot(n, v)), 1e-4), nh = max(dot(n, h), 0.0), vh = max(dot(v, h), 0.0);
  // MeshStandardMaterial: diffuse fades with metalness, the specular colour turns towards the albedo.
  vec3 f0 = mix(vec3(0.04), albedo, uMetal);
  vec3 F = f0 + (vec3(1.0) - f0) * pow(1.0 - vh, 5.0);
  return (albedo * (1.0 - uMetal) / PI + F * vGGX(alpha, nl, nv) * dGGX(alpha, nh)) * irradiance * nl;
}
// The lights with a place (the lamp, the pickups, the pursuer): on a rough surface their highlight is so broad that it is an even sheen (fitted to the full model below).
vec3 near_(vec3 n, vec3 v, vec3 l, vec3 irradiance, vec3 albedo, float alpha) {
#ifdef ONLY
  float nl = max(dot(n, l), 0.0); return (albedo / PI * nl + 0.0040 * min(nl * 4.0, 1.0)) * irradiance;
#else
  return light(n, v, l, irradiance, albedo, alpha);
#endif
}
vec3 perturb(vec3 n, vec3 pos, vec2 uv, vec3 m) {
  vec3 q0 = dFdx(pos), q1 = dFdy(pos);
  vec2 s0 = dFdx(uv), s1 = dFdy(uv);
  vec3 q1p = cross(q1, n), q0p = cross(n, q0);
  vec3 T = q1p * s0.x + q0p * s1.x;
  vec3 B = q1p * s0.y + q0p * s1.y;
  float det = max(dot(T, T), dot(B, B));
  float sc = det == 0.0 ? 0.0 : inversesqrt(det);
  return normalize(T * (m.x * sc) + B * (m.y * sc) + n * m.z);
}
// The air in front of it (gl/Light.kt). By the true distance: it stays the same when the head turns.
vec3 gBehind; float gMist = 0.0;
vec3 finish(vec3 col) {
  col = mix(col, gBehind, gMist * uFogOn);
  // Linear HDR target: keep highlights above 1 (the effect pass encodes). Fallback RGBA8 target: encode here.
  if (uEncode > 0.5) return linearToSrgb(clamp(col, 0.0, 1.0));
  return clamp(col, vec3(0.0), vec3(60000.0));
}
const float LEAF_MID = 0.446;   // (the texture's mean brightness)
uniform float uReal;            // 1: the life-like look (8.6.0)
uniform vec3 uCell;             // which quarter of the boughs' picture the inside of this crown wears, and how often
${INNER_FN}void main() {
  float leafLit = 1.0;
  vec3 toCam = uCam - vW;
  float dist = length(toCam);
  vec3 v = toCam / max(dist, 1e-4);
  gMist = mist(dist); gBehind = uFog;
  // Trunks (4) and crowns (5) dissolve into the fog at the far edge of the draw range with a screen-door
  // dither instead of popping in as solid fog-coloured shapes that suddenly hide the distant lights behind them.
  // The whole trunk and crown thins out together; the holes close up as the tree comes nearer.
#ifndef NEAR   // (the near trees have a program without a discard: a phone's GPU then rejects what they hide before it is shaded)
  if (uMode == 4 || uMode == 5 || uMode == 7) {
    // (they have the very colour of what is behind them by then: the holes cannot be told from the rest)
    float cover = 1.0 - smoothstep(uTreeFade.x, uTreeFade.y, dist); float dots = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))) + uStir);
    if (cover < 1.0 && cover <= dots) discard;
#ifdef FAR
    if (uSwap.z != 0.0 && (dots - (vStand < 0.0 ? -1.0 - vStand : smoothstep(uSwap.x, uSwap.y, vStand))) * uSwap.z < 0.0) discard;
#endif
  }
#endif
  if (uMode == 1) { o = vec4(finish(uColor), texture(uTex, vUv).a * uAlpha); return; }
#ifndef PLAIN
  if (uClip.x > 0.0 && vW.y < uClip.y) discard;
#endif
  if (uMode == 2) { o = vec4(finish(uColor), uAlpha); return; }
#ifndef PLAIN   // (nor this without a day gate near: no discard, no other world)
  if (uMode == 3 && uHole.w != 0.0) {
    float hd = length(vW.xz - uHole.xy);
    if (hd < uHole.z) {
      if (uHole.w < 0.0) discard;
      // The same lens as inside the survive gate, on the membrane itself: the middle is magnified and the effect dies out at the rim.
      float rr2 = hd * hd / (uHole.z * uHole.z);
      float lensK = 1.0 - uHoleLens.z * (1.0 - rr2) * (1.0 - rr2 * 0.35);
      vec3 pc = texture(uPortal, uHoleLens.xy + (gl_FragCoord.xy / uScreen - uHoleLens.xy) * lensK).rgb;
      float deep = 1.0 - hd / uHole.z;                        // 0 at the rim, 1 in the middle: the deeper, the colder
      pc = mix(pc, pc * vec3(0.78, 0.84, 1.12), deep * 0.35);
      float lip = smoothstep(uHole.z - 0.3, uHole.z, hd);     // the lip of the hole is darker, as if it had depth ...
      float glow = smoothstep(uHole.z - 0.6, uHole.z - 0.08, hd) * (1.0 - smoothstep(uHole.z - 0.08, uHole.z, hd));   // ... with a soft glow just inside it
      o = vec4(pc * (1.0 - 0.45 * lip) + vec3(0.42, 0.34, 0.80) * glow * 0.35, 1.0);
      return;
    }
  }
#endif
  if (gMist > 0.004) {
    gBehind = behind(-v);
#ifdef WILD
    gBehind = mix(gBehind, uFog * 0.10 + uWRock[1] * 0.012 + uVein * 0.006, vCaveAir);   // (in a cave the air is dark)
#endif
    // What the air already covers has its colour whatever the light does: none of it is worked out.
    if (uFogOn > 0.5 && gMist > 0.995) { o = vec4(finish(gBehind), uAlpha); return; }
  }
  vec3 n = normalize(vN);
  if (!gl_FrontFacing) n = -n;
  // Specular anti-aliasing like three.js: rougher where the geometric normal changes quickly.
  vec3 dxy = max(abs(dFdx(n)), abs(dFdy(n)));
  float geometryRoughness = max(max(dxy.x, dxy.y), dxy.z);
  vec3 albedo = uColor;
  float rough = uRough;
  // Negative U marks branch vertices in the merged tree-body mesh. Decode the marker while
  // preserving their original bark UVs; this keeps the old branch shading in one draw.
  bool barkSurface = (uMode == 4);
  bool branchSurface = barkSurface && vUv.x < 0.0;
  // Ground and other mapped surfaces use their own full texture UVs.
  // Only tree bodies decode the three species tiles packed into the bark atlas.
  vec2 tuv = vec2(vUv.x * uUvScale.x, (1.0 - vUv.y) * uUvScale.y);   // where the maps are sampled
  vec2 cuv = tuv;                                                     // continuous coordinate (no fract): gradients, tangent frame
  vec2 puv = tuv;
  if (barkSurface) {
    float barkU = branchSurface ? (-vUv.x - 1.0) : vUv.x;
    float barkTile = clamp(floor(barkU * 3.0), 0.0, 2.0);
    float barkLocalU = clamp(barkU * 3.0 - barkTile, 0.0, 1.0);
    // Whole repeats around the stem (oak 2, pine 1, ancient 2; keep in sync with TREE_BARK_REPEAT in Meshes): the bark closes
    // without a seam, at about the same texel density across and along the stem. (1.5 left a seam down the back of every trunk.)
    float barkRep = barkTile < 0.5 ? 2.0 : (barkTile < 1.5 ? 1.0 : 2.0);
    cuv = vec2(barkLocalU * barkRep, tuv.y);
    // The sample stays inside the species' padded tile (no cross-species bleed in the mips).
    tuv.x = (barkTile + mix(0.017, 0.983, fract(cuv.x))) / 3.0;
    puv = vec2((barkTile + 0.017 + 0.966 * cuv.x) / 3.0, tuv.y);
  }
  if (uMaps > 0.5) {
    // fract() jumps at every repeat; with plain texture() the hardware then picks a tiny mip along that line (a thin blurred
    // streak) and the tangent frame flips there. Sample with gradients from the continuous coordinate instead.
    vec2 gx = dFdx(cuv), gy = dFdy(cuv);
    if (barkSurface) { gx.x *= 0.322; gy.x *= 0.322; }   // 0.966 / 3: atlas width covered by one repeat
    float lodK = exp2(uLodBias);
    gx *= lodK; gy *= lodK;
    // The colour maps are SRGB8_ALPHA8 textures: the sampler already returns filtered linear light.
    albedo *= textureGrad(uTex, tuv, gx, gy).rgb;
    rough *= textureGrad(uRoughTex, tuv, gx, gy).g;
    // Ground: the normal map fades out with distance (it is lost in the fog anyway) and is not even sampled once gone.
    // (a trunk's by 26 m: from there on half of what is seen of it is air)
#ifdef FAR
    float nw = 0.0;
#else
    float nw = uMode == 3 ? 1.0 - smoothstep(18.0, 34.0, dist) : uMode == 4 ? 1.0 - smoothstep(14.0, 26.0, dist) : 1.0;
#endif
    if (nw > 0.001) {
      vec3 mn = textureGrad(uNorm, tuv, gx, gy).xyz * 2.0 - 1.0;
      mn.xy *= uNormalScale * nw;
      n = perturb(n, vW, vec2(puv.x, -puv.y), mn);
    }
  }
  vec3 emissive = uEmissive;
  float outA = uAlpha;
#ifdef WILD
  float wildDark = vWild.a, wildA = 1.0, wildSnow = 0.0, wildHot = uHot * vWild.b, wildEmber = 0.0;
  {
    vec3 g = normalize(vN); if (uRockAll > 0.5 && dot(g, v) < 0.0) g = -g;
    float near = 1.0 - smoothstep(20.0, 48.0, dist); float patches = texture(uRockT, vW.xz * 0.013 + 0.37).b;
    float wB = vWild.r, wC = vWild.g; wildA = max(0.0, 1.0 - wB - wC);
    if (uRockAll > 0.5) { wB = 0.0; wC = 0.0; wildA = 0.0; }
    // the borders between the lands are ragged, not a slow cross-fade
    float ragged = (patches - 0.5) * 1.3; wB = clamp(wB + ragged * wB * (1.0 - wB) * 4.0, 0.0, 1.0); wC = clamp(wC - ragged * wC * (1.0 - wC) * 4.0, 0.0, 1.0); float all = wildA + wB + wC;
    if (all > 0.0) { wildA /= all; wB /= all; wC /= all; }
    vec3 a = albedo * wildA, m = n * wildA; float ro = rough * wildA; vec3 sc, sn;
    if (wB > 0.004) { soilOf(uSoilB, uWB, patches, g, near, sc, sn); a += sc * 0.54 * wB; m += sn * wB; ro += 0.88 * wB; }
    if (wC > 0.004) { soilOf(uSoilC, uWC, patches, g, near, sc, sn); a += sc * 0.54 * wC; m += sn * wC; ro += 0.88 * wC; }
    // rock where it is steep (the wood's own hills keep their floor longer), all over in a vault
    float st = (1.0 - g.y) + (patches - 0.5) * 0.05; float r = uRockAll > 0.5 ? 1.0 : smoothstep(0.085 + 0.05 * wildA, 0.19 + 0.08 * wildA, st);
    if (r > 0.003) {
      vec3 w3 = pow(abs(g), vec3(5.0)); w3 /= w3.x + w3.y + w3.z;
      vec3 x = texture(uRockT, vW.zy * 0.105).rgb, y = texture(uRockT, vW.xz * 0.105).rgb, z = texture(uRockT, vW.xy * 0.105).rgb; float l = dot(vec3(x.b, y.b, z.b), w3);
      vec3 t = vec3(0.0, x.g - 0.5, x.r - 0.5) * w3.x + vec3(y.r - 0.5, 0.0, y.g - 0.5) * w3.y + vec3(z.r - 0.5, z.g - 0.5, 0.0) * w3.z;
      float bed = vW.y * 0.42 + (patches - 0.5) * 5.0 + (l - 0.5) * 0.9; float strata = 0.5 + 0.5 * sin(bed) * (0.6 + 0.4 * sin(bed * 2.7 + 1.0));
      vec3 rk = mix(uWRock[1], uWRock[0], clamp(0.12 + 1.0 * l + (patches - 0.5) * 0.5, 0.0, 1.0)) * (0.66 + 0.60 * strata) * 0.62;
      a = mix(a, rk, r); m = mix(m, normalize(g + t * (1.9 * near + 0.5)), r); ro = mix(ro, 0.78, r);
      // in the dark, veins in the rock glow with the crystals' light
      if (wildDark > 0.05) {
        vec2 ve = veins(uRockT, vW, w3, l);
        float where = smoothstep(0.50, 0.68, texture(uRockT, vec2(vW.x - vW.z, vW.y) * 0.0047 + 0.13).b);
        emissive += uVein * (ve.x * 0.16 + ve.y * 0.07) * where * r * smoothstep(0.05, 0.6, wildDark) * (0.8 + 0.2 * sin(uTime * 0.9 + vW.x * 0.11 + vW.z * 0.07));
      }
    }
    n = normalize(m); 
    wildEmber = smoothstep(0.80, 0.99, wildHot + (patches - 0.5) * 0.26 + (texture(uRockT, vW.xz * 0.105).b - 0.5) * 0.18);
    wildSnow = (1.0 - uHot) * vWild.b * (1.0 - wildDark) * smoothstep(0.60, 0.86, n.y); vec3 white = vec3(0.46, 0.52, 0.62); vec2 sx = dFdx(vW.xz), sy = dFdy(vW.xz); if (uSnowK > 0.5 && wildSnow > 0.01) white *= snowAt(vW.xz, sx, sy, wildSnow, near, n);
    a = mix(a, white, wildSnow); ro = mix(ro, 0.7, wildSnow);
    // the water's edge is wet, and what lies in the water darker still
    if (uWater.z > 0.0 && distance(vW.xz, uWater.xy) < uWater.z) { float w = 1.0 - smoothstep(uWater.w + 0.02, uWater.w + 0.45, vW.y + (patches - 0.5) * 0.3); a *= 1.0 - 0.55 * w; ro = mix(ro, 0.32, w * 0.8);
      // the deep: the light goes out of it, the red first, and the water's own colour comes up
      float dp = max(uWater.w - vW.y - 0.55, 0.0); if (dp > 0.0) { a *= exp(-dp * vec3(1.15, 0.50, 0.42)); emissive += (vec3(0.004, 0.055, 0.075) + uSky * vec3(0.01, 0.05, 0.05)) * (0.12 + 0.5 * uHemi) * (1.0 - exp(-dp * 0.8)); } }
    albedo = a; rough = ro;
  }
#endif
  if (uMode == 3) {
#ifdef Q_ENV
    // Puddles: dark, glassy, flat water that mirrors the sky.
    float pn = sin(vW.x * .37 + sin(vW.z * .29) * 2.3) * sin(vW.z * .33 - sin(vW.x * .21) * 1.9) + .5 * sin(vW.x * 1.7 + vW.z * 1.3) * sin(vW.z * 1.9 - vW.x * 1.1);
    pn -= .95 * (1.0 - smoothstep(.0, .30, sin(vW.x * .083 + 1.7 + sin(vW.z * .061) * 1.8) * sin(vW.z * .077 - sin(vW.x * .053) * 1.6)));   // (they lie in some places only, two in five of those there were until 7.9.0; those that are left are as large as they were)
    float pud = smoothstep(.55, .85, pn);
#ifdef WILD
    pud *= wildA * (1.0 - wildDark) * smoothstep(0.93, 0.985, normalize(vN).y);   // (the wood's puddles: none on a slope)
#endif
    albedo *= 1. - pud * .55;
    float wet = pud * .95;
    // Wet ground darkens slightly and tightens the GGX highlight; puddles flatten their normal.
    albedo *= 1.0 - wet * .16;
    rough = mix(rough, max(.055, rough * .30), wet);
    n = normalize(mix(n, vec3(0., 1., 0.), pud * .92));
#endif
  } else if (uMode == 4 && !branchSurface) {
    // Contact darkening and moss at the trunk foot, plus a soft wet-bark rim glint near the runner.
    float foot = 1. - smoothstep(.72, 2.8, vLY);
    float rootCrease = foot * (0.5 + 0.5 * sin(vW.x * 3.7 + vW.z * 2.9));
    if (uReal > 0.5) {
      // Moss: thick on the roots, up one side of the stem (where it stays damp), in the grooves first
      float side = dot(n, vec3(-0.62, 0.10, 0.78)) * 0.5 + 0.5, where = max(1.0 - smoothstep(0.4, 3.4, vLY), smoothstep(0.52, 0.95, side) * (1.0 - smoothstep(4.0, 12.0, vLY)) * 0.80);
      float grain = 0.5 + 0.5 * sin(vW.x * 5.1 + sin(vW.y * 3.7) * 1.4) * sin(vW.z * 4.7 + vW.y * 2.9), fine = dot(albedo, vec3(0.3, 0.6, 0.1)) / 0.11;
      float moss = smoothstep(0.42, 0.72, where * (0.50 + 0.50 * grain) + (1.0 - clamp(fine, 0.0, 2.0)) * 0.22); albedo = mix(albedo, vec3(0.070, 0.105, 0.018) * (0.45 + 0.75 * fine), moss * 0.85); rough = mix(rough, 0.95, moss);
    }
    albedo = mix(albedo, albedo * vec3(.70, 1.08, .68), foot * .48);
    albedo *= 1.0 - rootCrease * .12;
    albedo *= mix(.52, 1., smoothstep(.72, 2.4, vLY)) * mix(1., .72, smoothstep(10., 18., vLY));
    float near = 1. - smoothstep(4., 14., dist);
    float rim = pow(1. - abs(dot(n, v)), 3.);
    vec3 tint = mix(vec3(.18, .55, .35), vec3(.42, .26, .62), smoothstep(-.3, .3, sin(vLY * .35)));
    emissive += mix(tint, uRedRim, uRed) * rim * near * .22 * smoothstep(.6, 2., vLY) * mix(uLights, .8, uRed);
  } else if (uMode == 5) {
    // The leaves (assets/leaves.jpg): which way each is turned, and how deep it lies. In the distance the mips leave nothing of them but a smooth bough.
    vec3 lf; float lit = min(length(vN), 1.0);
    if (uReal > 0.5) {   // the inside of the crown: between the photographed boughs one sees more of the same, deeper in the shade (8.8.0; until then a smooth olive dome)
      vec4 t = innerLeaves(uTex, vUv * uCell.z, uCell.xy, exp2(uLodBias)); albedo *= t.rgb * vec3(0.967, 0.985, 0.971) * (1.14 * lit); lit *= 1.14 * t.a; lf = vec3(0.6, 0.5, 0.45);
    } else {
      lf = texture(uTex, vUv, uLodBias).rgb; n = normalize(n + vec3(lf.r - 0.5, (lf.b - LEAF_MID) * 0.5, lf.g - 0.5) * 2.1);
      lit *= 0.53 + lf.b * (0.61 / LEAF_MID); albedo *= lit * mix(vec3(0.86, 0.94, 1.06), vec3(1.10, 1.04, 0.86), lf.b);   // (those on top are younger and yellower)
    }
    leafLit = lit;
    // Purple-green light catching the undersides, brighter on some leaves than on others.
    float under = 1.0 - smoothstep(-.75, .15, n.y);
    vec3 glowTint = mix(vec3(.16, .5, .3), vec3(.42, .25, .62), smoothstep(0.42, 0.95, lf.r));
    emissive += mix(glowTint, uRedRim, uRed) * under * lf.b * lit * .3 * uLeaf.a * mix(uLights, .8, uRed);
  } else if (uMode == 7) {
    // A standing stone (what stands there instead of a tree in the rocky lands, and the pillars in the caves): the rock's texture, layered, moss at its foot and on its head
    vec3 q = texture(uTex, vec2(vUv.x * 2.0, vW.y * 0.16)).rgb, q2 = texture(uTex, vec2(vUv.x, vW.y * 0.05 + 0.3)).rgb;
    float bed = vW.y * 1.7 + (q2.b - 0.5) * 4.0; float strata = 0.5 + 0.5 * sin(bed) * (0.6 + 0.4 * sin(bed * 2.7 + 1.0));
    albedo = mix(uColor * 0.34, uColor, clamp(0.10 + 1.05 * q.b + (q2.b - 0.5) * 0.5, 0.0, 1.0)) * (0.62 + 0.55 * strata);
    vec3 side = normalize(vec3(n.z, 0.0, -n.x) + vec3(1e-4)); n = normalize(n + side * (q.r - 0.5) * 1.5 + vec3(0.0, (q.g - 0.5) * 1.5, 0.0));
    float moss = max(1.0 - smoothstep(.6, 2.2, vLY), smoothstep(.55, .9, n.y)) * smoothstep(.42, .66, q2.b) * (1.0 - uDim) * (1.0 - uBare);
    albedo = mix(albedo, vec3(.055, .085, .030), moss * .75);
#ifndef WILD
    // Signs cut deep into it (8.0.0): dark grooves; who comes near wakes them, from the foot up: a cold fire in the cut, and its glow on the rock beside it
    float around = 6.6 * vStone.z, tile = around / max(1.0, floor(around / 4.6 + 0.5)), high = vLY * vStone.w, hs = fract(vSign.x), h2 = fract(hs * 91.7);
    vec2 sq = vec2(vUv.x * around / tile + hs, high / tile + h2), g1 = dFdx(sq), g2 = dFdy(sq); if (abs(g1.x) > 0.4) g1.x = 0.0; if (abs(g2.x) > 0.4) g2.x = 0.0;   // (the seam at its back)
    float px = max(length(g1), length(g2));
    // (none at the very foot, where it goes into the ground, nor on its head; the weather has taken some of it, and far off it is finer than the picture)
    float there = smoothstep(0.55, 1.1, high) * (1.0 - smoothstep(0.80, 0.95, vLY)) * smoothstep(0.24, 0.40, q.b + (q2.b - 0.5) * 0.4 + 0.10) * (1.0 - smoothstep(0.012, 0.05, px));
    if (there > 0.004) {
      vec4 sign = uSigns[int(clamp(vSign.x - 1.0, 0.0, 7.0))]; float mark = mod(sign.w + (h2 < 0.70 ? 0.0 : hs < 0.5 ? 1.0 : 2.0), 3.0); vec3 pick = mark < 0.5 ? vec3(1.0, 0.0, 0.0) : mark < 1.5 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
      float lod = log2(max(px * 512.0, 1.0)), at = dot(textureLod(uNorm, sq, lod).rgb, pick), sd = (at - 0.5) * 0.10, low = sd;
      float cut = smoothstep(-0.010 - px * 0.5, 0.004 + px * 0.5, sd) * there; albedo *= 1.0 - 0.80 * cut;
      float come = 1.0 - smoothstep(3.0, 15.0, distance(uLampPos.xz, vStone.xy)), wake = smoothstep(0.0, 0.30, come * 1.45 - vLY * 0.95 - (q2.b - 0.5) * 0.30) * (0.35 + 0.65 * come * come);
#ifdef Q_ENV
      // near by the edge is rounded, and the floor lies deeper than it: seen from the side it moves under the edge
      float close = 1.0 - smoothstep(10.0, 26.0, dist);
      if (close > 0.0) {
        vec2 sl = vec2(dot(textureLod(uNorm, sq + vec2(0.006, 0.0), lod).rgb, pick), dot(textureLod(uNorm, sq + vec2(0.0, 0.006), lod).rgb, pick)) - at;
        if (wake > 0.0) low = min((dot(textureLod(uNorm, sq + vec2(dot(v, side), -v.y) / tile * 0.055 / max(dot(n, v), 0.35) * close, lod).rgb, pick) - 0.5) * 0.10, sd + 0.004);
        n = normalize(n + (side * sl.x + vec3(0.0, sl.y, 0.0)) * 4.2 * there * close * smoothstep(0.014, 0.0, abs(sd)));
      }
#endif
      if (wake > 0.0) {
        float bed = smoothstep(-0.001 - px * 0.5, 0.006 + px * 0.5, low) * there, heart = smoothstep(0.001, 0.011, low), flow = 0.78 + 0.22 * sin(uTime * 2.1 - high * 2.4 + hs * 40.0) + 0.10 * sin(uTime * 5.3 + sq.x * 25.0);
        emissive += (sign.rgb * (bed * mix(0.85, 2.2, heart) + cut * 0.22 + 0.34 * exp(min(sd, 0.0) * 52.0) * (1.0 - cut) * there) + dot(sign.rgb, vec3(0.30, 0.45, 0.25)) * bed * heart * heart * 1.35) * wake * flow;
      }
    }
#endif
  } else if (uMode == 6) {
    // Bushes: a soft silhouette rim so undergrowth reads against the dark floor.
    float prim = pow(1. - abs(dot(n, v)), 2.4);
    float pfar = smoothstep(3., 9., dist) * (1. - smoothstep(26., 40., dist));
    vec3 pTint = mix(vec3(.2, .55, .34), vec3(.5, .32, .7), .5 + .5 * sin(vW.x * .27 + vW.z * .19));
    emissive += mix(pTint, uRedRim, uRed) * prim * (.18 + .3 * pfar) * mix(uLights, .8, uRed);
  }
  // Christmas: snow on everything that faces up (the whole ground, the tops of the crowns, bushes and branches).
  float white = 0.0;
  if (SNOWY > 0.001 && uMode >= 3) {
    float up = uMode == 3 ? .86 : smoothstep(.12, .55, n.y) * (uMode == 4 ? .7 : .92);
    up *= SNOWY * (1.0 - 0.72 * uBare);   // (on the volcano most of it is ash)
#ifdef WILD
    up *= (1.0 - wildDark) * (1.0 - wildSnow) * (1.0 - smoothstep(0.10, 0.45, wildHot));   // (it melts by the lava)
#endif
    albedo = mix(albedo, vec3(.88, .93, 1.), up);
    rough = mix(rough, .7, up);
    emissive *= 1. - up * .7; white = up;
  }
  float alpha = pow(min(max(rough, 0.0525) + geometryRoughness, 1.0), 2.0);
#ifdef WILD
  vec3 over = mix(uSky, vec3(dot(uSky, vec3(0.2126, 0.7152, 0.0722))) * vec3(1.10, 1.18, 1.34), 0.62 * uFill.w * max(wildSnow, uSnow));   // (snow in the shade of a day is a pale blue, not the evening's)
#else
#define over uSky
#endif
  vec3 col = albedo / PI * (mix(uGroundC, over, uMode == 5 ? n.y * 0.40 + 0.60 : n.y * 0.5 + 0.5) * uHemi);   // (some of the sky comes through the leaves)
#ifdef WILD
  if (uBulbs > 0.0) col += albedo * bulbsAt(vW) * (n.y * n.y);   // (from right above)
  col = col * (1.0 - 0.80 * wildDark) + albedo * (uVein * 0.10 + uSky * 0.05 + 0.030) * wildDark;   // a cave has little light of the sky, and some of its own
  if (wildHot > 0.01) {   // the light of the lava on the rock, breathing; and at its very edge the rock itself is red-hot (as in CourseShaders)
    float breath = 0.84 + 0.16 * sin(uTime * 1.7 + vW.x * 0.09 + vW.z * 0.07);
    col += albedo * vec3(3.4, 0.86, 0.16) * (wildHot * wildHot * breath) * (0.90 + 0.40 * max(0.35 - n.y * 0.35 + abs(n.x + n.z) * 0.4, 0.0));
    emissive += vec3(1.5, 0.26, 0.03) * wildEmber * breath * 0.8;
  }
#endif
  float sh = 1.0;
  vec3 keyL = uMoonDir;
  float poolCore = 0.0, poolHalo = 0.0, shSolid = 1.0;
#ifdef Q_SHADOW
  // Canopy blobs overlap by design, so they sample the shadow map from a point well above their own surface (outside
  // their own blob): they then only see shadows cast by other crowns and trunks, never self-shadow acne.
  // Foliage takes no map shadow: the crowns are the canopy top and stay in the light (saves the shadow lookups on the most overdrawn surface).
#ifdef HILL
  float hill = inHill(vHill) * step(uDim, 0.001);   // (a pillar stands in a cave: the rock's own shadow says it there)
#ifdef WILD
  hill *= 1.0 - smoothstep(0.01, 0.10, wildDark);
#endif
#else
  const float hill = 0.0, HILL_LEAF = 1.0, HILL_LEFT = 1.0;
#endif
  float crown = 1.0;   // (1: no crown between here and the sun)
  if (uMode == 5) sh = 1.0 - (1.0 - HILL_LEAF) * hill;
  else { float left = uMode == 3 ? 2.0 * HILL_LEFT : HILL_LEAF;   // (twice what the Racer leaves: here one is on foot, between trunks)
    if (hill < 0.99) { vec2 q = mix(shadeAt(vW, n), vec2(left, 1.0), hill); sh = q.x; crown = q.y; } else sh = left; }
  shSolid = sh;
#endif
#ifdef WILD
  { float o = 1.0 - smoothstep(0.02, 0.50, wildDark); sh *= o; shSolid *= o; }
#endif
  // The foliage as a filter (see SUN_GAP_FN): world-fixed openings let the sun reach ground, trunks, bushes and the runner.
  // The crowns themselves are the canopy top and stay in the sun.
  // Trunks, bushes and rocks only dim a little under the foliage, so what you run past stays lit.
  // Ground: every beam ends in a light pool with a strong core that fades outwards; between the pools the floor is clearly dimmer.
  if (uMode == 3) {
    vec2 pl = sunPool(sunField(vW, keyL));
    float on = uShadowK * step(0.5, uShadowOn);
    poolCore = pl.x * on; poolHalo = pl.y * on;
#ifdef Q_SHADOW
    // (7.5.0) under a crown the floor lies in its shade, and what falls through its openings is the pools; where no crown stands between, the sun is there whole
    poolCore *= mix(1.0, POOL_OPEN, crown); poolHalo *= mix(1.0, POOL_OPEN, crown);
    sh *= mix(1.0, mix(mix(CROWN_LEFT, 1.0, pl.y) * (1.0 + 1.1 * pl.x), OPEN_SUN, crown), on);
#else
    sh *= mix(1.0, mix(0.20, 1.0, pl.y) * (1.0 + 1.1 * pl.x), on);
#endif
  }
  else if (uMode != 5) { sh *= mix(1.0, sunGap(vW, keyL, 0.30), 0.35 * uShadowK * step(0.5, uShadowOn));
#ifdef Q_SHADOW
    sh *= mix(0.55, 1.0, crown);   // (a trunk keeps more of the light than the ground: what one runs past stays lit)
#endif
  }
  sh *= 1.0 - uDim; col *= 1.0 - 0.75 * uDim;
  // The daylight that gets into a shade (Air.fill): behind a cliff, under the trees, on the far side of a stem it is day too.
  if (uFill.w > 0.0 && (uMode == 3 || uMode == 4 || uMode == 5 || uMode == 7)) {
#ifdef WILD
    float deep = mix(2.2, 0.35, max(wildSnow, uSnow)) * (1.0 - wildDark);   // (the wilds' soils are dark ones, snow is light enough)
#else
    float deep = uMode == 5 ? mix($LEAF_DAY, 0.35, white) : 0.8;
#endif
    col += albedo * uFill.rgb * (deep * (1.0 - clamp(dot(n, keyL) * sh * 1.7, 0.0, 1.0)));
  }
  // Dappled, drifting light: patches of sun / moonlight wander over trunks, ground, bushes and leaves.
  if (uMode == 5) sh *= 0.96; else {
  float dapA = sin(vW.x * 0.9 + sin(vW.z * 0.7) * 1.6);   // static dapple: the light pools stay fixed in the world
  float dapB = sin(vW.z * 0.8 + sin(vW.x * 0.6) * 1.4);
  float dap = smoothstep(-0.55, 0.65, dapA * dapB);
  // Ground receives a stronger, broader dapple so the incoming key light reads as soft pools
  // between the trees. Keep foliage contrast unchanged to avoid washing out the canopy.
  if (uMode == 3) sh *= mix(0.90, 1.10, dap);
  else sh *= mix(0.6, 1.3, dap);
  }
  if (uMode == 5) {
    // Foliage is translucent: wrapped diffuse on the lit side, and the light shining through leaves seen against it.
    vec3 leaf = albedo + uLeaf.rgb * (leafLit * (1.0 - white));
    float knl = dot(n, keyL);
    float wrapD = clamp((knl + 0.45) / 1.45, 0.0, 1.0);
    float back = pow(clamp(dot(-v, keyL), 0.0, 1.0), 1.6) * clamp(0.65 - knl * 0.5, 0.0, 1.0);
    col += leaf / PI * uMoon * sh * (vec3(wrapD * 0.9) + back * mix(mix(vec3(1.6), vec3(2.3, 2.7, 1.1), uRich), vec3($SNOW_THROUGH), white));
  } else {
    // A modest ground-only irradiance lift makes sun/moon pools visible on the forest floor
    // without raising exposure or bleaching trunks and leaves.
    float keyBoost = (uMode == 3) ? 1.12 : 1.0;
    // (its highlight only where the surface is smooth enough to have one: puddles, wet edges)
#ifdef ONLY
    if (uMode != 3 || rough > 0.55) col += near_(n, v, keyL, uMoon * sh * keyBoost, albedo, alpha); else
#endif
    col += light(n, v, keyL, uMoon * sh * keyBoost, albedo, alpha);
    if (uMode == 3) {
      // Pool glow: strongest in the middle, fading to nothing at the rim; trunk / bush shadows (shSolid) still cut into it.
      float up = clamp(dot(n, keyL) * 0.5 + 0.5, 0.0, 1.0);
      col += albedo * uMoon * shSolid * (0.55 * poolHalo + 1.35 * poolCore) * (0.6 + 0.4 * up);
    }
  }
  vec3 tl = uLampPos - vW; float d = length(tl);
  // Medium and High soften the very near field, so a trunk next to the lamp no longer burns out to white.
  // (falloff() is exactly 0 beyond its cutoff, and the lamp is dark away from the start: the whole lighting model is skipped then, same picture)
  if (uLampI > 0.0 && d < 27.0) {
    float dull = uMode == 7 ? 2.4 : 1.0;   // (dark rock takes more of it, or it stays black beside the lit bark, 6.0.3)
#ifdef WILD
    dull = mix(dull, 2.6, uRockAll);
#endif
    vec3 lampIrr = uLampCol * (uLampI / max(pow(d, 1.6) + uLampSoft, 0.01)) * falloff(d, 27.0) * trunkShadow(4, uLampPos, vW) * dull;
#ifdef WILD
    lampIrr = onSnow(lampIrr, max(white, wildSnow));
#else
    lampIrr = onSnow(lampIrr, white);
#endif
    col += near_(n, v, tl / max(d, 1e-3), lampIrr, albedo, alpha);
  }
  // A small, quality-tiered set of nearby pickups contributes coloured local illumination.
  // The fixed compile-time loop keeps GLES 3.0 work predictable; inactive slots have zero intensity.
  for (int i = 0; i < LOCAL_LIGHT_COUNT; ++i) {
    tl = uLocalPos[i].xyz - vW;
    d = length(tl);
    if (uLocalPos[i].w > 0.001 && d < uLocalColor[i].w) {   // (beyond its radius the light and its pool are exactly 0)
      float localAtten = (uLocalPos[i].w / max(d * d * 0.22 + 0.8, 0.01)) * falloff(d, uLocalColor[i].w);
      // Light stays low and is blocked by trunks: it no longer glows through a tree or lights the crowns far above.
      float gate = trunkShadow(i, uLocalPos[i].xyz, vW) * (1.0 - smoothstep(3.5, 8.5, vW.y - uLocalPos[i].y));
      localAtten *= gate;
      col += near_(n, v, tl / max(d, 1e-3), uLocalColor[i].rgb * localAtten, albedo, alpha);
      if (uMode == 3) {
        // Ground pool under the light, like the beams of the sun: a bright core right below it that fades smoothly outwards.
        float hr = length(tl.xz) / max(uLocalColor[i].w * 0.62, 0.1);
        float halo = 1.0 - smoothstep(0.0, 1.0, hr); halo *= halo;
        float core = 1.0 - smoothstep(0.0, 0.42, hr); core *= core;
        col += albedo * uLocalColor[i].rgb * uLocalPos[i].w * gate * (0.30 * halo + 0.95 * core) * 0.45;
      }
    }
  }
#if defined(Q_ENV) && !defined(FAR)
  {
    // Cheap image-based specular: the sky/ground gradient mirrored by the surface (wet bark, puddles, leaves).
    vec3 rv = reflect(-v, n);
    vec3 env = mix(uGroundC, uSky, clamp(rv.y * 0.5 + 0.5, 0.0, 1.0)) * uHemi;
    float fr = pow(1.0 - clamp(dot(n, v), 0.0, 1.0), 5.0);
    float sm = 1.0 - min(rough + geometryRoughness * .65, 1.0);
    // Fresnel-weighted, roughness-filtered environment reflection. The sky/ground gradient
    // gives puddles a broad reflection while bark keeps a narrow, restrained wet glint.
    float envF = mix(.035, .72, fr);
    float envGain = sm * sm * (0.18 + 1.05 * fr);
    col += env * envF * envGain * 1.35;
  }
#endif
  // The pursuer light and the flood light are off almost all the time: skip their whole lighting model then.
  if (uRedI > 0.001) {
    tl = uRedPos - vW; d = length(tl);
    col += near_(n, v, tl / max(d, 1e-3), uRedCol * (uRedI / max(pow(d, 1.1), 0.01)) * falloff(d, 70.0), albedo, alpha);
  }
  if (dot(uFloodCol, vec3(1.0)) > 0.001) col += near_(n, v, normalize(uFloodDir), uFloodCol, albedo, alpha);
  o = vec4(finish(col + emissive), outA);
}
"""

    /**
     * What is a picture with holes in it (8.6.0, the life-like look): the photographed boughs round the crowns, the ferns and the grass. Many layers of it lie one over the other, so a point of it must cost
     * next to nothing: what light gets there is worked out at the corners of the cards, with the very functions of [LIT_FS] (the shadow map, the pools under the openings, the lamp behind the trunks, the
     * air), and between them it is only blended. Over a card the light changes slowly; what changes quickly on it is the photograph. HERB: what grows on the floor; without it: boughs.
     */
    fun cutVs(defines: String) = CUT_VS.replace("//DEFINES", defines); fun cutFs(defines: String) = CUT_FS.replace("//DEFINES", defines)

    private val CUT_VS = """#version 300 es
precision highp float; precision highp sampler2DShadow;
//DEFINES
layout(location=0) in vec3 aPos; layout(location=1) in vec3 aNor; layout(location=2) in vec2 aUv;
layout(location=3) in vec4 iA; layout(location=4) in vec4 iB; layout(location=5) in vec4 iC; layout(location=6) in vec4 iD;
uniform mat4 uVP; uniform vec3 uColor, uFog, uCam, uSky, uGroundC, uMoonDir, uMoon, uLampPos, uLampCol, uRedPos, uRedCol, uFloodDir, uFloodCol, uRedRim;
uniform vec4 uFill, uLeaf, uOcc[30], uLocalPos[4], uLocalColor[4]; uniform float uRich, uHemi, uLampI, uLampSoft, uRedI, uLights, uRed, uFogOn, uSnow, uBare; uniform vec2 uSnowUp;   // (CARD: a fern far off, one picture that faces the eye: gl/Undergrowth.kt)
out vec2 vUv; out vec3 vOnce, vTwice, vPlain; out vec4 vAir; out vec2 vFar; flat out float vStand; out float vPull;   // (the light that goes with the photograph's tone, with its square, and with neither; the air before it: its colour, how much)
$WIND_FN${Light.HILL_VS}${Light.HILL_FS.replace("uniform highp vec2 uHillK;\n", "")}$SUN_GAP_FN${Light.AIR}${Light.SHADOW}${Light.POINT}${BulbLight.GLSL}const float CROWN_LEFT = 0.16, PI = 3.14159265;
$TRUNK_SHADOW_FN
void main() {
  mat4 m = mat4(iA, iB, iC, iD); vUv = aUv; float stand = distance(m[3].xz, uCam.xz); vStand = iB.w > 0.5 ? -iB.w : stand;   // (as in LIT_VS)
#ifdef CARD
  vec2 f = (uCam.xz - m[3].xz) / max(stand, 1e-3); vec3 w = m[3].xyz + iB.xyz * aPos.y, e; w.xz += vec2(f.y, -f.x) * (aPos.x * iB.y); vUv.x = (iA.w + aUv.x) / ${TreeCards.SIDES}.0;
  e = normalize(uCam - w) * iB.y; gl_Position = uVP * vec4(w, 1.0); vec4 q = uVP * vec4(w + e, 1.0); gl_Position.z = q.z / q.w * gl_Position.w; m = mat4(1.0); vPull = 1.0 - q.w / gl_Position.w;   // (as near as its front fronds are; vPull: by so much of its way to the eye, which the weaving must know: gl/Weaver.kt)
#else
  vec3 w = placeVertex(m, aPos).xyz; gl_Position = uVP * vec4(w, 1.0); vPull = 0.0;
#endif
  vec3 s2 = vec3(dot(m[0].xyz, m[0].xyz), dot(m[1].xyz, m[1].xyz), dot(m[2].xyz, m[2].xyz)), n = normalize(mat3(m) * (aNor / max(s2, vec3(1e-6)))), v = uCam - w, l;
  float open = min(length(aNor), 1.0), d = length(v); v /= max(d, 1e-4); vFar = vec2(iC.w > 0.5 ? -iC.w : d, w.y);   // (the length of the normal: how much light gets there, gl/Foliage.kt. vFar.x: how far off; or, below 0, how much of what grows there is out yet: gl/Undergrowth.kt)
  vAir = vec4(uFog, mist(d) * uFogOn); if (vAir.w > 0.004) vAir.rgb = behind(-v);
  float hill = inHill(hillAt(w)), own; vec3 sheen = vec3(0.0), light, moon = uMoon / PI, all;   // (light: what a white thing would send back here)
#ifdef HERB
  own = fract(sin(dot(floor(iD.xz * 16.0), vec2(12.9898, 78.233))) * 43758.547); all = uColor * open * (0.78 + 0.44 * own);
  vec3 over = mix(uSky, vec3(dot(uSky, vec3(0.2126, 0.7152, 0.0722))) * vec3(1.10, 1.18, 1.34), 0.62 * uFill.w * uSnow);   // (as the ground it stands on: LIT_FS)
  light = mix(uGroundC, over, n.y * 0.5 + 0.5) * uHemi / PI; float sh = 1.0, crown = 1.0, knl = max(dot(n, uMoonDir), 0.0);
#ifdef Q_SHADOW
  { vec2 q = mix(shadeAt(w, n), vec2(2.0 * HILL_LEFT, 1.0), hill); sh = q.x; crown = q.y; }
#endif
  float solid = sh, on = uShadowK * step(0.5, uShadowOn); vec2 pool = sunPool(sunField(w, uMoonDir));
#ifdef Q_SHADOW
  sh *= mix(1.0, mix(mix(CROWN_LEFT, 1.0, pool.y) * (1.0 + 1.1 * pool.x), 1.0, crown), on); pool *= on * mix(1.0, 0.35, crown);
#else
  sh *= mix(1.0, mix(0.20, 1.0, pool.y) * (1.0 + 1.1 * pool.x), on); pool *= on;
#endif
  sh *= mix(0.6, 1.3, smoothstep(-0.55, 0.65, sin(w.x * 0.9 + sin(w.z * 0.7) * 1.6) * sin(w.z * 0.8 + sin(w.x * 0.6) * 1.4)));
  vec3 past = moon * sh * (0.30 + 1.5 * pow(clamp(dot(-v, uMoonDir), 0.0, 1.0), 1.6)); light += moon * sh * knl + past;   // (and it comes through the leaves)
  light += uFill.rgb * (mix(1.5, 0.35, uSnow) * (1.0 - clamp(knl * sh * 1.7, 0.0, 1.0)));
  if (uBulbs > 0.0) light += bulbsAt(w) * (0.45 + 0.55 * n.y);
  light += uMoon * solid * (0.55 * pool.y + 1.35 * pool.x) * (0.6 + 0.4 * clamp(dot(n, uMoonDir) * 0.5 + 0.5, 0.0, 1.0)); sheen += uMoon * sh * 0.0040 * min(knl * 4.0, 1.0);
  for (int i = 0; i < LOCAL_LIGHT_COUNT; ++i) {
    l = uLocalPos[i].xyz - w; d = length(l); if (uLocalPos[i].w <= 0.001 || d >= uLocalColor[i].w) continue;
    light += uLocalColor[i].rgb / PI * max(dot(n, l / max(d, 1e-3)), 0.0) * (uLocalPos[i].w / max(d * d * 0.22 + 0.8, 0.01)) * falloff(d, uLocalColor[i].w) * trunkShadow(i, uLocalPos[i].xyz, w) * (1.0 - smoothstep(3.5, 8.5, w.y - uLocalPos[i].y));
  }
  vTwice = vec3(0.0); vPlain = vec3(0.0); vec3 leaf = vec3(0.0), through = leaf, clear = -0.9 * past;   // (clear: what comes through the snow on them)
#else
  own = fract(sin(dot(floor(m[3].xz * 4.0), vec2(12.9898, 78.233))) * 43758.547); vec3 tree = mix(vec3(1.10, 0.97, 0.80), vec3(0.88, 1.00, 1.10), own) * (0.90 + 0.18 * fract(own * 7.3));   // (no two trees are quite of one green)
  float lit = open * 1.14, knl = dot(n, uMoonDir), sh = 0.96 * (1.0 - (1.0 - HILL_LEAF) * hill);
  all = uColor * tree * lit * vec3(0.967, 0.985, 0.971); vec3 leaf = all + uLeaf.rgb * lit * tree;
  vec3 day = uFill.rgb * (1.0 - clamp(knl * sh * 1.7, 0.0, 1.0)); light = mix(uGroundC, uSky, n.y * 0.40 + 0.60) * uHemi / PI + day * $LEAF_DAY;   // (day: LIT_FS, what gets into a shade)
  // Leaves are translucent: wrapped light on the lit side, what shines through them seen against it, and the sky through them from everywhere: no bough is black.
  float back = pow(clamp(dot(-v, uMoonDir), 0.0, 1.0), 1.6) * clamp(0.65 - knl * 0.5, 0.0, 1.0); vec3 clear = moon * sh * (clamp((knl + 0.45) / 1.45, 0.0, 1.0) * 0.9 + back * $SNOW_THROUGH), through = clear + moon * sh * back * (mix(vec3(1.6), vec3(2.3, 2.7, 1.1), uRich) - $SNOW_THROUGH); clear -= day * ($LEAF_DAY - 0.35);
  vTwice = leaf * tree / PI * uSky * uHemi * (0.22 + 0.30 * max(-n.y, 0.0));
  vPlain = mix(vec3(0.283, 0.391, 0.451), uRedRim, uRed) * (1.0 - smoothstep(-0.75, 0.15, n.y)) * lit * 0.134 * uLeaf.a * mix(uLights, 0.8, uRed);   // the wood's purple-green on the undersides
#endif
  l = uLampPos - w; d = length(l);
  if (uLampI > 0.0 && d < 27.0) { vec3 e = uLampCol * (uLampI / max(pow(d, 1.6) + uLampSoft, 0.01)) * falloff(d, 27.0); float nl = max(dot(n, l / max(d, 1e-3)), 0.0);
#ifdef HERB
    e *= trunkShadow(4, uLampPos, w);
#endif
    e = onSnow(e, uSnow); light += e / PI * nl; sheen += e * 0.0040 * min(nl * 4.0, 1.0); }
  if (uRedI > 0.001) { l = uRedPos - w; d = length(l); light += uRedCol / PI * (uRedI / max(pow(d, 1.1), 0.01)) * falloff(d, 70.0) * max(dot(n, l / max(d, 1e-3)), 0.0); }
  if (dot(uFloodCol, vec3(1.0)) > 0.001) light += uFloodCol / PI * max(dot(n, normalize(uFloodDir)), 0.0);
  float snow = smoothstep(0.12, 0.55, n.y) * 0.92 * max(uSnow, 0.75 * clamp((m[3].y - uSnowUp.x) * uSnowUp.y, 0.0, 1.0)) * (1.0 - 0.72 * uBare); vPlain = vPlain * (1.0 - snow * 0.7) + sheen + vec3(0.88, 0.93, 1.0) * snow * (light + clear);
  vOnce = (all * light + leaf * through) * (1.0 - snow); vTwice *= 1.0 - snow;
}
"""

    private const val CUT_FS = """#version 300 es
precision highp float;
//DEFINES
in vec2 vUv; in vec3 vOnce, vTwice, vPlain; in vec4 vAir; in vec2 vFar; flat in float vStand; in float vPull;
uniform sampler2D uTex; uniform vec3 uSwap; uniform vec2 uTreeFade, uCutTone, uClip; uniform float uLodBias, uEncode, uStir, uFine;   // (uFine: how many points this frame has to one of the screen, below 1 where the pictures are woven (gl/Weaver.kt): then the holes and edges are cut as the woven picture shows them. uCutTone: how much of its own colour the photograph keeps, and its mean brightness)
out vec4 o;
void main() {
  // Is this point of it there? In the smaller sizes of the picture the holes would win, so what is there is made a little more; the edge is as wide as a pixel, and the smoothed edges take it.
#ifdef CARD
  vec4 t = texture(uTex, vUv, uLodBias); float a = t.a, edge = clamp((a - 0.45) / max(fwidth(a) * uFine, 0.02) + 0.5, 0.0, 1.0); if (edge < (uFine < 1.0 ? 0.5 : 0.30)) discard; t.rgb /= a; t.rgb *= t.rgb;   // (painted: its root, times how much of it is there)
#else
  vec4 t = texture(uTex, vUv, uLodBias); vec2 size = vec2(textureSize(uTex, 0)) * uFine, g1 = dFdx(vUv) * size, g2 = dFdy(vUv) * size;
  float a = t.a * (1.0 + 0.14 * max(0.0, log2(max(dot(g1, g1), dot(g2, g2))))), edge = clamp((a - 0.5) / max(fwidth(a) * uFine, 0.02) + 0.5, 0.0, 1.0); if (edge < (uFine < 1.0 ? 0.5 : 0.30)) discard;
#endif
  float dots = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))) + uStir);   // (as the trunks and the crowns do it: LIT_FS)
  if ((vFar.x < 0.0 ? -1.0 - vFar.x : 1.0 - smoothstep(uTreeFade.x, uTreeFade.y, vFar.x)) <= dots || uClip.x > 0.0 && vFar.y < uClip.y) discard;
  if (uSwap.z != 0.0 && (dots - (vStand < 0.0 ? -1.0 - vStand : smoothstep(uSwap.x, uSwap.y, vStand))) * uSwap.z < 0.0) discard;
#ifdef CARD
  vec3 tone = t.rgb;
#else
  vec3 tone = mix(vec3(dot(t.rgb, vec3(0.2126, 0.7152, 0.0722))), t.rgb, uCutTone.x) / uCutTone.y;
#endif
  vec3 c = clamp(mix(tone * (vOnce + tone * vTwice) + vPlain, vAir.rgb, vAir.w), 0.0, 60000.0);
  if (uEncode > 0.5) { c = min(c, 1.0); c = mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c)); }
#ifdef HERB
  o = vec4(c, uFine < 1.0 ? -vPull : edge);
#else
  o = vec4(c, uFine < 1.0 ? ${Stray.TREE} : edge);
#endif
}
"""

    // ---- the far trees as pictures (8.8.0, gl/TreeCards.kt) ----
    /** A tree as it is painted onto its card: seen from uFrom (the way to the eye, its height, the girth of what is drawn), from uPlace.w metres off, onto the upright plane through its middle. */
    val PAINT_VS = """#version 300 es
layout(location=0) in vec3 aPos; layout(location=1) in vec3 aNor; layout(location=2) in vec2 aUv;
uniform vec4 uFrom, uPlace;
out vec3 vN, vP; out vec2 vUv;
void main() {
  vec3 p = aPos * vec3(uFrom.w, 1.0, uFrom.w); vec2 f = uFrom.xy, r = vec2(f.y, -f.x); float z = dot(p.xz, f), w = 1.0 - z / uPlace.w;
  gl_Position = vec4(dot(p.xz, r) * uPlace.x, (uFrom.z * w + p.y - uFrom.z) * uPlace.y + uPlace.z * w, -z / 24.0 * w, w);
  vN = aNor; vP = aPos; vUv = aUv;
}
"""
    /** What is painted: how bright and of what hue it is (its root: the dark ones keep their steps), which way it faces, how much light gets there, whether it is a leaf. The very same as [LIT_FS] and [CUT_FS] make of their pictures. */
    val PAINT_FS = """#version 300 es
precision highp float;
in vec3 vN, vP; in vec2 vUv;
uniform sampler2D uTex; uniform int uPart; uniform float uReal; uniform vec2 uCutTone; uniform vec3 uColor, uCell; uniform vec4 uFrom;
layout(location=0) out vec4 oPic; layout(location=1) out vec4 oForm;
${INNER_FN}void main() {
  vec3 n = normalize(vN), tone; float open = min(length(vN), 1.0), leaf = 1.0;
  if (uPart == 0) {   // the bark, with what lies at its foot (LIT_FS, mode 4)
    float u = vUv.x < 0.0 ? -vUv.x - 1.0 : vUv.x, tile = clamp(floor(u * 3.0), 0.0, 2.0), y = vP.y; vec2 c = vec2(clamp(u * 3.0 - tile, 0.0, 1.0) * (tile == 1.0 ? 1.0 : 2.0), (1.0 - vUv.y) * 7.0), gx = dFdx(c) * vec2(0.322, 1.0), gy = dFdy(c) * vec2(0.322, 1.0);
    vec3 a = uColor * textureGrad(uTex, vec2((tile + mix(0.017, 0.983, fract(c.x))) / 3.0, c.y), gx, gy).rgb; leaf = 0.0; open = 0.4;
    if (vUv.x >= 0.0) {
      float foot = 1.0 - smoothstep(0.72, 2.8, y);
      if (uReal > 0.5) { float grain = 0.5 + 0.5 * sin(vP.x * 5.1 + sin(y * 3.7) * 1.4) * sin(vP.z * 4.7 + y * 2.9), fine = dot(a, vec3(0.3, 0.6, 0.1)) / 0.11;
        a = mix(a, vec3(0.070, 0.105, 0.018) * (0.45 + 0.75 * fine), 0.85 * smoothstep(0.42, 0.72, (1.0 - smoothstep(0.4, 3.4, y)) * (0.50 + 0.50 * grain) + (1.0 - clamp(fine, 0.0, 2.0)) * 0.22)); }
      a = mix(a, a * vec3(0.70, 1.08, 0.68), foot * 0.48) * (1.0 - foot * 0.06) * mix(0.52, 1.0, smoothstep(0.72, 2.4, y)) * mix(1.0, 0.72, smoothstep(10.0, 18.0, y));
    }
    tone = a;
  } else if (uPart == 1 && uReal > 0.5) { tone = innerLeaves(uTex, vUv * uCell.z, uCell.xy, 1.0).rgb * (${TreeCards.LEAF} * open);
  } else if (uPart == 1) {   // a clump of leaves (LIT_FS, mode 5)
    vec3 l = texture(uTex, vUv).rgb; n = normalize(n + vec3(l.r - 0.5, (l.b - 0.446) * 0.5, l.g - 0.5) * 2.1);
    tone = (0.53 + l.b * (0.61 / 0.446)) * mix(vec3(0.86, 0.94, 1.06), vec3(1.10, 1.04, 0.86), l.b) / (1.14 * vec3(0.967, 0.985, 0.971)) * (${TreeCards.LEAF} * open);
  } else {   // a photographed bough (CUT_FS)
    vec4 t = texture(uTex, vUv); vec2 size = vec2(textureSize(uTex, 0)), g1 = dFdx(vUv) * size, g2 = dFdy(vUv) * size; if (t.a * (1.0 + 0.14 * max(0.0, log2(max(dot(g1, g1), dot(g2, g2))))) < 0.5) discard;
    tone = mix(vec3(dot(t.rgb, vec3(0.2126, 0.7152, 0.0722))), t.rgb, uCutTone.x) / uCutTone.y * (uPart == 3 ? open : ${TreeCards.LEAF} * open);   // (3: a fern, gl/Undergrowth.kt)
  }
  vec3 k = vec3(n.x * uFrom.y - n.z * uFrom.x, n.y, dot(n.xz, uFrom.xy)); if (k.z < 0.0) k = normalize(vec3(k.xy, 1e-3));   // (as the card has it: to the right, up, towards the eye)
  oPic = vec4(sqrt(clamp(tone, 0.0, 1.0)), 1.0); oForm = vec4(k.xy * 0.5 + 0.5, open, leaf);
}
"""
    /** Nine points of it into one. What is not there does not count; what is there is held times how much of it is there, so that no edge takes on the colour of the air beside it. */
    val SHRINK_FS = """#version 300 es
precision highp float;
uniform sampler2D uPic, uForm; uniform vec2 uAt;
layout(location=0) out vec4 oPic; layout(location=1) out vec4 oForm;
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy - uAt) * 3; vec4 a = vec4(0.0), b = vec4(0.0);
  for (int j = 0; j < 3; j++) for (int i = 0; i < 3; i++) { vec4 t = texelFetch(uPic, p + ivec2(i, j), 0); a += vec4(t.rgb * t.rgb, 1.0) * t.a; b += texelFetch(uForm, p + ivec2(i, j), 0) * t.a; }
  float there = a.a / 9.0; oPic = vec4(sqrt(a.rgb / max(a.a, 1.0)) * there, there); oForm = b / 9.0;
}
"""

    fun cardVs(defines: String) = CARD_VS.replace("//DEFINES", defines)
    private val CARD_VS = """#version 300 es
precision highp float; precision highp sampler2DShadow;
//DEFINES
const float SIDES = ${TreeCards.SIDES}.0, KINDS = ${TreeCards.KINDS}.0, FOOT = ${TreeCards.FOOT}, GROUND = ${TreeCards.GROUND}, RIM = ${TreeCards.RIM}, PI = 3.14159265;
layout(location=0) in vec2 aCorner; layout(location=1) in vec4 iAt; layout(location=2) in vec4 iSize; layout(location=3) in vec4 iKind;   // (gl/TreeCards.kt, put)
uniform mat4 uVP; uniform vec3 uCam, uMoonDir, uLampPos, uLampCol, uRedPos, uRedCol, uFloodDir, uFloodCol;
uniform vec4 uForms[${TreeCards.KINDS}], uCards, uLocalPos[4], uLocalColor[4]; uniform float uLampI, uLampSoft, uRedI, uReal, uSnow; uniform vec2 uSnowUp;   // (uCards: a picture's size in points, how many points a metre has at one metre, the pictures' own bias)
out vec4 vUv, vAt, vGlow; out float vPull; flat out vec3 vMix; flat out vec3 vSun, vMoss, vTint;   // (vUv: where in the picture, how high up the tree, how much of the sun the leaves have; vAt: from the eye, and how much light shines through; vGlow: the lights of the wood on it, and how much of the sun the bark has; vMix: which size of the picture, how far off it stands (below 0: how much of it is there, as vStand), how much snow lies on it)
$WIND_FN${Light.HILL_VS}${Light.HILL_FS.replace("uniform highp vec2 uHillK;\n", "")}$SUN_GAP_FN${Light.SHADOW}${Light.POINT}
void main() {
  vec2 to = uCam.xz - iAt.xz; float far = length(to); vec2 f = to / max(far, 1e-3), r = vec2(f.y, -f.x);   // (towards the eye, and to its right)
  int kind = int(iKind.x + 0.5); vec4 form = uForms[kind]; float row = aCorner.y, wide = row < 1.5 ? form.x : form.z, y = row < 0.5 ? FOOT : row < 2.5 ? form.y : row < 3.5 ? form.y + 2.5 : form.w;
  // Where that is in the world: the stem as thick and as high as this tree's, the crown as wide.
  float high = row < 2.5 ? GROUND + (y - GROUND) * iSize.y : y * iSize.w; vec3 w = vec3(iAt.x, iAt.y + high, iAt.z); w.xz += iKind.zw * high; if (uSway.x > 0.0) w.xz += swayOf(w, high - GROUND);
  vec3 stem = w; w.xz += r * (aCorner.x * wide * (row < 2.5 ? iSize.x : iSize.z));
  float way = floor(iKind.y / SIDES + 0.01);   // (0: it goes over by how far off it is; else how much of it is there already, 1..256: GameRenderer.fillInstances)
  vUv = vec4((iKind.y - SIDES * way + 0.5 + aCorner.x * wide / form.z * (0.5 - RIM / uCards.x)) / SIDES, (iKind.x + mix(RIM / uCards.y, 1.0 - RIM / uCards.y, (y - FOOT) / (form.w - FOOT))) / KINDS, y, 0.0);
  float d = distance(uCam, vec3(iAt.x, iAt.y + 11.0, iAt.z)), deep = max(dot(vec4(uVP[0].w, uVP[1].w, uVP[2].w, uVP[3].w), vec4(iAt.x, iAt.y + 11.0, iAt.z, 1.0)), d * 0.35), fine = sqrt(uCards.y / ((form.w - FOOT) * iSize.w) * uCards.x / (2.0 * form.z * iSize.z));   // (its points to a metre; and how deep in the picture it stands: at its side things are larger)
  vMix = vec3(clamp(log2(fine * deep / uCards.z) + uCards.w, 0.0, 4.0), way > 0.5 ? -1.0 - (way - 1.0) / 255.0 : far, max(uSnow, 0.75 * clamp((iAt.y - uSnowUp.x) * uSnowUp.y, 0.0, 1.0)));
  // It is as near as the front of the tree is, or the ground before the stem would cover its roots.
  vec3 eye = uCam - w; float dist = length(eye); eye /= dist; vec4 c = uVP * vec4(w, 1.0), q = uVP * vec4(w + eye * min(1.7 * iSize.z, dist * 0.3), 1.0); c.z = q.z / q.w * c.w; gl_Position = c; vPull = 1.0 - q.w / c.w;   // (by so much of its way to the eye: the weaving must know, gl/Weaver.kt)
  vAt = vec4(-eye * dist, pow(clamp(dot(-eye, uMoonDir), 0.0, 1.0), 1.6));
  vSun = vec3(dot(uMoonDir.xz, r), uMoonDir.y, dot(uMoonDir.xz, f)); vMoss = vec3(dot(vec2(-0.62, 0.78), r), 0.10, dot(vec2(-0.62, 0.78), f));
  float own = fract(sin(dot(floor(iAt.xz * 4.0), vec2(12.9898, 78.233))) * 43758.547); vTint = mix(vec3(1.0), mix(vec3(1.10, 0.97, 0.80), vec3(0.88, 1.00, 1.10), own) * (0.90 + 0.18 * fract(own * 7.3)), uReal);   // (as its boughs near by: CUT_VS)
  // What light gets to the stem at this height: as in LIT_FS, on its lit side.
  vec2 lit = normalize(uMoonDir.xz + vec2(1e-4, 0.0)); vec3 p = stem; p.xz += lit * 0.9 * iSize.x; float hill = inHill(hillAt(p)); vec2 sh = vec2(1.0);
#ifdef Q_SHADOW
  sh = shadeAt(p, vec3(lit.x, 0.0, lit.y));
#endif
  sh = mix(sh, vec2(HILL_LEAF, 1.0), hill); sh.x *= mix(1.0, sunGap(p, uMoonDir, 0.30), 0.35 * uShadowK * step(0.5, uShadowOn));
#ifdef Q_SHADOW
  sh.x *= mix(0.55, 1.0, sh.y);
#endif
  sh.x *= mix(0.6, 1.3, smoothstep(-0.55, 0.65, sin(p.x * 0.9 + sin(p.z * 0.7) * 1.6) * sin(p.z * 0.8 + sin(p.x * 0.6) * 1.4))); vUv.w = 0.96 * (1.0 - (1.0 - HILL_LEAF) * hill);
  // The lights with a place: what of them falls on the side one sees.
  vec3 n = vec3(f.x, 0.0, f.y), l, glow = vec3(0.0); p = stem + n * 0.7 * iSize.x;
  l = uLampPos - p; d = length(l); if (uLampI > 0.0 && d < 27.0) glow += uLampCol * (uLampI / max(pow(d, 1.6) + uLampSoft, 0.01)) * falloff(d, 27.0) * max(dot(n, l / max(d, 1e-3)), 0.0);
  for (int i = 0; i < LOCAL_LIGHT_COUNT; ++i) { l = uLocalPos[i].xyz - p; d = length(l); if (uLocalPos[i].w <= 0.001 || d >= uLocalColor[i].w) continue;
    glow += uLocalColor[i].rgb * max(dot(n, l / max(d, 1e-3)), 0.0) * (uLocalPos[i].w / max(d * d * 0.22 + 0.8, 0.01)) * falloff(d, uLocalColor[i].w) * (1.0 - smoothstep(3.5, 8.5, p.y - uLocalPos[i].y)); }
  if (uRedI > 0.001) { l = uRedPos - p; d = length(l); glow += uRedCol * (uRedI / max(pow(d, 1.1), 0.01)) * falloff(d, 70.0) * max(dot(n, l / max(d, 1e-3)), 0.0); }
  if (dot(uFloodCol, vec3(1.0)) > 0.001) glow += uFloodCol * max(dot(n, normalize(uFloodDir)), 0.0);
  vGlow = vec4(glow / PI, sh.x);
}
"""

    fun cardFs(defines: String) = CARD_FS.replace("//DEFINES", defines)
    private val CARD_FS = """#version 300 es
precision highp float;
//DEFINES
in vec4 vUv, vAt, vGlow; in float vPull; flat in vec3 vMix; flat in vec3 vSun, vMoss, vTint;
uniform sampler2D uTex, uNorm; uniform vec4 uFill; uniform vec3 uColor, uFog, uCam, uSky, uGroundC, uMoonDir, uMoon, uRedRim, uEmissive, uSwap; uniform vec4 uLeaf; uniform vec2 uTreeFade, uClip; uniform float uAlpha, uRich, uHemi, uLights, uRed, uFogOn, uSnow, uBare, uEncode, uReal, uStir, uFine;
out vec4 o;
const float PI = 3.14159265;
${Light.AIR}
void main() {
  float dist = length(vAt.xyz), dots = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))) + uStir);   // (the same dots as the trees near by: what the one leaves out the other fills)
  if (dist > uTreeFade.x && 1.0 - smoothstep(uTreeFade.x, uTreeFade.y, dist) <= dots || uSwap.z != 0.0 && dots > (vMix.y < 0.0 ? -1.0 - vMix.y : smoothstep(uSwap.x, uSwap.y, vMix.y)) || uClip.x > 0.0 && vAt.y + uCam.y < uClip.y) discard;
  // (in the smaller sizes of the picture the holes would win, so what is there is made a little more; the edge is as wide as a pixel: CUT_FS)
  vec4 t = textureLod(uTex, vUv.xy, vMix.x); float a = t.a * (1.0 + 0.16 * vMix.x), edge = clamp((a - 0.5) / max(fwidth(a) * uFine, 0.02) + 0.5, 0.0, 1.0); if (edge < (uFine < 1.0 ? 0.5 : 0.30)) discard;
  vec3 c = uFog, way = vAt.xyz / dist; float air = mist(dist) * uFogOn;
  if (air < 0.995) {
    // (bark and leaves are painted about as bright as they end up: where the one ends and the other begins, nothing between them is brighter than both)
    vec4 k = textureLod(uNorm, vUv.xy, vMix.x); float in_ = 1.0 / t.a, leaf = clamp(k.w * in_, 0.0, 1.0), open = k.z * in_; vec3 wood = t.rgb * in_; wood *= wood; vec3 leafy = wood / ${TreeCards.LEAF}; vec2 e = k.xy * in_ * 2.0 - 1.0; vec3 n = vec3(e, sqrt(max(1.0 - dot(e, e), 0.0)));
    float up = n.y, nl = dot(n, vSun); vec3 sky = uSky * uHemi / PI, low = uGroundC * uHemi / PI, moon = uMoon / PI;
    // the bark (LIT_FS): on one side of it the moss
    if (uReal > 0.5 && leaf < 0.5) { float fine = dot(wood, vec3(0.3, 0.6, 0.1)) / 0.11; wood = mix(wood, vec3(0.070, 0.105, 0.018) * (0.45 + 0.75 * fine), 0.85 * smoothstep(0.42, 0.72, smoothstep(0.52, 0.95, dot(n, vMoss) * 0.5 + 0.5) * (1.0 - smoothstep(4.0, 12.0, vUv.z)) * 0.60 + (1.0 - clamp(fine, 0.0, 2.0)) * 0.22)); }
    vec3 onBark = mix(low, sky, up * 0.5 + 0.5) + moon * vGlow.a * max(nl, 0.0) + uFill.rgb * (0.8 * (1.0 - clamp(nl * vGlow.a * 1.7, 0.0, 1.0))), bark = wood * onBark + moon * (PI * 0.0040 * vGlow.a * min(max(nl, 0.0) * 4.0, 1.0)) + uEmissive;
    // the leaves (LIT_FS, CUT_VS): wrapped light on the lit side, what shines through them, and the sky through them from everywhere
    vec3 lit = leafy * vTint * 1.14, all = lit * uColor * vec3(0.967, 0.985, 0.971), leaves = all + lit * uLeaf.rgb;
    float back = vAt.w * clamp(0.65 - nl * 0.5, 0.0, 1.0); vec3 clear = moon * vUv.w * (0.9 * clamp((nl + 0.45) / 1.45, 0.0, 1.0) + back * $SNOW_THROUGH), through = clear + moon * vUv.w * back * (mix(vec3(1.6), vec3(2.3, 2.7, 1.1), uRich) - $SNOW_THROUGH), over = mix(low, sky, up * 0.40 + 0.60), day = uFill.rgb * (1.0 - clamp(nl * vUv.w * 1.7, 0.0, 1.0));
    vec3 green = all * (over + day * $LEAF_DAY) + leaves * through + uReal * leaves * leafy / max(open, 0.25) * vTint * sky * (0.22 + 0.30 * max(-up, 0.0)) + mix(vec3(0.283, 0.391, 0.451), uRedRim, uRed) * ((1.0 - smoothstep(-0.75, 0.15, up)) * open * 0.153 * uLeaf.a * mix(uLights, 0.8, uRed));
    c = mix(bark, green, leaf) + mix(wood, all, leaf) * vGlow.rgb * n.z;
    if (vMix.z > 0.001) c = mix(c, vec3(0.88, 0.93, 1.0) * mix(onBark, over + clear + day * 0.35, leaf), smoothstep(0.12, 0.55, up) * mix(0.70, 0.92, leaf) * vMix.z * (1.0 - 0.72 * uBare));
    o.a = mix(uAlpha, 1.0, leaf);
  } else o.a = 1.0;
  if (air > 0.004) c = mix(c, behind(way), air);
  c = clamp(c, 0.0, 60000.0); if (uEncode > 0.5) { c = min(c, 1.0); c = mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c)); }
  o = vec4(c, uAlpha <= 0.0 ? uAlpha - vPull : uAlpha < 1.0 ? o.a : edge);   // (0 or less: it is solid, and the pictures are woven)
}
"""

    val SHADOW_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=3) in vec4 iA;
layout(location=4) in vec4 iB;
layout(location=5) in vec4 iC;
layout(location=6) in vec4 iD;
uniform mat4 uLightVP;
uniform vec2 uCamXZ, uFade;
$WIND_FN
void main() {
  mat4 m = mat4(iA, iB, iC, iD);
  // Casters far from the runner shrink smoothly to nothing (about their own origin), so the finite edge of the generated
  // forest never makes a shadow, and with it a light beam, pop in or out; the light streams in over the edge instead.
  float f = 1.0 - smoothstep(uFade.x, uFade.y, distance(m[3].xz, uCamXZ));
  gl_Position = uLightVP * placeVertex(m, aPos * f);
}
"""

    val SHADOW_FS = """#version 300 es
precision mediump float;
void main() {}
"""

    /** The other world's sky, a full-screen triangle drawn first in the portal pass: gradient, the light's glow and disc, stars at night. */
    val PORTAL_SKY_VS = """#version 300 es
out vec2 vP;
void main() {
  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
  vP = p * 2.0 - 1.0;
  gl_Position = vec4(vP, 1.0, 1.0);
}
"""
    val PORTAL_SKY_FS = """#version 300 es
precision highp float;
in vec2 vP;
uniform mat4 uInvVp; uniform vec3 uEye, uHorizon, uZenith, uLight, uLightCol;
uniform float uNight;
out vec4 o;
void main() {
  vec4 w = uInvVp * vec4(vP, 1.0, 1.0);
  vec3 d = normalize(w.xyz / w.w - uEye);
  d.y = -d.y;                                               // the other world is the ground-plane mirror of this one: its sky is below
  float h = d.y;                                            // the world's own up: this camera looks at it from below
  vec3 col = mix(uHorizon, uZenith, pow(clamp(h * 1.5, 0.0, 1.0), 0.55));
  float c = max(dot(d, normalize(uLight)), 0.0);
  col += uLightCol * (pow(c, 18.0) * 0.45 + pow(c, 220.0) * 0.8 + smoothstep(0.9985, 0.9996, c) * 1.6);
  vec3 sd = floor(d * 170.0);
  float star = step(0.9965, fract(sin(dot(sd, vec3(12.9898, 78.233, 37.719))) * 43758.5453));
  col += vec3(star) * uNight * smoothstep(0.05, 0.4, h);
  o = vec4(col, 1.0);
}
"""

    val SPRITE_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec2 aSize;
layout(location=2) in vec4 aCol;
layout(location=3) in float aGround;   // height of the centre above the ground (0 = no ground fade)
uniform mat4 uVP; uniform vec3 uRight, uUp, uCam, uFwd;
uniform float uFlat;   // 1: the sprite lies flat on the ground (horizontal quad) instead of facing the camera
out vec2 vUv; out vec4 vCol; out float vDepth; out float vFade; out float vWY; out float vGY; out float vSoft;
void main() {
  vec2 c = vec2(float(gl_VertexID & 1) * 2.0 - 1.0, float(gl_VertexID >> 1) * 2.0 - 1.0);
  vec3 w = uFlat > 0.5 ? aPos + vec3(c.x * aSize.x * 0.5, 0.0, c.y * aSize.y * 0.5)
                       : aPos + uRight * c.x * aSize.x * 0.5 + uUp * c.y * aSize.y * 0.5;
  vUv = vec2(c.x * 0.5 + 0.5, 0.5 - c.y * 0.5); vCol = aCol;
  // a sprite takes the air of its centre
  vDepth = distance(aPos, uCam);
  // Passing through a light must not flash or pop: a sprite dissolves over its whole radius as the camera enters it
  // (and returns the same way on the far side).
  float nearR = uFlat > 0.5 ? 0.6 : clamp(aSize.x * 0.5, 0.3, 18.0);   // a patch on the ground does not dissolve as you run over it
  float nt = clamp((distance(uCam, aPos) - nearR * 0.12) / (nearR * 0.88), 0.0, 1.0);
  vFade = nt * nt * nt * (nt * (nt * 6.0 - 15.0) + 10.0);
  // Glows that reach into the ground fade out softly towards it instead of ending in a hard edge.
  vWY = w.y;
  vGY = aGround > 0.0 ? aPos.y - aGround : -1000.0;
  vSoft = clamp(aSize.x * 0.08, 0.25, 2.5);
  gl_Position = uVP * vec4(w, 1.0);
}
"""

    val SPRITE_FS = """#version 300 es
precision highp float;
in vec2 vUv; in vec4 vCol; in float vDepth; in float vFade; in float vWY; in float vGY; in float vSoft;
uniform sampler2D uTex;
uniform vec3 uFog;
uniform float uFogNear, uFogFar, uFogOn, uEncode, uTint;   // (uTint 1: it colours what is there: the blend takes twice the product)
out vec4 o;
// Fragment shaders are compiled independently: keep the sRGB encoder local to this shader.
vec3 linearToSrgb(vec3 c) {
  c = max(c, vec3(0.0));
  vec3 lo = c * 12.92;
  vec3 hi = 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055;
  return vec3(
    c.r <= 0.0031308 ? lo.r : hi.r,
    c.g <= 0.0031308 ? lo.g : hi.g,
    c.b <= 0.0031308 ? lo.b : hi.b
  );
}
void main() {
  float a = texture(uTex, vUv).a * vCol.a * vFade * smoothstep(0.0, vSoft, vWY - vGY);
  vec3 col = vCol.rgb;
  // SpriteMaterial fogs by default; the glow clusters, spores and black-hole halos switch it off.
  float f = smoothstep(uFogNear, uFogFar, vDepth); if (uTint > 0.5) { o = vec4(mix(vec3(0.5), col, a * (1.0 - f * uFogOn)), 1.0); return; }
  col = mix(col, uFog, f * (0.55 + 0.45 * f) * uFogOn);
  o = vec4(uEncode > 0.5 ? linearToSrgb(clamp(col, 0.0, 1.0)) : col, a);
}
"""

    /** The power-up sphere: a glass shell with slowly morphing, rippling veils inside (a few ray steps through the ball, no real particles). */
    val ORB_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNor;
layout(location=2) in vec2 aUv;
layout(location=3) in vec4 iA;
layout(location=4) in vec4 iB;
layout(location=5) in vec4 iC;
layout(location=6) in vec4 iD;
uniform mat4 uVP;
out vec3 vW; out vec3 vC; out float vR;
void main() {
  mat4 m = mat4(iA, iB, iC, iD);
  vec4 w = m * vec4(aPos, 1.0);
  vW = w.xyz; vC = m[3].xyz; vR = length(m[0].xyz);
  gl_Position = uVP * w;
}
"""

    val ORB_FS = """#version 300 es
precision highp float;
in vec3 vW; in vec3 vC; in float vR;
uniform vec3 uColor, uVeil, uCam, uFog;   // uColor: the glass; uVeil: the ripples inside it (one pair per orb, see Palette)
uniform float uT, uSteps, uGlow, uAlpha, uFade, uFogNear, uFogFar, uEncode, uStir;
uniform float uInk;   // 0 = the ripples only (the power-up orbs); 1 = black ink flows inside as well (the Follow orb)
out vec4 o;
vec3 linearToSrgb(vec3 c) {
  c = max(c, vec3(0.0));
  vec3 lo = c * 12.92;
  vec3 hi = 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055;
  return vec3(c.r <= 0.0031308 ? lo.r : hi.r, c.g <= 0.0031308 ? lo.g : hi.g, c.b <= 0.0031308 ? lo.b : hi.b);
}
// A thin, rippling sheet: where a doubly domain-warped field crosses zero. The warp is what makes it flow and morph.
float veil(vec3 p, float t) {
  vec3 q = p * 1.8 + vec3(0.0, t * 0.35, t * 0.2);        // a steady drift on top, so the inside never stands still
  q += 0.7 * sin(q.yzx * 1.7 + vec3(t * 0.7, t * 0.5, t * 0.6));
  q += 0.5 * sin(q.zxy * 2.9 - vec3(t * 0.9, t * 0.6, t * 0.8));
  if (uSteps > 4.5) q += 0.22 * sin(q.xyz * 4.3 + vec3(t * 1.1, -t * 0.8, t * 0.9));   // a third, finer swirl: the veils get busier and cloudier (not on Low)
  float n = sin(q.x * 2.1 + sin(q.y * 1.9 + t * 0.4)) + sin(q.z * 2.3 + sin(q.x * 1.7 - t * 0.35));
  return exp(-n * n * 3.6);   // thin sheets with dark space between them, but wide enough for the few ray steps not to miss them
}
void main() {
  vec3 rd = normalize(vW - uCam);
  vec3 oc = uCam - vC;
  float b = dot(oc, rd);
  float disc = max(b * b - (dot(oc, oc) - vR * vR), 0.0);
  float sq = sqrt(disc);
  float t0 = max(-b - sq, 0.0), t1 = -b + sq;
  vec3 nrm = normalize(vW - vC);
  float t = (uT + dot(vC.xz, vec2(0.37, 0.61))) * 1.71;   // every sphere ripples out of step with the others; the whole flow runs ~1.7x faster
  float acc = 0.0;
  float accK = 0.0;   // the black ink: a second set of ripples, flowing with the first (only when uInk > 0)
  float n = max(uSteps, 1.0);
  // Each pixel starts its ray a little off the middle of the first step, so the few steps do not stack into visible layers.
  float jit = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))) + uStir) - 0.5;
  for (int i = 0; i < 12; i++) {
    if (float(i) >= n) break;
    vec3 p = (uCam + rd * (t0 + (float(i) + 0.5 + jit * 0.7) / n * (t1 - t0)) - vC) / vR;
    float r2 = dot(p, p);
    vec3 fixedP = p;                                          // the speckle is tied to the ball, not to the turning inside
    float c = cos(t * 0.26), s = sin(t * 0.26);
    p = vec3(c * p.x - s * p.z, p.y, s * p.x + c * p.z);   // the whole inside turns
    float c2 = cos(t * 0.17), s2 = sin(t * 0.17);
    p = vec3(p.x, c2 * p.y - s2 * p.z, s2 * p.y + c2 * p.z);   // and tumbles slowly around a second axis
    float g = fract(sin(dot(floor(fixedP * 14.0), vec3(12.9898, 78.233, 37.719))) * 43758.5453);
    float grain = mix(0.6, 1.4, g * g) * (0.8 + 0.2 * sin(t * 2.5 + g * 6.2832));   // each speck twinkles on its own beat, without sparkling from the turning
    float inside = 1.0 - smoothstep(0.55, 1.0, r2);
    acc += veil(p, t) * grain * inside;
    if (uInk > 0.0) accK += veil(p + vec3(3.7, 1.3, -2.1), t * 0.8 + 4.0) * inside;   // (no speckle: the ink's edge stays clean)
  }
  acc = clamp(acc / n * 3.2, 0.0, 1.0);
  float ink = uInk * smoothstep(0.30, 0.62, clamp(accK / n * 1.5, 0.0, 1.0));   // a soft ramp: feathered smoke edges, a solid black core
  float fr = pow(1.0 - abs(dot(nrm, -rd)), 2.5);
  // The ribbons: the orb's ripple colour (uVeil, neon lemon-yellow by default) where they are thin, going to white where they are dense.
  // A dark ripple colour (down to black) must stay dark: it does not go to white where dense, it is not lifted by the glass tint, and it absorbs light
  // (dk: 0 for a bright colour such as the lemon default, so those look exactly as before; 1 for black).
  float lum = max(uVeil.r, max(uVeil.g, uVeil.b));
  float dk = 1.0 - clamp(lum, 0.0, 1.0);
  vec3 veilCol = mix(uVeil, vec3(1.0), smoothstep(0.25, 0.9, acc) * lum);
  // The glass is filled with a richer, more saturated version of the orb's colour; the fill dims where a ribbon crosses it,
  // and the ribbons themselves stay bright (a little tinted), so the flow reads clearly against the colour.
  vec3 base = clamp(mix(vec3(dot(uColor, vec3(0.299, 0.587, 0.114))), uColor, 1.45), 0.0, 1.0);
  veilCol = mix(veilCol, mix(base, vec3(1.0), 0.55), 0.3 * lum);
  vec3 body = base * 0.5 * (1.0 - 0.6 * acc) * (1.0 - 0.95 * dk * acc);
  vec3 emit = (veilCol * acc * 1.6 + body + mix(base, vec3(1.0), 0.15) * fr * 0.9) * uGlow;
  float a = clamp(uAlpha * 0.9 + fr * 0.3 + acc * 0.2 + dk * acc * 0.6, 0.0, 0.97);   // a darker glass body, so the ribbons stand out of it
  emit *= 1.0 - ink; a = mix(a, 1.0, ink);                            // the ink is black and opaque
  emit *= uFade; a *= uFade;                                          // a picked-up orb fades out (premultiplied: both go down together)
  vec3 col = emit + base * 0.04 * a * (1.0 - ink);
  float f = smoothstep(uFogNear, uFogFar, distance(vW, uCam)); f *= 0.55 + 0.45 * f;
  col = mix(col, uFog * a, f);
  o = vec4(uEncode > 0.5 ? linearToSrgb(clamp(col, 0.0, 1.0)) : col, a);
}
"""

    /** The same for a program of OpenGL ES 3.1 (both halves of a program must be of one version). */
    val POST_VS_31 get() = POST_VS.replace("#version 300 es", "#version 310 es")
    val POST_VS = """#version 300 es
out vec2 vUv;
void main() {
  vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1));
  vUv = c;
  gl_Position = vec4(c * 2.0 - 1.0, 0.0, 1.0);
}
"""

    /**
     * Port of the web build's ForestEffects pass (blur, glitch, lens, frost, shockwave rings, wormhole,
     * black hole, hue) plus what the browser did around it: the OutputPass (sRGB encode, here with a
     * triangular dither so the dark fog gradients never band) and the CSS glass panels (backdrop blur,
     * saturate, tint, drop shadow).
     */
    fun postFs(rings: Int, gap: Double, speed: Double, defines: String = "", gather: Boolean = false): String {
        fun f(v: Double) = String.format(java.util.Locale.US, "%.3f", v)
        // What the program is for (8.5.0): PREPASS the depth of field and the beams; GRADE every effect and the colours, at the scene's size, for the enlarging to follow;
        // UP that enlarging (with the glass panels, which are drawn at the screen's own size); none of them: all in one at the screen's size, as it was (a film, and a phone without the rest).
        val main = when {
            "Q_PREPASS" in defines -> POST_WARP + POST_PREPASS
            "Q_GRADE" in defines -> POST_WARP + POST_COLOUR + POST_GRADED
            "Q_UP" in defines -> POST_ENLARGED + POST_GLASS + POST_DITHER
            else -> POST_WARP + POST_COLOUR + POST_GLASS + POST_DITHER
        }
        return """#version ${if (gather) "310" else "300"} es
precision highp float;
precision highp int;
#define RINGS $rings
#define GAP ${f(gap)}
#define WSPEED ${f(speed)}
#define RING_GLOW 0.28
#define WBURST ${f(com.woodlandweave.run.sim.WAVE_BURST)}
$defines
precision highp sampler2D;
precision highp sampler2DShadow;
in vec2 vUv;
uniform sampler2D tDiffuse;
uniform sampler2D uBackdrop;
uniform float time;
uniform float uSrcSrgb;
// Q_PLAIN (PostFx.present): the run with nothing over the picture. What is off is a constant here, so the compiler leaves its code out; the picture is the same.
#ifdef Q_PLAIN
const vec3 waveAt = vec3(0.0);
const float blur = 0.0, glitch = 0.0, frost = 0.0, lens = 0.0, wave = 0.0, waveT = -1.0, warp = 0.0, flash = 0.0;
const float uBoostFx = 0.0, uHaze = 0.0, uSharpen = 0.0, gateSx = 1.0;
const vec4 hole = vec4(0.0), holeOwn = vec4(0.0), gate = vec4(0.0);
uniform float uVig;
uniform float hue;   // (on all the time in the other universes)
#else
uniform vec3 waveAt;   // the runner's own orb on the screen (from the middle, in screen heights), and how plainly it is seen
uniform float blur, glitch, frost, lens, wave, waveT, warp, flash, hue;
uniform float uBoostFx;   // the Boost orb's effect, 0..1: a sharp circle in the middle, a gently glitching edge (see below)
uniform float uHaze;    // the haze he comes round out of (gl/Haze.kt), 0..1
uniform float uSharpen, uVig;   // uVig: how bright the picture's corners stay
uniform vec4 hole;
uniform vec4 holeOwn;  // his own orb before a black hole: its place (from the middle, in screen heights), how far round it the pull lets go of the picture, and how much
uniform vec4 gate;     // the survive gate: screen centre, radius, strength
uniform float gateSx;  // horizontal squash of the ring seen at an angle
#endif
uniform float reach[RINGS];
uniform vec2 resolution;
// Glass panels, in dp with the origin at the bottom left of the screen.
uniform vec2 uRootDp;
uniform vec4 uGlassRect[2];
uniform vec4 uGlassParam[2];   // x blur sigma (dp), y saturate, z shadow (0/1), w opacity
#ifdef Q_PLAIN
const float uGlassCount = 0.0;
#else
uniform float uGlassCount;
#endif
#ifdef Q_FULL
uniform sampler2D uBloom;
uniform float uTone, uExposure, uBloomK, uGrain, uChroma;
uniform vec3 uGradeLow, uGradeHigh; uniform float uGradeSat;   // the hour's colours, for dark and light (all 0: none)
#endif
#ifdef Q_DEPTH
uniform sampler2D uDepth, uAO;
uniform vec2 uNF, uTanAspect;
uniform mat4 uInvVP, uVP;
uniform vec3 uCamPos, uMoonDir, uMoonCol;
uniform float uShaftCave, uShaftMax, uFogDens, uFocus;
#ifdef Q_PLAIN
const float uAoK = 0.0, uShaftSteps = 0.0;
uniform float uMotion;   // (on through most of a run: the plain pass does it too)
#ifdef Q_WOVEN
uniform float uDofK;     // (and the depth of field, 8.9.0)
#else
const float uDofK = 0.0;
#endif
#else
uniform float uAoK, uShaftSteps, uDofK, uMotion;
#endif
#ifdef Q_WOVEN
uniform float uStir;     // another number in every picture (gl/Weaver.kt)
#endif
// The beams are marched into a small target (a quarter of the pixels), filtered, and composited from it: uShaftTex holds the
// in-scattered light in rgb and the transmittance in a; uShaftLow is 1 when it holds this frame's beams.
uniform sampler2D uShaftTex;
uniform sampler2D uShaftZ;   // per beam texel: the (capped, linear) depth its beam was marched to
uniform vec2 uShaftTexel;
uniform float uShaftLow;
// Temporal accumulation of the beams: every frame marches with a different start offset (uShaftJit), and the result is blended
// with last frame's beams (uShaftHist, with the depth each texel belonged to in uShaftHistZ) reprojected through uPrevVP.
uniform sampler2D uShaftHist, uShaftHistZ;
uniform mat4 uPrevVP;
uniform float uShaftHistOn, uShaftTemporal, uShaftJit;
#ifdef Q_SHAFTS
uniform mat4 uLightVP0;
uniform sampler2DShadow uShadowC0;
#endif
#endif
layout(location = 0) out vec4 o;
#if defined(Q_SHAFTBLUR) || defined(Q_SHAFTMARCH)
layout(location = 1) out vec4 oZ;   // the march and the resolve pass also write the depth their beams belong to
#endif
vec3 srgbToLinear(vec3 c) {
  vec3 lo = c / 12.92;
  vec3 hi = pow((c + 0.055) / 1.055, vec3(2.4));
  return vec3(
    c.r <= 0.04045 ? lo.r : hi.r,
    c.g <= 0.04045 ? lo.g : hi.g,
    c.b <= 0.04045 ? lo.b : hi.b
  );
}
vec3 linearToSrgb(vec3 c) {
  c = max(c, vec3(0.0));
  vec3 lo = c * 12.92;
  vec3 hi = 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055;
  return vec3(
    c.r <= 0.0031308 ? lo.r : hi.r,
    c.g <= 0.0031308 ? lo.g : hi.g,
    c.b <= 0.0031308 ? lo.b : hi.b
  );
}
// The scene is linear HDR (or, on the RGBA8 fallback, gamma encoded); all effect maths runs in linear light.
vec3 tap(vec2 uv) {
  vec3 c = textureLod(tDiffuse, uv, 0.0).rgb;
  return uSrcSrgb > 0.5 ? srgbToLinear(c) : c;
}
vec3 sampleBlur(vec2 uv, float bl) {
  vec2 d = vec2(bl * 8.0) / resolution;
  return (tap(uv) * 4.0 + tap(uv + d) + tap(uv - d) + tap(uv + vec2(d.x, -d.y)) + tap(uv + vec2(-d.x, d.y))) / 8.0;
}
// The haze at a start: a wide, even blur of the picture as it is, out of its smaller copies (they are made only while there is a haze).
vec3 hazed(vec2 uv, float k) {
  float s = k * ${f(Haze.WIDTH)}; float lod = max(0.0, log2(max(1.0, s * resolution.y * 0.8)));
  vec2 sg = vec2(s * resolution.y / resolution.x, s); vec3 acc = vec3(0.0); float all = 0.0;
  for (int i = 0; i < 14; i++) {
    float fi = float(i) + 0.5; float r = sqrt(fi / 14.0) * 2.1; float a = fi * 2.39996323; float w = exp(-0.5 * r * r);
    vec3 c = textureLod(tDiffuse, clamp(uv + vec2(cos(a), sin(a)) * r * sg, vec2(0.002), vec2(0.998)), lod).rgb;
    acc += (uSrcSrgb > 0.5 ? srgbToLinear(c) : c) * w; all += w;
  }
  return acc / all;
}
// Interleaved gradient noise: cheap, blue-ish, no visible pattern.
// Interleaved gradient noise: smooth and nearly invisible, fine for the +-1/255 final dither and the grain.
float ign(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
// Per-pixel noise for the taps that AO, depth of field and the light shafts rotate: a plain 4x4 Bayer matrix. It is
// ordered, so it has no random part and no low-frequency clumps (a random shift per tile made visible grain), and all its
// energy sits at 4 px or finer, far from the long diagonal lattice of ign() that the lens warp bent into curved lines.
int bayer2(int x, int y) { return (2 * x) ^ (3 * y); }
float hpn(vec2 p) {
  ivec2 q = ivec2(floor(p));
  int cx = q.x & 3; int cy = q.y & 3;
  float b = float(4 * bayer2(cx & 1, cy & 1) + bayer2((cx >> 1) & 1, (cy >> 1) & 1));
  return (b + 0.5) / 16.0;
}
#ifdef Q_FULL
vec3 acesFit(vec3 x) { return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0); }
// Gentle highlight roll-off: bright lights bend towards white instead of clipping into flat blobs.
vec3 softShoulder(vec3 x) {
  vec3 over = max(x - 0.7, vec3(0.0));
  return min(x, vec3(0.7)) + 0.3 * (1.0 - exp(-over / 0.3));
}
#endif
#ifdef Q_DEPTH
float linZ(float d) { float z = d * 2.0 - 1.0; return 2.0 * uNF.x * uNF.y / ((uNF.y + uNF.x) - z * (uNF.y - uNF.x)); }
vec3 worldAt(vec2 uv, float d) { vec4 p = uInvVP * vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0); return p.xyz / p.w; }
// Circle of confusion: the far field blurs fully, the near field only gently (near canopy and bushes used to smear
// into ghost copies and stripes).
float cocOf(float z) {
  float c = abs(z - uFocus) / max(z, 0.5) * uDofK;
  if (z < uFocus) c *= 0.35;
  return clamp(c, 0.0, 1.0);
}
vec3 dofGather(vec2 uv, vec3 c0) {
  float asp = resolution.x / resolution.y;
  float z = linZ(texture(uDepth, uv).r);
  float coc = max(cocOf(z) - 0.05, 0.0);
  if (coc < 0.01) return c0;
  float rad = coc * 0.011;
  // The tap spiral is rotated per pixel: fixed taps echo bright and dark edges as regular copies and horizontal stripes,
  // a rotated spiral turns that into fine noise that the dither hides.
#ifdef Q_WOVEN
#define LOOKS 4   // (turned on from picture to picture: a few of them woven together have looked everywhere, 8.9.0)
  float rot = (hpn(gl_FragCoord.xy) + uStir) * 6.2831853;
#else
#define LOOKS 8   // (8 since 5.2.0, 12 before: on this small radius they cannot be told apart)
  float rot = hpn(gl_FragCoord.xy) * 6.2831853;
#endif
  vec3 acc = c0; float ws = 1.0;
  for (int i = 0; i < LOOKS; i++) {
    float fi = (float(i) + 0.5) / float(LOOKS);
    float a = float(i) * 2.39996323 + rot;
    vec2 suv = uv + vec2(cos(a), sin(a)) * sqrt(fi) * rad * vec2(1.0 / asp, 1.0);
    float sz = linZ(texture(uDepth, suv).r);
    float sc = cocOf(sz);
    float w = clamp(sc / max(coc, 0.01), 0.0, 1.0);
    acc += tap(suv) * w; ws += w;
  }
  return acc / ws;
}
#if defined(Q_SHAFTS) || defined(Q_SHAFTS_LITE)
$SUN_GAP_FN
float shadowMarch(vec3 wp) {
#ifdef Q_SHAFTS
  vec4 l = uLightVP0 * vec4(wp, 1.0);
  vec3 s = l.xyz / l.w * 0.5 + 0.5;
  // Fade the shadow pattern out towards its mean near the map's border, so the edge of the map never shows as a
  // moving line of light; beyond the border the beams are a steady average.
  vec2 e2 = min(s.xy, 1.0 - s.xy);
  float edge = smoothstep(0.0, 0.18, min(e2.x, e2.y));
  float v = (s.z < 1.0) ? texture(uShadowC0, vec3(clamp(s.xy, 0.0, 1.0), s.z)) : 1.0;
  // The solid parts shade through the map; the foliage lets the light in only through its world-fixed openings.
  float baseVis = mix(0.62 * (1.0 - uShaftCave), v, edge);
#else
  // No shadow map (Low, Medium): the beams are shaped by the world-fixed canopy openings alone, at a steady mean visibility
  // (LITE_VIS: tuning constant, the average the High beams settle to; trunks no longer cut into the beams).
  float baseVis = 0.80;
#endif
  // Keep the original shaft energy: the world-fixed canopy only modulates contrast around neutral,
  // instead of multiplying the whole beam by a dark foliage mask.
  float gap = sunGap(wp, normalize(uMoonDir), 0.08);
  // Soft, feathered beam edges; a stronger luminous core inside canopy openings.
  float beamCore = smoothstep(0.16, 0.82, gap);
  // (5.9.3: 0.44, it was 0.82. Between the beams the air glowed half as bright as in them, so towards the sun they ran together into one milky veil; now one sees through between them)
  float foliage = mix(0.44, 2.05, beamCore);
  return baseVis * foliage;
}
// Light shafts: march the view ray through height fog, asking the shadow map where the moon reaches.
const float SHAFT_KNEE = 0.72;
vec4 shaftTerm(vec2 uv, float d) {
  vec3 ro = uCamPos;
  vec3 rd = worldAt(uv, d) - ro;
  float len = length(rd);
  rd /= max(len, 1e-3);
  len = min(len, uShaftMax);
  int N = int(uShaftSteps);
  // The samples sit on planes that are fixed in the WORLD (equal spacing, anchored to the world, not to the camera), so as
  // the runner moves the sample points do not slide through the beams. Sliding samples are what made thin beams flicker,
  // swim and jump: with the old spacing (a function of the scene depth behind each pixel) every step moved every beam.
  float dtFix = uShaftMax / float(N);
  // Temporal mode: the offset changes every frame instead (and is averaged over frames), so no fixed layers are left in the beams.
  float ph = uShaftTemporal > 0.5 ? uShaftJit : fract(-dot(ro, rd) / dtFix);
  float j = hpn(gl_FragCoord.xy);   // static per-pixel offset over a whole step: the world anchor stays, the banding (dashed lines) goes
  float cosT = dot(rd, uMoonDir);
  float g = 0.64;   // tighter source lobe: clearer light origin, without turning shafts into hard cones
  float phase = (1.0 - g * g) / (12.566 * pow(max(1.0 + g * g - 2.0 * g * cosT, 0.12), 1.5));
  // The light is low and often off to the side: keep a floor under the forward lobe so the beams still glow when it is not dead ahead.
  phase = phase * 0.72 + 0.115;   // (0.075 until 5.9.3: the sun stands higher now)
  // Loop-invariant tint, computed once instead of in every step.
  vec3 shaftLum = vec3(dot(uMoonCol, vec3(0.2126, 0.7152, 0.0722)));
  vec3 shaftTint = mix(shaftLum, uMoonCol, 1.4);
  float T = 1.0; vec3 sc = vec3(0.0);
  for (int i = 0; i < 48; i++) {
    if (i >= N) break;
    float t = (float(i) + fract(ph + j)) * dtFix;
    if (t >= len) break;
    float seg = min(dtFix, len - t);
    vec3 p = ro + rd * t;
    float heightFog = exp(-max(p.y - uBase, 0.0) * 0.105);
    // The beams are static in the world: the canopy density does not move with time.
    float canopy = 0.8 + 0.2 * sin(p.x * 0.31 + p.z * 0.23) * sin(p.z * 0.27 - p.x * 0.17)
                 + 0.12 * sin(p.x * 0.9) * sin(p.z * 0.8);
    float dens = uFogDens * heightFog * canopy;
    float vis = shadowMarch(p);
    // A small ambient term keeps the beam visible at soft shadow edges without flattening contrast.
    // Saturate the time-of-day tint without simply washing the atmosphere brighter.
    // (the first metres before the eye glow less: what hangs there lies over the whole picture and shows no beam)
    vec3 inscatter = shaftTint * (phase * vis + 0.032) * dens * seg * (0.45 + 0.55 * smoothstep(0.0, 7.0, t));
    sc += inscatter * T;
    T *= exp(-dens * seg * 0.58);
  }
  // Lift the integrated scattering rather than hardening the shadow mask: beams read clearly,
  // while their edges and distance still dissolve naturally into the forest fog.
  // The brighter it gets the less is added: a beam may glow, but looking into the sun never washes the wood out (5.9.3).
  sc *= 1.82; float sl = dot(sc, vec3(0.2126, 0.7152, 0.0722));
  return vec4(sc * (SHAFT_KNEE / (SHAFT_KNEE + sl)), T);
}
vec3 shafts(vec3 c, vec2 uv, float d) {
  vec4 s = shaftTerm(uv, d);
  return c * s.a + s.rgb;
}
#endif
// ---- Beams at a quarter of the pixels -------------------------------------------------------------------------------
// The march gives every pixel a different start offset from a 4x4 Bayer matrix (hpn), so over any 4x4 block all 16 offsets occur.
// Left as it is, that matrix shows as a fine lattice; averaged over exactly one 4x4 block it cancels, and what is left is the
// beam sampled 16 times as finely, with no lattice and no grain. The average is weighted by depth, so beams do not bleed over
// the edges of trunks. Depth is capped: beyond the beam length every distance looks the same.
float shaftZ(float d) { return min(linZ(d), 48.0); }
// The farthest raw depth in the scene pixels that one beam texel covers.
float shaftFarDepth(ivec2 pc) {
  ivec2 sd = textureSize(uDepth, 0);
  ivec2 b = ivec2(floor(vec2(pc) * vec2(sd) * uShaftTexel));
  ivec2 m = sd - 1;
  float a = texelFetch(uDepth, min(b, m), 0).r;
  float c = texelFetch(uDepth, min(b + ivec2(1, 0), m), 0).r;
  float d = texelFetch(uDepth, min(b + ivec2(0, 1), m), 0).r;
  float e = texelFetch(uDepth, min(b + ivec2(1, 1), m), 0).r;
  return max(max(a, c), max(d, e));
}
// How alike two depths are, by ratio (so a thin distant tree and the fog behind it, 20 m apart, still count as neighbours).
// (That is (smaller / larger) ^ 2.5; until 8.5.0 it was written with an exp and a log, the dearest things a phone's GPU can be asked for, sixteen times a point.)
float shaftWeight(float za, float zb) { float r = min(za, zb) / max(za, zb); return r * r * sqrt(r); }
// Re-expresses a beam value (rgb = in-scattered light, a = transmittance) measured for a ray that ends at depth zt as one for
// a ray that ends at depth zc along nearly the same direction: the optical depth scales with the length (T' = T^(zc/zt)) and the
// scattered light with the fog in front (1 - T). This is what lets a texel that belongs to the fog behind a thin trunk
// give the trunk its own, shorter beam, instead of the trunk being fogged with the wrong amount (dark, speckled).
vec4 shaftAtDepth(vec4 v, float zt, float zc) {
  float a = min(zt, uShaftMax); float b = min(zc, uShaftMax);
  float fogT = 1.0 - v.a;
  if (fogT < 0.02 || abs(a - b) < 0.04 * a) return v;
  float Tn = pow(max(v.a, 1e-3), clamp(b / a, 0.1, 8.0));
  return vec4(v.rgb * ((1.0 - Tn) / fogT), Tn);
}
// Pass 2 (target-sized): the depth-weighted 4x4 average of the marched beams, blended with last frame's in the same go (two passes until 8.5.0).
vec4 shaftBlur() {
  ivec2 sz = textureSize(uShaftTex, 0);
  ivec2 pc = ivec2(gl_FragCoord.xy);
  float zc = texelFetch(uShaftZ, pc, 0).r;
  vec4 acc = vec4(0.0); float ws = 0.0;
  for (int j = -2; j <= 1; j++) {
    for (int i = -2; i <= 1; i++) {
      ivec2 p = clamp(pc + ivec2(i, j), ivec2(0), sz - 1);
      float zt = texelFetch(uShaftZ, p, 0).r;
      float w = shaftWeight(zt, zc) + 1e-4;
      acc += shaftAtDepth(texelFetch(uShaftTex, p, 0), zt, zc) * w; ws += w;
    }
  }
  return acc / ws;
}
// The blend with last frame's beams. The previous frame's texel is found by projecting this texel's world
// point through last frame's matrix; it is used only if it saw a surface at about the same depth (so it never smears over
// edges that were hidden), and less the further it had to move (fast turns keep fewer old frames).
#ifdef Q_SHAFTBLUR
void shaftResolve() {
  ivec2 pc = ivec2(gl_FragCoord.xy);
  vec2 uv = (vec2(pc) + 0.5) * uShaftTexel;
  float dRaw = shaftFarDepth(pc);
  float zNow = texelFetch(uShaftZ, pc, 0).r;
  vec4 res = shaftBlur();
  if (uShaftHistOn > 0.5) {
    vec4 pcl = uPrevVP * vec4(worldAt(uv, dRaw), 1.0);
    if (pcl.w > 0.01) {
      vec2 puv = pcl.xy / pcl.w * 0.5 + 0.5;
      if (puv.x > 0.0 && puv.y > 0.0 && puv.x < 1.0 && puv.y < 1.0) {
        float zh = texture(uShaftHistZ, puv).r;
        float ok = shaftWeight(zh, min(pcl.w, 48.0));
        float disp = length(puv - uv) / uShaftTexel.x;
        float a = 0.9 * ok * ok / (1.0 + 0.12 * disp);
        res = mix(res, shaftAtDepth(texture(uShaftHist, puv), zh, zNow), a);
      }
    }
  }
  o = res;
  oZ = vec4(shaftZ(dRaw), 0.0, 0.0, 1.0);
}
#endif   // Q_SHAFTBLUR: oZ exists only in that program
// Pass 3 (scene resolution): bilinear upsample of the filtered beams, each of the four neighbours weighted by how close its
// depth is to this pixel's depth.
vec4 shaftUp(vec2 uv, float d) {
  ivec2 sz = textureSize(uShaftTex, 0);
  vec2 st = uv / uShaftTexel - 0.5;
  ivec2 p0 = ivec2(floor(st));
  vec2 f = st - vec2(p0);
  float zc = shaftZ(d);
  vec4 acc = vec4(0.0); float ws = 0.0;
  for (int j = 0; j < 2; j++) {
    for (int i = 0; i < 2; i++) {
      ivec2 p = clamp(p0 + ivec2(i, j), ivec2(0), sz - 1);
      float zt = texelFetch(uShaftZ, p, 0).r;
      float wb = (i == 0 ? 1.0 - f.x : f.x) * (j == 0 ? 1.0 - f.y : f.y);
      float w = wb * shaftWeight(zt, zc) + 1e-4;
      acc += shaftAtDepth(texelFetch(uShaftTex, p, 0), zt, zc) * w; ws += w;
    }
  }
  return acc / ws;
}
#endif
float sdRoundBox(vec2 p, vec2 half_, float r) {
  vec2 q = abs(p) - half_ + r;
  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}
// Gaussian-ish backdrop blur: golden-angle taps over a pre-filtered mip level.
vec3 backdrop(vec2 uv, float sigmaDp) {
  float ppd = resolution.y / uRootDp.y;                 // rendered pixels per dp
  float lod = max(0.0, log2(max(1.0, sigmaDp * ppd * 0.5)));
  vec2 sg = vec2(sigmaDp) / uRootDp;
  vec3 acc = vec3(0.0); float wsum = 0.0;
  for (int i = 0; i < 20; i++) {
    float fi = float(i) + 0.5;
    float r = sqrt(fi / 20.0) * 2.2;                    // in sigmas
    float a = fi * 2.39996323;
    vec2 off = vec2(cos(a), sin(a)) * r * sg;
    float w = exp(-0.5 * r * r);
    vec3 c = textureLod(uBackdrop, clamp(uv + off, vec2(0.002), vec2(0.998)), lod).rgb;
    acc += (uSrcSrgb > 0.5 ? srgbToLinear(c) : c) * w; wsum += w;
  }
  return acc / wsum;
}
${if ("Q_UP" in defines) (if ("Q_WOVEN" in defines) WOVEN else enlarge(gather)) else ""}void main() {
#if defined(Q_SHAFTMARCH) && (defined(Q_SHAFTS) || defined(Q_SHAFTS_LITE))
  {
    // Pass 1: the march, into the small target, to the FARTHEST depth under the texel. The beam of a nearer pixel in the same
    // texel (the edge of a thin trunk) is then a prefix of this one and can be scaled down from it (shaftAtDepth); the other way
    // round, the part of the beam behind the trunk would be missing and the background there would show through dark.
    ivec2 pc = ivec2(gl_FragCoord.xy);
    float dFar = shaftFarDepth(pc);
    o = shaftTerm((vec2(pc) + 0.5) * uShaftTexel, dFar);
    oZ = vec4(shaftZ(dFar), 0.0, 0.0, 1.0);
    return;
  }
#endif
#if defined(Q_SHAFTBLUR) && defined(Q_DEPTH)
  shaftResolve();
  return;
#endif
$main}
"""
    }

    /** The last pass, its first part: where a point of the screen looks in the picture, and the picture there. */
    private const val POST_WARP = """  vec2 d = vUv - 0.5;
  float asp = resolution.x / resolution.y;
  vec2 q = d * vec2(asp, 1.0);
  float r = length(q);
  if (warp > 0.001) {
    vec2 sway = vec2(sin(q.y * 4.2 + time * 1.1) + 0.6 * sin(q.y * 9.0 + time * 1.9 + q.x * 3.0), cos(q.x * 3.6 - time * 0.9) + 0.6 * cos(q.x * 8.0 + time * 1.6 - q.y * 2.5));
    q += sway * warp * 0.011;
    q *= 1.0 + warp * 0.025 * sin(time * 1.3);
    d = vec2(q.x / asp, q.y);
  }
  float hring = 0.0;
  if (hole.w > 0.001) {
    vec2 hq = (hole.xy - 0.5) * vec2(asp, 1.0);
    vec2 dh = q - hq;
    float rh = max(length(dh), 0.0001);
    float rs = hole.z;
    float pull = hole.w * 1.15 * rs * pow(rs / rh, 1.5);
    float tw = hole.w * 1.1 * exp(-rh / (rs * 2.6));
    vec2 dd = mat2(cos(tw), -sin(tw), sin(tw), cos(tw)) * dh;
    vec2 src = hq + dd * max(0.0, 1.0 - pull / rh);
    if (holeOwn.w > 0.0) src = mix(q, src, 1.0 - holeOwn.w * (1.0 - smoothstep(0.0, holeOwn.z, length(q - holeOwn.xy))));   // (it stays where it is: the pull would push it out of the picture)
    q = src; d = vec2(q.x / asp, q.y);
    hring = exp(-pow((rh - rs * 1.15) / (rs * 0.3), 2.0)) * hole.w;
  }
  // Lens inside the survive gate: the middle of the ring is magnified, and the effect dies out smoothly at the ring itself,
  // so nothing outside the ring moves and there is no seam.
  if (abs(gate.w) > 0.001) {   // (below 0 it draws together: the orb's own lens in a day gate swings both ways)
    vec2 gq = (gate.xy - 0.5) * vec2(asp, 1.0);
    vec2 dg = q - gq;
    vec2 pg = vec2(dg.x / max(gateSx, 0.05), dg.y) / gate.z;
    float rr2 = dot(pg, pg);
    if (rr2 < 1.0) {
      float k = 1.0 - gate.w * (1.0 - rr2) * (1.0 - rr2 * 0.35);
      q = gq + dg * k;
      d = vec2(q.x / asp, q.y);
    }
  }
  // The elastic fisheye zooms in towards the middle instead of pulling in what lies outside the picture (no edge smear).
  float lensEdge = (asp * 0.5) * (asp * 0.5) + 0.25;
  float lensK = (1.0 + lens * dot(q, q) * 1.6) / max(1.0, 1.0 + lens * lensEdge * 1.6);
  vec2 base = 0.5 + d * lensK;
  float w = 0.0; vec2 wv = vec2(0.0);
  for (int i = 0; i < RINGS; i++) {
    float a = waveT - float(i) * GAP;
    float rc = reach[i];
    float life = rc / WSPEED;
    if (waveAt.z > 0.5) { life = max(life, WBURST * 2.6); rc = life * WSPEED; }   // (time enough to grow and to be seen going on ahead)
    if (a > 0.0 && a < life) {
      float p = a / life;
      float r0 = 1.25 * 3.0 / (3.0 + p * rc);
      float th = 0.03; float in0 = smoothstep(0.0, 0.1, p); vec2 fo = q;
      if (waveAt.z > 0.001) {
        // Seen from behind the orb it is one ring all the way: it opens out of the orb, grows to its full size and goes on ahead with that. (Its middle runs straight on from the orb, so in the picture it
        // comes to the middle; it sets off gently, so that it is seen to grow, and has caught up with the wave by the time it is in the wood.)
        float full = smoothstep(0.0, WBURST, a); float z = 3.0 + p * rc * smoothstep(-0.05, WBURST * 1.7, a);
        r0 = mix(r0, mix(0.26, 1.25 * 3.0, full) / z, waveAt.z); th = mix(th, 0.014 + 0.016 * full, waveAt.z);
        in0 = mix(in0, smoothstep(0.0, 0.05, a), waveAt.z); fo = q - waveAt.xy * (waveAt.z * 3.0 / z);
      }
      float rf = length(fo);
      float e = (rf - r0) / (th + 0.11 * r0);
      float g = exp(-e * e * 0.7) * in0 * (1.0 - smoothstep(0.6, 1.0, p));
      w += g; wv += fo / max(rf, 0.001) * g;
    }
  }
  wv *= min(1.0, w) / max(w, 0.001) * wave;
  w = min(1.0, w) * wave;
  base += wv * 0.008 * vec2(1.0 / asp, 1.0);
  vec2 uv = base;
  // The Boost orb: the middle of the screen (a regular circle, BOOST_R0 screen heights across at its sharpest) stays sharp and clear, and the
  // glitch's colour split and a trace of blur come in from there to the screen's edge. Nothing is computed while the effect is off.
  float gl = glitch, bl = blur;
  if (uBoostFx > 0.001) {
    float edgeK = uBoostFx * smoothstep(0.20, 0.50, length(vec2((vUv.x - 0.5) * asp, vUv.y - 0.5)));
    gl += edgeK * 1.6; bl += edgeK * 0.14;   // the very glitch of a tree hit (the purple/green colour split below, no wave), at the edge, at ~90 % of a hit's peak (1.8)
  }
  vec3 c;
  if (bl < 0.001 && gl < 0.001) {
    c = tap(uv);
  } else {
    c = sampleBlur(uv, bl);
    if (gl >= 0.001) {
      // Colour split: a purple copy to one side, a green copy to the other, taken from the sharp picture (not the blur, which
      // used to smear the split away). Smooth offset only - no row tearing / pixel glitch.
      float gk = min(gl, 1.8);
      vec2 sp = vec2(gk * 0.022, gk * 0.004);
      vec3 pu = tap(uv + sp), gr = tap(uv - sp);
      vec3 sharp = vec3(pu.r, gr.g, pu.b);
      c = mix(c, sharp, min(gk * 0.9, 0.9));
      c += (vec3(0.55, 0.12, 0.85) * max(pu.r - c.r, 0.0) + vec3(0.1, 0.8, 0.35) * max(gr.g - c.g, 0.0)) * min(gk, 1.5) * 0.6;
    }
  }
#ifdef Q_FULL
  if (uChroma > 0.0 && blur < 0.001 && glitch < 0.001) {
    vec2 off = (uv - 0.5) * uChroma * dot(q, q) * 2.0;
    c.r = tap(uv + off).r; c.b = tap(uv - off).b;
  }
#endif
"""

    /** The end of the prepass. */
    private const val POST_PREPASS = """  // Run the expensive depth-of-field gather and volumetric ray march at scene resolution.
  if (uDofK > 0.001) c = dofGather(uv, c);
  float preDepth = texture(uDepth, uv).r;
  if (uShaftLow > 0.5) {
    vec4 s = shaftUp(uv, preDepth);
    c = c * s.a + s.rgb;
  }
#if defined(Q_SHAFTS) || defined(Q_SHAFTS_LITE)
  else if (uShaftSteps > 0.5) c = shafts(c, uv, preDepth);   // fallback: march here, as before
#endif
  o = vec4(c, 1.0);
  return;
"""

    /** The last pass, its second part: what lies over the picture, its colours, and out of linear light ([outS]). */
    private const val POST_COLOUR = """#if defined(Q_GRADE) && defined(Q_PLAIN) && defined(Q_DEPTH)
  // (no motion blur in this frame, and no depth of field, unless it is one of few looks: the beams are laid over the picture here, and the prepass falls away)
#ifdef Q_WOVEN
  if (uDofK > 0.001) c = dofGather(uv, c);
#endif
  if (uShaftLow > 0.5) { vec4 s = shaftUp(uv, texture(uDepth, uv).r); c = c * s.a + s.rgb; }
#endif
#ifdef Q_DEPTH
  if (uMotion > 0.001) {
    vec3 acc = c;
    for (int i = 1; i < 6; i++) acc += tap(uv + (0.5 - uv) * uMotion * float(i) / 5.0);
    c = acc / 6.0;
  }
#if !defined(Q_PLAIN) || !defined(Q_WOVEN)
  if (uDofK > 0.001) c = dofGather(uv, c);
#endif
#endif
  if (uSharpen > 0.001) {
    // Detail recovery at one render pixel: bark, edges and leaves gain definition. The boost is capped relative to the
    // pixel, so bright lights get no halo, and it fades out while the menu blurs the picture.
    vec2 px = 1.0 / resolution;
    vec3 around = (tap(uv + vec2(px.x, 0.0)) + tap(uv - vec2(px.x, 0.0))
                 + tap(uv + vec2(0.0, px.y)) + tap(uv - vec2(0.0, px.y))) * 0.25;
    vec3 detail = clamp(c - around, -abs(c) * 0.4 - 0.03, abs(c) * 0.4 + 0.03);
    c = max(c + detail * uSharpen * (1.0 - clamp(blur, 0.0, 1.0)), vec3(0.0));
  }
  if (uHaze > 0.001) c = mix(c, hazed(uv, uHaze), smoothstep(0.0, 0.12, uHaze));
  float vignette = 1.0 - smoothstep(0.28, 0.78, length(vUv - 0.5));
  c *= mix(uVig, 1.0, vignette);
  float cold = dot(c, vec3(0.3, 0.55, 0.15));
  c = mix(c, mix(vec3(cold), c, 0.55) * vec3(0.78, 0.95, 1.18), frost * 0.7);
  float rim = smoothstep(0.3, 0.8, length(vUv - 0.5));
  float crystal = pow(max(0.0, sin(vUv.x * 210.0 + time * 0.4) * sin(vUv.y * 190.0 - time * 0.3)), 14.0);
  c += vec3(0.55, 0.8, 1.0) * frost * (rim * 0.16 + rim * crystal * 0.5);
  c += (vec3(0.6, 0.25, 1.0) * w * 0.4 + vec3(0.85, 0.7, 1.0) * pow(w, 3.0) * 0.1) * RING_GLOW;
  c += vec3(0.78, 0.5, 1.0) * hring * 0.16;
#ifdef Q_DEPTH
  {
    float dd0 = texture(uDepth, uv).r;
    if (uAoK > 0.0) c *= mix(1.0, texture(uAO, vUv).r, uAoK * (1.0 - smoothstep(0.0, 0.3, uHaze)));
#if defined(Q_SHAFTS) || defined(Q_SHAFTS_LITE)
    if (uShaftSteps > 0.5) c = shafts(c, uv, dd0);
#endif
  }
#endif
#ifdef Q_FULL
  c += texture(uBloom, vUv).rgb * uBloomK;
#endif
  c = mix(c, c * vec3(0.88, 0.78, 1.18) + vec3(0.0, 0.015, 0.04), warp * 0.3);
  c *= 1.0 - warp * 0.1 * (0.5 + 0.5 * sin(time * 2.0));
  if (abs(hue) > 0.001) {
    vec3 k = vec3(0.57735);
    float ch = cos(hue), sh = sin(hue);
    c = max(c * ch + cross(k, c) * sh + k * dot(k, c) * (1.0 - ch), vec3(0.0));
  }
  c += vec3(0.82, 0.64, 1.0) * flash;
#ifdef Q_FULL
  c = mix(softShoulder(c), acesFit(c * uExposure), uTone);
  // Restrained film grade: preserve natural greens while giving highlights a faint warmth
  // and keeping deep forest shadows slightly cool. Applied in linear light, before sRGB output.
  float gradeLum = dot(c, vec3(0.2126, 0.7152, 0.0722));
  float shadowGrade = 1.0 - smoothstep(0.08, 0.42, gradeLum);
  float highlightGrade = smoothstep(0.55, 0.95, gradeLum);
  c *= vec3(1.0 - 0.008 * shadowGrade + 0.012 * highlightGrade,
            1.0 + 0.002 * shadowGrade + 0.004 * highlightGrade,
            1.0 + 0.012 * shadowGrade - 0.010 * highlightGrade);
  c *= 1.0 + mix(uGradeLow, uGradeHigh, smoothstep(0.05, 0.7, gradeLum));
  float gradedLum = dot(c, vec3(0.2126, 0.7152, 0.0722));
  c = max(mix(vec3(gradedLum), c, 1.075 + uGradeSat), 0.0);
  c = (c - 0.18) * 1.045 + 0.18;
#endif
  // OutputPass: linear -> sRGB. From here on the picture is gamma encoded, like the browser's compositor.
  vec3 outS = linearToSrgb(clamp(c, 0.0, 1.0));
"""

    /** The end of the pass at the scene's size: the finished picture, dithered (so that eight bits show no bands), and in the alpha how bright it is: that is what the enlarging looks at. */
    private const val POST_GRADED = """  vec2 fc = gl_FragCoord.xy + vec2(fract(time * 7.13) * 31.0, fract(time * 3.77) * 17.0);
  float dn = (ign(fc) + ign(fc + vec2(5.3, 11.7)) - 1.0) / 255.0;
#ifdef Q_WOVEN
  // (how much of this point goes its own way, for the weaving: what the scene says, and all of it where an effect moves the picture about)
  // (128 of 255: it is where the depth says; above: so much of it goes its own way; 127: a tree, which sways; below: it is a picture of one, drawn nearer than it is, by 1/1.6 of the rest)
  float mark = textureLod(uBackdrop, uv, 0.0).a, own = max(mark, 0.0) * 2.0 + smoothstep(0.35, 1.2, length((uv - vUv) * resolution)) + smoothstep(0.0, 0.4, gl);
  o = vec4(clamp(outS + dn, 0.0, 1.0), own > 0.004 ? 0.502 + 0.498 * min(own, 1.0) : 0.502 + max(mark, -0.31) * 1.6);
#else
  o = vec4(clamp(outS + dn, 0.0, 1.0), dot(outS, vec3(0.30, 0.59, 0.11)));
#endif
"""

    /** Instead of the first two: the finished picture, enlarged. */
    private const val POST_ENLARGED = """  float vignette = 1.0 - smoothstep(0.28, 0.78, length(vUv - 0.5));
  vec3 outS = enlarged(vUv);
"""

    /** The glass panels. */
    private const val POST_GLASS = """
  // CSS glass panels: backdrop-filter blur + saturate, translucent tint, 1px inset highlight, soft drop shadow.
  if (uGlassCount > 0.5) {
    vec2 dp = vUv * uRootDp;
    float vig = mix(uVig, 1.0, vignette);
    for (int i = 0; i < 2; i++) {
      if (float(i) >= uGlassCount) break;
      vec4 rc = uGlassRect[i]; vec4 pr = uGlassParam[i];
      vec2 ctr = (rc.xy + rc.zw) * 0.5; vec2 hs = (rc.zw - rc.xy) * 0.5;
      float sd = sdRoundBox(dp - ctr, hs, 10.0);
      float op = pr.w;
      if (pr.z > 0.5) {
        // box-shadow: 0 16px 70px oklch(0.12 0.01 290 / 0.35), only outside the box.
        float sds = sdRoundBox(dp - ctr + vec2(0.0, 16.0), hs, 10.0);
        float cov = 1.0 - smoothstep(-35.0, 35.0, sds);
        outS = mix(outS, vec3(0.022, 0.0207, 0.0347), 0.35 * cov * op * smoothstep(-0.5, 0.5, sd));
      }
      float inside = 1.0 - smoothstep(-0.5, 0.5, sd);
      if (inside > 0.0) {
        vec3 bl = backdrop(vUv, pr.x) * vig;
#ifdef Q_FULL
        bl = mix(softShoulder(bl), acesFit(bl * uExposure), uTone);
#endif
        vec3 bs = linearToSrgb(clamp(bl, 0.0, 1.0));
        float lum = dot(bs, vec3(0.213, 0.715, 0.072));
        bs = mix(vec3(lum), bs, pr.y);                                   // saturate()
        // One body colour for the whole surface, taken from what is on screen behind the panel (a wide blur of its surroundings, the same
        // for every pixel of the panel): the hue of the scene pulled down to a dark body. The picture shows through it, blurred, but
        // the light text on top always has the same contrast: the panel's luma is capped (about 7:1 for the text, 4.8:1 for the muted).
        vec3 mc = backdrop(ctr / uRootDp, 70.0) * vig;
#ifdef Q_FULL
        mc = mix(softShoulder(mc), acesFit(mc * uExposure), uTone);
#endif
        vec3 ms = linearToSrgb(clamp(mc, 0.0, 1.0));
        float ml = dot(ms, vec3(0.213, 0.715, 0.072));
        vec3 body = clamp(ms * (mix(0.11, 0.22, smoothstep(0.0, 0.7, ml)) / max(ml, 0.02)), 0.0, 1.0);
        bs = mix(bs, body, 0.68);
        float bodyLum = dot(bs, vec3(0.213, 0.715, 0.072));
        bs *= min(1.0, 0.25 / max(bodyLum, 1e-4));                       // readability: never brighter than this, whatever is behind
        float fromTop = (rc.w - dp.y);
        float line = smoothstep(0.5, 1.5, fromTop) * (1.0 - smoothstep(1.5, 2.5, fromTop));
        bs = mix(bs, vec3(1.0), 0.1 * line);                             // inset 0 1px 0 oklch(1 0 0 / 0.1)
        outS = mix(outS, bs, inside * op);
      }
    }
  }
"""

    /** The end of a pass on the screen. */
    private const val POST_DITHER = """  // Triangular-PDF dither, one 8-bit step: removes banding in the dark gradients.
  vec2 fc = gl_FragCoord.xy + vec2(fract(time * 7.13) * 31.0, fract(time * 3.77) * 17.0);
  float dn = (ign(fc) + ign(fc + vec2(5.3, 11.7)) - 1.0) / 255.0;
#ifdef Q_FULL
  dn += (ign(fc * 1.37 + vec2(time * 61.0, 0.0)) - 0.5) * uGrain;
#endif
  o = vec4(clamp(outS + dn, 0.0, 1.0), 1.0);
"""

    /**
     * The finished picture, [uSmall] (gl/PostFx.kt; its size and one over it in uSmallSize), enlarged to the screen (8.5.0). It was the mean of the nearest four points until then: soft, and every edge a stair. Now
     * the brightness of the twelve points round is asked which way an edge runs there, and the point is made from them along the edge rather than across it, with a sharper falloff ([uCrisp]: and a little clearer
     * than its surroundings). It never leaves what the nearest four hold by more than a little, so there are no halos. The colour is the plain mean, brought to that brightness. Where the four are alike (over half
     * of a picture: air, sky, shade) the plain mean is all there is to do. [gather]: four points in one look (OpenGL ES 3.1); without it they are fetched one by one.
     */
    private fun enlarge(gather: Boolean, woven: Boolean = false) = (if (gather) "#define GATHER\n" else "") + (if (woven) "#define BRIGHT(c) dot(c.rgb, vec3(0.30, 0.59, 0.11))\n" else "#define BRIGHT(c) c.a\n") + """uniform highp sampler2D uSmall;
uniform highp vec4 uSmallSize;
uniform float uCrisp;
mediump vec4 armOf(mediump vec4 ox, mediump vec4 oy, mediump vec2 dir, mediump vec2 len, mediump float lob) {
  mediump vec4 a = (ox * dir.x + oy * dir.y) * len.x, b = (oy * dir.x - ox * dir.y) * len.y;
  mediump vec4 d2 = min(a * a + b * b, 1.0 / lob);
  mediump vec4 w = 0.4 * d2 - 1.0, q = lob * d2 - 1.0;
  return (1.5625 * w * w - 0.5625) * (q * q);
}
mediump vec3 enlarged(highp vec2 uv) {
  highp vec2 at = uv * uSmallSize.xy - 0.5, p0 = floor(at);
  mediump vec2 f = vec2(at - p0);
  mediump vec4 c = textureLod(uSmall, uv, 0.0);
  // the nearest four: x upper left, y upper right, z lower right, w lower left (up: along v)
#ifdef GATHER
  highp vec2 mid = (p0 + 1.0) * uSmallSize.zw;
  mediump vec4 m = textureGather(uSmall, mid, 3);
#else
  ivec2 p = ivec2(p0), top = ivec2(uSmallSize.xy) - 1;
#define LUM(i, j) BRIGHT(texelFetch(uSmall, clamp(p + ivec2(i, j), ivec2(0), top), 0))
  mediump vec4 m = vec4(LUM(0, 1), LUM(1, 1), LUM(1, 0), LUM(0, 0));
#endif
  mediump float lo = min(min(m.x, m.y), min(m.z, m.w)), hi = max(max(m.x, m.y), max(m.z, m.w));
  if (hi - lo < 0.012) return c.rgb;
  // and the eight round them: s below and above (x, y below; z, w above), t left and right (x, y left; z, w right), each pair from the lower / the left one on
#ifdef GATHER
  mediump vec4 s = vec4(textureGather(uSmall, mid - vec2(0.0, uSmallSize.w), 3).wz, textureGather(uSmall, mid + vec2(0.0, uSmallSize.w), 3).xy);
  mediump vec4 t = vec4(textureGather(uSmall, mid - vec2(uSmallSize.z, 0.0), 3).wx, textureGather(uSmall, mid + vec2(uSmallSize.z, 0.0), 3).zy);
#else
  mediump vec4 s = vec4(LUM(0, -1), LUM(1, -1), LUM(0, 2), LUM(1, 2)), t = vec4(LUM(-1, 0), LUM(-1, 1), LUM(2, 0), LUM(2, 1));
#endif
  mediump vec4 near = vec4((1.0 - f.x) * f.y, f.x * f.y, f.x * (1.0 - f.y), (1.0 - f.x) * (1.0 - f.y));   // (in the order of m)
  // which way it gets brighter, and how much of an edge that is: 0 (a dot, a flat) .. 1
  mediump vec2 g = vec2(dot(vec4(m.y - t.y, t.w - m.x, t.z - m.w, m.z - t.x), near), dot(vec4(s.z - m.w, s.w - m.z, m.y - s.y, m.x - s.x), near));
  mediump float lo8 = min(lo, min(min(min(s.x, s.y), min(s.z, s.w)), min(min(t.x, t.y), min(t.z, t.w)))), hi8 = max(hi, max(max(max(s.x, s.y), max(s.z, s.w)), max(max(t.x, t.y), max(t.z, t.w))));
  g /= hi8 - lo8;
  mediump float r = dot(g, g), k = min(r * 1.32, 1.0);
  mediump vec2 dir = r < 0.0005 ? vec2(1.0, 0.0) : g * inversesqrt(r);
  mediump vec2 len = vec2(1.0 + (1.0 / max(abs(dir.x), abs(dir.y)) - 1.0) * k, 1.0 - 0.5 * k); mediump float lob = 0.5 - 0.29 * k;
  mediump vec4 wm = armOf(vec4(0.0, 1.0, 1.0, 0.0) - f.x, vec4(1.0, 1.0, 0.0, 0.0) - f.y, dir, len, lob);
  mediump vec4 ws = armOf(vec4(0.0, 1.0, 0.0, 1.0) - f.x, vec4(-1.0, -1.0, 2.0, 2.0) - f.y, dir, len, lob);
  mediump vec4 wt = armOf(vec4(-1.0, -1.0, 2.0, 2.0) - f.x, vec4(0.0, 1.0, 0.0, 1.0) - f.y, dir, len, lob);
  const mediump vec4 one = vec4(1.0);
  mediump float y = (dot(wm, m) + dot(ws, s) + dot(wt, t)) / (dot(wm, one) + dot(ws, one) + dot(wt, one));
  mediump float mean = dot(m + s + t, one) / 12.0, more = (hi - lo) * 0.12;
  y = clamp(clamp(y, lo, hi) + (y - mean) * uCrisp * (0.45 + 0.55 * k), lo - more, hi + more);   // (less where there is no edge but a pattern of dots: a tree half in the air)
  return clamp(c.rgb + (y - BRIGHT(c)), 0.0, 1.0);
}
"""

    /** Instead of the enlarging, where the picture is woven of the last ones ([weaveFs]) and has the screen's size already: a little clearer than it is, and never by more than what lies round a point. */
    private const val WOVEN = """uniform highp sampler2D uSmall;
uniform highp vec4 uSmallSize;
uniform float uCrisp;
mediump vec3 enlarged(highp vec2 uv) {
  ivec2 p = ivec2(uv * uSmallSize.xy), top = ivec2(uSmallSize.xy) - 1;
#define AT(i, j) texelFetch(uSmall, clamp(p + ivec2(i, j), ivec2(0), top), 0).rgb
  mediump vec3 c = AT(0, 0), l = AT(-1, 0), r = AT(1, 0), d = AT(0, -1), u = AT(0, 1), lo = min(c, min(min(l, r), min(d, u))), hi = max(c, max(max(l, r), max(d, u)));
  mediump vec3 more = (c * 4.0 - l - r - d - u) * 0.25 * uCrisp, room = (hi - lo) * 0.10 + 0.004;
  return clamp(c + more, max(lo - room, 0.0), min(hi + room, 1.0));
}
"""

    /**
     * The picture is woven of the last ones (8.9.0, gl/PostFx.kt, gl/Weaver.kt). Each frame is drawn small, with its points a little beside the places they had in the frame before; what they show is laid onto the
     * picture so far, which is carried along with everything in it (by how far off it is, and how the eye has moved). So after some frames there is a point for every point of the screen, though none of them drew more
     * than a part of them: edges and leaves as fine as if all of it had been drawn.
     *  - [uSmall]: this frame, finished; its alpha: how much of a point goes its own way (sparks, snow, the orbs: what is not where the depth says). There this frame alone is shown.
     *  - What was not to be seen before (behind a stem, beyond the picture's edge) has no picture so far: this frame alone as well, and then it is quickly made up for (the alpha of the woven picture: how many went into it).
     *  - What comes out of the past is kept within what this frame shows round the point, so nothing trails behind.
     */
    /**
     * The first half, at the frame's own size: where was each point in the last picture, may what was there be laid under it, and what range of colours is there round it? All of that changes little between two points,
     * so it is asked once for each point that was drawn, not for each of the screen (which are three to twelve times as many).
     */
    fun wayVs(gather: Boolean) = (if (gather) POST_VS_31 else POST_VS).replace("out vec2 vUv;", "out vec2 vUv; out vec4 vAgain, vBack; uniform mat4 uAgain, uBack; uniform vec4 uSmallSize, uAt;")
        .replace("vUv = c;", "vUv = c - uAt.xy * uSmallSize.zw;").replace("gl_Position =", "vec4 at = vec4(vUv * 2.0 - 1.0, 0.0, 1.0); vAgain = uAgain * at; vBack = uBack * at; gl_Position =")
    fun wayFs(gather: Boolean) = """#version ${if (gather) "310" else "300"} es
precision highp float; precision highp int; precision highp sampler2D;
in vec2 vUv; in vec4 vAgain, vBack;        // (where this point lies on the screen: beside its place in the frame)
uniform mediump sampler2D uSmall; uniform sampler2D uDepth, uWas;   // this frame; how far off things are, and were in the last frame
uniform vec4 uSmallSize, uSize, uAt;    // this frame's points (and one over them), and the woven picture's; how far this frame's points lie beside their places, and the last one's (in points of a frame)
uniform mat4 uAgain;                    // from where a thing is in this picture to where it was in the last one
uniform mediump vec4 uTune;             // how narrow a point's reach is; how much the past weighs, at rest and in motion; how far it may lie from what is there now
uniform mat4 uBack, uThen; uniform vec4 uWind; uniform vec3 uEye;   // (the trees sway: from the picture to a place, seen from the eye, and from there into the last picture; the wind's time, and how far it moves a top in a frame; where the eye is, y: over the ground)
uniform vec4 uNF; uniform float uOldOn;                             // (uNF.z: is it known how far off things were in the last frame; w less the depth goes with one over the distance)
layout(location = 0) out vec4 oWay;           // how far away it was then; how much the past weighs here; how much of the point goes its own way
layout(location = 1) out mediump vec4 oRange; // the mean of the colours round it, and how far from it the past may lie (0: all alike here)
void main() {
  ivec2 p = ivec2(gl_FragCoord.xy), top = ivec2(uSmallSize.xy) - 1, a = max(p - 1, ivec2(0)), b = min(p + 1, top);
  mediump vec4 s0 = texelFetch(uSmall, p, 0), s1 = texelFetch(uSmall, ivec2(a.x, p.y), 0), s2 = texelFetch(uSmall, ivec2(b.x, p.y), 0), s3 = texelFetch(uSmall, ivec2(p.x, a.y), 0), s4 = texelFetch(uSmall, ivec2(p.x, b.y), 0);
  mediump vec4 lo = min(min(min(s1, s2), min(s3, s4)), s0), hi = max(max(max(s1, s2), max(s3, s4)), s0);
  // How far off is it? On a surface: this point. At the edge of a thing (it does not go on evenly from one point to the next): the nearest one round it, so an edge goes with what it is the edge of.
  float d = texelFetch(uDepth, p, 0).r; vec4 r = vec4(texelFetch(uDepth, ivec2(a.x, p.y), 0).r, texelFetch(uDepth, ivec2(b.x, p.y), 0).r, texelFetch(uDepth, ivec2(p.x, a.y), 0).r, texelFetch(uDepth, ivec2(p.x, b.y), 0).r);
  mediump float mark = s0.a;
  if (max(abs(r.x + r.y - 2.0 * d), abs(r.z + r.w - 2.0 * d)) > (uNF.w - d) * 0.12) { if (r.x < d) { d = r.x; mark = s1.a; } if (r.y < d) { d = r.y; mark = s2.a; } if (r.z < d) { d = r.z; mark = s3.a; } if (r.w < d) { d = r.w; mark = s4.a; } }
  bool sky = d > 0.99999; float near = uNF.w - (uNF.w - d) * (1.0 - max(0.498 - mark, 0.0) * 0.625);   // (a picture of a tree is drawn nearer than it is)
  // Where was this in the last picture? (The sky is endlessly far off: nothing but the eye's turning moves it.)
  float deepness = sky ? (uNF.y + uNF.x) / (uNF.y - uNF.x) : near * 2.0 - 1.0; vec4 q = vAgain + uAgain[2] * deepness;
  if (mark < 0.5 && uWind.y > 0.0) {   // a tree: so far has the wind moved it since then (WIND_FN)
    vec4 at4 = vBack + uBack[2] * deepness; vec3 at3 = at4.xyz / at4.w; float high = at3.y + uEye.y;
    if (high > 1.5) { float ph = uWind.x + (at3.x + uEye.x) * 0.21 + (at3.z + uEye.z) * 0.17; vec2 blown = vec2(0.82, 0.57) * (uWind.y * smoothstep(1.5, 15.0, high) * (1.25 * cos(ph) + 1.4375 * cos(ph * 2.3 + 1.7)) * at4.w); q -= uThen[0] * blown.x + uThen[2] * blown.y; }
  }
  vec2 was = q.xy / q.w * 0.5 + 0.5; mediump float ok = uOldOn, hid = 0.0;
  mediump float go = min(length((was - vUv) * uSize.xy), 64.0);
  if (q.w <= 0.0 || was.x <= 0.0 || was.y <= 0.0 || was.x >= 1.0 || was.y >= 1.0) ok = 0.0;
  else if (uNF.z > 0.5) {   // Did something else stand before it? Then the last picture knows nothing of it. Where only something close by did, it knows little.
    float gone = uNF.w * uNF.x / (uNF.w - d) * q.w * 0.90 - 0.10, lim = sky ? 0.99999 : uNF.w - uNF.w * uNF.x / max(gone, 1e-3); vec2 z = was * uSmallSize.xy + uAt.zw - 0.5, zb = floor(z); mediump vec2 h = z - zb;
${if (gather) "    vec4 old = textureGather(uWas, (zb + 1.0) * uSmallSize.zw);" else "    ivec2 za = clamp(ivec2(zb), ivec2(0), top), zc = min(za + 1, top); vec4 old = vec4(texelFetch(uWas, ivec2(za.x, zc.y), 0).r, texelFetch(uWas, zc, 0).r, texelFetch(uWas, ivec2(zc.x, za.y), 0).r, texelFetch(uWas, za, 0).r);"}
    mediump vec4 before = vec4(lessThan(old, vec4(lim))); mediump float much = mix(mix(before.w, before.z, h.x), mix(before.x, before.y, h.x), h.y);
    if (much > 0.5) ok = 0.0; else if (much > 0.0 && go > 1.0) hid = 1.0;
  }
  // (The faster it goes, the less the past weighs: it has not been as exactly there.)
  mediump float run = clamp(go * 0.27 - 0.07, 0.0, 1.0);
  oWay = vec4(was - vUv, hid > 0.5 ? 1.0 : mix(uTune.y, uTune.z, run), max(1.0 - ok, max(hi.a - 0.504, 0.0) * 2.016)); if (q.w <= 0.0) oWay.xy = vec2(0.0);
  mediump vec3 span = hi.rgb - lo.rgb, v1 = s1.rgb - s0.rgb, v2 = s2.rgb - s0.rgb, v3 = s3.rgb - s0.rgb, v4 = s4.rgb - s0.rgb, mean = (v1 + v2 + v3 + v4) * 0.2, wide = sqrt(max((v1 * v1 + v2 * v2 + v3 * v3 + v4 * v4) * 0.2 - mean * mean, 0.0));
  // (air, sky, shade: nothing there that the last pictures could make finer, and that is a good part of a picture)
  oRange = vec4(s0.rgb + mean, max(span.r, max(span.g, span.b)) < 0.0125 ? 0.0 : (max(wide.r, max(wide.g, wide.b))) * uTune.w * mix(3.2, 1.0 - 0.5 * hid, run) * 2.0 + 0.012);
}
"""
    /** The other half, for every point of the woven picture. */
    const val WEAVE_FS = """#version 300 es
precision highp float; precision highp int; precision mediump sampler2D;
in vec2 vUv;
uniform sampler2D uSmall, uOld, uRange; uniform highp sampler2D uWay;   // this frame; the picture woven so far; what the first half found
uniform vec4 uSmallSize, uSize, uAt;
uniform vec4 uOwn, uOwnWas;             // his own orb: its middle, how wide (in heights of the picture; 0: there is none); where it was, and how much larger
uniform mediump vec4 uTune;
out mediump vec4 o;
#define BEND 0.65
void main() {
  vec2 at = vUv * uSmallSize.xy + uAt.xy, uv = at * uSmallSize.zw; mediump vec4 range = textureLod(uRange, uv, 0.0);
  if (range.a < 0.004) { o = vec4(textureLod(uSmall, uv, 0.0).rgb, 1.0); return; }
  vec4 way = textureLod(uWay, uv, 0.0); vec2 e = (vUv - uOwn.xy) * vec2(uSize.x * uSize.w, 1.0);
  if (dot(e, e) < uOwn.z * uOwn.z) way = vec4(uOwnWas.xy + (vUv - uOwn.xy) * uOwnWas.z - vUv, uTune.y, min(way.w, uOwn.w));
  // This frame: one look, between its points but close to the nearest of them. (The faster it goes the wider a point reaches; and where there is nothing but this frame its stairs are drawn a little wider.)
  mediump float alone = way.w, point = mix(mix(4.0, uTune.x, clamp((way.z - uTune.z) / (uTune.y - uTune.z), 0.0, 1.0)), 2.6, alone);
  vec2 p = floor(at) + 0.5; mediump vec2 f = at - p, n = abs(f), k = exp2(-1.4427 * point * (1.0 - 2.0 * n)), w = exp2(-1.4427 * point * n * n) * (1.0 + k);
  mediump vec3 c = textureLod(uSmall, (p + sign(f) * (k / (1.0 + k))) * uSmallSize.zw, 0.0).rgb; if (alone > 0.98) { o = vec4(c, 0.0); return; }
  // The picture so far between its points, as clear as it is (Catmull and Rom's curve, in five looks; a little clearer than theirs: what is carried along from picture to picture gets softer each time).
  vec2 s = (vUv + way.xy) * uSize.xy, t = floor(s - 0.5) + 0.5; mediump vec2 r = s - t, i = 1.0 - r;
  mediump vec2 A = -BEND * r * i * i, D = -BEND * r * r * i, C = r * (BEND + r * (3.0 - 2.0 * BEND + (BEND - 2.0) * r)), M = 1.0 - A - D;
  vec2 q0 = (t - 1.0) * uSize.zw, q1 = (t + C / M) * uSize.zw, q3 = (t + 2.0) * uSize.zw; mediump float k0 = M.x * M.y, k1 = M.x * A.y, k2 = A.x * M.y, k3 = D.x * M.y, k4 = M.x * D.y;
  mediump vec4 mid = textureLod(uOld, q1, 0.0); mediump vec3 h = (mid.rgb * k0 + textureLod(uOld, vec2(q1.x, q0.y), 0.0).rgb * k1 + textureLod(uOld, vec2(q0.x, q1.y), 0.0).rgb * k2 + textureLod(uOld, vec2(q3.x, q1.y), 0.0).rgb * k3 + textureLod(uOld, vec2(q1.x, q3.y), 0.0).rgb * k4) / (k0 + k1 + k2 + k3 + k4);
  // It is kept within what this frame shows round the point.
  mediump float wide = range.a * 0.5; h = clamp(h, range.rgb - wide, range.rgb + wide);
  mediump float all = w.x * w.y; o = vec4(clamp(mix(h, c, max(alone, all / (all + mix(1.0, way.z, mid.a)))), 0.0, 1.0), min(mid.a + 0.34, 1.0) * (1.0 - alone));
}
"""

    /** The enlarging alone, with no glass over it: the last thing a run draws. The noise is that of the whole program (one share of it for the dither and the grain together). */
    fun upFs(gather: Boolean, woven: Boolean = false) = """#version ${if (gather) "310" else "300"} es
precision highp float;
in vec2 vUv;
uniform float time, uGrain;
out vec4 o;
${if (woven) WOVEN else enlarge(gather)}float ign(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
void main() {
  vec2 fc = gl_FragCoord.xy + vec2(fract(time * 7.13) * 31.0, fract(time * 3.77) * 17.0);
  float dn = (ign(fc) + ign(fc + vec2(5.3, 11.7)) - 1.0) * (1.0 / 255.0 + uGrain * 0.32);
  o = vec4(enlarged(vUv) + dn, 1.0);
}
"""

    /** The old picture over the new one, [uK] of it (gl/Dissolve.kt). */
    const val OVER_FS = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uWas;
uniform float uK;
out vec4 o;
void main() { o = vec4(texture(uWas, vUv).rgb, uK); }
"""

    /** Half-resolution screen-space ambient occlusion from the resolved depth. */
    const val SSAO_FS = """#version 300 es
precision highp float;
precision highp sampler2D;
in vec2 vUv;
uniform sampler2D uDepth;
uniform mat4 uProj;
uniform vec2 uNF, uTanAspect, uTexel;
uniform float uRadius;
out vec4 o;
// Interleaved gradient noise: smooth and nearly invisible, fine for the +-1/255 final dither and the grain.
float ign(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
// Per-pixel noise for the taps that AO, depth of field and the light shafts rotate: a plain 4x4 Bayer matrix. It is
// ordered, so it has no random part and no low-frequency clumps (a random shift per tile made visible grain), and all its
// energy sits at 4 px or finer, far from the long diagonal lattice of ign() that the lens warp bent into curved lines.
int bayer2(int x, int y) { return (2 * x) ^ (3 * y); }
float hpn(vec2 p) {
  ivec2 q = ivec2(floor(p));
  int cx = q.x & 3; int cy = q.y & 3;
  float b = float(4 * bayer2(cx & 1, cy & 1) + bayer2((cx >> 1) & 1, (cy >> 1) & 1));
  return (b + 0.5) / 16.0;
}
float linZ(float d) { float z = d * 2.0 - 1.0; return 2.0 * uNF.x * uNF.y / ((uNF.y + uNF.x) - z * (uNF.y - uNF.x)); }
vec3 vpos(vec2 uv) { float z = linZ(texture(uDepth, uv).r); return vec3((uv * 2.0 - 1.0) * uTanAspect * z, -z); }
void main() {
  vec3 p = vpos(vUv);
  if (-p.z > 70.0) { o = vec4(1.0); return; }
  vec3 px = vpos(vUv + vec2(uTexel.x, 0.0)), nx = vpos(vUv - vec2(uTexel.x, 0.0));
  vec3 py = vpos(vUv + vec2(0.0, uTexel.y)), ny = vpos(vUv - vec2(0.0, uTexel.y));
  vec3 dx = abs(px.z - p.z) < abs(nx.z - p.z) ? px - p : p - nx;
  vec3 dy = abs(py.z - p.z) < abs(ny.z - p.z) ? py - p : p - ny;
  vec3 n = normalize(cross(dx, dy));
  if (dot(n, -p) < 0.0) n = -n;
  vec3 tn = normalize(abs(n.x) > 0.9 ? cross(n, vec3(0.0, 1.0, 0.0)) : cross(n, vec3(1.0, 0.0, 0.0)));
  vec3 bn = cross(n, tn);
  float ang = hpn(gl_FragCoord.xy) * 6.2831853;
  float occ = 0.0;
  for (int i = 0; i < SSAO_N; i++) {
    float fi = (float(i) + 0.5) / float(SSAO_N);
    float a = ang + float(i) * 2.399963;
    float zz = fi; float rr = sqrt(1.0 - zz * zz);
    vec3 d = tn * (cos(a) * rr) + bn * (sin(a) * rr) + n * zz;
    // Even radial spacing avoids clustering taps into narrow concentric bands.
    // Same 8 samples and texture-fetch count; removes the extra radial multiply.
    vec3 sp = p + d * (uRadius * mix(0.2, 1.0, fi));
    vec4 pp = uProj * vec4(sp, 1.0);
    vec2 suv = pp.xy / pp.w * 0.5 + 0.5;
    float sd = vpos(suv).z;
    float range = smoothstep(0.0, 1.0, uRadius / max(abs(p.z - sd), 1e-3));
    float hit = sd >= sp.z + 0.025 ? 1.0 : 0.0;
    // Bias the kernel toward short distances: roots, stones and ground contacts get
    // a readable local crease, while broad distant forms remain softly lit.
    occ += hit * range * mix(1.18, 0.78, fi);
  }
  float ao = 1.0 - occ / float(SSAO_N);
  // Surfaces seen at a grazing angle (flat canopy undersides, the ground far away) have a noisy depth-derived normal:
  // the hemisphere then flips from row to row and prints horizontal stripes. Fade the occlusion out there.
  float facing = abs(dot(n, normalize(-p)));
  ao = mix(1.0, ao, smoothstep(0.1, 0.35, facing));
  o = vec4(vec3(pow(clamp(ao, 0.0, 1.0), 1.78)), 1.0);
}
"""

    /** Depth-aware blur of the raw occlusion. */
    const val AO_BLUR_FS = """#version 300 es
precision highp float;
precision highp sampler2D;
in vec2 vUv;
uniform sampler2D uAoIn, uDepth;
uniform vec2 uTexel;
out vec4 o;
void main() {
  float d0 = texture(uDepth, vUv).r;
  float sum = 0.0, ws = 0.0;
  for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
    vec2 uv = vUv + vec2(float(i), float(j)) * uTexel;
    // Compare depths relatively (1 - d is proportional to 1/z). The old fixed threshold on the non-linear depth blurred
    // only along rows wherever the depth changes from row to row (canopy undersides, the ground at a grazing angle),
    // so the row-to-row noise of the occlusion survived as horizontal stripes. Now such surfaces blur in every direction
    // and only real depth edges stop the blur.
    float di = texture(uDepth, uv).r;
    float w = exp(-abs(log(max(1.0 - di, 1e-6) / max(1.0 - d0, 1e-6))) * 12.0);
    sum += texture(uAoIn, uv).r * w; ws += w;
  }
  o = vec4(vec3(sum / max(ws, 1e-4)), 1.0);
}
"""

    /** Bloom downsample (first level also thresholds with a soft knee and a Karis average). */
    const val BLOOM_DOWN_FS = """#version 300 es
precision highp float;
precision highp sampler2D;
in vec2 vUv;
uniform sampler2D uSrc;
uniform vec2 uTexel;
uniform float uPre, uThreshold;
out vec4 o;
vec3 s(vec2 uv) { return textureLod(uSrc, uv, 0.0).rgb; }
void main() {
  vec2 t = uTexel;
  vec3 a = s(vUv + t * vec2(-1.0, -1.0)), b = s(vUv + t * vec2(1.0, -1.0));
  vec3 c = s(vUv + t * vec2(-1.0, 1.0)), d = s(vUv + t * vec2(1.0, 1.0));
  vec3 r;
  if (uPre > 0.5) {
    float wa = 1.0 / (1.0 + dot(a, vec3(0.3, 0.55, 0.15))), wb = 1.0 / (1.0 + dot(b, vec3(0.3, 0.55, 0.15)));
    float wc = 1.0 / (1.0 + dot(c, vec3(0.3, 0.55, 0.15))), wd = 1.0 / (1.0 + dot(d, vec3(0.3, 0.55, 0.15)));
    r = (a * wa + b * wb + c * wc + d * wd) / (wa + wb + wc + wd);
    float br = max(r.r, max(r.g, r.b));
    float knee = uThreshold * 0.5;
    float soft = clamp(br - uThreshold + knee, 0.0, 2.0 * knee);
    soft = soft * soft / (4.0 * knee + 1e-4);
    r *= max(soft, br - uThreshold) / max(br, 1e-4);
  } else {
    r = (a + b + c + d + s(vUv) * 4.0) / 8.0;
  }
  o = vec4(min(r, vec3(60000.0)), 1.0);
}
"""

    /** Bloom upsample: 9-tap tent, added onto the next larger level. */
    const val BLOOM_UP_FS = """#version 300 es
precision highp float;
precision highp sampler2D;
in vec2 vUv;
uniform sampler2D uSrc;
uniform vec2 uTexel;
out vec4 o;
vec3 s(vec2 uv) { return textureLod(uSrc, uv, 0.0).rgb; }
void main() {
  vec2 t = uTexel;
  vec3 r = s(vUv) * 4.0
    + (s(vUv + vec2(t.x, 0.0)) + s(vUv - vec2(t.x, 0.0)) + s(vUv + vec2(0.0, t.y)) + s(vUv - vec2(0.0, t.y))) * 2.0
    + s(vUv + t) + s(vUv - t) + s(vUv + vec2(t.x, -t.y)) + s(vUv + vec2(-t.x, t.y));
  o = vec4(r / 16.0 * 0.72, 1.0);
}
"""
}
