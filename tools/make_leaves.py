"""Makes app/src/main/assets/leaves.jpg and needles.jpg, the leaves on the trees' crowns, and the pines' (gl/Foliage.kt, Shaders.LIT_FS mode 5): python3 tools/make_leaves.py
Red and green say which way a leaf is turned (x and z, 0.5: not at all), blue how much light gets to it: the lower ones are dark, the ones on top bright. It closes on itself on every side."""
import math, os, random
import cv2
import numpy as np

N, S = 512, 2                       # the picture, and how much larger it is painted
W = N * S
random.seed(7); np.random.seed(7)
rg = np.full((W, W, 2), .5, np.float32); light = np.full((W, W), .16, np.float32)


def leaf(x, y, a, l, w, level):
    """One pointed leaf from (x, y) along a, with a fold along its middle."""
    r = int(l * .62) + 2; g = np.mgrid[-r:r + 1, -r:r + 1].astype(np.float32); u = g[1] * math.cos(a) + g[0] * math.sin(a); v = -g[1] * math.sin(a) + g[0] * math.cos(a)
    t = u / l + .5; half = w * .5 * np.maximum(np.sin(np.pi * np.clip(t, 0, 1) ** .80), 0) ** .85; inside = (t > 0) & (t < 1) & (np.abs(v) < half)
    if not inside.any(): return
    turn = (random.gauss(0, .17), random.gauss(0, .17)); side = np.sign(v) * .16; q = v / np.maximum(half, 1e-3)
    nx = .5 + turn[0] - math.sin(a) * side; ny = .5 + turn[1] + math.cos(a) * side
    b = level * (.80 + .24 * t) * (1 - .22 * np.abs(q) ** 3) * (1 - .22 * np.exp(-(v / (w * .05)) ** 2)) + random.gauss(0, .03)
    iy = (g[0].astype(int) + int(y)) % W; ix = (g[1].astype(int) + int(x)) % W
    # a thin dark line round it: the leaf's own shade on those under it
    rim = (t > -.08) & (t < 1.06) & (np.abs(v) < half + w * .16) & ~inside; light[iy[rim], ix[rim]] *= .62
    rg[iy[inside], ix[inside], 0] = nx[inside]; rg[iy[inside], ix[inside], 1] = ny[inside]; light[iy[inside], ix[inside]] = b[inside]


def twig(x, y, a, l, w, level):
    """A fir's twig from (x, y) along a: needles to both sides of it, slanting forward."""
    r = int(l * .62) + 2; g = np.mgrid[-r:r + 1, -r:r + 1].astype(np.float32); u = g[1] * math.cos(a) + g[0] * math.sin(a); v = -g[1] * math.sin(a) + g[0] * math.cos(a)
    t = u / l + .5; half = w * .5 * np.clip(np.minimum(1.0, (1 - t) * 3.2), 0, 1) ** .7 * np.clip(np.minimum(1.0, t * 6), 0, 1); step = l / 15.0
    along = u - np.abs(v) * .75; line = np.abs((along / step) % 1 - .5) * 2; shape = (t > 0) & (np.abs(v) < half)
    needle = shape & (line < .62); stem = (np.abs(v) < w * .035) & (t > 0) & (t < .93); inside = needle | stem
    if not inside.any(): return
    turn = (random.gauss(0, .13), random.gauss(0, .13)); side = np.sign(v) * .13; nx = .5 + turn[0] - math.sin(a) * side; ny = .5 + turn[1] + math.cos(a) * side
    b = level * (.74 + .34 * np.clip(np.abs(v) / np.maximum(half, 1e-3), 0, 1)) * (1 - .25 * line) + random.gauss(0, .02); b = np.where(stem, level * .72, b)
    iy = (g[0].astype(int) + int(y)) % W; ix = (g[1].astype(int) + int(x)) % W
    gap = shape & ~inside; light[iy[gap], ix[gap]] *= .72
    rg[iy[inside], ix[inside], 0] = nx[inside]; rg[iy[inside], ix[inside], 1] = ny[inside]; light[iy[inside], ix[inside]] = b[inside]


def paint(name, blade, layers, narrow):
    global rg, light
    random.seed(7); rg = np.full((W, W, 2), .5, np.float32); light = np.full((W, W), .16, np.float32)
    for count, size, lo, hi in layers:
        for _ in range(count):
            l = size * S / 2 * random.uniform(.75, 1.2); blade(random.random() * W, random.random() * W, random.random() * 2 * math.pi, l, l * random.uniform(*narrow), random.uniform(lo, hi))
    # (some places are thicker than others: slow waves over it, closed on themselves)
    y, x = np.mgrid[0:W, 0:W] * (2 * np.pi / W); wave = np.sin(x + 1.3 * np.sin(y)) * np.sin(2 * y + 1.1 * np.sin(x)) + .6 * np.sin(3 * x + 2 * y) * np.sin(2 * x - 3 * y + 1)
    light *= 1 + .16 * wave; light *= .446 / light.mean()   # (this mean is what the shader takes for "as bright as without it": LEAF_MID)
    out = np.dstack([light, rg[..., 1], rg[..., 0]]); out = cv2.resize(np.clip(out, 0, 1), (N, N), interpolation=cv2.INTER_AREA)
    print(name, "means r g b", out[..., 2].mean(), out[..., 1].mean(), out[..., 0].mean())
    at = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../app/src/main/assets", name)
    cv2.imwrite(at, (out * 255).round().astype(np.uint8), [cv2.IMWRITE_JPEG_QUALITY, 86, cv2.IMWRITE_JPEG_SAMPLING_FACTOR, 0x111111]); print(os.path.getsize(at), "bytes")


paint("leaves.jpg", leaf, [(700, 74, .26, .38), (620, 72, .40, .56), (460, 68, .58, .74), (250, 62, .76, .95)], (.40, .54))
paint("needles.jpg", twig, [(330, 170, .24, .36), (300, 165, .38, .54), (230, 160, .56, .74), (130, 150, .76, .98)], (.34, .44))
