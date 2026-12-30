#!/usr/bin/env python3
"""
Woodland Weave Run - tools/make_textures.py
Makes the life-like look's textures (assets/real/) out of photographs: boughs of leaves for the cards round the near crowns, the leaves of the crowns themselves, the bark of the three kinds
of tree, the undergrowth, the lands' grounds and the snow. Usage: make_textures.py SOURCES OUT (docs/real-look.md says where every source comes from). Needs Pillow, numpy and scipy.
"""
import sys, math, random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageChops
SRC, OUT = sys.argv[1], sys.argv[2]
rnd = random.Random(7); nrs = np.random.RandomState(7)

def load(n): return Image.open(f'{SRC}/{n}')
def crop_alpha(im):
    im = im.convert('RGBA'); return im.crop(im.getchannel('A').point(lambda v: 255 if v > 24 else 0).getbbox())
def shade(im, k, warm=0.0):
    a = np.asarray(im).astype(np.float32); a[..., 0] *= k * (1 + warm); a[..., 1] *= k; a[..., 2] *= k * (1 - warm * 1.5)
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), 'RGBA')
def bleed(im):
    """The colour of what is see-through is that of the leaf next to it: no dark rim round a leaf in the smaller sizes."""
    a = np.asarray(im).astype(np.float32); al = a[..., 3:4] / 255; rgb = a[..., :3] * al; out = a[..., :3].copy(); have = al.copy(); acc = rgb.copy(); s = 1
    levels = []; c, w = rgb, al
    while min(c.shape[:2]) > 1:
        levels.append((c, w)); h, v = c.shape[0] // 2, c.shape[1] // 2
        c = c[:h * 2, :v * 2].reshape(h, 2, v, 2, 3).mean((1, 3)); w = w[:h * 2, :v * 2].reshape(h, 2, v, 2, 1).mean((1, 3))
    fill = c / np.maximum(w, 1e-6)
    for c, w in reversed(levels):
        up = np.asarray(Image.fromarray(np.clip(fill, 0, 255).astype(np.uint8)).resize((c.shape[1], c.shape[0]), Image.BILINEAR)).astype(np.float32)
        k = np.clip(w * 4, 0, 1); fill = np.where(w > 1e-3, c / np.maximum(w, 1e-6), 0) * k + up * (1 - k)
    return Image.fromarray(np.dstack([np.clip(fill, 0, 255), a[..., 3]]).astype(np.uint8), 'RGBA')

def put(canvas, sprig, x, y, size, turn, k, warm):
    """[sprig] with its foot at (x, y), [size] px long, turned by [turn] degrees from upright."""
    s = sprig.resize((max(2, int(sprig.width * size / sprig.height)), int(size)), Image.LANCZOS); s = shade(s, k, warm)
    w = int(size * 2.2); pad = Image.new('RGBA', (w, w)); pad.paste(s, (w // 2 - s.width // 2, w // 2 - s.height)); pad = pad.rotate(-turn, Image.BICUBIC)
    canvas.alpha_composite(pad, (0, 0)) if False else canvas.paste(Image.alpha_composite(canvas.crop((int(x - w / 2), int(y - w / 2), int(x - w / 2) + w, int(y - w / 2) + w)), pad), (int(x - w / 2), int(y - w / 2)))

def bough(sprigs, seed, n, size, spread, cell=512):
    """A bough seen from above: sprigs fanned out from its foot, the hind ones in the shade of the others."""
    r = random.Random(seed); S = cell * 2; c = Image.new('RGBA', (S * 2, S * 2)); ox = S; oy = int(S * 1.42)
    for i in range(n):
        q = i / (n - 1); a = r.uniform(-1, 1) * spread; far = (1 - q) * .52 + r.random() * .10; reach = far * S * .86
        x = ox + math.sin(math.radians(a)) * reach * .90; y = oy - math.cos(math.radians(a)) * reach - S * .02
        put(c, r.choice(sprigs), x, y, S * size * r.uniform(.85, 1.15), a * 1.05 + r.uniform(-22, 22), .50 + .50 * q ** .8 + r.uniform(-.05, .05), r.uniform(-.06, .10))
    b = c.crop((S // 2, int(oy - S * .985), S // 2 + S, int(oy + S * .015)))
    # nothing touches the cell's border but the foot
    A = np.asarray(b).astype(np.float32); yy, xx = np.mgrid[0:S, 0:S] / S; edge = np.minimum(np.minimum(xx, 1 - xx), yy); A[..., 3] *= np.clip((edge - .008) / .02, 0, 1)
    return bleed(Image.fromarray(A.astype(np.uint8), 'RGBA').resize((cell, cell), Image.LANCZOS))

def even(im, target):
    """To a given mean brightness (linear) over what is there: the crowns keep the colour the land gives them."""
    a = np.asarray(im).astype(np.float32); m = a[..., 3] > 128; lin = (a[..., :3] / 255) ** 2.2; y = (lin[m] @ np.array([.2126, .7152, .0722])).mean()
    a[..., :3] = np.clip((lin * (target / y)), 0, 1) ** (1 / 2.2) * 255; return Image.fromarray(a.astype(np.uint8), 'RGBA')

def foliage():
    oak = crop_alpha(load('oakleaf.png')); ash = crop_alpha(load('ashleaf.png')); beech = crop_alpha(load('beech.png')); pine = crop_alpha(load('pineleaf.png')); ever = crop_alpha(load('evergreen.png'))
    o = Image.new('RGBA', (1024, 1024))
    for (im, at) in ((bough([oak], 11, 20, .44, 50), (0, 0)), (bough([beech, ash, beech], 12, 28, .44, 50), (512, 0)), (bough([pine, ever], 13, 18, .46, 42), (0, 512)), (bough([oak], 14, 18, .46, 50), (512, 512))): o.paste(even(im, .20), at)
    o.save(f'{OUT}/boughs.png', optimize=True)

def crown(sprigs, seed, name, size, n):
    """The leaves of a crown seen close together, without a joint: r, g which way each is turned, b how light it is."""
    S = 1024; r = random.Random(seed); L = np.zeros((S, S), np.float32); X = np.zeros((S, S), np.float32); Y = np.zeros((S, S), np.float32)
    for i in range(n):
        q = i / n; sp = r.choice(sprigs); h = int(size * r.uniform(.8, 1.2)); s = sp.resize((max(2, sp.width * h // sp.height), h), Image.LANCZOS); a = r.random() * 360
        s = s.rotate(a, Image.BICUBIC, expand=True); A = np.asarray(s).astype(np.float32) / 255; al = np.clip(A[..., 3] * 1.6 - .3, 0, 1); lum = A[..., :3] @ np.array([.3, .59, .11], np.float32)
        gy, gx = np.gradient(np.asarray(Image.fromarray((lum * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(1.2))).astype(np.float32) / 255)
        t = r.random() * 2 * math.pi; lean = r.uniform(.15, .55); tx = math.cos(t) * lean - gx * 5; ty = math.sin(t) * lean - gy * 5
        ys = (np.arange(s.height) + r.randrange(S)) % S; xs = (np.arange(s.width) + r.randrange(S)) % S; ix = np.ix_(ys, xs)
        k = (.42 + .58 * q ** 1.3) * r.uniform(.85, 1.12)
        L[ix] = L[ix] * (1 - al) + (lum * 1.55 * k) * al; X[ix] = X[ix] * (1 - al) + tx * al; Y[ix] = Y[ix] * (1 - al) + ty * al
    L *= .446 / L.mean(); o = np.dstack([.5 + np.clip(X, -1, 1) * .5, .5 + np.clip(Y, -1, 1) * .5, np.clip(L, 0, 1)])
    Image.fromarray((np.clip(o, 0, 1) * 255).astype(np.uint8)).save(f'{OUT}/{name}', quality=88, subsampling=0)

def bark():
    C = 1024; I = 990; P = (C - I) // 2; old = np.asarray(Image.open(f'{SRC}/old-bark.jpg').convert('RGB')).astype(np.float32) / 255
    col = np.zeros((C, C * 3, 3), np.float32); nor = np.zeros((C, C * 3, 3), np.float32); rou = np.zeros((C, C * 3), np.float32)
    for i, (n, keep) in enumerate((('oak', .55), ('pine', .45), ('willow', .55))):
        def cell(im): a = np.asarray(im.resize((I, C), Image.LANCZOS)).astype(np.float32) / 255; return np.concatenate([a[:, -P:], a, a[:, :C - I - P]], 1)
        c = cell(load(n + '_c.jpg').convert('RGB')) ** 2.2; w = old.shape[1] // 3; mean = (old[:, i * w:(i + 1) * w] ** 2.2).mean((0, 1)); m = c.mean((0, 1))
        # (as light as the bark was, and about its colour; the photograph's own colours differ round that)
        c = c * (mean / m) ** keep * (mean.mean() / (m * (mean / m) ** keep).mean())
        lum = c @ np.array([.2126, .7152, .0722], np.float32); wide = np.asarray(Image.fromarray(lum).filter(ImageFilter.GaussianBlur(60)) if False else blur(lum, 60)); c *= (wide.mean() / np.maximum(wide, 1e-4))[..., None] ** .45   # (no bright band down one side)
        cav = np.clip(lum / np.maximum(blur(lum, 9), 1e-4), .3, 1.6); c *= (np.clip(cav, .35, 1.5) ** 1.25)[..., None]; c *= mean.mean() / c.mean()
        col[:, i * C:(i + 1) * C] = np.clip(c, 0, 1) ** (1 / 2.2); q = cell(load(n + '_n.jpg').convert('RGB')); nor[:, i * C:(i + 1) * C] = q; rou[:, i * C:(i + 1) * C] = np.clip(1.0 - .16 * np.clip(cav - .7, 0, 1), 0, 1)
    save = lambda a, n, q: Image.fromarray((np.clip(a, 0, 1) * 255 + .5).astype(np.uint8)).save(f'{OUT}/{n}', quality=q, subsampling=0)
    save(col, 'bark.jpg', 88); save(nor, 'bark-normal.jpg', 88); Image.fromarray((rou * 255).astype(np.uint8)).resize((C * 3 // 2, C // 2), Image.LANCZOS).save(f'{OUT}/bark-rough.jpg', quality=85)

def rock():
    """The rock of the cliffs, the caves and the standing stones, as the game reads it: r, g the bumps' slope, b how light it is."""
    n = np.asarray(Image.open(f'{SRC}/rock023_nrm_rgh.png').convert('RGBA').resize((1024, 1024))).astype(np.float32)[..., :2] / 255 - .5; c = np.asarray(Image.open(f'{SRC}/rock023_alb_ht.png').convert('RGBA')).astype(np.float32) / 255
    l = c[..., :3] @ np.array([.3, .59, .11], np.float32); l = l / np.maximum(blur(l, 90), .05) * .75 + (c[..., 3] - c[..., 3].mean()) * .9; l = (l - l.mean()) / l.std() * .137 + .456
    Image.fromarray((np.clip(np.dstack([n[..., 0] * 1.35 + .5, n[..., 1] * -1.35 + .5, l]), 0, 1) * 255 + .5).astype(np.uint8)).save(f'{OUT}/rock.jpg', quality=88, subsampling=0)

def blur(a, r):
    """A blur without a joint."""
    f = np.fft.rfft2(a); fy = np.fft.fftfreq(a.shape[0])[:, None]; fx = np.fft.rfftfreq(a.shape[1])[None]; return np.fft.irfft2(f * np.exp(-2 * (math.pi * r) ** 2 * (fx * fx + fy * fy)), a.shape).astype(np.float32)

def ground():
    """The wood's floor keeps its picture; its bumps are made from it (they were another picture's)."""
    a = np.asarray(Image.open(f'{SRC}/old-ground.jpg').convert('RGB')).astype(np.float32) / 255; l = a @ np.array([.35, .5, .15], np.float32); g = a[..., 1] - a[..., 0] * .5 - a[..., 2] * .5
    h = blur(l, 1.0) * .9 + blur(l, 4) * 1.6 + np.clip(blur(g, 3), 0, 1) * 2.2 - blur(l, 24) * 1.4; gy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * 3.6; gx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * 3.6
    n = np.dstack([-gx, gy, np.ones_like(h)]); n /= np.linalg.norm(n, axis=2, keepdims=True); Image.fromarray(((n * .5 + .5) * 255 + .5).astype(np.uint8)).save(f'{OUT}/ground-normal.jpg', quality=88, subsampling=0)
    m = Image.open(f'{SRC}/ground037_alb_ht.png').convert('RGB').resize((512, 512), Image.LANCZOS); m.save(f'{OUT}/moss.jpg', quality=88, subsampling=0)

def toadstools():
    K = 4; S = 256 * K; im = Image.new('RGBA', (S, S)); r = random.Random(5)
    for (x, h, w) in ((.30, .52, .17), (.62, .78, .25), (.86, .36, .12)):
        cx = x * S; top = S * (1 - h); sw = w * S * .16
        yy, xx = np.mgrid[0:S, 0:S]; q = (yy - top) / (S - top); ww = sw * (.85 + .5 * np.clip(q, 0, 1) ** 2); v = (xx - cx) / ww; body = (q >= 0) & (np.abs(v) < 1)
        l = .62 + .38 * np.sqrt(np.clip(1 - v * v, 0, 1)) - .16 * np.clip(v, 0, 1) - .55 * np.clip(.25 - q, 0, 1) * 2 + .05 * np.sin(v * 9 + q * 3); a = np.asarray(im).copy(); a[body, :3] = np.clip(np.dstack([206 * l, 192 * l, 164 * l]), 0, 255)[body]; a[body, 3] = 255; im = Image.fromarray(a, 'RGBA')
        R = w * S; ch = R * .86; yy, xx = np.mgrid[0:S, 0:S]; u = (xx - cx) / R; v = (top + R * .12 - yy) / ch; body = (u * u + v * v < 1) & (v > -.10 * (1 - u * u)); nz = np.sqrt(np.clip(1 - u * u - np.clip(v, 0, 1) ** 2, 0, 1)); l = .42 + .62 * np.clip(.45 * nz + .55 * v - .25 * u, 0, 1) + .35 * np.clip(.55 * nz + .5 * v - .35 * u, 0, 1) ** 14
        a = np.asarray(im).copy(); col = np.dstack([168 * l, 30 * l + 10, 20 * l + 6])
        for _ in range(int(16 + w * 40)):
            pu, pv = r.uniform(-.85, .85), r.uniform(.02, .95); s = r.uniform(.035, .085); m = ((u - pu) ** 2 + ((v - pv) * 1.25) ** 2 < s * s); col[m] = (np.dstack([232 * l, 222 * l, 200 * l]))[m]
        a[body, :3] = np.clip(col, 0, 255)[body]; a[body, 3] = 255; im = Image.fromarray(a, 'RGBA')
    return bleed(im.resize((256, 256), Image.LANCZOS))

# ---- 8.7.0: the lands' grounds, the snow, a real fern, fallen leaves (Poly Haven and ambientCG, CC0) ----
def surface(name, colour=.6, height=.8):
    """Of a photographed ground (NAME_col, _nor, _disp): how its bumps lean (n, 1024, 1024, 2) and how light it is, each as so much more or less than its middle, one being the usual."""
    im = lambda k: np.asarray(Image.open(f'{SRC}/{name}_{k}.jpg').convert('RGB').resize((1024, 1024), Image.LANCZOS)).astype(np.float32) / 255
    l = im('col') @ np.array([.3, .59, .11], np.float32); l = l / np.maximum(blur(l, 120), .03); h = im('disp')[..., 0]; h = h - blur(h, 160)
    norm = lambda a: (a - a.mean()) / max(float(a.std()), 1e-4)
    s = im('nor')[..., :2] - .5; s = s - s.mean((0, 1)); s[..., 1] *= -1; return s / s.std(), np.clip(norm(norm(l) * colour + norm(h) * height), -3, 3)

def soil(out, parts, light, spread, slope):
    """A ground as the game reads it (r, g the slope of its bumps, b how light it is; its colours are the land's own, world/CourseCatalog.kt), as light and as rough on the whole as the drawn one was."""
    s = 0; b = 0
    for (name, k, colour, height) in parts: q, l = surface(name, colour, height); s = s + q * k; b = b + l * k
    s = s / s.std() * slope + .5; b = (b - b.mean()) / b.std() * spread + light
    Image.fromarray((np.clip(np.dstack([s, b]), 0, 1) * 255 + .5).astype(np.uint8)).save(f'{OUT}/{out}.jpg', quality=88, subsampling=0)

def soils():
    soil('soil_dune', [('Ground094A', 1, .4, 1)], .525, .095, .125)
    soil('soil_clay', [('mud_cracked_dry_03', 1, .5, .9)], .534, .115, .155)
    soil('soil_canyon', [('rocky_trail_02', 1, .7, .7)], .474, .140, .170)
    soil('soil_alpine', [('rocky_trail', 1, .7, .7)], .440, .145, .190)
    soil('soil_cave', [('rock_face_04', 1, .5, .7)], .484, .080, .110)
    soil('soil_ash', [('Rock033', 1, .5, .7), ('Ground031', .8, .3, 1)], .498, .095, .110)   # a crust: rough, and cracked (in the cracks the glow comes through, near the lava)
    soil('soil_forest', [('leaves_forest_ground', 1, .9, .5)], .453, .110, .125)
    soil('snow', [('Ground101', 1, 0, 1), ('snow_floor', .55, .5, .8)], .5, .14, .10)          # blown into soft drifts, and the grain of it

def real_frond(box, green, wide=1.0):
    """A photographed frond, foot at the bottom, its stem made straight; what is leaf is told by how rough it is (the picture has no alpha of its own)."""
    from scipy import ndimage as nd
    x0, x1, y0, y1 = box; c = np.asarray(Image.open(f'{SRC}/fern_02_diff.jpg').convert('RGB')).astype(np.float32); m = (np.asarray(Image.open(f'{SRC}/fern_02_arm.jpg').convert('RGB'))[..., 1].astype(np.float32))
    c = c[y0:y1, max(0, x0 - 60):x1 + 60]; a = np.clip((226 - m[y0:y1, max(0, x0 - 60):x1 + 60]) / 26, 0, 1); lab, n = nd.label(nd.binary_dilation(a > .5, iterations=4)); big = 1 + int(np.argmax(nd.sum(a, lab, range(1, n + 1)))); a = a * (lab == big)
    w = a.sum(1); t = np.linspace(-1, 1, a.shape[0]); mid = np.polyval(np.polyfit(t, (a * np.arange(a.shape[1])).sum(1) / np.maximum(w, 1), 7, w=np.minimum(w, 40) ** .5 + 1e-3), t); W = 300; o = np.zeros((a.shape[0], W, 4), np.float32)
    for y in range(a.shape[0]):
        q = mid[y] + (np.arange(W) - W / 2) / wide; 
        for k in range(3): o[y, :, k] = np.interp(q, np.arange(a.shape[1]), c[y, :, k])
        o[y, :, 3] = np.interp(q, np.arange(a.shape[1]), a[y], 0, 0) * 255
    on = o[..., 3] > 128; l = o[..., :3] @ np.array([.3, .59, .11], np.float32); soft = nd.gaussian_filter(np.where(on, l, 0), 22) / np.maximum(nd.gaussian_filter(on.astype(np.float32), 22), .02); k = np.clip(l / np.maximum(soft, 8), .35, 2.2)
    own = o[..., :3] / np.maximum(l[..., None], 6); own = own / np.maximum(own @ np.array([.3, .59, .11], np.float32), .1)[..., None]                       # its shades go (the light here is the game's own), its colour and its veins stay
    g = np.array(green, np.float32); g = g / (g @ np.array([.3, .59, .11], np.float32)); o[..., :3] = np.clip((own * .55 + g * .45) * (k ** 1.7)[..., None] * (np.array(green) @ np.array([.3, .59, .11])), 0, 255)
    return bleed(Image.fromarray(o.astype(np.uint8), 'RGBA').resize((256, 1024), Image.LANCZOS))

def fallen():
    """Four leaves that lie about: oak, beech, maple, red oak, seen from above, the stem to the left."""
    o = Image.new('RGBA', (256, 256))
    for i, (name, box, turn, k) in enumerate((('LeafSet012', (63, 454, 562, 737), 180, .62), ('LeafSet011', (69, 283, 28, 521), -90, .74), ('LeafSet027', (39, 313, 366, 664), -90, .66), ('LeafSet030', (268, 508, 307, 446), 0, .60))):
        x0, x1, y0, y1 = box; c = Image.open(f'{SRC}/{name}_col.jpg').convert('RGB'); c.putalpha(Image.open(f'{SRC}/{name}_alpha.jpg').convert('L')); c = shade(c.crop((x0 - 3, y0 - 3, x1 + 3, y1 + 3)), k, .10).rotate(turn, expand=True); q = 116 / max(c.size)
        c = c.resize((max(1, int(c.width * q)), max(1, int(c.height * q))), Image.LANCZOS); p = Image.new('RGBA', (128, 128)); p.paste(c, ((128 - c.width) // 2, (128 - c.height) // 2)); o.paste(bleed(p), (i % 2 * 128, i // 2 * 128))
    return o

def undergrowth():
    o = Image.new('RGBA', (1024, 1024)); o.paste(real_frond((1044, 1293, 1040, 1982), (72, 118, 34)), (0, 0)); o.paste(real_frond((1195, 1354, 50, 1029), (100, 116, 40), .92), (256, 0))
    g = np.asarray(load('grass_0.webp').convert('RGBA').resize((512, 512), Image.LANCZOS)).astype(np.float32); y = np.linspace(1, 0, 512)[:, None]; l = g[..., :3].mean(2) / 255
    t = np.clip(y * 1.25, 0, 1)[..., None]; c = (np.array([44, 66, 20]) * (1 - t) + np.array([142, 158, 62]) * t) * (.35 + 1.0 * l)[..., None]; g[..., :3] = np.clip(c, 0, 255); o.paste(bleed(Image.fromarray(g.astype(np.uint8), 'RGBA')), (512, 0))
    s = Image.new('RGBA', (1024, 1024)); beech = crop_alpha(load('beech.png'))
    for i, (x, y, sz, a) in enumerate(((512, 1010, 470, -16), (512, 940, 440, 17), (512, 760, 420, -9), (512, 700, 400, 8), (512, 1016, 700, 0))): put_in(s, beech, x, y, sz, a, .62 + .10 * i)
    o.paste(bleed(s.crop((200, 0, 824, 1024)).resize((256, 512), Image.LANCZOS)), (512, 512))
    o.paste(toadstools(), (768, 512))
    o.paste(fallen(), (768, 768)); o.save(f'{OUT}/undergrowth.png', optimize=True)
def put_in(c, sp, x, y, size, turn, k):
    big = Image.new('RGBA', (c.width * 3, c.height * 3)); big.paste(c, (c.width, c.height)); put(big, sp, x + c.width, y + c.height, size, turn, k, 0); c.paste(big.crop((c.width, c.height, c.width * 2, c.height * 2)), (0, 0))

if __name__ == '__main__':
    foliage(); undergrowth(); bark(); ground(); rock(); soils()
    crown([crop_alpha(load('oakleaf.png')), crop_alpha(load('beech.png'))], 21, 'leaves.jpg', 175, 620)
    crown([crop_alpha(load('pineleaf.png')), crop_alpha(load('evergreen.png'))], 22, 'needles.jpg', 190, 620)
