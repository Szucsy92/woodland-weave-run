/*
 * Woodland Weave Run - gl/CourseShaders.kt
 * The Visual Environment System's shaders: the ground and the solids share ONE material (so rock runs on from a hillside into a cave's vault without a seam),
 * the sky, the water and the falls, the glass, the marks on the way, the crystals and the far trees. The ground's height comes from the baked grid
 * itself ([com.woodlandweave.run.world.Terrain]) as a texture, texel by texel: there is no height formula in any shader.
 */
package com.woodlandweave.run.gl

object CourseShaders {
    /**
     * A passage of Infinity (world/Infinity.kt): how much of the land on its other side there is at a place (0..1). It hangs on the PLACE, not on where the eye is: every crystal and every stone keeps its colour
     * while one rides by. uPass: the passage's middle (x, z) and the way out of this land (all 0: there is none near). The same sum on the CPU: CourseRenderer.passed.
     */
    private const val PASS = """
uniform highp vec4 uPass;
float passed(vec2 w) { if (dot(uPass.zw, uPass.zw) < 0.5) return 0.0; vec2 d = w - uPass.xy; return smoothstep(-70.0, 70.0, dot(d, uPass.zw)) * (1.0 - smoothstep(118.0, 150.0, length(d))); }
"""
    /**
     * The veins of light in a cave's rock, looked for from three sides (w3: how much of each), so none is drawn out into streaks; and never thinner than the picture can show, so none glitters as one goes by.
     * x: the vein itself, y: its soft glow.
     */
    /** The photograph of the snow (8.7.0): soft drifts and their grain. How light it is at a place; [n] leans as it does there. The slopes are taken outside, where every point goes. */
    const val SNOW = """uniform sampler2D uSnowT; uniform float uSnowK;
float snowAt(vec2 p, vec2 gx, vec2 gy, float much, float near, inout vec3 n) {
  vec3 a = textureGrad(uSnowT, p * 0.17, gx * 0.17, gy * 0.17).rgb, b = textureGrad(uSnowT, p.yx * 0.047 + 0.31, gx.yx * 0.047, gy.yx * 0.047).rgb;
  n = normalize(n + vec3(a.r - 0.5, 0.0, a.g - 0.5) * (much * (0.25 + 1.0 * near)) + vec3(b.g - 0.5, 0.0, b.r - 0.5) * (much * 0.65)); return 0.68 + 0.42 * a.b + 0.22 * b.b;
}
"""
    const val VEINS = """
vec2 veins(sampler2D t, vec3 w, vec3 w3, float l) {
  vec3 p = w * 0.021; float q = texture(t, p.zy, 1.5).b * w3.x + texture(t, p.xz + 0.31, 1.5).b * w3.y + texture(t, p.xy + 0.67, 1.5).b * w3.z + (l - 0.5) * 0.04;
  float f = min(fwidth(q), 0.2), a = abs(q - 0.50); return vec2((1.0 - smoothstep(0.002, 0.013 + 1.5 * f, a)) * 0.013 / (0.013 + f), 1.0 - smoothstep(0.0, 0.11, a));
}
"""
    /** The ground's vertices: a chunk of the grid per instance, its heights fetched from the grid. A skirt hangs from its edges, so neighbours of another detail never gape. */
    const val CHUNK_HEAD = """#version 300 es
precision highp float; precision highp sampler2D;
layout(location=0) in vec3 aNode;    // steps along x, along z; 1 on the skirt
layout(location=1) in vec4 iChunk;   // the chunk's first node (x, z), how many nodes a step takes, 0
uniform mat4 uVP;
uniform sampler2D uHeight; uniform sampler2D uLook;
uniform vec4 uGrid;                  // where node (0, 0) is, the step (m), 0
uniform vec2 uNodes;                 // how many nodes there are
float hAt(ivec2 p) { return texelFetch(uHeight, clamp(p, ivec2(0), ivec2(uNodes) - 1), 0).r; }
"""
    val TERRAIN_VS = CHUNK_HEAD + """
${Light.HILL_VS}${PASS}centroid out float vHill; centroid out float vPass;
centroid out vec3 vN; centroid out vec3 vW; centroid out vec4 vLook; centroid out float vAlong;
void main() {
  ivec2 p = ivec2(iChunk.xy + aNode.xy * iChunk.z + 0.5); int d = int(iChunk.z);
  float h = hAt(p);
  vN = normalize(vec3(hAt(p - ivec2(d, 0)) - hAt(p + ivec2(d, 0)), 2.0 * uGrid.z * iChunk.z, hAt(p - ivec2(0, d)) - hAt(p + ivec2(0, d))));
  vW = vec3(uGrid.x + float(p.x) * uGrid.z, h - aNode.z * 4.0 * iChunk.z, uGrid.y + float(p.y) * uGrid.z);
  vLook = texelFetch(uLook, clamp(p, ivec2(0), ivec2(uNodes) - 1), 0); vLook.x *= 2.0; vAlong = 0.0;
  vHill = hillAt(vec3(vW.x, h, vW.z)); vPass = passed(vW.xz);
  gl_Position = uVP * vec4(vW, 1.0);
}
"""
    /**
     * How much of the air between the eye and a place is a cave's dark one. Walked from the place towards the eye: as soon as the way comes out into the open (a mouth, an opening of the
     * roof) all that is nearer counts as day, so a piece of cave behind an opening lies in the day's fog like everything round it and is no dark frame that floats in it.
     */
    private const val CAVE_AIR = """
uniform highp vec3 uCam; uniform highp float uFogNear, uFogFar;
float mistV(float r) { float f = smoothstep(uFogNear, uFogFar, r); return f * (0.55 + 0.45 * f); }
float caveAir(vec3 w, float dark) {
  float run = smoothstep(0.05, 0.75, dark); if (run < 0.004) return 0.0;
  float r = distance(w, uCam), all = mistV(r); if (all < 0.004) return run;
  float last = all, part = 0.0;
  for (int i = 1; i <= 8; i++) {
    float t = 1.0 - float(i) / 8.0, m = mistV(r * t); part += run * (last - m); last = m;
    vec2 g = (mix(uCam.xz, w.xz, t) - uGrid.xy) / uGrid.z; ivec2 q = clamp(ivec2(g), ivec2(0), ivec2(uNodes) - 2); vec2 f = clamp(g - vec2(q), 0.0, 1.0);
    float a = mix(mix(texelFetch(uLook, q, 0).a, texelFetch(uLook, q + ivec2(1, 0), 0).a, f.x), mix(texelFetch(uLook, q + ivec2(0, 1), 0).a, texelFetch(uLook, q + 1, 0).a, f.x), f.y);
    run = min(run, smoothstep(0.05, 0.60, a + 0.10));
  }
  return part / all;
}
"""
    /** The wilds' ground for the same lit shader with its WILD part: what lies there comes along (WildPatch: the shares of two lands, snow, darkness). */
    val WILD_VS = CHUNK_HEAD + CAVE_AIR + """
out vec3 vN; out vec3 vW; out vec2 vUv; out float vLY; out vec4 vWild; out float vCaveAir;
${Light.HILL_VS}out float vHill;
void main() {
  ivec2 p = ivec2(iChunk.xy + aNode.xy * iChunk.z + 0.5); int d = int(iChunk.z);
  vN = normalize(vec3(hAt(p - ivec2(d, 0)) - hAt(p + ivec2(d, 0)), 2.0 * uGrid.z * iChunk.z, hAt(p - ivec2(0, d)) - hAt(p + ivec2(0, d))));
  vW = vec3(uGrid.x + float(p.x) * uGrid.z, hAt(p) - aNode.z * 4.0 * iChunk.z, uGrid.y + float(p.y) * uGrid.z);
  vUv = vW.xz / 4.5; vLY = 0.0; vWild = texelFetch(uLook, clamp(p, ivec2(0), ivec2(uNodes) - 1), 0); vCaveAir = caveAir(vW, vWild.a); vHill = hillAt(vec3(vW.x, hAt(p), vW.z));
  gl_Position = uVP * vec4(vW, 1.0);
}
"""
    /** A cave's vault or the hill's surface over it, for the same shader: the lands under it from the ground's grid, the darkness its own. */
    const val WILD_SOLID_VS = """#version 300 es
precision highp float; precision highp sampler2D;
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNor;
layout(location=2) in vec3 aData;
uniform mat4 uVP; uniform vec3 uShift; uniform sampler2D uLook, uHeight; uniform highp float uHot; uniform vec4 uGrid; uniform vec2 uNodes;
$CAVE_AIR
out vec3 vN; out vec3 vW; out vec2 vUv; out float vLY; out vec4 vWild; out float vCaveAir;
${Light.HILL_VS}out float vHill;
void main() {
  vW = aPos + uShift; vN = aNor; vHill = hillAt(vW); vUv = vW.xz / 4.5; vLY = 0.0;
  vWild = texelFetch(uLook, clamp(ivec2((vW.xz - uGrid.xy) / uGrid.z + 0.5), ivec2(0), ivec2(uNodes) - 1), 0); vWild.a = min(aData.z, vWild.a + 0.15);   // (what hangs near a mouth is no darker than the mouth)
  if (uHot > 0.5) vWild.b *= exp(-max(vW.y - texelFetch(uHeight, clamp(ivec2((vW.xz - uGrid.xy) / uGrid.z + 0.5), ivec2(0), ivec2(uNodes) - 1), 0).r - 1.0, 0.0) / 9.0);   // (the lava warms the wall at its foot, not the roof)
  vCaveAir = caveAir(vW, vWild.a);
  gl_Position = uVP * vec4(vW, 1.0);
}
"""
    val SOLID_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNor;
layout(location=2) in vec3 aData;   // across the way (1 = its edge), along it (m), how dark
uniform mat4 uVP; uniform float uFire; uniform highp sampler2D uLook, uHeight; uniform vec4 uGrid; uniform vec2 uNodes;
${Light.HILL_VS}${PASS}centroid out float vHill; centroid out float vPass;
centroid out vec3 vN; centroid out vec3 vW; centroid out vec4 vLook; centroid out float vAlong;
void main() {
  vN = aNor; vW = aPos; vLook = vec4(aData.x, aData.z, 1.0 - smoothstep(0.55, 1.25, aData.x), 0.35); vAlong = aData.y;
  vHill = hillAt(aPos); vPass = passed(aPos.xz);
  if (uFire > 0.5) { ivec2 q = clamp(ivec2((aPos.xz - uGrid.xy) / uGrid.z + 0.5), ivec2(0), ivec2(uNodes) - 1); vLook.w = texelFetch(uLook, q, 0).a * exp(-max(aPos.y - texelFetch(uHeight, q, 0).r - 4.0, 0.0) / 24.0); }   // (how warm it is over the ground there)
  gl_Position = uVP * vec4(aPos, 1.0);
}
"""

    /** What every course shader shares: the light, the air. */
    private const val COMMON = """
${Light.POINT}uniform vec3 uCam, uFog, uSky, uGroundC, uMoonDir, uMoon, uLampPos, uLampCol;
uniform float uHemi, uLampI, uTime, uEncode, uLights;
uniform vec4 uWater;      // a lake: middle x, z, radius, level (radius 0: none)
vec3 linearToSrgb(vec3 c) { c = max(c, vec3(0.0)); return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), c)); }
${Light.AIR}
// How far (m) the look from the eye to w goes through the lake. (A pipe's inside is dry, but what is behind its glass is not.)
float wetWay(vec3 w) {
  if (uWater.z <= 0.0) return 0.0;
  float a = uWater.w - uCam.y, b = uWater.w - w.y;               // over 0: under the surface
  if (a <= 0.0 && b <= 0.0) return 0.0;
  if (min(distance(w.xz, uWater.xy), distance(uCam.xz, uWater.xy)) > uWater.z) return 0.0;
  float part = a > 0.0 && b > 0.0 ? 1.0 : max(a, b) / (abs(a) + abs(b));
  return min(distance(w, uCam) * part, 240.0);
}
vec3 lakeCol() { return (vec3(0.006, 0.105, 0.135) + uSky * vec3(0.02, 0.10, 0.10)) * (0.16 + uHemi * 0.80); }
// The air over it (gl/Light.kt); under a lake it is the water. In a cave (dark: how deep in one the place is) it is the rock's, dark and near; only there: what one sees of the
// outside from in there lies in the outside's own air and light. uCave: how deep the eye is in one, uDeep: the colour of that air (a: where it closes).
uniform float uCave; uniform vec4 uDeep;
vec3 air(vec3 col, vec3 w, float dark) {
  vec3 d = w - uCam; float r = length(d); float f = mist(r);
  if (dark > 0.004) { float q = smoothstep(min(26.0, uFogNear), uDeep.a, r); col = mix(col, uDeep.rgb, q * (0.55 + 0.45 * q) * dark); f *= 1.0 - dark * uCave;
    col += uFog * (0.09 * dark * (1.0 - dark) * uCave * smoothstep(4.0, 46.0, r)); }   // (the day's haze in a mouth, seen from the dark)
  if (f > 0.004) col = mix(col, behind(d / max(r, 1e-3)), f);
  float k = 1.0 - exp(-wetWay(w) * 0.024);
  col = mix(col, lakeCol(), k);
  return col;
}
vec3 air(vec3 col, vec3 w) { return air(col, w, 0.0); }
vec3 dry(vec3 col, vec3 w) { return mix(col, uFog, mist(distance(w, uCam))); }
vec4 show(vec3 col, float a) { return vec4(uEncode > 0.5 ? linearToSrgb(clamp(col, 0.0, 1.0)) : clamp(col, vec3(0.0), vec3(200.0)), a); }
"""

    /**
     * The cave comes apart and is put together again (sim/StageGlitch.kt). uMorph: how far the colours are shifted, how far it is apart, the time. The blocks are cut out of space itself, by the side a place
     * faces, so they are the same in both worlds; the farther ones go first and come last. Of a block: gone (0/1), its turn of the hue, how far it has slid, its rim, and the light of the lattice that is left.
     */
    private const val MORPH = """
uniform vec4 uMorph;
float mGone, mHue, mRim, mGoing; vec3 mOff, mVoid;
float mHash(vec3 p) { p = fract(p * vec3(0.1031, 0.1030, 0.0973)); p += dot(p, p.yzx + 33.33); return fract((p.x + p.y) * p.z); }
vec3 mTurn(vec3 c, float a) { float s = sin(a), k = cos(a); vec3 e = vec3(0.57735); return max(c * k + cross(e, c) * s + e * dot(e, c) * (1.0 - k), vec3(0.0)); }
void morph(vec3 w, vec3 g, float dist, vec3 glowA, vec3 glowB) {
  vec3 a = abs(g); float side = a.y > max(a.x, a.z) ? 0.0 : a.x > a.z ? 1.0 : 2.0; vec2 p = side < 0.5 ? w.xz : side < 1.5 ? w.zy : w.xy;
  // rows of many heights, each cut into pieces of its own length: slabs, bars and thin strips, no brickwork
  float base = floor(p.y / 2.2), cuts = 1.0 + floor(pow(mHash(vec3(base, side, 1.0)), 1.5) * 8.0), tall = 2.2 / cuts, row = floor(p.y / tall) + cuts * 1000.0;
  float len = mix(0.7, 7.0, pow(mHash(vec3(row, side, 3.0)), 2.0)), x = p.x / len + mHash(vec3(row, side, 9.0)) * 7.0; vec3 cell = vec3(floor(x), row, side);
  float h = mHash(cell), h2 = mHash(cell + 17.0), tick = floor(uMorph.z * 15.0);
  float s = clamp((uMorph.y * 1.35 - (0.62 * h + 0.38 * (1.0 - clamp(dist / 75.0, 0.0, 1.0)))) / 0.35, 0.0, 1.0);
  mGone = s >= 1.0 ? 1.0 : step(mHash(cell + vec3(0.0, 0.0, 5.0 + mod(tick, 97.0))), s * s * (3.0 - 2.0 * s) * 0.98 - 0.01); mGoing = 4.0 * s * (1.0 - s);
  mHue = -uMorph.x * (0.7 + 2.0 * h2);   // (brown and red go over violet to blue)
  float slide = (h2 - 0.5) * (0.25 * uMorph.x + 3.2 * s); mOff = side < 1.5 && side > 0.5 ? vec3(0.0, 0.0, slide) : vec3(slide, 0.0, 0.0);
  vec2 f = vec2(fract(x) * len, fract(p.y / tall) * tall); float rim = min(min(f.x, len - f.x), min(f.y, tall - f.y)), fine = 0.02 + dist * 0.0022;
  mRim = (1.0 - smoothstep(fine * 0.6, fine * 1.8, rim)) * min(1.0, 0.05 / fine) * exp(-dist * 0.018);
  vec3 c = mix(glowA, glowB, h2); float bit = step(0.90, mHash(vec3(floor(p / 0.47), side + 3.0 * mod(floor(tick * 0.5), 41.0)))) * exp(-dist * 0.03);
  mVoid = vec3(0.010, 0.007, 0.020) + c * (mRim * (0.05 + 0.60 * step(0.70, mHash(cell + 31.0))) + bit * 0.22 + 0.030 * h2 * h2);
}
"""
    /** Ground and solids. DEFINES: Q_SHADOW, Q_ENV, LOCAL_LIGHT_COUNT (as Shaders.litFs), SOLID. */
    fun groundFs(defines: String) = """#version 300 es
precision highp float; precision highp sampler2D; precision highp sampler2DShadow;
$defines
centroid in vec3 vN; centroid in vec3 vW; centroid in vec4 vLook; centroid in float vAlong; centroid in float vHill;
$COMMON
uniform sampler2D uSoil, uRock;   // rg: the bumps' slope, b: how light
uniform vec3 uEdge;
uniform vec3 uCaveGlow, uVein;   // the light a cave has of itself: the crystals', the stone's
#ifdef LANDS
// A course through several lands (world/Regions.kt): how much of each there is here comes from a coarse map; the two there is most of are mixed. Of their soils two are at hand, those of the lands
// round the eye (uHave: which); what lies in another one, far off, takes the first one's grain in its own colours.
uniform sampler2D uSoilB, uLands0, uLands1; uniform vec3 uLandC[40]; uniform vec4 uLandK[8]; uniform vec4 uLandAt; uniform vec2 uHave;
vec3 uCSoil, uCGrow, uCPath, uCRock, uCDark; vec4 landK; float landB2; int landM;
#ifdef SOLID
uniform sampler2D uSigns; uniform vec4 uSignC[8];   // the stones beside the way carry the signs of their land (gl/Signs.kt; world/Waymarks.kt): the pattern; its colour, and which of the three it is
#endif
void lands() {
  vec2 q = (vW.xz - uLandAt.xy) * uLandAt.zw; vec4 a = texture(uLands0, q), b = texture(uLands1, q); float s[8]; s[0] = a.x; s[1] = a.y; s[2] = a.z; s[3] = a.w; s[4] = b.x; s[5] = b.y; s[6] = b.z; s[7] = b.w;
  int m = 0, n = 1; if (s[1] > s[0]) { m = 1; n = 0; }
  for (int i = 2; i < 8; i++) { if (s[i] > s[m]) { n = m; m = i; } else if (s[i] > s[n]) n = i; }
  float w = s[n] / max(s[m] + s[n], 0.001); int i = m * 5, j = n * 5;
  uCSoil = mix(uLandC[i], uLandC[j], w); uCGrow = mix(uLandC[i + 1], uLandC[j + 1], w); uCPath = mix(uLandC[i + 2], uLandC[j + 2], w); uCRock = mix(uLandC[i + 3], uLandC[j + 3], w); uCDark = mix(uLandC[i + 4], uLandC[j + 4], w);
  landM = m; landK = mix(uLandK[m], uLandK[n], w); landB2 = float(m) == uHave.y ? 1.0 - w : float(n) == uHave.y ? w : 0.0;
}
vec3 grain(vec2 p) { return mix(texture(uSoil, p).rgb, texture(uSoilB, p).rgb, landB2); }
#define SNOW_AT landK.x
#define ASH landK.y
#define TRODDEN 0.0   // (Nomad's way is no road: its ground is the ground round about, 8.2.0)
#else
uniform vec3 uCSoil, uCGrow, uCPath, uCRock, uCDark;
centroid in float vPass; uniform vec3 uPassC[7];   // (the other side of a passage: the same colours of the land there)
vec3 kSoil, kGrow, kPath, kRock, kDark, kGlow, kVein;
void lands() {
  kSoil = uCSoil; kGrow = uCGrow; kPath = uCPath; kRock = uCRock; kDark = uCDark; kGlow = uCaveGlow; kVein = uVein; if (vPass < 0.002) return;
  kSoil = mix(kSoil, uPassC[0], vPass); kGrow = mix(kGrow, uPassC[1], vPass); kPath = mix(kPath, uPassC[2], vPass); kRock = mix(kRock, uPassC[3], vPass); kDark = mix(kDark, uPassC[4], vPass); kGlow = mix(kGlow, uPassC[5], vPass); kVein = mix(kVein, uPassC[6], vPass);
}
#define uCSoil kSoil
#define uCGrow kGrow
#define uCPath kPath
#define uCRock kRock
#define uCDark kDark
#define uCaveGlow kGlow
#define uVein kVein
vec3 grain(vec2 p) { return texture(uSoil, p).rgb; }
#define SNOW_AT uKind.z
#define ASH uFire
#define TRODDEN 1.0
#endif
${CourseShaders.SNOW}uniform vec4 uKind;               // x: 0 ground, 1 rock, 2 ribbon; y: the soil's scale (1/m), z: the snow line (m), w: how strata show
uniform vec4 uLocalPos[4], uLocalColor[4];
uniform float uFire; uniform float uLampSoft, uSnow, uPulse;   // (uFire 1: there is lava here, and vLook.w says how near)
${Light.SHADOW}${Light.HILL_FS}const float CROWN_LEFT = 0.14;   // of the sun, in the shade of a crown: leaves let a little through

out vec4 o;
#ifdef BORE
uniform vec4 uMouth[2]; uniform vec3 uMouthN[2];   // a glass pipe's two mouths: the middle and the radius, the way out
// Is it inside the pipe or in the thickness of its collar (SolidBuilder.mouth)? There the ground's coarse triangles stuck through as splinters: nothing of it is drawn there.
bool inBore(vec3 w) {
  for (int i = 0; i < 2; i++) {
    vec3 q = w - uMouth[i].xyz; float a = dot(q, uMouthN[i]); if (a > 0.5 || a < -9.0) continue;
    float over = a > -0.9 ? mix(1.66, 2.20, (a + 0.9) / 1.25) : a > -2.3 ? mix(0.92, 1.66, (a + 2.3) / 1.4) : max(mix(0.0, 0.92, (a + 5.6) / 3.3), -0.05);
    float r = uMouth[i].w - 0.2 + over; if (dot(q, q) - a * a < r * r) return true;
  }
  return false;
}
#endif
${VEINS}${MORPH}float onWay(float lat) { return 1.0 - smoothstep(0.95, 1.12, abs(lat)); }
vec3 wP;   // (the place whose stone is seen here: where a block has slid it is another one)
void main() {
#ifdef BORE
  if (inBore(vW)) discard;
#endif
  vec3 toCam = uCam - vW; float dist = length(toCam); vec3 v = toCam / max(dist, 1e-3); wP = vW;
  if (mist(dist) * (1.0 - vLook.y * uCave) > 0.997) { o = show(air(vec3(0.0), vW, vLook.y), 1.0); return; }   // (it is air already: no rock, no soil, no light is worked out)
  lands();
  vec3 g = normalize(vN);
  if (uMorph.x > 0.0) { morph(vW, g, dist, uEdge, uVein); wP += mOff; }
#define vW wP
#ifdef SOLID
  if (dot(g, v) < 0.0 && uKind.x < 1.5) g = -g * step(0.5, uKind.x) + g * (1.0 - step(0.5, uKind.x));
#endif
  float near = 1.0 - smoothstep(60.0, 190.0, dist);
  // ---- the rock, from three sides (no stretching on a wall)
  vec3 w3 = pow(abs(g), vec3(5.0)); w3 /= w3.x + w3.y + w3.z;
  float steep = 1.0 - g.y;
  float rockAt = uKind.x > 0.5 ? 1.0 : smoothstep(0.10, 0.45, steep);
  vec2 bump = vec2(0.5); float lum = 0.5; vec3 n = g;
  vec4 big = texture(uRock, vW.xz * 0.013 + 0.37);
  vec3 rock = vec3(0.0); vec3 nr = g;
  if (rockAt > 0.0) {
    vec3 a = texture(uRock, vW.zy * 0.105).rgb, b = texture(uRock, vW.xz * 0.105).rgb, c = texture(uRock, vW.xy * 0.105).rgb;
    float l = dot(vec3(a.b, b.b, c.b), w3);
    vec3 t = vec3(0.0, a.g - 0.5, a.r - 0.5) * w3.x + vec3(b.r - 0.5, 0.0, b.g - 0.5) * w3.y + vec3(c.r - 0.5, c.g - 0.5, 0.0) * w3.z;
    nr = normalize(g + t * (1.9 * near + 0.5));
    // the layers it was laid down in
    float bed = vW.y * 0.42 + (big.b - 0.5) * 5.0 + (l - 0.5) * 0.9;
    float strata = 0.5 + 0.5 * sin(bed) * (0.6 + 0.4 * sin(bed * 2.7 + 1.0));
    rock = mix(uCDark, uCRock, clamp(0.18 + 0.95 * l + (big.b - 0.5) * 0.5, 0.0, 1.0));
    rock *= mix(1.0, 0.66 + 0.60 * strata, uKind.w);
    lum = l;
  }
  // ---- the soil: what grows on it, what is worn bare
  float worn = vLook.z * TRODDEN, damp = mix(vLook.w, 0.30, uFire), hot = uFire * vLook.w;
  vec3 s1 = grain(vW.xz * uKind.y); vec3 s2 = grain(vW.zx * uKind.y * 0.29 + 0.21);
  float sl = mix(s1.b, s2.b, 0.38);
  float grow = smoothstep(0.32, 0.72, big.b * 0.62 + s2.b * 0.42 + damp * 0.22 - worn * 0.62 - steep * 1.0 + 0.06);
  vec3 soil = mix(uCSoil, uCPath, worn * 0.85); soil = mix(soil, uCGrow, grow * 0.88);
  soil *= 0.52 + 0.98 * sl; soil *= 0.84 + 0.34 * big.b;
  vec3 ns = normalize(g + vec3(s1.r - 0.5, 0.0, s1.g - 0.5) * (1.15 * near) + vec3(s2.r - 0.5, 0.0, s2.g - 0.5) * 0.35);
  float r = uKind.x > 0.5 ? 1.0 : smoothstep(0.30, 0.62, steep * 1.55 + (lum - 0.5) * 0.5 + (0.5 - sl) * 0.25);
  vec3 albedo = mix(soil, rock, r); n = normalize(mix(ns, nr, r));
  float gloss = mix(0.05, 0.16, r) + damp * 0.10;
  // a deck's top is trodden too
  if (uKind.x > 0.5 && uKind.x < 1.5) albedo = mix(albedo, uCPath * (0.5 + 0.9 * sl), worn * step(0.6, g.y) * 0.75);
  // ---- snow
  float cold = max(smoothstep(SNOW_AT - 26.0, SNOW_AT + 16.0, vW.y + (big.b - 0.5) * 60.0), uSnow * (1.0 - 0.72 * ASH)) * (1.0 - smoothstep(0.10, 0.45, uFire * vLook.w)) * smoothstep(0.52, 0.74, n.y + (sl - 0.5) * 0.35) * (1.0 - 0.72 * worn) * (1.0 - vLook.y);
  if (uWater.z > 0.0 && distance(vW.xz, uWater.xy) < uWater.z) cold *= smoothstep(-0.2, 0.8, vW.y - uWater.w);   // (none lies under water)
  vec3 white = vec3(0.50, 0.56, 0.66); vec2 sx = dFdx(vW.xz), sy = dFdy(vW.xz); if (uSnowK > 0.5 && cold > 0.01) white *= snowAt(vW.xz, sx, sy, cold, near, n);
  albedo = mix(albedo, white, cold); gloss = mix(gloss, 0.12, cold);
  vec3 glowing = vec3(0.0);
#if defined(LANDS) && defined(SOLID)
  if (vLook.x > 9.5) {   // cut into the rock, dark until he comes; then awake from the foot up, early enough to show him the way
    vec4 sign = uSignC[landM]; vec2 sq = vec2((vLook.x - 10.0) / 4.2, vAlong / 4.2); float px = max(length(dFdx(sq)), length(dFdy(sq)));
    vec3 pick = sign.w < 0.5 ? vec3(1.0, 0.0, 0.0) : sign.w < 1.5 ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0);
    float sd = (dot(textureLod(uSigns, sq, log2(max(px * 512.0, 1.0))).rgb, pick) - 0.5) * 0.10, fine = smoothstep(0.030, 0.10, px);
    float there = smoothstep(0.9, 1.7, vAlong) * smoothstep(0.16, 0.36, lum + 0.10) * smoothstep(0.9, 0.6, abs(g.y)), cut = smoothstep(0.002 - px * 0.4, 0.010 + px * 0.4, sd) * there; albedo *= 1.0 - 0.75 * cut * (1.0 - fine);
    float come = 1.0 - smoothstep(30.0, 170.0, distance(uLampPos.xz, vW.xz)), wake = smoothstep(0.0, 0.30, come * 2.0 - vAlong * 0.070);
    glowing += sign.rgb * (mix(cut * 1.6 * (1.0 - 0.75 * smoothstep(0.010, 0.045, px)) + 0.10 * exp(min(sd - 0.004, 0.0) * 90.0) * (1.0 - cut) * there, 0.15 * there, fine)) * wake * (0.35 + 0.65 * come) * (0.86 + 0.14 * sin(uTime * 2.1 - vAlong * 1.6));
  }
#endif
  if (uKind.x > 1.5) {   // the ribbon: dark, smooth, with light running along it
    albedo = mix(vec3(0.035, 0.032, 0.055), uCDark * 0.6, 0.35) * (0.7 + 0.6 * sl); gloss = 0.55; n = normalize(g + (n - g) * 0.15);
    float mid = 1.0 - smoothstep(0.0, 0.05 + fwidth(vLook.x), abs(vLook.x));
    float run = smoothstep(0.80, 1.0, sin(vAlong * 0.42 - uTime * 9.0));
    glowing += uEdge * (mid * (0.25 + 1.2 * run) + run * 0.10 * (1.0 - smoothstep(0.7, 1.0, vLook.x)));
    float bar = smoothstep(0.93, 1.0, sin(vAlong * 0.785)); glowing += uEdge * 0.22 * bar * (1.0 - smoothstep(0.85, 1.0, vLook.x));
    // its sides and its underside: a lighter shell with the same ribs, so a loop overhead reads as a thing and not as a hole in the sky
    float shell = smoothstep(1.02, 1.12, vLook.x); albedo += vec3(0.085, 0.075, 0.13) * shell; glowing += (uEdge * (0.05 + 0.24 * bar) + uSky * 0.035) * shell;
  }
  // ---- the light
  float dark = vLook.y;
  float open = clamp(1.12 - damp * 0.55, 0.45, 1.05);
  vec3 L = uMoonDir; float nl = max(dot(n, L), 0.0);
  float sh = 1.0 - smoothstep(0.02, 0.55, dark); float hill = inHill(vHill) * (1.0 - smoothstep(0.01, 0.10, dark));   // (under a roof the rock's own shadow says it)
#ifdef Q_SHADOW
  if (nl > 0.0 && sh > 0.0 && dist < 260.0 && hill < 0.99) { vec2 q = shadeAt(vW, g); sh *= mix(q.x * mix(CROWN_LEFT, 1.0, q.y), HILL_LEFT, hill); } else sh *= mix(1.0, HILL_LEFT, hill);
#endif
  vec3 amb = mix(uGroundC, uSky, n.y * 0.5 + 0.5) * uHemi * mix(open * 0.86, 0.05, dark) + (uCaveGlow * (0.80 + 0.20 * n.y) + uSky * 0.02) * dark;
  amb += ASH * (uSky + uFog + vec3(0.10, 0.05, 0.02)) * uHemi * 0.55 * open * (1.0 - dark);   // smoke in the air throws the day back into the shade
  amb += (uSky + uFog) * uHemi * (0.55 * dark * (1.0 - dark)) * (0.65 + 0.35 * n.y);   // the day falls in at a mouth, at an opening of the roof
  vec3 col = albedo * (amb + uMoon * nl * sh * 0.42);
  if (hot > 0.01) {   // the light of the lava on the rock, breathing; and at its very edge the rock itself is red-hot
    float breath = 0.84 + 0.16 * sin(uTime * 1.7 + big.b * 9.0 + vW.x * 0.05);
    col += albedo * vec3(3.4, 0.86, 0.16) * (hot * hot * breath) * (0.55 + 0.45 * max(0.35 - n.y * 0.35 + abs(n.x + n.z) * 0.4, 0.0) + 0.35);
    float ember = smoothstep(0.80, 0.99, hot + (lum + sl - 1.0) * 0.16); glowing += vec3(1.5, 0.26, 0.03) * ember * breath * (0.35 + 0.65 * smoothstep(0.45, 0.62, 1.0 - sl));
  }
  // the lamp the orb carries, and the glows near it
  vec3 tl = uLampPos - vW; float d = length(tl);
  float reach = mix(27.0, 46.0, dark);
  if (uLampI > 0.0 && d < reach) { tl /= max(d, 1e-3); float k = uLampI * (1.0 + 1.6 * dark) / (pow(d, 1.6) + uLampSoft + 2.0) * falloff(d, reach); col += albedo * uLampCol * k * facing(n, tl, 0.25) * 0.36; }
  for (int i = 0; i < LOCAL_LIGHT_COUNT; ++i) {
    if (uLocalPos[i].w <= 0.001) continue;
    tl = uLocalPos[i].xyz - vW; d = length(tl); if (d >= uLocalColor[i].w) continue; tl /= max(d, 1e-3);
    col += albedo * uLocalColor[i].rgb * uLocalPos[i].w / (0.9 + 0.10 * d * d) * falloff(d, uLocalColor[i].w) * facing(n, tl, 0.3);
  }
  // a sheen: wet rock in a cave, ice, the ribbon
  vec3 hv = normalize(v + L); float sp = pow(max(dot(n, hv), 0.0), mix(18.0, 90.0, gloss)) * gloss * sh; col += uMoon * sp * 0.30;
  float fr = pow(1.0 - max(dot(n, v), 0.0), 4.0); col += mix(uGroundC, uSky, 0.5 + 0.5 * reflect(-v, n).y) * uHemi * fr * gloss * mix(0.55, 0.06, dark);
  if (uWater.z > 0.0 && vW.y < uWater.w && distance(vW.xz, uWater.xy) < uWater.z) {   // the light the waves throw on the bed
    float c1 = texture(uRock, vW.xz * 0.050 + uTime * vec2(0.020, 0.013)).b, c2 = texture(uRock, vW.zx * 0.043 - uTime * vec2(0.012, 0.021)).b;
    float net = 1.0 - smoothstep(0.0, 0.13, abs(c1 + c2 - 1.0)); float down = uWater.w - vW.y;
    col *= 0.80 + (0.25 + 0.85 * net) * exp(-down * 0.055) * max(n.y, 0.0) * smoothstep(0.0, 1.5, down);
  }
  col = mix(vec3(dot(col, vec3(0.2126, 0.7152, 0.0722))), col, 0.80);   // (the film curve deepens every hue: stone and soil stay stone and soil)
  // in the dark, veins in the rock glow with the crystals' light
  if (dark > 0.05 && r > 0.02) {
    vec2 ve = veins(uRock, vW, w3, lum);
    float where = smoothstep(0.50, 0.68, texture(uRock, vec2(vW.x - vW.z, vW.y) * 0.0047 + 0.13).b);
    glowing += uVein * (ve.x * 0.24 + ve.y * 0.13) * where * r * smoothstep(0.05, 0.6, dark) * (0.8 + 0.2 * sin(uTime * 0.9 + vW.x * 0.11 + vW.z * 0.07)) * (1.0 - onWay(vLook.x));
  }
  // ---- the edge of the way, electric violet
  float lat = vLook.x; float fw = clamp(fwidth(lat), 0.0005, 0.25);
  float line = (1.0 - smoothstep(0.018, 0.018 + fw * 1.5, abs(lat - 0.965))) * min(1.0, 0.03 / fw + 0.35) * step(0.001, uEdge.x + uEdge.y + uEdge.z);   // (a course without anything made by hand has none)
  float halo = exp(-abs(lat - 0.965) * 13.0) * (1.0 - smoothstep(1.35, 1.6, lat));
  glowing += uEdge * (line * (1.9 + 0.5 * uPulse) + halo * (0.16 + 0.16 * dark)) * (1.0 - smoothstep(uFogFar * 0.55, uFogFar, dist));
  col = mix(col, uEdge * 0.55, line * 0.85);   // (on snow and sand it is a painted line as well as a light)
#undef vW
  col += glowing;
  if (uMorph.x > 0.0) { col = mTurn(col, mHue) + uEdge * mRim * mGoing * 0.7; tl = uLampPos - vW; col = mix(col, mVoid + uLampCol * (0.0045 * uLampI / (1.0 + 0.03 * dot(tl, tl))) + uEdge * (line * 1.9 + halo * 0.25), mGone); }
  o = show(air(col, vW, dark), 1.0);
}
"""

    val SKY_VS = """#version 300 es
out vec2 vP;
void main() { vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2)); vP = p * 2.0 - 1.0; gl_Position = vec4(vP, 1.0, 1.0); }
"""
    val SKY_FS = """#version 300 es
precision highp float; precision highp sampler2D;
in vec2 vP;
$COMMON
uniform mat4 uInvVp; uniform vec3 uSunCol; uniform float uNight, uCloud; uniform sampler2D uRock;
out vec4 o;
void main() {
  vec4 q = uInvVp * vec4(vP, 1.0, 1.0); vec3 d = normalize(q.xyz / q.w - uCam);
  float c = max(dot(d, uMoonDir), 0.0); float h = max(d.y, 0.0);
  vec3 col = behind(d);
  if (c > 0.9) { float up = smoothstep(-0.004, 0.004, d.y - max(texture(uHorizon, vec2(atan(d.x, d.z) * 0.15915494, uAir.x)).b, 0.0) * uAir.w); col += uSunCol * (pow(c, 60.0) * 0.16 + (pow(c, 600.0) * 0.7 + smoothstep(0.99955, 0.9998, c) * 6.0) * up); }   // (the sun goes down behind the land)
  if (d.y > 0.015 && uCloud > 0.0) {   // two slow sheets of cloud
    vec2 u = d.xz / (d.y + 0.10);
    float a = texture(uRock, u * 0.021 + vec2(uTime * 0.0006, 0.0)).b, b = texture(uRock, u * 0.057 + vec2(0.3, uTime * 0.0011)).b, e = texture(uRock, u * 0.16 - vec2(uTime * 0.0016, 0.1)).b;
    float m = a * 0.60 + b * 0.30 + e * 0.16;
    float k = smoothstep(0.52, 0.74, m) * smoothstep(0.015, 0.20, d.y) * uCloud;
    vec3 lit = mix(uFog * 1.12 + uSunCol * 0.10, uSunCol * 0.20 + uZenith * 0.75, smoothstep(0.55, 0.85, m)) + uSunCol * pow(c, 10.0) * 0.45 * (1.0 - k);
    col = mix(col, lit, k * 0.86);
  }
  vec3 s = floor(d * 190.0); float star = step(0.9972, fract(sin(dot(s, vec3(12.9898, 78.233, 37.719))) * 43758.5453));
  col += vec3(0.8, 0.85, 1.0) * star * uNight * smoothstep(0.05, 0.35, h);
if (uWater.z > 0.0 && uCam.y < uWater.w && distance(uCam.xz, uWater.xy) < uWater.z) col = mix(col, lakeCol(), 1.0 - exp(-min((uWater.w - uCam.y) / max(d.y, 0.004), 240.0) * 0.024));
  o = show(col, 1.0);
}
"""

    /** A plain vertex for the water, the falls and the marks: world positions and their data. */
    val SHEET_VS = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aNor;
layout(location=2) in vec3 aData;
uniform mat4 uVP; uniform vec3 uShift;   // (uShift: a cave of the wilds, seen from another round of the world)
uniform highp sampler2D uLook; uniform vec4 uGrid; uniform vec2 uNodes; uniform float uRoofs;   // (uRoofs 1: how dark it is there is asked of the ground)
${PASS}out vec3 vW; out vec3 vN; out vec3 vD; flat out int vKind; out float vDark; out float vPass;
void main() { vW = aPos + uShift; vPass = passed(vW.xz); vDark = uRoofs > 0.5 ? texelFetch(uLook, clamp(ivec2((vW.xz - uGrid.xy) / uGrid.z + 0.5), ivec2(0), ivec2(uNodes) - 1), 0).g : 0.0; vN = aNor; vD = aData; vKind = int(aData.z + 0.5); gl_Position = uVP * vec4(vW, 1.0); }
"""
    val WATER_FS = """#version 300 es
precision highp float; precision highp sampler2D;
in vec3 vW; in vec3 vD; in vec3 vN;
$COMMON
uniform sampler2D uSoil, uHeight, uMask; uniform vec4 uGrid; uniform vec2 uNodes; uniform vec3 uSunCol, uMaskBox; uniform float uWade;   // over 0: water one wades through (the wilds): no surf but at its very edge
out vec4 o;
float bed(vec2 p) {
  vec2 q = clamp((p - uGrid.xy) / uGrid.z, vec2(0.0), uNodes - 1.001); ivec2 i = ivec2(q); vec2 f = q - vec2(i);
  return mix(mix(texelFetch(uHeight, i, 0).r, texelFetch(uHeight, i + ivec2(1, 0), 0).r, f.x), mix(texelFetch(uHeight, i + ivec2(0, 1), 0).r, texelFetch(uHeight, i + ivec2(1, 1), 0).r, f.x), f.y);
}
void main() {
  float glass = (texture(uMask, (vW.xz - uMaskBox.xy) * uMaskBox.z).r * 255.0 - 128.0) / 16.0; if (glass < 0.0) discard;   // (no water in the pipe)
  float deep = uWater.w - bed(vW.xz); if (deep < 0.0) discard; deep *= 1.0 + uWade;
  vec3 v = normalize(uCam - vW); float dist = distance(uCam, vW);
  vec2 a = texture(uSoil, vW.xz * 0.055 + uTime * vec2(0.012, 0.018)).rg - 0.5, b = texture(uSoil, vW.zx * 0.021 - uTime * vec2(0.009, 0.006)).rg - 0.5;
  vec3 n = normalize(vec3(a.x + b.x, 2.6, a.y + b.y));
  float round_ = (1.0 - smoothstep(0.0, 0.40, glass + (a.x - b.y) * 0.4)) * (1.0 - smoothstep(30.0, 90.0, dist)) * clamp(0.22 / max(fwidth(glass), 0.001), 0.0, 1.0);   // the water licks at the glass
  if (v.y < 0.0) {   // from below: a bright window straight up, and towards the sides a mirror of the deep
    float c = max(dot(-n, v), 0.0); float mirror = 1.0 - smoothstep(0.48, 0.80, c);
    float net = 1.0 - smoothstep(0.0, 0.10, abs(a.x + b.y + a.y));
    vec3 col = mix(uSky * (0.30 + 0.55 * uHemi) + uSunCol * 0.05 * net, lakeCol() * (1.25 + 0.7 * net), mirror) + round_ * 0.25 * uHemi;
    o = show(air(col, vW), clamp(mix(0.16, 0.86, mirror) + round_ * 0.3, 0.0, 0.92) * smoothstep(0.0, 0.7, deep)); return;
  }
  float fr = 0.02 + 0.98 * pow(1.0 - max(dot(n, v), 0.0), 5.0);
  vec3 r = reflect(-v, n); vec3 sky = mix(uFog, uSky, clamp(abs(r.y) * 1.6, 0.0, 1.0));
  float c = max(dot(r, uMoonDir), 0.0);
  float shore = (1.0 - smoothstep(0.0, 0.5, deep + (a.x + b.y) * 1.1 / (1.0 + uWade * 0.2))) * 0.42 * (1.0 - smoothstep(50.0, 130.0, dist)) + round_ * 0.5;
  vec3 col = mix(lakeCol() * 1.15, sky, fr) + uSunCol * (pow(c, 220.0) * 1.8 + pow(c, 30.0) * 0.10) + shore * (0.35 + uHemi * 0.6);
  // The depth itself is in what lies under it (wetWay): the surface is only its shine, clear when looked into, a mirror when looked along; its edge runs out thin
  float thin = smoothstep(0.0, 0.9 + dist * 0.012, deep);
  o = show(air(col, vW + vec3(0.0, 0.2, 0.0)), clamp((0.14 + fr * 0.88) * thin + shore, 0.0, 0.96));
}
"""
    /** Lava: vD = across (-1..1), metres along it, LavaKind (0 a pool, 1 a flow). Dark plates of crust adrift on the glow; in a pool bubbles rise and burst. */
    val LAVA_FS = """#version 300 es
precision highp float; precision highp sampler2D;
in vec3 vW; in vec3 vD; in vec3 vN; in float vDark;
$COMMON
uniform sampler2D uRock; uniform float uShine;
out vec4 o;
vec2 dice(vec2 p) { return fract(sin(vec2(dot(p, vec2(127.1, 311.7)), dot(p, vec2(269.5, 183.3)))) * 43758.5453); }
void main() {
  float dist = distance(vW, uCam); float flow = step(0.5, vD.z); float t = uTime;
  vec2 p = flow > 0.5 ? vec2(vD.x * 3.2, vD.y - t * (4.2 - 1.6 * vD.x * vD.x)) : vW.xz + vec2(sin(t * 0.05 + vW.z * 0.03), cos(t * 0.043 + vW.x * 0.03)) * 2.6;
  vec2 q = flow > 0.5 ? p * vec2(0.055, 0.020) : p * 0.017;
  float a = texture(uRock, q + vec2(t * 0.0030, 0.0) * (1.0 - flow)).b, b = texture(uRock, q.yx * 2.7 + vec2(0.31, t * 0.0050 * (1.0 - flow))).b, c = texture(uRock, q * 6.1 + 0.17).b;
  float seam = abs(a * 0.62 + b * 0.38 - 0.5) + (c - 0.5) * 0.10;           // where the plates part
  float fine = fwidth(seam) * 0.7;
  float open = 1.0 - smoothstep(0.004, 0.050 + fine, seam); float glow = 1.0 - smoothstep(0.01, 0.20, seam);
  float heat = 0.10 + 0.24 * glow + 0.56 * open + 0.30 * (texture(uRock, q * 0.31 + 0.6).b - 0.5);
  if (flow > 0.5) { float mid = 1.0 - vD.x * vD.x; heat = mix(0.18, heat + 0.30, smoothstep(0.0, 0.55, mid)) + 0.25 * smoothstep(0.55, 0.2, abs(vN.y)); }   // (it cools at its banks; where it falls it is torn open)
  else if (dist < 190.0) {
    vec2 g = vW.xz / 6.5; vec2 id = floor(g); vec2 r = dice(id); float life = fract(t * (0.16 + 0.12 * r.x) + r.y);
    float d = length(g - id - 0.3 - 0.4 * r.yx) * 6.5; float size = 0.35 + 1.5 * life * r.x;
    float dome = (1.0 - smoothstep(size - 0.35, size, d)) * step(life, 0.82); float ring = exp(-pow((d - 0.6 - (life - 0.82) * 14.0) * 1.6, 2.0)) * step(0.82, life) * (1.0 - life) * 5.5;
    heat += (dome * (0.20 + 0.55 * smoothstep(0.55, 0.82, life)) + ring * 0.5) * step(0.45, r.y + r.x * 0.5) * (1.0 - smoothstep(110.0, 190.0, dist));
  }
  heat = clamp(heat * (0.94 + 0.06 * sin(t * 1.3 + a * 20.0)), 0.0, 1.35);
  vec3 col = mix(vec3(0.035, 0.012, 0.009), vec3(0.85, 0.075, 0.008), smoothstep(0.10, 0.45, heat)); col = mix(col, vec3(2.3, 0.50, 0.045), smoothstep(0.40, 0.80, heat)); col = mix(col, vec3(3.9, 1.75, 0.28), smoothstep(0.78, 1.25, heat));
  vec3 seen = air(col, vW, vDark);
  o = show(mix(seen, col, uShine * exp(-dist * 0.004) * (1.0 - smoothstep(uFogFar - 8.0, uFogFar + 50.0, distance(vW.xz, uCam.xz)))), 1.0);   // (it shines through its own smoke)
}
"""
    /** Falling water: vD = across (-1..1), metres fallen, 0. */
    val FALL_FS = """#version 300 es
precision highp float; precision highp sampler2D;
in vec3 vW; in vec3 vD; in vec3 vN; in float vDark;
$COMMON
uniform sampler2D uRock;
out vec4 o;
void main() {
  float m = vD.x * vD.z, y = vD.y; float free = 1.0 - smoothstep(0.35, 0.75, abs(vN.y));   // metres across, metres along; 1 where it falls, 0 where it still runs on the land
  float a = texture(uRock, vec2(m * 0.105, y * 0.0125 - uTime * 0.42)).b, b = texture(uRock, vec2(m * 0.27 + 0.4, y * 0.024 - uTime * 0.72)).b, c = texture(uRock, vec2(m * 0.62 + 0.2, y * 0.045 - uTime * 1.05)).b;
  float s = a * 0.46 + b * 0.36 + c * 0.26;
  float whole = mix(0.55, 1.0 - smoothstep(3.0, 20.0, y - 9.0), free);                      // a sheet at the lip, torn into strands further down
  float body = max(smoothstep(0.44, 0.66, s), whole * (0.55 + 0.45 * smoothstep(0.35, 0.6, s)));
  body *= 1.0 - smoothstep(0.66, 1.0, abs(vD.x) + (a - 0.5) * 0.55); body *= smoothstep(0.0, 5.0, y);
  float dist = distance(vW, uCam);
  vec3 col = mix(vec3(0.30, 0.52, 0.62), vec3(0.72, 0.86, 0.94), smoothstep(0.42, 0.70, s)) * (0.16 + uHemi * 0.42 + uLampI * 0.0016) * (0.75 + 0.6 * c) + uMoon * 0.05 * smoothstep(0.55, 0.75, s);
  o = show(air(col, vW, vDark), body * 0.80 * smoothstep(0.6, 5.0, dist));
}
"""
    /** The glass of a pipe: clear, its rim bright, a ring of light every twelve metres. */
    val GLASS_FS = """#version 300 es
precision highp float;
in vec3 vW; in vec3 vD; in vec3 vN;
$COMMON
uniform vec3 uEdge; uniform float uInside;
uniform vec4 uMouth[2]; uniform vec3 uMouthN[2];   // the pipe's two mouths: the middle and the radius, the way out
out vec4 o;
// Seen in through a mouth: then there is no water between (the inside is dry); from anywhere else outside there may be.
bool throughMouth(vec3 w) {
  vec3 d = w - uCam;
  for (int i = 0; i < 2; i++) { float a = dot(uCam - uMouth[i].xyz, uMouthN[i]), b = dot(d, uMouthN[i]); if (a > 0.0 && a + b < 0.0) { vec3 p = uCam + d * (a / -b) - uMouth[i].xyz; if (dot(p, p) < uMouth[i].w * uMouth[i].w) return true; } }
  return false;
}
void main() {
  vec3 v = normalize(uCam - vW); vec3 n = normalize(vN); float f = 1.0 - abs(dot(n, v));
  float fr = pow(f, 3.0);
  float s = abs(fract(vD.y / 12.0) - 0.5) * 12.0; float fw = fwidth(vD.y) + 0.001;
  float ring = 1.0 - smoothstep(0.14, 0.14 + fw * 1.5, 6.0 - s); float halo = exp(-(6.0 - s) * 2.2);
  float run = smoothstep(0.90, 1.0, sin(vD.y * 0.10 - uTime * 5.0));
  vec3 col = mix(vec3(0.10, 0.34, 0.42), vec3(0.55, 0.85, 0.95), fr) * (0.25 + uHemi * 0.7) + uEdge * (ring * (1.1 + 1.6 * run) + halo * 0.22);
  bool clear = uInside > 0.5 || throughMouth(vW); float under = clear ? 0.0 : 1.0 - exp(-wetWay(vW) * 0.05);
  o = show(clear ? dry(col, vW) : air(col, vW), clamp(0.10 + 0.55 * fr + ring * 0.75 + halo * 0.12, 0.0, 0.95) * (1.0 - 0.55 * under));
}
"""
    /** A pipe's mouth: thick, dark glass, rolled over into a round lip with the edge's own violet light in it. vD: how far round the lip (0..1), metres round the pipe. */
    val RIM_FS = """#version 300 es
precision highp float;
in vec3 vW; in vec3 vD; in vec3 vN;
$COMMON
uniform vec3 uEdge;
out vec4 o;
void main() {
  vec3 v = normalize(uCam - vW); vec3 n = normalize(vN); if (dot(n, v) < 0.0) n = -n;
  float f = 1.0 - max(dot(n, v), 0.0); float fr = pow(f, 3.0);
  vec3 body = mix(vec3(0.030, 0.050, 0.105), vec3(0.30, 0.52, 0.74), fr * 0.75 + 0.10 * max(n.y, 0.0));
  vec3 amb = mix(uGroundC, uSky, n.y * 0.5 + 0.5) * uHemi * 1.1 + 0.05;
  vec3 col = body * (amb + uMoon * max(dot(n, uMoonDir), 0.0) * 0.40);
  vec3 h = normalize(v + uMoonDir); col += uMoon * pow(max(dot(n, h), 0.0), 60.0) * 0.30;                       // it is polished
  vec3 tl = uLampPos - vW; float d = length(tl); tl /= max(d, 0.01); col += uLampCol * uLampI * falloff(d, 34.0) * (body * facing(n, tl, 0.15) * 0.012 + pow(max(dot(reflect(-v, n), tl), 0.0), 36.0) * 0.0022);
  float w = fwidth(vD.x) + 0.004;
  float line = 1.0 - smoothstep(0.030, 0.030 + w, abs(vD.x - 0.425)); float line2 = 1.0 - smoothstep(0.012, 0.012 + w, abs(vD.x - 0.70)); float glow = exp(-abs(vD.x - 0.425) * 14.0);
  float run = 0.5 + 0.5 * sin(vD.y * 0.444 - uTime * 2.2);
  float in_ = 1.0 - smoothstep(0.006, 0.006 + w, abs(vD.x - 0.142)), inGlow = exp(-abs(vD.x - 0.142) * 42.0);   // (and a thinner one in the bore, for who flies out)
  col += uEdge * (line * (1.5 + 0.7 * run) + line2 * 0.8 + glow * 0.34 + in_ * (1.2 + 0.6 * run) + inGlow * 0.22);
  o = show(air(col, vW), 1.0);
}
"""
    /** The marks on the way (MarkKind): u across (-1..1), v metres along, the kind. */
    val MARK_FS = """#version 300 es
precision highp float;
in vec3 vW; in vec3 vD; in vec3 vN; in float vDark; flat in int vKind;
$COMMON
uniform vec3 uEdge, uHigh, uLow, uCover;
out vec4 o;
float chevron(vec2 p, float every, float wide, float move) { float s = p.y + abs(p.x) * 1.6 - move; float q = abs(fract(s / every) - 0.5) * every; float fw = fwidth(s) + 0.02; return 1.0 - smoothstep(wide, wide + fw, q); }
void main() {
  float u = vD.x, y = vD.y; vec3 col = uEdge; float a = 0.0; float side = 1.0 - smoothstep(0.86, 1.0, abs(u));
  if (vKind == 0 || vKind == 1) {          // the start, the finish: a chequered band
    float c = step(0.5, fract(u * 5.0)) == step(0.5, fract(y / 1.75)) ? 1.0 : 0.0;
    col = mix(vec3(0.02), vec3(1.2), c); a = 0.85;
  } else if (vKind == 2) {                 // a lip: a bright violet bar, light running to its ends
    float run = 0.5 + 0.5 * sin(u * 34.0 + (u < 0.0 ? 1.0 : -1.0) * uTime * 9.0); col = mix(uEdge * 1.6, vec3(1.25, 1.1, 1.45), 0.35 + 0.65 * run); a = side * 0.92;
  } else if (vKind >= 3 && vKind <= 5) {   // where the way parts: arrows in the colour of where it goes
    col = vKind == 3 ? uHigh : vKind == 4 ? uLow : uCover;
    float g = chevron(vec2(u * 2.0, -y), 4.5, 0.75, uTime * 5.0); col *= 0.35 + 1.7 * g; a = side * (0.16 + 0.74 * g);
  } else {                                 // a sharp corner: arrows to the side it turns to
    float s = vKind == 7 ? 1.0 : -1.0; float q = u * 2.4 * s; float t = abs(y - 3.5) / 3.5;
    float g = fract((q + t * 1.1) / 1.4 - uTime * 1.2); g = smoothstep(0.50, 0.58, g) * (1.0 - smoothstep(0.92, 1.0, g));
    col = uEdge * 1.5; a = g * 0.75 * (1.0 - smoothstep(0.9, 1.0, t)) * side;
  }
  float dist = distance(vW, uCam);
  o = show(air(col, vW, vDark), a * (1.0 - smoothstep(uFogFar * 0.5, uFogFar * 0.9, dist)));
}
"""
    /** Crystals: facets lit from within. */
    val CRYSTAL_FS = """#version 300 es
precision highp float;
in vec3 vW; in vec3 vD; in vec3 vN; in float vDark; in float vPass;
$COMMON
uniform vec3 uCrystal, uCrystalB;
out vec4 o;
${MORPH}void main() {
  vec3 n = normalize(cross(dFdx(vW), dFdy(vW))); vec3 v = normalize(uCam - vW);
  float f = abs(dot(n, v)); float beat = 0.85 + 0.15 * sin(uTime * 1.3 + vD.y * 0.7);
  vec3 col = mix(uCrystal, uCrystalB, vPass) * (0.30 + 0.75 * pow(1.0 - f, 2.0) + 0.55 * pow(f, 6.0)) * beat + vec3(0.6) * pow(max(dot(reflect(-v, n), normalize(uLampPos - vW)), 0.0), 24.0);
  if (uMorph.x > 0.0) { morph(floor(vW / 1.5) * 1.5, vec3(0.0, 1.0, 0.0), distance(vW, uCam), uCrystal, uCrystal); col = mix(mTurn(col, mHue), mix(uCrystal, uCrystalB, vPass) * (0.28 + 0.6 * pow(1.0 - f, 2.0)), mGone); }
  o = show(air(col, vW, vDark), 1.0);
}
"""

    /**
     * The trees too far to be drawn whole: the same trees in the same pose with a crown of fewer faces (Geo.farTree), one instance each. A tree never grows, shrinks or
     * sinks: where the whole one dissolves in a fine screen of dots, this one fills exactly the dots it leaves, and at the far end it dissolves into the air the same way.
     */
    val FAR_TREE_VS = """#version 300 es
layout(location=0) in vec4 aPos;     // the shape; w: 0 trunk, 1 crown
layout(location=1) in vec3 aNor;
layout(location=2) in vec4 iA;       // the crown's matrix, by rows of three: x axis + where x
layout(location=3) in vec4 iB;
layout(location=4) in vec4 iC;
layout(location=5) in vec2 iT;       // the trunk's girth against the crown's, its shade
uniform mat4 uVP; uniform vec3 uCam; uniform vec4 uRange;
${Light.HILL_VS}out float vHill;
out vec3 vN; out vec3 vW; out vec2 vC;
void main() {
  vec3 p = aPos.xyz; if (aPos.w < 0.5) p.xz *= iT.x;
  vW = vec3(dot(iA, vec4(p, 1.0)), dot(iB, vec4(p, 1.0)), dot(iC, vec4(p, 1.0)));
  vec3 ax = vec3(iA.x, iB.x, iC.x), ay = vec3(iA.y, iB.y, iC.y), az = vec3(iA.z, iB.z, iC.z);
  vN = normalize(ax * aNor.x / dot(ax, ax) + ay * aNor.y / dot(ay, ay) + az * aNor.z / dot(az, az)) * length(aNor);
  vC = vec2(aPos.w, iT.y); vHill = hillAt(vW);
  float d = distance(uCam, vec3(iA.w, iB.w, iC.w));
  gl_Position = d < uRange.x - 24.0 || d > uRange.w + 24.0 ? vec4(2.0, 2.0, 2.0, 1.0) : uVP * vec4(vW, 1.0);
}
"""
    /** The same trees as they throw their shade, into the wide shadow map (7.6.1): no colour, only where they are. */
    val TREE_SHADE_VS = """#version 300 es
layout(location=0) in vec4 aPos;
layout(location=2) in vec4 iA;
layout(location=3) in vec4 iB;
layout(location=4) in vec4 iC;
layout(location=5) in vec2 iT;
uniform mat4 uLightVP;
void main() { vec3 p = aPos.xyz; if (aPos.w < 0.5) p.xz *= iT.x; gl_Position = uLightVP * vec4(dot(iA, vec4(p, 1.0)), dot(iB, vec4(p, 1.0)), dot(iC, vec4(p, 1.0)), 1.0); }
"""
    /** [whole]: for groves of which no tree is coming in or going out: no screen of dots. */
    fun farTreeFs(whole: Boolean) = """#version 300 es
${if (whole) "#define WHOLE\n" else ""}precision highp float;
in vec3 vN; in vec3 vW; in vec2 vC; in float vHill;
$COMMON
${Light.HILL_FS}uniform vec3 uCrown, uTrunk, uLeafCol; uniform float uSnow; uniform float uSnowLine; uniform vec4 uRange;   // it comes in from x to y, it goes out from z to w (m)
out vec4 o;
void main() {
  // (the same dots, the same distance and the same curve as the whole trees': Shaders.LIT_FS)
  float dist = distance(uCam, vW);
#ifndef WHOLE
  float dots = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
  if (1.0 - smoothstep(uRange.x, uRange.y, dist) > dots) discard;
  if (1.0 - smoothstep(uRange.z, uRange.w, dist) <= dots) discard;
#endif
  vec3 v = (uCam - vW) / max(dist, 1e-3); vec3 n = normalize(vN); vec3 L = uMoonDir; float knl = dot(n, L);
  float up = max(uSnow, smoothstep(uSnowLine - 60.0, uSnowLine, vW.y) * 0.75) * smoothstep(0.12, 0.55, n.y);
  vec3 col; float sun = 1.0 - (1.0 - HILL_LEAF) * inHill(vHill);
  if (vC.x > 0.5) {
    float lit = 1.14 * min(length(vN), 1.0);   // (1.14: as near by)
     vec3 albedo = mix(uCrown * lit, vec3(0.88, 0.93, 1.0), up * 0.92);
    float wrapD = clamp((knl + 0.45) / 1.45, 0.0, 1.0), back = pow(clamp(dot(-v, L), 0.0, 1.0), 1.6) * clamp(0.65 - knl * 0.5, 0.0, 1.0);
    col = albedo / 3.14159 * mix(uGroundC, uSky, n.y * 0.5 + 0.5) * uHemi + (albedo + uLeafCol * lit) / 3.14159 * uMoon * 0.96 * sun * (wrapD * 0.9 + back * 1.6);
  } else col = uTrunk * (mix(uGroundC, uSky, n.y * 0.5 + 0.5) * uHemi * 0.45 + uMoon * sun * clamp((knl + 0.2) / 1.2, 0.0, 1.0) * 0.32);
  o = show(air(col, vW), 1.0);
}
"""

    /**
     * An orb's glow in the air round it: a ball of light, not a card. For every look through it: how much of the ball is passed before the ground that carries the orb
     * (whichever way that is up) is reached; so it runs out on the ground softly instead of being cut off by it. The card itself stands a ball's radius nearer, clear of the ground.
     */
    val GLOW_VS = """#version 300 es
uniform mat4 uVP; uniform vec3 uCam, uRight, uUp, uAt; uniform float uSize;
out vec2 vP; out vec3 vW;
void main() {
  vP = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
  vec3 to = uCam - uAt; float d = length(to); float near = min(uSize, d * 0.7);
  vW = uAt + to / max(d, 1e-3) * near + (uRight * vP.x + uUp * vP.y) * uSize * (d - near) / max(d, 1e-3);
  gl_Position = uVP * vec4(vW, 1.0);
}
"""
    val GLOW_FS = """#version 300 es
precision highp float;
in vec2 vP; in vec3 vW;
uniform vec3 uCam, uAt, uGround, uCol; uniform float uSize, uHigh, uAlpha, uEncode;
out vec4 o;
void main() {
  float r = length(vP); if (r >= 1.0) discard;
  vec3 d = normalize(vW - uCam); float mid = dot(uAt - uCam, d); float b = length(uAt - uCam - d * mid); float h = sqrt(max(uSize * uSize - b * b, 1e-4));
  float fall = dot(d, uGround); float seen = 1.0;
  if (fall < -1e-4) { float g = dot(uAt - uGround * uHigh - uCam, uGround) / fall; seen = clamp((g - (mid - h)) / (2.0 * h), 0.0, 1.0); seen = seen * seen * (3.0 - 2.0 * seen); }
  float s = r * r * (3.0 - 2.0 * r); float glow = 0.62 * pow(1.0 - s, 0.9) + 0.38 * exp(-(r / 0.12) * (r / 0.12));
  float a = glow * seen * uAlpha * smoothstep(uSize * 0.10, uSize, distance(uCam, uAt));
  vec3 c = uCol; if (uEncode > 0.5) c = mix(c * 12.92, 1.055 * pow(max(c, vec3(0.0)), vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), c));
  o = vec4(c, a);
}
"""

    /** The rush: motes that hang in the air of the world and are drawn as long as the eye takes to pass them. They stand still; only the speed makes streaks of them. */
    val RUSH_VS = """#version 300 es
uniform mat4 uVP; uniform vec3 uCam, uGo, uMid; uniform float uLong, uK;
out float vA; out float vX;
float h1(float n) { return fract(sin(n * 91.3458) * 47453.5453); }
void main() {
  float i = float(gl_InstanceID); vec3 box = vec3(46.0, 20.0, 46.0); vec3 mid = uMid;
  vec3 p = mod(vec3(h1(i), h1(i + 311.7), h1(i + 74.7)) * box - mid, box) - box * 0.5 + mid;
  float end = float(gl_VertexID >> 1); vec3 q = p + uGo * uLong * (end - 0.5);
  vec4 a = uVP * vec4(p - uGo * uLong * 0.5, 1.0), b = uVP * vec4(p + uGo * uLong * 0.5, 1.0); vec4 c = uVP * vec4(q, 1.0);
  vec2 dir = b.xy / max(b.w, 0.1) - a.xy / max(a.w, 0.1); dir = length(dir) > 1e-5 ? normalize(dir) : vec2(0.0, 1.0);
  vX = float(gl_VertexID & 1) * 2.0 - 1.0; float d = distance(p, uCam);
  c.xy += vec2(-dir.y, dir.x) * vX * (0.013 + 0.010 * h1(i + 9.1)) * 1.6;
  vec3 e = abs(p - mid) / (box * 0.5);
  vA = uK * (1.0 - smoothstep(0.75, 1.0, max(e.x, max(e.y, e.z)))) * smoothstep(1.5, 5.0, d) * (0.35 + 0.65 * h1(i + 5.5));
  gl_Position = a.w < 0.3 || b.w < 0.3 ? vec4(2.0, 2.0, 2.0, 1.0) : c;
}
"""
    val RUSH_FS = """#version 300 es
precision highp float;
in float vA; in float vX; uniform vec3 uCol; uniform float uEncode; out vec4 o;
void main() { float e = 1.0 - abs(vX); vec3 c = uCol; if (uEncode > 0.5) c = pow(max(c, vec3(0.0)), vec3(1.0 / 2.2)); o = vec4(c, vA * e); }
"""
}
